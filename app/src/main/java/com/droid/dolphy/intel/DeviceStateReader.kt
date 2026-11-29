package com.droid.dolphy.intel

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.ConsumerIrManager
import android.hardware.usb.UsbManager
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Reads real platform state once, so every module and the diagnosis centre share the same facts. */
object DeviceStateReader {
    fun readReadiness(context: Context): DeviceReadiness {
        val pm = context.packageManager
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter
        val btSupported = adapter != null
        val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiDirect = pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT) &&
            runCatching { WifiP2pManager::class.java.isInstance(context.getSystemService(Context.WIFI_P2P_SERVICE)) }
                .getOrDefault(false)

        return DeviceReadiness(
            sdkInt = Build.VERSION.SDK_INT,
            btSupported = btSupported,
            btEnabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false),
            bleSupported = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE),
            scanPermissionGranted = hasBluetoothScanPermission(context),
            connectPermissionGranted = hasBluetoothConnectPermission(context),
            wifiPermissionGranted = hasWifiPermission(context),
            locationPermissionGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED,
            usbHostSupported = pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST) &&
                context.getSystemService(Context.USB_SERVICE) is UsbManager,
            nfcSupported = pm.hasSystemFeature(PackageManager.FEATURE_NFC),
            nfcEnabled = runCatching {
                android.nfc.NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
            }.getOrDefault(false),
            irSupported = context.getSystemService(Context.CONSUMER_IR_SERVICE) is ConsumerIrManager &&
                runCatching {
                    (context.getSystemService(Context.CONSUMER_IR_SERVICE) as ConsumerIrManager).hasIrEmitter()
                }.getOrDefault(false),
            wifiDirectSupported = wifiDirect && wifiManager != null,
        )
    }

    fun toCapabilities(readiness: DeviceReadiness): PlatformCapabilities = PlatformCapabilities(
        bluetoothSupported = readiness.btSupported,
        bluetoothEnabled = readiness.btEnabled,
        bluetoothScanAllowed = readiness.scanPermissionGranted,
        bluetoothConnectAllowed = readiness.connectPermissionGranted,
        wifiAllowed = readiness.wifiPermissionGranted,
        wifiDirectSupported = readiness.wifiDirectSupported,
        usbHostSupported = readiness.usbHostSupported,
        nfcSupported = readiness.nfcSupported,
        irSupported = readiness.irSupported,
        sdkInt = readiness.sdkInt,
    )

    fun hasBluetoothScanPermission(context: Context): Boolean = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> true
        else -> ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_SCAN,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasBluetoothConnectPermission(context: Context): Boolean = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> true
        else -> ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasWifiPermission(context: Context): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.NEARBY_WIFI_DEVICES,
        ) == PackageManager.PERMISSION_GRANTED
        else -> ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** True when the platform exposes Bluetooth at all, used to decide whether to request permissions. */
    fun bluetoothAdapter(context: Context): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
}
