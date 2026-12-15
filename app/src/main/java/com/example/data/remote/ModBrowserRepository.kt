package com.example.data.remote

import android.content.Context
import com.example.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class ModBrowserRepository(private val context: Context) {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", "VelocityClient-Android/1.0 (Bedrock-Utility)")
                .build()
            chain.proceed(request)
        }
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        })
        .build()

    private val modrinthApi: ModrinthApiService = Retrofit.Builder()
        .baseUrl("https://api.modrinth.com/v2/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(ModrinthApiService::class.java)

    private val curseForgeApi: CurseForgeApiService = Retrofit.Builder()
        .baseUrl("https://api.curseforge.com/v1/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(CurseForgeApiService::class.java)

    fun resolveCurseForgeKey(overrideKey: String): String {
        if (overrideKey.isNotBlank()) return overrideKey.trim()
        val buildKey = BuildConfig.CURSEFORGE_API_KEY
        return if (buildKey.isNotBlank() && buildKey != "MY_CURSEFORGE_API_KEY") buildKey else ""
    }

    suspend fun searchModrinth(
        query: String,
        projectTypeFilter: String = "all"
    ): Result<List<RemoteModItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val facets = when (projectTypeFilter) {
                "mod" -> "[[\"project_type:mod\"]]"
                "resourcepack" -> "[[\"project_type:resourcepack\"]]"
                "fabric" -> "[[\"categories:fabric\"],[\"project_type:mod\"]]"
                "forge" -> "[[\"categories:forge\"],[\"project_type:mod\"]]"
                else -> null
            }
            val resp = modrinthApi.searchProjects(query = query, facets = facets)
            resp.hits.map { hit ->
                RemoteModItem(
                    id = hit.projectId,
                    source = ModSource.MODRINTH,
                    title = hit.title,
                    summary = hit.description,
                    author = hit.author,
                    downloads = hit.downloads,
                    iconUrl = hit.iconUrl,
                    categories = hit.categories.take(3),
                    projectType = hit.projectType
                )
            }
        }
    }

    suspend fun fetchModrinthVersions(projectId: String): Result<List<RemoteModFile>> =
        withContext(Dispatchers.IO) {
            runCatching {
                modrinthApi.getProjectVersions(projectId).mapNotNull { ver ->
                    val file = ver.files.firstOrNull { it.primary } ?: ver.files.firstOrNull()
                    file?.let {
                        RemoteModFile(
                            versionName = ver.versionNumber.ifBlank { ver.name },
                            fileName = it.filename,
                            downloadUrl = it.url,
                            fileSizeBytes = it.size,
                            loaders = ver.loaders,
                            gameVersions = ver.gameVersions.take(3)
                        )
                    }
                }
            }
        }

    suspend fun searchCurseForge(
        query: String,
        overrideKey: String,
        classIdFilter: Int? = null
    ): Result<List<RemoteModItem>> = withContext(Dispatchers.IO) {
        val apiKey = resolveCurseForgeKey(overrideKey)
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("CURSEFORGE_API_KEY_MISSING")
            )
        }
        runCatching {
            val resp = curseForgeApi.searchMods(
                apiKey = apiKey,
                searchFilter = query,
                classId = classIdFilter
            )
            resp.data.map { mod ->
                val latest = mod.latestFiles.firstOrNull { !it.downloadUrl.isNullOrBlank() }
                RemoteModItem(
                    id = mod.id.toString(),
                    source = ModSource.CURSEFORGE,
                    title = mod.name,
                    summary = mod.summary,
                    author = mod.authors.firstOrNull()?.name ?: "CurseForge Creator",
                    downloads = mod.downloadCount.toLong(),
                    iconUrl = mod.logo?.thumbnailUrl ?: mod.logo?.url,
                    categories = mod.categories.map { it.name }.take(3),
                    projectType = "mod",
                    latestFile = latest?.let {
                        RemoteModFile(
                            versionName = it.displayName.ifBlank { it.fileName },
                            fileName = it.fileName,
                            downloadUrl = it.downloadUrl.orEmpty(),
                            fileSizeBytes = it.fileLength,
                            loaders = it.gameVersions.filter { v ->
                                v.equals("Fabric", true) ||
                                    v.equals("Forge", true) ||
                                    v.equals("NeoForge", true)
                            },
                            gameVersions = it.gameVersions.take(3)
                        )
                    }
                )
            }
        }
    }

    suspend fun fetchCurseForgeFiles(modId: String, overrideKey: String): Result<List<RemoteModFile>> =
        withContext(Dispatchers.IO) {
            val apiKey = resolveCurseForgeKey(overrideKey)
            if (apiKey.isBlank()) {
                return@withContext Result.failure(IllegalStateException("CURSEFORGE_API_KEY_MISSING"))
            }
            runCatching {
                val idInt = modId.toInt()
                curseForgeApi.getModFiles(apiKey = apiKey, modId = idInt).data.mapNotNull { file ->
                    val url = file.downloadUrl ?: return@mapNotNull null
                    RemoteModFile(
                        versionName = file.displayName.ifBlank { file.fileName },
                        fileName = file.fileName,
                        downloadUrl = url,
                        fileSizeBytes = file.fileLength,
                        loaders = file.gameVersions.filter {
                            it.equals("Fabric", true) || it.equals("Forge", true) || it.equals("NeoForge", true)
                        },
                        gameVersions = file.gameVersions.take(3)
                    )
                }
            }
        }

    suspend fun downloadModArtifact(
        url: String,
        fileName: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadDir = File(context.cacheDir, "mod_downloads").apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val targetFile = File(downloadDir, safeName)

            val request = Request.Builder().url(url).build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: Failed to download $fileName")
                }
                val body = response.body ?: error("Empty download response")
                val totalBytes = body.contentLength()
                var bytesRead = 0L
                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            bytesRead += read
                            if (totalBytes > 0) {
                                onProgress((bytesRead.toFloat() / totalBytes).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                onProgress(1f)
            }
            targetFile
        }
    }
}
