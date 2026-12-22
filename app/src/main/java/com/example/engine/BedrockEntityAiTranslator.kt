package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

data class JavaEntityAiProfile(
    val isHostile: Boolean,
    val isBoss: Boolean,
    val canFly: Boolean,
    val canSwim: Boolean,
    val isTameable: Boolean,
    val isBreedable: Boolean,
    val isRanged: Boolean,
    val isMountable: Boolean,
    val maxHealth: Int,
    val movementSpeed: Double,
    val flyingSpeed: Double,
    val attackDamage: Int,
    val followRange: Int,
    val knockbackResistance: Double,
    val detectedGoals: List<String>
)

object BedrockEntityAiTranslator {

    private val GOAL_CLASS_SIGNATURES = listOf(
        "MeleeAttackGoal", "ZombieAttackGoal", "SpiderAttackGoal",
        "RangedAttackGoal", "RangedBowAttackGoal", "RangedCrossbowAttackGoal",
        "NearestAttackableTargetGoal", "HurtByTargetGoal",
        "TemptGoal", "FollowOwnerGoal", "SitWhenOrderedToGoal",
        "BreedGoal", "FollowParentGoal", "PanicGoal",
        "LeapAtTargetGoal", "AvoidEntityGoal", "FleeSunGoal",
        "WaterAvoidingRandomStrollGoal", "WaterAvoidingRandomFlyingGoal",
        "RandomStrollGoal", "RandomSwimmingGoal", "FloatGoal",
        "LookAtPlayerGoal", "RandomLookAroundGoal", "SwellGoal", "OpenDoorGoal"
    )

    private val FLY_KEYS = listOf("dragon", "bird", "bat", "phoenix", "parrot", "bee", "wasp", "eagle", "hawk", "owl", "wyvern", "griffin", "fairy", "angel", "ghost", "phantom", "drone")
    private val SWIM_KEYS = listOf("fish", "shark", "dolphin", "whale", "turtle", "squid", "octopus", "eel", "crab", "mermaid", "siren", "guardian", "axolotl")
    private val RANGED_KEYS = listOf("skeleton", "archer", "wizard", "mage", "witch", "sniper", "gunner", "turret", "blaze", "ghast", "ranger", "bandit")
    private val MOUNT_KEYS = listOf("horse", "unicorn", "dragon", "dino", "dinosaur", "pegasus", "camel", "llama", "strider", "ostrich", "griffin", "wyvern", "mount")
    private val BREED_KEYS = listOf("cow", "sheep", "pig", "chicken", "rabbit", "bunny", "fox", "deer", "duck", "capybara", "horse", "dog", "wolf", "cat")

    /**
     * Scans Java `.class` bytecode strings inside a mod archive to extract real Minecraft AI goals
     * and entity attributes referenced by each entity class or mod-wide.
     */
    fun scanJavaAiHints(entries: Map<String, ByteArray>): Map<String, List<String>> {
        val globalGoals = linkedSetOf<String>()
        val perEntityGoals = mutableMapOf<String, MutableSet<String>>()

        for ((path, bytes) in entries) {
            if (!path.endsWith(".class", ignoreCase = true)) continue
            val className = path.substringAfterLast('/').removeSuffix(".class").lowercase()
            if (bytes.size > 512 * 1024) continue
            val text = bytes.decodeToString(throwOnInvalidSequence = false)

            val found = mutableListOf<String>()
            for (goal in GOAL_CLASS_SIGNATURES) {
                if (text.contains(goal)) {
                    found.add(goal)
                    globalGoals.add(goal)
                }
            }
            if (text.contains("FLYING_SPEED") || text.contains("FlyingMoveControl") || text.contains("generic.flying_speed")) {
                found.add("ATTR_FLYING_SPEED")
                globalGoals.add("ATTR_FLYING_SPEED")
            }
            if (text.contains("RangedAttackMob") || text.contains("Projectile")) {
                found.add("RangedAttackGoal")
                globalGoals.add("RangedAttackGoal")
            }
            if (text.contains("TamableAnimal") || text.contains("TameableEntity")) {
                found.add("FollowOwnerGoal")
                found.add("SitWhenOrderedToGoal")
                globalGoals.add("FollowOwnerGoal")
            }
            if (text.contains("WaterAnimal") || text.contains("Aquatic")) {
                found.add("RandomSwimmingGoal")
                globalGoals.add("RandomSwimmingGoal")
            }
            if (text.contains("Saddleable") || text.contains("AbstractHorse")) {
                found.add("MOUNTABLE")
                globalGoals.add("MOUNTABLE")
            }

            if (found.isNotEmpty()) {
                val key = BedrockInteractiveGenerator.sanitizeId(className.removeSuffix("entity"))
                if (key.length >= 2) {
                    perEntityGoals.getOrPut(key) { linkedSetOf() }.addAll(found)
                }
            }
        }

        return buildMap {
            if (globalGoals.isNotEmpty()) {
                put("__global__", globalGoals.toList())
            }
            perEntityGoals.forEach { (k, v) -> put(k, v.toList()) }
        }
    }

