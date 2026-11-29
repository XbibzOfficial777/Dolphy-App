package com.droid.dolphy.intel

import org.json.JSONArray
import org.json.JSONObject

/**
 * Session serialization, comparison, and the JSON export format.
 *
 * Everything here is pure: the UI passes in the current session list and receives a string, so the
 * whole export path is covered by JVM unit tests without touching the filesystem.
 */

const val SESSION_SCHEMA_VERSION = 1

private const val KEY_SCHEMA = "schemaVersion"
private const val KEY_SESSIONS = "sessions"

fun ResearchSession.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("createdAtEpochMs", createdAtEpochMs)
    put("note", note)
    put("transportSummary", devices.groupingBy { it.transport.name }.eachCount().toJsonObject())
    put("devices", JSONArray().apply {
        devices.forEach { device ->
            put(JSONObject().apply {
                put("identity", device.identity)
                put("name", device.displayName)
                put("transport", device.transport.name)
                put("address", device.address)
                device.vendor?.let { put("vendor", it) }
                device.model?.let { put("model", it) }
                device.rssi?.let { put("rssi", it) }
                put("services", JSONArray(device.services))
                put("connectionMethods", JSONArray(device.connectionMethods.map { it.name }))
                put("verdict", device.verdict.name)
                put("origin", device.origin.name)
                put("lastSeenEpochMs", device.lastSeenEpochMs)
                device.notes?.let { put("notes", it) }
            })
        }
    })
    put("diagnostics", JSONArray().apply {
        diagnostics.forEach { item ->
            put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("result", item.result.name)
                put("evidence", item.evidence)
                put("limitation", item.limitation)
                put("recommendation", item.recommendation)
                put("origin", item.origin.name)
            })
        }
    })
    put("manualObservations", JSONArray().apply {
        manualObservations.forEach { observation ->
            put(JSONObject().apply {
                put("kind", observation.kind.name)
                put("text", observation.text)
                put("verdict", observation.verdict.name)
                put("origin", EvidenceOrigin.Manual.name)
            })
        }
    })
    put("modulesUsed", JSONArray(modulesUsed))
}

private fun Map<String, Int>.toJsonObject(): JSONObject = JSONObject().apply {
    forEach { (key, value) -> put(key, value) }
}

/** Builds the complete export document. Masking is applied here so no caller can skip it by accident. */
fun buildSessionExport(
    sessions: List<ResearchSession>,
    policy: MaskingPolicy,
    exportedAtEpochMs: Long,
): String {
    val masked = sessions.map { session ->
        session.copy(
            devices = session.devices.map { maskDevice(it, policy) },
            diagnostics = session.diagnostics.map { item ->
                item.copy(evidence = maskFreeText(item.evidence))
            },
            manualObservations = session.manualObservations.map { observation ->
                observation.copy(text = maskFreeText(observation.text))
            },
            note = maskFreeText(session.note),
        )
    }
    return JSONObject().apply {
        put(KEY_SCHEMA, SESSION_SCHEMA_VERSION)
        put("exportedAtEpochMs", exportedAtEpochMs)
        put("masking", JSONObject().apply {
            put("mac", policy.maskMac)
            put("ip", policy.maskIp)
            put("deviceName", policy.maskDeviceName)
        })
        put("disclaimer", EXPORT_DISCLAIMER)
        put(KEY_SESSIONS, JSONArray().apply { masked.forEach { put(it.toJson()) } })
    }.toString(2)
}

const val EXPORT_DISCLAIMER =
    "Automated entries come from Android APIs or network responses during the session. " +
        "Manual entries were typed by the user. Unverified entries are declared by a module but not " +
        "confirmed on physical hardware. Dolphy never attempts WPS PIN guesses or credential brute force."

/** Compares two sessions by identity, reporting what appeared, disappeared, or changed. */
fun diffSessions(baseline: ResearchSession, candidate: ResearchSession): SessionDiff {
    if (baseline.modulesUsed.toSet() != candidate.modulesUsed.toSet()) {
        return SessionDiff(
            appeared = emptyList(),
            disappeared = emptyList(),
            changed = emptyList(),
            unchangedCount = 0,
            comparable = false,
            incomparableReason = "Sessions were produced by different modules, so their device sets are not comparable.",
        )
    }

    val baselineById = baseline.devices.associateBy { it.identity }
    val candidateById = candidate.devices.associateBy { it.identity }

    val appeared = candidateById.keys - baselineById.keys
    val disappeared = baselineById.keys - candidateById.keys
    val changed = (baselineById.keys intersect candidateById.keys).filter { id ->
        val before = baselineById.getValue(id)
        val after = candidateById.getValue(id)
        before.transport != after.transport ||
            before.verdict != after.verdict ||
            before.services.toSet() != after.services.toSet()
    }
    val unchanged = (baselineById.keys intersect candidateById.keys).size - changed.size

    return SessionDiff(
        appeared = appeared.sorted(),
        disappeared = disappeared.sorted(),
        changed = changed.sorted(),
        unchangedCount = unchanged,
        comparable = true,
    )
}

/** Short label used by the session list. */
fun sessionLabel(session: ResearchSession): String =
    "${session.name} · ${session.devices.size} devices · ${session.diagnostics.size} checks"
