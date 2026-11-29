package com.droid.dolphy.intel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiProvisioningTest {

    @Test
    fun validWpa2PassphraseIsAccepted() {
        val result = validateSuggestion("Rumah-5G", "correct-horse", WifiSecurityMode.Wpa2)
        assertTrue(result is WifiSuggestionResult.Ready)
        assertEquals(WifiSecurityMode.Wpa2, (result as WifiSuggestionResult.Ready).request.security)
    }

    @Test
    fun shortAndLongPassphrasesAreRejected() {
        val short = validateSuggestion("Net", "1234567", WifiSecurityMode.Wpa2)
        assertEquals(
            WifiSuggestionRejection.PassphraseTooShort,
            (short as WifiSuggestionResult.Rejected).reason,
        )
        val long = validateSuggestion("Net", "z".repeat(64), WifiSecurityMode.Wpa2)
        assertEquals(
            WifiSuggestionRejection.PassphraseTooLong,
            (long as WifiSuggestionResult.Rejected).reason,
        )
    }

    @Test
    fun hex64PassphraseIsAccepted() {
        val result = validateSuggestion("Net", "0123456789abcdef".repeat(4), WifiSecurityMode.Wpa2)
        assertTrue(result is WifiSuggestionResult.Ready)
    }

    @Test
    fun openNetworksAreNeverSuggested() {
        val result = validateSuggestion("Cafe", "", WifiSecurityMode.Open)
        assertEquals(
            WifiSuggestionRejection.OpenNetworkNotSuggested,
            (result as WifiSuggestionResult.Rejected).reason,
        )
    }

    @Test
    fun ssidLengthIsMeasuredInBytes() {
        val result = validateSuggestion("é".repeat(17), "correct-horse", WifiSecurityMode.Wpa3)
        assertEquals(
            WifiSuggestionRejection.SsidTooLong,
            (result as WifiSuggestionResult.Rejected).reason,
        )
    }

    @Test
    fun qrPayloadIsParsedWithEscapedSeparators() {
        val result = parseWifiQrPayload("WIFI:T:WPA;S:Rumah\\;Kita;P:p\\;ass1234;;")
        assertTrue(result is WifiSuggestionResult.Ready)
        val request = (result as WifiSuggestionResult.Ready).request
        assertEquals("Rumah;Kita", request.ssid)
        assertEquals("p;ass1234", request.passphrase)
    }

    @Test
    fun qrPayloadWithWpa3MapsToWpa3() {
        val result = parseWifiQrPayload("WIFI:T:WPA3;S:Lab;P:supersecret;;")
        assertEquals(
            WifiSecurityMode.Wpa3,
            (result as WifiSuggestionResult.Ready).request.security,
        )
    }

    @Test
    fun nonWifiPayloadIsRejected() {
        val result = parseWifiQrPayload("https://example.com")
        assertTrue(result is WifiSuggestionResult.Rejected)
    }

    @Test
    fun failureReasonsExplainPlatformCodes() {
        assertTrue(explainWifiFailure("AUTHENTICATION_FAILURE").contains("passphrase"))
        assertTrue(explainWifiFailure(null).contains("did not report"))
    }
}