    fun buildProfile(
        entityId: String,
        hostile: Boolean,
        aiHintsByEntity: Map<String, List<String>>
    ): JavaEntityAiProfile {
        val lower = entityId.lowercase()
        val matchedKey = aiHintsByEntity.keys.firstOrNull { k ->
            k != "__global__" && (lower.contains(k) || k.contains(lower))
        }
        val entityGoals = matchedKey?.let { aiHintsByEntity[it] }.orEmpty()
        val globalGoals = aiHintsByEntity["__global__"].orEmpty()
        val hints = (entityGoals + if (entityGoals.isEmpty()) globalGoals else emptyList()).distinct()

        val isBoss = lower.contains("boss") || lower.contains("dragon") || lower.contains("titan") || lower.contains("warden")
        val canFly = FLY_KEYS.any { lower.contains(it) } ||
            hints.contains("WaterAvoidingRandomFlyingGoal") || hints.contains("ATTR_FLYING_SPEED")
        val canSwim = SWIM_KEYS.any { lower.contains(it) } ||
            hints.contains("RandomSwimmingGoal")
        val isRanged = hostile && (RANGED_KEYS.any { lower.contains(it) } ||
            hints.any { it.contains("Ranged") })
        val isTameable = !hostile || hints.contains("FollowOwnerGoal") || hints.contains("SitWhenOrderedToGoal")
        val isBreedable = !hostile && (BREED_KEYS.any { lower.contains(it) } || hints.contains("BreedGoal"))
        val isMountable = MOUNT_KEYS.any { lower.contains(it) } || hints.contains("MOUNTABLE")

        val maxHealth = when {
            isBoss -> 280
            hostile && isRanged -> 32
            hostile -> 44
            isMountable -> 40
            else -> 24
        }
        val moveSpeed = when {
            isBoss -> 0.30
            hostile -> 0.28
            isMountable -> 0.31
            else -> 0.24
        }
        val attackDmg = when {
            isBoss -> 14
            hostile && isRanged -> 6
            hostile -> 7
            else -> 0
        }
        val followRange = when {
            isBoss -> 48
            hostile -> 28
            else -> 16
        }
        val kbResist = when {
            isBoss -> 0.85
            hostile -> 0.25
            else -> 0.0
        }

        val resolvedGoals = buildList {
            addAll(hints)
            if (isEmpty()) {
                add("FloatGoal")
                add("RandomStrollGoal")
                add("LookAtPlayerGoal")
                if (hostile) {
                    add(if (isRanged) "RangedAttackGoal" else "MeleeAttackGoal")
                    add("NearestAttackableTargetGoal")
                } else {
                    add("TemptGoal")
                    add("FollowOwnerGoal")
                    add("SitWhenOrderedToGoal")
                }
            }
        }.distinct()

        return JavaEntityAiProfile(
            isHostile = hostile,
            isBoss = isBoss,
            canFly = canFly,
            canSwim = canSwim,
            isTameable = isTameable,
            isBreedable = isBreedable,
            isRanged = isRanged,
            isMountable = isMountable,
            maxHealth = maxHealth,
            movementSpeed = moveSpeed,
            flyingSpeed = if (canFly) 0.45 else 0.0,
            attackDamage = attackDmg,
            followRange = followRange,
            knockbackResistance = kbResist,
            detectedGoals = resolvedGoals
        )
    }

