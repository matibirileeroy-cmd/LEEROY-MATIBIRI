package com.example.engine

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

data class ConvertedModelResult(
    val geoJson: String,
    val geoIdentifier: String,
    val textureHint: String?,
    val embeddedTextures: Map<String, ByteArray> = emptyMap(),
    val hasDoorBones: Boolean = false
)

object BedrockModelConverter {

    private val PLACEHOLDER_CUBE_PARENTS = setOf(
        "item/generated", "minecraft:item/generated",
        "item/handheld", "minecraft:item/handheld",
        "item/handheld_rod", "minecraft:item/handheld_rod",
        "builtin/generated", "builtin/entity"
    )

    fun readPngDimensions(bytes: ByteArray?): Pair<Int, Int>? {
        if (bytes == null || bytes.size < 24) return null
        val isPng = bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        if (!isPng) return null
        val buf = ByteBuffer.wrap(bytes, 16, 8)
        val w = buf.int
        val h = buf.int
        return if (w in 1..4096 && h in 1..4096) Pair(w, h) else null
    }

    fun extractGeoIdentifier(rawJson: String): String? = runCatching {
        val root = JSONObject(rawJson)
        val geoArr = root.optJSONArray("minecraft:geometry") ?: return@runCatching null
        if (geoArr.length() == 0) return@runCatching null
        geoArr.getJSONObject(0).optJSONObject("description")?.optString("identifier")
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun normalizeBedrockGeoJson(rawJson: String, fallbackIdentifier: String): ConvertedModelResult? {
        return runCatching {
            val root = JSONObject(rawJson)
            val geoArr = root.optJSONArray("minecraft:geometry") ?: return@runCatching null
            if (geoArr.length() == 0) return@runCatching null

            val first = geoArr.getJSONObject(0)
            val desc = first.optJSONObject("description") ?: JSONObject().also {
                first.put("description", it)
            }
            val geoId = desc.optString("identifier").ifBlank { fallbackIdentifier }
            desc.put("identifier", geoId)

            val bones = first.optJSONArray("bones") ?: JSONArray()
            var hasDoors = false
            val bounds = BoundsAccumulator()
            for (i in 0 until bones.length()) {
                val bone = bones.optJSONObject(i) ?: continue
                val boneName = bone.optString("name").lowercase()
                if (boneName.contains("door")) hasDoors = true
                val cubes = bone.optJSONArray("cubes") ?: continue
                for (c in 0 until cubes.length()) {
                    val cube = cubes.optJSONObject(c) ?: continue
                    val o = cube.optJSONArray("origin")
                    val s = cube.optJSONArray("size")
                    if (o != null && s != null && o.length() >= 3 && s.length() >= 3) {
                        bounds.include(
                            o.optDouble(0), o.optDouble(1), o.optDouble(2),
                            o.optDouble(0) + s.optDouble(0),
                            o.optDouble(1) + s.optDouble(1),
                            o.optDouble(2) + s.optDouble(2)
                        )
                    }
                }
            }
            applyVisibleBounds(desc, bounds)

            if (!root.has("format_version")) {
                root.put("format_version", "1.12.0")
            }

            ConvertedModelResult(
                geoJson = root.toString(2).replace("\\/", "/"),
                geoIdentifier = geoId,
                textureHint = null,
                hasDoorBones = hasDoors
            )
        }.getOrNull()
    }

    fun convertBlockbenchModel(
        modId: String,
        modelName: String,
        rawJson: String
    ): ConvertedModelResult? {
        return runCatching {
            val src = JSONObject(rawJson)
            val res = src.optJSONObject("resolution")
            val texW = res?.optInt("width", 64) ?: 64
            val texH = res?.optInt("height", 64) ?: 64

            val embedded = linkedMapOf<String, ByteArray>()
            var firstTexHint: String? = null
            src.optJSONArray("textures")?.let { texArr ->
                for (i in 0 until texArr.length()) {
                    val t = texArr.optJSONObject(i) ?: continue
                    val tName = BedrockInteractiveGenerator.sanitizeId(
                        t.optString("name").substringBeforeLast('.').ifBlank { "${modelName}_tex_$i" }
                    )
                    val source = t.optString("source")
                    if (source.startsWith("data:image/png;base64,")) {
                        val b64 = source.substringAfter("base64,")
                        val decoded = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                        if (decoded != null && decoded.isNotEmpty()) {
                            embedded[tName] = decoded
                            if (firstTexHint == null) firstTexHint = tName
                        }
                    } else if (firstTexHint == null && tName.isNotBlank()) {
                        firstTexHint = tName
                    }
                }
            }

            val elementByUuid = mutableMapOf<String, JSONObject>()
            val elements = src.optJSONArray("elements") ?: return@runCatching null
            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val uuid = el.optString("uuid")
                if (uuid.isNotBlank()) elementByUuid[uuid] = el
            }

            val bounds = BoundsAccumulator()
            val bones = JSONArray()
            var hasDoors = false
            val rootCubes = JSONArray()
            val usedUuids = mutableSetOf<String>()

            fun cubeFromBbElement(el: JSONObject): JSONObject? {
                val from = el.optJSONArray("from") ?: return null
                val to = el.optJSONArray("to") ?: return null
                val fx = from.optDouble(0, 0.0)
                val fy = from.optDouble(1, 0.0)
                val fz = from.optDouble(2, 0.0)
                val tx = to.optDouble(0, fx)
                val ty = to.optDouble(1, fy)
                val tz = to.optDouble(2, fz)

                val sx = (tx - fx).coerceAtLeast(0.05)
                val sy = (ty - fy).coerceAtLeast(0.05)
                val sz = (tz - fz).coerceAtLeast(0.05)
                bounds.include(fx, fy, fz, fx + sx, fy + sy, fz + sz)

                val cube = JSONObject()
                    .put("origin", JSONArray().put(fx).put(fy).put(fz))
                    .put("size", JSONArray().put(sx).put(sy).put(sz))

                el.optJSONArray("origin")?.let { orig ->
                    if (orig.length() >= 3) {
                        cube.put("pivot", JSONArray().put(orig.optDouble(0)).put(orig.optDouble(1)).put(orig.optDouble(2)))
                    }
                }
                el.optJSONArray("rotation")?.let { rot ->
                    if (rot.length() >= 3 && (rot.optDouble(0) != 0.0 || rot.optDouble(1) != 0.0 || rot.optDouble(2) != 0.0)) {
                        cube.put("rotation", JSONArray().put(rot.optDouble(0)).put(rot.optDouble(1)).put(rot.optDouble(2)))
                    }
                }
                val inflate = el.optDouble("inflate", 0.0)
                if (inflate != 0.0) cube.put("inflate", inflate)

                val uvObj = convertBlockbenchFaces(el.optJSONObject("faces"))
                if (uvObj != null) {
                    cube.put("uv", uvObj)
                } else {
                    val uvOffset = el.optJSONArray("uv_offset")
                    cube.put("uv", uvOffset ?: JSONArray().put(0).put(0))
                }
                return cube
            }

            fun walkOutliner(arr: JSONArray, parentName: String?) {
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i)
                    when (item) {
                        is String -> {
                            val el = elementByUuid[item] ?: continue
                            usedUuids.add(item)
                            cubeFromBbElement(el)?.let { rootCubes.put(it) }
                        }
                        is JSONObject -> {
                            val boneName = BedrockInteractiveGenerator.sanitizeId(item.optString("name", "bone_$i"))
                            if (boneName.contains("door")) hasDoors = true
                            val bone = JSONObject().put("name", boneName)
                            if (parentName != null) bone.put("parent", parentName)
                            val origin = item.optJSONArray("origin") ?: JSONArray().put(0).put(0).put(0)
                            bone.put("pivot", JSONArray().put(origin.optDouble(0)).put(origin.optDouble(1)).put(origin.optDouble(2)))
                            val boneCubes = JSONArray()
                            val children = item.optJSONArray("children")
                            if (children != null) {
                                for (c in 0 until children.length()) {
                                    when (val child = children.opt(c)) {
                                        is String -> {
                                            val el = elementByUuid[child] ?: continue
                                            usedUuids.add(child)
                                            cubeFromBbElement(el)?.let { boneCubes.put(it) }
                                        }
                                        is JSONObject -> {
                                            walkOutliner(JSONArray().put(child), boneName)
                                        }
                                    }
                                }
                            }
                            if (boneCubes.length() > 0) bone.put("cubes", boneCubes)
                            bones.put(bone)
                        }
                    }
                }
            }

