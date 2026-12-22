package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

object BedrockContentFactory {

    private val FOOD_KEYS = listOf(
        "food", "apple", "bread", "burger", "pizza", "cake", "cookie", "pie", "steak",
        "meat", "fish", "sushi", "ramen", "soup", "stew", "juice", "soda", "milk",
        "coffee", "tea", "drink", "potion", "elixir", "berry", "fruit", "candy",
        "chocolate", "donut", "cheese", "salad", "sandwich", "taco", "fries", "ice_cream"
    )
    private val HELMET_KEYS = listOf("helmet", "hat", "cap", "crown", "mask", "hood", "visor", "headgear")
    private val CHEST_KEYS = listOf("chestplate", "tunic", "jacket", "vest", "coat", "robe", "torso", "shirt", "jetpack")
    private val LEGS_KEYS = listOf("leggings", "pants", "greaves", "trousers", "shorts", "jeans")
    private val BOOTS_KEYS = listOf("boots", "shoes", "sneakers", "sandals", "slippers", "footwear")
    private val MELEE_KEYS = listOf("sword", "blade", "katana", "dagger", "knife", "scythe", "spear", "mace", "hammer", "claymore", "saber", "halberd", "axe", "bat", "club")
    private val TOOL_KEYS = listOf("pickaxe", "shovel", "spade", "hoe", "drill", "chainsaw", "crowbar")
    val RANGED_GUN_KEYS = listOf("gun", "rifle", "pistol", "shotgun", "sniper", "smg", "blaster", "laser", "cannon", "bazooka", "turret", "musket", "revolver", "glock", "ak47", "m4", "mp5")
    val MAGIC_WAND_KEYS = listOf("wand", "staff", "spell", "scepter", "rod", "orb", "tome", "grimoire", "scroll", "rune")
    val THROWABLE_KEYS = listOf("grenade", "bomb", "dynamite", "c4", "molotov", "shuriken", "kunai", "boomerang")
    val BACKPACK_KEYS = listOf("backpack", "bag", "satchel", "pouch", "briefcase", "wallet", "purse", "toolbox")
    val MOB_HOSTILE_KEYS = listOf("boss", "dragon", "mutant", "demon", "zombie", "skeleton", "monster", "titan", "herobrine", "scp", "killer", "ghoul", "warden", "reaper", "bandit", "raider", "goblin", "orc", "spider", "creeper")
    val MOB_FRIENDLY_KEYS = listOf("pet", "dog", "puppy", "cat", "kitten", "dino", "dinosaur", "horse", "unicorn", "guard", "knight", "wizard", "npc", "villager", "companion", "buddy", "bunny", "fox", "bear", "deer", "duck", "penguin", "capybara", "slime")

