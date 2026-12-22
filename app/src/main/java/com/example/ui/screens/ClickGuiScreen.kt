package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.HeadsetOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.clickgui.ClickGuiSettings
import com.example.clickgui.ModuleCategory
import com.example.clickgui.ProximityVoiceState
import com.example.ui.components.VelocityGlassCard
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun ClickGuiScreen(
    settings: ClickGuiSettings,
    voiceState: ProximityVoiceState,
    onToggleModule: (String) -> Unit,
    onUpdateSlider: (String, Float) -> Unit,
    onUpdateVoiceThreshold: (Float) -> Unit,
    onMicPermissionChanged: (Boolean) -> Unit,
    onToggleVoiceSession: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleDeafen: () -> Unit,
    onToggleLoopback: () -> Unit,
    onUpdateTestVector: (Float, Float) -> Unit
) {
    val context = LocalContext.current
    var selectedCategory by remember { mutableStateOf(ModuleCategory.VOICE_SOCIAL) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onMicPermissionChanged(granted)
        if (granted && !voiceState.isConnected) {
            onToggleVoiceSession()
        }
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        onMicPermissionChanged(granted)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Flagship ClickGUI", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "HUD Modules & 3D Proximity Spatial Voice",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${settings.modules.count { it.enabled }} ON",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Live Flagship HUD Viewport Preview
            item {
                LiveHudPreviewCard(settings = settings, voiceState = voiceState)
            }

            // Category Filter Tabs
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ModuleCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
            }

            // Dedicated 3D Proximity Voice Console when Voice tab active
            if (selectedCategory == ModuleCategory.VOICE_SOCIAL) {
                item {
                    ProximityVoiceCard(
                        settings = settings,
                        voiceState = voiceState,
                        onConnectClick = {
                            if (voiceState.hasMicPermission) {
                                onToggleVoiceSession()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onToggleMute = onToggleMute,
                        onToggleDeafen = onToggleDeafen,
                        onToggleLoopback = onToggleLoopback,
                        onUpdateThreshold = onUpdateVoiceThreshold,
                        onUpdateTestVector = onUpdateTestVector
                    )
                }
            }

            // Module Cards in Selected Category
            val filteredModules = settings.modules.filter { it.category == selectedCategory }
            items(filteredModules, key = { it.id }) { mod ->
                VelocityGlassCard(
                    highlightBorder = mod.enabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(mod.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    mod.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = mod.enabled,
                                onCheckedChange = { onToggleModule(mod.id) },
                                modifier = Modifier.testTag("module_switch_${mod.id}")
                            )
                        }

                        if (mod.sliderLabel != null && mod.enabled) {
                            val formattedValue = if (mod.sliderRange.endInclusive >= 100f) {
                                "${mod.sliderValue.toInt()}${mod.sliderUnit}"
                            } else {
                                "${String.format("%.1f", mod.sliderValue)}${mod.sliderUnit}"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = mod.sliderLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formattedValue,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = mod.sliderValue.coerceIn(mod.sliderRange),
                                onValueChange = { onUpdateSlider(mod.id, it) },
                                valueRange = mod.sliderRange,
                                modifier = Modifier.testTag("module_slider_${mod.id}")
                            )
                            if (mod.id == "fps_booster") {
                                val presets = listOf(100, 500, 1000, 2500, 5000)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(presets) { preset ->
                                        FilterChip(
                                            selected = mod.sliderValue.toInt() == preset,
                                            onClick = { onUpdateSlider(mod.id, preset.toFloat()) },
                                            label = { Text("${preset}x") },
                                            modifier = Modifier.testTag("fps_preset_${preset}x")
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
}

@Composable
private fun LiveHudPreviewCard(
    settings: ClickGuiSettings,
    voiceState: ProximityVoiceState
) {
    val accent = MaterialTheme.colorScheme.primary
    val fullbright = settings.isModuleEnabled("fullbright")
    val chunkGrid = settings.isModuleEnabled("chunk_borders")

    VelocityGlassCard(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .background(
                    if (fullbright) MaterialTheme.colorScheme.surfaceContainerHigh
                    else ObsidianBase
                )
                .padding(12.dp)
        ) {
            if (chunkGrid) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 24.dp.toPx()
                    var x = 0f
                    while (x <= size.width) {
                        drawLine(accent.copy(alpha = 0.22f), Offset(x, 0f), Offset(x, size.height), 1f)
                        x += step
                    }
                    var y = 0f
                    while (y <= size.height) {
                        drawLine(accent.copy(alpha = 0.22f), Offset(0f, y), Offset(size.width, y), 1f)
                        y += step
                    }
                }
            }

            // Top-left FPS / Ping Pill + Coords
            Column(
                modifier = Modifier.align(Alignment.TopStart),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (settings.isModuleEnabled("fps_ping_hud")) {
                    val fpsBoostMod = settings.modules.firstOrNull { it.id == "fps_booster" && it.enabled }
                    val boostText = if (fpsBoostMod != null) " • ${fpsBoostMod.sliderValue.toInt()}x" else ""
                    HudChip("120 FPS$boostText • 14ms", accent)
                }
                if (settings.isModuleEnabled("coords_compass")) {
                    HudChip("XYZ: 148, 64, -292 [NW]", MaterialTheme.colorScheme.onSurface)
                }
                if (settings.isModuleEnabled("toggle_sprint")) {
                    HudChip("[Sprint: Toggled]", StatusEmerald)
                }
            }

            // Top-right Voice indicator + Reach
            Column(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (settings.isModuleEnabled("proximity_voice")) {
                    val voiceColor = when {
                        voiceState.isSpeakingNow -> StatusEmerald
                        voiceState.isConnected -> accent
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    HudChip(
                        text = if (voiceState.isConnected) "3D VOICE: LIVE" else "3D VOICE: READY",
                        color = voiceColor
                    )
                }
                if (settings.isModuleEnabled("reach_display")) {
                    HudChip("2.87 Blocks", MaterialTheme.colorScheme.secondary)
                }
            }

            // Bottom-right Keystrokes Preview
            if (settings.isModuleEnabled("keystrokes")) {
                Column(
                    modifier = Modifier.align(Alignment.BottomEnd),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    KeyCap("W", active = true, accent = accent)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        KeyCap("A", active = false, accent = accent)
                        KeyCap("S", active = false, accent = accent)
                        KeyCap("D", active = false, accent = accent)
                    }
                }
            }

            // Crosshair
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(10.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val c = center
                    drawLine(Color.White.copy(alpha = 0.8f), Offset(c.x - 6f, c.y), Offset(c.x + 6f, c.y), 2f)
                    drawLine(Color.White.copy(alpha = 0.8f), Offset(c.x, c.y - 6f), Offset(c.x, c.y + 6f), 2f)
                }
            }
        }
    }
}

@Composable
private fun HudChip(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = ObsidianBase.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun KeyCap(label: String, active: Boolean, accent: Color) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (active) accent.copy(alpha = 0.35f) else ObsidianBase.copy(alpha = 0.75f),
        border = BorderStroke(1.dp, if (active) accent else MaterialTheme.colorScheme.outline),
        modifier = Modifier.size(20.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ProximityVoiceCard(
    settings: ClickGuiSettings,
    voiceState: ProximityVoiceState,
    onConnectClick: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleDeafen: () -> Unit,
    onToggleLoopback: () -> Unit,
    onUpdateThreshold: (Float) -> Unit,
    onUpdateTestVector: (Float, Float) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val maxRadius = settings.voiceProximityRadiusMeters

    VelocityGlassCard(highlightBorder = voiceState.isConnected, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = if (voiceState.isSpeakingNow) StatusEmerald else accent
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("3D Spatial Voice Mesh", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = voiceState.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Interactive 3D Spatial Radar (Drag to test L/R stereo attenuation vector)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianBase,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(maxRadius) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    val cx = size.width / 2f
                                    val cy = size.height / 2f
                                    val radarPx = (minOf(size.width, size.height) * 0.42f).coerceAtLeast(1f)
                                    val dx = change.position.x - cx
                                    val dy = cy - change.position.y
                                    val fracDist = (hypot(dx, dy) / radarPx).coerceIn(0f, 1f)
                                    val angle = Math.toDegrees(atan2(dx.toDouble(), dy.toDouble())).toFloat()
                                    onUpdateTestVector(angle, fracDist * maxRadius)
                                }
                            }
                    ) {
                        val centerPt = Offset(size.width / 2f, size.height / 2f)
                        val maxR = minOf(size.width, size.height) * 0.42f

                        // Distance rings
                        listOf(0.33f, 0.66f, 1f).forEach { ring ->
                            drawCircle(
                                color = accent.copy(alpha = 0.22f),
                                radius = maxR * ring,
                                center = centerPt,
                                style = Stroke(width = 1.5f)
                            )
                        }
                        // Crosshair axes
                        drawLine(
                            accent.copy(alpha = 0.16f),
                            Offset(centerPt.x - maxR, centerPt.y),
                            Offset(centerPt.x + maxR, centerPt.y),
                            1f
                        )
                        drawLine(
                            accent.copy(alpha = 0.16f),
                            Offset(centerPt.x, centerPt.y - maxR),
                            Offset(centerPt.x, centerPt.y + maxR),
                            1f
                        )

                        // Listener at center
                        drawCircle(
                            color = accent,
                            radius = 8.dp.toPx(),
                            center = centerPt
                        )

                        // Draggable spatial test vector dot
                        val rad = Math.toRadians(voiceState.testSourceAngleDeg.toDouble())
                        val normDist = (voiceState.testSourceDistanceMeters / maxRadius).coerceIn(0f, 1f)
                        val dotPos = Offset(
                            x = centerPt.x + (sin(rad) * maxR * normDist).toFloat(),
                            y = centerPt.y - (cos(rad) * maxR * normDist).toFloat()
                        )
                        drawLine(StatusAmber.copy(alpha = 0.6f), centerPt, dotPos, 2f)
                        drawCircle(StatusAmber, radius = 7.dp.toPx(), center = dotPos)

                        // Discovered LAN Peers
                        voiceState.lanPeers.forEach { peer ->
                            val px = centerPt.x + ((peer.x / maxRadius).coerceIn(-1f, 1f) * maxR)
                            val pz = centerPt.y - ((peer.z / maxRadius).coerceIn(-1f, 1f) * maxR)
                            drawCircle(
                                color = if (peer.isSpeaking) StatusEmerald else Color.White,
                                radius = 7.dp.toPx(),
                                center = Offset(px, pz)
                            )
                        }
                    }

                    Text(
                        text = "Drag vector: ${String.format("%.1f", voiceState.testSourceDistanceMeters)}m • L:${(voiceState.computedLeftGain * 100).toInt()}% R:${(voiceState.computedRightGain * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusAmber,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    )
                    Text(
                        text = "Peers: ${voiceState.lanPeers.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    )
                }
            }

            // Live Mic dB Meter
            val dbNorm = ((voiceState.currentDb + 60f) / 60f).coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "MIC INPUT LEVEL (${voiceState.currentDb.toInt()} dB)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (voiceState.isSpeakingNow) "TRANSMITTING" else "GATE CLOSED",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (voiceState.isSpeakingNow) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { dbNorm },
                    color = if (voiceState.isSpeakingNow) StatusEmerald else accent,
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                )
            }

            // Noise Gate Slider
            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Voice Activation Gate", style = MaterialTheme.typography.labelSmall)
                    Text("${settings.voiceActivationThresholdDb.toInt()} dB", style = MaterialTheme.typography.labelMedium, color = accent)
                }
                Slider(
                    value = settings.voiceActivationThresholdDb,
                    onValueChange = onUpdateThreshold,
                    valueRange = -60f..-15f
                )
            }

            // Controls Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onConnectClick,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("voice_connect_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (voiceState.isConnected) StatusCrimson else accent,
                        contentColor = if (voiceState.isConnected) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = when {
                            voiceState.isConnected -> "Disconnect"
                            voiceState.hasMicPermission -> "Join 3D Voice"
                            else -> "Enable Mic"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onToggleMute,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("voice_mute_button")
                ) {
                    Icon(
                        imageVector = if (voiceState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = "Mute microphone",
                        tint = if (voiceState.isMuted) StatusCrimson else accent
                    )
                }

                OutlinedButton(
                    onClick = onToggleDeafen,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("voice_deafen_button")
                ) {
                    Icon(
                        imageVector = if (voiceState.isDeafened) Icons.Filled.HeadsetOff else Icons.Filled.Headset,
                        contentDescription = "Deafen audio",
                        tint = if (voiceState.isDeafened) StatusCrimson else accent
                    )
                }
            }

            // Local Spatial Loopback Test
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Spatial Loopback Monitor", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Hear your mic attenuated by the 3D radar vector in stereo",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = voiceState.localLoopbackTest, onCheckedChange = { onToggleLoopback() })
            }
        }
    }
}
