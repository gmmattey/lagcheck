package com.lagcheck.android.data

import android.content.Context
import com.lagcheck.domain.rules.DiagnosticsHostKind
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReadingResult
import com.lagcheck.domain.rules.DiagnosticsReadingStatus
import com.lagcheck.domain.rules.DiagnosticsTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.UUID

/** Chave estável por destino validado (`host:port`, ou `[ipv6]:port`). */
fun DiagnosticsTarget.toTargetKey(): String =
    if (kind == DiagnosticsHostKind.IPV6) "[$host]:$port" else "$host:$port"

/** Alvo favorito salvo em DX-04 (completamente isolado de `FavoriteGames`). */
data class SavedDiagnosticsTarget(
    val targetKey: String,
    val host: String,
    val port: Int,
    val kind: DiagnosticsHostKind,
    val label: String? = null,
    val savedAtMillis: Long
)

/** Registro neutro de DX-04 (completamente isolado de `measurement_history.json` e `stability-summary-v2`). */
data class DiagnosticsHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val targetKey: String,
    val host: String,
    val port: Int,
    val kind: DiagnosticsHostKind,
    val timestampMillis: Long,
    val protocol: DiagnosticsProtocol,
    val status: DiagnosticsReadingStatus,
    val plannedCount: Int,
    val validCount: Int,
    val failureCount: Int,
    val p50Ms: Double? = null,
    val p95Ms: Double? = null,
    val minMs: Double? = null,
    val maxMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercentage: Double? = null,
    val usedIp: String? = null,
    val resolvedIps: List<String> = emptyList(),
    val networkType: String? = null
)

/**
 * Persistência local isolada para Diagnostics Core (DX-04, Decisão 178):
 * - Favoritos em `diagnostics_saved_targets.json`
 * - Histórico em `diagnostics_history.json` (retenção: 90 dias e até 100 registros por `targetKey`)
 * - Nunca toca em `measurement_history.json`, `stability-summary-v2` nem `FavoriteGames`.
 */
