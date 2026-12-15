package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "velocity_launcher_prefs")

enum class PanoramaPreset(val id: String, val label: String, val subtitle: String) {
    VOXEL_CITADEL("voxel_citadel", "Voxel Citadel", "Twilight basalt spires & cyan aurora"),
    END_NEBULA("end_nebula", "End Nebula", "Floating obsidian islands & crystal void"),
    CHERRY_SANCTUARY("cherry_sanctuary", "Dusk Sanctuary", "Lantern cliffs & mist canyon"),
    CUSTOM("custom", "Custom Photo", "Your selected gallery panorama")
}

data class DashboardCustomization(
    val panoramaId: String = PanoramaPreset.VOXEL_CITADEL.id,
    val customPanoramaUri: String? = null,
    val liveWallpaperEnabled: Boolean = true,
    val parallaxEnabled: Boolean = true,
    val minimalHudEnabled: Boolean = false,
    val accentThemeId: String = "cyan",
    val curseForgeApiKeyOverride: String = "",
    val bedrockTreeUri: String? = null,
    val clickGuiStateJson: String = ""
)

class LauncherPreferences(private val context: Context) {

    private object Keys {
        val PANORAMA_ID = stringPreferencesKey("panorama_id")
        val CUSTOM_PANORAMA_URI = stringPreferencesKey("custom_panorama_uri")
        val LIVE_WALLPAPER = booleanPreferencesKey("live_wallpaper")
        val PARALLAX_ENABLED = booleanPreferencesKey("parallax_enabled")
        val MINIMAL_HUD = booleanPreferencesKey("minimal_hud")
        val ACCENT_THEME = stringPreferencesKey("accent_theme")
        val CURSEFORGE_API_KEY = stringPreferencesKey("curseforge_api_key")
        val BEDROCK_TREE_URI = stringPreferencesKey("bedrock_tree_uri")
        val CLICKGUI_STATE = stringPreferencesKey("clickgui_state")
    }

    val customizationFlow: Flow<DashboardCustomization> = context.dataStore.data.map { prefs ->
        DashboardCustomization(
            panoramaId = prefs[Keys.PANORAMA_ID] ?: PanoramaPreset.VOXEL_CITADEL.id,
            customPanoramaUri = prefs[Keys.CUSTOM_PANORAMA_URI],
            liveWallpaperEnabled = prefs[Keys.LIVE_WALLPAPER] ?: true,
            parallaxEnabled = prefs[Keys.PARALLAX_ENABLED] ?: true,
            minimalHudEnabled = prefs[Keys.MINIMAL_HUD] ?: false,
            accentThemeId = prefs[Keys.ACCENT_THEME] ?: "cyan",
            curseForgeApiKeyOverride = prefs[Keys.CURSEFORGE_API_KEY] ?: "",
            bedrockTreeUri = prefs[Keys.BEDROCK_TREE_URI],
            clickGuiStateJson = prefs[Keys.CLICKGUI_STATE] ?: ""
        )
    }

    suspend fun setPanoramaPreset(id: String) {
        context.dataStore.edit { it[Keys.PANORAMA_ID] = id }
    }

    suspend fun setCustomPanoramaUri(uri: String) {
        context.dataStore.edit {
            it[Keys.CUSTOM_PANORAMA_URI] = uri
            it[Keys.PANORAMA_ID] = PanoramaPreset.CUSTOM.id
        }
    }

    suspend fun setLiveWallpaperEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LIVE_WALLPAPER] = enabled }
    }

    suspend fun setParallaxEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PARALLAX_ENABLED] = enabled }
    }

    suspend fun setMinimalHudEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MINIMAL_HUD] = enabled }
    }

    suspend fun setAccentTheme(id: String) {
        context.dataStore.edit { it[Keys.ACCENT_THEME] = id }
    }

    suspend fun setCurseForgeApiKeyOverride(key: String) {
        context.dataStore.edit { it[Keys.CURSEFORGE_API_KEY] = key.trim() }
    }

    suspend fun setBedrockTreeUri(uri: String?) {
        context.dataStore.edit {
            if (uri == null) it.remove(Keys.BEDROCK_TREE_URI)
            else it[Keys.BEDROCK_TREE_URI] = uri
        }
    }

    suspend fun saveClickGuiStateJson(json: String) {
        context.dataStore.edit { it[Keys.CLICKGUI_STATE] = json }
    }
}
