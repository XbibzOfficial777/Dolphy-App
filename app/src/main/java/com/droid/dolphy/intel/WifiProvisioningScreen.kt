package com.droid.dolphy.intel

import android.os.Build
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.droid.dolphy.R
import com.droid.dolphy.SectionTopBar

/**
 * Official Wi-Fi provisioning.
 *
 * The user supplies their own SSID and passphrase (typed or scanned from their router label) and
 * Android performs the connection through [WifiNetworkSuggestion]. There is no PIN guessing here and
 * no wordlist: the screen only ever sends credentials a human already knows.
 */
@Composable
fun WifiProvisioningScreen(navController: NavController) {
    val context = LocalContext.current
    val manager = remember { WifiProvisioningManager(context) }
    val state by manager.state.collectAsState()

    var ssid by rememberSaveable { mutableStateOf("") }
    var passphrase by rememberSaveable { mutableStateOf("") }
    var security by rememberSaveable { mutableStateOf(WifiSecurityMode.Wpa2) }
    var qrPayload by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf<WifiSuggestionResult?>(null) }

    DisposableEffect(Unit) {
        manager.start()
        onDispose { manager.stop() }
    }

    Column(Modifier.fillMaxSize()) {
        SectionTopBar(
            title = stringResource(R.string.wifi_provisioning_title),
            onBack = { navController.popBackStack() },
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.wifi_provisioning_intro_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.wifi_provisioning_intro_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                item {
                    Card(shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.wifi_provisioning_unsupported_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.wifi_provisioning_unsupported_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                return@LazyColumn
            }

            item {
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = ssid,
                            onValueChange = { ssid = it },
                            label = { Text(stringResource(R.string.wifi_provisioning_ssid)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            label = { Text(stringResource(R.string.wifi_provisioning_passphrase)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecurityChip(
                                label = stringResource(R.string.wifi_provisioning_wpa2),
                                selected = security == WifiSecurityMode.Wpa2,
                            ) { security = WifiSecurityMode.Wpa2 }
                            SecurityChip(
                                label = stringResource(R.string.wifi_provisioning_wpa3),
                                selected = security == WifiSecurityMode.Wpa3,
                            ) { security = WifiSecurityMode.Wpa3 }
                        }
                        Text(
                            text = stringResource(R.string.wifi_provisioning_privacy),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                val validated = validateSuggestion(ssid.trim(), passphrase, security)
                                result = validated
                                if (validated is WifiSuggestionResult.Ready) {
                                    manager.submit(validated.request)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.wifi_provisioning_action))
                        }
                    }
                }
            }

            item {
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.wifi_provisioning_qr_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.wifi_provisioning_qr_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = qrPayload,
                            onValueChange = { qrPayload = it },
                            label = { Text(stringResource(R.string.wifi_provisioning_qr_field)) },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            onClick = {
                                val parsed = parseWifiQrPayload(qrPayload)
                                result = parsed
                                if (parsed is WifiSuggestionResult.Ready) {
                                    ssid = parsed.request.ssid
                                    security = parsed.request.security
                                    manager.submit(parsed.request)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.wifi_provisioning_qr_action))
                        }
                    }
                }
            }

            item {
                ResultCard(result, state)
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.wifi_provisioning_wps_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.wifi_provisioning_wps_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { manager.clearSuggestions() },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.wifi_provisioning_clear))
                }
            }
        }
    }
}

@Composable
private fun SecurityChip(label: String, selected: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun ResultCard(result: WifiSuggestionResult?, state: ProvisioningState) {
    val message = when {
        state is ProvisioningState.Failed -> state.message
        state is ProvisioningState.Connected -> state.detail
        state is ProvisioningState.Suggested -> stringResource(R.string.wifi_provisioning_suggested, state.ssid)
        result is WifiSuggestionResult.Rejected -> rejectionMessage(result.reason)
        else -> stringResource(R.string.wifi_provisioning_idle)
    }
    val icon = when {
        state is ProvisioningState.Failed || result is WifiSuggestionResult.Rejected -> Icons.Default.Warning
        state is ProvisioningState.Connected -> Icons.Default.CheckCircle
        else -> Icons.Default.Info
    }
    val tint = when {
        state is ProvisioningState.Failed || result is WifiSuggestionResult.Rejected -> MaterialTheme.colorScheme.error
        state is ProvisioningState.Connected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = tint)
        }
    }
}

@Composable
private fun rejectionMessage(reason: WifiSuggestionRejection): String = when (reason) {
    WifiSuggestionRejection.EmptySsid -> stringResource(R.string.wifi_provisioning_reject_ssid)
    WifiSuggestionRejection.SsidTooLong -> stringResource(R.string.wifi_provisioning_reject_ssid_long)
    WifiSuggestionRejection.PassphraseTooShort -> stringResource(R.string.wifi_provisioning_reject_short)
    WifiSuggestionRejection.PassphraseTooLong -> stringResource(R.string.wifi_provisioning_reject_long)
    WifiSuggestionRejection.InvalidHexPassphrase -> stringResource(R.string.wifi_provisioning_reject_hex)
    WifiSuggestionRejection.OpenNetworkNotSuggested -> stringResource(R.string.wifi_provisioning_reject_open)
    WifiSuggestionRejection.NonPrintableCharacters -> stringResource(R.string.wifi_provisioning_reject_charset)
}
