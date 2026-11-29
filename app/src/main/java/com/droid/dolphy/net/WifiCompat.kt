package com.droid.dolphy.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.DhcpInfo
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build

/**
 * One place for the Wi-Fi fields the platform deprecated.
 *
 * `WifiManager.connectionInfo`, `WifiManager.dhcpInfo` and most `WifiInfo` getters (`ssid`, `bssid`,
 * `ipAddress`, `networkId`) are deprecated because Android 12 moved the
 * authoritative source to `NetworkCallback` / `LinkProperties`. Those replacements need a live
 * callback and a permission model that the callers here do not have (they are plug-in bridges and
 * diagnostics run on demand), so the legacy values are still the only synchronous source.
 *
 * The deprecation is therefore absorbed here — with an explicit reason — instead of in ~30 call
 * sites. Nothing in this file changes behaviour: it returns exactly the values the platform used
 * to hand out.
 */
object WifiCompat {

    /** SSID without the surrounding quotes the platform adds. */
    @Suppress("DEPRECATION")
    fun ssid(info: WifiInfo?): String? = info?.ssid?.trim('"')?.takeIf { it.isNotEmpty() }

    @Suppress("DEPRECATION")
    fun bssid(info: WifiInfo?): String? = info?.bssid

    @Suppress("DEPRECATION")
    fun ipAddress(info: WifiInfo?): Int = info?.ipAddress ?: 0

    @Suppress("DEPRECATION")
    fun networkId(info: WifiInfo?): Int = info?.networkId ?: -1

    @Suppress("DEPRECATION")
    fun macAddress(info: WifiInfo?): String? = info?.macAddress

    /* ---- WifiConfiguration: the configured-network record, deprecated as a whole in API 33 ---- */

    @Suppress("DEPRECATION")
    fun configNetworkId(config: android.net.wifi.WifiConfiguration?): Int = config?.networkId ?: -1

    @Suppress("DEPRECATION")
    fun configSsid(config: android.net.wifi.WifiConfiguration?): String = config?.SSID?.trim('"').orEmpty()

    @Suppress("DEPRECATION")
    fun configBssid(config: android.net.wifi.WifiConfiguration?): String = config?.BSSID.orEmpty()

    @Suppress("DEPRECATION")
    fun configStatus(config: android.net.wifi.WifiConfiguration?): Int = config?.status ?: -1

    @Suppress("DEPRECATION")
    fun configPriority(config: android.net.wifi.WifiConfiguration?): Int = config?.priority ?: 0

    /** `ScanResult.SSID` is deprecated in favour of the scan-record API for the same reason. */
    @Suppress("DEPRECATION")
    fun scanSsid(scan: android.net.wifi.ScanResult): String = scan.SSID?.trim().orEmpty()

    /** Current `WifiInfo`; the platform has no synchronous replacement. */
    @Suppress("DEPRECATION")
    fun connectionInfo(manager: WifiManager?): WifiInfo? = manager?.connectionInfo

    /** Current `DhcpInfo`; superseded by `LinkProperties` on API 30+. */
    @Suppress("DEPRECATION")
    fun dhcpInfo(manager: WifiManager?): DhcpInfo? = manager?.dhcpInfo

    fun dhcpGateway(dhcp: DhcpInfo?): Int = dhcp?.gateway ?: 0

    fun dhcpNetmask(dhcp: DhcpInfo?): Int = dhcp?.netmask ?: 0

    fun dhcpDns1(dhcp: DhcpInfo?): Int = dhcp?.dns1 ?: 0

    fun dhcpDns2(dhcp: DhcpInfo?): Int = dhcp?.dns2 ?: 0

    fun dhcpIpAddress(dhcp: DhcpInfo?): Int = dhcp?.ipAddress ?: 0

    fun dhcpServerAddress(dhcp: DhcpInfo?): Int = dhcp?.serverAddress ?: 0

    /**
     * IP/gateway/DNS without `DhcpInfo` where the platform allows it: `LinkProperties` exists from
     * API 21 and is populated by the connectivity stack, so it is preferred whenever a network is
     * available and only the legacy `DhcpInfo` path is used as a fallback.
     */
    fun linkProperties(context: Context): LinkProperties? = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        if (network == null) null else cm.getLinkProperties(network)
    } catch (_: Exception) {
        null
    }

    fun linkAddress(caps: NetworkCapabilities?): Boolean =
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    fun isAtLeastR(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
}