    /**
     * Generates a full Bedrock 1.21.0 behavior entity using `component_groups`, synced entity
     * `properties`, Java-mapped attributes, AI goals, and state transition `events`.
     */
    fun buildBehaviorEntityWithComponentGroups(
        fullId: String,
        modId: String,
        profile: JavaEntityAiProfile
    ): String {
        val componentGroups = JSONObject()

        // Movement mode component groups
        componentGroups.put(
            "velocity:movement_ground",
            JSONObject()
                .put("minecraft:movement", JSONObject().put("value", profile.movementSpeed))
                .put("minecraft:movement.basic", JSONObject())
                .put("minecraft:navigation.walk", JSONObject().put("can_path_over_water", true).put("avoid_water", false))
                .put("minecraft:jump.static", JSONObject().put("jump_power", 0.45))
        )

        if (profile.canFly) {
            componentGroups.put(
                "velocity:movement_flying",
                JSONObject()
                    .put("minecraft:can_fly", JSONObject())
                    .put("minecraft:flying_speed", JSONObject().put("value", profile.flyingSpeed))
                    .put("minecraft:movement.fly", JSONObject())
                    .put("minecraft:navigation.fly", JSONObject().put("can_path_from_air", true))
                    .put("minecraft:physics", JSONObject().put("has_gravity", false).put("has_collision", true))
            )
        }

        if (profile.canSwim) {
            componentGroups.put(
                "velocity:movement_swimming",
                JSONObject()
                    .put("minecraft:movement.sway", JSONObject())
                    .put("minecraft:navigation.swim", JSONObject().put("can_swim", true))
                    .put("minecraft:breathable", JSONObject().put("breathes_water", true).put("breathes_air", true))
                    .put("minecraft:buoyant", JSONObject().put("base_buoyancy", 0.9))
            )
        }

        // Combat & anger component groups
        if (profile.isHostile) {
            val combat = JSONObject()
                .put("minecraft:attack", JSONObject().put("damage", profile.attackDamage))
                .put("minecraft:behavior.hurt_by_target", JSONObject().put("priority", 1))
                .put(
                    "minecraft:behavior.nearest_attackable_target",
                    JSONObject()
                        .put("priority", 2)
                        .put("must_see", true)
                        .put(
                            "entity_types",
                            JSONArray().put(
                                JSONObject()
                                    .put("filters", JSONObject().put("test", "is_family").put("subject", "other").put("value", "player"))
                                    .put("max_dist", profile.followRange)
                            )
                        )
                )
            if (profile.isRanged) {
                combat.put("minecraft:shooter", JSONObject().put("def", "minecraft:arrow"))
                combat.put(
                    "minecraft:behavior.ranged_attack",
                    JSONObject()
                        .put("priority", 2)
                        .put("attack_interval_min", 1.2)
                        .put("attack_interval_max", 2.4)
                        .put("attack_radius", 16.0)
                )
            } else {
                combat.put(
                    "minecraft:behavior.melee_attack",
                    JSONObject().put("priority", 2).put("speed_multiplier", 1.25).put("track_target", true)
                )
                if (profile.detectedGoals.contains("LeapAtTargetGoal")) {
                    combat.put("minecraft:behavior.leap_at_target", JSONObject().put("priority", 3).put("yd", 0.4))
                }
            }
            componentGroups.put("velocity:combat_active", combat)
        }

        componentGroups.put(
            "velocity:angry",
            JSONObject().put(
                "minecraft:angry",
                JSONObject()
                    .put("duration", 25)
                    .put("broadcast_anger", profile.isBoss)
                    .put("broadcast_range", 20)
                    .put("calm_event", JSONObject().put("event", "velocity:calm_down").put("target", "self"))
            )
        )

        // Friendly / Tameable / Sitting / Breeding groups
        if (profile.isTameable && !profile.isHostile) {
            componentGroups.put(
                "velocity:wild",
                JSONObject()
                    .put(
                        "minecraft:tameable",
                        JSONObject()
                            .put("probability", 0.6)
                            .put("tame_items", JSONArray().put("minecraft:bone").put("minecraft:apple").put("minecraft:wheat"))
                            .put("tame_event", JSONObject().put("event", "velocity:tame_mob").put("target", "self"))
                    )
                    .put(
                        "minecraft:behavior.tempt",
                        JSONObject()
                            .put("priority", 4)
                            .put("speed_multiplier", 1.15)
                            .put("items", JSONArray().put("minecraft:wheat").put("minecraft:bone").put("minecraft:apple"))
                    )
                    .put("minecraft:behavior.panic", JSONObject().put("priority", 1).put("speed_multiplier", 1.35))
            )

            val tamedObj = JSONObject()
                .put("minecraft:is_tamed", JSONObject())
                .put(
                    "minecraft:behavior.follow_owner",
                    JSONObject()
                        .put("priority", 3)
                        .put("speed_multiplier", 1.25)
                        .put("start_distance", 6)
                        .put("stop_distance", 2)
                )
                .put(
                    "minecraft:sittable",
                    JSONObject()
                        .put("sit_event", JSONObject().put("event", "velocity:sit_down").put("target", "self"))
                        .put("stand_event", JSONObject().put("event", "velocity:stand_up").put("target", "self"))
                )
                .put(
                    "minecraft:healable",
                    JSONObject().put(
                        "items",
                        JSONArray()
                            .put(JSONObject().put("item", "minecraft:apple").put("heal_amount", 6))
                            .put(JSONObject().put("item", "minecraft:cooked_beef").put("heal_amount", 10))
                    )
                )
            if (profile.isMountable) {
                tamedObj.put("minecraft:is_saddled", JSONObject())
                tamedObj.put("minecraft:input_ground_controlled", JSONObject())
                tamedObj.put(
                    "minecraft:rideable",
                    JSONObject()
                        .put("seat_count", 1)
                        .put("family_types", JSONArray().put("player"))
                        .put("interact_text", "action.interact.ride.horse")
                        .put("seats", JSONArray().put(JSONObject().put("position", JSONArray().put(0.0).put(1.0).put(0.0))))
                )
            }
            componentGroups.put("velocity:tamed", tamedObj)

            componentGroups.put(
                "velocity:sitting",
                JSONObject()
                    .put("minecraft:is_sitting", JSONObject())
                    .put("minecraft:behavior.stay_while_sitting", JSONObject().put("priority", 1))
            )
        }

        if (profile.isBreedable) {
            componentGroups.put(
                "velocity:breedable",
                JSONObject()
                    .put(
                        "minecraft:breedable",
                        JSONObject()
                            .put("require_tame", false)
                            .put("breed_items", JSONArray().put("minecraft:wheat").put("minecraft:carrot").put("minecraft:apple"))
                    )
                    .put("minecraft:behavior.breed", JSONObject().put("priority", 4).put("speed_multiplier", 1.0))
            )
        }

        // Base attributes & core behaviors
        val baseComponents = JSONObject().apply {
            put(
                "minecraft:type_family",
                JSONObject().put(
                    "family",
                    JSONArray().put("mob").put(if (profile.isHostile) "monster" else "velocity_pet").put(modId)
                )
            )
            put("minecraft:collision_box", JSONObject().put("width", if (profile.isBoss) 2.2 else 0.8).put("height", if (profile.isBoss) 3.0 else 1.8))
            put("minecraft:health", JSONObject().put("value", profile.maxHealth).put("max", profile.maxHealth))
            put("minecraft:follow_range", JSONObject().put("value", profile.followRange).put("max", profile.followRange + 8))
            put("minecraft:knockback_resistance", JSONObject().put("value", profile.knockbackResistance))
            put("minecraft:physics", JSONObject().put("has_gravity", !profile.canFly).put("has_collision", true))
            put("minecraft:pushable", JSONObject().put("is_pushable", true).put("is_pushable_by_piston", true))
            put("minecraft:nameable", JSONObject().put("allow_name_tag_renaming", true))
            put("minecraft:behavior.float", JSONObject().put("priority", 0))
            put("minecraft:behavior.random_stroll", JSONObject().put("priority", 6).put("speed_multiplier", 1.0))
            put("minecraft:behavior.look_at_player", JSONObject().put("priority", 7).put("look_distance", 10.0))
            put("minecraft:behavior.random_look_around", JSONObject().put("priority", 8))
            if (profile.isHostile) {
                put("minecraft:on_target_acquired", JSONObject().put("event", "velocity:enter_combat").put("target", "self"))
                put("minecraft:on_hurt", JSONObject().put("event", "velocity:on_hurt").put("target", "self"))
            }
        }

        // Events orchestrating component group transitions & client-synced properties
        val spawnAddGroups = JSONArray().apply {
            put(if (profile.canFly) "velocity:movement_flying" else if (profile.canSwim) "velocity:movement_swimming" else "velocity:movement_ground")
            if (profile.isHostile) put("velocity:combat_active")
            if (profile.isTameable && !profile.isHostile) put("velocity:wild")
            if (profile.isBreedable) put("velocity:breedable")
        }

        val events = JSONObject().apply {
            put("minecraft:entity_spawned", JSONObject().put("add", JSONObject().put("component_groups", spawnAddGroups)))
            put(
                "velocity:enter_combat",
                JSONObject()
                    .put("add", JSONObject().put("component_groups", JSONArray().put("velocity:angry")))
                    .put("set_property", JSONObject().put("velocity:state", "combat").put("velocity:is_angry", true))
            )
            put(
                "velocity:calm_down",
                JSONObject()
                    .put("remove", JSONObject().put("component_groups", JSONArray().put("velocity:angry")))
                    .put("set_property", JSONObject().put("velocity:state", "idle").put("velocity:is_angry", false))
            )
            put(
                "velocity:on_hurt",
                JSONObject()
                    .put("add", JSONObject().put("component_groups", JSONArray().put("velocity:angry")))
                    .put("set_property", JSONObject().put("velocity:is_angry", true))
            )
            if (profile.isTameable && !profile.isHostile) {
                put(
                    "velocity:tame_mob",
                    JSONObject()
                        .put("remove", JSONObject().put("component_groups", JSONArray().put("velocity:wild")))
                        .put("add", JSONObject().put("component_groups", JSONArray().put("velocity:tamed")))
                        .put("set_property", JSONObject().put("velocity:state", "idle"))
                )
                put(
                    "velocity:sit_down",
                    JSONObject()
                        .put("add", JSONObject().put("component_groups", JSONArray().put("velocity:sitting")))
                        .put("set_property", JSONObject().put("velocity:state", "sitting"))
                )
                put(
                    "velocity:stand_up",
                    JSONObject()
                        .put("remove", JSONObject().put("component_groups", JSONArray().put("velocity:sitting")))
                        .put("set_property", JSONObject().put("velocity:state", "idle"))
                )
            }
            if (profile.canFly) {
                put(
                    "velocity:start_flight",
                    JSONObject()
                        .put("remove", JSONObject().put("component_groups", JSONArray().put("velocity:movement_ground")))
                        .put("add", JSONObject().put("component_groups", JSONArray().put("velocity:movement_flying")))
                        .put("set_property", JSONObject().put("velocity:state", "flying"))
                )
                put(
                    "velocity:land",
                    JSONObject()
                        .put("remove", JSONObject().put("component_groups", JSONArray().put("velocity:movement_flying")))
                        .put("add", JSONObject().put("component_groups", JSONArray().put("velocity:movement_ground")))
                        .put("set_property", JSONObject().put("velocity:state", "idle"))
                )
            }
            if (profile.canSwim) {
                put(
                    "velocity:enter_water",
                    JSONObject()
                        .put("remove", JSONObject().put("component_groups", JSONArray().put("velocity:movement_ground")))
                        .put("add", JSONObject().put("component_groups", JSONArray().put("velocity:movement_swimming")))
                        .put("set_property", JSONObject().put("velocity:state", "swimming"))
                )
                put(
                    "velocity:exit_water",
                    JSONObject()
                        .put("remove", JSONObject().put("component_groups", JSONArray().put("velocity:movement_swimming")))
                        .put("add", JSONObject().put("component_groups", JSONArray().put("velocity:movement_ground")))
                        .put("set_property", JSONObject().put("velocity:state", "idle"))
                )
            }
        }

        val properties = JSONObject()
            .put(
                "velocity:state",
                JSONObject()
                    .put("type", "enum")
                    .put("values", JSONArray().put("idle").put("combat").put("sitting").put("flying").put("swimming"))
                    .put("default", if (profile.canFly) "flying" else if (profile.canSwim) "swimming" else "idle")
                    .put("client_sync", true)
            )
            .put(
                "velocity:is_angry",
                JSONObject()
                    .put("type", "bool")
                    .put("default", false)
                    .put("client_sync", true)
            )

        return JSONObject()
            .put("format_version", "1.21.0")
            .put(
                "minecraft:entity",
                JSONObject()
                    .put(
                        "description",
                        JSONObject()
                            .put("identifier", fullId)
                            .put("is_spawnable", true)
                            .put("is_summonable", true)
                            .put("is_experimental", false)
                            .put("properties", properties)
                    )
                    .put("component_groups", componentGroups)
                    .put("components", baseComponents)
                    .put("events", events)
            )
            .toString(2)
            .replace("\\/", "/")
    }

