package com.droid.dolphy.intel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * On-device session storage. Sessions live in app-private storage as JSON so the research history
 * survives process death and can be reopened later without a database migration.
 */
class SessionRepository(context: Context) {

    private val file = context.applicationContext
        .let { java.io.File(it.filesDir, "intel-sessions.json") }

    fun load(): List<ResearchSession> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val root = JSONObject(file.readText())
            val array = root.optJSONArray("sessions") ?: JSONArray()
            (0 until array.length()).mapNotNull { index -> parseSession(array.optJSONObject(index) ?: return@mapNotNull null) }
        }.getOrDefault(emptyList())
    }

    fun save(sessions: List<ResearchSession>) {
        val root = JSONObject().apply {
            put("schemaVersion", SESSION_SCHEMA_VERSION)
            put("sessions", JSONArray().apply { sessions.forEach { put(it.toJson()) } })
        }
        runCatching { file.writeText(root.toString()) }
    }

    fun append(session: ResearchSession): List<ResearchSession> {
        val updated = load() + session
        save(updated)
        return updated
    }

    fun delete(id: String): List<ResearchSession> {
        val updated = load().filterNot { it.id == id }
        save(updated)
        return updated
    }

    private fun parseSession(json: JSONObject): ResearchSession = ResearchSession(
        id = json.optString("id"),
        name = json.optString("name"),
        createdAtEpochMs = json.optLong("createdAtEpochMs"),
        note = json.optString("note"),
        devices = json.optJSONArray("devices").let { array ->
            if (array == null) emptyList() else (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                IntelDevice(
                    identity = item.optString("identity"),
                    displayName = item.optString("name"),
                    transport = runCatching {
                        IntelTransport.valueOf(item.optString("transport"))
                    }.getOrDefault(IntelTransport.Ble),
                    address = item.optString("address"),
                    vendor = item.optString("vendor").takeIf { it.isNotEmpty() },
                    model = item.optString("model").takeIf { it.isNotEmpty() },
                    rssi = if (item.has("rssi")) item.optInt("rssi") else null,
                    services = item.optJSONArray("services").toStringList(),
                    connectionMethods = item.optJSONArray("connectionMethods").toStringList().mapNotNull { name ->
                        runCatching { ConnectionMethod.valueOf(name) }.getOrNull()
                    },
                    verdict = runCatching {
                        CompatibilityVerdict.valueOf(item.optString("verdict"))
                    }.getOrDefault(CompatibilityVerdict.Unknown),
                    origin = runCatching {
                        EvidenceOrigin.valueOf(item.optString("origin"))
                    }.getOrDefault(EvidenceOrigin.Measured),
                    lastSeenEpochMs = item.optLong("lastSeenEpochMs"),
                    notes = item.optString("notes").takeIf { it.isNotEmpty() },
                )
            }
        },
        diagnostics = json.optJSONArray("diagnostics").let { array ->
            if (array == null) emptyList() else (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                DiagnosticItem(
                    id = item.optString("id"),
                    title = item.optString("title"),
                    result = runCatching {
                        DiagnosticResult.valueOf(item.optString("result"))
                    }.getOrDefault(DiagnosticResult.NotTested),
                    evidence = item.optString("evidence"),
                    limitation = item.optString("limitation"),
                    recommendation = item.optString("recommendation"),
                    origin = runCatching {
                        EvidenceOrigin.valueOf(item.optString("origin"))
                    }.getOrDefault(EvidenceOrigin.Measured),
                )
            }
        },
        manualObservations = json.optJSONArray("manualObservations").let { array ->
            if (array == null) emptyList() else (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                ManualObservation(
                    kind = runCatching {
                        ManualObservationKind.valueOf(item.optString("kind"))
                    }.getOrDefault(ManualObservationKind.Other),
                    text = item.optString("text"),
                    verdict = runCatching {
                        ManualVerdict.valueOf(item.optString("verdict"))
                    }.getOrDefault(ManualVerdict.Unknown),
                )
            }
        },
        modulesUsed = json.optJSONArray("modulesUsed").toStringList(),
    )

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optString(it).takeIf { value -> value.isNotEmpty() } }
    }
}
