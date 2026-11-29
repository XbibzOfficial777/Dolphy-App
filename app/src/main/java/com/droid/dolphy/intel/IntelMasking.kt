package com.droid.dolphy.intel

import java.util.Locale

/**
 * Pure masking helpers. These run before a session is serialized, so a shared report never carries
 * raw MAC addresses, IPv4 addresses, or device names unless the user explicitly disables masking.
 */

private val MAC_REGEX = Regex("(?i)\\b[0-9a-f]{2}([:-])[0-9a-f]{2}(\\1[0-9a-f]{2}){4}\\b")
private val IPV4_REGEX = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")

/** Keeps the OUI prefix and hides the device-specific suffix: `AA:BB:CC:DD:EE:FF` -> `AA:BB:CC:XX:XX:XX`. */
fun maskMacAddress(mac: String): String {
    val trimmed = mac.trim()
    if (trimmed.isEmpty()) return trimmed
    val separator = when {
        trimmed.contains(':') -> ":"
        trimmed.contains('-') -> "-"
        else -> ""
    }
    val parts = if (separator.isEmpty()) {
        trimmed.chunked(2)
    } else {
        trimmed.split(separator)
    }
    if (parts.size < 4) return "XX"
    val vendorPart = parts.take(3).joinToString(separator)
    val hidden = parts.drop(3).joinToString(separator) { "XX" }
    return "$vendorPart$separator$hidden"
}

/** Hides the host portion but keeps the subnet class useful for comparisons: `192.168.1.42` -> `192.168.1.xxx`. */
fun maskIpAddress(ip: String): String {
    val trimmed = ip.trim()
    val parts = trimmed.split('.')
    if (parts.size != 4) return trimmed
    return "${parts[0]}.${parts[1]}.${parts[2]}.xxx"
}

/** Keeps a short recognisable prefix so the user can still tell devices apart in their own report. */
fun maskDeviceName(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return trimmed
    val visible = trimmed.take(2)
    return "$visible***"
}

/**
 * Masks a device according to [policy]. The masked value is written to [IntelDevice.displayName] and
 * [IntelDevice.address]; the stable [IntelDevice.identity] is replaced with a hashed token so
 * de-duplication still works inside one export but cannot be reversed from the file alone.
 */
fun maskDevice(device: IntelDevice, policy: MaskingPolicy): IntelDevice {
    if (!policy.maskMac && !policy.maskIp && !policy.maskDeviceName) return device

    val maskedAddress = when {
        device.transport == IntelTransport.WifiLan && policy.maskIp -> maskIpAddress(device.address)
        device.transport != IntelTransport.WifiLan && policy.maskMac -> maskMacAddress(device.address)
        else -> device.address
    }
    val maskedName = if (policy.maskDeviceName) maskDeviceName(device.displayName) else device.displayName
    val maskedIdentity = if (maskedAddress != device.address || maskedName != device.displayName) {
        "masked-" + stableToken(device.identity)
    } else {
        device.identity
    }

    return device.copy(
        identity = maskedIdentity,
        displayName = maskedName,
        address = maskedAddress,
        notes = device.notes?.let(::maskFreeText),
    )
}

/** Applies MAC and IPv4 masking to arbitrary text such as notes or an evidence string. */
fun maskFreeText(text: String): String =
    text.replace(MAC_REGEX) { match -> maskMacAddress(match.value) }
        .replace(IPV4_REGEX) { match -> maskIpAddress(match.value) }

/** Deterministic, non-reversible token so masked identities stay stable across one export. */
fun stableToken(input: String): String {
    var hash = 0x811c9dc5u
    for (byte in input.toByteArray(Charsets.UTF_8)) {
        hash = hash xor byte.toUByte().toUInt()
        hash *= 0x01000193u
    }
    return hash.toString(16).padStart(8, '0').lowercase(Locale.ROOT)
}
