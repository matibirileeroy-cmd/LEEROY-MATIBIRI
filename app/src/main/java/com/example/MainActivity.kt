package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.VelocityViewModel
import com.example.ui.components.PanoramicBackdrop
import com.example.ui.screens.ClickGuiScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ModBrowserScreen
import com.example.ui.screens.ModLibraryScreen
import com.example.ui.screens.ServerManagerScreen
import com.example.ui.theme.AccentTheme
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.VelocityClientTheme

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_BROWSER = "browser"
const val ROUTE_LIBRARY = "library"
const val ROUTE_SERVERS = "servers"
const val ROUTE_CLICKGUI = "clickgui"

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            VelocityClientApp()
        }
    }
}

@Composable
fun VelocityClientApp(viewModel: VelocityViewModel = viewModel()) {
    val customization by viewModel.customization.collectAsStateWithLifecycle()
    val packs by viewModel.packs.collectAsStateWithLifecycle()
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val serverRuntime by viewModel.serverRuntime.collectAsStateWithLifecycle()
    val browserState by viewModel.browserState.collectAsStateWithLifecycle()
    val clickGuiSettings by viewModel.clickGuiSettings.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val isMinecraftInstalled by viewModel.isMinecraftInstalled.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.refreshMinecraftInstallStatus()
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val accentTheme = AccentTheme.fromId(customization.accentThemeId)

    VelocityClientTheme(accentTheme = accentTheme) {
        val navController = rememberNavController()
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination

        val destinations = remember {
            listOf(
                NavDestinationItem(ROUTE_DASHBOARD, "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
                NavDestinationItem(ROUTE_BROWSER, "Browse", Icons.Filled.Explore, Icons.Outlined.Explore),
                NavDestinationItem(ROUTE_LIBRARY, "Library", Icons.Filled.Inventory2, Icons.Outlined.Inventory2),
                NavDestinationItem(ROUTE_SERVERS, "Servers", Icons.Filled.Dns, Icons.Outlined.Dns),
                NavDestinationItem(ROUTE_CLICKGUI, "ClickGUI", Icons.Filled.Tune, Icons.Outlined.Tune)
            )
        }

        fun navigateTopLevel(route: String) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            PanoramicBackdrop(customization = customization)

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 680.dp

                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar(
                                containerColor = ObsidianSurface.copy(alpha = 0.92f)
                            ) {
                                destinations.forEach { dest ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(dest.route) },
                                        modifier = Modifier.testTag("nav_${dest.route}"),
                                        icon = {
                                            NavIconWithBadge(
                                                dest = dest,
                                                selected = selected,
                                                packCount = packs.size,
                                                serverOnline = serverRuntime.isRunning
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = dest.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavRail) {
                            NavigationRail(
                                containerColor = ObsidianSurface.copy(alpha = 0.9f),
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                destinations.forEach { dest ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(dest.route) },
                                        modifier = Modifier.testTag("nav_${dest.route}"),
                                        icon = {
                                            NavIconWithBadge(
                                                dest = dest,
                                                selected = selected,
                                                packCount = packs.size,
                                                serverOnline = serverRuntime.isRunning
                                            )
                                        },
                                        label = { Text(dest.label) }
                                    )
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_DASHBOARD,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        ) {
                            composable(ROUTE_DASHBOARD) {
                                DashboardScreen(
                                    customization = customization,
                                    packs = packs,
                                    servers = servers,
                                    serverRuntime = serverRuntime,
                                    clickGuiSettings = clickGuiSettings,
                                    voiceState = voiceState,
                                    isMinecraftInstalled = isMinecraftInstalled,
                                    onLaunchMinecraft = viewModel::launchMinecraft,
                                    onNavigateToBrowser = { navigateTopLevel(ROUTE_BROWSER) },
                                    onNavigateToLibrary = { navigateTopLevel(ROUTE_LIBRARY) },
                                    onNavigateToServers = { navigateTopLevel(ROUTE_SERVERS) },
                                    onNavigateToClickGui = { navigateTopLevel(ROUTE_CLICKGUI) },
                                    onImportLocalUri = { uri ->
                                        viewModel.importLocalMod(uri)
                                        navigateTopLevel(ROUTE_LIBRARY)
                                    },
                                    onSelectPanorama = viewModel::setPanoramaPreset,
                                    onSelectCustomPanorama = viewModel::setCustomPanoramaUri,
                                    onToggleLiveWallpaper = viewModel::setLiveWallpaper,
                                    onToggleParallax = viewModel::setParallax,
                                    onToggleMinimalHud = viewModel::setMinimalHud,
                                    onSelectAccentTheme = viewModel::setAccentTheme
                                )
                            }

                            composable(ROUTE_BROWSER) {
                                ModBrowserScreen(
                                    uiState = browserState,
                                    savedCurseForgeKey = customization.curseForgeApiKeyOverride,
                                    onSelectSource = viewModel::selectBrowserSource,
                                    onQueryChange = viewModel::updateBrowserQuery,
                                    onSearch = viewModel::searchMods,
                                    onSelectFilter = viewModel::selectBrowserFilter,
                                    onOpenModVersions = viewModel::openModVersions,
                                    onDismissVersions = viewModel::dismissModVersions,
                                    onDownloadAndConvert = viewModel::downloadAndConvertMod,
                                    onImportLocalUri = viewModel::importLocalMod,
                                    onSaveCurseForgeKey = viewModel::setCurseForgeApiKey
                                )
                            }

                            composable(ROUTE_LIBRARY) {
                                ModLibraryScreen(
                                    packs = packs,
                                    linkedBedrockTreeUri = customization.bedrockTreeUri,
                                    onLinkBedrockDirectory = viewModel::saveBedrockDirectoryUri,
                                    onInjectPack = viewModel::injectPackToMinecraft,
                                    onOpenInMinecraft = viewModel::openPackInMinecraft,
                                    onDeletePack = viewModel::deletePack,
                                    onImportLocalUri = viewModel::importLocalMod,
                                    onNavigateToBrowser = { navigateTopLevel(ROUTE_BROWSER) }
                                )
                            }

                            composable(ROUTE_SERVERS) {
                                ServerManagerScreen(
                                    servers = servers,
                                    packs = packs,
                                    runtimeState = serverRuntime,
                                    onSelectServer = viewModel::selectServer,
                                    onSaveServer = viewModel::createOrUpdateServer,
                                    onDeleteServer = viewModel::deleteServer,
                                    onStartServer = viewModel::startServer,
                                    onStopServer = viewModel::stopServer,
                                    onSendCommand = viewModel::sendServerCommand
                                )
                            }

                            composable(ROUTE_CLICKGUI) {
                                ClickGuiScreen(
                                    settings = clickGuiSettings,
                                    voiceState = voiceState,
                                    onToggleModule = viewModel::toggleClickGuiModule,
                                    onUpdateSlider = viewModel::updateModuleSlider,
                                    onUpdateVoiceThreshold = viewModel::updateVoiceThreshold,
                                    onMicPermissionChanged = viewModel::updateMicPermission,
                                    onToggleVoiceSession = viewModel::toggleVoiceSession,
                                    onToggleMute = viewModel::toggleVoiceMute,
                                    onToggleDeafen = viewModel::toggleVoiceDeafen,
                                    onToggleLoopback = viewModel::toggleVoiceLoopback,
                                    onUpdateTestVector = viewModel::updateVoiceTestVector
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavIconWithBadge(
    dest: NavDestinationItem,
    selected: Boolean,
    packCount: Int,
    serverOnline: Boolean
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    when {
        dest.route == ROUTE_LIBRARY && packCount > 0 -> {
            BadgedBox(badge = { Badge { Text(packCount.toString()) } }) {
                Icon(icon, contentDescription = dest.label)
            }
        }
        dest.route == ROUTE_SERVERS && serverOnline -> {
            BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.tertiary) }) {
                Icon(icon, contentDescription = dest.label)
            }
        }
        else -> Icon(icon, contentDescription = dest.label)
    }
}
