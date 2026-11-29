package com.droid.dolphy.intel

import com.droid.dolphy.AuditAnswer
import com.droid.dolphy.WpsAuditAnswers
import com.droid.dolphy.evaluateWpsAudit

/**
 * Pure verdict and diagnostic logic for the hub. Hardware readers only collect facts; every
 * decision about what those facts mean is made here so it can be unit tested on the JVM.
 */

/** Capabilities the current Android device and session can offer. */
data class PlatformCapabilities(
    val bluetoothSupported: Boolean,
    val bluetoothEnabled: Boolean,
    val bluetoothScanAllowed: Boolean,
    val bluetoothConnectAllowed: Boolean,
    val wifiAllowed: Boolean,
    val wifiDirectSupported: Boolean,
    val usbHostSupported: Boolean,
    val nfcSupported: Boolean,
    val irSupported: Boolean,
    val sdkInt: Int,
)

/** Facts measured about one peer. Unknown flags stay `null` instead of defaulting to `false`. */
data class PeerFacts(
    val transport: IntelTransport,
    val hasConnectableService: Boolean? = null,
    val reachableHttpPorts: List<Int> = emptyList(),
    val probedPortCount: Int = 0,
    val usbClass: Int? = null,
    val usbPermissionGranted: Boolean? = null,
)

data class VerdictOutcome(
    val verdict: CompatibilityVerdict,
    val reasons: List<VerdictReason>,
)

private val HTTP_LIKE_PORTS = setOf(80, 443, 8008, 8009, 8080, 8443, 9100, 554, 5000, 8089)

/**
 * Decides how usable a discovered device is, only from evidence that was actually collected.
 * A device whose transport the platform blocks is reported as [CompatibilityVerdict.Unsupported]
 * even when the peer advertises it.
 */
fun evaluateCompatibility(facts: PeerFacts, platform: PlatformCapabilities): VerdictOutcome {
    val reasons = mutableListOf<VerdictReason>()
    var verdict = CompatibilityVerdict.Unknown

    when (facts.transport) {
        IntelTransport.Ble -> {
            verdict = when {
                !platform.bluetoothSupported -> {
                    reasons += VerdictReason.BluetoothPermissionMissing
                    CompatibilityVerdict.Unsupported
                }
                !platform.bluetoothEnabled -> {
                    reasons += VerdictReason.BluetoothOff
                    CompatibilityVerdict.Limited
                }
                !platform.bluetoothConnectAllowed -> {
                    reasons += VerdictReason.BluetoothPermissionMissing
                    CompatibilityVerdict.Limited
                }
                facts.hasConnectableService == true -> {
                    reasons += VerdictReason.BleGattAvailable
                    CompatibilityVerdict.Supported
                }
                facts.hasConnectableService == false -> {
                    reasons += VerdictReason.EvidenceIncomplete
                    CompatibilityVerdict.Limited
                }
                else -> {
                    reasons += VerdictReason.EvidenceIncomplete
                    CompatibilityVerdict.Unknown
                }
            }
        }

        IntelTransport.BluetoothClassic -> {
            verdict = when {
                !platform.bluetoothSupported -> {
                    reasons += VerdictReason.BluetoothPermissionMissing
                    CompatibilityVerdict.Unsupported
                }
                !platform.bluetoothEnabled -> {
                    reasons += VerdictReason.BluetoothOff
                    CompatibilityVerdict.Limited
                }
                !platform.bluetoothConnectAllowed -> {
                    reasons += VerdictReason.BluetoothPermissionMissing
                    CompatibilityVerdict.Limited
                }
                else -> {
                    reasons += VerdictReason.ClassicPairingAvailable
                    CompatibilityVerdict.Supported
                }
            }
        }

        IntelTransport.WifiLan -> {
            verdict = when {
                !platform.wifiAllowed -> {
                    reasons += VerdictReason.WifiPermissionMissing
                    CompatibilityVerdict.Limited
                }
                facts.reachableHttpPorts.any { it in HTTP_LIKE_PORTS } -> {
                    reasons += VerdictReason.LanHttpReachable
                    if (facts.probedPortCount > 0) reasons += VerdictReason.LanPortsProbed
                    CompatibilityVerdict.Supported
                }
                facts.probedPortCount > 0 -> {
                    reasons += VerdictReason.LanPortsProbed
                    CompatibilityVerdict.Limited
                }
                else -> {
                    reasons += VerdictReason.EvidenceIncomplete
                    CompatibilityVerdict.Unknown
                }
            }
        }

        IntelTransport.Usb -> {
            verdict = when {
                !platform.usbHostSupported -> {
                    reasons += VerdictReason.UsbHostMissing
                    CompatibilityVerdict.Unsupported
                }
                facts.usbPermissionGranted == true -> {
                    reasons += VerdictReason.UsbHostPresent
                    reasons += VerdictReason.UsbPermissionGranted
                    CompatibilityVerdict.Supported
                }
                facts.usbPermissionGranted == false -> {
                    reasons += VerdictReason.UsbHostPresent
                    reasons += VerdictReason.UsbPermissionMissing
                    CompatibilityVerdict.Limited
                }
                else -> {
                    reasons += VerdictReason.UsbHostPresent
                    CompatibilityVerdict.Unknown
                }
            }
        }
    }

    return VerdictOutcome(verdict, reasons.distinct())
}

