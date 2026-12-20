package com.lagcheck.enginehost

import com.lagcheck.catalog.GameContext
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.presentation.ReadinessLanguage
import com.lagcheck.domain.presentation.ReadinessPresenter
import com.lagcheck.domain.presentation.UiStrings
import com.lagcheck.engine.LagCheckEngine
import com.lagcheck.session.PlatformLabels
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun defaultHistoryDir(): Path {
    val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
    if (localAppData != null) return Path.of(localAppData, "LagCheck")
    val xdgData = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
    if (xdgData != null) return Path.of(xdgData, "LagCheck")
    return Path.of(System.getProperty("user.home"), ".local", "share", "LagCheck")
}

internal data class HistoryFindingV2(
    val kind: String,
    val severity: String,
    val label: String,
    val detail: String? = null,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("kind", kind)
        put("severity", severity)
        put("label", label)
        detail?.let { put("detail", it) }
    }
}

internal data class HistoryEntryV2(
    val sessionId: String,
    val capturedAtEpochMs: Long,
    val gameId: String?,
    val gameTitle: String?,
    val effectivePlatform: String,
    val isEstimate: Boolean,
    val observedTransport: String,
    val verdict: String,
    val headline: String,
    val subtitle: String,
    val primaryWeight: String,
    val score: Int?,
    val pingMs: Double?,
    val jitterMs: Double?,
    val packetLossPercentage: Double?,
    val worstSpikeMs: Double?,
    val p95Ms: Double?,
    val p99Ms: Double?,
    val validResponseCount: Int?,
    val plannedCount: Int?,
    val regionId: String?,
    val regionLabel: String?,
    val regionSource: String?,
    val profileId: String?,
    val loadMeasured: Boolean,
    val loadTransfer: String,
    val loadDeltaMs: Double?,
    val bufferbloatGrade: String?,
    val findings: List<HistoryFindingV2>,
    val recommendations: List<String>,
    val ruleVersions: Map<String, String>,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("sessionId", sessionId)
        put("capturedAtEpochMs", capturedAtEpochMs)
        gameId?.let { put("gameId", it) }
        gameTitle?.let { put("gameTitle", it) }
        put("effectivePlatform", effectivePlatform)
        put("isEstimate", isEstimate)
        put("observedTransport", observedTransport)
        put("verdict", verdict)
        put("headline", headline)
        put("subtitle", subtitle)
        put("primaryWeight", primaryWeight)
        score?.let { put("score", it) }
        pingMs?.let { put("pingMs", it) }
        jitterMs?.let { put("jitterMs", it) }
        packetLossPercentage?.let { put("packetLossPercentage", it) }
        worstSpikeMs?.let { put("worstSpikeMs", it) }
        p95Ms?.let { put("p95Ms", it) }
        p99Ms?.let { put("p99Ms", it) }
        validResponseCount?.let { put("validResponseCount", it) }
        plannedCount?.let { put("plannedCount", it) }
        regionId?.let { put("regionId", it) }
        regionLabel?.let { put("regionLabel", it) }
        regionSource?.let { put("regionSource", it) }
        profileId?.let { put("profileId", it) }
        put("loadMeasured", loadMeasured)
        put("loadTransfer", loadTransfer)
        loadDeltaMs?.let { put("loadDeltaMs", it) }
        bufferbloatGrade?.let { put("bufferbloatGrade", it) }
        put("findings", buildJsonArray { findings.forEach { add(it.toJson()) } })
        put("recommendations", buildJsonArray { recommendations.forEach { add(JsonPrimitive(it)) } })
        put("ruleVersions", buildJsonObject {
            ruleVersions.forEach { (k, v) -> put(k, v) }
        })
    }
}

/**
 * Persistência local do histórico v2 (`history-v2.json` na mesma pasta de `history-v1.json`).
 * Faz migração única v1→v2 sem apagar `history-v1.json`, usa escrita atômica, aplica retenção
 * de 90 dias e 100 registros por jogo e nunca derruba nem sobrescreve arquivo corrompido.
 */