    /**
     * Synthesizes procedural Bedrock 1.8.0 entity animations targeting standard Blockbench/Java
     * bone names (`head`, `body`, `leftArm`, `rightArm`, `leftLeg`, `rightLeg`, `leftWing`, `rightWing`, `tail`).
     */
    fun buildEntityAnimationsJson(modId: String): String {
        val anims = JSONObject().apply {
            put(
                "animation.$modId.entity_idle",
                JSONObject()
                    .put("loop", true)
                    .put(
                        "bones",
                        JSONObject()
                            .put("head", JSONObject().put("rotation", JSONArray().put("math.sin(query.anim_time * 90) * 3").put(0).put(0)))
                            .put("body", JSONObject().put("position", JSONArray().put(0).put("math.sin(query.anim_time * 90) * 0.25").put(0)))
                            .put("tail", JSONObject().put("rotation", JSONArray().put(0).put("math.sin(query.anim_time * 160) * 12").put(0)))
                    )
            )
            put(
                "animation.$modId.entity_walk",
                JSONObject()
                    .put("loop", true)
                    .put(
                        "bones",
                        JSONObject()
                            .put("leftLeg", JSONObject().put("rotation", JSONArray().put("math.sin(query.anim_time * 360) * 38").put(0).put(0)))
                            .put("rightLeg", JSONObject().put("rotation", JSONArray().put("-math.sin(query.anim_time * 360) * 38").put(0).put(0)))
                            .put("leftArm", JSONObject().put("rotation", JSONArray().put("-math.sin(query.anim_time * 360) * 28").put(0).put(0)))
                            .put("rightArm", JSONObject().put("rotation", JSONArray().put("math.sin(query.anim_time * 360) * 28").put(0).put(0)))
                            .put("leg0", JSONObject().put("rotation", JSONArray().put("math.sin(query.anim_time * 360) * 35").put(0).put(0)))
                            .put("leg1", JSONObject().put("rotation", JSONArray().put("-math.sin(query.anim_time * 360) * 35").put(0).put(0)))
                            .put("leg2", JSONObject().put("rotation", JSONArray().put("-math.sin(query.anim_time * 360) * 35").put(0).put(0)))
                            .put("leg3", JSONObject().put("rotation", JSONArray().put("math.sin(query.anim_time * 360) * 35").put(0).put(0)))
                    )
            )
            put(
                "animation.$modId.entity_attack",
                JSONObject()
                    .put("loop", false)
                    .put("animation_length", 0.45)
                    .put(
                        "bones",
                        JSONObject()
                            .put("rightArm", JSONObject().put("rotation", JSONArray().put("-math.sin(query.anim_time * 420) * 95").put(0).put(0)))
                            .put("leftArm", JSONObject().put("rotation", JSONArray().put("-math.sin(query.anim_time * 420) * 65").put(0).put(0)))
                            .put("body", JSONObject().put("rotation", JSONArray().put("math.sin(query.anim_time * 360) * 14").put(0).put(0)))
                    )
            )
            put(
                "animation.$modId.entity_sit",
                JSONObject()
                    .put("loop", true)
                    .put(
                        "bones",
                        JSONObject()
                            .put("body", JSONObject().put("position", JSONArray().put(0).put(-5).put(0)))
                            .put("leftLeg", JSONObject().put("rotation", JSONArray().put(-80).put(0).put(0)))
                            .put("rightLeg", JSONObject().put("rotation", JSONArray().put(-80).put(0).put(0)))
                    )
            )
            put(
                "animation.$modId.entity_fly",
                JSONObject()
                    .put("loop", true)
                    .put(
                        "bones",
                        JSONObject()
                            .put("leftWing", JSONObject().put("rotation", JSONArray().put(0).put(0).put("math.sin(query.anim_time * 520) * 48")))
                            .put("rightWing", JSONObject().put("rotation", JSONArray().put(0).put(0).put("-math.sin(query.anim_time * 520) * 48")))
                            .put("body", JSONObject().put("position", JSONArray().put(0).put("math.sin(query.anim_time * 260) * 1.4").put(0)))
                    )
            )
            put(
                "animation.$modId.entity_swim",
                JSONObject()
                    .put("loop", true)
                    .put(
                        "bones",
                        JSONObject()
                            .put("body", JSONObject().put("rotation", JSONArray().put(85).put(0).put(0)))
                            .put("tail", JSONObject().put("rotation", JSONArray().put(0).put("math.sin(query.anim_time * 420) * 30").put(0)))
                            .put("leftArm", JSONObject().put("rotation", JSONArray().put("math.sin(query.anim_time * 320) * 45").put(0).put(20)))
                            .put("rightArm", JSONObject().put("rotation", JSONArray().put("math.sin(query.anim_time * 320) * 45").put(0).put(-20)))
                    )
            )
        }
        return JSONObject()
            .put("format_version", "1.8.0")
            .put("animations", anims)
            .toString(2)
            .replace("\\/", "/")
    }

