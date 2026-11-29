package com.droid.dolphy.intel

import com.droid.dolphy.AuditAnswer
import com.droid.dolphy.WpsAuditAnswers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntelLogicTest {

    private val capablePlatform = PlatformCapabilities(
        bluetoothSupported = true,
        bluetoothEnabled = true,
        bluetoothScanAllowed = true,
        bluetoothConnectAllowed = true,
        wifiAllowed = true,
        wifiDirectSupported = true,
        usbHostSupported = true,
        nfcSupported = true,
        irSupported = false,
        sdkInt = 34,
    )

    @Test
    fun bleWithServicesIsSupported() {
        val outcome = evaluateCompatibility(
            PeerFacts(IntelTransport.Ble, hasConnectableService = true),
            capablePlatform,
        )
        assertEquals(CompatibilityVerdict.Supported, outcome.verdict)
        assertTrue(outcome.reasons.contains(VerdictReason.BleGattAvailable))
    }

    @Test
    fun unknownEvidenceNeverBecomesSupported() {
        val outcome = evaluateCompatibility(PeerFacts(IntelTransport.Ble), capablePlatform)
        assertEquals(CompatibilityVerdict.Unknown, outcome.verdict)
        assertTrue(outcome.reasons.contains(VerdictReason.EvidenceIncomplete))
    }

    @Test
    fun bluetoothDisabledDegradesToLimited() {
        val platform = capablePlatform.copy(bluetoothEnabled = false)
        val outcome = evaluateCompatibility(
            PeerFacts(IntelTransport.BluetoothClassic),
            platform,
        )
        assertEquals(CompatibilityVerdict.Limited, outcome.verdict)
        assertTrue(outcome.reasons.contains(VerdictReason.BluetoothOff))
    }

    @Test
    fun lanWithoutProbeEvidenceStaysUnknown() {
        val outcome = evaluateCompatibility(PeerFacts(IntelTransport.WifiLan), capablePlatform)
        assertEquals(CompatibilityVerdict.Unknown, outcome.verdict)
    }

    @Test
    fun lanWithHttpPortIsSupportedAndListsMethods() {
        val facts = PeerFacts(
            transport = IntelTransport.WifiLan,
            reachableHttpPorts = listOf(80, 443),
            probedPortCount = 12,
        )
        val outcome = evaluateCompatibility(facts, capablePlatform)
        assertEquals(CompatibilityVerdict.Supported, outcome.verdict)
        val methods = availableConnectionMethods(facts, capablePlatform)
        assertTrue(methods.contains(ConnectionMethod.LanHttp))
        assertTrue(methods.contains(ConnectionMethod.WifiDirect))
    }

    @Test
    fun usbWithoutPermissionIsLimitedNotSupported() {
        val facts = PeerFacts(IntelTransport.Usb, usbPermissionGranted = false)
        val outcome = evaluateCompatibility(facts, capablePlatform)
        assertEquals(CompatibilityVerdict.Limited, outcome.verdict)
        assertTrue(outcome.reasons.contains(VerdictReason.UsbPermissionMissing))
        assertFalse(availableConnectionMethods(facts, capablePlatform).contains(ConnectionMethod.UsbHost))
    }

    @Test
    fun usbOnUnsupportedHostIsRejected() {
        val platform = capablePlatform.copy(usbHostSupported = false)
        val outcome = evaluateCompatibility(PeerFacts(IntelTransport.Usb), platform)
        assertEquals(CompatibilityVerdict.Unsupported, outcome.verdict)
        assertTrue(outcome.reasons.contains(VerdictReason.UsbHostMissing))
    }

    @Test
    fun diagnosticsAlwaysCarryEvidenceAndLimitation() {
        val readiness = DeviceReadiness(
            sdkInt = 34,
            btSupported = true,
            btEnabled = false,
            bleSupported = true,
            scanPermissionGranted = false,
            connectPermissionGranted = false,
            wifiPermissionGranted = false,
            locationPermissionGranted = false,
            usbHostSupported = true,
            nfcSupported = true,
            nfcEnabled = false,
            irSupported = false,
            wifiDirectSupported = true,
        )
        val items = buildDiagnostics(readiness, emptyList())
        assertTrue(items.isNotEmpty())
        items.forEach { item ->
            assertTrue("evidence missing for ${item.id}", item.evidence.isNotBlank())
            assertTrue("limitation missing for ${item.id}", item.limitation.isNotBlank())
            assertTrue("recommendation missing for ${item.id}", item.recommendation.isNotBlank())
        }
        assertEquals(
            DiagnosticResult.Fail,
            items.first { it.id == "bluetooth_permissions" }.result,
        )
        assertEquals(
            DiagnosticResult.NotTested,
            items.first { it.id == "usb_host" }.result,
        )
    }

    @Test
    fun wpsDiagnosticsStayMarkedManual() {
        val readiness = DeviceStateForTest.ready
        val manual = WpsAuditAnswers(
            wpsPinEnabled = AuditAnswer.Yes,
            strongEncryption = AuditAnswer.Yes,
            firmwareCurrent = AuditAnswer.Yes,
            remoteManagementDisabled = AuditAnswer.Yes,
        )
        val item = buildDiagnostics(readiness, emptyList(), manual)
            .first { it.id == "wps_manual" }
        assertEquals(EvidenceOrigin.Manual, item.origin)
        assertEquals(DiagnosticResult.Fail, item.result)
        assertTrue(item.limitation.contains("never"))
    }

    @Test
    fun moduleStatesBlockOnMissingHardware() {
        val noUsb = DeviceStateForTest.ready.copy(usbHostSupported = false)
        val state = resolveModuleState(ModuleCatalog.usbMetadata, noUsb)
        assertFalse(state.supported)
        assertTrue(state.blockingReasons.contains(ModuleBlocker.UsbHostUnsupported))

        val noBluetooth = DeviceStateForTest.ready.copy(btSupported = false, btEnabled = false)
        val ble = resolveModuleState(ModuleCatalog.bleProfile, noBluetooth)
        assertTrue(ble.blockingReasons.contains(ModuleBlocker.BluetoothUnsupported))

        val offline = resolveModuleState(ModuleCatalog.wpsAudit, noUsb)
        assertTrue(offline.supported)
    }

    @Test
    fun provisioningRequiresApi29() {
        val old = DeviceStateForTest.ready.copy(sdkInt = 28)
        val state = resolveModuleState(ModuleCatalog.wifiProvisioning, old)
        assertTrue(state.blockingReasons.contains(ModuleBlocker.OsTooOld))
    }

    @Test
    fun wpsPinChecksumAcceptsKnownValidFormat() {
        assertTrue(isFormatValidWpsPin("12345670"))
        assertFalse(isFormatValidWpsPin("12345678"))
        assertFalse(isFormatValidWpsPin("11111111"))
        assertFalse(isFormatValidWpsPin("1234567"))
    }

    @Test
    fun wpsPolicyForbidsAutomatedAttempts() {
        assertFalse(ManualPinPolicy.allowsAutomatedAttempts)
        assertFalse(ManualPinPolicy.allowsWordlistIteration)
        assertFalse(ManualPinPolicy.allowsAssociation)
    }
}

internal object DeviceStateForTest {
    val ready = DeviceReadiness(
        sdkInt = 34,
        btSupported = true,
        btEnabled = true,
        bleSupported = true,
        scanPermissionGranted = true,
        connectPermissionGranted = true,
        wifiPermissionGranted = true,
        locationPermissionGranted = true,
        usbHostSupported = true,
        nfcSupported = true,
        nfcEnabled = true,
        irSupported = false,
        wifiDirectSupported = true,
    )
}
