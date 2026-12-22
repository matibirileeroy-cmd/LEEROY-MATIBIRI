package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

enum class FindingSeverity {
    CONVERTED,
    WARNING,
    UNSUPPORTED
}

data class CompatibilityFinding(
    val category: String,
    val title: String,
    val detail: String,
    val severity: FindingSeverity
)

data class CompatibilityReport(
    val modName: String,
    val modId: String,
    val modLoader: String,
    val version: String,
    val compatibilityScore: Int,
    val texturesConverted: Int,
    val modelsConverted: Int,
    val recipesConverted: Int,
    val langEntriesConverted: Int,
    val soundsConverted: Int,
    val javaClassCount: Int,
    val mixinCount: Int,
    val vehiclesGenerated: Int = 0,
    val interactiveBlocksGenerated: Int = 0,
    val scriptsGenerated: Int = 0,
    val animationsGenerated: Int = 0,
    val findings: List<CompatibilityFinding>,
    val summaryNote: String
) {
    fun toJson(): String {
        val root = JSONObject().apply {
            put("modName", modName)
            put("modId", modId)
            put("modLoader", modLoader)
            put("version", version)
            put("compatibilityScore", compatibilityScore)
            put("texturesConverted", texturesConverted)
            put("modelsConverted", modelsConverted)
            put("recipesConverted", recipesConverted)
            put("langEntriesConverted", langEntriesConverted)
            put("soundsConverted", soundsConverted)
            put("javaClassCount", javaClassCount)
            put("mixinCount", mixinCount)
            put("vehiclesGenerated", vehiclesGenerated)
            put("interactiveBlocksGenerated", interactiveBlocksGenerated)
            put("scriptsGenerated", scriptsGenerated)
            put("animationsGenerated", animationsGenerated)
            put("summaryNote", summaryNote)
            val arr = JSONArray()
            findings.forEach { f ->
                arr.put(JSONObject().apply {
                    put("category", f.category)
                    put("title", f.title)
                    put("detail", f.detail)
                    put("severity", f.severity.name)
                })
            }
            put("findings", arr)
        }
        return root.toString()
    }

    companion object {
        fun fromJson(raw: String): CompatibilityReport? = runCatching {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("findings") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val f = arr.getJSONObject(i)
                    add(
                        CompatibilityFinding(
                            category = f.optString("category", "General"),
                            title = f.optString("title", ""),
                            detail = f.optString("detail", ""),
                            severity = FindingSeverity.entries.firstOrNull {
                                it.name == f.optString("severity")
                            } ?: FindingSeverity.WARNING
                        )
                    )
                }
            }
            CompatibilityReport(
                modName = obj.optString("modName", "Unknown"),
                modId = obj.optString("modId", "mod"),
                modLoader = obj.optString("modLoader", "Java"),
                version = obj.optString("version", "1.0.0"),
                compatibilityScore = obj.optInt("compatibilityScore", 0),
                texturesConverted = obj.optInt("texturesConverted", 0),
                modelsConverted = obj.optInt("modelsConverted", 0),
                recipesConverted = obj.optInt("recipesConverted", 0),
                langEntriesConverted = obj.optInt("langEntriesConverted", 0),
                soundsConverted = obj.optInt("soundsConverted", 0),
                javaClassCount = obj.optInt("javaClassCount", 0),
                mixinCount = obj.optInt("mixinCount", 0),
                vehiclesGenerated = obj.optInt("vehiclesGenerated", 0),
                interactiveBlocksGenerated = obj.optInt("interactiveBlocksGenerated", 0),
                scriptsGenerated = obj.optInt("scriptsGenerated", 0),
                animationsGenerated = obj.optInt("animationsGenerated", 0),
                findings = list,
                summaryNote = obj.optString("summaryNote", "")
            )
        }.getOrNull()
    }
}
