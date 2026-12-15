package com.example.data.remote

import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

data class CurseForgeSearchResponse(
    val data: List<CurseForgeMod> = emptyList()
)

data class CurseForgeMod(
    val id: Int,
    val name: String,
    val summary: String = "",
    val downloadCount: Double = 0.0,
    val logo: CurseForgeLogo? = null,
    val authors: List<CurseForgeAuthor> = emptyList(),
    val categories: List<CurseForgeCategory> = emptyList(),
    val latestFiles: List<CurseForgeFile> = emptyList()
)

data class CurseForgeLogo(
    val thumbnailUrl: String? = null,
    val url: String? = null
)

data class CurseForgeAuthor(
    val name: String
)

data class CurseForgeCategory(
    val name: String
)

data class CurseForgeFile(
    val id: Int,
    val displayName: String = "",
    val fileName: String = "",
    val downloadUrl: String? = null,
    val fileLength: Long = 0,
    val gameVersions: List<String> = emptyList()
)

data class CurseForgeFilesResponse(
    val data: List<CurseForgeFile> = emptyList()
)

interface CurseForgeApiService {
    @GET("mods/search")
    suspend fun searchMods(
        @Header("x-api-key") apiKey: String,
        @Query("gameId") gameId: Int = 432,
        @Query("searchFilter") searchFilter: String,
        @Query("sortField") sortField: Int = 2,
        @Query("sortOrder") sortOrder: String = "desc",
        @Query("pageSize") pageSize: Int = 20,
        @Query("classId") classId: Int? = null
    ): CurseForgeSearchResponse

    @GET("mods/{modId}/files")
    suspend fun getModFiles(
        @Header("x-api-key") apiKey: String,
        @Path("modId") modId: Int,
        @Query("pageSize") pageSize: Int = 15
    ): CurseForgeFilesResponse
}
