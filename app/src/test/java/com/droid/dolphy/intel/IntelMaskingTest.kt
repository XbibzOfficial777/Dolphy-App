package com.droid.dolphy.intel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntelMaskingTest {
    @Test
    fun macKeepsVendorPrefixOnly() {
        assertEquals("AA:BB:CC:XX:XX:XX", maskMacAddress("AA:BB:CC:DD:EE:FF"))
        assertEquals("aa-bb-cc-XX-XX-XX", maskMacAddress("aa-bb-cc-dd-ee-ff"))
    }

    @Test
    fun ipKeepsSubnet() {
        assertEquals("192.168.1.xxx", maskIpAddress("192.168.1.42"))
    }

    @Test
    fun deviceNameKeepsHint() {
        assertEquals("Ga***", maskDeviceName("Galaxy Buds"))
    }

    @Test
    fun freeTextMasksEmbeddedIdentifiers() {
        val masked = maskFreeText("peer 10.0.0.7 mac 11:22:33:44:55:66")
        assertEquals("peer 10.0.0.xxx mac 11:22:33:XX:XX:XX", masked)
    }

    @Test
    fun maskingIsStablePerIdentity() {
        val device = IntelDevice(
            identity = "lan:192.168.0.9",
            displayName = "Printer",
            transport = IntelTransport.WifiLan,
            address = "192.168.0.9",
        )
        val first = maskDevice(device, MaskingPolicy())
        val second = maskDevice(device, MaskingPolicy())
        assertEquals(first.identity, second.identity)
        assertEquals("192.168.0.xxx", first.address)
        assertFalse(first.identity.contains("192.168.0.9"))
    }

    @Test
    fun disabledPolicyLeavesDataUntouched() {
        val device = IntelDevice("ble:AA:BB:CC:DD:EE:FF", "Watch", IntelTransport.Ble, "AA:BB:CC:DD:EE:FF")
        val result = maskDevice(device, MaskingPolicy(maskMac = false, maskIp = false, maskDeviceName = false))
        assertEquals(device, result)
    }
}
