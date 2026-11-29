package com.droid.dolphy.intel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionExportTest {

    private fun device(identity: String, name: String, address: String, transport: IntelTransport) =
        IntelDevice(
            identity = identity,
            displayName = name,
            transport = transport,
            address = address,
            services = listOf("0000180f-0000-1000-8000-00805f9b34fb"),
            connectionMethods = listOf(ConnectionMethod.BleGatt),
            verdict = CompatibilityVerdict.Supported,
            lastSeenEpochMs = 1L,
        )

    private fun session(id: String, devices: List<IntelDevice>) = ResearchSession(
        id = id,
        name = "Session $id",
        createdAtEpochMs = 1000L,
        devices = devices,
        modulesUsed = listOf(ModuleCatalog.deviceHub.id),
        manualObservations = listOf(
            ManualObservation(
                kind = ManualObservationKind.RouterWpsSetting,
                text = "WPS off on 192.168.1.1",
                verdict = ManualVerdict.Confirmed,
            ),
        ),
    )

    @Test
    fun exportMasksIdentifiersByDefault() {
        val json = buildSessionExport(
            sessions = listOf(
                session(
                    "a",
                    listOf(device("ble:AA:BB:CC:DD:EE:FF", "Galaxy Buds", "AA:BB:CC:DD:EE:FF", IntelTransport.Ble)),
                ),
            ),
            policy = MaskingPolicy(),
            exportedAtEpochMs = 42L,
        )

        assertFalse(json.contains("AA:BB:CC:DD:EE:FF"))
        assertFalse(json.contains("Galaxy Buds"))
        assertFalse(json.contains("192.168.1.1"))
        val root = JSONObject(json)
        assertEquals(SESSION_SCHEMA_VERSION, root.getInt("schemaVersion"))
        assertTrue(root.getJSONObject("masking").getBoolean("mac"))
        val exported = root.getJSONArray("sessions").getJSONObject(0)
        assertEquals("Ga***", exported.getJSONArray("devices").getJSONObject(0).getString("name"))
        assertEquals(
            EvidenceOrigin.Manual.name,
            exported.getJSONArray("manualObservations").getJSONObject(0).getString("origin"),
        )
    }

    @Test
    fun exportKeepsDataWhenMaskingDisabled() {
        val json = buildSessionExport(
            sessions = listOf(
                session("b", listOf(device("lan:10.0.0.5", "Router", "10.0.0.5", IntelTransport.WifiLan))),
            ),
            policy = MaskingPolicy(maskMac = false, maskIp = false, maskDeviceName = false),
            exportedAtEpochMs = 7L,
        )
        assertTrue(json.contains("10.0.0.5"))
        assertTrue(json.contains("Router"))
    }

    @Test
    fun diffReportsAppearDisappearAndChange() {
        val baseline = session(
            "base",
            listOf(
                device("ble:A", "One", "AA:AA:AA:AA:AA:01", IntelTransport.Ble),
                device("ble:B", "Two", "AA:AA:AA:AA:AA:02", IntelTransport.Ble),
            ),
        )
        val candidate = session(
            "next",
            listOf(
                device("ble:A", "One", "AA:AA:AA:AA:AA:01", IntelTransport.Ble).copy(
                    verdict = CompatibilityVerdict.Limited,
                ),
                device("ble:C", "Three", "AA:AA:AA:AA:AA:03", IntelTransport.Ble),
            ),
        )

        val diff = diffSessions(baseline, candidate)
        assertTrue(diff.comparable)
        assertEquals(listOf("ble:C"), diff.appeared)
        assertEquals(listOf("ble:B"), diff.disappeared)
        assertEquals(listOf("ble:A"), diff.changed)
        assertEquals(0, diff.unchangedCount)
    }

    @Test
    fun diffRefusesSessionsFromDifferentModules() {
        val baseline = session("base", emptyList())
        val candidate = baseline.copy(modulesUsed = listOf(ModuleCatalog.lanScan.id))
        val diff = diffSessions(baseline, candidate)
        assertFalse(diff.comparable)
        assertTrue(diff.incomparableReason != null)
    }

    @Test
    fun sessionLabelSummarisesCounts() {
        val label = sessionLabel(session("x", listOf(device("ble:Q", "Q", "AA:AA:AA:AA:AA:09", IntelTransport.Ble))))
        assertTrue(label.contains("1 devices"))
    }
}
