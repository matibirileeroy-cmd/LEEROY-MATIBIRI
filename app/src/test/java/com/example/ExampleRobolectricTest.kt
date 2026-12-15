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
    }

    private fun readZipEntryNames(file: File): Set<String> {
        val names = mutableSetOf<String>()
        ZipInputStream(file.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                names.add(entry.name)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return names
    }
}