    fun buildSmartItemJson(fullId: String): String {
        val short = fullId.substringAfter(':').lowercase()
        val components = JSONObject().apply {
            put("minecraft:icon", fullId)
            when {
                FOOD_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 64)
                    put(
                        "minecraft:food",
                        JSONObject()
                            .put("nutrition", if (short.contains("drink") || short.contains("soda") || short.contains("potion")) 4 else 6)
                            .put("saturation_modifier", 0.6)
                            .put("can_always_eat", true)
                    )
                    put(
                        "minecraft:use_modifiers",
                        JSONObject()
                            .put("use_duration", 1.2)
                            .put("movement_modifier", 0.5)
                    )
                }
                HELMET_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 1)
                    put("minecraft:wearable", JSONObject().put("slot", "slot.armor.head").put("protection", 3))
                    put("minecraft:durability", JSONObject().put("max_durability", 275))
                }
                CHEST_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 1)
                    put("minecraft:wearable", JSONObject().put("slot", "slot.armor.chest").put("protection", 7))
                    put("minecraft:durability", JSONObject().put("max_durability", 400))
                }
                LEGS_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 1)
                    put("minecraft:wearable", JSONObject().put("slot", "slot.armor.legs").put("protection", 6))
                    put("minecraft:durability", JSONObject().put("max_durability", 375))
                }
                BOOTS_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 1)
                    put("minecraft:wearable", JSONObject().put("slot", "slot.armor.feet").put("protection", 3))
                    put("minecraft:durability", JSONObject().put("max_durability", 325))
                }
                RANGED_GUN_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 1)
                    put("minecraft:hand_equipped", true)
                    put("minecraft:damage", 4)
                    put("minecraft:cooldown", JSONObject().put("category", "velocity_gun").put("duration", 0.25))
                }
                MAGIC_WAND_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 1)
                    put("minecraft:hand_equipped", true)
                    put("minecraft:glint", true)
                    put("minecraft:cooldown", JSONObject().put("category", "velocity_magic").put("duration", 0.8))
                }
                THROWABLE_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 16)
                    put("minecraft:hand_equipped", true)
                    put("minecraft:cooldown", JSONObject().put("category", "velocity_throw").put("duration", 0.6))
                }
                BACKPACK_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 1)
                    put("minecraft:hand_equipped", false)
                }
                MELEE_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 1)
                    put("minecraft:hand_equipped", true)
                    put("minecraft:damage", 8)
                    put("minecraft:durability", JSONObject().put("max_durability", 1024))
                }
                TOOL_KEYS.any { short.contains(it) } -> {
                    put("minecraft:max_stack_size", 1)
                    put("minecraft:hand_equipped", true)
                    put("minecraft:damage", 5)
                    put("minecraft:durability", JSONObject().put("max_durability", 900))
                }
                else -> {
                    put("minecraft:max_stack_size", 64)
                }
            }
        }

        val category = when {
            HELMET_KEYS.any { short.contains(it) } ||
                CHEST_KEYS.any { short.contains(it) } ||
                LEGS_KEYS.any { short.contains(it) } ||
                BOOTS_KEYS.any { short.contains(it) } ||
                MELEE_KEYS.any { short.contains(it) } ||
                TOOL_KEYS.any { short.contains(it) } ||
                RANGED_GUN_KEYS.any { short.contains(it) } ||
                MAGIC_WAND_KEYS.any { short.contains(it) } -> "equipment"
            else -> "items"
        }

        return JSONObject().apply {
            put("format_version", "1.21.0")
            put(
                "minecraft:item",
                JSONObject()
                    .put(
                        "description",
                        JSONObject()
                            .put("identifier", fullId)
                            .put("menu_category", JSONObject().put("category", category))
                    )
                    .put("components", components)
            )
        }.toString(2)
    }

    fun isMobAsset(id: String): Boolean =
        MOB_HOSTILE_KEYS.any { id.contains(it) } || MOB_FRIENDLY_KEYS.any { id.contains(it) }

    fun isHostileMob(id: String): Boolean =
        MOB_HOSTILE_KEYS.any { id.contains(it) }

    fun buildMobBehaviorEntity(fullId: String, modId: String, hostile: Boolean): String {
        val isBoss = fullId.contains("boss") || fullId.contains("dragon") || fullId.contains("titan")
        val components = JSONObject().apply {
            put(
                "minecraft:type_family",
                JSONObject().put(
                    "family",
                    JSONArray().put("mob").put(if (hostile) "monster" else "velocity_pet").put(modId)
                )
            )
            put("minecraft:collision_box", JSONObject().put("width", if (isBoss) 2.2 else 0.8).put("height", if (isBoss) 3.0 else 1.8))
            put("minecraft:health", JSONObject().put("value", if (isBoss) 250 else if (hostile) 40 else 24).put("max", if (isBoss) 250 else if (hostile) 40 else 24))
            put("minecraft:movement", JSONObject().put("value", if (hostile) 0.28 else 0.25))
            put("minecraft:movement.basic", JSONObject())
            put("minecraft:navigation.walk", JSONObject().put("can_path_over_water", true).put("avoid_water", false))
            put("minecraft:jump.static", JSONObject())
            put("minecraft:physics", JSONObject())
            put("minecraft:pushable", JSONObject().put("is_pushable", true).put("is_pushable_by_piston", true))
            put("minecraft:behavior.float", JSONObject().put("priority", 0))
            put("minecraft:behavior.random_stroll", JSONObject().put("priority", 6).put("speed_multiplier", 1.0))
            put("minecraft:behavior.look_at_player", JSONObject().put("priority", 7).put("look_distance", 8.0))
            put("minecraft:behavior.random_look_around", JSONObject().put("priority", 8))
            if (hostile) {
                put("minecraft:attack", JSONObject().put("damage", if (isBoss) 12 else 5))
                put("minecraft:behavior.melee_attack", JSONObject().put("priority", 2).put("speed_multiplier", 1.2).put("track_target", true))
                put(
                    "minecraft:behavior.nearest_attackable_target",
                    JSONObject()
                        .put("priority", 3)
                        .put("must_see", true)
                        .put(
                            "entity_types",
                            JSONArray().put(
                                JSONObject()
                                    .put("filters", JSONObject().put("test", "is_family").put("subject", "other").put("value", "player"))
                                    .put("max_dist", 20)
                            )
                        )
                )
            } else {
                put("minecraft:behavior.tempt", JSONObject().put("priority", 4).put("speed_multiplier", 1.15).put("items", JSONArray().put("minecraft:wheat").put("minecraft:bone")))
                put("minecraft:behavior.follow_owner", JSONObject().put("priority", 3).put("speed_multiplier", 1.2).put("start_distance", 6).put("stop_distance", 2))
                put(
                    "minecraft:tameable",
                    JSONObject()
                        .put("probability", 0.5)
                        .put("tame_items", JSONArray().put("minecraft:bone").put("minecraft:apple"))
                )
            }
        }

        return JSONObject().apply {
            put("format_version", "1.21.0")
            put(
                "minecraft:entity",
                JSONObject()
                    .put(
                        "description",
                        JSONObject()
                            .put("identifier", fullId)
                            .put("is_spawnable", true)
                            .put("is_summonable", true)
                            .put("is_experimental", false)
                    )
                    .put("components", components)
            )
        }.toString(2)
    }

    fun buildFurnaceRecipe(
        modId: String,
        recipeId: String,
        src: JSONObject,
        tag: String,
        resultItem: String
    ): String? {
        val ing = src.opt("ingredient") ?: return null
        val inputItem = when (ing) {
            is JSONObject -> ing.optString("item").ifBlank { ing.optString("tag") }
            is JSONArray -> ing.optJSONObject(0)?.optString("item").orEmpty()
            is String -> ing
            else -> ""
        }
        if (inputItem.isBlank()) return null

        return JSONObject().apply {
            put("format_version", "1.12")
            put(
                "minecraft:recipe_furnace",
                JSONObject()
                    .put("description", JSONObject().put("identifier", "$modId:$recipeId"))
                    .put("tags", JSONArray().put(tag))
                    .put("input", inputItem)
                    .put("output", resultItem)
            )
        }.toString(2)
    }

    fun buildGenericBlockJson(fullId: String, modId: String, textureKey: String, geoId: String?): String {
        val components = JSONObject().apply {
            put("minecraft:destructible_by_mining", JSONObject().put("seconds_to_destroy", 1.2))
            put("minecraft:destructible_by_explosion", JSONObject().put("explosion_resistance", 4.0))
            put("minecraft:collision_box", true)
            put("minecraft:selection_box", true)
            if (!geoId.isNullOrBlank()) {
                put("minecraft:geometry", geoId)
            }
            put(
                "minecraft:material_instances",
                JSONObject().put(
                    "*",
                    JSONObject()
                        .put("texture", textureKey)
                        .put("render_method", "opaque")
                )
            )
            put("minecraft:custom_components", JSONArray().put("$modId:interactive_block"))
        }
        return JSONObject().apply {
            put("format_version", "1.21.0")
            put(
                "minecraft:block",
                JSONObject()
                    .put(
                        "description",
                        JSONObject()
                            .put("identifier", fullId)
                            .put("menu_category", JSONObject().put("category", "construction"))
                    )
                    .put("components", components)
            )
        }.toString(2)
    }
}
