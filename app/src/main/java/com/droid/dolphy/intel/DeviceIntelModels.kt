package com.droid.dolphy.intel

/**
 * Pure data model for the Device Intelligence Hub.
 *
 * Every field that describes a measurement carries an explicit [EvidenceOrigin] so the UI and the
 * exported session can never present manual notes as automated findings.
 */

/** How a piece of information was obtained. */
enum class EvidenceOrigin {
    /** Read automatically from an Android API or a network response during this session. */
    Measured,

    /** Typed or selected by the user after looking at a device, router page, or label. */
    Manual,

    /** Declared by the module but not yet validated on physical hardware. */
    Unverified,
}

enum class IntelTransport {
    BluetoothClassic,
    Ble,
    WifiLan,
    Usb,
}

/** Connection methods that are realistically available for a discovered device. */
enum class ConnectionMethod {
    ClassicPairing,
    BleGatt,
    WifiDirect,
    WifiInfrastructure,
    LanHttp,
    UsbHost,
    IrRemote,
}

/** Compatibility verdict shown next to a device card. */
enum class CompatibilityVerdict {
    /** Android exposes the APIs needed for the advertised transport. */
    Supported,

    /** Some capabilities are usable but the platform restricts others. */
    Limited,

    /** The transport is advertised by the peer but Android cannot drive it. */
    Unsupported,

    /** Not enough evidence to decide; the hub says so instead of guessing. */
    Unknown,
}

/**
 * A single device row in the hub. [identity] is the stable key used for de-duplication:
 * a Bluetooth MAC for radio devices, an IP address for LAN devices, and a USB device name for USB.
 */
data class IntelDevice(
    val identity: String,
    val displayName: String,
    val transport: IntelTransport,
    val address: String,
    val vendor: String? = null,
    val model: String? = null,
    val rssi: Int? = null,
    val services: List<String> = emptyList(),
    val connectionMethods: List<ConnectionMethod> = emptyList(),
    val verdict: CompatibilityVerdict = CompatibilityVerdict.Unknown,
    val origin: EvidenceOrigin = EvidenceOrigin.Measured,
    val lastSeenEpochMs: Long = 0L,
    val notes: String? = null,
)

/** Reasons that back a [CompatibilityVerdict]. Rendered verbatim in the diagnosis centre. */
enum class VerdictReason {
    BleGattAvailable,
    ClassicPairingAvailable,
    LanHttpReachable,
    LanPortsProbed,
    UsbHostPresent,
    UsbPermissionGranted,
    UsbPermissionMissing,
    UsbHostMissing,
    BluetoothPermissionMissing,
    BluetoothOff,
    WifiPermissionMissing,
    IrBlasterMissing,
    WifiDirectUnsupported,
    PlatformRestrictsWps,
    EvidenceIncomplete,
}

/** One actionable diagnostic row: what was checked, the evidence, the limit, the next step. */
data class DiagnosticItem(
    val id: String,
    val title: String,
    val result: DiagnosticResult,
    val evidence: String,
    val limitation: String,
    val recommendation: String,
    val origin: EvidenceOrigin,
)

enum class DiagnosticResult {
    Pass,
    Attention,
    Fail,
    NotApplicable,
    NotTested,
}

/** Android runtime state that gates every module. */
data class DeviceReadiness(
    val sdkInt: Int,
    val btSupported: Boolean,
    val btEnabled: Boolean,
    val bleSupported: Boolean,
    val scanPermissionGranted: Boolean,
    val connectPermissionGranted: Boolean,
    val wifiPermissionGranted: Boolean,
    val locationPermissionGranted: Boolean,
    val usbHostSupported: Boolean,
    val nfcSupported: Boolean,
    val nfcEnabled: Boolean,
    val irSupported: Boolean,
    val wifiDirectSupported: Boolean,
) {
    fun readyCount(): Int = listOf(
        btSupported,
        btEnabled,
        wifiPermissionGranted,
        usbHostSupported,
        nfcSupported,
    ).count { it }

    fun totalChecks(): Int = 5
}

/** Metadata contract every module must satisfy. */
data class ModuleMetadata(
    val id: String,
    val purpose: String,
    val requirements: List<String>,
    val estimatedMinutes: Int,
    val batteryImpact: BatteryImpact,
    val experimental: Boolean,
    val produces: List<String>,
)

enum class BatteryImpact {
    Low,
    Medium,
    High,
}

/** A module is only usable when its metadata declares the hardware it needs. */
data class ModuleRuntimeState(
    val metadata: ModuleMetadata,
    val supported: Boolean,
    val blockingReasons: List<ModuleBlocker>,
)

enum class ModuleBlocker {
    BluetoothUnsupported,
    BluetoothDisabled,
    BluetoothPermission,
    WifiPermission,
    UsbHostUnsupported,
    NfcUnsupported,
    IrUnsupported,
    OsTooOld,
}

/** Sensitive values are masked before a session leaves the device. */
enum class MaskTarget {
    MacAddress,
    IpAddress,
    DeviceName,
}

data class MaskingPolicy(
    val maskMac: Boolean = true,
    val maskIp: Boolean = true,
    val maskDeviceName: Boolean = true,
)

/** A named research session that can be compared and exported. */
data class ResearchSession(
    val id: String,
    val name: String,
    val createdAtEpochMs: Long,
    val note: String = "",
    val devices: List<IntelDevice> = emptyList(),
    val diagnostics: List<DiagnosticItem> = emptyList(),
    val manualObservations: List<ManualObservation> = emptyList(),
    val modulesUsed: List<String> = emptyList(),
)

/** A user-recorded observation. Never rendered as a measurement. */
data class ManualObservation(
    val kind: ManualObservationKind,
    val text: String,
    val verdict: ManualVerdict,
)

enum class ManualObservationKind {
    RouterWpsSetting,
    RouterFirmware,
    RouterRemoteManagement,
    AndroidLockout,
    DeviceLabel,
    Other,
}

enum class ManualVerdict {
    Confirmed,
    NotConfirmed,
    Unknown,
}

/** Outcome of comparing two sessions. */
data class SessionDiff(
    val appeared: List<String>,
    val disappeared: List<String>,
    val changed: List<String>,
    val unchangedCount: Int,
    val comparable: Boolean,
    val incomparableReason: String? = null,
)
