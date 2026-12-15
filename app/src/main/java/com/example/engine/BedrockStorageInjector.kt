package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.data.local.ConvertedPackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

data class InjectionResult(
    val success: Boolean,
    val targetDescription: String,
    val filesWritten: Int,
    val message: String
)

class BedrockStorageInjector(private val context: Context) {

    companion object {
        const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"
    }

    fun isMinecraftInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(MINECRAFT_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun launchMinecraftBedrock(): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(MINECRAFT_PACKAGE)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return true
    }

    fun openPackInMinecraft(pack: ConvertedPackEntity): Result<String> {
        val path = pack.combinedAddonPath ?: pack.resourcePackPath ?: pack.behaviorPackPath
            ?: return Result.failure(IllegalStateException("No .mcpack file path found"))
        val file = File(path)
        if (!file.exists()) {
            return Result.failure(IllegalStateException("Pack archive missing from internal storage"))
        }

        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/octet-stream")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            if (isMinecraftInstalled()) {
                setPackage(MINECRAFT_PACKAGE)
            }
        }

        return runCatching {
            context.startActivity(viewIntent)
            "Opened ${file.name} in Minecraft Bedrock"
        }.recoverCatching {
            val chooser = Intent.createChooser(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "*/*")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Import ${pack.name} into Minecraft"
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            "Launched system importer for ${file.name}"
        }
    }

    suspend fun injectDirectly(
        pack: ConvertedPackEntity,
        persistedTreeUri: String?
    ): InjectionResult = withContext(Dispatchers.IO) {
        val folderSlug = "${pack.modId}_${pack.id}".replace(Regex("[^a-zA-Z0-9_-]"), "_")

        // 1. Try SAF DocumentTree (user-selected com.mojang or resource_packs directory)
        if (!persistedTreeUri.isNullOrBlank()) {
            val treeUri = Uri.parse(persistedTreeUri)
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            if (rootDoc != null && rootDoc.canWrite()) {
                var written = 0
                pack.resourcePackPath?.let { rpPath ->
                    val rpDir = resolveTargetSubdir(rootDoc, "resource_packs", folderSlug)
                    if (rpDir != null) {
                        written += extractMcpackIntoDocumentDir(File(rpPath), rpDir)
                    }
                }
                pack.behaviorPackPath?.let { bpPath ->
                    val bpDir = resolveTargetSubdir(rootDoc, "behavior_packs", folderSlug)
                    if (bpDir != null) {
                        written += extractMcpackIntoDocumentDir(File(bpPath), bpDir)
                    }
                }
                if (written > 0) {
                    return@withContext InjectionResult(
                        success = true,
                        targetDescription = rootDoc.name ?: "Minecraft com.mojang",
                        filesWritten = written,
                        message = "Injected $written files directly into ${rootDoc.name ?: "com.mojang"}"
                    )
                }
            }
        }

        // 2. Try legacy /games/com.mojang/ path if directly writable on older Android versions
        val legacyRoot = File(Environment.getExternalStorageDirectory(), "games/com.mojang")
        if (legacyRoot.exists() && legacyRoot.canWrite()) {
            var written = 0
            pack.resourcePackPath?.let { rpPath ->
                val target = File(legacyRoot, "resource_packs/$folderSlug").apply { mkdirs() }
                written += extractMcpackIntoFileDir(File(rpPath), target)
            }
            pack.behaviorPackPath?.let { bpPath ->
                val target = File(legacyRoot, "behavior_packs/$folderSlug").apply { mkdirs() }
                written += extractMcpackIntoFileDir(File(bpPath), target)
            }
            if (written > 0) {
                return@withContext InjectionResult(
                    success = true,
                    targetDescription = legacyRoot.absolutePath,
                    filesWritten = written,
                    message = "Injected $written pack files into games/com.mojang"
                )
            }
        }

        InjectionResult(
            success = false,
            targetDescription = "No directory linked",
            filesWritten = 0,
            message = "Link your Minecraft com.mojang folder or tap 'Open in Minecraft' to install natively."
        )
    }

    private fun resolveTargetSubdir(
        rootDoc: DocumentFile,
        packCategoryFolder: String,
        packFolderName: String
    ): DocumentFile? {
        val rootName = rootDoc.name?.lowercase() ?: ""
        val categoryDir = when {
            rootName == packCategoryFolder -> rootDoc
            rootName == "com.mojang" -> rootDoc.findFile(packCategoryFolder) ?: rootDoc.createDirectory(packCategoryFolder)
            else -> {
                val comMojang = rootDoc.findFile("com.mojang")
                if (comMojang != null) {
                    comMojang.findFile(packCategoryFolder) ?: comMojang.createDirectory(packCategoryFolder)
                } else {
                    rootDoc.findFile(packCategoryFolder) ?: rootDoc.createDirectory(packCategoryFolder)
                }
            }
        } ?: return null

        categoryDir.findFile(packFolderName)?.delete()
        return categoryDir.createDirectory(packFolderName)
    }

    private fun extractMcpackIntoDocumentDir(mcpackFile: File, targetDir: DocumentFile): Int {
        if (!mcpackFile.exists()) return 0
        var count = 0
        val dirCache = hashMapOf<String, DocumentFile>("" to targetDir)

        fun getOrCreateDir(relDir: String): DocumentFile {
            if (relDir.isEmpty()) return targetDir
            dirCache[relDir]?.let { return it }
            val parts = relDir.split('/').filter { it.isNotBlank() }
            var current = targetDir
            var built = ""
            for (part in parts) {
                built = if (built.isEmpty()) part else "$built/$part"
                current = dirCache[built] ?: run {
                    val found = current.findFile(part)?.takeIf { it.isDirectory }
                        ?: current.createDirectory(part)
                        ?: current
                    dirCache[built] = found
                    found
                }
            }
            return current
        }

        FileInputStream(mcpackFile).use { fis ->
            ZipInputStream(fis).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val normalized = entry.name.replace('\\', '/').trimStart('/')
                        val parentRel = normalized.substringBeforeLast('/', "")
                        val fileName = normalized.substringAfterLast('/')
                        val parentDoc = getOrCreateDir(parentRel)
                        val mime = when {
                            fileName.endsWith(".json", true) -> "application/json"
                            fileName.endsWith(".png", true) -> "image/png"
                            fileName.endsWith(".ogg", true) -> "audio/ogg"
                            else -> "application/octet-stream"
                        }
                        parentDoc.createFile(mime, fileName)?.let { docFile ->
                            context.contentResolver.openOutputStream(docFile.uri)?.use { out ->
                                zis.copyTo(out)
                                count++
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return count
    }

    private fun extractMcpackIntoFileDir(mcpackFile: File, targetDir: File): Int {
        if (!mcpackFile.exists()) return 0
        var count = 0
        FileInputStream(mcpackFile).use { fis ->
            ZipInputStream(fis).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val outFile = File(targetDir, entry.name)
                        if (outFile.canonicalPath.startsWith(targetDir.canonicalPath)) {
                            outFile.parentFile?.mkdirs()
                            outFile.outputStream().use { out ->
                                zis.copyTo(out)
                                count++
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
        return count
    }
}
