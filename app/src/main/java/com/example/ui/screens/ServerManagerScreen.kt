package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.ConvertedPackEntity
import com.example.data.local.ServerConfigEntity
import com.example.server.ServerRuntimeState
import com.example.ui.components.VelocityGlassCard
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerManagerScreen(
    servers: List<ServerConfigEntity>,
    packs: List<ConvertedPackEntity>,
    runtimeState: ServerRuntimeState,
    onSelectServer: (ServerConfigEntity) -> Unit,
    onSaveServer: (ServerConfigEntity) -> Unit,
    onDeleteServer: (ServerConfigEntity) -> Unit,
    onStartServer: (ServerConfigEntity) -> Unit,
    onStopServer: () -> Unit,
    onSendCommand: (String) -> Unit
) {
    var editingServer by remember { mutableStateOf<ServerConfigEntity?>(null) }
    var commandInput by remember { mutableStateOf("") }

    val selectedServer = servers.firstOrNull { it.isSelected } ?: servers.firstOrNull()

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
                        Text("Built-in Server Host", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "Bedrock RakNet LAN & Multiplayer Manager",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Button(
                        onClick = {
                            editingServer = ServerConfigEntity(
                                name = "Realm #${servers.size + 1}",
                                motd = "Velocity Hosted Bedrock Server",
                                port = 19132 + servers.size
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("new_server_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New")
                    }
                }
            }

            // Live Host Telemetry Banner
            item {
                val active = runtimeState.isRunning
                VelocityGlassCard(
                    highlightBorder = active,
                    modifier = Modifier.fillMaxWidth()
                ) {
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
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(if (active) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (active) "HOSTING: ${runtimeState.serverName}" else "HOST ENGINE STANDBY",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (active) StatusEmerald else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (active) {
                                Text(
                                    text = formatDuration(runtimeState.uptimeSeconds),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (active) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TelemetryCell("LAN ADDRESS", "${runtimeState.localIp}:${runtimeState.boundPort}", Modifier.weight(1f))
                                TelemetryCell("RAKNET PINGS", "${runtimeState.pingPacketsHandled}", Modifier.weight(0.7f))
                                TelemetryCell("PACKS", "${runtimeState.mountedPackCount}", Modifier.weight(0.5f))
                            }
                        }

                        if (selectedServer != null) {
                            Button(
                                onClick = {
                                    if (active) onStopServer() else onStartServer(selectedServer)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("start_server_button"),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (active) StatusCrimson else MaterialTheme.colorScheme.primary,
                                    contentColor = if (active) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (active) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (active) "STOP SERVER" else "HOST '${selectedServer.name.uppercase()}'",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Server Config Cards
            items(servers, key = { it.id }) { server ->
                val isHostingThis = runtimeState.isRunning && runtimeState.activeServerId == server.id
                VelocityGlassCard(
                    highlightBorder = server.isSelected || isHostingThis,
                    onClick = { onSelectServer(server) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Dns,
                            contentDescription = server.name,
                            tint = if (isHostingThis) StatusEmerald else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(server.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "UDP :${server.port} • ${server.gamemode} • ${server.difficulty} • ${server.maxPlayers} max",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = server.motd,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { editingServer = server }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Configure server")
                        }
                        if (servers.size > 1) {
                            IconButton(onClick = { onDeleteServer(server) }) {
                                Icon(
                                    Icons.Filled.DeleteOutline,
                                    contentDescription = "Delete server",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }

            // Live Console Output
            item {
                VelocityGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("RakNet Console", style = MaterialTheme.typography.titleMedium)
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianBase,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                        ) {
                            val logs = runtimeState.consoleLogs
                            if (logs.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Start a server to inspect RakNet discovery & pack mount logs.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(logs) { line ->
                                        Text(
                                            text = line,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (line.contains("[ERROR]")) StatusCrimson
                                            else if (line.contains("[PING]")) StatusEmerald
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = commandInput,
                            onValueChange = { commandInput = it },
                            placeholder = { Text("Command: list, tps, say <msg>, stop") },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        onSendCommand(commandInput)
                                        commandInput = ""
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send command")
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = {
                                onSendCommand(commandInput)
                                commandInput = ""
                            }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    // Create / Edit Server Sheet
    editingServer?.let { initial ->
        var name by remember(initial) { mutableStateOf(initial.name) }
        var motd by remember(initial) { mutableStateOf(initial.motd) }
        var portText by remember(initial) { mutableStateOf(initial.port.toString()) }
        var maxPlayersText by remember(initial) { mutableStateOf(initial.maxPlayers.toString()) }
        var gamemode by remember(initial) { mutableStateOf(initial.gamemode) }
        var difficulty by remember(initial) { mutableStateOf(initial.difficulty) }
        var pvp by remember(initial) { mutableStateOf(initial.pvpEnabled) }
        var cheats by remember(initial) { mutableStateOf(initial.allowCheats) }
        var selectedPackIds by remember(initial) {
            mutableStateOf(
                initial.activePackIdsCsv.split(',').filter { it.isNotBlank() }.toSet()
            )
        }

        ModalBottomSheet(
            onDismissRequest = { editingServer = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = if (initial.id == 0L) "Create Multiplayer Server" else "Configure Server",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Server Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = motd,
                        onValueChange = { motd = it },
                        label = { Text("MOTD Banner") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { portText = it.filter(Char::isDigit) },
                            label = { Text("UDP Port") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = maxPlayersText,
                            onValueChange = { maxPlayersText = it.filter(Char::isDigit) },
                            label = { Text("Max Players") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Text("GAMEMODE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Survival", "Creative", "Adventure")) { gm ->
                            FilterChip(selected = gamemode == gm, onClick = { gamemode = gm }, label = { Text(gm) })
                        }
                    }
                }
                item {
                    Text("DIFFICULTY", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Peaceful", "Easy", "Normal", "Hard")) { diff ->
                            FilterChip(selected = difficulty == diff, onClick = { difficulty = diff }, label = { Text(diff) })
                        }
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("PvP Combat Enabled", style = MaterialTheme.typography.titleMedium)
                        Switch(checked = pvp, onCheckedChange = { pvp = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Allow Cheats / Operator Cmds", style = MaterialTheme.typography.titleMedium)
                        Switch(checked = cheats, onCheckedChange = { cheats = it })
                    }
                }
                if (packs.isNotEmpty()) {
                    item {
                        Text(
                            text = "ATTACH CONVERTED .MCPACK BUNDLES",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(packs, key = { it.id }) { p ->
                                val idStr = p.id.toString()
                                val checked = selectedPackIds.contains(idStr)
                                FilterChip(
                                    selected = checked,
                                    onClick = {
                                        selectedPackIds = if (checked) selectedPackIds - idStr else selectedPackIds + idStr
                                    },
                                    label = { Text(p.name) }
                                )
                            }
                        }
                    }
                }
                item {
                    Button(
                        onClick = {
                            onSaveServer(
                                initial.copy(
                                    name = name.ifBlank { "Velocity SMP" },
                                    motd = motd.ifBlank { "Velocity Hosted Realm" },
                                    port = portText.toIntOrNull()?.coerceIn(1024, 65535) ?: 19132,
                                    maxPlayers = maxPlayersText.toIntOrNull()?.coerceIn(1, 100) ?: 10,
                                    gamemode = gamemode,
                                    difficulty = difficulty,
                                    pvpEnabled = pvp,
                                    allowCheats = cheats,
                                    activePackIdsCsv = selectedPackIds.joinToString(",")
                                )
                            )
                            editingServer = null
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save Server Configuration", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryCell(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

private fun formatDuration(seconds: Long): String {
    val m = seconds / 60
    val s = seconds % 60
    return String.format("%02d:%02d", m, s)
}