class DiagnosticsRepository internal constructor(
    private val targetsFile: File,
    private val historyFile: File,
    private val nowMillis: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(
        targetsFile = File(context.filesDir, TARGETS_FILE_NAME),
        historyFile = File(context.filesDir, HISTORY_FILE_NAME)
    )

    private val lock = Any()
    private val _savedTargets = MutableStateFlow<List<SavedDiagnosticsTarget>>(emptyList())
    val savedTargets: StateFlow<List<SavedDiagnosticsTarget>> = _savedTargets.asStateFlow()

    private val _history = MutableStateFlow<List<DiagnosticsHistoryEntry>>(emptyList())
    val history: StateFlow<List<DiagnosticsHistoryEntry>> = _history.asStateFlow()

    init {
        synchronized(lock) {
            loadTargetsLocked()
            loadHistoryLocked()
        }
    }

    fun saveTarget(target: DiagnosticsTarget, label: String? = null): SavedDiagnosticsTarget {
        val key = target.toTargetKey()
        val entry = SavedDiagnosticsTarget(
            targetKey = key,
            host = target.host,
            port = target.port,
            kind = target.kind,
            label = label?.trim()?.takeIf { it.isNotEmpty() },
            savedAtMillis = nowMillis()
        )
        synchronized(lock) {
            val updated = listOf(entry) + _savedTargets.value.filterNot { it.targetKey == key }
            _savedTargets.value = updated
            writeTargetsLocked(updated)
        }
        return entry
    }

    fun removeTarget(targetKey: String): Boolean {
        synchronized(lock) {
            val current = _savedTargets.value
            val updated = current.filterNot { it.targetKey == targetKey }
            if (updated.size == current.size) return false
            _savedTargets.value = updated
            writeTargetsLocked(updated)
            return true
        }
    }

    fun isTargetSaved(targetKey: String): Boolean =
        _savedTargets.value.any { it.targetKey == targetKey }

    fun recordResult(
        target: DiagnosticsTarget,
        reading: DiagnosticsReadingResult,
        usedIp: String?,
        resolvedIps: List<String>,
        networkType: String?
    ): DiagnosticsHistoryEntry {
        val now = nowMillis()
        val entry = DiagnosticsHistoryEntry(
            targetKey = target.toTargetKey(),
            host = target.host,
            port = target.port,
            kind = target.kind,
            timestampMillis = now,
            protocol = reading.protocol,
            status = reading.status,
            plannedCount = reading.plannedCount,
            validCount = reading.validCount,
            failureCount = reading.failureCount,
            p50Ms = reading.p50Ms,
            p95Ms = reading.p95Ms,
            minMs = reading.minMs,
            maxMs = reading.maxMs,
            jitterMs = reading.jitterMs,
            packetLossPercentage = reading.packetLossPercentage,
            usedIp = usedIp,
            resolvedIps = resolvedIps,
            networkType = networkType
        )
        synchronized(lock) {
            val updated = DiagnosticsHistoryRetentionPolicy.apply(
                items = listOf(entry) + _history.value,
                nowMillis = now
            )
            _history.value = updated
            writeHistoryLocked(updated)
        }
        return entry
    }

    fun clearHistory() {
        synchronized(lock) {
            _history.value = emptyList()
            if (historyFile.exists()) {
                runCatching { historyFile.delete() }
            }
        }
    }

    fun historyForTarget(targetKey: String): List<DiagnosticsHistoryEntry> =
        _history.value.filter { it.targetKey == targetKey }

    private fun loadTargetsLocked() {
        if (!targetsFile.exists()) {
            _savedTargets.value = emptyList()
            return
        }
        _savedTargets.value = runCatching {
            DiagnosticsStorageMapper.targetsFromJson(targetsFile.readText())
        }.getOrElse { emptyList() }
    }

    private fun loadHistoryLocked() {
        if (!historyFile.exists()) {
            _history.value = emptyList()
            return
        }
        val loaded = runCatching {
            DiagnosticsStorageMapper.historyFromJson(historyFile.readText())
        }.getOrElse { emptyList() }
        val retained = DiagnosticsHistoryRetentionPolicy.apply(loaded, nowMillis())
        _history.value = retained
        if (retained != loaded) {
            writeHistoryLocked(retained)
        }
    }

    private fun writeTargetsLocked(items: List<SavedDiagnosticsTarget>) {
        runCatching {
            targetsFile.parentFile?.mkdirs()
            targetsFile.writeText(DiagnosticsStorageMapper.targetsToJson(items))
        }
    }

    private fun writeHistoryLocked(items: List<DiagnosticsHistoryEntry>) {
        runCatching {
            historyFile.parentFile?.mkdirs()
            historyFile.writeText(DiagnosticsStorageMapper.historyToJson(items))
        }
    }

    companion object {
        const val TARGETS_FILE_NAME = "diagnostics_saved_targets.json"
        const val HISTORY_FILE_NAME = "diagnostics_history.json"
    }
}

internal object DiagnosticsHistoryRetentionPolicy {
    const val RETENTION_DAYS = 90L
    const val MAX_ENTRIES_PER_TARGET = 100
    private const val DAY_MILLIS = 86_400_000L

    fun apply(items: List<DiagnosticsHistoryEntry>, nowMillis: Long): List<DiagnosticsHistoryEntry> {
        val cutoff = nowMillis - RETENTION_DAYS * DAY_MILLIS
        val countByTarget = mutableMapOf<String, Int>()
        return items.asSequence()
            .filter { it.timestampMillis >= cutoff }
            .sortedByDescending { it.timestampMillis }
            .filter { entry ->
                val count = countByTarget[entry.targetKey] ?: 0
                if (count >= MAX_ENTRIES_PER_TARGET) {
                    false
                } else {
                    countByTarget[entry.targetKey] = count + 1
                    true
                }
            }
            .toList()
    }
}

internal object DiagnosticsStorageMapper {
    private val json = Json { ignoreUnknownKeys = true }

    fun targetsToJson(items: List<SavedDiagnosticsTarget>): String =
        buildJsonArray {
            items.forEach { item ->
                add(
                    buildJsonObject {
                        put("targetKey", JsonPrimitive(item.targetKey))
                        put("host", JsonPrimitive(item.host))
                        put("port", JsonPrimitive(item.port))
                        put("kind", JsonPrimitive(item.kind.name))
                        put("label", item.label?.let(::JsonPrimitive) ?: JsonNull)
                        put("savedAtMillis", JsonPrimitive(item.savedAtMillis))
                    }
                )
            }
        }.toString()

