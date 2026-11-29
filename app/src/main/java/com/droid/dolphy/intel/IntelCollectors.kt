package com.droid.dolphy.intel

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import com.droid.dolphy.net.WifiCompat

/**
 * Real collectors for the Device Intelligence Hub.
 *
 * Radio scanning uses the same public Android APIs the dedicated scanners already use, so the hub
 * reports measurements, not estimates. USB stays strictly read-only: descriptors and permission
 * state are inspected, and no interface is opened or claimed.
 */

private const val BLE_SCAN_WINDOW_MS = 12_000L
private const val CLASSIC_DISCOVERY_WINDOW_MS = 14_000L
private const val LAN_PROBE_TIMEOUT_MS = 220

class IntelCollectors(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val _devices = MutableStateFlow<Map<String, IntelDevice>>(emptyMap())
    val devices: StateFlow<Map<String, IntelDevice>> = _devices.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _status = MutableStateFlow<ScanStatus>(ScanStatus.Idle)
    val status: StateFlow<ScanStatus> = _status.asStateFlow()

    private val _portsProbed = MutableStateFlow(false)
    val portsProbed: StateFlow<Boolean> = _portsProbed.asStateFlow()

    private var scanJob: Job? = null
    private val bleScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            ingestBle(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            results.forEach(::ingestBle)
        }

        override fun onScanFailed(errorCode: Int) {
            _status.value = ScanStatus.Failed("BLE scan failed with code $errorCode")
        }
    }

    fun clear() {
        _devices.value = emptyMap()
        _portsProbed.value = false
        _status.value = ScanStatus.Idle
    }

    fun removeDevice(identity: String) {
        _devices.value = _devices.value - identity
    }

    /** One shared scan: BLE results, classic discovery, a read-only USB pass, and an optional LAN pass. */
    fun startScan(includeLan: Boolean) {
        if (_scanning.value) return
        scanJob?.cancel()
        _scanning.value = true
        _status.value = ScanStatus.Scanning

        scanJob = scope.launch {
            try {
                readUsb()
                if (DeviceStateReader.hasBluetoothScanPermission(context)) {
                    launch { scanBle() }
                    launch { scanClassic() }
                } else {
                    _status.value = ScanStatus.PermissionMissing
                }
                if (includeLan) {
                    launch { scanLan() }
                }
                delay(BLE_SCAN_WINDOW_MS)
                stopRadioScans()
                _status.value = ScanStatus.Finished(_devices.value.size)
            } finally {
                _scanning.value = false
            }
        }
    }

    fun stop() {
        stopRadioScans()
        scanJob?.cancel()
        _scanning.value = false
        _status.value = ScanStatus.Finished(_devices.value.size)
    }

    private suspend fun scanBle() {
        val adapter = DeviceStateReader.bluetoothAdapter(context) ?: return
        if (!adapter.isEnabled) return
        val scanner = adapter.bluetoothLeScanner ?: return
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        try {
            scanner.startScan(null, settings, bleScanCallback)
        } catch (security: SecurityException) {
            _status.value = ScanStatus.PermissionMissing
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun scanClassic() {
        val adapter = DeviceStateReader.bluetoothAdapter(context) ?: return
        if (!adapter.isEnabled) return
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: android.content.Intent?) {
                if (intent?.action != BluetoothDevice.ACTION_FOUND) return
                val device: BluetoothDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                } else {
                    @Suppress("UNCHECKED_CAST")
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE) as? BluetoothDevice
                } ?: return
                val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                ingestClassic(device, rssi.takeIf { it != Short.MIN_VALUE.toInt() })
            }
        }
        val filter = android.content.IntentFilter(BluetoothDevice.ACTION_FOUND)
        try {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            adapter.startDiscovery()
            delay(CLASSIC_DISCOVERY_WINDOW_MS)
            adapter.cancelDiscovery()
        } catch (security: SecurityException) {
            _status.value = ScanStatus.PermissionMissing
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    private fun stopRadioScans() {
        val adapter = DeviceStateReader.bluetoothAdapter(context) ?: return
        runCatching { adapter.bluetoothLeScanner?.stopScan(bleScanCallback) }
        runCatching { adapter.cancelDiscovery() }
    }

    private fun ingestBle(result: ScanResult) {
        val device = result.device ?: return
        val address = runCatching { device.address }.getOrNull() ?: return
        val name = runCatching { device.name }.getOrNull()
            ?: result.scanRecord?.deviceName
        val services = result.scanRecord?.serviceUuids?.map { it.uuid.toString() }.orEmpty()
        val facts = PeerFacts(
            transport = IntelTransport.Ble,
            hasConnectableService = services.isNotEmpty(),
        )
        val platform = DeviceStateReader.toCapabilities(DeviceStateReader.readReadiness(context))
        val outcome = evaluateCompatibility(facts, platform)

        merge(
            IntelDevice(
                identity = "ble:$address",
                displayName = name?.takeIf { it.isNotBlank() } ?: "Unnamed BLE device",
                transport = IntelTransport.Ble,
                address = address,
                rssi = result.rssi,
                services = services,
                connectionMethods = availableConnectionMethods(facts, platform),
                verdict = outcome.verdict,
                origin = EvidenceOrigin.Measured,
                lastSeenEpochMs = System.currentTimeMillis(),
                notes = if (outcome.reasons.isEmpty()) null else outcome.reasons.joinToString { it.name },
            ),
        )
    }

    private fun ingestClassic(device: BluetoothDevice, rssi: Int?) {
        val address = runCatching { device.address }.getOrNull() ?: return
        val name = runCatching { device.name }.getOrNull()
        val platform = DeviceStateReader.toCapabilities(DeviceStateReader.readReadiness(context))
        val facts = PeerFacts(transport = IntelTransport.BluetoothClassic)
        val outcome = evaluateCompatibility(facts, platform)
        val majorClass = runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()

        merge(
            IntelDevice(
                identity = "bt:$address",
                displayName = name?.takeIf { it.isNotBlank() } ?: "Unnamed Bluetooth device",
                transport = IntelTransport.BluetoothClassic,
                address = address,
                rssi = rssi,
                model = majorClass?.let(::classicMajorClassName),
                connectionMethods = availableConnectionMethods(facts, platform),
                verdict = outcome.verdict,
                origin = EvidenceOrigin.Measured,
                lastSeenEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    /** Read-only USB enumeration. Descriptors are inspected; nothing is opened or claimed. */
    private fun readUsb() {
        val manager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        val platform = DeviceStateReader.toCapabilities(DeviceStateReader.readReadiness(context))
        manager.deviceList.values.forEach { device ->
            val hidInterfaces = (0 until device.interfaceCount).count { index ->
                runCatching { device.getInterface(index).interfaceClass == UsbConstants.USB_CLASS_HID }
                    .getOrDefault(false)
            }
            val facts = PeerFacts(
                transport = IntelTransport.Usb,
                usbClass = device.deviceClass,
                usbPermissionGranted = manager.hasPermission(device),
            )
            val outcome = evaluateCompatibility(facts, platform)
            merge(
                IntelDevice(
                    identity = "usb:${device.deviceName}",
                    displayName = device.productName?.takeIf { it.isNotBlank() }
                        ?: "USB device ${formatUsbId(device.vendorId)}:${formatUsbId(device.productId)}",
                    transport = IntelTransport.Usb,
                    address = device.deviceName,
                    vendor = formatUsbId(device.vendorId),
                    model = formatUsbId(device.productId),
                    services = if (hidInterfaces > 0) listOf("HID x$hidInterfaces") else emptyList(),
                    connectionMethods = availableConnectionMethods(facts, platform),
                    verdict = outcome.verdict,
                    origin = EvidenceOrigin.Measured,
                    lastSeenEpochMs = System.currentTimeMillis(),
                    notes = if (manager.hasPermission(device)) null else "USB permission not granted",
                ),
            )
        }
    }

    /**
     * LAN pass. Hosts come from the neighbour table the system already maintains; the port probe is
     * a bounded TCP connect to a small fixed list, matching the existing LAN scanner behaviour.
     */
    private suspend fun scanLan() = withContext(Dispatchers.IO) {
        val hosts = readNeighbourTable()
        if (hosts.isEmpty()) {
            _status.value = ScanStatus.NoLanHosts
            return@withContext
        }
        val platform = DeviceStateReader.toCapabilities(DeviceStateReader.readReadiness(context))
        var probed = false
        for ((ip, mac) in hosts) {
            val ports = probePorts(ip)
            if (ports.isNotEmpty()) probed = true
            val facts = PeerFacts(
                transport = IntelTransport.WifiLan,
                reachableHttpPorts = ports,
                probedPortCount = PORTS.size,
            )
            val outcome = evaluateCompatibility(facts, platform)
            merge(
                IntelDevice(
                    identity = "lan:$ip",
                    displayName = ip,
                    transport = IntelTransport.WifiLan,
                    address = ip,
                    vendor = mac?.let(::ouiVendor),
                    services = ports.map { "tcp/$it" },
                    connectionMethods = availableConnectionMethods(facts, platform),
                    verdict = outcome.verdict,
                    origin = EvidenceOrigin.Measured,
                    lastSeenEpochMs = System.currentTimeMillis(),
                    notes = mac,
                ),
            )
            if (!scope.isActive) break
        }
        _portsProbed.value = probed
    }

    private fun readNeighbourTable(): List<Pair<String, String?>> {
        val self = selfWifiIp()
        val result = mutableListOf<Pair<String, String?>>()
        val arp = runCatching { java.io.File("/proc/net/arp") }.getOrNull()
        if (arp?.canRead() == true) {
            runCatching {
                arp.readLines().drop(1).forEach { line ->
                    val parts = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
                    if (parts.size >= 4 && parts[3] != "00:00:00:00:00:00") {
                        result += parts[0] to parts[3]
                    }
                }
            }
        }
        if (result.isEmpty()) {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val ipInt = WifiCompat.ipAddress(WifiCompat.connectionInfo(wifi))
            if (ipInt != 0) {
                val base = "${ipInt and 0xff}.${(ipInt shr 8) and 0xff}.${(ipInt shr 16) and 0xff}"
                (1..254).forEach { last -> result += "$base.$last" to null }
            }
        }
        return result.filter { it.first != self }.distinctBy { it.first }
    }

    @Suppress("DEPRECATION")
    private fun selfWifiIp(): String? {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        val ipInt = runCatching { WifiCompat.ipAddress(WifiCompat.connectionInfo(wifi)) }.getOrNull() ?: 0
        if (ipInt == 0) return null
        return "${ipInt and 0xff}.${(ipInt shr 8) and 0xff}.${(ipInt shr 16) and 0xff}.${(ipInt shr 24) and 0xff}"
    }

    private fun probePorts(ip: String): List<Int> {
        val open = mutableListOf<Int>()
        for (port in PORTS) {
            val reachable = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ip, port), LAN_PROBE_TIMEOUT_MS)
                    true
                }
            }.getOrDefault(false)
            if (reachable) open += port
        }
        return open
    }

    private fun merge(device: IntelDevice) {
        val existing = _devices.value[device.identity]
        _devices.value = _devices.value + (device.identity to if (existing == null) {
            device
        } else {
            device.copy(
                displayName = device.displayName.takeIf { it.isNotBlank() } ?: existing.displayName,
                services = (existing.services + device.services).distinct(),
                connectionMethods = (existing.connectionMethods + device.connectionMethods).distinct(),
            )
        })
    }

    companion object {
        /** Small fixed probe list, identical in spirit to the existing LAN scanner. */
        val PORTS = listOf(80, 443, 22, 445, 554, 3389, 5555, 8008, 8009, 8089, 9100, 62078)
    }
}

