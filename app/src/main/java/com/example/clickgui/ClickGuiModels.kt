package com.example.clickgui

import org.json.JSONArray
import org.json.JSONObject

enum class ModuleCategory(val label: String) {
    COMBAT_MOVEMENT("Combat & Move"),
    VISUALS_HUD("Visuals & HUD"),
    WORLD_UTILITY("World & Utility"),
    VOICE_SOCIAL("3D Voice")
}

data class ClickGuiModule(
    val id: String,
    val name: String,
    val description: String,
    val category: ModuleCategory,
    val enabled: Boolean,
    val sliderLabel: String? = null,
    val sliderValue: Float = 0f,
    val sliderRange: ClosedFloatingPointRange<Float> = 0f..100f,
    val sliderUnit: String = ""
)

data class ClickGuiSettings(
    val modules: List<ClickGuiModule> = defaultModules(),
    val hudScale: Float = 1.0f,
    val hudOpacity: Float = 0.85f,
    val voiceProximityRadiusMeters: Float = 32f,
    val voiceActivationThresholdDb: Float = -42f,
    val pushToTalkMode: Boolean = false
) {
    fun isModuleEnabled(id: String): Boolean =
        modules.firstOrNull { it.id == id }?.enabled ?: false

    fun toJson(): String {
        val obj = JSONObject().apply {
            put("hudScale", hudScale.toDouble())
            put("hudOpacity", hudOpacity.toDouble())
            put("voiceRadius", voiceProximityRadiusMeters.toDouble())
            put("voiceThreshold", voiceActivationThresholdDb.toDouble())
            put("ptt", pushToTalkMode)
            val arr = JSONArray()
            modules.forEach { m ->
                arr.put(JSONObject().apply {
                    put("id", m.id)
                    put("enabled", m.enabled)
                    put("sliderValue", m.sliderValue.toDouble())
                })
            }
            put("modules", arr)
        }
        return obj.toString()
    }

    companion object {
        fun defaultModules(): List<ClickGuiModule> = listOf(
            ClickGuiModule(
                id = "toggle_sprint",
                name = "ToggleSprint",
                description = "Maintains sprint state without holding movement key",
                category = ModuleCategory.COMBAT_MOVEMENT,
                enabled = true,
                sliderLabel = "Fly Boost",
                sliderValue = 1.25f,
                sliderRange = 1.0f..3.0f,
                sliderUnit = "x"
            ),
            ClickGuiModule(
                id = "hitbox_outlines",
                name = "Hitbox Outlines",
                description = "Crisp entity & projectile bounding boxes (F3+B)",
                category = ModuleCategory.COMBAT_MOVEMENT,
                enabled = false,
                sliderLabel = "Line Width",
                sliderValue = 1.5f,
                sliderRange = 0.5f..4.0f,
                sliderUnit = "px"
            ),
            ClickGuiModule(
                id = "reach_display",
                name = "Reach & Combo HUD",
                description = "Tracks hit distance in blocks and combo chain",
                category = ModuleCategory.COMBAT_MOVEMENT,
                enabled = true
            ),
            ClickGuiModule(
                id = "fps_ping_hud",
                name = "FPS & Ping Pill",
                description = "Real-time frame pacing & server RTT overlay",
                category = ModuleCategory.VISUALS_HUD,
                enabled = true
            ),
            ClickGuiModule(
                id = "fps_booster",
                name = "FPS Booster",
                description = "Frame-boost HUD target preset (100x–5000x; actual FPS is limited by device refresh rate)",
                category = ModuleCategory.VISUALS_HUD,
                enabled = true,
                sliderLabel = "Boost Multiplier",
                sliderValue = 100f,
                sliderRange = 100f..5000f,
                sliderUnit = "x"
            ),
            ClickGuiModule(
                id = "keystrokes",
                name = "Keystrokes HUD",
                description = "Flagship WASD + CPS tactile input overlay",
                category = ModuleCategory.VISUALS_HUD,
                enabled = true,
                sliderLabel = "Key Scale",
                sliderValue = 1.0f,
                sliderRange = 0.7f..1.4f,
                sliderUnit = "x"
            ),
            ClickGuiModule(
                id = "fullbright",
                name = "Fullbright Gamma",
                description = "Boosts cave ambient lightmap for clear visibility",
                category = ModuleCategory.VISUALS_HUD,
                enabled = true,
                sliderLabel = "Gamma Boost",
                sliderValue = 100f,
                sliderRange = 20f..100f,
                sliderUnit = "%"
            ),
            ClickGuiModule(
                id = "zoom_optics",
                name = "OptiZoom",
                description = "Smooth cine-camera FOV magnification",
                category = ModuleCategory.VISUALS_HUD,
                enabled = false,
                sliderLabel = "Zoom Factor",
                sliderValue = 4.0f,
                sliderRange = 2.0f..10.0f,
                sliderUnit = "x"
            ),
            ClickGuiModule(
                id = "coords_compass",
                name = "Coords & Biome",
                description = "XYZ position, Nether ratio, and cardinal compass",
                category = ModuleCategory.VISUALS_HUD,
                enabled = true
            ),
            ClickGuiModule(
                id = "chunk_borders",
                name = "Chunk Grid",
                description = "16x16 chunk boundary wireframe overlay",
                category = ModuleCategory.WORLD_UTILITY,
                enabled = false
            ),
            ClickGuiModule(
                id = "time_changer",
                name = "Client Time Lock",
                description = "Override sky time visually without server perms",
                category = ModuleCategory.WORLD_UTILITY,
                enabled = false,
                sliderLabel = "Sky Time",
                sliderValue = 18000f,
                sliderRange = 0f..24000f,
                sliderUnit = "t"
            ),
            ClickGuiModule(
                id = "proximity_voice",
                name = "3D Proximity Voice",
                description = "Spatialized stereo LAN voice chat with distance rolloff",
                category = ModuleCategory.VOICE_SOCIAL,
                enabled = true,
                sliderLabel = "Max Radius",
                sliderValue = 32f,
                sliderRange = 8f..64f,
                sliderUnit = "m"
            )
        )

        fun fromJson(raw: String): ClickGuiSettings {
            if (raw.isBlank()) return ClickGuiSettings()
            return runCatching {
                val obj = JSONObject(raw)
                val defaults = defaultModules().associateBy { it.id }.toMutableMap()
                val arr = obj.optJSONArray("modules") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val id = item.optString("id")
                    val existing = defaults[id] ?: continue
                    defaults[id] = existing.copy(
                        enabled = item.optBoolean("enabled", existing.enabled),
                        sliderValue = item.optDouble("sliderValue", existing.sliderValue.toDouble()).toFloat()
                    )
                }
                ClickGuiSettings(
                    modules = defaultModules().map { defaults[it.id] ?: it },
                    hudScale = obj.optDouble("hudScale", 1.0).toFloat(),
                    hudOpacity = obj.optDouble("hudOpacity", 0.85).toFloat(),
                    voiceProximityRadiusMeters = obj.optDouble("voiceRadius", 32.0).toFloat(),
                    voiceActivationThresholdDb = obj.optDouble("voiceThreshold", -42.0).toFloat(),
                    pushToTalkMode = obj.optBoolean("ptt", false)
                )
            }.getOrDefault(ClickGuiSettings())
        }
    }
}