    fun targetsFromJson(raw: String): List<SavedDiagnosticsTarget> {
        val arr = json.parseToJsonElement(raw).jsonArray
        return arr.mapNotNull { el ->
            runCatching {
                val obj = el.jsonObject
                SavedDiagnosticsTarget(
                    targetKey = obj.reqString("targetKey"),
                    host = obj.reqString("host"),
                    port = obj.reqInt("port"),
                    kind = DiagnosticsHostKind.valueOf(obj.reqString("kind")),
                    label = obj.optString("label"),
                    savedAtMillis = obj.reqLong("savedAtMillis")
                )
            }.getOrNull()
        }
    }

    fun historyToJson(items: List<DiagnosticsHistoryEntry>): String =
        buildJsonArray {
            items.forEach { item ->
                add(
                    buildJsonObject {
                        put("id", JsonPrimitive(item.id))
                        put("targetKey", JsonPrimitive(item.targetKey))
                        put("host", JsonPrimitive(item.host))
                        put("port", JsonPrimitive(item.port))
                        put("kind", JsonPrimitive(item.kind.name))
                        put("timestampMillis", JsonPrimitive(item.timestampMillis))
                        put("protocol", JsonPrimitive(item.protocol.name))
                        put("status", JsonPrimitive(item.status.name))
                        put("plannedCount", JsonPrimitive(item.plannedCount))
                        put("validCount", JsonPrimitive(item.validCount))
                        put("failureCount", JsonPrimitive(item.failureCount))
                        put("p50Ms", item.p50Ms?.let(::JsonPrimitive) ?: JsonNull)
                        put("p95Ms", item.p95Ms?.let(::JsonPrimitive) ?: JsonNull)
                        put("minMs", item.minMs?.let(::JsonPrimitive) ?: JsonNull)
                        put("maxMs", item.maxMs?.let(::JsonPrimitive) ?: JsonNull)
                        put("jitterMs", item.jitterMs?.let(::JsonPrimitive) ?: JsonNull)
                        put("packetLossPercentage", item.packetLossPercentage?.let(::JsonPrimitive) ?: JsonNull)
                        put("usedIp", item.usedIp?.let(::JsonPrimitive) ?: JsonNull)
                        put("resolvedIps", JsonArray(item.resolvedIps.map(::JsonPrimitive)))
                        put("networkType", item.networkType?.let(::JsonPrimitive) ?: JsonNull)
                    }
                )
            }
        }.toString()

    fun historyFromJson(raw: String): List<DiagnosticsHistoryEntry> {
        val arr = json.parseToJsonElement(raw).jsonArray
        return arr.mapNotNull { el ->
            runCatching {
                val obj = el.jsonObject
                DiagnosticsHistoryEntry(
                    id = obj.reqString("id"),
                    targetKey = obj.reqString("targetKey"),
                    host = obj.reqString("host"),
                    port = obj.reqInt("port"),
                    kind = DiagnosticsHostKind.valueOf(obj.reqString("kind")),
                    timestampMillis = obj.reqLong("timestampMillis"),
                    protocol = DiagnosticsProtocol.valueOf(obj.reqString("protocol")),
                    status = DiagnosticsReadingStatus.valueOf(obj.reqString("status")),
                    plannedCount = obj.reqInt("plannedCount"),
                    validCount = obj.reqInt("validCount"),
                    failureCount = obj.reqInt("failureCount"),
                    p50Ms = obj.optDouble("p50Ms"),
                    p95Ms = obj.optDouble("p95Ms"),
                    minMs = obj.optDouble("minMs"),
                    maxMs = obj.optDouble("maxMs"),
                    jitterMs = obj.optDouble("jitterMs"),
                    packetLossPercentage = obj.optDouble("packetLossPercentage"),
                    usedIp = obj.optString("usedIp"),
                    resolvedIps = obj["resolvedIps"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                    networkType = obj.optString("networkType")
                )
            }.getOrNull()
        }
    }

    private fun JsonObject.reqString(key: String): String =
        getValue(key).jsonPrimitive.contentOrNull ?: error("Missing $key")

    private fun JsonObject.reqInt(key: String): Int =
        getValue(key).jsonPrimitive.intOrNull ?: error("Missing $key")

    private fun JsonObject.reqLong(key: String): Long =
        getValue(key).jsonPrimitive.longOrNull ?: error("Missing $key")

    private fun JsonObject.optString(key: String): String? {
        val el = this[key] ?: return null
        if (el is JsonNull) return null
        return el.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.optDouble(key: String): Double? {
        val el = this[key] ?: return null
        if (el is JsonNull) return null
        return el.jsonPrimitive.doubleOrNull?.takeIf { it.isFinite() && it >= 0.0 }
    }
}
