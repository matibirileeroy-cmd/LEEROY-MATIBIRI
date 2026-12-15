package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.clickgui.ClickGuiSettings
import com.example.clickgui.ProximityVoiceState
import com.example.data.local.ConvertedPackEntity
import com.example.data.local.DashboardCustomization
import com.example.data.local.PanoramaPreset
import com.example.data.local.ServerConfigEntity
import com.example.server.ServerRuntimeState
import com.example.ui.components.VelocityGlassCard
import com.example.ui.theme.AccentTheme
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    customization: DashboardCustomization,
    packs: List<ConvertedPackEntity>,
    servers: List<ServerConfigEntity>,
    serverRuntime: ServerRuntimeState,
    clickGuiSettings: ClickGuiSettings,
    voiceState: ProximityVoiceState,
    isMinecraftInstalled: Boolean,
    onLaunchMinecraft: () -> Unit,
    onNavigateToBrowser: () -> Unit,
    onNavigateToLibrary: () -> Unit,
    onNavigateToServers: () -> Unit,
    onNavigateToClickGui: () -> Unit,
    onImportLocalUri: (Uri) -> Unit,
    onSelectPanorama: (String) -> Unit,
    onSelectCustomPanorama: (Uri) -> Unit,
    onToggleLiveWallpaper: (Boolean) -> Unit,
    onToggleParallax: (Boolean) -> Unit,
    onToggleMinimalHud: (Boolean) -> Unit,
    onSelectAccentTheme: (String) -> Unit
) {
    var showCustomizer by remember { mutableStateOf(false) }

    val localModPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportLocalUri) }

    val panoramaPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onSelectCustomPanorama) }

    val selectedServer = servers.firstOrNull { it.isSelected } ?: servers.firstOrNull()
    val enabledModules = clickGuiSettings.modules.filter { it.enabled }
    val injectedCount = packs.count { it.isInjected }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Lunar-style Brand Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = "Velocity Client Crest",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "VELOCITY CLIENT",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Bedrock Utility • 1.21.50 Bridge",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { showCustomizer = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("customize_hud_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = "Customize Launcher",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Customize", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Hero Launch Card
            item {
                VelocityGlassCard(
                    highlightBorder = true,
                    cornerRadius = 22.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isMinecraftInstalled) StatusEmerald.copy(alpha = 0.16f) else StatusAmber.copy(alpha = 0.16f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (isMinecraftInstalled) StatusEmerald else StatusAmber)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isMinecraftInstalled) "BEDROCK DETECTED" else "STANDALONE BRIDGE MODE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isMinecraftInstalled) StatusEmerald else StatusAmber,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Text(
                                text = "${enabledModules.size} MODULES ACTIVE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Text(
                            text = "Ready to Deploy",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )

                        if (!customization.minimalHudEnabled) {
                            Text(
                                text = "${packs.size} converted .mcpack bundles ($injectedCount injected) • ${if (serverRuntime.isRunning) "Hosting ${serverRuntime.serverName} on :${serverRuntime.boundPort}" else "Local server standby"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onLaunchMinecraft,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("launch_minecraft_button"),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "LAUNCH BEDROCK",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    localModPicker.launch(
                                        arrayOf("application/java-archive", "application/zip", "application/octet-stream", "*/*")
                                    )
                                },
                                modifier = Modifier
                                    .height(52.dp)
                                    .testTag("dashboard_import_button"),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FileOpen,
                                    contentDescription = "Import local .jar mod",
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(".JAR")
                            }
                        }
                    }
                }
            }

            // Quick Action Grid (2x2)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardQuickTile(
                            title = "Mod Browser",
                            subtitle = "CurseForge & Modrinth",
                            icon = Icons.Filled.Explore,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_tile_browser"),
                            onClick = onNavigateToBrowser
                        )
                        DashboardQuickTile(
                            title = "Mod Library",
                            subtitle = "${packs.size} .mcpack saved",
                            icon = Icons.Filled.Inventory2,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_tile_library"),
                            onClick = onNavigateToLibrary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardQuickTile(
                            title = "Server Host",
                            subtitle = if (serverRuntime.isRunning) "LIVE :${serverRuntime.boundPort}" else (selectedServer?.name ?: "Create Server"),
                            icon = Icons.Filled.Dns,
                            highlight = serverRuntime.isRunning,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_tile_servers"),
                            onClick = onNavigateToServers
                        )
                        DashboardQuickTile(
                            title = "Flagship ClickGUI",
                            subtitle = if (voiceState.isConnected) "3D Voice Connected" else "${enabledModules.size} HUD Modules",
                            icon = Icons.Filled.Tune,
                            highlight = voiceState.isConnected,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_tile_clickgui"),
                            onClick = onNavigateToClickGui
                        )
                    }
                }
            }

            // Active Flagship Modules & Voice Strip
            item {
                AnimatedVisibility(visible = !customization.minimalHudEnabled) {
                    VelocityGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onNavigateToClickGui
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.RecordVoiceOver,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Active Client Modules",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = "Open ClickGUI",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(enabledModules, key = { it.id }) { mod ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = mod.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (showCustomizer) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCustomizer = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Lunar HUD & Panorama Customizer",
                    style = MaterialTheme.typography.headlineSmall
                )

                Text(
                    text = "PANORAMIC BACKDROP",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(
                        listOf(
                            PanoramaPreset.VOXEL_CITADEL to R.drawable.img_panorama_voxel_citadel,
                            PanoramaPreset.END_NEBULA to R.drawable.img_panorama_end_nebula,
                            PanoramaPreset.CHERRY_SANCTUARY to R.drawable.img_panorama_cherry_sanctuary
                        )
                    ) { (preset, drawableRes) ->
                        val selected = customization.panoramaId == preset.id
                        Surface(
                            modifier = Modifier
                                .width(136.dp)
                                .clickable { onSelectPanorama(preset.id) },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Column {
                                Box(modifier = Modifier.height(72.dp).fillMaxWidth()) {
                                    Image(
                                        painter = painterResource(drawableRes),
                                        contentDescription = preset.label,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(6.dp)
                                                .size(20.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }

                    item {
                        Surface(
                            modifier = Modifier
                                .width(136.dp)
                                .height(108.dp)
                                .clickable {
                                    panoramaPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                1.dp,
                                if (customization.panoramaId == PanoramaPreset.CUSTOM.id)
                                    MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Wallpaper,
                                    contentDescription = "Pick custom photo",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Custom Photo",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "ACCENT THEME",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AccentTheme.entries.forEach { theme ->
                        val active = customization.accentThemeId == theme.id
                        Surface(
                            onClick = { onSelectAccentTheme(theme.id) },
                            shape = CircleShape,
                            color = theme.primary,
                            border = BorderStroke(
                                width = if (active) 3.dp else 1.dp,
                                color = if (active) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            if (active) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = theme.label,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                CustomizerToggleRow(
                    title = "Live Wallpaper Particles",
                    subtitle = "Animated ambient stardust shader overlay",
                    checked = customization.liveWallpaperEnabled,
                    onCheckedChange = onToggleLiveWallpaper
                )
                CustomizerToggleRow(
                    title = "Panoramic Motion Drift",
                    subtitle = "Slow Lunar-style camera sweep across backdrop",
                    checked = customization.parallaxEnabled,
                    onCheckedChange = onToggleParallax
                )
                CustomizerToggleRow(
                    title = "Minimal Clean HUD",
                    subtitle = "Hide secondary telemetry on Dashboard",
                    checked = customization.minimalHudEnabled,
                    onCheckedChange = onToggleMinimalHud
                )
            }
        }
    }
}

@Composable
private fun DashboardQuickTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    VelocityGlassCard(
        modifier = modifier,
        highlightBorder = highlight,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (highlight) StatusEmerald else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CustomizerToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