/** Human-readable connection methods the app can actually offer for a device. */
fun availableConnectionMethods(facts: PeerFacts, platform: PlatformCapabilities): List<ConnectionMethod> {
    val methods = mutableListOf<ConnectionMethod>()
    when (facts.transport) {
        IntelTransport.Ble -> if (platform.bluetoothEnabled) methods += ConnectionMethod.BleGatt
        IntelTransport.BluetoothClassic -> if (platform.bluetoothEnabled) methods += ConnectionMethod.ClassicPairing
        IntelTransport.WifiLan -> {
            methods += ConnectionMethod.WifiInfrastructure
            if (facts.reachableHttpPorts.isNotEmpty()) methods += ConnectionMethod.LanHttp
            if (platform.wifiDirectSupported) methods += ConnectionMethod.WifiDirect
        }
        IntelTransport.Usb -> if (platform.usbHostSupported && facts.usbPermissionGranted == true) {
            methods += ConnectionMethod.UsbHost
        }
    }
    if (platform.irSupported) methods += ConnectionMethod.IrRemote
    return methods.distinct()
}

/**
 * Builds the actionable diagnosis list. Each entry carries the evidence, the tool limitation, and a
 * concrete next step, so a result is never a bare "safe / not safe" badge.
 */
fun buildDiagnostics(
    readiness: DeviceReadiness,
    devices: List<IntelDevice>,
    wpsAnswers: WpsAuditAnswers? = null,
    probedPorts: Boolean = false,
): List<DiagnosticItem> {
    val items = mutableListOf<DiagnosticItem>()

    items += DiagnosticItem(
        id = "bt_support",
        title = "Bluetooth adapter",
        result = when {
            !readiness.btSupported -> DiagnosticResult.NotApplicable
            readiness.btEnabled -> DiagnosticResult.Pass
            else -> DiagnosticResult.Attention
        },
        evidence = if (readiness.btSupported) "adapter present; enabled=${readiness.btEnabled}" else "no adapter reported",
        limitation = "Adapter presence is reported by the platform; it does not prove a radio reaches any peer.",
        recommendation = if (readiness.btSupported && !readiness.btEnabled) {
            "Enable Bluetooth, then rescan."
        } else {
            "No action required for this check."
        },
        origin = EvidenceOrigin.Measured,
    )

    items += DiagnosticItem(
        id = "bluetooth_permissions",
        title = "Bluetooth scan permission",
        result = when {
            !readiness.btSupported -> DiagnosticResult.NotApplicable
            readiness.scanPermissionGranted && readiness.connectPermissionGranted -> DiagnosticResult.Pass
            else -> DiagnosticResult.Fail
        },
        evidence = "scan=${readiness.scanPermissionGranted}; connect=${readiness.connectPermissionGranted}",
        limitation = "Permission state is read from the package manager; it does not measure scan quality.",
        recommendation = "Open app settings and grant Nearby devices, then rescan.",
        origin = EvidenceOrigin.Measured,
    )

    items += DiagnosticItem(
        id = "usb_host",
        title = "USB host mode",
        result = when {
            !readiness.usbHostSupported -> DiagnosticResult.NotApplicable
            devices.none { it.transport == IntelTransport.Usb } -> DiagnosticResult.NotTested
            else -> DiagnosticResult.Pass
        },
        evidence = buildString {
            append("FEATURE_USB_HOST=")
            append(readiness.usbHostSupported)
            append("; usb devices enumerated=")
            append(devices.count { it.transport == IntelTransport.Usb })
        },
        limitation = "Enumeration cannot distinguish an empty bus from an inactive host port; nothing is opened or claimed.",
        recommendation = if (!readiness.usbHostSupported) {
            "This phone cannot act as a USB host; use a device with OTG support."
        } else {
            "Attach an OTG device and refresh to collect metadata."
        },
        origin = EvidenceOrigin.Measured,
    )

    items += DiagnosticItem(
        id = "wifi_scan",
        title = "Wi-Fi / LAN visibility",
        result = when {
            !readiness.wifiPermissionGranted -> DiagnosticResult.Fail
            devices.none { it.transport == IntelTransport.WifiLan } -> DiagnosticResult.Attention
            else -> DiagnosticResult.Pass
        },
        evidence = "lan devices=${devices.count { it.transport == IntelTransport.WifiLan }}; tcpProbe=$probedPorts",
        limitation = "Hosts that block ICMP or do not answer ARP stay invisible; an empty result is not an empty network.",
        recommendation = "Join the target LAN, then rerun the LAN scan from the hub.",
        origin = EvidenceOrigin.Measured,
    )

    items += DiagnosticItem(
        id = "nfc_state",
        title = "NFC availability",
        result = when {
            !readiness.nfcSupported -> DiagnosticResult.NotApplicable
            readiness.nfcEnabled -> DiagnosticResult.Pass
            else -> DiagnosticResult.Attention
        },
        evidence = if (readiness.nfcSupported) "present; enabled=${readiness.nfcEnabled}" else "not reported",
        limitation = "This check reports hardware state only; it does not read any tag.",
        recommendation = if (readiness.nfcSupported && !readiness.nfcEnabled) "Enable NFC in system settings." else "No action.",
        origin = EvidenceOrigin.Measured,
    )

    items += DiagnosticItem(
        id = "ir_state",
        title = "IR blaster",
        result = if (readiness.irSupported) DiagnosticResult.Pass else DiagnosticResult.NotApplicable,
        evidence = "FEATURE_CONSUMERIR=${readiness.irSupported}",
        limitation = "Presence of an emitter does not prove a controlled appliance responds.",
        recommendation = "If absent, remote control is unavailable on this device.",
        origin = EvidenceOrigin.Measured,
    )

    if (wpsAnswers != null) {
        val findings = evaluateWpsAudit(wpsAnswers)
        items += DiagnosticItem(
            id = "wps_manual",
            title = "WPS / router hardening (manual)",
            result = when {
                findings.isEmpty() -> DiagnosticResult.Pass
                wpsAnswers.wpsPinEnabled == AuditAnswer.Yes -> DiagnosticResult.Fail
                else -> DiagnosticResult.Attention
            },
            evidence = "answered from router admin page: " +
                "wpsPin=${wpsAnswers.wpsPinEnabled}; encryption=${wpsAnswers.strongEncryption}; " +
                "firmware=${wpsAnswers.firmwareCurrent}; remoteMgmt=${wpsAnswers.remoteManagementDisabled}",
            limitation = "Not a scan. Dolphy never probes the router, never generates WPS PINs, and never attempts association.",
            recommendation = if (findings.isEmpty()) {
                "Configuration answers are already in the hardened state."
            } else {
                "Disable the WPS external registrar/PIN, keep WPA2-AES or WPA3, update firmware, and turn off WAN management."
            },
            origin = EvidenceOrigin.Manual,
        )
    }

    items += DiagnosticItem(
        id = "platform_wps",
        title = "WPS control from Android apps",
        result = DiagnosticResult.NotApplicable,
        evidence = "no public WPS PIN API is exposed to third-party apps",
        limitation = "WPS provisioning is a system/OEM surface; an app cannot drive PIN association on modern Android.",
        recommendation = "Use WPS only through the router vendor's own flow, or connect with the WPA2/WPA3 passphrase.",
        origin = EvidenceOrigin.Unverified,
    )

    return items
}