sealed class ScanStatus {
    data object Idle : ScanStatus()
    data object Scanning : ScanStatus()
    data object PermissionMissing : ScanStatus()
    data object NoLanHosts : ScanStatus()
    data class Finished(val deviceCount: Int) : ScanStatus()
    data class Failed(val message: String) : ScanStatus()
}

fun formatUsbId(value: Int): String = "0x" + value.toString(16).padStart(4, '0')

/** USB class codes rendered for the diagnosis centre. */
fun usbClassName(deviceClass: Int): String = when (deviceClass) {
    UsbConstants.USB_CLASS_PER_INTERFACE -> "per-interface"
    UsbConstants.USB_CLASS_AUDIO -> "audio"
    UsbConstants.USB_CLASS_COMM -> "communications"
    UsbConstants.USB_CLASS_HID -> "HID"
    UsbConstants.USB_CLASS_PRINTER -> "printer"
    UsbConstants.USB_CLASS_MASS_STORAGE -> "mass storage"
    UsbConstants.USB_CLASS_HUB -> "hub"
    UsbConstants.USB_CLASS_CDC_DATA -> "CDC data"
    UsbConstants.USB_CLASS_VIDEO -> "video"
    UsbConstants.USB_CLASS_WIRELESS_CONTROLLER -> "wireless controller"
    else -> "class $deviceClass"
}

