package com.droid.dolphy.intel

import java.util.Locale

/**
 * Metadata contract for every measurable module. The hub renders these cards so a user can see the
 * purpose, requirements, expected duration, battery cost, experimental status, and output of a
 * module before running it.
 */

object ModuleCatalog {
    val deviceHub = ModuleMetadata(
        id = "device_hub",
        purpose = "Aggregate Bluetooth, BLE, LAN, and USB discoveries into one screen",
        requirements = listOf("Nearby devices permission", "Bluetooth for radio discovery"),
        estimatedMinutes = 1,
        batteryImpact = BatteryImpact.Low,
        experimental = false,
        produces = listOf("Device list", "Transport per device", "Compatibility verdict"),
    )

    val lanScan = ModuleMetadata(
        id = "lan_scan",
        purpose = "Enumerate hosts on the joined Wi-Fi network and probe known service ports",
        requirements = listOf("Joined Wi-Fi network", "Nearby Wi-Fi permission (Android 13+)"),
        estimatedMinutes = 2,
        batteryImpact = BatteryImpact.Medium,
        experimental = false,
        produces = listOf("Host list", "Open TCP ports", "Detected device type"),
    )

    val bleProfile = ModuleMetadata(
        id = "ble_profile",
        purpose = "Discover GATT services on a selected BLE peer",
        requirements = listOf("Bluetooth enabled", "Phone within radio range"),
        estimatedMinutes = 1,
        batteryImpact = BatteryImpact.Medium,
        experimental = false,
        produces = listOf("Service UUIDs", "Characteristic properties"),
    )

    val usbMetadata = ModuleMetadata(
        id = "usb_metadata",
        purpose = "Read descriptors of attached USB OTG devices without opening them",
        requirements = listOf("USB host support", "OTG adapter"),
        estimatedMinutes = 1,
        batteryImpact = BatteryImpact.Low,
        experimental = false,
        produces = listOf("VID/PID", "Device class", "HID interface count"),
    )

    val wpsAudit = ModuleMetadata(
        id = "wps_audit",
        purpose = "Evaluate router hardening answers copied from the administration page",
        requirements = listOf("Access to the router admin page", "Manual answers"),
        estimatedMinutes = 3,
        batteryImpact = BatteryImpact.Low,
        experimental = false,
        produces = listOf("Findings", "Recommended hardening steps"),
    )

    val lockoutNotes = ModuleMetadata(
        id = "lockout_notes",
        purpose = "Record Android lockout observations and link official recovery guidance",
        requirements = listOf("Manual observation"),
        estimatedMinutes = 2,
        batteryImpact = BatteryImpact.Low,
        experimental = false,
        produces = listOf("Manual note", "Official guidance link"),
    )

    val sessionExport = ModuleMetadata(
        id = "session_export",
        purpose = "Compare research sessions and export masked JSON",
        requirements = listOf("At least one saved session"),
        estimatedMinutes = 1,
        batteryImpact = BatteryImpact.Low,
        experimental = false,
        produces = listOf("JSON report", "Session diff"),
    )

    val wifiProvisioning = ModuleMetadata(
        id = "wifi_provisioning",
        purpose = "Suggest your own Wi-Fi network so Android can connect to it",
        requirements = listOf("Android 10+", "SSID and passphrase or Wi-Fi QR", "Nearby Wi-Fi permission"),
        estimatedMinutes = 1,
        batteryImpact = BatteryImpact.Low,
        experimental = false,
        produces = listOf("System network suggestion", "Connection status"),
    )

    val all: List<ModuleMetadata> = listOf(
        deviceHub,
        lanScan,
        bleProfile,
        usbMetadata,
        wpsAudit,
        lockoutNotes,
        sessionExport,
        wifiProvisioning,
    )
}

/** Resolves whether a module can run now, and why not when it cannot. */
fun resolveModuleState(metadata: ModuleMetadata, readiness: DeviceReadiness): ModuleRuntimeState {
    val blockers = mutableListOf<ModuleBlocker>()

    when (metadata.id) {
        "device_hub" -> {
            if (!readiness.btSupported) blockers += ModuleBlocker.BluetoothUnsupported
            if (readiness.btSupported && !readiness.scanPermissionGranted) blockers += ModuleBlocker.BluetoothPermission
            if (!readiness.wifiPermissionGranted) blockers += ModuleBlocker.WifiPermission
        }
        "lan_scan" -> {
            if (!readiness.wifiPermissionGranted) blockers += ModuleBlocker.WifiPermission
        }
        "ble_profile" -> {
            if (!readiness.btSupported) blockers += ModuleBlocker.BluetoothUnsupported
            else if (!readiness.btEnabled) blockers += ModuleBlocker.BluetoothDisabled
            if (readiness.btSupported && !readiness.connectPermissionGranted) blockers += ModuleBlocker.BluetoothPermission
        }
        "usb_metadata" -> if (!readiness.usbHostSupported) blockers += ModuleBlocker.UsbHostUnsupported
        "wps_audit", "lockout_notes", "session_export" -> Unit
        "wifi_provisioning" -> {
            if (readiness.sdkInt < 29) blockers += ModuleBlocker.OsTooOld
            if (!readiness.wifiPermissionGranted) blockers += ModuleBlocker.WifiPermission
        }
    }

    return ModuleRuntimeState(metadata = metadata, supported = blockers.isEmpty(), blockingReasons = blockers)
}

/** Chinese-remainder style: pairs of digits that repeat, or trivial counters that real WPS PINs avoid. */
private val WEAK_PIN_PATTERNS = listOf(
    Regex("^(\\d)\\1{7}$"),
    Regex("^(\\d{2})\\1{3}$"),
    Regex("^(\\d{4})\\1$"),
)

/**
 * Sanity checks a WPS PIN must pass before it is accepted as *format-valid*. This validates the
 * checksum defined by the WPS specification; it never tests a PIN against a router.
 */
fun isFormatValidWpsPin(pin: String): Boolean {
    if (pin.length != 8 || pin.any { !it.isDigit() }) return false
    if (WEAK_PIN_PATTERNS.any { it.matches(pin) }) return false
    return wpsChecksumValid(pin)
}

/** The WPS PIN check digit: three iterations of the alternating 3/1 weighting over the first seven digits. */
fun wpsChecksumValid(pin: String): Boolean {
    if (pin.length != 8 || pin.any { !it.isDigit() }) return false
    val accumulator = pin.take(7).foldIndexed(0) { index, acc, char ->
        val digit = char.digitToInt()
        val weighted = if (index % 2 == 0) digit * 3 else digit
        acc + weighted
    }
    val checkDigit = (10 - (accumulator % 10)) % 10
    return checkDigit == pin[7].digitToInt()
}

/** Formats a manually entered PIN for display only; it is never attempted against a device. */
fun describeWpsPinEntry(pin: String): String {
    val trimmed = pin.trim()
    return when {
        trimmed.isEmpty() -> "EMPTY"
        trimmed.length != 8 -> "INCOMPLETE"
        !isFormatValidWpsPin(trimmed) -> "FORMAT_INVALID"
        else -> "FORMAT_VALID"
    }.lowercase(Locale.ROOT)
}

/** What the hub may do with a manually entered PIN. Kept explicit so no code path can imply guessing. */
object ManualPinPolicy {
    const val allowsAutomatedAttempts: Boolean = false
    const val allowsWordlistIteration: Boolean = false
    const val allowsAssociation: Boolean = false
    const val purpose: String = "validate the format of a PIN printed on your own router label"
}
