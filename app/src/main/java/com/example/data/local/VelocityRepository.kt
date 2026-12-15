package com.example.data.local

import kotlinx.coroutines.flow.Flow
import java.io.File

class VelocityRepository(
    private val packDao: PackDao,
    private val serverDao: ServerDao,
    val preferences: LauncherPreferences
) {
    val allPacks: Flow<List<ConvertedPackEntity>> = packDao.getAllPacks()
    val allServers: Flow<List<ServerConfigEntity>> = serverDao.getAllServers()
    val customization: Flow<DashboardCustomization> = preferences.customizationFlow

    suspend fun ensureDefaultServer() {
        if (serverDao.countServers() == 0) {
            serverDao.insertServer(
                ServerConfigEntity(
                    name = "Velocity SMP",
                    motd = "Velocity Client Hosted Realm • 1.21",
                    port = 19132,
                    maxPlayers = 10,
                    gamemode = "Survival",
                    difficulty = "Normal",
                    pvpEnabled = true,
                    allowCheats = false,
                    renderDistance = 12,
                    worldSeed = "velocity-horizon",
                    isSelected = true
                )
            )
        }
    }

    suspend fun saveConvertedPack(pack: ConvertedPackEntity): Long = packDao.insertPack(pack)

    suspend fun markPackInjected(id: Long, injected: Boolean, target: String?) {
        packDao.markInjected(
            id = id,
            injected = injected,
            target = target,
            injectedAt = if (injected) System.currentTimeMillis() else null
        )
    }

    suspend fun deletePack(pack: ConvertedPackEntity) {
        listOfNotNull(pack.resourcePackPath, pack.behaviorPackPath, pack.combinedAddonPath)
            .forEach { path -> runCatching { File(path).delete() } }
        packDao.deletePackById(pack.id)
    }

    suspend fun upsertServer(server: ServerConfigEntity): Long = serverDao.insertServer(server)

    suspend fun updateServer(server: ServerConfigEntity) = serverDao.updateServer(server)

    suspend fun selectServer(id: Long) = serverDao.selectServer(id)

    suspend fun deleteServer(id: Long) = serverDao.deleteServerById(id)
}
