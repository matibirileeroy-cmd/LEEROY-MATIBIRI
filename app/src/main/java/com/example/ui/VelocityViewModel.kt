package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VelocityApplication
import com.example.clickgui.ClickGuiSettings
import com.example.clickgui.ProximityVoiceState
import com.example.data.local.ConvertedPackEntity
import com.example.data.local.DashboardCustomization
import com.example.data.local.ServerConfigEntity
import com.example.data.remote.ModSource
import com.example.data.remote.RemoteModFile
import com.example.data.remote.RemoteModItem
import com.example.server.ServerHostService
import com.example.server.ServerRuntimeState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BrowserUiState(
    val source: ModSource = ModSource.MODRINTH,
    val query: String = "",
    val filter: String = "all",
    val isLoading: Boolean = false,
    val results: List<RemoteModItem> = emptyList(),
    val errorMessage: String? = null,
    val isCurseForgeKeyMissing: Boolean = false,
    val selectedMod: RemoteModItem? = null,
    val selectedModVersions: List<RemoteModFile> = emptyList(),
    val isLoadingVersions: Boolean = false,
    val conversionProgress: Float? = null,
    val conversionStatus: String? = null
)

class VelocityViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VelocityApplication
    private val repository = app.repository
    private val browserRepo = app.modBrowserRepository
    private val converter = app.converter
    private val injector = app.storageInjector
    private val serverManager = app.serverHostManager
    private val voiceEngine = app.proximityVoiceEngine

    val packs: StateFlow<List<ConvertedPackEntity>> = repository.allPacks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val servers: StateFlow<List<ServerConfigEntity>> = repository.allServers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customization: StateFlow<DashboardCustomization> = repository.customization
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardCustomization())

    val serverRuntime: StateFlow<ServerRuntimeState> = serverManager.state
    val voiceState: StateFlow<ProximityVoiceState> = voiceEngine.state

    private val _browserState = MutableStateFlow(BrowserUiState())
    val browserState: StateFlow<BrowserUiState> = _browserState.asStateFlow()

    private val _clickGuiSettings = MutableStateFlow(ClickGuiSettings())
    val clickGuiSettings: StateFlow<ClickGuiSettings> = _clickGuiSettings.asStateFlow()

    private val _isMinecraftInstalled = MutableStateFlow(injector.isMinecraftInstalled())
    val isMinecraftInstalled: StateFlow<Boolean> = _isMinecraftInstalled.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.ensureDefaultServer()
            val prefs = repository.customization.first()
            if (prefs.clickGuiStateJson.isNotBlank()) {
                _clickGuiSettings.value = ClickGuiSettings.fromJson(prefs.clickGuiStateJson)
            }
            voiceEngine.updateSpatialParams(
                maxRadius = _clickGuiSettings.value.voiceProximityRadiusMeters,
                gateDb = _clickGuiSettings.value.voiceActivationThresholdDb
            )
            searchMods()
        }
    }

    fun refreshMinecraftInstallStatus() {
        _isMinecraftInstalled.value = injector.isMinecraftInstalled()
    }

    // --- Dashboard Customization & Launch ---
    fun setPanoramaPreset(id: String) = viewModelScope.launch {
        repository.preferences.setPanoramaPreset(id)
    }

    fun setCustomPanoramaUri(uri: Uri) = viewModelScope.launch {
        repository.preferences.setCustomPanoramaUri(uri.toString())
    }

    fun setLiveWallpaper(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setLiveWallpaperEnabled(enabled)
    }

    fun setParallax(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setParallaxEnabled(enabled)
    }

    fun setMinimalHud(enabled: Boolean) = viewModelScope.launch {
        repository.preferences.setMinimalHudEnabled(enabled)
    }

    fun setAccentTheme(id: String) = viewModelScope.launch {
        repository.preferences.setAccentTheme(id)
    }

    fun setCurseForgeApiKey(key: String) = viewModelScope.launch {
        repository.preferences.setCurseForgeApiKeyOverride(key)
        if (_browserState.value.source == ModSource.CURSEFORGE) {
            searchMods()
        }
    }

    fun launchMinecraft() {
        val launched = injector.launchMinecraftBedrock()
        if (!launched) {
            _events.tryEmit("Minecraft Bedrock Edition (com.mojang.minecraftpe) is not installed on this device.")
        }
    }

    // --- Mod Browser ---
    fun selectBrowserSource(source: ModSource) {
        _browserState.update { it.copy(source = source, errorMessage = null, isCurseForgeKeyMissing = false) }
        searchMods()
    }

    fun updateBrowserQuery(query: String) {
        _browserState.update { it.copy(query = query) }
    }

    fun selectBrowserFilter(filter: String) {
        _browserState.update { it.copy(filter = filter) }
        searchMods()
    }

    fun searchMods() {
        val current = _browserState.value
        viewModelScope.launch {
            _browserState.update { it.copy(isLoading = true, errorMessage = null, isCurseForgeKeyMissing = false) }
            val result = when (current.source) {
                ModSource.MODRINTH -> browserRepo.searchModrinth(
                    query = current.query,
                    projectTypeFilter = current.filter
                )
                ModSource.CURSEFORGE -> {
                    val overrideKey = customization.value.curseForgeApiKeyOverride
                    val classId = when (current.filter) {
                        "resourcepack" -> 12
                        "mod", "fabric", "forge" -> 6
                        else -> null
                    }
                    browserRepo.searchCurseForge(
                        query = current.query,
                        overrideKey = overrideKey,
                        classIdFilter = classId
                    )
                }
            }
            result.onSuccess { items ->
                _browserState.update {
                    it.copy(isLoading = false, results = items, errorMessage = null, isCurseForgeKeyMissing = false)
                }
            }.onFailure { err ->
                val isMissingKey = err.message == "CURSEFORGE_API_KEY_MISSING"
                _browserState.update {
                    it.copy(
                        isLoading = false,
                        results = if (isMissingKey) emptyList() else it.results,
                        isCurseForgeKeyMissing = isMissingKey,
                        errorMessage = if (isMissingKey) null else (err.message ?: "Failed to reach ${current.source.label} API")
                    )
                }
            }
        }
    }

    fun openModVersions(mod: RemoteModItem) {
        _browserState.update {
            it.copy(
                selectedMod = mod,
                selectedModVersions = listOfNotNull(mod.latestFile),
                isLoadingVersions = true
            )
        }
        viewModelScope.launch {
            val res = when (mod.source) {
                ModSource.MODRINTH -> browserRepo.fetchModrinthVersions(mod.id)
                ModSource.CURSEFORGE -> browserRepo.fetchCurseForgeFiles(
                    mod.id,
                    customization.value.curseForgeApiKeyOverride
                )
            }
            res.onSuccess { versions ->
                _browserState.update {
                    it.copy(
                        isLoadingVersions = false,
                        selectedModVersions = versions.ifEmpty { listOfNotNull(mod.latestFile) }
                    )
                }
            }.onFailure {
                _browserState.update { it.copy(isLoadingVersions = false) }
            }
        }
    }

    fun dismissModVersions() {
        _browserState.update { it.copy(selectedMod = null, selectedModVersions = emptyList()) }
    }

    fun downloadAndConvertMod(mod: RemoteModItem, file: RemoteModFile) {
        viewModelScope.launch {
            _browserState.update {
                it.copy(
                    selectedMod = null,
                    conversionProgress = 0.05f,
                    conversionStatus = "Downloading ${file.fileName}..."
                )
            }
            val dlResult = browserRepo.downloadModArtifact(file.downloadUrl, file.fileName) { prog ->
                _browserState.update { it.copy(conversionProgress = (prog * 0.65f).coerceIn(0.05f, 0.65f)) }
            }
            dlResult.onFailure { err ->
                _browserState.update { it.copy(conversionProgress = null, conversionStatus = null) }
                _events.tryEmit("Download failed: ${err.message}")
                return@launch
            }

            val downloadedFile = dlResult.getOrThrow()
            _browserState.update {
                it.copy(conversionProgress = 0.75f, conversionStatus = "Converting Java assets to .mcpack...")
            }
            val convResult = converter.convertFile(
                inputFile = downloadedFile,
                overrideName = mod.title,
                sourceType = mod.source.label,
                iconUrl = mod.iconUrl
            ) { step ->
                _browserState.update { it.copy(conversionStatus = step) }
            }
            downloadedFile.delete()

            convResult.onSuccess { entity ->
                repository.saveConvertedPack(entity)
                _browserState.update { it.copy(conversionProgress = null, conversionStatus = null) }
                _events.tryEmit("Saved '${entity.name}' (${entity.compatibilityScore}% compat) to Mod Library!")
            }.onFailure { err ->
                _browserState.update { it.copy(conversionProgress = null, conversionStatus = null) }
                _events.tryEmit("Conversion failed: ${err.message}")
            }
        }
    }

    fun importLocalMod(uri: Uri) {
        viewModelScope.launch {
            _browserState.update {
                it.copy(conversionProgress = 0.25f, conversionStatus = "Reading local archive...")
            }
            val res = converter.convertLocalUri(uri) { step ->
                _browserState.update { it.copy(conversionProgress = 0.7f, conversionStatus = step) }
            }
            res.onSuccess { entity ->
                repository.saveConvertedPack(entity)
                _browserState.update { it.copy(conversionProgress = null, conversionStatus = null) }
                _events.tryEmit("Converted '${entity.name}' to .mcpack and saved to Library!")
            }.onFailure { err ->
                _browserState.update { it.copy(conversionProgress = null, conversionStatus = null) }
                _events.tryEmit("Import error: ${err.message}")
            }
        }
    }

    // --- Mod Library & Direct Injection ---
    fun saveBedrockDirectoryUri(uri: Uri) = viewModelScope.launch {
        repository.preferences.setBedrockTreeUri(uri.toString())
        _events.tryEmit("Linked Minecraft storage directory for direct injection.")
    }

    fun injectPackToMinecraft(pack: ConvertedPackEntity) {
        viewModelScope.launch {
            val result = injector.injectDirectly(pack, customization.value.bedrockTreeUri)
            if (result.success) {
                repository.markPackInjected(pack.id, true, result.targetDescription)
            }
            _events.tryEmit(result.message)
        }
    }

    fun openPackInMinecraft(pack: ConvertedPackEntity) {
        val res = injector.openPackInMinecraft(pack)
        res.onSuccess { msg ->
            viewModelScope.launch {
                repository.markPackInjected(pack.id, true, "Minecraft Native Import")
            }
            _events.tryEmit(msg)
        }.onFailure { err ->
            _events.tryEmit(err.message ?: "Failed to launch .mcpack")
        }
    }

    fun deletePack(pack: ConvertedPackEntity) = viewModelScope.launch {
        repository.deletePack(pack)
        _events.tryEmit("Removed '${pack.name}' from Velocity Library.")
    }

    // --- Server Manager ---
    fun createOrUpdateServer(server: ServerConfigEntity) = viewModelScope.launch {
        val id = repository.upsertServer(server)
        repository.selectServer(id)
        _events.tryEmit("Saved server '${server.name}'.")
    }

    fun selectServer(server: ServerConfigEntity) = viewModelScope.launch {
        repository.selectServer(server.id)
    }

    fun deleteServer(server: ServerConfigEntity) = viewModelScope.launch {
        if (serverRuntime.value.isRunning && serverRuntime.value.activeServerId == server.id) {
            stopServer()
        }
        repository.deleteServer(server.id)
    }

    fun startServer(server: ServerConfigEntity) {
        val mountedPacks = if (server.activePackIdsCsv.isBlank()) 0 else server.activePackIdsCsv.split(',').size
        serverManager.startServer(server, mountedPacks)
        ServerHostService.startForegroundHost(app, server.name, server.port)
        _events.tryEmit("Hosting '${server.name}' on UDP :${server.port}")
    }

    fun stopServer() {
        serverManager.stopServer()
        ServerHostService.stopForegroundHost(app)
        _events.tryEmit("Server host stopped.")
    }

    fun sendServerCommand(command: String) {
        serverManager.sendConsoleCommand(command)
    }

    // --- ClickGUI & 3D Proximity Voice ---
    fun toggleClickGuiModule(moduleId: String) {
        val updated = _clickGuiSettings.value.let { st ->
            st.copy(
                modules = st.modules.map { mod ->
                    if (mod.id == moduleId) mod.copy(enabled = !mod.enabled) else mod
                }
            )
        }
        persistClickGui(updated)
    }

    fun updateModuleSlider(moduleId: String, value: Float) {
        val updated = _clickGuiSettings.value.let { st ->
            st.copy(
                modules = st.modules.map { mod ->
                    if (mod.id == moduleId) mod.copy(sliderValue = value) else mod
                }
            )
        }
        if (moduleId == "proximity_voice") {
            val withRadius = updated.copy(voiceProximityRadiusMeters = value)
            voiceEngine.updateSpatialParams(value, withRadius.voiceActivationThresholdDb)
            persistClickGui(withRadius)
        } else {
            persistClickGui(updated)
        }
    }

    fun updateVoiceThreshold(db: Float) {
        val updated = _clickGuiSettings.value.copy(voiceActivationThresholdDb = db)
        voiceEngine.updateSpatialParams(updated.voiceProximityRadiusMeters, db)
        persistClickGui(updated)
    }

    fun updateMicPermission(granted: Boolean) {
        voiceEngine.updatePermission(granted)
    }

    fun toggleVoiceSession() {
        if (voiceState.value.isConnected) {
            voiceEngine.stopVoiceSession()
        } else {
            voiceEngine.startVoiceSession()
        }
    }

    fun toggleVoiceMute() = voiceEngine.toggleMuted()
    fun toggleVoiceDeafen() = voiceEngine.toggleDeafened()
    fun toggleVoiceLoopback() = voiceEngine.toggleLoopbackTest()
    fun updateVoiceTestVector(angleDeg: Float, distance: Float) =
        voiceEngine.setTestVector(angleDeg, distance)

    private fun persistClickGui(settings: ClickGuiSettings) {
        _clickGuiSettings.value = settings
        viewModelScope.launch {
            repository.preferences.saveClickGuiStateJson(settings.toJson())
        }
    }
}
