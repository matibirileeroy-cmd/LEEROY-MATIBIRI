package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PackDao {
    @Query("SELECT * FROM converted_packs ORDER BY createdAt DESC")
    fun getAllPacks(): Flow<List<ConvertedPackEntity>>

    @Query("SELECT * FROM converted_packs WHERE id = :id")
    suspend fun getPackById(id: Long): ConvertedPackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPack(pack: ConvertedPackEntity): Long

    @Update
    suspend fun updatePack(pack: ConvertedPackEntity)

    @Query("UPDATE converted_packs SET isInjected = :injected, injectedTarget = :target, injectedAt = :injectedAt WHERE id = :id")
    suspend fun markInjected(id: Long, injected: Boolean, target: String?, injectedAt: Long?)

    @Query("DELETE FROM converted_packs WHERE id = :id")
    suspend fun deletePackById(id: Long)
}

@Dao
interface ServerDao {
    @Query("SELECT * FROM server_configs ORDER BY isSelected DESC, createdAt DESC")
    fun getAllServers(): Flow<List<ServerConfigEntity>>

    @Query("SELECT * FROM server_configs WHERE id = :id")
    suspend fun getServerById(id: Long): ServerConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertServer(server: ServerConfigEntity): Long

    @Update
    suspend fun updateServer(server: ServerConfigEntity)

    @Query("UPDATE server_configs SET isSelected = (id = :selectedId)")
    suspend fun selectServer(selectedId: Long)

    @Query("DELETE FROM server_configs WHERE id = :id")
    suspend fun deleteServerById(id: Long)

    @Query("SELECT COUNT(*) FROM server_configs")
    suspend fun countServers(): Int
}