    /**
     * Emits a Bedrock 1.10.0 state-machine animation controller linking `velocity:state`,
     * movement speed, attack swing time, water state, and sitting into smooth animation transitions.
     */
    fun buildEntityAnimationControllerJson(modId: String): String {
        val states = JSONObject()
            .put(
                "idle",
                JSONObject()
                    .put("animations", JSONArray().put("entity_idle"))
                    .put(
                        "transitions",
                        JSONArray()
                            .put(JSONObject().put("sitting", "query.is_sitting || query.property('velocity:state') == 'sitting'"))
                            .put(JSONObject().put("attacking", "variable.attack_time > 0.0"))
                            .put(JSONObject().put("flying", "!query.is_on_ground && query.property('velocity:state') == 'flying'"))
                            .put(JSONObject().put("swimming", "query.is_in_water"))
                            .put(JSONObject().put("walking", "query.modified_move_speed > 0.05"))
                    )
            )
            .put(
                "walking",
                JSONObject()
                    .put("animations", JSONArray().put("entity_walk"))
                    .put(
                        "transitions",
                        JSONArray()
                            .put(JSONObject().put("sitting", "query.is_sitting || query.property('velocity:state') == 'sitting'"))
                            .put(JSONObject().put("attacking", "variable.attack_time > 0.0"))
                            .put(JSONObject().put("swimming", "query.is_in_water"))
                            .put(JSONObject().put("idle", "query.modified_move_speed <= 0.05"))
                    )
            )
            .put(
                "attacking",
                JSONObject()
                    .put("animations", JSONArray().put("entity_attack"))
                    .put(
                        "transitions",
                        JSONArray().put(JSONObject().put("idle", "variable.attack_time <= 0.0"))
                    )
            )
            .put(
                "sitting",
                JSONObject()
                    .put("animations", JSONArray().put("entity_sit"))
                    .put(
                        "transitions",
                        JSONArray().put(JSONObject().put("idle", "!query.is_sitting && query.property('velocity:state') != 'sitting'"))
                    )
            )
            .put(
                "flying",
                JSONObject()
                    .put("animations", JSONArray().put("entity_fly"))
                    .put(
                        "transitions",
                        JSONArray().put(JSONObject().put("idle", "query.is_on_ground && query.property('velocity:state') != 'flying'"))
                    )
            )
            .put(
                "swimming",
                JSONObject()
                    .put("animations", JSONArray().put("entity_swim"))
                    .put(
                        "transitions",
                        JSONArray().put(JSONObject().put("idle", "!query.is_in_water"))
                    )
            )

        return JSONObject()
            .put("format_version", "1.10.0")
            .put(
                "animation_controllers",
                JSONObject().put(
                    "controller.animation.$modId.entity_states",
                    JSONObject()
                        .put("initial_state", "idle")
                        .put("states", states)
                )
            )
            .toString(2)
            .replace("\\/", "/")
    }

