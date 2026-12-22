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
        assertEquals(1, pack.translatedLangCount)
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
