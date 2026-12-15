package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "converted_packs")
data class ConvertedPackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val modId: String,
    val version: String,
    val sourceType: String, // "Modrinth", "CurseForge", "Local Import"
    val packType: String,   // "RP+BP", "Resource Pack", "Behavior Pack"
    val resourcePackPath: String?,
    val behaviorPackPath: String?,
    val combinedAddonPath: String?,
    val sizeBytes: Long,
    val compatibilityScore: Int,
    val translatedTexturesCount: Int,
    val translatedModelsCount: Int,
    val translatedRecipesCount: Int,
    val translatedLangCount: Int,
    val flaggedJavaClassesCount: Int,
    val compatibilityReportJson: String,
    val iconUrl: String? = null,
    val isInjected: Boolean = false,
    val injectedTarget: String? = null,
    val injectedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)