internal class HistoryV2Store(
    private val historyDir: Path,
    private val clockMillis: () -> Long,
    private val defaultLanguage: () -> ReadinessLanguage = { ReadinessLanguage.PT_BR },
    private val onBeforePersist: () -> Unit = {},
) {
    private val v2File: Path = historyDir.resolve("history-v2.json")
    private val v1File: Path = historyDir.resolve("history-v1.json")
    private val lockFile: Path = historyDir.resolve(".history-v2.lock")
    private val lock = dirLock(historyDir)
    private var loaded = false
    private var writable = true
    private val entries = mutableListOf<HistoryEntryV2>()

    fun record(entry: HistoryEntryV2) {
        withStoreLock {
            syncFromDiskLocked()
            val updated = applyRetention(listOf(entry) + entries, clockMillis())
            entries.clear()
            entries.addAll(updated)
            persistLocked()
        }
    }

    fun snapshot(): List<HistoryEntryV2> = withStoreLock {
        syncFromDiskLocked()
        val retained = applyRetention(entries, clockMillis())
        if (retained.size != entries.size) {
            entries.clear()
            entries.addAll(retained)
            persistLocked()
        }
        entries.toList()
    }

    fun findBySessionId(sessionId: String): HistoryEntryV2? = withStoreLock {
        syncFromDiskLocked()
        val retained = applyRetention(entries, clockMillis())
        entries.clear()
        entries.addAll(retained)
        entries.firstOrNull { it.sessionId == sessionId }
    }

    fun latestForGame(gameId: String): HistoryEntryV2? = withStoreLock {
        syncFromDiskLocked()
        val bucket = gameBucketKey(gameId)
        applyRetention(entries, clockMillis())
            .firstOrNull { gameBucketKey(it.gameId) == bucket }
    }

    fun lastTestedByGameId(): Map<String, Long> = withStoreLock {
        syncFromDiskLocked()
        val map = LinkedHashMap<String, Long>()
        for (entry in applyRetention(entries, clockMillis())) {
            val id = entry.gameId?.takeIf { it.isNotBlank() } ?: continue
            val current = map[id]
            if (current == null || entry.capturedAtEpochMs > current) {
                map[id] = entry.capturedAtEpochMs
            }
        }
        map
    }

    fun clear(): List<HistoryEntryV2> = withStoreLock {
        syncFromDiskLocked()
        entries.clear()
        persistLocked()
        emptyList()
    }

    private inline fun <T> withStoreLock(block: () -> T): T = synchronized(lock) {
        var channel: FileChannel? = null
        var fileLock: FileLock? = null
        try {
            runCatching {
                Files.createDirectories(historyDir)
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

    private fun syncFromDiskLocked() {
        if (Files.exists(v2File)) {
            val size = runCatching { Files.size(v2File) }.getOrElse { -1L }
            if (size <= 0L || size > MAXIMUM_FILE_BYTES) {
                writable = false
                entries.clear()
                loaded = true
                return
            }
            val parsed = runCatching {
                val text = Files.readString(v2File, StandardCharsets.UTF_8)
                parseV2Document(text)
            }.getOrNull()
            if (parsed == null) {
                writable = false
                entries.clear()
                loaded = true
                return
            }
            writable = true
            loaded = true
            entries.clear()
            entries.addAll(applyRetention(parsed, clockMillis()))
            return
        }

        if (loaded) return
        loaded = true

        if (Files.exists(v1File)) {
            val size = runCatching { Files.size(v1File) }.getOrElse { -1L }
            if (size in 1L..MAXIMUM_FILE_BYTES) {
                val migrated = runCatching {
                    val text = Files.readString(v1File, StandardCharsets.UTF_8)
                    parseAndMigrateV1Document(text, defaultLanguage())
                }.getOrNull()
                if (migrated != null) {
                    val retained = applyRetention(migrated, clockMillis())
                    entries.clear()
                    entries.addAll(retained)
                    persistLocked()
                }
            }
        }
    }

    private fun persistLocked() {
        if (!writable) return
        onBeforePersist()
        runCatching {
            Files.createDirectories(historyDir)
            val document = buildJsonObject {
                put("version", CURRENT_VERSION)
                put("entries", buildJsonArray { entries.forEach { add(it.toJson()) } })
            }
            val encoded = HostJson.encode(document)
            val bytes = encoded.toByteArray(StandardCharsets.UTF_8)
            if (bytes.size.toLong() > MAXIMUM_FILE_BYTES) return
            val tmpFile = historyDir.resolve(".history-v2.${UUID.randomUUID()}.tmp")
            try {
                Files.write(tmpFile, bytes)
                try {
                    Files.move(
                        tmpFile,
                        v2File,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(tmpFile, v2File, StandardCopyOption.REPLACE_EXISTING)
                }
            } finally {
                runCatching { Files.deleteIfExists(tmpFile) }
            }
        }
    }

    private fun applyRetention(source: List<HistoryEntryV2>, nowMillis: Long): List<HistoryEntryV2> {
        val cutoff = nowMillis - RETENTION_DAYS * DAY_MILLIS
        val deduplicated = LinkedHashMap<String, HistoryEntryV2>()
        for (entry in source) {
            if (entry.capturedAtEpochMs <= 0L || entry.capturedAtEpochMs < cutoff) continue
            val existing = deduplicated[entry.sessionId]
            if (existing == null || entry.capturedAtEpochMs > existing.capturedAtEpochMs) {
                deduplicated[entry.sessionId] = entry
            }
        }
        val ordered = deduplicated.values.sortedByDescending { it.capturedAtEpochMs }
        val countsByGame = HashMap<String, Int>()
        val kept = ArrayList<HistoryEntryV2>(ordered.size)
        for (entry in ordered) {
            val bucket = gameBucketKey(entry.gameId)
            val count = countsByGame[bucket] ?: 0
            if (count < MAX_ENTRIES_PER_GAME) {
                kept += entry
                countsByGame[bucket] = count + 1
            }
        }
        return kept
    }

    private fun parseV2Document(text: String): List<HistoryEntryV2>? {
        val root = HostJson.parse(text)
        val version = root.strictInt("version") ?: return null
        if (version != CURRENT_VERSION) return null
        val arr = root["entries"] as? JsonArray ?: return null
        val parsed = ArrayList<HistoryEntryV2>(arr.size)
        for (item in arr) {
            val obj = item as? JsonObject ?: return null
            val entry = parseV2Entry(obj) ?: return null
            parsed += entry
        }
        return parsed
    }

    private fun parseV2Entry(obj: JsonObject): HistoryEntryV2? {
        val sessionId = obj.strictString("sessionId")?.takeIf { it.isValidId() } ?: return null
        val capturedAt = obj.strictLong("capturedAtEpochMs")?.takeIf { it > 0L } ?: return null
        val effectivePlatform = obj.strictString("effectivePlatform")?.takeIf { it.isNotBlank() } ?: return null
        val isEstimate = obj.strictBoolean("isEstimate") ?: return null
        val observedTransport = obj.strictString("observedTransport")?.takeIf { it in VALID_TRANSPORTS } ?: return null
        val verdict = obj.strictString("verdict")?.takeIf { it in VALID_VERDICTS } ?: return null
        val headline = obj.strictString("headline") ?: return null
        val subtitle = obj.strictString("subtitle") ?: return null
        val primaryWeight = obj.strictString("primaryWeight") ?: return null
        val loadMeasured = obj.strictBoolean("loadMeasured") ?: return null
        val loadTransfer = obj.strictString("loadTransfer")?.takeIf { it.isNotBlank() } ?: return null

        val pingMs = obj.finiteDoubleOrNull("pingMs") ?: if ("pingMs" in obj && !obj.isExplicitNull("pingMs")) return null else null
        val jitterMs = obj.finiteDoubleOrNull("jitterMs") ?: if ("jitterMs" in obj && !obj.isExplicitNull("jitterMs")) return null else null
        val packetLoss = obj.finiteDoubleOrNull("packetLossPercentage") ?: if ("packetLossPercentage" in obj && !obj.isExplicitNull("packetLossPercentage")) return null else null
        val worstSpike = obj.finiteDoubleOrNull("worstSpikeMs") ?: if ("worstSpikeMs" in obj && !obj.isExplicitNull("worstSpikeMs")) return null else null
        val p95Ms = obj.finiteDoubleOrNull("p95Ms") ?: if ("p95Ms" in obj && !obj.isExplicitNull("p95Ms")) return null else null
        val p99Ms = obj.finiteDoubleOrNull("p99Ms") ?: if ("p99Ms" in obj && !obj.isExplicitNull("p99Ms")) return null else null
        val loadDeltaMs = obj.finiteDoubleOrNull("loadDeltaMs") ?: if ("loadDeltaMs" in obj && !obj.isExplicitNull("loadDeltaMs")) return null else null

        val findings = (obj["findings"] as? JsonArray).orEmpty().mapNotNull { el ->
            val fObj = el as? JsonObject ?: return null
            val kind = fObj.strictString("kind") ?: return null
            val severity = fObj.strictString("severity") ?: return null
            val label = fObj.strictString("label") ?: return null
            HistoryFindingV2(kind, severity, label, fObj.strictString("detail"))
        }
        val recommendations = (obj["recommendations"] as? JsonArray).orEmpty().map { el ->
            (el as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        }
        val ruleVersions = (obj["ruleVersions"] as? JsonObject)?.entries?.associate { (k, v) ->
            val str = (v as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
            k to str
        } ?: emptyMap()

        return HistoryEntryV2(
            sessionId = sessionId,
            capturedAtEpochMs = capturedAt,
            gameId = obj.strictString("gameId")?.takeIf { it.isNotBlank() },
            gameTitle = obj.strictString("gameTitle")?.takeIf { it.isNotBlank() },
            effectivePlatform = effectivePlatform,
            isEstimate = isEstimate,
            observedTransport = observedTransport,
            verdict = verdict,
            headline = headline,
            subtitle = subtitle,
            primaryWeight = primaryWeight,
            score = obj.strictInt("score"),
            pingMs = pingMs,
            jitterMs = jitterMs,
            packetLossPercentage = packetLoss,
            worstSpikeMs = worstSpike,
            p95Ms = p95Ms,
            p99Ms = p99Ms,
            validResponseCount = obj.strictInt("validResponseCount"),
            plannedCount = obj.strictInt("plannedCount"),
            regionId = obj.strictString("regionId")?.takeIf { it.isNotBlank() },
            regionLabel = obj.strictString("regionLabel")?.takeIf { it.isNotBlank() },
            regionSource = obj.strictString("regionSource")?.takeIf { it.isNotBlank() },
            profileId = obj.strictString("profileId")?.takeIf { it.isNotBlank() },
            loadMeasured = loadMeasured,
            loadTransfer = loadTransfer,
            loadDeltaMs = loadDeltaMs,
            bufferbloatGrade = obj.strictString("bufferbloatGrade")?.takeIf { it.isNotBlank() },
            findings = findings,
            recommendations = recommendations,
            ruleVersions = ruleVersions,
        )
    }

    private fun parseAndMigrateV1Document(text: String, language: ReadinessLanguage): List<HistoryEntryV2>? {
        val root = HostJson.parse(text)
        val version = root.intFlexible("version", "Version") ?: return null
        if (version != 1) return null
        val arr = (root["entries"] ?: root["Entries"]) as? JsonArray ?: return null
        val migrated = ArrayList<HistoryEntryV2>(arr.size)
        for (item in arr) {
            val obj = item as? JsonObject ?: continue
            migrateV1Entry(obj, language)?.let { migrated += it }
        }
        return migrated
    }

    private fun migrateV1Entry(obj: JsonObject, language: ReadinessLanguage): HistoryEntryV2? {
        val sessionId = obj.strFlexible("sessionId", "SessionId")?.trim()?.takeIf { it.isValidId() } ?: return null
        val capturedAtRaw = obj.strFlexible("capturedAt", "CapturedAt")?.trim() ?: return null
        val capturedAtEpochMs = parseIsoTimestampMs(capturedAtRaw) ?: return null
        val rawGameId = obj.strFlexible("gameId", "GameId")?.trim()
        val canonicalGameId = if (rawGameId.isNullOrEmpty() || PlatformLabels.isGenericGameId(rawGameId) || rawGameId.equals("general", ignoreCase = true)) {
            GameContext.GENERIC_GAMING_ID
        } else {
            rawGameId
        }
        val gameTitle = obj.strFlexible("gameTitle", "GameTitle")?.trim()?.takeIf { it.isNotEmpty() }
        val verdictWire = normalizeVerdictFromV1(obj.strFlexible("verdict", "Verdict"))
        val verdictEnum = parseWireVerdict(verdictWire) ?: GameReadinessVerdict.INCONCLUSIVE
        val (headline, subtitle) = ReadinessPresenter.verdictCopy(verdictEnum, language)
        val isInconclusive = verdictEnum == GameReadinessVerdict.INCONCLUSIVE

        val pingMs = if (isInconclusive) null else obj.doubleFlexible("pingMs", "PingMs")?.takeIf { it.isFinite() && it >= 0.0 }
        val jitterMs = if (isInconclusive) null else obj.doubleFlexible("jitterMs", "JitterMs")?.takeIf { it.isFinite() && it >= 0.0 }
        val packetLoss = if (isInconclusive) null else obj.doubleFlexible("packetLossPercentage", "PacketLossPercentage")?.takeIf { it.isFinite() && it >= 0.0 }
        val loadDeltaMs = if (isInconclusive) null else obj.doubleFlexible("loadDeltaMs", "LoadDeltaMs")?.takeIf { it.isFinite() }
        val worstSpikeMs = if (isInconclusive) null else obj.doubleFlexible("worstSpikeMs", "WorstSpikeMs")?.takeIf { it.isFinite() && it >= 0.0 }
        val regionId = obj.strFlexible("regionId", "RegionId")?.trim()?.takeIf { it.isNotEmpty() }

        return HistoryEntryV2(
            sessionId = sessionId,
            capturedAtEpochMs = capturedAtEpochMs,
            gameId = canonicalGameId,
            gameTitle = gameTitle,
            effectivePlatform = "pc",
            isEstimate = false,
            observedTransport = "unknown",
            verdict = verdictWire,
            headline = headline,
            subtitle = subtitle,
            primaryWeight = "—",
            score = null,
            pingMs = pingMs,
            jitterMs = jitterMs,
            packetLossPercentage = packetLoss,
            worstSpikeMs = worstSpikeMs,
            p95Ms = null,
            p99Ms = null,
            validResponseCount = null,
            plannedCount = null,
            regionId = regionId,
            regionLabel = null,
            regionSource = null,
            profileId = null,
            loadMeasured = loadDeltaMs != null,
            loadTransfer = if (loadDeltaMs != null) "MEASURED" else "NOT_RUN",
            loadDeltaMs = loadDeltaMs,
            bufferbloatGrade = null,
            findings = emptyList(),
            recommendations = emptyList(),
            ruleVersions = emptyMap(),
        )
    }

    private fun parseIsoTimestampMs(raw: String): Long? =
        runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()

    private fun JsonObject.finiteDoubleOrNull(name: String): Double? =
        strictDouble(name)?.takeIf { it.isFinite() }

    private fun JsonObject.strFlexible(primary: String, fallback: String): String? =
        strictString(primary) ?: strictString(fallback)

    private fun JsonObject.intFlexible(primary: String, fallback: String): Int? =
        strictInt(primary) ?: strictInt(fallback)

    private fun JsonObject.doubleFlexible(primary: String, fallback: String): Double? =
        strictDouble(primary) ?: strictDouble(fallback)

    companion object {
        private const val CURRENT_VERSION = 2
        private const val RETENTION_DAYS = 90L
        private const val DAY_MILLIS = 86_400_000L
        private const val MAX_ENTRIES_PER_GAME = 100
        private const val MAXIMUM_FILE_BYTES = 2L * 1024L * 1024L
        private val VALID_TRANSPORTS = setOf("ethernet", "wifi", "cellular", "unknown")
        private val VALID_VERDICTS = setOf("ready", "caution", "not_ready", "inconclusive")
        private val DIR_LOCKS = ConcurrentHashMap<Path, Any>()

        private fun dirLock(dir: Path): Any =
            DIR_LOCKS.computeIfAbsent(dir.toAbsolutePath().normalize()) { Any() }

        internal fun gameBucketKey(gameId: String?): String {
            val trimmed = gameId?.trim()?.takeIf { it.isNotEmpty() } ?: return GameContext.GENERIC_GAMING_ID
            return if (PlatformLabels.isGenericGameId(trimmed) || trimmed.equals("general", ignoreCase = true)) {
                GameContext.GENERIC_GAMING_ID
            } else {
                trimmed.lowercase()
            }
        }

        internal fun parseWireVerdict(wire: String?): GameReadinessVerdict? = when (wire) {
            "ready" -> GameReadinessVerdict.READY
            "caution" -> GameReadinessVerdict.CAUTION
            "not_ready", "notReady" -> GameReadinessVerdict.NOT_READY
            "inconclusive" -> GameReadinessVerdict.INCONCLUSIVE
            else -> null
        }

        internal fun normalizeVerdictFromV1(raw: String?): String {
            val s = raw?.trim()?.lowercase().orEmpty()
            return when {
                s.isEmpty() -> "inconclusive"
                s == "notready" || s == "not_ready" || s == "bad" ||
                    "evitaria" in s || "evite" in s || "avoid" in s || "evitaría" in s -> "not_ready"
                s == "ready" || s == "ok" || "pronto" in s || "ready for ranked" in s || "listo para ranked" in s -> "ready"
                s == "caution" || s == "warn" || "instáv" in s || "instav" in s || "unstable" in s || "inestabl" in s -> "caution"
                "inconclus" in s || "insuficient" in s -> "inconclusive"
                else -> "inconclusive"
            }
        }
    }
}

internal class HistoryBridge(
    private val store: HistoryV2Store,
    private val settings: SettingsBridge,
    private val clockMillis: () -> Long,
) {
    fun snapshot(requestId: String?): JsonObject {
        val entries = store.snapshot()
        return HostJson.message("history.snapshot", requestId) {
            put("entries", buildJsonArray { entries.forEach { add(it.toJson()) } })
        }
    }

    fun clear(requestId: String?): JsonObject {
        store.clear()
        return HostJson.message("history.snapshot", requestId) {
            put("entries", buildJsonArray { })
        }
    }

    fun stability(command: JsonObject, requestId: String?): JsonObject {
        val explicitRequest = command["request"]
        val requestJson: String
        if (explicitRequest != null) {
            val reqObj = explicitRequest as? JsonObject
                ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "request inválido")
            requestJson = HostJson.encode(reqObj)
        } else {
            val windowDays = if (command.containsKey("windowDays") && !command.isExplicitNull("windowDays")) {
                command.strictInt("windowDays")?.takeIf { it in VALID_WINDOW_DAYS }
                    ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "windowDays deve ser 7, 14 ou 30")
            } else 14

            if (command.containsKey("gameIdFilter") && !command.isExplicitNull("gameIdFilter") && command.strictString("gameIdFilter") == null) {
                return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "gameIdFilter inválido")
            }
            if (command.containsKey("networkFilter") && !command.isExplicitNull("networkFilter") && command.strictString("networkFilter") == null) {
                return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "networkFilter inválido")
            }
            val maxPoints = if (command.containsKey("maxPoints") && !command.isExplicitNull("maxPoints")) {
                command.strictInt("maxPoints")?.takeIf { it >= 1 }
                    ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "maxPoints inválido")
            } else 30

            val gameIdFilter = command.strictString("gameIdFilter")?.trim()?.takeIf { it.isNotEmpty() }
            val networkFilter = command.strictString("networkFilter")?.trim()?.takeIf { it.isNotEmpty() }
            val persisted = store.snapshot()

            val payload = buildJsonObject {
                put("windowDays", windowDays)
                put("nowEpochMs", clockMillis())
                gameIdFilter?.let { put("gameIdFilter", it) }
                networkFilter?.let { put("networkFilter", it) }
                put("maxPoints", maxPoints)
                put("entries", buildJsonArray {
                    persisted.forEach { entry ->
                        add(buildJsonObject {
                            put("capturedAtEpochMs", entry.capturedAtEpochMs)
                            entry.pingMs?.let { put("pingMs", it) }
                            entry.jitterMs?.let { put("jitterMs", it) }
                            entry.packetLossPercentage?.let { put("packetLossPercentage", it) }
                            entry.loadDeltaMs?.let { put("loadDeltaMs", it) }
                            put("verdict", toStabilityVerdict(entry.verdict))
                            entry.validResponseCount?.let { put("validResponseCount", it) }
                            entry.gameId?.let { put("gameId", it) }
                            entry.gameTitle?.let { put("gameTitle", it) }
                            put("platform", entry.effectivePlatform)
                            put("networkType", entry.observedTransport.uppercase())
                            entry.regionId?.let { put("regionId", it) }
                            entry.ruleVersions["readiness"]?.let { put("ruleVersion", it) }
                        })
                    }
                })
            }
            requestJson = HostJson.encode(payload)
        }

        val rawSummary = HostJson.parse(LagCheckEngine.stabilitySummary(requestJson))
        if (rawSummary.containsKey("error")) {
            return errorJson(requestId, ErrorCodes.INVALID_REQUEST, rawSummary.string("error") ?: "Parâmetros de estabilidade inválidos")
        }

        val cleaned = rawSummary.withoutNulls()
        val headlineKey = cleaned.strictString("headlineKey") ?: "stability.headline.empty"
        val localizedHeadline = translateStabilityHeadline(headlineKey, settings.readinessLanguage())
        val summaryWithHeadline = buildJsonObject {
            for ((k, v) in cleaned) {
                put(k, v)
            }
            put("headline", localizedHeadline)
        }

        return HostJson.message("history.stability", requestId) {
            put("summary", summaryWithHeadline)
        }
    }

    fun compare(command: JsonObject, requestId: String?): JsonObject {
        val sessionIdA = command.strictString("sessionIdA")?.takeIf { it.isValidId() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "sessionIdA inválido")
        val sessionIdB = command.strictString("sessionIdB")?.takeIf { it.isValidId() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "sessionIdB inválido")

        val entryA = store.findBySessionId(sessionIdA)
            ?: return errorJson(requestId, ErrorCodes.HISTORY_ENTRY_NOT_FOUND, "Medição A não encontrada no histórico")
        val entryB = store.findBySessionId(sessionIdB)
            ?: return errorJson(requestId, ErrorCodes.HISTORY_ENTRY_NOT_FOUND, "Medição B não encontrada no histórico")

        val language = settings.readinessLanguage()
        val incompatibilityReason = findIncompatibilityReason(entryA, entryB, language)
        val comparable = incompatibilityReason == null

        val deltas = buildJsonObject {
            if (comparable) {
                val pingA = entryA.pingMs
                val pingB = entryB.pingMs
                if (pingA != null && pingB != null) put("pingMs", pingB - pingA)

                val jitterA = entryA.jitterMs
                val jitterB = entryB.jitterMs
                if (jitterA != null && jitterB != null) put("jitterMs", jitterB - jitterA)

                val lossA = entryA.packetLossPercentage
                val lossB = entryB.packetLossPercentage
                if (lossA != null && lossB != null) put("packetLossPercentage", lossB - lossA)

                val loadA = entryA.loadDeltaMs
                val loadB = entryB.loadDeltaMs
                if (loadA != null && loadB != null) put("loadDeltaMs", loadB - loadA)
            }
        }

        val summaryText = if (incompatibilityReason != null) {
            incompatibilityReason
        } else {
            buildCompareSummary(entryA, entryB, language)
        }

        return HostJson.message("history.compare", requestId) {
            put("comparable", comparable)
            incompatibilityReason?.let { put("incompatibilityReason", it) }
            put("entryA", entryA.toJson())
            put("entryB", entryB.toJson())
            put("deltas", deltas)
            put("summaryText", summaryText)
        }
    }

    private fun findIncompatibilityReason(
        a: HistoryEntryV2,
        b: HistoryEntryV2,
        language: ReadinessLanguage,
    ): String? {
        if (a.verdict == "inconclusive" || b.verdict == "inconclusive" || a.pingMs == null || b.pingMs == null) {
            return when (language) {
                ReadinessLanguage.PT_BR -> "Não é possível comparar medições inconclusivas."
                ReadinessLanguage.EN -> "Cannot compare inconclusive measurements."
                ReadinessLanguage.ES -> "No se pueden comparar mediciones no concluyentes."
            }
        }
        if (HistoryV2Store.gameBucketKey(a.gameId) != HistoryV2Store.gameBucketKey(b.gameId)) {
            return when (language) {
                ReadinessLanguage.PT_BR -> "As medições são de jogos diferentes."
                ReadinessLanguage.EN -> "Measurements are from different games."
                ReadinessLanguage.ES -> "Las mediciones son de juegos diferentes."
            }
        }
        val regionA = a.regionId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val regionB = b.regionId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (regionA == null || regionB == null || regionA != regionB) {
            return when (language) {
                ReadinessLanguage.PT_BR -> "As medições usaram regiões diferentes."
                ReadinessLanguage.EN -> "Measurements used different regions."
                ReadinessLanguage.ES -> "Las mediciones usaron regiones diferentes."
            }
        }
        if (a.observedTransport == "unknown" || b.observedTransport == "unknown" || a.observedTransport != b.observedTransport) {
            return when (language) {
                ReadinessLanguage.PT_BR -> "As medições foram feitas em redes diferentes."
                ReadinessLanguage.EN -> "Measurements were taken on different networks."
                ReadinessLanguage.ES -> "Las mediciones se hicieron en redes diferentes."
            }
        }
        val ruleA = a.ruleVersions["readiness"]
        val ruleB = b.ruleVersions["readiness"]
        if (ruleA != null && ruleB != null && ruleA != ruleB) {
            return when (language) {
                ReadinessLanguage.PT_BR -> "As medições usaram versões diferentes da regra de avaliação."
                ReadinessLanguage.EN -> "Measurements used different evaluation rule versions."
                ReadinessLanguage.ES -> "Las mediciones usaron versiones diferentes de la regla de evaluación."
            }
        }
        return null
    }

    private fun buildCompareSummary(a: HistoryEntryV2, b: HistoryEntryV2, language: ReadinessLanguage): String {
        val pingA = (a.pingMs ?: 0.0).roundToInt()
        val pingB = (b.pingMs ?: 0.0).roundToInt()
        return when {
            abs((b.pingMs ?: 0.0) - (a.pingMs ?: 0.0)) < 1.0 ->
                UiStrings.translateFormat("O ping típico ficou perto de %d ms.", language, pingB)
            pingB < pingA ->
                UiStrings.translateFormat("O ping típico caiu de %d para %d ms.", language, pingA, pingB)
            else ->
                UiStrings.translateFormat("O ping típico subiu de %d para %d ms.", language, pingA, pingB)
        }
    }

    private fun toStabilityVerdict(wire: String): String = when (wire) {
        "ready" -> "READY"
        "caution" -> "CAUTION"
        "not_ready", "notReady" -> "NOT_READY"
        else -> "INCONCLUSIVE"
    }

    private fun translateStabilityHeadline(headlineKey: String, language: ReadinessLanguage): String {
        val pt = when (headlineKey) {
            "stability.headline.stable" -> "Rede estável"
            "stability.headline.never_ready" -> return when (language) {
                ReadinessLanguage.PT_BR -> "Instável em todos os testes"
                ReadinessLanguage.EN -> "Unstable in all tests"
                ReadinessLanguage.ES -> "Inestable en todas las pruebas"
            }
            "stability.headline.moderate" -> "Condições instáveis"
            "stability.headline.unstable" -> "Rede instável"
            "stability.headline.insufficient" -> "Poucas medições ainda"
            "stability.headline.empty" -> "Sem medições"
            else -> return headlineKey
        }
        return UiStrings.translate(pt, language)
    }

    private fun errorJson(requestId: String?, code: String, message: String): JsonObject =
        HostJson.message("error", requestId) {
            put("code", code)
            put("message", message)
        }

    companion object {
        private val VALID_WINDOW_DAYS = setOf(7, 14, 30)
    }
}
