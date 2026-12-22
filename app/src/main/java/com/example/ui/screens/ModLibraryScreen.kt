package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Launch
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ConvertedPackEntity
import com.example.engine.CompatibilityReport
import com.example.engine.FindingSeverity
import com.example.ui.components.CompatScoreBadge
import com.example.ui.components.VelocityGlassCard
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModLibraryScreen(
    packs: List<ConvertedPackEntity>,
    linkedBedrockTreeUri: String?,
    onLinkBedrockDirectory: (Uri) -> Unit,
    onInjectPack: (ConvertedPackEntity) -> Unit,
    onOpenInMinecraft: (ConvertedPackEntity) -> Unit,
    onDeletePack: (ConvertedPackEntity) -> Unit,
    onImportLocalUri: (Uri) -> Unit,
    onNavigateToBrowser: () -> Unit
) {
    val context = LocalContext.current
    var reportPack by remember { mutableStateOf<ConvertedPackEntity?>(null) }

    val directoryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            onLinkBedrockDirectory(uri)
        }
    }

    val localImportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportLocalUri) }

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
                        Text(".mcpack Mod Library", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "${packs.size} stored in internal app vault",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            localImportPicker.launch(
                                arrayOf("application/java-archive", "application/zip", "application/octet-stream", "*/*")
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("library_import_button")
                    ) {
                        Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import")
                    }
                }
            }

            // Bedrock Direct Injection Target Card
            item {
                val isLinked = !linkedBedrockTreeUri.isNullOrBlank()
                VelocityGlassCard(
                    highlightBorder = isLinked,
                    modifier = Modifier.fillMaxWidth()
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
                                    imageVector = Icons.Filled.FolderOpen,
                                    contentDescription = null,
                                    tint = if (isLinked) StatusEmerald else MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Bedrock Direct Injection Bridge",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            if (isLinked) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = StatusEmerald.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = "LINKED",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusEmerald,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = if (isLinked) {
                                "Minecraft storage linked. Tap 'Inject' on any pack to unpack RP/BP folders directly into resource_packs & behavior_packs."
                            } else {
                                "Link your Minecraft Bedrock com.mojang folder (or games/com.mojang/resource_packs) for direct file injection, or use 'Open in MC' for one-tap native .mcpack import."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        FilledTonalButton(
                            onClick = { directoryPicker.launch(null) },
                            modifier = Modifier.testTag("link_com_mojang_button")
                        ) {
                            Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (isLinked) "Change com.mojang Directory" else "Link com.mojang Folder")
                        }
                    }
                }
            }

            // Empty State or Pack Cards
            if (packs.isEmpty()) {
                item {
                    VelocityGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Inventory2,
                                contentDescription = "Empty library",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "No Converted .mcpack Bundles Yet",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "Download mods from Modrinth/CurseForge or import a local .jar/.zip. Velocity automatically converts and archives them here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = onNavigateToBrowser) {
                                Text("Open Mod Browser")
                            }
                        }
                    }
                }
            } else {
                items(packs, key = { it.id }) { pack ->
                    VelocityGlassCard(
                        highlightBorder = pack.isInjected,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_pack_card_${pack.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = pack.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${pack.sourceType} • ${pack.packType} • ${formatBytes(pack.sizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                CompatScoreBadge(score = pack.compatibilityScore)
                            }

                            // Asset conversion summary pills
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MiniStatPill("${pack.translatedTexturesCount} Tex")
                                MiniStatPill("${pack.translatedModelsCount} 3D Geo")
                                MiniStatPill("${pack.translatedRecipesCount} Recipes")
                                if (pack.isInjected) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = StatusEmerald.copy(alpha = 0.16f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Filled.CheckCircle,
                                                contentDescription = "Injected",
                                                tint = StatusEmerald,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                "INJECTED",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StatusEmerald
                                            )
                                        }
                                    }
                                }
                            }

                            // Action Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { onInjectPack(pack) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("inject_pack_button_${pack.id}"),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Filled.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Inject", maxLines = 1)
                                }

                                FilledTonalButton(
                                    onClick = { onOpenInMinecraft(pack) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("open_mc_pack_button_${pack.id}"),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Filled.Launch, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open MC", maxLines = 1)
                                }

                                IconButton(
                                    onClick = { reportPack = pack },
                                    modifier = Modifier.testTag("report_pack_button_${pack.id}")
                                ) {
                                    Icon(
                                        Icons.Filled.Assessment,
                                        contentDescription = "View compatibility report",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }

                                IconButton(
                                    onClick = { onDeletePack(pack) },
                                    modifier = Modifier.testTag("delete_pack_button_${pack.id}")
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete pack",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    // Compatibility Report Bottom Sheet
    reportPack?.let { pack ->
        val report = remember(pack.id) { CompatibilityReport.fromJson(pack.compatibilityReportJson) }
        ModalBottomSheet(
            onDismissRequest = { reportPack = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Compatibility Report", style = MaterialTheme.typography.headlineSmall)
                    CompatScoreBadge(score = pack.compatibilityScore)
                }

                if (report != null) {
                    Text(
                        text = "${report.modName} (${report.modLoader} • v${report.version})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = report.summaryNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (report.vehiclesGenerated > 0 || report.interactiveBlocksGenerated > 0 || report.scriptsGenerated > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (report.vehiclesGenerated > 0) {
                                MiniStatPill("${report.vehiclesGenerated} Driveable")
                            }
                            if (report.interactiveBlocksGenerated > 0) {
                                MiniStatPill("${report.interactiveBlocksGenerated} Blocks")
                            }
                            if (report.animationsGenerated > 0) {
                                MiniStatPill("${report.animationsGenerated} Anims")
                            }
                            if (report.scriptsGenerated > 0) {
                                MiniStatPill("Script API")
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(report.findings) { finding ->
                            val color = when (finding.severity) {
                                FindingSeverity.CONVERTED -> StatusEmerald
                                FindingSeverity.WARNING -> StatusAmber
                                FindingSeverity.UNSUPPORTED -> StatusCrimson
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = if (finding.severity == FindingSeverity.CONVERTED)
                                            Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                        contentDescription = finding.category,
                                        tint = color,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "${finding.category}: ${finding.title}",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = finding.detail,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        onOpenInMinecraft(pack)
                        reportPack = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("One-Tap Install in Minecraft Bedrock")
                }
            }
        }
    }
}

@Composable
private fun MiniStatPill(label: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_048_576 -> String.format("%.1f MB", bytes / 1_048_576f)
    bytes >= 1024 -> String.format("%.1f KB", bytes / 1024f)
    else -> "$bytes B"
}
