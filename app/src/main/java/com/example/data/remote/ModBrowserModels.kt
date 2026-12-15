package com.example.data.remote

enum class ModSource(val label: String) {
    MODRINTH("Modrinth"),
    CURSEFORGE("CurseForge")
}

data class RemoteModFile(
    val versionName: String,
    val fileName: String,
    val downloadUrl: String,
    val fileSizeBytes: Long,
    val loaders: List<String>,
    val gameVersions: List<String>
)

data class RemoteModItem(
    val id: String,
    val source: ModSource,
    val title: String,
    val summary: String,
    val author: String,
    val downloads: Long,
    val iconUrl: String?,
    val categories: List<String>,
    val projectType: String,
    val latestFile: RemoteModFile? = null
)