/** Turns readiness facts into the permission/feature checklist shown before any module runs. */
fun readinessRows(readiness: DeviceReadiness): List<DiagnosticItem> = listOf(
    DiagnosticItem(
        id = "os_version",
        title = "Android version",
        result = if (readiness.sdkInt >= 30) DiagnosticResult.Pass else DiagnosticResult.Attention,
        evidence = "API ${readiness.sdkInt}",
        limitation = "Older releases restrict Wi-Fi and Bluetooth APIs; see module requirements.",
        recommendation = if (readiness.sdkInt >= 30) "No action." else "Some modules need Android 11 or newer.",
        origin = EvidenceOrigin.Measured,
    ),
    DiagnosticItem(
        id = "nearby_wifi",
        title = "Nearby Wi-Fi access",
        result = if (readiness.wifiPermissionGranted) DiagnosticResult.Pass else DiagnosticResult.Fail,
        evidence = "NEARBY_WIFI_DEVICES granted=${readiness.wifiPermissionGranted}",
        limitation = "Required to read the current network and scan the LAN; not required for Bluetooth modules.",
        recommendation = "Grant Nearby devices, then reopen this screen.",
        origin = EvidenceOrigin.Measured,
    ),
    DiagnosticItem(
        id = "location",
        title = "Location permission",
        result = if (readiness.locationPermissionGranted) DiagnosticResult.Pass else DiagnosticResult.Attention,
        evidence = "fine location granted=${readiness.locationPermissionGranted}",
        limitation = "Android 12+ may still require it for some Bluetooth scan results.",
        recommendation = "Grant precise location if Bluetooth results look incomplete.",
        origin = EvidenceOrigin.Measured,
    ),
    DiagnosticItem(
        id = "nfc_ready",
        title = "NFC",
        result = when {
            !readiness.nfcSupported -> DiagnosticResult.NotApplicable
            readiness.nfcEnabled -> DiagnosticResult.Pass
            else -> DiagnosticResult.Attention
        },
        evidence = "supported=${readiness.nfcSupported}; enabled=${readiness.nfcEnabled}",
        limitation = "Hardware state only.",
        recommendation = if (readiness.nfcSupported && !readiness.nfcEnabled) "Enable NFC." else "No action.",
        origin = EvidenceOrigin.Measured,
    ),
    DiagnosticItem(
        id = "ir_ready",
        title = "Infrared emitter",
        result = if (readiness.irSupported) DiagnosticResult.Pass else DiagnosticResult.NotApplicable,
        evidence = "consumerIr=${readiness.irSupported}",
        limitation = "An emitter does not guarantee a specific appliance code works.",
        recommendation = "Use the IR section only when an emitter is present.",
        origin = EvidenceOrigin.Measured,
    ),
    DiagnosticItem(
        id = "usb_ready",
        title = "USB host",
        result = if (readiness.usbHostSupported) DiagnosticResult.Pass else DiagnosticResult.NotApplicable,
        evidence = "usbHost=${readiness.usbHostSupported}",
        limitation = "Metadata only; the hub never opens or claims an interface.",
        recommendation = "Attach OTG hardware to collect USB metadata.",
        origin = EvidenceOrigin.Measured,
    ),
)
