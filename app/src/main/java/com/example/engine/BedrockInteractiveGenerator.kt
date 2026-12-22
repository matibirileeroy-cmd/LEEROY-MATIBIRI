package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

enum class InteractiveArchetype {
    VEHICLE_GROUND,
    VEHICLE_AIR,
    VEHICLE_WATER,
    DISPLAY_SCREEN,
    SEAT_FURNITURE,
    INTERACTIVE_BLOCK,
    MOB_HOSTILE,
    MOB_FRIENDLY,
    ACTION_ITEM
}

data class DetectedModAsset(
    val id: String,
    val displayName: String,
    val archetype: InteractiveArchetype,
    val geoIdentifier: String?,
    val texturePath: String?,
    val hasCustomModel: Boolean
)

data class InteractiveGenerationResult(
    val bpFiles: Map<String, ByteArray>,
    val rpFiles: Map<String, ByteArray>,
    val langEntries: Map<String, String>,
    val vehiclesCount: Int,
    val displayScreensCount: Int,
    val interactiveBlocksCount: Int,
    val actionItemsCount: Int,
    val animationsCount: Int,
    val hasScriptApi: Boolean,
    val detectedWebMediaLimitation: Boolean,
    val detectedVehicleMod: Boolean,
    val findings: List<CompatibilityFinding>
)

object BedrockInteractiveGenerator {

    private val GROUND_VEHICLE_KEYS = listOf(
        "car", "vehicle", "truck", "van", "bus", "jeep", "suv", "sedan", "coupe",
        "sports", "race", "racing", "kart", "go_kart", "bike", "motorbike",
        "motorcycle", "scooter", "tractor", "tank", "buggy", "atv", "quad",
        "automobility", "mts", "taxi", "police", "ambulance", "van_", "limo", "train",
        "locomotive", "wagon", "rover", "mech", "golf_cart", "mower"
    )
    private val AIR_VEHICLE_KEYS = listOf(
        "plane", "airplane", "aircraft", "jet", "heli", "helicopter", "chopper",
        "glider", "airship", "biplane", "drone", "ufo", "rocket", "spaceship", "shuttle"
    )
    private val WATER_VEHICLE_KEYS = listOf(
        "yacht", "jetski", "jet_ski", "speedboat", "submarine", "motorboat",
        "ferry", "kayak", "canoe", "raft", "airboat", "hovercraft", "ship"
    )
    private val DISPLAY_SCREEN_KEYS = listOf(
        "webdisplay", "web_display", "waterframe", "water_frame", "screen", "monitor",
        "television", "tv", "projector", "billboard", "display", "video", "cinema",
        "browser", "media_player", "picture_frame", "digital_frame", "canvas_screen"
    )
    private val SEAT_KEYS = listOf(
        "chair", "seat", "sofa", "couch", "bench", "stool", "throne", "armchair",
        "recliner", "bleacher", "toilet"
    )
    private val INTERACTIVE_BLOCK_KEYS = listOf(
        "door", "gate", "cabinet", "drawer", "fridge", "freezer", "oven", "stove",
        "microwave", "toaster", "lamp", "light", "machine", "generator", "terminal",
        "computer", "laptop", "pc", "arcade", "vending", "atm", "elevator", "bell",
        "safe", "locker", "crate", "mailbox", "printer", "camera", "speaker", "radio"
    )
    private val SKIP_PART_NAMES = listOf(
        "wheel", "tire", "tyre", "rim", "glass", "windshield", "headlight",
        "taillight", "seat", "steering", "bumper", "spoiler", "door", "window",
        "particle", "shadow", "icon", "gui", "button", "slot", "hud", "overlay",
        "border", "noise", "background", "bg", "font"
    )

    fun sanitizeId(raw: String): String =
        raw.lowercase()
            .replace(Regex("[^a-z0-9_]+"), "_")
            .trim('_')
            .ifBlank { "velocity_item" }

