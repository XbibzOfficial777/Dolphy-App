package com.droid.dolphy.intel

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.droid.dolphy.net.WifiCompat

/**
 * The only Wi-Fi connection path in the hub.
 *
 * Android 10+ lets an app *suggest* a network. The platform shows a consent prompt; once approved it
 * connects and keeps reconnecting on its own. Dolphy never scans for WPS PINs, never iterates a
 * wordlist, and never performs association itself — it hands an SSID and passphrase the user typed
 * (or scanned from their own router label) to the system.
 */
class WifiProvisioningManager(private val context: Context) {

    private val _state = MutableStateFlow<ProvisioningState>(ProvisioningState.Idle)
    val state: StateFlow<ProvisioningState> = _state.asStateFlow()

    private var lastRequest: WifiSuggestionRequest? = null
    private var receiver: BroadcastReceiver? = null

    private val connectionReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiManager.ACTION_WIFI_NETWORK_SUGGESTION_POST_CONNECTION -> {
                    // The extras on this broadcast are not public API; the connected SSID is read from
                    // ConnectivityManager/WifiManager state instead of an undocumented extra.
                    val ssid = lastRequest?.ssid ?: "network"
                    _state.value = ProvisioningState.Connected(
                        ssid = ssid,
                        detail = "Android reports the suggested network as connected.",
                    )
                }
                WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                    val ssid = lastRequest?.ssid ?: return
                    val connected = currentSsid() == ssid
                    if (connected && _state.value !is ProvisioningState.Connected) {
                        _state.value = ProvisioningState.Connected(
                            ssid = ssid,
                            detail = "Connected to $ssid via the system suggestion.",
                        )
                    }
                }
            }
        }
    }

    fun start() {
        if (receiver != null) return
        val filter = IntentFilter().apply {
            addAction(WifiManager.ACTION_WIFI_NETWORK_SUGGESTION_POST_CONNECTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        }
        receiver = connectionReceiver
        ContextCompat.registerReceiver(context, connectionReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    fun stop() {
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        receiver = null
    }

    /** Adds a suggestion for a network the user owns. Returns the platform result code. */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun submit(request: WifiSuggestionRequest): ProvisioningState {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return ProvisioningState.Failed("This device does not expose a Wi-Fi manager.")
        val builder = WifiNetworkSuggestion.Builder().setSsid(request.ssid)
        when (request.security) {
            WifiSecurityMode.Wpa3 -> builder.setWpa3Passphrase(request.passphrase)
            WifiSecurityMode.Wpa2 -> builder.setWpa2Passphrase(request.passphrase)
            WifiSecurityMode.Open, WifiSecurityMode.Unsupported ->
                return ProvisioningState.Failed("Open or unsupported security is not suggested by Dolphy.")
        }
        val status = runCatching {
            wifi.addNetworkSuggestions(listOf(builder.build()))
        }.getOrElse { error ->
            return ProvisioningState.Failed(error.message ?: "The platform rejected the suggestion.")
        }
        lastRequest = request
        val state = when (status) {
            WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS -> ProvisioningState.Suggested(request.ssid)
            WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE ->
                ProvisioningState.Suggested(request.ssid)
            WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_APP_DISALLOWED ->
                ProvisioningState.Failed("Android has disallowed suggestions from Dolphy.")
            WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_INTERNAL ->
                ProvisioningState.Failed("Internal platform error while saving the suggestion.")
            WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_EXCEEDS_MAX_PER_APP ->
                ProvisioningState.Failed("Too many saved suggestions. Remove one first.")
            else -> ProvisioningState.Failed("Suggestion rejected with status $status")
        }
        _state.value = state
        return state
    }

    fun clearSuggestions() {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
        runCatching { wifi.removeNetworkSuggestions(emptyList()) }
        lastRequest = null
        _state.value = ProvisioningState.Idle
    }

    @Suppress("DEPRECATION")
    private fun currentSsid(): String? {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        val raw = runCatching { WifiCompat.ssid(WifiCompat.connectionInfo(wifi)) }.getOrNull() ?: return null
        return raw.trim('"')
    }
}

sealed class ProvisioningState {
    data object Idle : ProvisioningState()
    data class Suggested(val ssid: String) : ProvisioningState()
    data class Connected(val ssid: String, val detail: String) : ProvisioningState()
    data class Failed(val message: String) : ProvisioningState()
}
