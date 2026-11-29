package com.droid.dolphy.intel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.droid.dolphy.R
import com.droid.dolphy.SectionTopBar
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Device Intelligence Hub: one screen for Bluetooth, BLE, Wi-Fi/LAN, and USB discoveries, with the
 * readiness checklist, module metadata, diagnosis centre, and research sessions behind tabs.
 */
@Composable
fun DeviceIntelHubScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val collectors = remember { IntelCollectors(context, scope) }
    val repository = remember { SessionRepository(context) }
    val readiness = remember { mutableStateOf(DeviceStateReader.readReadiness(context)) }

    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var sessionName by rememberSaveable { mutableStateOf("") }
    var sessionNote by rememberSaveable { mutableStateOf("") }
    var sessions by remember { mutableStateOf(repository.load()) }
    var includeLan by rememberSaveable { mutableStateOf(true) }
    var lastSaved by remember { mutableStateOf<String?>(null) }

    val devices by collectors.devices.collectAsState()
    val scanning by collectors.scanning.collectAsState()
    val status by collectors.status.collectAsState()
    val portsProbed by collectors.portsProbed.collectAsState()

    LaunchedEffect(Unit) { readiness.value = DeviceStateReader.readReadiness(context) }

    val deviceList = remember(devices) { devices.values.sortedWith(compareBy({ it.transport.ordinal }, { it.displayName })) }
    val diagnostics = remember(deviceList, readiness.value, portsProbed) {
        buildDiagnostics(readiness.value, deviceList, null, portsProbed)
    }
    val readinessChecklist = remember(readiness.value) { readinessRows(readiness.value) }

    Column(Modifier.fillMaxSize()) {
        SectionTopBar(
            title = stringResource(R.string.intel_hub_title),
            onBack = { navController.popBackStack() },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                HubIntroCard()
            }
            item {
                TabRow(selected = selectedTab, onSelect = { selectedTab = it })
            }
            when (selectedTab) {
                0 -> {
                    item { ScanControls(scanning, includeLan, onIncludeLan = { includeLan = it }) { collectors.startScan(includeLan) } }
                    item { StatusLine(status, scanning, onStop = { collectors.stop() }) }
                    if (deviceList.isEmpty()) {
                        item { EmptyState(stringResource(R.string.intel_hub_empty_title), stringResource(R.string.intel_hub_empty_body)) }
                    } else {
                        items(deviceList, key = { it.identity }) { device ->
                            DeviceCard(device = device, onForget = { collectors.removeDevice(device.identity) })
                        }
                    }
                    item {
                        Spacer(Modifier.height(8.dp))
                        SaveSessionCard(
                            sessionName = sessionName,
                            onNameChange = { sessionName = it },
                            note = sessionNote,
                            onNoteChange = { sessionNote = it },
                            enabled = deviceList.isNotEmpty(),
                            onSave = {
                                val session = ResearchSession(
                                    id = UUID.randomUUID().toString(),
                                    name = sessionName.ifBlank { defaultSessionName(sessions.size + 1) },
                                    createdAtEpochMs = System.currentTimeMillis(),
                                    note = sessionNote,
                                    devices = deviceList,
                                    diagnostics = diagnostics,
                                    modulesUsed = listOf(ModuleCatalog.deviceHub.id).let { ids ->
                                        if (includeLan) ids + ModuleCatalog.lanScan.id else ids
                                    },
                                )
                                sessions = repository.append(session)
                                lastSaved = session.name
                                sessionName = ""
                                sessionNote = ""
                            },
                        )
                        lastSaved?.let { name ->
                            Text(
                                text = stringResource(R.string.intel_session_saved, name),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }

                1 -> {
                    item { ReadinessCard(readinessChecklist) }
                    item { PermissionsHelpCard(readiness.value) }
                    items(ModuleCatalog.all, key = { it.id }) { metadata ->
                        ModuleCard(metadata, resolveModuleState(metadata, readiness.value))
                    }
                }

                2 -> {
                    items(diagnostics, key = { it.id }) { item -> DiagnosisCard(item) }
                    item { DisclaimerCard(stringResource(R.string.intel_diag_footer)) }
                }

                else -> {
                    item { SessionListCard(sessions, onDelete = { sessions = repository.delete(it) }) }
                    item { SessionExportCard(sessions) }
                    item { CompareCard(sessions) }
                }
            }
        }
    }
}

@Composable
private fun HubIntroCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.intel_hub_intro_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.intel_hub_intro_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OriginChip(EvidenceOrigin.Measured)
                OriginChip(EvidenceOrigin.Manual)
                OriginChip(EvidenceOrigin.Unverified)
            }
        }
    }
}

