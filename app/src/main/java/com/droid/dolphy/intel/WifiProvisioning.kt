package com.droid.dolphy.intel

import java.util.Locale

/**
 * Pure helpers for the official Android Wi-Fi provisioning path.
 *
 * Dolphy never guesses a WPS PIN and never attempts association with credentials it generated. It
 * only prepares a [WifiNetworkSuggestion] from a passphrase the user types or scans from their own
 * Wi-Fi QR code; the platform shows a consent prompt and performs the connection itself.
 */

enum class WifiSecurityMode {
    Wpa3,
    Wpa2,
    Open,
    Unsupported,
}

data class WifiSuggestionRequest(
    val ssid: String,
    val passphrase: String,
    val security: WifiSecurityMode,
)

sealed class WifiSuggestionResult {
    data class Ready(val request: WifiSuggestionRequest) : WifiSuggestionResult()
    data class Rejected(val reason: WifiSuggestionRejection) : WifiSuggestionResult()
}

enum class WifiSuggestionRejection {
    EmptySsid,
    SsidTooLong,
    PassphraseTooShort,
    PassphraseTooLong,
    InvalidHexPassphrase,
    OpenNetworkNotSuggested,
    NonPrintableCharacters,
}

/** SSID limit is 32 bytes on the wire; passphrases are 8..63 ASCII characters or 64 hex digits. */
fun validateSuggestion(ssid: String, passphrase: String, security: WifiSecurityMode): WifiSuggestionResult {
    if (ssid.isEmpty()) return WifiSuggestionResult.Rejected(WifiSuggestionRejection.EmptySsid)
    if (ssid.toByteArray(Charsets.UTF_8).size > 32) {
        return WifiSuggestionResult.Rejected(WifiSuggestionRejection.SsidTooLong)
    }
    if (ssid.any { it.code < 0x20 || it.code == 0x7f }) {
        return WifiSuggestionResult.Rejected(WifiSuggestionRejection.NonPrintableCharacters)
    }
    if (security == WifiSecurityMode.Open) {
        return WifiSuggestionResult.Rejected(WifiSuggestionRejection.OpenNetworkNotSuggested)
    }
    if (security == WifiSecurityMode.Unsupported) {
        return WifiSuggestionResult.Rejected(WifiSuggestionRejection.OpenNetworkNotSuggested)
    }

    val isHex64 = passphrase.length == 64 && passphrase.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
    if (isHex64) {
        return WifiSuggestionResult.Ready(WifiSuggestionRequest(ssid, passphrase, security))
    }
    if (passphrase.length !in 8..63) {
        return WifiSuggestionResult.Rejected(
            if (passphrase.length < 8) {
                WifiSuggestionRejection.PassphraseTooShort
            } else {
                WifiSuggestionRejection.PassphraseTooLong
            },
        )
    }
    if (passphrase.any { it.code < 0x20 || it.code > 0x7e }) {
        return WifiSuggestionResult.Rejected(WifiSuggestionRejection.NonPrintableCharacters)
    }
    return WifiSuggestionResult.Ready(WifiSuggestionRequest(ssid, passphrase, security))
}

/** Parses a Wi-Fi QR payload (`WIFI:T:WPA;S:ssid;P:pass;;`) produced by the router or its label. */
fun parseWifiQrPayload(payload: String): WifiSuggestionResult {
    val trimmed = payload.trim()
    if (!trimmed.startsWith("WIFI:", ignoreCase = true)) {
        return WifiSuggestionResult.Rejected(WifiSuggestionRejection.EmptySsid)
    }
    val body = trimmed.substringAfter(':')
    val fields = splitUnescaped(body)
    var ssid = ""
    var password = ""
    var security = WifiSecurityMode.Wpa2

    for (field in fields) {
        if (field.isEmpty()) continue
        val key = field.substringBefore(':', "")
        val value = field.substringAfter(':', "").unescapeWifiField()
        when (key.uppercase(Locale.ROOT)) {
            "S" -> ssid = value
            "P" -> password = value
            "T" -> security = when (value.uppercase(Locale.ROOT)) {
                "WPA3", "SAE" -> WifiSecurityMode.Wpa3
                "WPA", "WPA2" -> WifiSecurityMode.Wpa2
                "NOPASS" -> WifiSecurityMode.Open
                else -> WifiSecurityMode.Unsupported
            }
            else -> Unit
        }
    }
    return validateSuggestion(ssid, password, security)
}

/**
 * Splits a Wi-Fi QR body on `;` while honouring backslash escapes, so a passphrase containing a
 * semicolon (`P:p\;ass1234`) survives parsing instead of being truncated.
 */
internal fun splitUnescaped(body: String): List<String> {
    val fields = mutableListOf<String>()
    val current = StringBuilder()
    var escaped = false
    for (char in body) {
        when {
            escaped -> {
                current.append('\\').append(char)
                escaped = false
            }
            char == '\\' -> escaped = true
            char == ';' -> {
                fields += current.toString()
                current.clear()
            }
            else -> current.append(char)
        }
    }
    if (current.isNotEmpty()) fields += current.toString()
    return fields
}

private fun String.unescapeWifiField(): String = buildString {
    var escaped = false
    for (char in this@unescapeWifiField) {
        when {
            escaped -> {
                append(char)
                escaped = false
            }
            char == '\\' -> escaped = true
            else -> append(char)
        }
    }
}

/** Explains a platform connection failure code in terms the user can act on. */
fun explainWifiFailure(reason: String?): String = when (reason?.uppercase(Locale.ROOT)) {
    null, "" -> "Android did not report a reason; the suggestion may still be pending consent."
    "NETWORK_NOT_FOUND", "3" -> "The access point was not seen. Confirm the SSID and that the router is broadcasting."
    "AUTHENTICATION_FAILURE", "1" -> "The passphrase was rejected by the access point. Re-check it on the router label."
    "ASSOCIATION_REJECTION", "2" -> "The access point refused association, often due to MAC filtering or a full client table."
    "DHCP_FAILURE", "4" -> "Associated but no IP was assigned. Check the router DHCP pool."
    "TIMEOUT", "5" -> "The connection timed out; the signal may be too weak at this location."
    else -> "Android reported: $reason"
}
