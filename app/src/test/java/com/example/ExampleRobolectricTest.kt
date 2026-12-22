package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.JavaToBedrockConverter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Velocity Client", appName)
    }

    @Test
    fun `java jar converts into valid bedrock mcpack resource and behavior packs`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sampleJar = File(context.cacheDir, "sample_velocity_mod.jar")

        ZipOutputStream(FileOutputStream(sampleJar)).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
            putText(
                "fabric.mod.json",
                """{"id":"hyperblade","name":"Hyper Blade","version":"1.2.0","description":"Custom blade mod"}"""
            )
            putText("assets/hyperblade/textures/item/plasma_sword.png", "PNGDATA")
            putText(
                "assets/hyperblade/models/item/plasma_sword.json",
                """{"elements":[{"from":[6,0,6],"to":[10,16,10]}]}"""
            )
            putText(
                "assets/hyperblade/lang/en_us.json",
                """{"item.hyperblade.plasma_sword":"Plasma Sword"}"""
            )
            putText(
                "data/hyperblade/recipes/plasma_sword.json",
                """{"type":"minecraft:crafting_shaped","pattern":["X","X","S"],"key":{"X":{"item":"minecraft:diamond"},"S":{"item":"minecraft:stick"}},"result":{"id":"hyperblade:plasma_sword","count":1}}"""
            )
        }

        val converter = JavaToBedrockConverter(context)
        val result = converter.convertFile(
            inputFile = sampleJar,
            overrideName = null,
            sourceType = "Local Import",
            iconUrl = null
        )

        assertTrue(result.isSuccess)
        val pack = result.getOrThrow()
        assertEquals("Hyper Blade", pack.name)
        assertEquals("RP+BP", pack.packType)
        assertEquals(1, pack.translatedTexturesCount)
        assertEquals(1, pack.translatedModelsCount)
        assertEquals(1, pack.translatedRecipesCount)
        assertEquals(2, pack.translatedLangCount)
        assertNotNull(pack.resourcePackPath)
        assertNotNull(pack.behaviorPackPath)

        val rpEntries = readZipEntryNames(File(pack.resourcePackPath!!))
        assertTrue(rpEntries.contains("manifest.json"))
        assertTrue(rpEntries.contains("textures/item_texture.json"))
        assertTrue(rpEntries.contains("models/entity/hyperblade_plasma_sword.geo.json"))
        assertTrue(rpEntries.contains("texts/en_US.lang"))

        val bpEntries = readZipEntryNames(File(pack.behaviorPackPath!!))
        assertTrue(bpEntries.contains("manifest.json"))
        assertTrue(bpEntries.contains("recipes/hyperblade_plasma_sword.json"))
        assertTrue(bpEntries.contains("items/plasma_sword.json"))
        assertTrue(bpEntries.contains("scripts/main.js"))
    }

    @Test
    fun `vehicle jar converts into driveable bedrock entity with animations and script api`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val carJar = File(context.cacheDir, "sample_car_mod.jar")

        ZipOutputStream(FileOutputStream(carJar)).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
            putText(
                "fabric.mod.json",
                """{"id":"turbocars","name":"Turbo Cars","version":"2.0.0","description":"Driveable sports cars"}"""
            )
            putText("assets/turbocars/textures/entity/sports_car.png", "PNGDATA")
            putText(
                "assets/turbocars/models/entity/sports_car.json",
                """{"texture_size":[64,64],"elements":[{"from":[0,2,0],"to":[16,10,16],"rotation":{"origin":[8,6,8],"axis":"x","angle":22.5},"faces":{"north":{"uv":[0,0,16,8]}}}]}"""
            )
        }

        val result = JavaToBedrockConverter(context).convertFile(
            inputFile = carJar,
            overrideName = null,
            sourceType = "Local Import",
            iconUrl = null
        )
        assertTrue(result.isSuccess)
        val pack = result.getOrThrow()
        val rpMap = readZipEntries(File(pack.resourcePackPath!!))
        val bpMap = readZipEntries(File(pack.behaviorPackPath!!))

        assertTrue(bpMap.containsKey("entities/sports_car.json"))
        assertTrue(bpMap.containsKey("items/sports_car_key.json"))
        assertTrue(bpMap.containsKey("scripts/main.js"))
        assertTrue(rpMap.containsKey("entity/sports_car.entity.json"))
        assertTrue(rpMap.containsKey("render_controllers/turbocars.render_controllers.json"))
        assertTrue(rpMap.containsKey("animations/turbocars.interactive.animation.json"))

        val entityJson = bpMap["entities/sports_car.json"]!!
        assertTrue(entityJson.contains("minecraft:rideable"))
        assertTrue(entityJson.contains("minecraft:input_ground_controlled"))

        val geoJson = rpMap["models/entity/turbocars_sports_car.geo.json"]!!
        assertTrue(geoJson.contains("\"texture_width\": 64"))
        assertTrue(geoJson.contains("\"rotation\""))

        val bpManifest = bpMap["manifest.json"]!!
        assertTrue(bpManifest.contains("\"type\": \"script\""))
        assertTrue(bpManifest.contains("@minecraft/server"))
    }

    @Test
    fun `web display jar generates interactive screen block and flags browser limitation`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val webJar = File(context.cacheDir, "sample_webdisplays.jar")

        ZipOutputStream(FileOutputStream(webJar)).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
            putText(
                "fabric.mod.json",
                """{"id":"webdisplays","name":"Web Displays","version":"1.0.0","description":"In-game screens"}"""
            )
            putText("assets/webdisplays/textures/block/web_screen.png", "PNGDATA")
        }

        val result = JavaToBedrockConverter(context).convertFile(
            inputFile = webJar,
            overrideName = null,
            sourceType = "Local Import",
            iconUrl = null
        )
        assertTrue(result.isSuccess)
        val pack = result.getOrThrow()
        val bpMap = readZipEntries(File(pack.behaviorPackPath!!))

        assertTrue(bpMap.containsKey("blocks/web_screen.json"))
        assertTrue(bpMap["blocks/web_screen.json"]!!.contains("minecraft:custom_components"))
        assertTrue(bpMap.containsKey("entities/web_screen_panel.json"))
        assertTrue(bpMap.containsKey("scripts/main.js"))

        val report = com.example.engine.CompatibilityReport.fromJson(pack.compatibilityReportJson)
        assertNotNull(report)
        assertTrue(
            report!!.findings.any {
                it.severity == com.example.engine.FindingSeverity.UNSUPPORTED &&
                    it.title.contains("Browser", ignoreCase = true)
            }
        )
    }

    @Test
    fun `all-in-one java mod converts mobs, guns, wands, food, armor, backpacks, blocks, smelting, and functions`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val megaJar = File(context.cacheDir, "sample_megamod.jar")

        ZipOutputStream(FileOutputStream(megaJar)).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
            putText(
                "fabric.mod.json",
                """{"id":"megamod","name":"Mega Mod","version":"3.0.0","description":"All archetypes mod"}"""
            )
            putText("assets/megamod/textures/entity/fire_dragon.png", "PNGDATA")
            putText("assets/megamod/textures/entity/puppy_buddy.png", "PNGDATA")
            putText("assets/megamod/textures/item/laser_rifle.png", "PNGDATA")
            putText("assets/megamod/textures/item/frost_wand.png", "PNGDATA")
            putText("assets/megamod/textures/item/flash_grenade.png", "PNGDATA")
            putText("assets/megamod/textures/item/cheese_burger.png", "PNGDATA")
            putText("assets/megamod/textures/item/titan_helmet.png", "PNGDATA")
            putText("assets/megamod/textures/item/explorer_backpack.png", "PNGDATA")
            putText("assets/megamod/textures/block/neon_brick.png", "PNGDATA")
            putText(
                "data/megamod/recipes/cook_burger.json",
                """{"type":"minecraft:smelting","ingredient":{"item":"minecraft:beef"},"result":"megamod:cheese_burger"}"""
            )
            putText("data/megamod/functions/start.mcfunction", "say Mega Mod loaded!")
            putText(
                "data/megamod/loot_tables/dragon_drop.json",
                """{"pools":[{"rolls":1,"entries":[{"type":"item","name":"minecraft:diamond"}]}]}"""
            )
        }

        val result = JavaToBedrockConverter(context).convertFile(
            inputFile = megaJar,
            overrideName = null,
            sourceType = "Local Import",
            iconUrl = null
        )
        assertTrue(result.isSuccess)
        val pack = result.getOrThrow()
        val bpMap = readZipEntries(File(pack.behaviorPackPath!!))
        val rpMap = readZipEntries(File(pack.resourcePackPath!!))

        // Hostile boss mob + friendly pet
        assertTrue(bpMap.containsKey("entities/fire_dragon.json"))
        assertTrue(bpMap["entities/fire_dragon.json"]!!.contains("minecraft:attack"))
        assertTrue(bpMap.containsKey("entities/puppy_buddy.json"))
        assertTrue(bpMap["entities/puppy_buddy.json"]!!.contains("minecraft:tameable"))
        assertTrue(rpMap.containsKey("entity/fire_dragon.entity.json"))
        assertTrue(rpMap.containsKey("models/entity/megamod_mob_body.geo.json"))

        // Smart item components
        assertTrue(bpMap["items/cheese_burger.json"]!!.contains("minecraft:food"))
        assertTrue(bpMap["items/titan_helmet.json"]!!.contains("minecraft:wearable"))
        assertTrue(bpMap["items/laser_rifle.json"]!!.contains("minecraft:damage"))
        assertTrue(bpMap["items/frost_wand.json"]!!.contains("minecraft:glint"))
        assertTrue(bpMap["items/flash_grenade.json"]!!.contains("velocity_throw"))
        assertTrue(bpMap.containsKey("items/explorer_backpack.json"))

        // Generic interactive placeable block
        assertTrue(bpMap.containsKey("blocks/neon_brick.json"))
        assertTrue(bpMap["blocks/neon_brick.json"]!!.contains("minecraft:custom_components"))

        // Smelting recipe, function, and loot table
        assertTrue(bpMap["recipes/megamod_cook_burger.json"]!!.contains("minecraft:recipe_furnace"))
        assertTrue(bpMap.containsKey("functions/megamod_start.mcfunction"))
        assertTrue(bpMap.containsKey("loot_tables/megamod_dragon_drop.json"))

        // Script API handlers
        val mainJs = bpMap["scripts/main.js"]!!
        assertTrue(mainJs.contains("megamod:laser_rifle"))
        assertTrue(mainJs.contains("megamod:frost_wand"))
        assertTrue(mainJs.contains("megamod:flash_grenade"))
        assertTrue(mainJs.contains("megamod:explorer_backpack"))
        assertTrue(mainJs.contains("openBackpackMenu"))
    }

    @Test
    fun `car mod skips 2d item cube stub and generates articulated car with doors, wheels, painted texture, and item placement`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val carJar = File(context.cacheDir, "sample_articulated_car.jar")

        val fakeBbModel = """
            {
              "resolution": {"width": 64, "height": 64},
              "elements": [
                {"uuid": "e1", "from": [-12, 6, -9], "to": [-10, 14, 9], "origin": [-12, 6, -9], "faces": {"north": {"uv": [0,0,4,8]}}}
              ],
              "outliner": [
                {"name": "door_left", "origin": [-12, 6, -9], "children": ["e1"]}
              ]
            }
        """.trimIndent()

        ZipOutputStream(FileOutputStream(carJar)).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
            putText(
                "fabric.mod.json",
                """{"id":"streetcars","name":"Street Cars","version":"1.0.0","description":"Realistic cars"}"""
            )
            // Flat 2D item stub that previously caused a giant cube bug!
            putText(
                "assets/streetcars/models/item/rally_car.json",
                """{"parent":"item/generated","textures":{"layer0":"streetcars:item/rally_car"}}"""
            )
            putText("assets/streetcars/textures/item/rally_car.png", "PNGDATA")
            // Also include a Blockbench studio .bbmodel file
            putText("assets/streetcars/models/entity/drift_coupe.bbmodel", fakeBbModel)
        }

        val result = JavaToBedrockConverter(context).convertFile(
            inputFile = carJar,
            overrideName = null,
            sourceType = "Local Import",
            iconUrl = null
        )
        assertTrue(result.isSuccess)
        val pack = result.getOrThrow()
        val rpMap = readZipEntries(File(pack.resourcePackPath!!))
        val bpMap = readZipEntries(File(pack.behaviorPackPath!!))

        // Must NOT have generated a cube stub from item/generated rally_car.json!
        assertTrue(!rpMap.containsKey("models/entity/streetcars_rally_car.geo.json"))

        // Must emit articulated multi-part car chassis with doors and spinning wheels
        val chassisGeo = rpMap["models/entity/streetcars_vehicle_chassis.geo.json"]!!
        assertTrue(chassisGeo.contains("\"door_left\""))
        assertTrue(chassisGeo.contains("\"door_right\""))
        assertTrue(chassisGeo.contains("\"wheel_fl\""))
        assertTrue(chassisGeo.contains("\"visible_bounds_width\""))

        // Must convert Blockbench .bbmodel preserving door bone
        val bbGeo = rpMap["models/entity/streetcars_drift_coupe.geo.json"]!!
        assertTrue(bbGeo.contains("\"door_left\""))
        assertTrue(bbGeo.contains("\"visible_bounds_width\""))

        // Must emit real door open/close animations & synced entity property
        val carBp = bpMap["entities/rally_car.json"]!!
        assertTrue(carBp.contains("velocity:doors_open"))
        val anims = rpMap["animations/streetcars.interactive.animation.json"]!!
        assertTrue(anims.contains("doors_open"))
        assertTrue(anims.contains("wheel_fl"))
        val animCtrl = rpMap["animation_controllers/streetcars.vehicle.animation_controllers.json"]!!
        assertTrue(animCtrl.contains("controller.animation.streetcars.doors"))

        // Must emit painted 64x64 texture PNG + universal placed_item prop entity
        assertTrue(rpMap.keys.any { it.endsWith("_paint.png") })
        assertTrue(bpMap.containsKey("entities/placed_item.json"))
        val mainJs = bpMap["scripts/main.js"]!!
        assertTrue(mainJs.contains("itemUseOn"))
        assertTrue(mainJs.contains("Open Doors"))
        assertTrue(mainJs.contains("Pick Up Car"))
        assertTrue(mainJs.contains("PLACED_ITEM_ID"))
    }

    @Test
    fun `atm and item-only machine blocks avoid duplicate item IDs, register terrain textures, and support normal-tap placement`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val atmJar = File(context.cacheDir, "sample_citymod.jar")

        ZipOutputStream(FileOutputStream(atmJar)).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
            putText(
                "fabric.mod.json",
                """{"id":"citymod","name":"City Mod","version":"1.0.0","description":"ATMs and machines"}"""
            )
            // ATM has BOTH block & item textures (previously caused duplicate ID conflict in Bedrock!)
            putText("assets/citymod/textures/block/atm.png", "PNGDATA")
            putText("assets/citymod/textures/item/atm.png", "PNGDATA")
            // Vending machine ONLY has an item texture (previously skipped completely!)
            putText("assets/citymod/textures/item/vending_machine.png", "PNGDATA")
        }

        val result = JavaToBedrockConverter(context).convertFile(
            inputFile = atmJar,
            overrideName = null,
            sourceType = "Local Import",
            iconUrl = null
        )
        assertTrue(result.isSuccess)
        val pack = result.getOrThrow()
        val rpMap = readZipEntries(File(pack.resourcePackPath!!))
        val bpMap = readZipEntries(File(pack.behaviorPackPath!!))

        // Both must be real placeable blocks with ZERO duplicate items/*.json conflict
        assertTrue(bpMap.containsKey("blocks/atm.json"))
        assertTrue(!bpMap.containsKey("items/atm.json"))
        assertTrue(bpMap.containsKey("blocks/vending_machine.json"))
        assertTrue(!bpMap.containsKey("items/vending_machine.json"))

        // Both textures must exist inside terrain_texture.json so neither shows checkerboards
        val terrainTex = rpMap["textures/terrain_texture.json"]!!
        assertTrue(terrainTex.contains("citymod:atm"))
        assertTrue(terrainTex.contains("citymod:vending_machine"))

        // Script API must list both in PLACEABLE_BLOCKS and provide openAtmMenu
        val mainJs = bpMap["scripts/main.js"]!!
        assertTrue(mainJs.contains("citymod:atm"))
        assertTrue(mainJs.contains("citymod:vending_machine"))
        assertTrue(mainJs.contains("openAtmMenu"))
        assertTrue(mainJs.contains("if (PLACEABLE_BLOCKS.has(item.typeId))"))
    }

    @Test
    fun `java entity ai goals, attributes, and animations translate into bedrock component groups, events, and animation controllers`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val aiJar = File(context.cacheDir, "sample_ai_mobs.jar")

        ZipOutputStream(FileOutputStream(aiJar)).use { zos ->
            fun putText(path: String, content: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
            putText(
                "fabric.mod.json",
                """{"id":"mythicmobs","name":"Mythic Mobs","version":"1.0.0","description":"AI creatures"}"""
            )
            // Simulated Java entity .class bytecode strings with real AI goal & attribute references
            putText(
                "com/mythicmobs/entity/ShadowDragonEntity.class",
                "RangedBowAttackGoal LeapAtTargetGoal FLYING_SPEED MeleeAttackGoal"
            )
            putText(
                "com/mythicmobs/entity/PetFoxEntity.class",
                "TamableAnimal TemptGoal FollowOwnerGoal SitWhenOrderedToGoal BreedGoal"
            )
            putText("assets/mythicmobs/textures/entity/shadow_dragon.png", "PNGDATA")
            putText("assets/mythicmobs/textures/entity/pet_fox.png", "PNGDATA")
            // Bundled GeckoLib animation JSON
            putText(
                "assets/mythicmobs/animations/shadow_dragon.animation.json",
                """{"format_version":"1.8.0","animations":{"animation.shadow_dragon.roar":{"loop":false}}}"""
            )
        }

        val result = JavaToBedrockConverter(context).convertFile(
            inputFile = aiJar,
            overrideName = null,
            sourceType = "Local Import",
            iconUrl = null
        )
        assertTrue(result.isSuccess)
        val pack = result.getOrThrow()
        val bpMap = readZipEntries(File(pack.behaviorPackPath!!))
        val rpMap = readZipEntries(File(pack.resourcePackPath!!))

        // Hostile flying ranged boss entity with component_groups, events, properties
        val dragonBp = bpMap["entities/shadow_dragon.json"]!!
        assertTrue(dragonBp.contains("\"component_groups\""))
        assertTrue(dragonBp.contains("velocity:movement_flying"))
        assertTrue(dragonBp.contains("velocity:combat_active"))
        assertTrue(dragonBp.contains("minecraft:behavior.ranged_attack"))
        assertTrue(dragonBp.contains("velocity:enter_combat"))
        assertTrue(dragonBp.contains("velocity:start_flight"))
        assertTrue(dragonBp.contains("velocity:state"))
        assertTrue(dragonBp.contains("velocity:is_angry"))

        // Friendly tameable breedable pet entity with wild/tamed/sitting/breedable groups & events
        val foxBp = bpMap["entities/pet_fox.json"]!!
        assertTrue(foxBp.contains("velocity:wild"))
        assertTrue(foxBp.contains("velocity:tamed"))
        assertTrue(foxBp.contains("velocity:sitting"))
        assertTrue(foxBp.contains("velocity:breedable"))
        assertTrue(foxBp.contains("velocity:tame_mob"))
        assertTrue(foxBp.contains("velocity:sit_down"))

        // Client entity + articulated bones + animation controller + bundled animation passthrough
        val dragonClient = rpMap["entity/shadow_dragon.entity.json"]!!
        assertTrue(dragonClient.contains("controller.animation.mythicmobs.entity_states"))
        val entityAnims = rpMap["animations/mythicmobs.entity.animation.json"]!!
        assertTrue(entityAnims.contains("entity_walk"))
        assertTrue(entityAnims.contains("entity_attack"))
        assertTrue(entityAnims.contains("entity_fly"))
        val entityCtrl = rpMap["animation_controllers/mythicmobs.entity.animation_controllers.json"]!!
        assertTrue(entityCtrl.contains("query.property('velocity:state')"))
        val mobGeo = rpMap["models/entity/mythicmobs_mob_body.geo.json"]!!
        assertTrue(mobGeo.contains("\"leftArm\""))
        assertTrue(mobGeo.contains("\"rightLeg\""))
        assertTrue(rpMap.containsKey("animations/mythicmobs_shadow_dragon.animation.json"))
    }

    private fun readZipEntryNames(file: File): Set<String> = readZipEntries(file).keys

    private fun readZipEntries(file: File): Map<String, String> {
        val out = linkedMapOf<String, String>()
        ZipInputStream(file.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                out[entry.name] = zis.readBytes().decodeToString()
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return out
    }
}