@Composable
private fun OriginChip(origin: EvidenceOrigin) {
    val label = when (origin) {
        EvidenceOrigin.Measured -> stringResource(R.string.intel_origin_measured)
        EvidenceOrigin.Manual -> stringResource(R.string.intel_origin_manual)
        EvidenceOrigin.Unverified -> stringResource(R.string.intel_origin_unverified)
    }
    val color = when (origin) {
        EvidenceOrigin.Measured -> MaterialTheme.colorScheme.primary
        EvidenceOrigin.Manual -> MaterialTheme.colorScheme.tertiary
        EvidenceOrigin.Unverified -> MaterialTheme.colorScheme.outline
    }
    AssistChip(
        onClick = {},
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        leadingIcon = { Icon(Icons.Default.Info, contentDescription = null, tint = color, modifier = Modifier.size(14.dp)) },
    )
}

@Composable
private fun TabRow(selected: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf(
        R.string.intel_tab_devices to 0,
        R.string.intel_tab_readiness to 1,
        R.string.intel_tab_diagnostics to 2,
        R.string.intel_tab_sessions to 3,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        tabs.forEach { (labelRes, index) ->
            FilterChip(
                selected = selected == index,
                onClick = { onSelect(index) },
                label = { Text(stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
private fun ScanControls(scanning: Boolean, includeLan: Boolean, onIncludeLan: (Boolean) -> Unit, onStart: () -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.intel_scan_lan_toggle),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Switch(checked = includeLan, onCheckedChange = onIncludeLan, enabled = !scanning)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onStart, enabled = !scanning) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (scanning) R.string.intel_scanning else R.string.intel_scan_start))
                }
                OutlinedButton(onClick = onStart, enabled = !scanning) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            Text(
                text = stringResource(R.string.intel_scan_limits),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusLine(status: ScanStatus, scanning: Boolean, onStop: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            val text = when (status) {
                ScanStatus.Idle -> stringResource(R.string.intel_status_idle)
                ScanStatus.Scanning -> stringResource(R.string.intel_status_scanning)
                ScanStatus.PermissionMissing -> stringResource(R.string.intel_status_permission)
                ScanStatus.NoLanHosts -> stringResource(R.string.intel_status_no_lan)
                is ScanStatus.Finished -> stringResource(R.string.intel_status_finished, status.deviceCount)
                is ScanStatus.Failed -> status.message
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (scanning) {
                TextButton(onClick = onStop) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.intel_stop))
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(device: IntelDevice, onForget: () -> Unit) {
    val icon: ImageVector = when (device.transport) {
        IntelTransport.Ble -> Icons.Default.Bluetooth
        IntelTransport.BluetoothClassic -> Icons.Default.Bluetooth
        IntelTransport.WifiLan -> Icons.Default.Lan
        IntelTransport.Usb -> Icons.Default.Usb
    }
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(device.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${transportLabel(device.transport)} · ${device.address}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                VerdictBadge(device.verdict)
            }
            if (device.services.isNotEmpty()) {
                Text(
                    text = device.services.take(6).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (device.connectionMethods.isNotEmpty()) {
                // Labels are resolved outside the lambda: a @Composable call is not allowed inside
                // joinToString's non-composable block.
                val methodLabels = device.connectionMethods.map { connectionMethodLabel(it) }
                Text(
                    text = stringResource(R.string.intel_connection_methods) + ": " +
                        methodLabels.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            device.rssi?.let { rssi ->
                Text(
                    text = stringResource(R.string.intel_rssi, rssi),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            device.notes?.let { notes ->
                Text(notes, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onForget) { Text(stringResource(R.string.intel_forget)) }
            }
        }
    }
}

@Composable
private fun VerdictBadge(verdict: CompatibilityVerdict) {
    val (label, color) = when (verdict) {
        CompatibilityVerdict.Supported -> stringResource(R.string.intel_verdict_supported) to MaterialTheme.colorScheme.primary
        CompatibilityVerdict.Limited -> stringResource(R.string.intel_verdict_limited) to MaterialTheme.colorScheme.tertiary
        CompatibilityVerdict.Unsupported -> stringResource(R.string.intel_verdict_unsupported) to MaterialTheme.colorScheme.error
        CompatibilityVerdict.Unknown -> stringResource(R.string.intel_verdict_unknown) to MaterialTheme.colorScheme.outline
    }
    Text(label, style = MaterialTheme.typography.labelSmall, color = color)
}

@Composable
private fun ReadinessCard(rows: List<DiagnosticItem>) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.intel_readiness_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            rows.forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = resultIcon(row.result),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = resultColor(row.result),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(row.title, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = row.evidence,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(resultLabel(row.result), style = MaterialTheme.typography.labelSmall, color = resultColor(row.result))
                }
            }
        }
    }
}

@Composable
private fun PermissionsHelpCard(readiness: DeviceReadiness) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.intel_permissions_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(
                    R.string.intel_permissions_body,
                    readiness.sdkInt,
                    readiness.scanPermissionGranted,
                    readiness.connectPermissionGranted,
                    readiness.wifiPermissionGranted,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.intel_permissions_hint),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ModuleCard(metadata: ModuleMetadata, state: ModuleRuntimeState) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(metadata.id, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (metadata.experimental) {
                    Text(
                        text = stringResource(R.string.intel_module_experimental),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                Text(
                    text = if (state.supported) stringResource(R.string.intel_module_ready) else stringResource(R.string.intel_module_blocked),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.supported) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(metadata.purpose, style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            InfoLine(stringResource(R.string.intel_module_requires), metadata.requirements.joinToString("; "))
            InfoLine(stringResource(R.string.intel_module_time), "${metadata.estimatedMinutes} min")
            InfoLine(stringResource(R.string.intel_module_battery), metadata.batteryImpact.name.lowercase())
            InfoLine(stringResource(R.string.intel_module_produces), metadata.produces.joinToString(", "))
            if (state.blockingReasons.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.intel_module_blockers) + ": " +
                        state.blockingReasons.joinToString(", ") { it.name },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun DiagnosisCard(item: DiagnosticItem) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(resultIcon(item.result), contentDescription = null, tint = resultColor(item.result), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(resultLabel(item.result), style = MaterialTheme.typography.labelSmall, color = resultColor(item.result))
            }
            InfoLine(stringResource(R.string.intel_diag_evidence), item.evidence)
            InfoLine(stringResource(R.string.intel_diag_limit), item.limitation)
            InfoLine(stringResource(R.string.intel_diag_next), item.recommendation)
            OriginChip(item.origin)
        }
    }
}

@Composable
private fun SaveSessionCard(
    sessionName: String,
    onNameChange: (String) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    enabled: Boolean,
    onSave: () -> Unit,
) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.intel_session_save_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
                value = sessionName,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.intel_session_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = note,
                onValueChange = onNoteChange,
                label = { Text(stringResource(R.string.intel_session_note)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = onSave, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.intel_session_save))
            }
        }
    }
}

@Composable
private fun SessionListCard(sessions: List<ResearchSession>, onDelete: (String) -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.intel_sessions_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (sessions.isEmpty()) {
                Text(
                    text = stringResource(R.string.intel_sessions_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                sessions.sortedByDescending { it.createdAtEpochMs }.forEach { session ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(session.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = sessionLabel(session),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onDelete(session.id) }) {
                            Text(stringResource(R.string.intel_session_delete))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionExportCard(sessions: List<ResearchSession>) {
    val context = LocalContext.current
    var maskMac by rememberSaveable { mutableStateOf(true) }
    var maskIp by rememberSaveable { mutableStateOf(true) }
    var maskName by rememberSaveable { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.intel_export_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.intel_export_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            MaskRow(stringResource(R.string.intel_mask_mac), maskMac) { maskMac = it }
            MaskRow(stringResource(R.string.intel_mask_ip), maskIp) { maskIp = it }
            MaskRow(stringResource(R.string.intel_mask_name), maskName) { maskName = it }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        val json = buildSessionExport(
                            sessions = sessions,
                            policy = MaskingPolicy(maskMac, maskIp, maskName),
                            exportedAtEpochMs = System.currentTimeMillis(),
                        )
                        shareJson(context, json, "dolphy-session-${System.currentTimeMillis()}.json")
                    }
                },
                enabled = sessions.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.intel_export_action))
            }
            Text(
                text = stringResource(R.string.intel_export_disclaimer),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MaskRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun CompareCard(sessions: List<ResearchSession>) {
    var baselineIndex by rememberSaveable { mutableStateOf(0) }
    var candidateIndex by rememberSaveable { mutableStateOf(0) }
    val sorted = remember(sessions) { sessions.sortedByDescending { it.createdAtEpochMs } }

    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.intel_compare_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (sorted.size < 2) {
                Text(
                    text = stringResource(R.string.intel_compare_need_two),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                return@Card
            }
            val baseline = sorted.getOrNull(baselineIndex.coerceIn(0, sorted.lastIndex)) ?: sorted.first()
            val candidate = sorted.getOrNull(candidateIndex.coerceIn(0, sorted.lastIndex)) ?: sorted.last()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SessionPicker(baseline.name, sorted.size, baselineIndex) { baselineIndex = it }
                SessionPicker(candidate.name, sorted.size, candidateIndex) { candidateIndex = it }
            }
            val diff = remember(baseline, candidate) { diffSessions(baseline, candidate) }
            AnimatedVisibility(visible = true) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!diff.comparable) {
                        Text(
                            text = diff.incomparableReason.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Text(stringResource(R.string.intel_compare_appeared, diff.appeared.size), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.intel_compare_disappeared, diff.disappeared.size), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.intel_compare_changed, diff.changed.size), style = MaterialTheme.typography.bodySmall)
                        Text(stringResource(R.string.intel_compare_unchanged, diff.unchangedCount), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionPicker(label: String, total: Int, index: Int, onChange: (Int) -> Unit) {
    OutlinedButton(onClick = { onChange((index + 1) % total) }) {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmptyState(title: String, body: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DisclaimerCard(text: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun resultIcon(result: DiagnosticResult): ImageVector = when (result) {
    DiagnosticResult.Pass -> Icons.Default.CheckCircle
    DiagnosticResult.Attention -> Icons.Default.Info
    DiagnosticResult.Fail -> Icons.Default.Warning
    DiagnosticResult.NotApplicable -> Icons.Default.Settings
    DiagnosticResult.NotTested -> Icons.Default.Info
}

@Composable
private fun resultColor(result: DiagnosticResult) = when (result) {
    DiagnosticResult.Pass -> MaterialTheme.colorScheme.primary
    DiagnosticResult.Attention -> MaterialTheme.colorScheme.tertiary
    DiagnosticResult.Fail -> MaterialTheme.colorScheme.error
    DiagnosticResult.NotApplicable, DiagnosticResult.NotTested -> MaterialTheme.colorScheme.outline
}

@Composable
private fun resultLabel(result: DiagnosticResult): String = when (result) {
    DiagnosticResult.Pass -> stringResource(R.string.intel_result_pass)
    DiagnosticResult.Attention -> stringResource(R.string.intel_result_attention)
    DiagnosticResult.Fail -> stringResource(R.string.intel_result_fail)
    DiagnosticResult.NotApplicable -> stringResource(R.string.intel_result_na)
    DiagnosticResult.NotTested -> stringResource(R.string.intel_result_not_tested)
}

@Composable
private fun transportLabel(transport: IntelTransport): String = when (transport) {
    IntelTransport.Ble -> stringResource(R.string.intel_transport_ble)
    IntelTransport.BluetoothClassic -> stringResource(R.string.intel_transport_classic)
    IntelTransport.WifiLan -> stringResource(R.string.intel_transport_lan)
    IntelTransport.Usb -> stringResource(R.string.intel_transport_usb)
}

@Composable
private fun connectionMethodLabel(method: ConnectionMethod): String = when (method) {
    ConnectionMethod.ClassicPairing -> stringResource(R.string.intel_method_classic)
    ConnectionMethod.BleGatt -> stringResource(R.string.intel_method_gatt)
    ConnectionMethod.WifiDirect -> stringResource(R.string.intel_method_wifidirect)
    ConnectionMethod.WifiInfrastructure -> stringResource(R.string.intel_method_wifi)
    ConnectionMethod.LanHttp -> stringResource(R.string.intel_method_lanhttp)
    ConnectionMethod.UsbHost -> stringResource(R.string.intel_method_usb)
    ConnectionMethod.IrRemote -> stringResource(R.string.intel_method_ir)
}

private fun defaultSessionName(index: Int): String = "Session $index"

internal fun shareJson(context: android.content.Context, json: String, fileName: String) {
    runCatching {
        val dir = java.io.File(context.cacheDir, "reports").apply { mkdirs() }
        val file = java.io.File(dir, fileName)
        file.writeText(json)
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            file,
        )
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(intent, "Dolphy JSON"))
    }
}
