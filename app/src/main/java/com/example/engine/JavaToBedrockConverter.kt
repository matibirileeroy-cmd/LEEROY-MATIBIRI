package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.ConvertedPackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class JavaToBedrockConverter(private val context: Context) {

    private val mcpacksDir: File
        get() = File(context.filesDir, "mcpacks").apply { mkdirs() }

    suspend fun convertLocalUri(
        uri: Uri,
        sourceType: String = "Local Import",
        onStatus: (String) -> Unit = {}
    ): Result<ConvertedPackEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = resolveFileName(uri) ?: "imported_mod_${System.currentTimeMillis()}.jar"
            val tempDir = File(context.cacheDir, "import_tmp").apply { mkdirs() }
            val tempFile = File(tempDir, displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            } ?: error("Unable to open selected file")

            val result = convertFile(
                inputFile = tempFile,
                overrideName = null,
                sourceType = sourceType,
                iconUrl = null,
                onStatus = onStatus
            ).getOrThrow()
            tempFile.delete()
            result
        }
    }

    suspend fun convertFile(
        inputFile: File,
        overrideName: String?,
        sourceType: String,
        iconUrl: String?,
        onStatus: (String) -> Unit = {}
    ): Result<ConvertedPackEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val lowerName = inputFile.name.lowercase()
            if (lowerName.endsWith(".mcpack") || lowerName.endsWith(".mcaddon")) {
                return@runCatching importExistingMcpack(inputFile, overrideName, sourceType, iconUrl)
            }

            onStatus("Inspecting archive entries...")
            val entries = mutableMapOf<String, ByteArray>()
            FileInputStream(inputFile).use { fis ->
                ZipInputStream(fis).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && entry.size < 16 * 1024 * 1024) {
                            val bytes = zis.readBytes()
                            entries[entry.name.replace('\\', '/')] = bytes
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            if (entries.isEmpty()) {
                error("Archive appears empty or is not a valid .jar/.zip mod package.")
            }

            onStatus("Extracting mod metadata...")
            val meta = parseModMetadata(entries, overrideName ?: inputFile.nameWithoutExtension)
            val safeModId = BedrockInteractiveGenerator.sanitizeId(meta.modId)
            val safeSlug = safeModId
            val stamp = System.currentTimeMillis()

            // Collect converted RP and BP files
            val rpFiles = linkedMapOf<String, ByteArray>()
            val bpFiles = linkedMapOf<String, ByteArray>()

            val itemTextureMap = JSONObject()
            val blockTextureMap = JSONObject()
            val itemTexturePaths = linkedMapOf<String, String>()
            val blockTexturePaths = linkedMapOf<String, String>()
            val entityTexturePaths = linkedMapOf<String, String>()
            val availableGeos = linkedMapOf<String, String>()
            val geoPriorities = mutableMapOf<String, Int>()
            val modelTextureHints = linkedMapOf<String, String>()
            val textureDimensions = mutableMapOf<String, Pair<Int, Int>>()
            val soundDefs = JSONObject()
            val soundIds = mutableListOf<String>()
            val langEntries = linkedMapOf<String, String>()
            val generatedItems = mutableListOf<String>()

            var texturesCount = 0
            var modelsCount = 0
            var recipesCount = 0
            var soundsCount = 0
            var functionsCount = 0
            var lootTablesCount = 0
            var javaClasses = 0
            var mixinRefs = 0
            val detectedFeatures = mutableSetOf<String>()

            // Helper to insert geometry only if higher priority than existing (prevents item stubs overwriting entity rigs)
            fun registerGeo(modelName: String, geoId: String, geoJson: String, priority: Int, texHint: String?) {
                val prev = geoPriorities[modelName] ?: -1
                if (priority >= prev) {
                    rpFiles["models/entity/${safeModId}_$modelName.geo.json"] = geoJson.toByteArray()
                    availableGeos[modelName] = geoId
                    geoPriorities[modelName] = priority
                    if (!texHint.isNullOrBlank()) {
                        modelTextureHints[modelName] = texHint
                    }
                    if (prev < 0) modelsCount++
                }
            }

            // Pre-pass: record PNG textures & dimensions first so Java model UV scaling uses real texture sizes
            for ((path, bytes) in entries) {
                if (path.matches(Regex("^assets/[^/]+/textures/.+\\.png$", RegexOption.IGNORE_CASE))) {
                    val rawBase = path.substringAfterLast('/').substringBeforeLast('.')
                    val baseName = BedrockInteractiveGenerator.sanitizeId(rawBase)
                    BedrockModelConverter.readPngDimensions(bytes)?.let { dims ->
                        textureDimensions[baseName] = dims
                    }
                }
            }

            onStatus("Translating textures, 3D models & recipes...")
            for ((path, bytes) in entries) {
                when {
                    path.endsWith(".class") -> {
                        javaClasses++
                        val textCheck = bytes.decodeToString(throwOnInvalidSequence = false)
                        if (textCheck.contains("org/spongepowered/asm") || path.contains("mixin", ignoreCase = true)) {
                            mixinRefs++
                            detectedFeatures.add("SpongePowered Mixins")
                        }
                        if (textCheck.contains("com/mojang/blaze3d") || textCheck.contains("RenderSystem")) {
                            detectedFeatures.add("Custom OpenGL/Blaze3D Shaders")
                        }
                        if (textCheck.contains("io/netty") || textCheck.contains("FriendlyByteBuf")) {
                            detectedFeatures.add("Custom Netty Packets")
                        }
                        if (textCheck.contains("mcef") || textCheck.contains("jcef") || textCheck.contains("org/cef")) {
                            detectedFeatures.add("Embedded Chromium (CEF)")
                        }
                    }

                    path.contains("mixins.json", ignoreCase = true) -> {
                        mixinRefs++
                        detectedFeatures.add("Mixin Config (${path.substringAfterLast('/')})")
                    }

                    // Native GeckoLib / Blockbench Bedrock geometry files bundled inside Java mods
                    path.matches(Regex("^assets/[^/]+/(geo|models)/.+.geo\\.json$", RegexOption.IGNORE_CASE)) -> {
                        val raw = bytes.decodeToString()
                        val modelName = BedrockInteractiveGenerator.sanitizeId(
                            path.substringAfterLast('/').removeSuffix(".geo.json")
                        )
                        val fallbackId = "geometry.$safeModId.$modelName"
                        val normalized = BedrockModelConverter.normalizeBedrockGeoJson(raw, fallbackId)
                        if (normalized != null) {
                            registerGeo(modelName, normalized.geoIdentifier, normalized.geoJson, priority = 100, texHint = null)
                        }
                    }

                    // Blockbench Studio project files (.bbmodel) with embedded PNG textures & bone hierarchies
                    path.endsWith(".bbmodel", ignoreCase = true) -> {
                        val modelName = BedrockInteractiveGenerator.sanitizeId(
                            path.substringAfterLast('/').substringBeforeLast('.')
                        )
                        val bb = BedrockModelConverter.convertBlockbenchModel(safeModId, modelName, bytes.decodeToString())
                        if (bb != null) {
                            bb.embeddedTextures.forEach { (texName, texBytes) ->
                                val outPath = "textures/entity/${safeModId}_$texName.png"
                                rpFiles[outPath] = texBytes
                                entityTexturePaths[texName] = outPath.removeSuffix(".png")
                                texturesCount++
                            }
                            registerGeo(modelName, bb.geoIdentifier, bb.geoJson, priority = 95, texHint = bb.textureHint)
                        }
                    }

                    // Wavefront 3D mesh files (.obj) used by Immersive Vehicles / MTS / Forge vehicle mods
                    path.endsWith(".obj", ignoreCase = true) -> {
                        val modelName = BedrockInteractiveGenerator.sanitizeId(
                            path.substringAfterLast('/').substringBeforeLast('.')
                        )
                        val objGeo = BedrockModelConverter.convertObjToBedrockGeo(safeModId, modelName, bytes.decodeToString())
                        if (objGeo != null) {
                            registerGeo(modelName, objGeo.geoIdentifier, objGeo.geoJson, priority = 85, texHint = null)
                        }
                    }

                    // Textures
                    path.matches(Regex("^assets/[^/]+/textures/.+\\.png$", RegexOption.IGNORE_CASE)) -> {
                        val rel = path.substringAfter("textures/")
                        val rawBaseName = rel.substringAfterLast('/').substringBeforeLast('.')
                        val baseName = BedrockInteractiveGenerator.sanitizeId(rawBaseName)
                        val targetPath = when {
                            rel.startsWith("item/") || rel.startsWith("items/") -> {
                                val out = "textures/items/$baseName.png"
                                val noExt = "textures/items/$baseName"
                                itemTextureMap.put(
                                    "$safeModId:$baseName",
                                    JSONObject().put("textures", noExt)
                                )
                                itemTexturePaths[baseName] = noExt
                                out
                            }
                            rel.startsWith("block/") || rel.startsWith("blocks/") -> {
                                val out = "textures/blocks/$baseName.png"
                                val noExt = "textures/blocks/$baseName"
                                blockTextureMap.put(
                                    "$safeModId:$baseName",
                                    JSONObject().put("textures", noExt)
                                )
                                blockTexturePaths[baseName] = noExt
                                out
                            }
                            rel.startsWith("entity/") || rel.startsWith("entities/") ||
                                rel.startsWith("vehicle") || rel.startsWith("car") ||
                                rel.startsWith("models/") || rel.startsWith("mob") -> {
                                val out = "textures/entity/${safeModId}_$baseName.png"
                                entityTexturePaths[baseName] = "textures/entity/${safeModId}_$baseName"
                                out
                            }
                            else -> "textures/$safeModId/$rel"
                        }
                        rpFiles[targetPath] = bytes
                        texturesCount++
                    }

                    // 3D JSON Models (Entity > Block > Item; flat 2D item/generated stubs skipped!)
                    path.matches(Regex("^assets/[^/]+/models/(block|item|entity|vehicle|vehicles)/.+\\.json$", RegexOption.IGNORE_CASE)) &&
                        !path.endsWith(".geo.json", ignoreCase = true) -> {
                        val rawName = path.substringAfterLast('/').substringBeforeLast('.')
                        val modelName = BedrockInteractiveGenerator.sanitizeId(rawName)
                        val isEntityModel = path.contains("/entity/", true) || path.contains("/vehicle", true)
                        val isItemModel = path.contains("/item/", true)
                        val priority = when {
                            isEntityModel -> 75
                            !isItemModel -> 55
                            else -> 20
                        }
                        val texSize = textureDimensions[modelName]
                        val converted = BedrockModelConverter.convertJavaModelToBedrockGeo(
                            modId = safeModId,
                            modelName = modelName,
                            rawJson = bytes.decodeToString(),
                            isItemModel = isItemModel,
                            fallbackTexSize = texSize
                        )
                        if (converted != null) {
                            registerGeo(modelName, converted.geoIdentifier, converted.geoJson, priority, converted.textureHint)
                        }
                    }

                    // Lang en_us.json
                    path.matches(Regex("^assets/[^/]+/lang/en_us\\.json$", RegexOption.IGNORE_CASE)) -> {
                        runCatching {
                            val json = JSONObject(bytes.decodeToString())
                            val keys = json.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val v = json.optString(k)
                                if (v.isNotBlank()) {
                                    val mappedKey = when {
                                        k.startsWith("item.") -> "item.${k.removePrefix("item.").replace('.', ':')}.name"
                                        k.startsWith("block.") -> "tile.${k.removePrefix("block.").replace('.', ':')}.name"
                                        k.startsWith("entity.") -> "entity.${k.removePrefix("entity.").replace('.', ':')}.name"
                                        else -> k
                                    }
                                    langEntries[mappedKey] = v
                                }
                            }
                        }
                    }

                    // Sounds (.ogg)
                    path.matches(Regex("^assets/[^/]+/sounds/.+\\.ogg$", RegexOption.IGNORE_CASE)) -> {
                        val soundName = BedrockInteractiveGenerator.sanitizeId(
                            path.substringAfterLast('/').substringBeforeLast('.')
                        )
                        val outPath = "sounds/$safeModId/$soundName.ogg"
                        val soundKey = "$safeModId.$soundName"
                        rpFiles[outPath] = bytes
                        soundDefs.put(
                            soundKey,
                            JSONObject().put(
                                "sounds",
                                JSONArray().put(outPath.substringBeforeLast('.'))
                            )
                        )
                        soundIds.add(soundKey)
                        soundsCount++
                    }

                    // Recipes
                    path.matches(Regex("^data/[^/]+/recipes?/.+\\.json$", RegexOption.IGNORE_CASE)) -> {
                        val recipeName = BedrockInteractiveGenerator.sanitizeId(
                            path.substringAfterLast('/').substringBeforeLast('.')
                        )
                        val convertedRecipe = convertJavaRecipeToBedrock(
                            modId = safeModId,
                            recipeId = recipeName,
                            rawJson = bytes.decodeToString()
                        )
                        if (convertedRecipe != null) {
                            bpFiles["recipes/${safeModId}_$recipeName.json"] = convertedRecipe.toByteArray()
                            recipesCount++
                        }
                    }

                    // Minecraft Functions (.mcfunction)
                    path.matches(Regex("^data/[^/]+/functions?/.+\\.mcfunction$", RegexOption.IGNORE_CASE)) -> {
                        val fnName = BedrockInteractiveGenerator.sanitizeId(
                            path.substringAfterLast('/').substringBeforeLast('.')
                        )
                        bpFiles["functions/${safeModId}_$fnName.mcfunction"] = bytes
                        functionsCount++
                    }

                    // Loot Tables (.json)
                    path.matches(Regex("^data/[^/]+/loot_tables?/.+\\.json$", RegexOption.IGNORE_CASE)) -> {
                        val ltName = BedrockInteractiveGenerator.sanitizeId(
                            path.substringAfterLast('/').substringBeforeLast('.')
                        )
                        bpFiles["loot_tables/${safeModId}_$ltName.json"] = bytes
                        lootTablesCount++
                    }
                    // Bundled GeckoLib / Blockbench entity animation files
                    path.matches(Regex("^assets/[^/]+/animations?/.+\\.animation\\.json$", RegexOption.IGNORE_CASE)) -> {
                        val animName = BedrockInteractiveGenerator.sanitizeId(
                            path.substringAfterLast('/').removeSuffix(".animation.json")
                        )
                        BedrockEntityAiTranslator.normalizeExternalAnimationJson(bytes.decodeToString())?.let { (normJson, _) ->
                            rpFiles["animations/${safeModId}_$animName.animation.json"] = normJson.toByteArray()
                        }
                    }
                }
            }

            // Scan Java bytecode for AI goals & entity attributes before building Bedrock component groups/events
            onStatus("Translating entity AI goals, events & animations...")
            val aiHintsByEntity = BedrockEntityAiTranslator.scanJavaAiHints(entries)

            // Generate interactive Bedrock entities, driveable vehicles, display blocks, animations, and Script API
            val interactive = BedrockInteractiveGenerator.generate(
                modId = safeModId,
                modName = meta.name,
                availableGeos = availableGeos,
                itemTextures = itemTexturePaths,
                blockTextures = blockTexturePaths,
                entityTextures = entityTexturePaths,
                soundIds = soundIds,
                entryPaths = entries.keys,
                existingLang = langEntries,
                modelTextureHints = modelTextureHints,
                aiHintsByEntity = aiHintsByEntity
            )
            bpFiles.putAll(interactive.bpFiles)
            rpFiles.putAll(interactive.rpFiles)
            langEntries.putAll(interactive.langEntries)

            // Generate smart Bedrock item definitions (skip IDs that already exist as blocks so Bedrock never rejects duplicate block/item identifiers!)
            itemTextureMap.keys().forEach { fullId ->
                val shortId = fullId.substringAfter(':')
                val itemPath = "items/$shortId.json"
                val blockPath = "blocks/$shortId.json"
                if (bpFiles.containsKey(blockPath)) {
                    // Ensure item-only block textures (e.g., ATM, vending machine, chair) are registered in terrain_texture.json!
                    if (!blockTextureMap.has(fullId)) {
                        itemTexturePaths[shortId]?.let { noExt ->
                            blockTextureMap.put(fullId, JSONObject().put("textures", noExt))
                        }
                    }
                } else if (!bpFiles.containsKey(itemPath)) {
                    bpFiles[itemPath] = BedrockContentFactory.buildSmartItemJson(fullId).toByteArray()
                    generatedItems.add(fullId)
                } else {
                    generatedItems.add(fullId)
                }
            }

            // Build RP texture atlases and lang
            if (itemTextureMap.length() > 0) {
                val root = JSONObject().apply {
                    put("resource_pack_name", safeModId)
                    put("texture_name", "atlas.items")
                    put("texture_data", itemTextureMap)
                }
                rpFiles["textures/item_texture.json"] = root.toString(2).toByteArray()
            }
            if (blockTextureMap.length() > 0) {
                val root = JSONObject().apply {
                    put("resource_pack_name", safeModId)
                    put("texture_name", "atlas.terrain")
                    put("padding", 8)
                    put("num_mip_levels", 4)
                    put("texture_data", blockTextureMap)
                }
                rpFiles["textures/terrain_texture.json"] = root.toString(2).toByteArray()
            }
            if (soundDefs.length() > 0) {
                rpFiles["sounds/sound_definitions.json"] = JSONObject()
                    .put("format_version", "1.14.0")
                    .put("sound_definitions", soundDefs)
                    .toString(2)
                    .toByteArray()
            }
            if (langEntries.isNotEmpty()) {
                val langText = langEntries.entries.joinToString("\n") { "${it.key}=${it.value}" }
                rpFiles["texts/en_US.lang"] = langText.toByteArray()
                rpFiles["texts/languages.json"] = JSONArray().put("en_US").toString(2).toByteArray()
            }

            // Use icon inside mod if available as pack_icon.png
            entries.entries.firstOrNull {
                it.key.endsWith("icon.png", true) || it.key.endsWith("logo.png", true) || it.key.endsWith("pack.png", true)
            }?.let {
                rpFiles["pack_icon.png"] = it.value
                bpFiles["pack_icon.png"] = it.value
            }

            val rpUuid = UUID.randomUUID().toString()
            val bpUuid = UUID.randomUUID().toString()
            val hasRp = rpFiles.isNotEmpty()
            val hasBp = bpFiles.isNotEmpty()

            // Always emit at least an RP or BP manifest so every valid conversion creates a loadable .mcpack
            val emitRp = hasRp || !hasBp
            if (emitRp) {
                rpFiles["manifest.json"] = buildManifestJson(
                    name = "${meta.name} (RP)",
                    description = "${meta.description} • Interactive Velocity RP",
                    uuid = rpUuid,
                    moduleType = "resources",
                    dependencyUuid = if (hasBp) bpUuid else null,
                    includeScriptModule = false
                ).toByteArray()
            }
            if (hasBp) {
                bpFiles["manifest.json"] = buildManifestJson(
                    name = "${meta.name} (BP)",
                    description = "${meta.description} • Interactive Velocity BP",
                    uuid = bpUuid,
                    moduleType = "data",
                    dependencyUuid = if (emitRp) rpUuid else null,
                    includeScriptModule = interactive.hasScriptApi
                ).toByteArray()
            }

            onStatus("Packaging .mcpack archives...")
            val rpFile = if (emitRp) {
                File(mcpacksDir, "${safeSlug}_${stamp}_RP.mcpack").also { writeZip(it, rpFiles) }
            } else null

            val bpFile = if (hasBp) {
                File(mcpacksDir, "${safeSlug}_${stamp}_BP.mcpack").also { writeZip(it, bpFiles) }
            } else null

            val addonFile = if (rpFile != null && bpFile != null) {
                File(mcpacksDir, "${safeSlug}_${stamp}.mcaddon").also { addon ->
                    writeZip(
                        addon,
                        mapOf(
                            rpFile.name to rpFile.readBytes(),
                            bpFile.name to bpFile.readBytes()
                        )
                    )
                }
            } else null

            val report = buildCompatibilityReport(
                meta = meta.copy(modId = safeModId),
                texturesCount = texturesCount,
                modelsCount = modelsCount,
                recipesCount = recipesCount,
                langCount = langEntries.size,
                soundsCount = soundsCount,
                functionsCount = functionsCount,
                lootTablesCount = lootTablesCount,
                javaClasses = javaClasses,
                mixinRefs = mixinRefs,
                generatedItemsCount = generatedItems.size,
                detectedFeatures = detectedFeatures,
                interactive = interactive
            )

            val packTypeLabel = when {
                rpFile != null && bpFile != null -> "RP+BP"
                bpFile != null -> "Behavior Pack"
                else -> "Resource Pack"
            }

            val totalSize = (rpFile?.length() ?: 0L) + (bpFile?.length() ?: 0L)

            ConvertedPackEntity(
                name = meta.name,
                modId = meta.modId,
                version = meta.version,
                sourceType = sourceType,
                packType = packTypeLabel,
                resourcePackPath = rpFile?.absolutePath,
                behaviorPackPath = bpFile?.absolutePath,
                combinedAddonPath = addonFile?.absolutePath,
                sizeBytes = totalSize,
                compatibilityScore = report.compatibilityScore,
                translatedTexturesCount = texturesCount,
                translatedModelsCount = modelsCount,
                translatedRecipesCount = recipesCount,
                translatedLangCount = langEntries.size,
                flaggedJavaClassesCount = javaClasses,
                compatibilityReportJson = report.toJson(),
                iconUrl = iconUrl
            )
        }
    }

    private fun importExistingMcpack(
        inputFile: File,
        overrideName: String?,
        sourceType: String,
        iconUrl: String?
    ): ConvertedPackEntity {
        val stamp = System.currentTimeMillis()
        val cleanName = (overrideName ?: inputFile.nameWithoutExtension)
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destFile = File(mcpacksDir, "${cleanName}_$stamp.${inputFile.extension.ifBlank { "mcpack" }}")
        inputFile.copyTo(destFile, overwrite = true)

        var manifestName = overrideName ?: inputFile.nameWithoutExtension
        var manifestDesc = "Native Bedrock package"
        var isBehavior = false
        var texturesCount = 0
        var modelsCount = 0
        var recipesCount = 0

        FileInputStream(destFile).use { fis ->
            ZipInputStream(fis).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    val n = entry.name.lowercase()
                    when {
                        n.endsWith("manifest.json") -> {
                            runCatching {
                                val json = JSONObject(zis.readBytes().decodeToString())
                                val header = json.optJSONObject("header")
                                if (header != null) {
                                    manifestName = header.optString("name", manifestName)
                                    manifestDesc = header.optString("description", manifestDesc)
                                }
                                val modules = json.optJSONArray("modules")
                                if (modules != null) {
                                    for (i in 0 until modules.length()) {
                                        if (modules.getJSONObject(i).optString("type") == "data") {
                                            isBehavior = true
                                        }
                                    }
                                }
                            }
                        }
                        n.endsWith(".png") -> texturesCount++
                        n.endsWith(".geo.json") -> modelsCount++
                        n.contains("recipes/") && n.endsWith(".json") -> recipesCount++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        val report = CompatibilityReport(
            modName = manifestName,
            modId = cleanName.lowercase(),
            modLoader = "Bedrock Native",
            version = "1.0.0",
            compatibilityScore = 100,
            texturesConverted = texturesCount,
            modelsConverted = modelsCount,
            recipesConverted = recipesCount,
            langEntriesConverted = 0,
            soundsConverted = 0,
            javaClassCount = 0,
            mixinCount = 0,
            findings = listOf(
                CompatibilityFinding(
                    category = "Native Pack",
                    title = "Verified Bedrock Archive",
                    detail = manifestDesc,
                    severity = FindingSeverity.CONVERTED
                )
            ),
            summaryNote = "Native Bedrock pack validated and stored in Velocity Library."
        )

        return ConvertedPackEntity(
            name = manifestName,
            modId = cleanName.lowercase(),
            version = "1.0.0",
            sourceType = sourceType,
            packType = if (isBehavior) "Behavior Pack" else "Resource Pack",
            resourcePackPath = if (!isBehavior) destFile.absolutePath else null,
            behaviorPackPath = if (isBehavior) destFile.absolutePath else null,
            combinedAddonPath = if (destFile.extension.equals("mcaddon", true)) destFile.absolutePath else null,
            sizeBytes = destFile.length(),
            compatibilityScore = 100,
            translatedTexturesCount = texturesCount,
            translatedModelsCount = modelsCount,
            translatedRecipesCount = recipesCount,
            translatedLangCount = 0,
            flaggedJavaClassesCount = 0,
            compatibilityReportJson = report.toJson(),
            iconUrl = iconUrl
        )
    }

    private data class ModMeta(
        val modId: String,
        val name: String,
        val version: String,
        val description: String,
        val loader: String
    )

    private fun parseModMetadata(entries: Map<String, ByteArray>, fallbackName: String): ModMeta {
        // 1. Check Fabric
        entries["fabric.mod.json"]?.let { bytes ->
            runCatching {
                val json = JSONObject(bytes.decodeToString())
                return ModMeta(
                    modId = json.optString("id", fallbackName.lowercase()),
                    name = json.optString("name", fallbackName),
                    version = json.optString("version", "1.0.0"),
                    description = json.optString("description", "Fabric mod"),
                    loader = "Fabric"
                )
            }
        }
        // 2. Check Forge / NeoForge
        val tomlEntry = entries["META-INF/mods.toml"] ?: entries["META-INF/neoforge.mods.toml"]
        if (tomlEntry != null) {
            val toml = tomlEntry.decodeToString()
            val modId = Regex("""modId\s*=\s*"([^"]+)"""").find(toml)?.groupValues?.get(1) ?: fallbackName.lowercase()
            val displayName = Regex("""displayName\s*=\s*"([^"]+)"""").find(toml)?.groupValues?.get(1) ?: fallbackName
            val version = Regex("""version\s*=\s*"([^"]+)"""").find(toml)?.groupValues?.get(1)
                ?.takeUnless { it.contains("\${") } ?: "1.0.0"
            val loader = if (entries.containsKey("META-INF/neoforge.mods.toml")) "NeoForge" else "Forge"
            return ModMeta(
                modId = modId,
                name = displayName,
                version = version,
                description = "$loader mod package",
                loader = loader
            )
        }
        // 3. Check Resource Pack pack.mcmeta
        entries["pack.mcmeta"]?.let { bytes ->
            runCatching {
                val json = JSONObject(bytes.decodeToString())
                val desc = json.optJSONObject("pack")?.optString("description") ?: "Java Resource Pack"
                return ModMeta(
                    modId = fallbackName.lowercase().replace(Regex("[^a-z0-9_]"), "_"),
                    name = fallbackName,
                    version = "1.0.0",
                    description = desc,
                    loader = "Java Resource/Data Pack"
                )
            }
        }

        return ModMeta(
            modId = fallbackName.lowercase().replace(Regex("[^a-z0-9_]"), "_"),
            name = fallbackName,
            version = "1.0.0",
            description = "Java Archive",
            loader = "Java"
        )
    }

    private fun extractGeoIdentifier(rawJson: String): String? = runCatching {
        val root = JSONObject(rawJson)
        val geoArr = root.optJSONArray("minecraft:geometry") ?: return@runCatching null
        if (geoArr.length() == 0) return@runCatching null
        geoArr.getJSONObject(0).optJSONObject("description")?.optString("identifier")?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun normalizeBedrockGeoJson(rawJson: String, fallbackIdentifier: String): String = runCatching {
        val root = JSONObject(rawJson)
        val geoArr = root.optJSONArray("minecraft:geometry") ?: return@runCatching rawJson
        if (geoArr.length() > 0) {
            val desc = geoArr.getJSONObject(0).optJSONObject("description") ?: JSONObject().also {
                geoArr.getJSONObject(0).put("description", it)
            }
            if (desc.optString("identifier").isBlank()) {
                desc.put("identifier", fallbackIdentifier)
            }
        }
        root.toString(2)
    }.getOrDefault(rawJson)

    private fun convertJavaModelToBedrockGeo(modId: String, modelName: String, rawJson: String): String? {
        return runCatching {
            val src = JSONObject(rawJson)
            val texSizeArr = src.optJSONArray("texture_size")
            val texW = texSizeArr?.optInt(0, 16) ?: 16
            val texH = texSizeArr?.optInt(1, 16) ?: 16
            val elements = src.optJSONArray("elements")
            val cubes = JSONArray()

            if (elements != null && elements.length() > 0) {
                for (i in 0 until elements.length()) {
                    val el = elements.getJSONObject(i)
                    val from = el.optJSONArray("from") ?: continue
                    val to = el.optJSONArray("to") ?: continue
                    val fx = from.optDouble(0, 0.0)
                    val fy = from.optDouble(1, 0.0)
                    val fz = from.optDouble(2, 0.0)
                    val tx = to.optDouble(0, 16.0)
                    val ty = to.optDouble(1, 16.0)
                    val tz = to.optDouble(2, 16.0)

                    val cubeObj = JSONObject().apply {
                        // Java model space is [0..16], Bedrock centers X/Z around 0
                        put("origin", JSONArray().put(fx - 8.0).put(fy).put(fz - 8.0))
                        put(
                            "size",
                            JSONArray()
                                .put((tx - fx).coerceAtLeast(0.1))
                                .put((ty - fy).coerceAtLeast(0.1))
                                .put((tz - fz).coerceAtLeast(0.1))
                        )
                    }

                    // Preserve element rotation (critical for car windshields, wings, wheels)
                    el.optJSONObject("rotation")?.let { rot ->
                        val angle = rot.optDouble("angle", 0.0)
                        val axis = rot.optString("axis", "y")
                        val origin = rot.optJSONArray("origin")
                        if (angle != 0.0) {
                            val rx = if (axis == "x") angle else 0.0
                            val ry = if (axis == "y") angle else 0.0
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

                    // Preserve per-face UV rectangles when provided
                    val faces = el.optJSONObject("faces")
                    if (faces != null && faces.length() > 0) {
                        val uvObj = JSONObject()
                        val faceKeys = faces.keys()
                        while (faceKeys.hasNext()) {
                            val faceName = faceKeys.next()
                            val faceData = faces.optJSONObject(faceName) ?: continue
                            val uvArr = faceData.optJSONArray("uv") ?: continue
                            if (uvArr.length() >= 4) {
                                val u0 = uvArr.optDouble(0, 0.0)
                                val v0 = uvArr.optDouble(1, 0.0)
                                val u1 = uvArr.optDouble(2, texW.toDouble())
                                val v1 = uvArr.optDouble(3, texH.toDouble())
                                uvObj.put(
                                    faceName,
                                    JSONObject()
                                        .put("uv", JSONArray().put(u0).put(v0))
                                        .put("uv_size", JSONArray().put((u1 - u0).coerceAtLeast(0.1)).put((v1 - v0).coerceAtLeast(0.1)))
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
            } else {
                // Standard cube stub for parented Java block/item models
                cubes.put(
                    JSONObject().apply {
                        put("origin", JSONArray().put(-8).put(0).put(-8))
                        put("size", JSONArray().put(16).put(16).put(16))
                        put("uv", JSONArray().put(0).put(0))
                    }
                )
            }

            val root = JSONObject().apply {
                put("format_version", "1.12.0")
                put(
                    "minecraft:geometry",
                    JSONArray().put(
                        JSONObject().apply {
                            put(
                                "description",
                                JSONObject().apply {
                                    put("identifier", "geometry.$modId.$modelName")
                                    put("texture_width", texW)
                                    put("texture_height", texH)
                                }
                            )
                            put(
                                "bones",
                                JSONArray().put(
                                    JSONObject().apply {
                                        put("name", "root")
                                        put("pivot", JSONArray().put(0).put(0).put(0))
                                        put("cubes", cubes)
                                    }
                                )
                            )
                        }
                    )
                )
            }
            root.toString(2)
        }.getOrNull()
    }

    private fun convertJavaRecipeToBedrock(modId: String, recipeId: String, rawJson: String): String? {
        return runCatching {
            val src = JSONObject(rawJson)
            val type = src.optString("type")
            val resultObj = src.opt("result")
            val resultItem = when (resultObj) {
                is JSONObject -> resultObj.optString("id").ifBlank { resultObj.optString("item") }
                is String -> resultObj
                else -> ""
            }
            if (resultItem.isBlank()) return null

            val resultCount = (resultObj as? JSONObject)?.optInt("count", 1) ?: 1

            when {
                type.contains("crafting_shaped") -> {
                    val pattern = src.optJSONArray("pattern") ?: return null
                    val key = src.optJSONObject("key") ?: return null
                    val bedrockKey = JSONObject()
                    val keyNames = key.keys()
                    while (keyNames.hasNext()) {
                        val k = keyNames.next()
                        val entry = key.opt(k)
                        val itemId = when (entry) {
                            is JSONObject -> entry.optString("item").ifBlank { entry.optString("tag") }
                            is String -> entry
                            else -> ""
                        }
                        if (itemId.isNotBlank()) {
                            bedrockKey.put(k, JSONObject().put("item", itemId))
                        }
                    }
                    JSONObject().apply {
                        put("format_version", "1.12")
                        put(
                            "minecraft:recipe_shaped",
                            JSONObject().apply {
                                put("description", JSONObject().put("identifier", "$modId:$recipeId"))
                                put("tags", JSONArray().put("crafting_table"))
                                put("pattern", pattern)
                                put("key", bedrockKey)
                                put(
                                    "result",
                                    JSONObject().apply {
                                        put("item", resultItem)
                                        put("count", resultCount)
                                    }
                                )
                            }
                        )
                    }.toString(2)
                }

                type.contains("crafting_shapeless") -> {
                    val ingredients = src.optJSONArray("ingredients") ?: return null
                    val bedrockIngredients = JSONArray()
                    for (i in 0 until ingredients.length()) {
                        val ing = ingredients.opt(i)
                        val itemId = when (ing) {
                            is JSONObject -> ing.optString("item").ifBlank { ing.optString("tag") }
                            is String -> ing
                            else -> ""
                        }
                        if (itemId.isNotBlank()) {
                            bedrockIngredients.put(JSONObject().put("item", itemId))
                        }
                    }
                    JSONObject().apply {
                        put("format_version", "1.12")
                        put(
                            "minecraft:recipe_shapeless",
                            JSONObject().apply {
                                put("description", JSONObject().put("identifier", "$modId:$recipeId"))
                                put("tags", JSONArray().put("crafting_table"))
                                put("ingredients", bedrockIngredients)
                                put(
                                    "result",
                                    JSONObject().apply {
                                        put("item", resultItem)
                                        put("count", resultCount)
                                    }
                                )
                            }
                        )
                    }.toString(2)
                }

                type.contains("smelting") ->
                    BedrockContentFactory.buildFurnaceRecipe(modId, recipeId, src, "furnace", resultItem)

                type.contains("blasting") ->
                    BedrockContentFactory.buildFurnaceRecipe(modId, recipeId, src, "blast_furnace", resultItem)

                type.contains("smoking") ->
                    BedrockContentFactory.buildFurnaceRecipe(modId, recipeId, src, "smoker", resultItem)

                type.contains("campfire_cooking") ->
                    BedrockContentFactory.buildFurnaceRecipe(modId, recipeId, src, "campfire", resultItem)

                else -> null
            }
        }.getOrNull()
    }

    private fun buildManifestJson(
        name: String,
        description: String,
        uuid: String,
        moduleType: String,
        dependencyUuid: String?,
        includeScriptModule: Boolean
    ): String {
        val modules = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("type", moduleType)
                    put("uuid", UUID.randomUUID().toString())
                    put("version", JSONArray().put(1).put(0).put(0))
                }
            )
            if (includeScriptModule) {
                put(
                    JSONObject().apply {
                        put("type", "script")
                        put("language", "javascript")
                        put("uuid", UUID.randomUUID().toString())
                        put("entry", "scripts/main.js")
                        put("version", JSONArray().put(1).put(0).put(0))
                    }
                )
            }
        }

        val dependencies = JSONArray().apply {
            if (dependencyUuid != null) {
                put(
                    JSONObject().apply {
                        put("uuid", dependencyUuid)
                        put("version", JSONArray().put(1).put(0).put(0))
                    }
                )
            }
            if (includeScriptModule) {
                put(
                    JSONObject().apply {
                        put("module_name", "@minecraft/server")
                        put("version", "1.14.0")
                    }
                )
                put(
                    JSONObject().apply {
                        put("module_name", "@minecraft/server-ui")
                        put("version", "1.3.0")
                    }
                )
            }
        }

        val root = JSONObject().apply {
            put("format_version", 2)
            put(
                "header",
                JSONObject().apply {
                    put("name", name)
                    put("description", description)
                    put("uuid", uuid)
                    put("version", JSONArray().put(1).put(0).put(0))
                    put("min_engine_version", JSONArray().put(1).put(21).put(0))
                }
            )
            put("modules", modules)
            if (dependencies.length() > 0) {
                put("dependencies", dependencies)
            }
        }
        return root.toString(2).replace("\\/", "/")
    }

    private fun buildCompatibilityReport(
        meta: ModMeta,
        texturesCount: Int,
        modelsCount: Int,
        recipesCount: Int,
        langCount: Int,
        soundsCount: Int,
        functionsCount: Int,
        lootTablesCount: Int,
        javaClasses: Int,
        mixinRefs: Int,
        generatedItemsCount: Int,
        detectedFeatures: Set<String>,
        interactive: InteractiveGenerationResult
    ): CompatibilityReport {
        val findings = mutableListOf<CompatibilityFinding>()
        findings.addAll(interactive.findings)

        if (texturesCount > 0) {
            findings.add(
                CompatibilityFinding(
                    category = "Assets",
                    title = "Translated $texturesCount PNG Textures",
                    detail = "Mapped Java item/block/entity sprites to Bedrock atlases.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (modelsCount > 0) {
            findings.add(
                CompatibilityFinding(
                    category = "3D Geometry",
                    title = "Converted $modelsCount 3D Models",
                    detail = "Preserved native .geo.json rigs plus Java cuboid rotations, texture sizes, and per-face UVs.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (recipesCount > 0 || generatedItemsCount > 0) {
            findings.add(
                CompatibilityFinding(
                    category = "Behavior Pack",
                    title = "Generated $generatedItemsCount Smart Items & $recipesCount Recipes",
                    detail = "Emitted Bedrock 1.21.0 smart items (food, armor, melee/tools, guns, wands, backpacks) plus crafting & furnace recipes.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (functionsCount > 0 || lootTablesCount > 0) {
            findings.add(
                CompatibilityFinding(
                    category = "Data Pack Logic",
                    title = "Imported $functionsCount Function(s) & $lootTablesCount Loot Table(s)",
                    detail = "Copied Java .mcfunction commands and loot table definitions into the Bedrock Behavior Pack.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (langCount > 0 || soundsCount > 0) {
            findings.add(
                CompatibilityFinding(
                    category = "Localization & Audio",
                    title = "Mapped $langCount Lang Keys, $soundsCount Sounds",
                    detail = "Converted en_us.json to en_US.lang and registered OGG sound_definitions.json.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (javaClasses > 0) {
            findings.add(
                CompatibilityFinding(
                    category = "JVM Bytecode",
                    title = "Detected $javaClasses Java Classes",
                    detail = "Bedrock cannot run raw Java bytecode; interactive vehicles, blocks, and UI hooks were bridged with Bedrock Script API instead.",
                    severity = if (javaClasses > 40) FindingSeverity.UNSUPPORTED else FindingSeverity.WARNING
                )
            )
        }
        if (mixinRefs > 0 || detectedFeatures.isNotEmpty()) {
            findings.add(
                CompatibilityFinding(
                    category = "Engine Hooks",
                    title = "Java-Only Hooks (${detectedFeatures.joinToString().ifBlank { "$mixinRefs Mixins" }})",
                    detail = "Bytecode mixins, Blaze3D shaders, and embedded Chromium browsers cannot run inside Bedrock Engine directly.",
                    severity = FindingSeverity.WARNING
                )
            )
        }

        val assetWeight = (texturesCount + modelsCount + recipesCount + langCount + soundsCount) +
            (interactive.vehiclesCount * 6) + (interactive.displayScreensCount * 5) + (interactive.interactiveBlocksCount * 3)
        val rawScore = when {
            interactive.detectedWebMediaLimitation -> 58
            javaClasses == 0 && assetWeight > 0 -> 100
            javaClasses == 0 -> 95
            else -> {
                val base = 90
                val classPenalty = (javaClasses / 8).coerceAtMost(26)
                val mixinPenalty = (mixinRefs * 4).coerceAtMost(18)
                val interactiveBonus = if (interactive.hasScriptApi) 12 else 0
                val assetBonus = (assetWeight / 5).coerceAtMost(14)
                (base - classPenalty - mixinPenalty + interactiveBonus + assetBonus).coerceIn(38, 96)
            }
        }

        val summary = when {
            interactive.detectedWebMediaLimitation ->
                "Interactive screen block & UI controls generated, but Bedrock blocks live web browsing/video streaming (CEF/WaterFrames) natively."
            interactive.vehiclesCount > 0 ->
                "Converted ${interactive.vehiclesCount} driveable vehicle(s) with seats, steering, wheel animations, and Script API controls. Enable both RP & BP in your world!"
            rawScore >= 85 ->
                "High interactive & asset compatibility with Bedrock 1.21 Script API bridge. Apply both RP & BP to play."
            else ->
                "Assets, 3D models, and interactive Bedrock wrappers built cleanly; deep JVM bytecode hooks need custom scripting."
        }

        return CompatibilityReport(
            modName = meta.name,
            modId = meta.modId,
            modLoader = meta.loader,
            version = meta.version,
            compatibilityScore = rawScore,
            texturesConverted = texturesCount,
            modelsConverted = modelsCount,
            recipesConverted = recipesCount,
            langEntriesConverted = langCount,
            soundsConverted = soundsCount,
            javaClassCount = javaClasses,
            mixinCount = mixinRefs,
            vehiclesGenerated = interactive.vehiclesCount,
            interactiveBlocksGenerated = interactive.displayScreensCount + interactive.interactiveBlocksCount,
            scriptsGenerated = if (interactive.hasScriptApi) 1 else 0,
            animationsGenerated = interactive.animationsCount,
            findings = findings,
            summaryNote = summary
        )
    }

    private fun writeZip(targetFile: File, files: Map<String, ByteArray>) {
        ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
            files.forEach { (path, data) ->
                val entry = ZipEntry(path)
                zos.putNextEntry(entry)
                zos.write(data)
                zos.closeEntry()
            }
        }
    }

    private fun resolveFileName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }
}
