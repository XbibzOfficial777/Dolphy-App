package com.droid.dolphy

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context

/**
 * Bluetooth adapter access without the deprecated `BluetoothAdapter.getDefaultAdapter()`.
 *
 * `BluetoothManager.adapter` is the supported replacement and has existed since API 18, so it works
 * on every supported release (minSdk 26). The adapter is resolved from the application context that
 * `DolphyApplication` hands over at startup.
 */
object BluetoothHelper {

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cached: BluetoothAdapter? = null

    fun attach(context: Context) {
        appContext = context.applicationContext
    }

    val bluetoothAdapter: BluetoothAdapter?
        get() {
            cached?.let { return it }
            val resolved = appContext?.getSystemService(BluetoothManager::class.java)?.adapter
            if (resolved != null) cached = resolved
            return resolved
        }

    /** Drops the cached adapter, e.g. after Bluetooth is turned off and on again. */
    fun invalidate() {
        cached = null
    }
}