    fun prettyName(id: String): String =
        id.split('_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercaseChar() } }
            .ifBlank { "Custom Object" }

    fun detectModHints(
        modId: String,
        modName: String,
        entryPaths: Set<String>
    ): Triple<Boolean, Boolean, Boolean> {
        val haystack = buildString {
            append(modId.lowercase()).append(' ')
            append(modName.lowercase()).append(' ')
            entryPaths.take(400).forEach { append(it.lowercase()).append(' ') }
        }
        val isVehicleMod = (GROUND_VEHICLE_KEYS + AIR_VEHICLE_KEYS + WATER_VEHICLE_KEYS).any {
            haystack.contains(it)
        }
        val isDisplayMod = DISPLAY_SCREEN_KEYS.any { haystack.contains(it) } ||
            haystack.contains("cef") || haystack.contains("jcef") ||
            haystack.contains("mcef") || haystack.contains("vlc") ||
            haystack.contains("youtube") || haystack.contains("webview")
        val isBrowserOrVideo = haystack.contains("webdisplay") ||
            haystack.contains("web_display") ||
            haystack.contains("waterframe") ||
            haystack.contains("water_frame") ||
            haystack.contains("mcef") ||
            haystack.contains("jcef") ||
            haystack.contains("cef") ||
            haystack.contains("webview") ||
            haystack.contains("browser") ||
            haystack.contains("video_url") ||
            haystack.contains("vlc")
        return Triple(isVehicleMod, isDisplayMod, isBrowserOrVideo)
    }

    fun generate(
        modId: String,
        modName: String,
        availableGeos: Map<String, String>,      // modelShortId -> geoIdentifier
        itemTextures: Map<String, String>,       // shortId -> texturePath (no ext)
        blockTextures: Map<String, String>,      // shortId -> texturePath (no ext)
        entityTextures: Map<String, String>,     // shortId -> texturePath (no ext)
        soundIds: List<String>,                  // registered sound keys
        entryPaths: Set<String>,
        existingLang: Map<String, String>,
        modelTextureHints: Map<String, String> = emptyMap(),
        aiHintsByEntity: Map<String, List<String>> = emptyMap()
    ): InteractiveGenerationResult {
        val safeModId = sanitizeId(modId)
        val bpFiles = linkedMapOf<String, ByteArray>()
        val rpFiles = linkedMapOf<String, ByteArray>()
        val langEntries = linkedMapOf<String, String>()
        val findings = mutableListOf<CompatibilityFinding>()

        val (isVehicleMod, isDisplayMod, hasWebMedia) = detectModHints(safeModId, modName, entryPaths)

        val candidates = linkedMapOf<String, DetectedModAsset>()

        // 1. Classify models from geo / block / entity / item assets (so item-only ATMs, machines, chairs & cars are never missed!)
        val allNames = linkedSetOf<String>()
        allNames.addAll(availableGeos.keys)
        allNames.addAll(entityTextures.keys)
        allNames.addAll(blockTextures.keys)
        allNames.addAll(itemTextures.keys)

        for (rawName in allNames) {
            val id = sanitizeId(rawName)
            if (id.length < 2) continue
            val isSubPart = SKIP_PART_NAMES.any { part ->
                id == part || id.endsWith("_$part") || id.startsWith("${part}_")
            } && !BedrockContentFactory.isMobAsset(id) &&
                !id.contains("car") && !id.contains("truck") && !id.contains("bike") &&
                !id.contains("screen") && !id.contains("frame") && !id.contains("chair") &&
                !id.contains("atm") && !id.contains("machine")
            if (isSubPart) continue

            val archetype = classifyAsset(id, isVehicleMod, isDisplayMod)
            if (archetype == null) continue

            val geoId = availableGeos[rawName]
                ?: availableGeos.entries.firstOrNull { sanitizeId(it.key) == id || sanitizeId(it.key).contains(id) }?.value
            val hintTex = modelTextureHints[rawName]
                ?: modelTextureHints[id]
            val texPath = hintTex?.let { h -> entityTextures[h] ?: blockTextures[h] ?: itemTextures[h] }
                ?: entityTextures[rawName]
                ?: blockTextures[rawName]
                ?: itemTextures[rawName]
                ?: entityTextures.entries.firstOrNull { sanitizeId(it.key).contains(id) }?.value
                ?: blockTextures.entries.firstOrNull { sanitizeId(it.key).contains(id) }?.value
                ?: itemTextures.entries.firstOrNull { sanitizeId(it.key).contains(id) }?.value

            val display = existingLang["item.$safeModId:$id.name"]
                ?: existingLang["tile.$safeModId:$id.name"]
                ?: existingLang["entity.$safeModId:$id.name"]
                ?: prettyName(id)

            candidates[id] = DetectedModAsset(
                id = id,
                displayName = display,
                archetype = archetype,
                geoIdentifier = geoId,
                texturePath = texPath,
                hasCustomModel = geoId != null
            )
        }

        // If this is clearly a Vehicle mod but no single asset matched by name, synthesize a primary driveable vehicle entity using best available geo/texture
        val hasAnyVehicle = candidates.values.any {
            it.archetype == InteractiveArchetype.VEHICLE_GROUND ||
                it.archetype == InteractiveArchetype.VEHICLE_AIR ||
                it.archetype == InteractiveArchetype.VEHICLE_WATER
        }
        if (isVehicleMod && !hasAnyVehicle) {
            val primaryId = sanitizeId("${safeModId}_vehicle")
            candidates[primaryId] = DetectedModAsset(
                id = primaryId,
                displayName = "${prettyName(modName)} Vehicle",
                archetype = InteractiveArchetype.VEHICLE_GROUND,
                geoIdentifier = availableGeos.values.firstOrNull(),
                texturePath = entityTextures.values.firstOrNull()
                    ?: blockTextures.values.firstOrNull()
                    ?: itemTextures.values.firstOrNull(),
                hasCustomModel = availableGeos.isNotEmpty()
            )
        }

        // If this is clearly a Display / WaterFrames / WebDisplay mod and no screen block matched yet, synthesize a functional Display Screen block & entity
        val hasAnyDisplay = candidates.values.any { it.archetype == InteractiveArchetype.DISPLAY_SCREEN }
        if (isDisplayMod && !hasAnyDisplay) {
            val primaryId = sanitizeId("${safeModId}_screen")
            candidates[primaryId] = DetectedModAsset(
                id = primaryId,
                displayName = "${prettyName(modName)} Screen",
                archetype = InteractiveArchetype.DISPLAY_SCREEN,
                geoIdentifier = null,
                texturePath = blockTextures.values.firstOrNull()
                    ?: itemTextures.values.firstOrNull()
                    ?: entityTextures.values.firstOrNull(),
                hasCustomModel = false
            )
        }

        // Cap generated definitions so massive mods (e.g. 500 blocks) don't bloat the pack past Bedrock mobile limits
        val selectedAssets = candidates.values.take(64)

        val vehicles = mutableListOf<DetectedModAsset>()
        val screens = mutableListOf<DetectedModAsset>()
        val seats = mutableListOf<DetectedModAsset>()
        val interactiveBlocks = mutableListOf<DetectedModAsset>()
        val mobs = mutableListOf<DetectedModAsset>()
        val actionItems = mutableListOf<String>()

        var animationsCount = 0
        val renderControllers = JSONObject()
        val vehicleAnimJson = JSONObject()

        // Default fallback render controller for generated entities
        val hasAnyEntity = selectedAssets.any {
            it.archetype == InteractiveArchetype.VEHICLE_GROUND ||
                it.archetype == InteractiveArchetype.VEHICLE_AIR ||
                it.archetype == InteractiveArchetype.VEHICLE_WATER ||
                it.archetype == InteractiveArchetype.DISPLAY_SCREEN ||
                it.archetype == InteractiveArchetype.SEAT_FURNITURE ||
                it.archetype == InteractiveArchetype.MOB_HOSTILE ||
                it.archetype == InteractiveArchetype.MOB_FRIENDLY
        }
        if (hasAnyEntity) {
            renderControllers.put(
                "controller.render.$safeModId.default",
                JSONObject().apply {
                    put("geometry", "Geometry.default")
                    put("materials", JSONArray().put(JSONObject().put("*", "Material.default")))
                    put("textures", JSONArray().put("Texture.default"))
                }
            )
            // Build vehicle driving / wheel spin + articulated swinging door animations
            val wheelSpin = JSONObject().put(
                "rotation",
                JSONArray().put("query.anim_time * query.modified_move_speed * 380").put(0).put(0)
            )
            val animsObj = JSONObject().apply {
                put(
                    "animation.$safeModId.drive",
                    JSONObject().apply {
                        put("loop", true)
                        put(
                            "bones",
                            JSONObject().apply {
                                put(
                                    "root",
                                    JSONObject().put(
                                        "position",
                                        JSONArray().put(0).put("math.sin(query.anim_time * 320) * query.modified_move_speed * 0.1").put(0)
                                    )
                                )
                                put("wheels", wheelSpin)
                                put("wheel_fl", wheelSpin)
                                put("wheel_fr", wheelSpin)
                                put("wheel_bl", wheelSpin)
                                put("wheel_br", wheelSpin)
                            }
                        )
                    }
                )
                put(
                    "animation.$safeModId.idle",
                    JSONObject().apply {
                        put("loop", true)
                        put(
                            "bones",
                            JSONObject().put(
                                "root",
                                JSONObject().put(
                                    "position",
                                    JSONArray().put(0).put("math.sin(query.anim_time * 90) * 0.03").put(0)
                                )
                            )
                        )
                    }
                )
                put(
                    "animation.$safeModId.doors_open",
                    JSONObject().apply {
                        put("loop", "hold_on_last_frame")
                        put(
                            "bones",
                            JSONObject()
                                .put("door_left", JSONObject().put("rotation", JSONArray().put(0).put(-68).put(0)))
                                .put("door_right", JSONObject().put("rotation", JSONArray().put(0).put(68).put(0)))
                        )
                    }
                )
                put(
                    "animation.$safeModId.doors_closed",
                    JSONObject().apply {
                        put("loop", "hold_on_last_frame")
                        put(
                            "bones",
                            JSONObject()
                                .put("door_left", JSONObject().put("rotation", JSONArray().put(0).put(0).put(0)))
                                .put("door_right", JSONObject().put("rotation", JSONArray().put(0).put(0).put(0)))
                        )
                    }
                )
            }
            vehicleAnimJson.put("format_version", "1.8.0")
            vehicleAnimJson.put("animations", animsObj)
            rpFiles["animations/$safeModId.interactive.animation.json"] = vehicleAnimJson.toString(2).replace("\\/", "/").toByteArray()
            animationsCount += 4

            // Generate movement + door animation controllers
            val animCtrl = JSONObject().apply {
                put("format_version", "1.10.0")
                put(
                    "animation_controllers",
                    JSONObject()
                        .put(
                            "controller.animation.$safeModId.vehicle",
                            JSONObject().apply {
                                put("initial_state", "idle")
                                put(
                                    "states",
                                    JSONObject().apply {
                                        put(
                                            "idle",
                                            JSONObject().apply {
                                                put("animations", JSONArray().put("idle"))
                                                put(
                                                    "transitions",
                                                    JSONArray().put(JSONObject().put("driving", "query.modified_move_speed > 0.05"))
                                                )
                                            }
                                        )
                                        put(
                                            "driving",
                                            JSONObject().apply {
                                                put("animations", JSONArray().put("drive"))
                                                put(
                                                    "transitions",
                                                    JSONArray().put(JSONObject().put("idle", "query.modified_move_speed <= 0.05"))
                                                )
                                            }
                                        )
                                    }
                                )
                            }
                        )
                        .put(
                            "controller.animation.$safeModId.doors",
                            JSONObject().apply {
                                put("initial_state", "closed")
                                put(
                                    "states",
                                    JSONObject().apply {
                                        put(
                                            "closed",
                                            JSONObject().apply {
                                                put("animations", JSONArray().put("doors_closed"))
                                                put(
                                                    "transitions",
                                                    JSONArray().put(JSONObject().put("open", "query.property('velocity:doors_open') == true"))
                                                )
                                            }
                                        )
                                        put(
                                            "open",
                                            JSONObject().apply {
                                                put("animations", JSONArray().put("doors_open"))
                                                put(
                                                    "transitions",
                                                    JSONArray().put(JSONObject().put("closed", "query.property('velocity:doors_open') == false"))
                                                )
                                            }
                                        )
                                    }
                                )
                            }
                        )
                )
            }
            rpFiles["animation_controllers/$safeModId.vehicle.animation_controllers.json"] = animCtrl.toString(2).replace("\\/", "/").toByteArray()
        }

        // Fallback default geometries for assets that lacked a .geo.json model
        var emittedFallbackCarGeo = false
        var emittedFallbackScreenGeo = false
        var emittedFallbackMobGeo = false
        val carPalette = listOf(0xE11D48, 0x2563EB, 0x10B981, 0xF59E0B, 0x7C3AED, 0x0EA5E9)

        for (asset in selectedAssets) {
            val fullEntityId = "$safeModId:${asset.id}"
            when (asset.archetype) {
                InteractiveArchetype.VEHICLE_GROUND,
                InteractiveArchetype.VEHICLE_AIR,
                InteractiveArchetype.VEHICLE_WATER -> {
                    val vIndex = vehicles.size
                    vehicles.add(asset)
                    val geoId = asset.geoIdentifier ?: run {
                        if (!emittedFallbackCarGeo) {
                            rpFiles["models/entity/${safeModId}_vehicle_chassis.geo.json"] =
                                BedrockModelConverter.buildDetailedCarGeo(safeModId).toByteArray()
                            emittedFallbackCarGeo = true
                        }
                        "geometry.$safeModId.vehicle_chassis"
                    }
                    // Use the mod's real vehicle texture if available, else generate a painted 64x64 car UV sheet!
                    val texPath = if (asset.geoIdentifier != null && asset.texturePath != null) {
                        asset.texturePath
                    } else if (asset.geoIdentifier == null) {
                        val paint = carPalette[vIndex % carPalette.size]
                        val outNoExt = "textures/entity/${safeModId}_${asset.id}_paint"
                        rpFiles["$outNoExt.png"] = BedrockModelConverter.generateCarTexturePng(paint)
                        outNoExt
                    } else {
                        val outNoExt = "textures/entity/${safeModId}_${asset.id}_paint"
                        rpFiles["$outNoExt.png"] = BedrockModelConverter.generateCarTexturePng(carPalette[vIndex % carPalette.size])
                        outNoExt
                    }

                    bpFiles["entities/${asset.id}.json"] = buildVehicleBehaviorEntity(
                        fullId = fullEntityId,
                        modId = safeModId,
                        archetype = asset.archetype
                    ).toByteArray()

                    rpFiles["entity/${asset.id}.entity.json"] = buildClientEntity(
                        fullId = fullEntityId,
                        modId = safeModId,
                        geoId = geoId,
                        texturePath = texPath,
                        useVehicleAnimations = true,
                        eggBase = if (asset.archetype == InteractiveArchetype.VEHICLE_AIR) "#38BDF8" else "#E11D48",
                        eggOverlay = "#0F172A",
                        enableDoors = true
                    ).toByteArray()

                    // Dedicated spawn key item linked in Script API (itemUseOn surface placement!)
                    val keyId = "$safeModId:${asset.id}_key"
                    bpFiles["items/${asset.id}_key.json"] = buildActionKeyItem(
                        identifier = keyId,
                        iconKey = itemTextures.keys.firstOrNull { sanitizeId(it).contains(asset.id) || asset.id.contains(sanitizeId(it)) }
                            ?.let { "$safeModId:$it" }
                            ?: itemTextures.keys.firstOrNull()?.let { "$safeModId:$it" }
                            ?: "$safeModId:${asset.id}"
                    ).toByteArray()
                    langEntries["entity.$fullEntityId.name"] = asset.displayName
                    langEntries["item.spawn_egg.entity.$fullEntityId.name"] = "Spawn ${asset.displayName}"
                    langEntries["item.$keyId.name"] = "${asset.displayName} (Place / Key)"
                }

                InteractiveArchetype.DISPLAY_SCREEN -> {
                    screens.add(asset)
                    val geoId = asset.geoIdentifier ?: run {
                        if (!emittedFallbackScreenGeo) {
                            rpFiles["models/entity/${safeModId}_display_screen.geo.json"] =
                                buildFallbackScreenGeo(safeModId).toByteArray()
                            emittedFallbackScreenGeo = true
                        }
                        "geometry.$safeModId.display_screen"
                    }
                    val texKey = if (blockTextures.isNotEmpty()) {
                        "$safeModId:${blockTextures.keys.first()}"
                    } else {
                        null
                    }

                    bpFiles["blocks/${asset.id}.json"] = buildInteractiveBlockJson(
                        fullId = fullEntityId,
                        modId = safeModId,
                        geometryId = geoId,
                        textureKey = texKey,
                        lightEmission = 12,
                        isDisplay = true
                    ).toByteArray()

                    // Also provide a large flat entity screen variant for clean 16:9 placement
                    val screenEntityId = "${fullEntityId}_panel"
                    val texPath = asset.texturePath ?: ensureFallbackTexture(
                        rpFiles = rpFiles,
                        texPath = "textures/entity/${safeModId}_screen",
                        rgb = 0x1E293B
                    )
                    bpFiles["entities/${asset.id}_panel.json"] = buildDisplayEntityJson(screenEntityId).toByteArray()
                    rpFiles["entity/${asset.id}_panel.entity.json"] = buildClientEntity(
                        fullId = screenEntityId,
                        modId = safeModId,
                        geoId = geoId,
                        texturePath = texPath,
                        useVehicleAnimations = false,
                        eggBase = "#8B5CF6",
                        eggOverlay = "#0F172A"
                    ).toByteArray()

                    langEntries["tile.$fullEntityId.name"] = asset.displayName
                    langEntries["entity.$screenEntityId.name"] = "${asset.displayName} (16:9 Panel)"
                    langEntries["item.spawn_egg.entity.$screenEntityId.name"] = "Place ${asset.displayName}"
                }

                InteractiveArchetype.SEAT_FURNITURE -> {
                    seats.add(asset)
                    val geoId = asset.geoIdentifier
                    val texKey = when {
                        blockTextures.containsKey(asset.id) || itemTextures.containsKey(asset.id) -> "$safeModId:${asset.id}"
                        else -> blockTextures.keys.firstOrNull()?.let { "$safeModId:$it" }
                    }
                    bpFiles["blocks/${asset.id}.json"] = buildInteractiveBlockJson(
                        fullId = fullEntityId,
                        modId = safeModId,
                        geometryId = geoId,
                        textureKey = texKey,
                        lightEmission = 0,
                        isDisplay = false
                    ).toByteArray()
                    langEntries["tile.$fullEntityId.name"] = asset.displayName
                }

                InteractiveArchetype.INTERACTIVE_BLOCK -> {
                    interactiveBlocks.add(asset)
                    val texKey = when {
                        blockTextures.containsKey(asset.id) || itemTextures.containsKey(asset.id) -> "$safeModId:${asset.id}"
                        else -> blockTextures.keys.firstOrNull()?.let { "$safeModId:$it" }
                    }
                    bpFiles["blocks/${asset.id}.json"] = buildInteractiveBlockJson(
                        fullId = fullEntityId,
                        modId = safeModId,
                        geometryId = asset.geoIdentifier,
                        textureKey = texKey,
                        lightEmission = if (asset.id.contains("lamp") || asset.id.contains("light") || asset.id.contains("atm")) 8 else 0,
                        isDisplay = false
                    ).toByteArray()
                    langEntries["tile.$fullEntityId.name"] = asset.displayName
                }

                InteractiveArchetype.MOB_HOSTILE,
                InteractiveArchetype.MOB_FRIENDLY -> {
                    val isFirstMob = mobs.isEmpty()
                    mobs.add(asset)
                    val hostile = asset.archetype == InteractiveArchetype.MOB_HOSTILE
                    val profile = BedrockEntityAiTranslator.buildProfile(
                        entityId = asset.id,
                        hostile = hostile,
                        aiHintsByEntity = aiHintsByEntity
                    )
                    val geoId = asset.geoIdentifier ?: run {
                        if (!emittedFallbackMobGeo) {
                            rpFiles["models/entity/${safeModId}_mob_body.geo.json"] =
                                BedrockEntityAiTranslator.buildArticulatedMobGeo(safeModId).toByteArray()
                            emittedFallbackMobGeo = true
                        }
                        "geometry.$safeModId.mob_body"
                    }
                    if (isFirstMob) {
                        rpFiles["animations/$safeModId.entity.animation.json"] =
                            BedrockEntityAiTranslator.buildEntityAnimationsJson(safeModId).toByteArray()
                        rpFiles["animation_controllers/$safeModId.entity.animation_controllers.json"] =
                            BedrockEntityAiTranslator.buildEntityAnimationControllerJson(safeModId).toByteArray()
                        animationsCount += 6
                    }
                    val texPath = asset.texturePath ?: ensureFallbackTexture(
                        rpFiles = rpFiles,
                        texPath = "textures/entity/${safeModId}_${asset.id}",
                        rgb = if (hostile) 0xDC2626 else 0x22C55E
                    )
                    bpFiles["entities/${asset.id}.json"] = BedrockEntityAiTranslator.buildBehaviorEntityWithComponentGroups(
                        fullId = fullEntityId,
                        modId = safeModId,
                        profile = profile
                    ).toByteArray()
                    rpFiles["entity/${asset.id}.entity.json"] = buildClientEntity(
                        fullId = fullEntityId,
                        modId = safeModId,
                        geoId = geoId,
                        texturePath = texPath,
                        useVehicleAnimations = false,
                        eggBase = if (hostile) "#EF4444" else "#22C55E",
                        eggOverlay = "#0F172A",
                        enableDoors = false,
                        useEntityAiAnimations = true
                    ).toByteArray()
                    langEntries["entity.$fullEntityId.name"] = asset.displayName
                    langEntries["item.spawn_egg.entity.$fullEntityId.name"] = "Spawn ${asset.displayName}"
                }

                InteractiveArchetype.ACTION_ITEM -> {
                    actionItems.add(fullEntityId)
                }
            }
        }

        // Emit universal interactive placeable blocks for remaining block textures (capped at 48)
        var genericBlocksCount = 0
        for ((rawBlockName, _) in blockTextures) {
            if (genericBlocksCount >= 48) break
            val bId = sanitizeId(rawBlockName)
            val blockPath = "blocks/$bId.json"
            if (bId.length >= 2 && !bpFiles.containsKey(blockPath)) {
                val fullBlockId = "$safeModId:$bId"
                val geoId = availableGeos[rawBlockName]
                    ?: availableGeos.entries.firstOrNull { sanitizeId(it.key) == bId }?.value
                bpFiles[blockPath] = BedrockContentFactory.buildGenericBlockJson(
                    fullId = fullBlockId,
                    modId = safeModId,
                    textureKey = "$safeModId:$bId",
                    geoId = geoId
                ).toByteArray()
                langEntries.putIfAbsent("tile.$fullBlockId.name", prettyName(bId))
                genericBlocksCount++
            }
        }

        // Emit shared seat anchor entity if mod has chairs/furniture
        if (seats.isNotEmpty()) {
            bpFiles["entities/velocity_seat_anchor.json"] = buildSeatAnchorEntityJson("$safeModId:seat_anchor").toByteArray()
        }

        // Classify interactive action item archetypes from itemTextures
        val gunIds = mutableListOf<String>()
        val wandIds = mutableListOf<String>()
        val throwableIds = mutableListOf<String>()
        val backpackIds = mutableListOf<String>()
        for (rawItem in itemTextures.keys) {
            val shortId = sanitizeId(rawItem)
            val fullItemId = "$safeModId:$shortId"
            when {
                BedrockContentFactory.RANGED_GUN_KEYS.any { shortId.contains(it) } -> gunIds.add(fullItemId)
                BedrockContentFactory.MAGIC_WAND_KEYS.any { shortId.contains(it) } -> wandIds.add(fullItemId)
                BedrockContentFactory.THROWABLE_KEYS.any { shortId.contains(it) } -> throwableIds.add(fullItemId)
                BedrockContentFactory.BACKPACK_KEYS.any { shortId.contains(it) } -> backpackIds.add(fullItemId)
            }
        }

        // Ensure universal controller wrench item for vehicles, screens, mobs, & blocks
        val hasAnyInteractive = vehicles.isNotEmpty() || screens.isNotEmpty() ||
            seats.isNotEmpty() || interactiveBlocks.isNotEmpty() ||
            mobs.isNotEmpty() || genericBlocksCount > 0
        if (hasAnyInteractive) {
            val wrenchId = "$safeModId:velocity_controller"
            bpFiles["items/velocity_controller.json"] = buildActionKeyItem(
                identifier = wrenchId,
                iconKey = itemTextures.keys.firstOrNull()?.let { "$safeModId:$it" } ?: "velocity_wrench"
            ).toByteArray()
            langEntries["item.$wrenchId.name"] = "${prettyName(modName)} Controller"
            langEntries["action.interact.ride.car"] = "Drive Vehicle"
            langEntries["action.interact.velocity.control"] = "Open Controls"
        }

        if (renderControllers.length() > 0) {
            rpFiles["render_controllers/$safeModId.render_controllers.json"] = JSONObject()
                .put("format_version", "1.8.0")
                .put("render_controllers", renderControllers)
                .toString(2)
                .toByteArray()
        }

        // Collect all interactive items for Script API trigger
        itemTextures.keys.take(48).forEach { shortName ->
            actionItems.add("$safeModId:${sanitizeId(shortName)}")
        }

        // Emit universal placeable prop entity so ANY Java mod item can be placed in the world (Sneak + Tap)
        val hasPlaceableItems = itemTextures.isNotEmpty()
        if (hasPlaceableItems) {
            val placedId = "$safeModId:placed_item"
            bpFiles["entities/placed_item.json"] = buildDisplayEntityJson(placedId).toByteArray()
            val propTex = itemTextures.values.firstOrNull()
                ?: blockTextures.values.firstOrNull()
                ?: ensureFallbackTexture(rpFiles, "textures/entity/${safeModId}_prop", 0x38BDF8)
            val propGeo = "geometry.$safeModId.placed_prop"
            rpFiles["models/entity/${safeModId}_placed_prop.geo.json"] = buildPlacedPropGeo(propGeo).toByteArray()
            rpFiles["entity/placed_item.entity.json"] = buildClientEntity(
                fullId = placedId,
                modId = safeModId,
                geoId = propGeo,
                texturePath = propTex,
                useVehicleAnimations = false,
                eggBase = "#38BDF8",
                eggOverlay = "#0F172A",
                enableDoors = false
            ).toByteArray()
            langEntries["entity.$placedId.name"] = "${prettyName(modName)} Placed Item"
        }

        // Collect ALL generated block IDs so every screen, seat, ATM, machine & block is placeable on tap!
        val allPlaceableBlockIds = bpFiles.keys
            .filter { it.startsWith("blocks/") && it.endsWith(".json") }
            .map { "$safeModId:${it.removePrefix("blocks/").removeSuffix(".json")}" }
            .take(128)

        // Generate real Bedrock Script API module (scripts/main.js)
        val shouldGenerateScript = hasAnyInteractive || actionItems.isNotEmpty() ||
            gunIds.isNotEmpty() || wandIds.isNotEmpty() || throwableIds.isNotEmpty() || backpackIds.isNotEmpty()
        if (shouldGenerateScript) {
            val scriptJs = buildScriptApiMainJs(
                modId = safeModId,
                modName = modName,
                vehicles = vehicles,
                screens = screens,
                seats = seats,
                interactiveBlocks = interactiveBlocks,
                guns = gunIds,
                wands = wandIds,
                throwables = throwableIds,
                backpacks = backpackIds,
                placeableBlocks = allPlaceableBlockIds,
                soundIds = soundIds
            )
            bpFiles["scripts/main.js"] = scriptJs.toByteArray()
        }

        // Build honest Compatibility Findings
        if (vehicles.isNotEmpty()) {
            val names = vehicles.take(3).joinToString { it.displayName }
            findings.add(
                CompatibilityFinding(
                    category = "Driveable Vehicles",
                    title = "Generated ${vehicles.size} Articulated Vehicle(s)",
                    detail = "Built $names with multi-part car geometry, spinning wheels, swinging door_left/door_right animations, trunk storage, painted 64x64 textures, and surface-exact key placement.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (mobs.isNotEmpty()) {
            val hostileCount = mobs.count { it.archetype == InteractiveArchetype.MOB_HOSTILE }
            val friendlyCount = mobs.size - hostileCount
            findings.add(
                CompatibilityFinding(
                    category = "Mobs & Entities",
                    title = "Generated ${mobs.size} AI Mob(s) ($hostileCount hostile, $friendlyCount pet/NPC)",
                    detail = "Added Bedrock AI behaviors (melee/target tracking or tame/follow), health, collision boxes, animations, and spawn eggs.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (screens.isNotEmpty()) {
            findings.add(
                CompatibilityFinding(
                    category = "Interactive Screens",
                    title = "Built ${screens.size} Display Block(s) & 16:9 Panels",
                    detail = "Added Bedrock interactive screen blocks with Script API UI controls (power, label/URL metadata, brightness, slide cycle).",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (seats.isNotEmpty() || interactiveBlocks.isNotEmpty() || genericBlocksCount > 0) {
            findings.add(
                CompatibilityFinding(
                    category = "Interactive Blocks",
                    title = "Generated ${seats.size} Seat(s) & ${interactiveBlocks.size + genericBlocksCount} Placeable Block(s)",
                    detail = "Wired custom_components onPlayerInteract events via Bedrock 1.21 Script API so blocks respond when tapped.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (gunIds.isNotEmpty() || wandIds.isNotEmpty() || throwableIds.isNotEmpty() || backpackIds.isNotEmpty()) {
            findings.add(
                CompatibilityFinding(
                    category = "Weapons, Magic & Gear",
                    title = "Wired ${gunIds.size} Gun(s), ${wandIds.size} Wand(s), ${throwableIds.size} Throwable(s), ${backpackIds.size} Backpack(s)",
                    detail = "Added projectile launching, elemental buffs/dashes, throwables, and persistent backpack stash menus via Script API itemUse.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (shouldGenerateScript) {
            findings.add(
                CompatibilityFinding(
                    category = "Script API Engine",
                    title = "Bundled @minecraft/server + UI Bridge",
                    detail = "Generated scripts/main.js with dynamic properties, vehicle boost/horn/pickup UI, weapons/magic/backpacks, and interactive block forms.",
                    severity = FindingSeverity.CONVERTED
                )
            )
        }
        if (hasWebMedia) {
            findings.add(
                CompatibilityFinding(
                    category = "Bedrock Engine Limit",
                    title = "Live Web Browser / Video Streaming Not Native",
                    detail = "Minecraft Bedrock blocks add-ons from embedding Chromium (CEF/MCEF) or streaming live YouTube/HTTP video onto world blocks. The screen block & URL controller UI are built, while live video requires an external server texture proxy.",
                    severity = FindingSeverity.UNSUPPORTED
                )
            )
        }

        return InteractiveGenerationResult(
            bpFiles = bpFiles,
            rpFiles = rpFiles,
            langEntries = langEntries,
            vehiclesCount = vehicles.size,
            displayScreensCount = screens.size,
            interactiveBlocksCount = seats.size + interactiveBlocks.size + genericBlocksCount,
            actionItemsCount = actionItems.distinct().size,
            animationsCount = animationsCount,
            hasScriptApi = shouldGenerateScript,
            detectedWebMediaLimitation = hasWebMedia,
            detectedVehicleMod = isVehicleMod || vehicles.isNotEmpty(),
            findings = findings
        )
    }

    private fun classifyAsset(
        id: String,
        isVehicleMod: Boolean,
        isDisplayMod: Boolean
    ): InteractiveArchetype? = when {
        AIR_VEHICLE_KEYS.any { id.contains(it) } -> InteractiveArchetype.VEHICLE_AIR
        WATER_VEHICLE_KEYS.any { id.contains(it) } -> InteractiveArchetype.VEHICLE_WATER
        GROUND_VEHICLE_KEYS.any { id.contains(it) } -> InteractiveArchetype.VEHICLE_GROUND
        DISPLAY_SCREEN_KEYS.any { id.contains(it) } -> InteractiveArchetype.DISPLAY_SCREEN
        SEAT_KEYS.any { id.contains(it) } -> InteractiveArchetype.SEAT_FURNITURE
        BedrockContentFactory.isMobAsset(id) ->
            if (BedrockContentFactory.isHostileMob(id)) InteractiveArchetype.MOB_HOSTILE
            else InteractiveArchetype.MOB_FRIENDLY
        INTERACTIVE_BLOCK_KEYS.any { id.contains(it) } -> InteractiveArchetype.INTERACTIVE_BLOCK
        isDisplayMod -> InteractiveArchetype.DISPLAY_SCREEN
        isVehicleMod && !id.contains("item") && !id.contains("part") && !id.contains("key") -> InteractiveArchetype.VEHICLE_GROUND
        else -> null
    }

    private fun buildVehicleBehaviorEntity(
        fullId: String,
        modId: String,
        archetype: InteractiveArchetype
    ): String {
        val isAir = archetype == InteractiveArchetype.VEHICLE_AIR
        val isWater = archetype == InteractiveArchetype.VEHICLE_WATER
        val speed = when {
            isAir -> 0.55
            isWater -> 0.42
            else -> 0.38
        }
        val boxWidth = if (isAir) 2.4 else 1.8
        val boxHeight = if (isAir) 1.6 else 1.35

        val seats = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("position", JSONArray().put(0.0).put(0.65).put(0.15))
                    put("min_rider_count", 0)
                    put("max_rider_count", 2)
                }
            )
            put(
                JSONObject().apply {
                    put("position", JSONArray().put(0.0).put(0.65).put(-0.75))
                    put("min_rider_count", 1)
                    put("max_rider_count", 2)
                }
            )
        }

        val components = JSONObject().apply {
            put("minecraft:type_family", JSONObject().put("family", JSONArray().put("vehicle").put("velocity_vehicle").put(modId)))
            put("minecraft:collision_box", JSONObject().put("width", boxWidth).put("height", boxHeight))
            put("minecraft:health", JSONObject().put("value", 100).put("max", 100))
            put("minecraft:knockback_resistance", JSONObject().put("value", 0.9))
            put("minecraft:pushable", JSONObject().put("is_pushable", false).put("is_pushable_by_piston", true))
            put("minecraft:movement", JSONObject().put("value", speed))
            put("minecraft:movement.basic", JSONObject())
            put("minecraft:jump.static", JSONObject().put("jump_power", if (isAir) 0.85 else 0.42))
            put("minecraft:navigation.walk", JSONObject().put("can_walk", true).put("can_swim", isWater))
            put("minecraft:physics", JSONObject().put("has_gravity", !isAir).put("has_collision", true))
            put("minecraft:is_tamed", JSONObject())
            put("minecraft:is_saddled", JSONObject())
            put("minecraft:is_controllable", JSONObject())
            put("minecraft:input_ground_controlled", JSONObject())
            if (isAir) {
                put("minecraft:can_fly", JSONObject())
                put("minecraft:can_power_jump", JSONObject())
            }
            if (isWater) {
                put("minecraft:buoyant", JSONObject().put("base_buoyancy", 1.0).put("apply_gravity", true))
            }
            put(
                "minecraft:rideable",
                JSONObject().apply {
                    put("seat_count", 2)
                    put("family_types", JSONArray().put("player"))
                    put("interact_text", "action.interact.ride.car")
                    put("crouching_skip_interact", true)
                    put("pull_in_entities", false)
                    put("rider_can_interact", false)
                    put("seats", seats)
                }
            )
            put(
                "minecraft:behavior.player_ride_tamed",
                JSONObject().put("priority", 0)
            )
            put(
                "minecraft:loot",
                JSONObject()
            )
        }

        val properties = JSONObject().put(
            "velocity:doors_open",
            JSONObject()
                .put("type", "bool")
                .put("client_sync", true)
                .put("default", false)
        )

        return JSONObject().apply {
            put("format_version", "1.21.0")
            put(
                "minecraft:entity",
                JSONObject().apply {
                    put(
                        "description",
                        JSONObject().apply {
                            put("identifier", fullId)
                            put("is_spawnable", true)
                            put("is_summonable", true)
                            put("is_experimental", false)
                            put("properties", properties)
                        }
                    )
                    put("components", components)
                }
            )
        }.toString(2).replace("\\/", "/")
    }

    private fun buildDisplayEntityJson(fullId: String): String = JSONObject().apply {
        put("format_version", "1.21.0")
        put(
            "minecraft:entity",
            JSONObject().apply {
                put(
                    "description",
                    JSONObject().apply {
                        put("identifier", fullId)
                        put("is_spawnable", true)
                        put("is_summonable", true)
                        put("is_experimental", false)
                    }
                )
                put(
                    "components",
                    JSONObject().apply {
                        put("minecraft:type_family", JSONObject().put("family", JSONArray().put("velocity_screen").put("inanimate")))
                        put("minecraft:collision_box", JSONObject().put("width", 2.0).put("height", 1.5))
                        put("minecraft:health", JSONObject().put("value", 20).put("max", 20))
                        put("minecraft:physics", JSONObject().put("has_gravity", false).put("has_collision", true))
                        put("minecraft:pushable", JSONObject().put("is_pushable", false).put("is_pushable_by_piston", false))
                        put("minecraft:knockback_resistance", JSONObject().put("value", 1.0))
                        put("minecraft:nameable", JSONObject().put("allow_name_tag_renaming", true).put("always_show", true))
                    }
                )
            }
        )
    }.toString(2)

    private fun buildSeatAnchorEntityJson(fullId: String): String = JSONObject().apply {
        put("format_version", "1.21.0")
        put(
            "minecraft:entity",
            JSONObject().apply {
                put(
                    "description",
                    JSONObject().apply {
                        put("identifier", fullId)
                        put("is_spawnable", false)
                        put("is_summonable", true)
                        put("is_experimental", false)
                    }
                )
                put(
                    "components",
                    JSONObject().apply {
                        put("minecraft:type_family", JSONObject().put("family", JSONArray().put("velocity_seat")))
                        put("minecraft:collision_box", JSONObject().put("width", 0.2).put("height", 0.2))
                        put("minecraft:physics", JSONObject().put("has_gravity", false).put("has_collision", false))
                        put("minecraft:damage_sensor", JSONObject().put("triggers", JSONArray().put(JSONObject().put("deals_damage", false))))
                        put(
                            "minecraft:rideable",
                            JSONObject().apply {
                                put("seat_count", 1)
                                put("family_types", JSONArray().put("player"))
                                put("interact_text", "Sit")
                                put("seats", JSONArray().put(JSONObject().put("position", JSONArray().put(0).put(0.25).put(0))))
                            }
                        )
                    }
                )
            }
        )
    }.toString(2)

    private fun buildClientEntity(
        fullId: String,
        modId: String,
        geoId: String,
        texturePath: String,
        useVehicleAnimations: Boolean,
        eggBase: String,
        eggOverlay: String,
        enableDoors: Boolean = false,
        useEntityAiAnimations: Boolean = false
    ): String {
        val desc = JSONObject().apply {
            put("identifier", fullId)
            put("materials", JSONObject().put("default", "entity_alphatest"))
            put("textures", JSONObject().put("default", texturePath.removeSuffix(".png")))
            put("geometry", JSONObject().put("default", geoId))
            put("render_controllers", JSONArray().put("controller.render.$modId.default"))
            put(
                "spawn_egg",
                JSONObject()
                    .put("base_color", eggBase)
                    .put("overlay_color", eggOverlay)
            )
            if (useVehicleAnimations) {
                val anims = JSONObject()
                    .put("drive", "animation.$modId.drive")
                    .put("idle", "animation.$modId.idle")
                    .put("move_ctrl", "controller.animation.$modId.vehicle")
                val animate = JSONArray().put("move_ctrl")
                if (enableDoors) {
                    anims.put("doors_open", "animation.$modId.doors_open")
                    anims.put("doors_closed", "animation.$modId.doors_closed")
                    anims.put("door_ctrl", "controller.animation.$modId.doors")
                    animate.put("door_ctrl")
                }
                put("animations", anims)
                put("scripts", JSONObject().put("animate", animate))
            } else if (useEntityAiAnimations) {
                val anims = JSONObject()
                    .put("entity_idle", "animation.$modId.entity_idle")
                    .put("entity_walk", "animation.$modId.entity_walk")
                    .put("entity_attack", "animation.$modId.entity_attack")
                    .put("entity_sit", "animation.$modId.entity_sit")
                    .put("entity_fly", "animation.$modId.entity_fly")
                    .put("entity_swim", "animation.$modId.entity_swim")
                    .put("entity_ctrl", "controller.animation.$modId.entity_states")
                put("animations", anims)
                put("scripts", JSONObject().put("animate", JSONArray().put("entity_ctrl")))
            }
        }
        return JSONObject().apply {
            put("format_version", "1.10.0")
            put("minecraft:client_entity", JSONObject().put("description", desc))
        }.toString(2).replace("\\/", "/")
    }

    private fun buildPlacedPropGeo(geoId: String): String = JSONObject()
        .put("format_version", "1.12.0")
        .put(
            "minecraft:geometry",
            JSONArray().put(
                JSONObject()
                    .put(
                        "description",
                        JSONObject()
                            .put("identifier", geoId)
                            .put("texture_width", 16)
                            .put("texture_height", 16)
                            .put("visible_bounds_width", 1.5)
                            .put("visible_bounds_height", 1.5)
                            .put("visible_bounds_offset", JSONArray().put(0).put(0.5).put(0))
                    )
                    .put(
                        "bones",
                        JSONArray().put(
                            JSONObject()
                                .put("name", "root")
                                .put("pivot", JSONArray().put(0).put(0).put(0))
                                .put(
                                    "cubes",
                                    JSONArray().put(
                                        JSONObject()
                                            .put("origin", JSONArray().put(-6).put(0).put(-6))
                                            .put("size", JSONArray().put(12).put(12).put(12))
                                            .put("uv", JSONArray().put(0).put(0))
                                    )
                                )
                        )
                    )
            )
        ).toString(2).replace("\\/", "/")

    private fun buildInteractiveBlockJson(
        fullId: String,
        modId: String,
        geometryId: String?,
        textureKey: String?,
        lightEmission: Int,
        isDisplay: Boolean
    ): String {
        val components = JSONObject().apply {
            put("minecraft:destructible_by_mining", JSONObject().put("seconds_to_destroy", 1.5))
            put("minecraft:destructible_by_explosion", JSONObject().put("explosion_resistance", 5.0))
            put(
                "minecraft:collision_box",
                if (isDisplay) {
                    JSONObject()
                        .put("origin", JSONArray().put(-8).put(0).put(-2))
                        .put("size", JSONArray().put(16).put(16).put(4))
                } else {
                    JSONObject()
                        .put("origin", JSONArray().put(-8).put(0).put(-8))
                        .put("size", JSONArray().put(16).put(16).put(16))
                }
            )
            put("minecraft:selection_box", true)
            if (lightEmission > 0) {
                put("minecraft:light_emission", lightEmission.coerceIn(0, 15))
            }
            if (!geometryId.isNullOrBlank()) {
                put("minecraft:geometry", geometryId)
            }
            if (!textureKey.isNullOrBlank()) {
                put(
                    "minecraft:material_instances",
                    JSONObject().put(
                        "*",
                        JSONObject()
                            .put("texture", textureKey)
                            .put("render_method", "opaque")
                    )
                )
            }
            put("minecraft:custom_components", JSONArray().put("$modId:interactive_block"))
        }

        return JSONObject().apply {
            put("format_version", "1.21.0")
            put(
                "minecraft:block",
                JSONObject().apply {
                    put(
                        "description",
                        JSONObject().apply {
                            put("identifier", fullId)
                            put(
                                "menu_category",
                                JSONObject().put("category", "construction")
                            )
                        }
                    )
                    put("components", components)
                }
            )
        }.toString(2)
    }

    private fun buildActionKeyItem(identifier: String, iconKey: String): String = JSONObject().apply {
        put("format_version", "1.21.0")
        put(
            "minecraft:item",
            JSONObject().apply {
                put(
                    "description",
                    JSONObject().apply {
                        put("identifier", identifier)
                        put("menu_category", JSONObject().put("category", "equipment"))
                    }
                )
                put(
                    "components",
                    JSONObject().apply {
                        put("minecraft:icon", iconKey)
                        put("minecraft:max_stack_size", 1)
                        put("minecraft:hand_equipped", true)
                    }
                )
            }
        )
    }.toString(2)

    private fun buildFallbackVehicleGeo(modId: String): String {
        val cubes = JSONArray().apply {
            // Main lower chassis
            put(cube(origin = listOf(-12, 4, -22), size = listOf(24, 9, 44)))
            // Cabin / roof
            put(cube(origin = listOf(-10, 13, -10), size = listOf(20, 10, 22)))
            // 4 wheels
            put(cube(origin = listOf(-15, 0, 10), size = listOf(4, 9, 9)))
            put(cube(origin = listOf(11, 0, 10), size = listOf(4, 9, 9)))
            put(cube(origin = listOf(-15, 0, -19), size = listOf(4, 9, 9)))
            put(cube(origin = listOf(11, 0, -19), size = listOf(4, 9, 9)))
        }
        return JSONObject().apply {
            put("format_version", "1.12.0")
            put(
                "minecraft:geometry",
                JSONArray().put(
                    JSONObject().apply {
                        put(
                            "description",
                            JSONObject().apply {
                                put("identifier", "geometry.$modId.vehicle_chassis")
                                put("texture_width", 64)
                                put("texture_height", 64)
                                put("visible_bounds_width", 4)
                                put("visible_bounds_height", 3)
                                put("visible_bounds_offset", JSONArray().put(0).put(1).put(0))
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
        }.toString(2)
    }

    private fun buildFallbackMobGeo(modId: String): String {
        val cubes = JSONArray().apply {
            put(cube(origin = listOf(-4, 0, -2), size = listOf(4, 12, 4)))
            put(cube(origin = listOf(0, 0, -2), size = listOf(4, 12, 4)))
            put(cube(origin = listOf(-4, 12, -2), size = listOf(8, 12, 4)))
            put(cube(origin = listOf(-8, 12, -2), size = listOf(4, 12, 4)))
            put(cube(origin = listOf(4, 12, -2), size = listOf(4, 12, 4)))
            put(cube(origin = listOf(-4, 24, -4), size = listOf(8, 8, 8)))
        }
        return JSONObject().apply {
            put("format_version", "1.12.0")
            put(
                "minecraft:geometry",
                JSONArray().put(
                    JSONObject().apply {
                        put(
                            "description",
                            JSONObject().apply {
                                put("identifier", "geometry.$modId.mob_body")
                                put("texture_width", 64)
                                put("texture_height", 64)
                                put("visible_bounds_width", 2)
                                put("visible_bounds_height", 3)
                                put("visible_bounds_offset", JSONArray().put(0).put(1.5).put(0))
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
        }.toString(2)
    }

    private fun buildFallbackScreenGeo(modId: String): String {
        val cubes = JSONArray().apply {
            // 16:9 widescreen display frame
            put(cube(origin = listOf(-24, 4, -2), size = listOf(48, 27, 4)))
            // Stand base
            put(cube(origin = listOf(-8, 0, -4), size = listOf(16, 4, 8)))
        }
        return JSONObject().apply {
            put("format_version", "1.12.0")
            put(
                "minecraft:geometry",
                JSONArray().put(
                    JSONObject().apply {
                        put(
                            "description",
                            JSONObject().apply {
                                put("identifier", "geometry.$modId.display_screen")
                                put("texture_width", 64)
                                put("texture_height", 64)
                                put("visible_bounds_width", 4)
                                put("visible_bounds_height", 3)
                                put("visible_bounds_offset", JSONArray().put(0).put(1.5).put(0))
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
        }.toString(2)
    }

    private fun cube(origin: List<Int>, size: List<Int>): JSONObject = JSONObject().apply {
        put("origin", JSONArray().put(origin[0]).put(origin[1]).put(origin[2]))
        put("size", JSONArray().put(size[0]).put(size[1]).put(size[2]))
        put("uv", JSONArray().put(0).put(0))
    }

    private fun ensureFallbackTexture(
        rpFiles: MutableMap<String, ByteArray>,
        texPath: String,
        rgb: Int
    ): String {
        val filePath = "$texPath.png"
        if (!rpFiles.containsKey(filePath)) {
            rpFiles[filePath] = makeSolidPng1x1(rgb)
        }
        return texPath
    }

    // Valid minimal 1x1 PNG generator with CRC32 so fallback textures always decode in Bedrock
    private fun makeSolidPng1x1(rgb: Int): ByteArray {
        val r = ((rgb shr 16) and 0xFF).toByte()
        val g = ((rgb shr 8) and 0xFF).toByte()
        val b = (rgb and 0xFF).toByte()
        val raw = byteArrayOf(0, r, g, b, 0xFF.toByte())
        val deflated = java.io.ByteArrayOutputStream().also { baos ->
            java.util.zip.DeflaterOutputStream(baos).use { it.write(raw) }
        }.toByteArray()

        fun chunk(type: String, data: ByteArray): ByteArray {
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            val out = java.io.ByteArrayOutputStream()
            val len = java.nio.ByteBuffer.allocate(4).putInt(data.size).array()
            out.write(len)
            out.write(typeBytes)
            out.write(data)
            val crc = java.util.zip.CRC32()
            crc.update(typeBytes)
            crc.update(data)
            out.write(java.nio.ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
            return out.toByteArray()
        }

        val ihdr = java.nio.ByteBuffer.allocate(13)
            .putInt(1).putInt(1).put(8).put(6).put(0).put(0).put(0).array()
        val out = java.io.ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(chunk("IHDR", ihdr))
        out.write(chunk("IDAT", deflated))
        out.write(chunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    private fun buildScriptApiMainJs(
        modId: String,
        modName: String,
        vehicles: List<DetectedModAsset>,
        screens: List<DetectedModAsset>,
        seats: List<DetectedModAsset>,
        interactiveBlocks: List<DetectedModAsset>,
        guns: List<String>,
        wands: List<String>,
        throwables: List<String>,
        backpacks: List<String>,
        placeableBlocks: List<String>,
        soundIds: List<String>
    ): String {
        val vehicleKeysJson = JSONArray().apply {
            vehicles.forEach { v ->
                put(JSONObject().put("key", "$modId:${v.id}_key").put("entity", "$modId:${v.id}").put("name", v.displayName))
            }
        }.toString()
        val screenIdsJson = JSONArray().apply {
            screens.forEach { put("$modId:${it.id}") }
        }.toString()
        val seatIdsJson = JSONArray().apply {
            seats.forEach { put("$modId:${it.id}") }
        }.toString()
        val gunIdsJson = JSONArray().apply { guns.forEach { put(it) } }.toString()
        val wandIdsJson = JSONArray().apply { wands.forEach { put(it) } }.toString()
        val throwableIdsJson = JSONArray().apply { throwables.forEach { put(it) } }.toString()
        val backpackIdsJson = JSONArray().apply { backpacks.forEach { put(it) } }.toString()
        val placeableBlockIdsJson = JSONArray().apply { placeableBlocks.forEach { put(it) } }.toString()
        val firstSound = soundIds.firstOrNull() ?: "random.click"

        return """
import { world, system } from "@minecraft/server";
import { ActionFormData, ModalFormData } from "@minecraft/server-ui";

const MOD_ID = "$modId";
const MOD_NAME = "${modName.replace("\"", "\\\"")}";
const VEHICLE_KEYS = $vehicleKeysJson;
const SCREEN_IDS = new Set($screenIdsJson);
const SEAT_IDS = new Set($seatIdsJson);
const GUN_IDS = new Set($gunIdsJson);
const WAND_IDS = new Set($wandIdsJson);
const THROWABLE_IDS = new Set($throwableIdsJson);
const BACKPACK_IDS = new Set($backpackIdsJson);
const PLACEABLE_BLOCKS = new Set($placeableBlockIdsJson);
const CONTROLLER_ID = MOD_ID + ":velocity_controller";
const SEAT_ENTITY_ID = MOD_ID + ":seat_anchor";
const PLACED_ITEM_ID = MOD_ID + ":placed_item";
const DEFAULT_SOUND = "$firstSound";

function openBackpackMenu(player, itemId) {
  const key = "vbag_" + player.id + "_" + itemId;
  let notes = "Saved gear & notes";
  try {
    const raw = world.getDynamicProperty(key);
    if (typeof raw === "string") notes = raw;
  } catch (_) {}

  const form = new ActionFormData()
    .title(MOD_NAME + " Backpack")
    .body("Virtual stash note:\n" + notes)
    .button("Edit Stash Note")
    .button("Grab Starter Supplies")
    .button("Heal & Restore Hunger");

  form.show(player).then((res) => {
    if (res.canceled) return;
    if (res.selection === 0) {
      new ModalFormData()
        .title("Backpack Stash Note")
        .textField("Note", "Write coordinates or gear list", notes)
        .show(player).then((mRes) => {
          if (mRes.canceled) return;
          try {
            world.setDynamicProperty(key, String(mRes.formValues[0] || ""));
          } catch (_) {}
          player.sendMessage("§a[Velocity]§r Backpack note saved.");
        });
    } else if (res.selection === 1) {
      player.runCommandAsync("give @s torch 16");
      player.runCommandAsync("give @s cooked_beef 8");
      player.playSound("random.pop");
    } else if (res.selection === 2) {
      player.addEffect("regeneration", 100, { amplifier: 1 });
      player.addEffect("saturation", 60, { amplifier: 1 });
      player.playSound("random.orb");
    }
  });
}

function openScreenMenu(player, block) {
  const key = "vscreen_" + block.x + "_" + block.y + "_" + block.z;
  let saved = { power: true, label: MOD_NAME + " Display", url: "", brightness: 100 };
  try {
    const raw = world.getDynamicProperty(key);
    if (typeof raw === "string") saved = Object.assign(saved, JSON.parse(raw));
  } catch (_) {}

  const form = new ModalFormData()
    .title(MOD_NAME + " Screen Controls")
    .toggle("Screen Power", saved.power)
    .textField("Display Label", "e.g. Lobby Video", saved.label)
    .textField("Target URL / Source Note", "https://...", saved.url)
    .slider("Brightness", 10, 100, 10, saved.brightness);

  form.show(player).then((res) => {
    if (res.canceled) return;
    const [power, label, url, brightness] = res.formValues;
    const next = { power, label, url, brightness };
    try {
      world.setDynamicProperty(key, JSON.stringify(next));
    } catch (_) {}
    player.playSound(DEFAULT_SOUND);
    const status = power ? "ON" : "OFF";
    player.sendMessage("§b[Velocity]§r Screen " + status + " | Label: " + (label || "None") + " (" + brightness + "%)");
    if (url && String(url).length > 0) {
      player.sendMessage("§e[Note]§r Saved URL metadata: " + url + " (Live Chromium/video streaming requires an external Bedrock server proxy.)");
    }
  });
}

function openVehicleMenu(player, vehicle) {
  let doorsOpen = false;
  try { doorsOpen = vehicle.getProperty("velocity:doors_open") === true; } catch (_) {}
  const trunkKey = "vtrunk_" + vehicle.id;
  let trunkNote = "Empty trunk";
  try {
    const raw = world.getDynamicProperty(trunkKey);
    if (typeof raw === "string") trunkNote = raw;
  } catch (_) {}

  const form = new ActionFormData()
    .title(MOD_NAME + " Vehicle")
    .body("Control " + vehicle.typeId.split(":")[1].replaceAll("_", " ") + "\nDoors: " + (doorsOpen ? "OPEN" : "CLOSED"))
    .button(doorsOpen ? "Close Doors" : "Open Doors")
    .button("Turbo Boost")
    .button("Honk Horn")
    .button("Open Trunk / Upgrade Notes")
    .button("Repair Vehicle")
    .button("Pick Up Car (Return Key)");

  form.show(player).then((res) => {
    if (res.canceled) return;
    if (res.selection === 0) {
      const next = !doorsOpen;
      try { vehicle.setProperty("velocity:doors_open", next); } catch (_) {}
      player.dimension.playSound(next ? "random.door_open" : "random.door_close", vehicle.location);
      player.sendMessage("§b[Velocity]§r Doors " + (next ? "OPENED" : "CLOSED") + ".");
    } else if (res.selection === 1) {
      const dir = player.getViewDirection();
      vehicle.applyImpulse({ x: dir.x * 1.6, y: 0.15, z: dir.z * 1.6 });
      player.playSound("mob.enderdragon.flap");
    } else if (res.selection === 2) {
      player.dimension.playSound("note.bell", vehicle.location);
    } else if (res.selection === 3) {
      new ModalFormData()
        .title("Trunk & Vehicle Upgrades")
        .textField("Trunk / Upgrade Note", "e.g. Fuel, spare tires, turbo v2", trunkNote)
        .show(player).then((mRes) => {
          if (mRes.canceled) return;
          try { world.setDynamicProperty(trunkKey, String(mRes.formValues[0] || "")); } catch (_) {}
          player.sendMessage("§a[Velocity]§r Saved vehicle trunk note.");
        });
    } else if (res.selection === 4) {
      const hp = vehicle.getComponent("minecraft:health");
      if (hp) hp.resetToMaxValue();
      player.sendMessage("§a[Velocity]§r Vehicle repaired.");
    } else if (res.selection === 5) {
      const keyItem = vehicle.typeId + "_key";
      vehicle.remove();
      player.runCommandAsync("give @s " + keyItem + " 1");
      player.playSound("random.pop");
      player.sendMessage("§e[Velocity]§r Car packed back into your inventory.");
    }
  });
}

function openGlobalController(player) {
  const form = new ActionFormData()
    .title(MOD_NAME + " Controls")
    .body("Converted by Velocity Client • Interactive Bedrock Bridge")
    .button("Spawn Nearest Vehicle")
    .button("Boost Current Ride")
    .button("Honk / Ping");

  form.show(player).then((res) => {
    if (res.canceled) return;
    if (res.selection === 0 && VEHICLE_KEYS.length > 0) {
      const target = VEHICLE_KEYS[0];
      const view = player.getViewDirection();
      const loc = {
        x: player.location.x + view.x * 3,
        y: player.location.y + 0.5,
        z: player.location.z + view.z * 3
      };
      player.dimension.spawnEntity(target.entity, loc);
      player.sendMessage("§b[Velocity]§r Spawned " + target.name + ". Tap it to drive!");
    } else if (res.selection === 1) {
      const riding = player.getComponent("minecraft:riding")?.entityRidingOn;
      if (riding) {
        const dir = player.getViewDirection();
        riding.applyImpulse({ x: dir.x * 1.6, y: 0.15, z: dir.z * 1.6 });
        player.playSound("firework.launch");
      } else {
        player.sendMessage("§e[Velocity]§r Get inside a vehicle first.");
      }
    } else if (res.selection === 2) {
      player.dimension.playSound("note.bell", player.location);
    }
  });
}

function openAtmMenu(player, block) {
  const key = "vatm_" + player.id;
  let balance = 0;
  try {
    const raw = world.getDynamicProperty(key);
    if (typeof raw === "number") balance = raw;
  } catch (_) {}

  new ActionFormData()
    .title(MOD_NAME + " ATM / Terminal")
    .body("Balance: $" + balance)
    .button("Deposit $100")
    .button("Withdraw $100")
    .button("Close")
    .show(player).then((res) => {
      if (res.canceled) return;
      if (res.selection === 0) {
        balance += 100;
        try { world.setDynamicProperty(key, balance); } catch (_) {}
        player.playSound("random.orb");
        player.sendMessage("§a[Velocity ATM]§r Deposited $100. Balance: $" + balance);
      } else if (res.selection === 1) {
        if (balance >= 100) {
          balance -= 100;
          try { world.setDynamicProperty(key, balance); } catch (_) {}
          player.playSound("random.pop");
          player.sendMessage("§e[Velocity ATM]§r Withdrew $100. Balance: $" + balance);
        } else {
          player.sendMessage("§c[Velocity ATM]§r Insufficient balance.");
        }
      }
    });
}

world.beforeEvents.worldInitialize.subscribe((ev) => {
  ev.blockComponentRegistry.registerCustomComponent(MOD_ID + ":interactive_block", {
    onPlayerInteract(e) {
      const player = e.player;
      const block = e.block;
      if (!player || !block) return;
      system.run(() => {
        const lowerId = block.typeId.toLowerCase();
        if (SCREEN_IDS.has(block.typeId)) {
          openScreenMenu(player, block);
        } else if (lowerId.includes("atm") || lowerId.includes("vending") || lowerId.includes("terminal") || lowerId.includes("bank")) {
          openAtmMenu(player, block);
        } else if (SEAT_IDS.has(block.typeId)) {
          const seatPos = { x: block.x + 0.5, y: block.y + 0.1, z: block.z + 0.5 };
          const anchor = block.dimension.spawnEntity(SEAT_ENTITY_ID, seatPos);
          const rideable = anchor.getComponent("minecraft:rideable");
          if (rideable) rideable.addRider(player);
        } else {
          player.playSound(DEFAULT_SOUND);
          player.sendMessage("§b[Velocity]§r Interacted with " + block.typeId);
        }
      });
    }
  });
});

world.afterEvents.itemUseOn.subscribe((ev) => {
  const player = ev.source;
  const item = ev.itemStack;
  const block = ev.block;
  if (!player || !item || !block) return;

  const placePos = {
    x: block.x + 0.5,
    y: block.y + 1.0,
    z: block.z + 0.5
  };

  // 1. Normal tap: Surface-exact vehicle placement from inventory key
  const vMatch = VEHICLE_KEYS.find((v) => v.key === item.typeId);
  if (vMatch) {
    system.run(() => {
      const spawned = player.dimension.spawnEntity(vMatch.entity, placePos);
      spawned.setRotation({ x: 0, y: player.getRotation().y });
      player.dimension.playSound("random.pop", placePos);
      player.sendMessage("§b[Velocity]§r Placed " + vMatch.name + "! Tap to drive or Sneak+Tap to open doors & upgrades.");
    });
    return;
  }

  // 2. Normal tap (NO sneaking needed!): Place any ATM, chair, screen, machine, or mod block cleanly
  if (PLACEABLE_BLOCKS.has(item.typeId)) {
    system.run(() => {
      const target = block.above();
      if (target && target.isAir) {
        try {
          target.setType(item.typeId);
          player.dimension.playSound("dig.stone", placePos);
        } catch (_) {}
      }
    });
    return;
  }

  // 3. Sneak + Tap: Place ANY other handheld Java mod item (food, tools, swords, etc.) as a world display prop
  if (player.isSneaking && item.typeId.startsWith(MOD_ID + ":") && item.typeId !== CONTROLLER_ID) {
    system.run(() => {
      const prop = player.dimension.spawnEntity(PLACED_ITEM_ID, placePos);
      prop.nameTag = item.typeId.split(":")[1].replaceAll("_", " ");
      prop.setRotation({ x: 0, y: player.getRotation().y });
      player.dimension.playSound("random.pop", placePos);
      player.sendMessage("§a[Velocity]§r Placed " + prop.nameTag + " in world!");
    });
  }
});

world.afterEvents.itemUse.subscribe((ev) => {
  const player = ev.source;
  const item = ev.itemStack;
  if (!player || !item) return;

  if (item.typeId === CONTROLLER_ID) {
    system.run(() => openGlobalController(player));
    return;
  }

  const vMatch = VEHICLE_KEYS.find((v) => v.key === item.typeId);
  if (vMatch) {
    const dir = player.getViewDirection();
    const loc = {
      x: player.location.x + dir.x * 3,
      y: player.location.y + 0.5,
      z: player.location.z + dir.z * 3
    };
    const spawned = player.dimension.spawnEntity(vMatch.entity, loc);
    spawned.setRotation({ x: 0, y: player.getRotation().y });
    player.sendMessage("§b[Velocity]§r Spawned " + vMatch.name + "! Tap to ride & drive with WASD / thumbstick.");
    player.playSound("random.pop");
    return;
  }

  if (GUN_IDS.has(item.typeId)) {
    const dir = player.getViewDirection();
    const head = player.getHeadLocation();
    const proj = player.dimension.spawnEntity("minecraft:arrow", {
      x: head.x + dir.x * 1.4,
      y: head.y + dir.y * 1.4 - 0.1,
      z: head.z + dir.z * 1.4
    });
    proj.applyImpulse({ x: dir.x * 2.8, y: dir.y * 2.8, z: dir.z * 2.8 });
    player.dimension.playSound("random.explode", player.location, { volume: 0.45, pitch: 1.6 });
    return;
  }

  if (WAND_IDS.has(item.typeId)) {
    const dir = player.getViewDirection();
    player.applyImpulse({ x: dir.x * 1.2, y: 0.35, z: dir.z * 1.2 });
    player.addEffect("speed", 120, { amplifier: 1 });
    player.addEffect("regeneration", 80, { amplifier: 1 });
    player.dimension.playSound("beacon.power", player.location, { volume: 0.7, pitch: 1.4 });
    player.sendMessage("§d[Velocity]§r Cast spell with " + item.typeId.split(":")[1].replaceAll("_", " "));
    return;
  }

  if (THROWABLE_IDS.has(item.typeId)) {
    const dir = player.getViewDirection();
    const head = player.getHeadLocation();
    const proj = player.dimension.spawnEntity("minecraft:snowball", {
      x: head.x + dir.x * 1.2,
      y: head.y + dir.y * 1.2,
      z: head.z + dir.z * 1.2
    });
    proj.applyImpulse({ x: dir.x * 1.9, y: dir.y * 1.9 + 0.25, z: dir.z * 1.9 });
    player.dimension.playSound("random.bow", player.location);
    return;
  }

  if (BACKPACK_IDS.has(item.typeId)) {
    system.run(() => openBackpackMenu(player, item.typeId));
    return;
  }
});

world.afterEvents.playerInteractWithEntity.subscribe((ev) => {
  const player = ev.player;
  const target = ev.target;
  if (!player || !target) return;
  if (player.isSneaking && target.typeId.startsWith(MOD_ID + ":")) {
    const fam = target.getComponent("minecraft:type_family");
    if (fam?.hasTypeFamily("velocity_vehicle")) {
      system.run(() => openVehicleMenu(player, target));
    } else if (fam?.hasTypeFamily("velocity_screen")) {
      system.run(() => openScreenMenu(player, { x: Math.floor(target.location.x), y: Math.floor(target.location.y), z: Math.floor(target.location.z) }));
    }
  }
});
""".trimIndent()
    }
}