private fun classicMajorClassName(major: Int): String = when (major) {
    BluetoothClassAudio -> "audio"
    BluetoothClassPhone -> "phone"
    BluetoothClassComputer -> "computer"
    BluetoothClassPeripheral -> "peripheral"
    BluetoothClassImaging -> "imaging"
    BluetoothClassWearable -> "wearable"
    BluetoothClassToy -> "toy"
    BluetoothClassHealth -> "health"
    else -> "other"
}

private const val BluetoothClassAudio = 0x200
private const val BluetoothClassPhone = 0x100
private const val BluetoothClassComputer = 0x000
private const val BluetoothClassPeripheral = 0x500
private const val BluetoothClassImaging = 0x600
private const val BluetoothClassWearable = 0x700
private const val BluetoothClassToy = 0x800
private const val BluetoothClassHealth = 0x900

/** Minimal OUI lookup for the vendor hint shown on LAN cards. */
fun ouiVendor(mac: String): String? {
    val prefix = mac.uppercase().take(8).replace('-', ':')
    return OUI_VENDORS[prefix]
}

private val OUI_VENDORS = mapOf(
    "00:00:0C" to "Cisco", "00:0E:08" to "TP-Link", "00:0E:2E" to "LG", "00:10:18" to "Netgear",
    "00:11:32" to "Xiaomi", "00:11:50" to "D-Link", "00:11:5E" to "Hikvision", "00:12:17" to "Apple",
    "00:12:47" to "Huawei", "00:12:74" to "Sony", "00:13:80" to "Raspberry Pi", "00:14:BF" to "Samsung",
    "00:15:17" to "Apple", "00:16:41" to "Tenda", "00:16:6D" to "Microsoft", "00:17:31" to "Asus",
    "00:17:61" to "Sonos", "00:17:88" to "Cisco-Linksys", "00:18:0A" to "LG", "00:1A:11" to "Google",
    "00:1B:63" to "Apple", "00:1E:C2" to "Apple", "00:21:CC" to "Xiaomi", "00:23:76" to "Hikvision",
    "00:24:36" to "Apple", "00:25:9C" to "Cisco-Linksys", "00:26:5A" to "D-Link", "00:50:56" to "VMware",
    "28:CF:E9" to "Apple", "34:97:F6" to "Asus", "3C:5A:B4" to "Google", "44:65:0D" to "Amazon",
    "50:C7:BF" to "TP-Link", "68:54:FD" to "Amazon", "70:4F:57" to "TP-Link", "84:0D:8E" to "Espressif",
    "8C:85:90" to "Apple", "A4:77:33" to "Google", "B0:BE:76" to "TP-Link", "D8:47:32" to "TP-Link",
    "DC:A6:32" to "Raspberry Pi", "E4:5F:01" to "Raspberry Pi", "F4:F5:D8" to "Google",
)
