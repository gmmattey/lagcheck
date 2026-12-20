package com.lagcheck.enginehost

import com.lagcheck.domain.rules.DiagnosticsHostKind
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReadingResult
import com.lagcheck.domain.rules.DiagnosticsReadingStatus
import com.lagcheck.domain.rules.DiagnosticsTarget
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

internal fun DiagnosticsTarget.toTargetKey(): String =
    if (kind == DiagnosticsHostKind.IPV6) "[$host]:$port" else "$host:$port"

internal data class SavedDiagnosticsTargetEntry(
    val targetKey: String,
    val host: String,
    val port: Int,
    val kind: DiagnosticsHostKind,
    val label: String?,
    val savedAtEpochMs: Long,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("targetKey", targetKey)
        put("host", host)
        put("port", port)
        put("kind", kind.name)
        label?.let { put("label", it) }
        put("savedAtEpochMs", savedAtEpochMs)
    }
}

internal data class DiagnosticsHistoryEntryV2(
    val id: String,
    val targetKey: String,
    val host: String,
    val port: Int,
    val kind: DiagnosticsHostKind,
    val capturedAtEpochMs: Long,
    val protocol: DiagnosticsProtocol,
    val status: DiagnosticsReadingStatus,
    val plannedCount: Int,
    val validCount: Int,
    val failureCount: Int,
    val timeoutCount: Int,
    val transportErrorCount: Int,
    val invalidResponseCount: Int,
    val p50Ms: Double?,
    val p95Ms: Double?,
    val minMs: Double?,
    val maxMs: Double?,
    val jitterMs: Double?,
    val packetLossPercentage: Double?,
    val usedIp: String?,
    val resolvedIps: List<String>,
    val observedTransport: String,
    val tcpAbortedAfter5Failures: Boolean,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("targetKey", targetKey)
        put("host", host)
        put("port", port)
        put("kind", kind.name)
        put("capturedAtEpochMs", capturedAtEpochMs)
        put("protocol", protocol.name)
        put("status", status.name)
        put("plannedCount", plannedCount)
        put("validCount", validCount)
        put("failureCount", failureCount)
        put("timeoutCount", timeoutCount)
        put("transportErrorCount", transportErrorCount)
        put("invalidResponseCount", invalidResponseCount)
        p50Ms?.let { put("p50Ms", it) }
        p95Ms?.let { put("p95Ms", it) }
        minMs?.let { put("minMs", it) }
        maxMs?.let { put("maxMs", it) }
        jitterMs?.let { put("jitterMs", it) }
        packetLossPercentage?.let { put("packetLossPercentage", it) }
        usedIp?.let { put("usedIp", it) }
        put("resolvedIps", buildJsonArray { resolvedIps.forEach { add(JsonPrimitive(it)) } })
        put("observedTransport", observedTransport)
        put("tcpAbortedAfter5Failures", tcpAbortedAfter5Failures)
    }
}

/**
 * Persistência isolada para DX-04 (alvos salvos e histórico do Raio-X) com escrita atômica,
 * retenção de 90 dias e até 100 registros por destino, espelhando `DiagnosticsRepository` do Android.
 */