    /**
     * Articulated humanoid mob geometry with named bones (`head`, `body`, `leftArm`, `rightArm`,
     * `leftLeg`, `rightLeg`) so translated AI animations drive every limb properly.
     */
    fun buildArticulatedMobGeo(modId: String): String {
        fun cube(ox: Int, oy: Int, oz: Int, sx: Int, sy: Int, sz: Int, u: Int, v: Int): JSONObject =
            JSONObject()
                .put("origin", JSONArray().put(ox).put(oy).put(oz))
                .put("size", JSONArray().put(sx).put(sy).put(sz))
                .put("uv", JSONArray().put(u).put(v))

        val bones = JSONArray()
            .put(
                JSONObject()
                    .put("name", "body")
                    .put("pivot", JSONArray().put(0).put(18).put(0))
                    .put("cubes", JSONArray().put(cube(-4, 12, -2, 8, 12, 4, 16, 16)))
            )
            .put(
                JSONObject()
                    .put("name", "head")
                    .put("parent", "body")
                    .put("pivot", JSONArray().put(0).put(24).put(0))
                    .put("cubes", JSONArray().put(cube(-4, 24, -4, 8, 8, 8, 0, 0)))
            )
            .put(
                JSONObject()
                    .put("name", "leftArm")
                    .put("parent", "body")
                    .put("pivot", JSONArray().put(-5).put(22).put(0))
                    .put("cubes", JSONArray().put(cube(-8, 12, -2, 4, 12, 4, 40, 16)))
            )
            .put(
                JSONObject()
                    .put("name", "rightArm")
                    .put("parent", "body")
                    .put("pivot", JSONArray().put(5).put(22).put(0))
                    .put("cubes", JSONArray().put(cube(4, 12, -2, 4, 12, 4, 40, 16)))
            )
            .put(
                JSONObject()
                    .put("name", "leftLeg")
                    .put("pivot", JSONArray().put(-2).put(12).put(0))
                    .put("cubes", JSONArray().put(cube(-4, 0, -2, 4, 12, 4, 0, 16)))
            )
            .put(
                JSONObject()
                    .put("name", "rightLeg")
                    .put("pivot", JSONArray().put(2).put(12).put(0))
                    .put("cubes", JSONArray().put(cube(0, 0, -2, 4, 12, 4, 0, 16)))
            )

        return JSONObject()
            .put("format_version", "1.12.0")
            .put(
                "minecraft:geometry",
                JSONArray().put(
                    JSONObject()
                        .put(
                            "description",
                            JSONObject()
                                .put("identifier", "geometry.$modId.mob_body")
                                .put("texture_width", 64)
                                .put("texture_height", 64)
                                .put("visible_bounds_width", 2)
                                .put("visible_bounds_height", 3)
                                .put("visible_bounds_offset", JSONArray().put(0).put(1.5).put(0))
                        )
                        .put("bones", bones)
                )
            )
            .toString(2)
            .replace("\\/", "/")
    }

    /**
     * Validates and normalizes bundled GeckoLib / Blockbench `*.animation.json` files.
     */
    fun normalizeExternalAnimationJson(rawJson: String): Pair<String, Int>? = runCatching {
        val root = JSONObject(rawJson)
        val anims = root.optJSONObject("animations") ?: return@runCatching null
        if (anims.length() == 0) return@runCatching null
        if (!root.has("format_version")) {
            root.put("format_version", "1.8.0")
        }
        Pair(root.toString(2).replace("\\/", "/"), anims.length())
    }.getOrNull()
}