            src.optJSONArray("outliner")?.let { walkOutliner(it, null) }

            // Include any ungrouped elements into root
            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val uuid = el.optString("uuid")
                if (uuid.isNotBlank() && usedUuids.contains(uuid)) continue
                cubeFromBbElement(el)?.let { rootCubes.put(it) }
            }

            if (rootCubes.length() > 0) {
                bones.put(
                    0,
                    JSONObject()
                        .put("name", "root")
                        .put("pivot", JSONArray().put(0).put(0).put(0))
                        .put("cubes", rootCubes)
                )
            }
            if (bones.length() == 0) return@runCatching null

            val geoId = "geometry.$modId.$modelName"
            val desc = JSONObject()
                .put("identifier", geoId)
                .put("texture_width", texW)
                .put("texture_height", texH)
            applyVisibleBounds(desc, bounds)

            val root = JSONObject()
                .put("format_version", "1.12.0")
                .put(
                    "minecraft:geometry",
                    JSONArray().put(
                        JSONObject()
                            .put("description", desc)
                            .put("bones", bones)
                    )
                )

            ConvertedModelResult(
                geoJson = root.toString(2).replace("\\/", "/"),
                geoIdentifier = geoId,
                textureHint = firstTexHint,
                embeddedTextures = embedded,
                hasDoorBones = hasDoors
            )
        }.getOrNull()
    }

    fun convertJavaModelToBedrockGeo(
        modId: String,
        modelName: String,
        rawJson: String,
        isItemModel: Boolean,
        fallbackTexSize: Pair<Int, Int>? = null
    ): ConvertedModelResult? {
        return runCatching {
            val src = JSONObject(rawJson)
            val texHint = extractJavaTextureHint(src)
            val parent = src.optString("parent")
            val elements = src.optJSONArray("elements")

            // Do NOT convert flat 2D item/generated models into ugly 16x16x16 cubes!
            if (elements == null || elements.length() == 0) {
                if (isItemModel || PLACEHOLDER_CUBE_PARENTS.contains(parent.lowercase())) {
                    return@runCatching null
                }
                return@runCatching null
            }

            val texSizeArr = src.optJSONArray("texture_size")
            val texW = texSizeArr?.optInt(0, fallbackTexSize?.first ?: 16) ?: (fallbackTexSize?.first ?: 16)
            val texH = texSizeArr?.optInt(1, fallbackTexSize?.second ?: 16) ?: (fallbackTexSize?.second ?: 16)

            val scaleU = texW / 16.0
            val scaleV = texH / 16.0

            val cubes = JSONArray()
            val bounds = BoundsAccumulator()

            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val from = el.optJSONArray("from") ?: continue
                val to = el.optJSONArray("to") ?: continue
                val fx = from.optDouble(0, 0.0) - 8.0
                val fy = from.optDouble(1, 0.0)
                val fz = from.optDouble(2, 0.0) - 8.0
                val tx = to.optDouble(0, 16.0) - 8.0
                val ty = to.optDouble(1, 16.0)
                val tz = to.optDouble(2, 16.0) - 8.0

                val sx = (tx - fx).coerceAtLeast(0.05)
                val sy = (ty - fy).coerceAtLeast(0.05)
                val sz = (tz - fz).coerceAtLeast(0.05)
                bounds.include(fx, fy, fz, fx + sx, fy + sy, fz + sz)

                val cubeObj = JSONObject()
                    .put("origin", JSONArray().put(fx).put(fy).put(fz))
                    .put("size", JSONArray().put(sx).put(sy).put(sz))

                el.optJSONObject("rotation")?.let { rot ->
                    val angle = rot.optDouble("angle", 0.0)
                    val axis = rot.optString("axis", "y")
                    val origin = rot.optJSONArray("origin")
                    if (angle != 0.0) {
                        // Bedrock uses opposite rotation sign for X/Y in 1.12.0 compared to Java
                        val rx = if (axis == "x") -angle else 0.0
                        val ry = if (axis == "y") -angle else 0.0
                        val rz = if (axis == "z") angle else 0.0
                        cubeObj.put("rotation", JSONArray().put(rx).put(ry).put(rz))
                        if (origin != null && origin.length() >= 3) {
                            cubeObj.put(
                                "pivot",
                                JSONArray()
                                    .put(origin.optDouble(0, 8.0) - 8.0)
                                    .put(origin.optDouble(1, 0.0))
                                    .put(origin.optDouble(2, 8.0) - 8.0)
                            )
                        }
                    }
                }

                val faces = el.optJSONObject("faces")
                if (faces != null && faces.length() > 0) {
                    val uvObj = JSONObject()
                    val faceKeys = faces.keys()
                    while (faceKeys.hasNext()) {
                        val faceName = faceKeys.next()
                        val faceData = faces.optJSONObject(faceName) ?: continue
                        val uvArr = faceData.optJSONArray("uv")
                        if (uvArr != null && uvArr.length() >= 4) {
                            val u0 = uvArr.optDouble(0, 0.0) * scaleU
                            val v0 = uvArr.optDouble(1, 0.0) * scaleV
                            val u1 = uvArr.optDouble(2, 16.0) * scaleU
                            val v1 = uvArr.optDouble(3, 16.0) * scaleV
                            val minU = min(u0, u1)
                            val minV = min(v0, v1)
                            val du = abs(u1 - u0).coerceAtLeast(0.1)
                            val dv = abs(v1 - v0).coerceAtLeast(0.1)
                            uvObj.put(
                                faceName,
                                JSONObject()
                                    .put("uv", JSONArray().put(minU).put(minV))
                                    .put("uv_size", JSONArray().put(du).put(dv))
                            )
                        }
                    }
                    if (uvObj.length() > 0) {
                        cubeObj.put("uv", uvObj)
                    } else {
                        cubeObj.put("uv", JSONArray().put(0).put(0))
                    }
                } else {
                    cubeObj.put("uv", JSONArray().put(0).put(0))
                }

                cubes.put(cubeObj)
            }

            if (cubes.length() == 0) return@runCatching null

            val geoId = "geometry.$modId.$modelName"
            val desc = JSONObject()
                .put("identifier", geoId)
                .put("texture_width", texW)
                .put("texture_height", texH)
            applyVisibleBounds(desc, bounds)

            val root = JSONObject()
                .put("format_version", "1.12.0")
                .put(
                    "minecraft:geometry",
                    JSONArray().put(
                        JSONObject()
                            .put("description", desc)
                            .put(
                                "bones",
                                JSONArray().put(
                                    JSONObject()
                                        .put("name", "root")
                                        .put("pivot", JSONArray().put(0).put(0).put(0))
                                        .put("cubes", cubes)
                                )
                            )
                    )
                )

            ConvertedModelResult(
                geoJson = root.toString(2).replace("\\/", "/"),
                geoIdentifier = geoId,
                textureHint = texHint
            )
        }.getOrNull()
    }

    /**
     * Converts Wavefront .obj vehicle / prop meshes (used by MTS, Immersive Vehicles, Forge mods)
     * into accurate voxelized Bedrock geometry cuboids preserving silhouette & named parts (doors/wheels).
     */
    fun convertObjToBedrockGeo(
        modId: String,
        modelName: String,
        objText: String
    ): ConvertedModelResult? {
        return runCatching {
            val vertices = mutableListOf<Triple<Double, Double, Double>>()
            val groups = linkedMapOf<String, MutableList<Int>>()
            var currentGroup = "root"
            groups[currentGroup] = mutableListOf()

            objText.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                when {
                    line.startsWith("v ") -> {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            val x = parts[1].toDoubleOrNull() ?: return@forEach
                            val y = parts[2].toDoubleOrNull() ?: return@forEach
                            val z = parts[3].toDoubleOrNull() ?: return@forEach
                            vertices.add(Triple(x, y, z))
                        }
                    }
                    line.startsWith("o ") || line.startsWith("g ") -> {
                        val name = BedrockInteractiveGenerator.sanitizeId(line.substring(2).trim())
                        if (name.isNotBlank()) {
                            currentGroup = name
                            groups.getOrPut(currentGroup) { mutableListOf() }
                        }
                    }
                    line.startsWith("f ") -> {
                        val parts = line.split(Regex("\\s+")).drop(1)
                        val list = groups.getOrPut(currentGroup) { mutableListOf() }
                        parts.forEach { token ->
                            val idx = token.substringBefore('/').toIntOrNull() ?: return@forEach
                            val resolved = if (idx < 0) vertices.size + idx else idx - 1
                            if (resolved in vertices.indices) list.add(resolved)
                        }
                    }
                }
            }

            if (vertices.isEmpty()) return@runCatching null

            // Convert meters -> Bedrock pixels (1 block = 16 px)
            val bones = JSONArray()
            val bounds = BoundsAccumulator()
            var hasDoors = false

            for ((groupName, indices) in groups.entries.take(48)) {
                if (indices.isEmpty()) continue
                var minX = Double.MAX_VALUE
                var minY = Double.MAX_VALUE
                var minZ = Double.MAX_VALUE
                var maxX = -Double.MAX_VALUE
                var maxY = -Double.MAX_VALUE
                var maxZ = -Double.MAX_VALUE
                for (idx in indices) {
                    val v = vertices[idx]
                    minX = min(minX, v.first * 16.0)
                    minY = min(minY, v.second * 16.0)
                    minZ = min(minZ, v.third * 16.0)
                    maxX = max(maxX, v.first * 16.0)
                    maxY = max(maxY, v.second * 16.0)
                    maxZ = max(maxZ, v.third * 16.0)
                }
                val sx = (maxX - minX).coerceAtLeast(0.5)
                val sy = (maxY - minY).coerceAtLeast(0.5)
                val sz = (maxZ - minZ).coerceAtLeast(0.5)
                bounds.include(minX, minY, minZ, minX + sx, minY + sy, minZ + sz)

                val cleanBone = if (groupName.contains("door") && !hasDoors) {
                    hasDoors = true
                    groupName
                } else {
                    groupName
                }
                val pivotX = if (cleanBone.contains("left")) maxX else minX
                val cube = JSONObject()
                    .put("origin", JSONArray().put(minX).put(minY).put(minZ))
                    .put("size", JSONArray().put(sx).put(sy).put(sz))
                    .put("uv", JSONArray().put(0).put(0))

                bones.put(
                    JSONObject()
                        .put("name", cleanBone)
                        .put("pivot", JSONArray().put(pivotX).put(minY + sy * 0.5).put((minZ + maxZ) * 0.5))
                        .put("cubes", JSONArray().put(cube))
                )
            }

            if (bones.length() == 0) return@runCatching null

            val geoId = "geometry.$modId.$modelName"
            val desc = JSONObject()
                .put("identifier", geoId)
                .put("texture_width", 64)
                .put("texture_height", 64)
            applyVisibleBounds(desc, bounds)

            val root = JSONObject()
                .put("format_version", "1.12.0")
                .put(
                    "minecraft:geometry",
                    JSONArray().put(
                        JSONObject()
                            .put("description", desc)
                            .put("bones", bones)
                    )
                )

            ConvertedModelResult(
                geoJson = root.toString(2).replace("\\/", "/"),
                geoIdentifier = geoId,
                textureHint = null,
                hasDoorBones = hasDoors
            )
        }.getOrNull()
    }

    /**
     * Generates a detailed Blockbench-style articulated sports/utility car chassis with separate
     * swinging door bones (`door_left`, `door_right`), spinning wheel bones (`wheel_*`),
     * windshield, hood, cabin, headlights, taillights, spoiler, and clean per-face UVs.
     */
    fun buildDetailedCarGeo(modId: String): String {
        fun box(ox: Double, oy: Double, oz: Double, sx: Double, sy: Double, sz: Double, u: Int, v: Int): JSONObject =
            JSONObject()
                .put("origin", JSONArray().put(ox).put(oy).put(oz))
                .put("size", JSONArray().put(sx).put(sy).put(sz))
                .put("uv", JSONArray().put(u).put(v))

        fun boxFaces(
            ox: Double, oy: Double, oz: Double,
            sx: Double, sy: Double, sz: Double,
            uvX: Int, uvY: Int, uvW: Int = 8, uvH: Int = 8,
            rotX: Double = 0.0, rotPivot: Triple<Double, Double, Double>? = null
        ): JSONObject {
            val faceObj = JSONObject()
            listOf("north", "south", "east", "west", "up", "down").forEach { face ->
                faceObj.put(
                    face,
                    JSONObject()
                        .put("uv", JSONArray().put(uvX).put(uvY))
                        .put("uv_size", JSONArray().put(uvW).put(uvH))
                )
            }
            return JSONObject()
                .put("origin", JSONArray().put(ox).put(oy).put(oz))
                .put("size", JSONArray().put(sx).put(sy).put(sz))
                .put("uv", faceObj).also { obj ->
                    if (rotX != 0.0 && rotPivot != null) {
                        obj.put("rotation", JSONArray().put(rotX).put(0).put(0))
                        obj.put("pivot", JSONArray().put(rotPivot.first).put(rotPivot.second).put(rotPivot.third))
                    }
                }
        }

        // Paint palette regions on our 64x64 texture:
        // (0,0)-(32,32): main body paint
        // (32,0)-(64,16): tinted glass windshield
        // (32,16)-(48,32): tire rubber
        // (48,16)-(64,32): alloy rim / silver trim
        // (0,32)-(16,48): headlights (warm white/yellow)
        // (16,32)-(32,48): taillights (red)
        // (32,32)-(64,64): dark interior / grille / chassis
        val bones = JSONArray().apply {
            put(
                JSONObject()
                    .put("name", "root")
                    .put("pivot", JSONArray().put(0).put(0).put(0))
                    .put(
                        "cubes",
                        JSONArray().apply {
                            // Underbody frame
                            put(boxFaces(-13.0, 3.0, -25.0, 26.0, 3.0, 50.0, 36, 36))
                            // Front bumper & grille
                            put(boxFaces(-14.0, 4.0, -26.0, 28.0, 6.0, 4.0, 4, 4))
                            put(boxFaces(-8.0, 4.5, -26.5, 16.0, 3.5, 1.0, 36, 36))
                            // Rear bumper & diffuser
                            put(boxFaces(-14.0, 4.0, 22.0, 28.0, 6.0, 4.0, 4, 4))
                            // Hood (sloped slightly)
                            put(boxFaces(-13.5, 9.5, -24.0, 27.0, 2.5, 15.0, 4, 4, rotX = 4.0, rotPivot = Triple(0.0, 10.0, -10.0)))
                            // Front fenders left/right
                            put(boxFaces(-14.0, 6.0, -22.0, 3.0, 5.0, 13.0, 4, 4))
                            put(boxFaces(11.0, 6.0, -22.0, 3.0, 5.0, 13.0, 4, 4))
                            // Rear trunk & fenders
                            put(boxFaces(-13.5, 6.0, 10.0, 27.0, 6.5, 14.0, 4, 4))
                            // Cabin floor & seats
                            put(boxFaces(-12.0, 6.0, -9.0, 24.0, 1.0, 19.0, 36, 36))
                            put(boxFaces(-9.5, 7.0, -2.0, 7.0, 7.0, 6.0, 36, 36)) // driver seat
                            put(boxFaces(2.5, 7.0, -2.0, 7.0, 7.0, 6.0, 36, 36))  // passenger seat
                            // Roof & pillars
                            put(boxFaces(-11.5, 19.5, -4.0, 23.0, 1.8, 16.0, 4, 4))
                            // Windshield (angled glass)
                            put(boxFaces(-11.0, 12.0, -10.0, 22.0, 9.0, 1.5, 36, 4, rotX = -32.0, rotPivot = Triple(0.0, 12.0, -10.0)))
                            // Rear window
                            put(boxFaces(-11.0, 12.5, 11.5, 22.0, 8.0, 1.5, 36, 4, rotX = 28.0, rotPivot = Triple(0.0, 12.5, 11.5)))
                            // Headlights
                            put(boxFaces(-12.5, 7.5, -26.3, 5.0, 2.5, 1.0, 4, 36))
                            put(boxFaces(7.5, 7.5, -26.3, 5.0, 2.5, 1.0, 4, 36))
                            // Taillights
                            put(boxFaces(-12.5, 8.0, 25.4, 5.5, 2.5, 1.0, 20, 36))
                            put(boxFaces(7.0, 8.0, 25.4, 5.5, 2.5, 1.0, 20, 36))
                            // Rear spoiler
                            put(boxFaces(-11.5, 12.5, 21.5, 2.0, 4.0, 2.5, 50, 18))
                            put(boxFaces(9.5, 12.5, 21.5, 2.0, 4.0, 2.5, 50, 18))
                            put(boxFaces(-13.5, 16.0, 20.5, 27.0, 1.2, 4.5, 4, 4))
                            // Dashboard & steering wheel
                            put(boxFaces(-11.0, 9.5, -9.5, 22.0, 3.0, 3.0, 36, 36))
                            put(boxFaces(-7.5, 11.0, -6.5, 3.5, 3.5, 1.0, 50, 18))
                        }
                    )
            )

            // Articulated left door (pivots from front hinge!)
            put(
                JSONObject()
                    .put("name", "door_left")
                    .put("parent", "root")
                    .put("pivot", JSONArray().put(-13.5).put(9.0).put(-9.0))
                    .put(
                        "cubes",
                        JSONArray().apply {
                            put(boxFaces(-14.0, 6.0, -9.0, 1.5, 6.5, 19.0, 4, 4))
                            put(boxFaces(-13.5, 12.5, -5.0, 1.0, 6.5, 13.0, 36, 4)) // side window
                            put(boxFaces(-14.4, 10.5, 4.0, 0.6, 1.0, 3.0, 50, 18))  // door handle
                        }
                    )
            )

            // Articulated right door (pivots from front hinge!)
            put(
                JSONObject()
                    .put("name", "door_right")
                    .put("parent", "root")
                    .put("pivot", JSONArray().put(13.5).put(9.0).put(-9.0))
                    .put(
                        "cubes",
                        JSONArray().apply {
                            put(boxFaces(12.5, 6.0, -9.0, 1.5, 6.5, 19.0, 4, 4))
                            put(boxFaces(12.5, 12.5, -5.0, 1.0, 6.5, 13.0, 36, 4)) // side window
                            put(boxFaces(13.8, 10.5, 4.0, 0.6, 1.0, 3.0, 50, 18))  // door handle
                        }
                    )
            )

            // Four spinning wheels with tires + alloy rims
            val wheelDefs = listOf(
                Triple("wheel_fl", -14.8, -16.0),
                Triple("wheel_fr", 11.3, -16.0),
                Triple("wheel_bl", -14.8, 15.0),
                Triple("wheel_br", 11.3, 15.0)
            )
            wheelDefs.forEach { (wName, wx, wz) ->
                val rimX = if (wx < 0) wx - 0.3 else wx + 3.0
                put(
                    JSONObject()
                        .put("name", wName)
                        .put("parent", "root")
                        .put("pivot", JSONArray().put(wx + 1.75).put(4.5).put(wz + 4.5))
                        .put(
                            "cubes",
                            JSONArray().apply {
                                put(boxFaces(wx, 0.0, wz, 3.5, 9.0, 9.0, 34, 18))
                                put(boxFaces(rimX, 2.0, wz + 2.0, 0.8, 5.0, 5.0, 50, 18))
                            }
                        )
                )
            }
        }

        return JSONObject()
            .put("format_version", "1.12.0")
            .put(
                "minecraft:geometry",
                JSONArray().put(
                    JSONObject()
                        .put(
                            "description",
                            JSONObject()
                                .put("identifier", "geometry.$modId.vehicle_chassis")
                                .put("texture_width", 64)
                                .put("texture_height", 64)
                                .put("visible_bounds_width", 4.5)
                                .put("visible_bounds_height", 2.5)
                                .put("visible_bounds_offset", JSONArray().put(0).put(1.0).put(0))
                        )
                        .put("bones", bones)
                )
            )
            .toString(2)
            .replace("\\/", "/")
    }

    /**
     * Generates a crisp 64x64 RGBA PNG matching the UV zones of [buildDetailedCarGeo]
     * so fallback vehicles ALWAYS look like realistic painted cars instead of flat cubes.
     */
    fun generateCarTexturePng(paintRgb: Int = 0xE11D48): ByteArray {
        val size = 64
        val pixels = ByteArray(size * (size * 4 + 1))

        fun shade(rgb: Int, factor: Double): Triple<Int, Int, Int> {
            val r = (((rgb shr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
            val g = (((rgb shr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
            val b = ((rgb and 0xFF) * factor).toInt().coerceIn(0, 255)
            return Triple(r, g, b)
        }

        for (y in 0 until size) {
            val rowStart = y * (size * 4 + 1)
            pixels[rowStart] = 0 // PNG filter none
            for (x in 0 until size) {
                val color = when {
                    x < 32 && y < 32 -> {
                        // Glossy body paint with metallic gradient highlight
                        val sheen = 0.88 + 0.16 * (1.0 - (y / 32.0))
                        if ((x + y) % 16 == 0) shade(paintRgb, sheen * 0.94) else shade(paintRgb, sheen)
                    }
                    x >= 32 && y < 16 -> {
                        // Tinted windshield glass with diagonal glare
                        val glare = (x - 32) - y in 6..9
                        if (glare) Triple(186, 230, 253) else Triple(30, 58, 95)
                    }
                    x in 32..47 && y in 16..31 -> {
                        // Tire tread rubber
                        if (y % 3 == 0) Triple(20, 20, 24) else Triple(34, 34, 40)
                    }
                    x >= 48 && y in 16..31 -> {
                        // Brushed alloy rim / chrome trim
                        if ((x + y) % 4 == 0) Triple(226, 232, 240) else Triple(148, 163, 184)
                    }
                    x < 16 && y in 32..47 -> {
                        // Headlights (warm LED white)
                        Triple(254, 249, 195)
                    }
                    x in 16..31 && y in 32..47 -> {
                        // Taillights (crimson LED)
                        Triple(239, 68, 68)
                    }
                    else -> {
                        // Dark chassis / leather interior
                        if ((x + y) % 2 == 0) Triple(30, 34, 42) else Triple(42, 48, 58)
                    }
                }
                val idx = rowStart + 1 + x * 4
                pixels[idx] = color.first.toByte()
                pixels[idx + 1] = color.second.toByte()
                pixels[idx + 2] = color.third.toByte()
                pixels[idx + 3] = 0xFF.toByte()
            }
        }

        val deflated = ByteArrayOutputStream().also { baos ->
            DeflaterOutputStream(baos).use { it.write(pixels) }
        }.toByteArray()

        fun chunk(type: String, data: ByteArray): ByteArray {
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            val out = ByteArrayOutputStream()
            out.write(ByteBuffer.allocate(4).putInt(data.size).array())
            out.write(typeBytes)
            out.write(data)
            val crc = CRC32()
            crc.update(typeBytes)
            crc.update(data)
            out.write(ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
            return out.toByteArray()
        }

        val ihdr = ByteBuffer.allocate(13)
            .putInt(size).putInt(size).put(8).put(6).put(0).put(0).put(0).array()
        return ByteArrayOutputStream().apply {
            write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
            write(chunk("IHDR", ihdr))
            write(chunk("IDAT", deflated))
            write(chunk("IEND", ByteArray(0)))
        }.toByteArray()
    }

    private fun extractJavaTextureHint(src: JSONObject): String? {
        val textures = src.optJSONObject("textures") ?: return null
        val preferred = listOf("0", "all", "body", "texture", "layer0", "particle")
        for (key in preferred) {
            val v = textures.optString(key)
            if (v.isNotBlank() && !v.startsWith("#")) {
                return BedrockInteractiveGenerator.sanitizeId(v.substringAfterLast('/'))
            }
        }
        val keys = textures.keys()
        while (keys.hasNext()) {
            val v = textures.optString(keys.next())
            if (v.isNotBlank() && !v.startsWith("#")) {
                return BedrockInteractiveGenerator.sanitizeId(v.substringAfterLast('/'))
            }
        }
        return null
    }

    private fun convertBlockbenchFaces(faces: JSONObject?): JSONObject? {
        if (faces == null || faces.length() == 0) return null
        val out = JSONObject()
        val keys = faces.keys()
        while (keys.hasNext()) {
            val face = keys.next()
            val obj = faces.optJSONObject(face) ?: continue
            val uv = obj.optJSONArray("uv") ?: continue
            if (uv.length() >= 4) {
                val u0 = uv.optDouble(0)
                val v0 = uv.optDouble(1)
                val u1 = uv.optDouble(2)
                val v1 = uv.optDouble(3)
                out.put(
                    face,
                    JSONObject()
                        .put("uv", JSONArray().put(min(u0, u1)).put(min(v0, v1)))
                        .put("uv_size", JSONArray().put(abs(u1 - u0).coerceAtLeast(0.1)).put(abs(v1 - v0).coerceAtLeast(0.1)))
                )
            }
        }
        return if (out.length() > 0) out else null
    }

    private fun applyVisibleBounds(desc: JSONObject, bounds: BoundsAccumulator) {
        if (!bounds.valid) {
            desc.put("visible_bounds_width", 3)
            desc.put("visible_bounds_height", 3)
            desc.put("visible_bounds_offset", JSONArray().put(0).put(1).put(0))
            return
        }
        val w = ceil(max(bounds.maxX - bounds.minX, bounds.maxZ - bounds.minZ) / 16.0).coerceIn(1.5, 16.0)
        val h = ceil((bounds.maxY - bounds.minY) / 16.0).coerceIn(1.5, 16.0)
        val midY = floor(((bounds.minY + bounds.maxY) / 2.0) / 16.0 * 10.0) / 10.0
        desc.put("visible_bounds_width", w)
        desc.put("visible_bounds_height", h)
        desc.put("visible_bounds_offset", JSONArray().put(0).put(midY.coerceAtLeast(0.5)).put(0))
    }

    private class BoundsAccumulator {
        var valid = false
        var minX = Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var minZ = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        var maxZ = -Double.MAX_VALUE

        fun include(x0: Double, y0: Double, z0: Double, x1: Double, y1: Double, z1: Double) {
            valid = true
            minX = min(minX, min(x0, x1))
            minY = min(minY, min(y0, y1))
            minZ = min(minZ, min(z0, z1))
            maxX = max(maxX, max(x0, x1))
            maxY = max(maxY, max(y0, y1))
            maxZ = max(maxZ, max(z0, z1))
        }
    }
}
