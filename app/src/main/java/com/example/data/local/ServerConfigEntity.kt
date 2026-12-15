package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "server_configs")
data class ServerConfigEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val motd: String,
    val port: Int = 19132,
    val maxPlayers: Int = 10,
    val gamemode: String = "Survival",
    val difficulty: String = "Normal",
    val pvpEnabled: Boolean = true,
    val allowCheats: Boolean = false,
    val renderDistance: Int = 12,
    val worldSeed: String = "velocity-prime",
    val activePackIdsCsv: String = "",
    val isSelected: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