internal class DiagnosticsStore(
    private val dataDir: Path,
    private val clockMillis: () -> Long,
    private val onBeforePersistHistory: () -> Unit = {},
) {
    private val targetsFile: Path = dataDir.resolve(TARGETS_FILE_NAME)
    private val historyFile: Path = dataDir.resolve(HISTORY_FILE_NAME)
    private val lockFile: Path = dataDir.resolve(".diagnostics.lock")
    private val lock = dirLock(dataDir)

    private var targetsWritable = true
    private val targets = mutableListOf<SavedDiagnosticsTargetEntry>()

    private var historyWritable = true
    private val history = mutableListOf<DiagnosticsHistoryEntryV2>()

    fun nowMillis(): Long = clockMillis()

    fun listTargets(): List<SavedDiagnosticsTargetEntry> = withStoreLock {
        syncTargetsFromDiskLocked()
        targets.toList()
    }

    fun saveTarget(target: DiagnosticsTarget, label: String?): List<SavedDiagnosticsTargetEntry> = withStoreLock {
        syncTargetsFromDiskLocked()
        val key = target.toTargetKey()
        val cleanLabel = label?.trim()?.takeIf { it.isNotEmpty() }
        val entry = SavedDiagnosticsTargetEntry(
            targetKey = key,
            host = target.host,
            port = target.port,
            kind = target.kind,
            label = cleanLabel,
            savedAtEpochMs = clockMillis(),
        )
        val updated = listOf(entry) + targets.filterNot { it.targetKey == key }
        targets.clear()
        targets.addAll(updated)
        persistTargetsLocked()
        targets.toList()
    }

    fun removeTarget(targetKey: String): List<SavedDiagnosticsTargetEntry> = withStoreLock {
        syncTargetsFromDiskLocked()
        val updated = targets.filterNot { it.targetKey == targetKey }
        if (updated.size != targets.size) {
            targets.clear()
            targets.addAll(updated)
            persistTargetsLocked()
        }
        targets.toList()
    }

    fun listHistory(): List<DiagnosticsHistoryEntryV2> = withStoreLock {
        val hadExpiredOnDisk = syncHistoryFromDiskLocked()
        if (hadExpiredOnDisk) {
            persistHistoryLocked()
        }
        history.toList()
    }

    fun recordHistory(
        target: DiagnosticsTarget,
        reading: DiagnosticsReadingResult,
        usedIp: String?,
        resolvedIps: List<String>,
        observedTransport: String,
        tcpAbortedAfter5Failures: Boolean,
        capturedAtEpochMs: Long = clockMillis(),
    ): DiagnosticsHistoryEntryV2 = withStoreLock {
        syncHistoryFromDiskLocked()
        val entry = DiagnosticsHistoryEntryV2(
            id = UUID.randomUUID().toString(),
            targetKey = target.toTargetKey(),
            host = target.host,
            port = target.port,
            kind = target.kind,
            capturedAtEpochMs = capturedAtEpochMs,
            protocol = reading.protocol,
            status = reading.status,
            plannedCount = reading.plannedCount,
            validCount = reading.validCount,
            failureCount = reading.failureCount,
            timeoutCount = reading.timeoutCount,
            transportErrorCount = reading.transportErrorCount,
            invalidResponseCount = reading.invalidResponseCount,
            p50Ms = reading.p50Ms,
            p95Ms = reading.p95Ms,
            minMs = reading.minMs,
            maxMs = reading.maxMs,
            jitterMs = reading.jitterMs,
            packetLossPercentage = reading.packetLossPercentage,
            usedIp = usedIp,
            resolvedIps = resolvedIps,
            observedTransport = observedTransport,
            tcpAbortedAfter5Failures = tcpAbortedAfter5Failures,
        )
        val retained = applyRetention(listOf(entry) + history, capturedAtEpochMs)
        history.clear()
        history.addAll(retained)
        persistHistoryLocked()
        entry
    }

    fun clearHistory(): List<DiagnosticsHistoryEntryV2> = withStoreLock {
        syncHistoryFromDiskLocked()
        history.clear()
        persistHistoryLocked()
        emptyList()
    }

    private inline fun <T> withStoreLock(block: () -> T): T = synchronized(lock) {
        var channel: FileChannel? = null
        var fileLock: FileLock? = null
        try {
            runCatching {
                Files.createDirectories(dataDir)
                val ch = FileChannel.open(
                    lockFile,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                )
                channel = ch
                fileLock = ch.lock()
            }
            return block()
        } finally {
            runCatching { fileLock?.release() }
            runCatching { channel?.close() }
        }
    }

    private fun syncTargetsFromDiskLocked() {
        if (!Files.exists(targetsFile)) {
            targetsWritable = true
            targets.clear()
            return
        }
        val size = runCatching { Files.size(targetsFile) }.getOrElse { -1L }
        if (size <= 0L || size > MAXIMUM_FILE_BYTES) {
            targetsWritable = false
            targets.clear()
            return
        }
        val parsed = runCatching {
            val text = Files.readString(targetsFile, StandardCharsets.UTF_8)
            parseTargetsDocument(text)
        }.getOrNull()
        if (parsed == null) {
            targetsWritable = false
            targets.clear()
            return
        }
        targetsWritable = true
        targets.clear()
        targets.addAll(parsed)
    }

    private fun syncHistoryFromDiskLocked(): Boolean {
        if (!Files.exists(historyFile)) {
            historyWritable = true
            history.clear()
            return false
        }
        val size = runCatching { Files.size(historyFile) }.getOrElse { -1L }
        if (size <= 0L || size > MAXIMUM_FILE_BYTES) {
            historyWritable = false
            history.clear()
            return false
        }
        val parsed = runCatching {
            val text = Files.readString(historyFile, StandardCharsets.UTF_8)
            parseHistoryDocument(text)
        }.getOrNull()
        if (parsed == null) {
            historyWritable = false
            history.clear()
            return false
        }
        historyWritable = true
        val retained = applyRetention(parsed, clockMillis())
        history.clear()
        history.addAll(retained)
        return retained.size != parsed.size
    }

    private fun persistTargetsLocked() {
        if (!targetsWritable) return
        val payload = buildJsonObject {
            put("version", CURRENT_VERSION)
            put("targets", buildJsonArray { targets.forEach { add(it.toJson()) } })
        }
        writeAtomic(targetsFile, ".diagnostics-targets", HostJson.encode(payload))
    }

    private fun persistHistoryLocked() {
        if (!historyWritable) return
        onBeforePersistHistory()
        val payload = buildJsonObject {
            put("version", CURRENT_VERSION)
            put("entries", buildJsonArray { history.forEach { add(it.toJson()) } })
        }
        writeAtomic(historyFile, ".diagnostics-history", HostJson.encode(payload))
    }

    private fun writeAtomic(targetFile: Path, tempPrefix: String, encoded: String) {
        runCatching {
            Files.createDirectories(dataDir)
            val bytes = encoded.toByteArray(StandardCharsets.UTF_8)
            if (bytes.size.toLong() > MAXIMUM_FILE_BYTES) return
            val tmpFile = dataDir.resolve("$tempPrefix.${UUID.randomUUID()}.tmp")
            try {
                Files.write(tmpFile, bytes)
                try {
                    Files.move(
                        tmpFile,
                        targetFile,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(tmpFile, targetFile, StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                runCatching { Files.deleteIfExists(tmpFile) }
            }
        }
    }

    private fun applyRetention(
        source: List<DiagnosticsHistoryEntryV2>,
        nowMillis: Long,
    ): List<DiagnosticsHistoryEntryV2> {
        val cutoff = nowMillis - RETENTION_DAYS * DAY_MILLIS
        val countsByTarget = HashMap<String, Int>()
        return source.asSequence()
            .filter { it.capturedAtEpochMs > 0L && it.capturedAtEpochMs >= cutoff }
            .sortedByDescending { it.capturedAtEpochMs }
            .filter { entry ->
                val count = countsByTarget[entry.targetKey] ?: 0
                if (count >= MAX_ENTRIES_PER_TARGET) {
                    false
                } else {
                    countsByTarget[entry.targetKey] = count + 1
                    true
                }
            }
            .toList()
    }

    private fun parseTargetsDocument(text: String): List<SavedDiagnosticsTargetEntry>? {
        val root = HostJson.parse(text)
        val version = root.strictInt("version") ?: return null
        if (version != CURRENT_VERSION) return null
        val arr = root["targets"] as? JsonArray ?: return null
        val parsed = ArrayList<SavedDiagnosticsTargetEntry>(arr.size)
        for (el in arr) {
            val obj = el as? JsonObject ?: return null
            val targetKey = obj.strictString("targetKey")?.takeIf { it.isNotBlank() } ?: return null
            val host = obj.strictString("host")?.takeIf { it.isNotBlank() } ?: return null
            val port = obj.strictInt("port")?.takeIf { it in 1..65535 } ?: return null
            val kind = obj.strictString("kind")?.let { raw ->
                runCatching { DiagnosticsHostKind.valueOf(raw) }.getOrNull()
            } ?: return null
            val label = if (obj.containsKey("label") && !obj.isExplicitNull("label")) {
                obj.strictString("label") ?: return null
            } else null
            val savedAt = (obj.strictLong("savedAtEpochMs") ?: obj.strictLong("savedAtMillis"))
                ?.takeIf { it > 0L } ?: return null
            parsed += SavedDiagnosticsTargetEntry(
                targetKey = targetKey,
                host = host,
                port = port,
                kind = kind,
                label = label?.trim()?.takeIf { it.isNotEmpty() },
                savedAtEpochMs = savedAt,
            )
        }
        return parsed
    }

    private fun parseHistoryDocument(text: String): List<DiagnosticsHistoryEntryV2>? {
        val root = HostJson.parse(text)
        val version = root.strictInt("version") ?: return null
        if (version != CURRENT_VERSION) return null
        val arr = root["entries"] as? JsonArray ?: return null
        val parsed = ArrayList<DiagnosticsHistoryEntryV2>(arr.size)
        for (el in arr) {
            val obj = el as? JsonObject ?: return null
            val id = obj.strictString("id")?.takeIf { it.isNotBlank() } ?: return null
            val targetKey = obj.strictString("targetKey")?.takeIf { it.isNotBlank() } ?: return null
            val host = obj.strictString("host")?.takeIf { it.isNotBlank() } ?: return null
            val port = obj.strictInt("port")?.takeIf { it in 1..65535 } ?: return null
            val kind = obj.strictString("kind")?.let { raw ->
                runCatching { DiagnosticsHostKind.valueOf(raw) }.getOrNull()
            } ?: return null
            val capturedAt = (obj.strictLong("capturedAtEpochMs") ?: obj.strictLong("timestampMillis"))
                ?.takeIf { it > 0L } ?: return null
            val protocol = obj.strictString("protocol")?.let { raw ->
                runCatching { DiagnosticsProtocol.valueOf(raw) }.getOrNull()
            } ?: return null
            val status = obj.strictString("status")?.let { raw ->
                runCatching { DiagnosticsReadingStatus.valueOf(raw) }.getOrNull()
            } ?: return null
            val plannedCount = obj.strictInt("plannedCount")?.takeIf { it >= 0 } ?: return null
            val validCount = obj.strictInt("validCount")?.takeIf { it >= 0 } ?: return null
            val failureCount = obj.strictInt("failureCount")?.takeIf { it >= 0 } ?: return null
            val timeoutCount = obj.strictInt("timeoutCount")?.takeIf { it >= 0 } ?: 0
            val transportErrorCount = obj.strictInt("transportErrorCount")?.takeIf { it >= 0 } ?: 0
            val invalidResponseCount = obj.strictInt("invalidResponseCount")?.takeIf { it >= 0 } ?: 0

            val p50Ms = obj.optNonNegativeDouble("p50Ms")
            val p95Ms = obj.optNonNegativeDouble("p95Ms")
            val minMs = obj.optNonNegativeDouble("minMs")
            val maxMs = obj.optNonNegativeDouble("maxMs")
            val jitterMs = obj.optNonNegativeDouble("jitterMs")
            val packetLossPercentage = obj.optNonNegativeDouble("packetLossPercentage")

            val usedIp = if (obj.containsKey("usedIp") && !obj.isExplicitNull("usedIp")) {
                obj.strictString("usedIp") ?: return null
            } else null

            val resolvedIpsArr = obj["resolvedIps"] as? JsonArray ?: return null
            val resolvedIps = ArrayList<String>(resolvedIpsArr.size)
            for (ipEl in resolvedIpsArr) {
                val ip = (ipEl as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
                resolvedIps += ip
            }

            val observedTransport = (obj.strictString("observedTransport") ?: obj.strictString("networkType"))
                ?.takeIf { it.isNotBlank() } ?: "unknown"
            val tcpAborted = obj.strictBoolean("tcpAbortedAfter5Failures") ?: false

            parsed += DiagnosticsHistoryEntryV2(
                id = id,
                targetKey = targetKey,
                host = host,
                port = port,
                kind = kind,
                capturedAtEpochMs = capturedAt,
                protocol = protocol,
                status = status,
                plannedCount = plannedCount,
                validCount = validCount,
                failureCount = failureCount,
                timeoutCount = timeoutCount,
                transportErrorCount = transportErrorCount,
                invalidResponseCount = invalidResponseCount,
                p50Ms = p50Ms,
                p95Ms = p95Ms,
                minMs = minMs,
                maxMs = maxMs,
                jitterMs = jitterMs,
                packetLossPercentage = packetLossPercentage,
                usedIp = usedIp?.takeIf { it.isNotBlank() },
                resolvedIps = resolvedIps,
                observedTransport = observedTransport,
                tcpAbortedAfter5Failures = tcpAborted,
            )
        }
        return parsed
    }

    private fun JsonObject.optNonNegativeDouble(name: String): Double? =
        strictDouble(name)?.takeIf { it.isFinite() && it >= 0.0 }

    companion object {
        const val TARGETS_FILE_NAME = "diagnostics_saved_targets.json"
        const val HISTORY_FILE_NAME = "diagnostics_history.json"
        private const val CURRENT_VERSION = 1
        private const val RETENTION_DAYS = 90L
        private const val DAY_MILLIS = 86_400_000L
        private const val MAX_ENTRIES_PER_TARGET = 100
        private const val MAXIMUM_FILE_BYTES = 2L * 1024L * 1024L
        private val DIR_LOCKS = ConcurrentHashMap<Path, Any>()

        private fun dirLock(dir: Path): Any =
            DIR_LOCKS.computeIfAbsent(dir.toAbsolutePath().normalize()) { Any() }
    }
}
