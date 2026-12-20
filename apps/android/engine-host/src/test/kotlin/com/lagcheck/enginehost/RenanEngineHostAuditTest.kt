package com.lagcheck.enginehost

import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.catalog.RemoteCatalogTransport
import com.lagcheck.desktop.analytics.Ga4Config
import com.lagcheck.desktop.analytics.Ga4Transport
import com.lagcheck.desktop.library.artwork.ArtworkFetcher
import com.lagcheck.desktop.library.artwork.FetchResult
import com.lagcheck.desktop.library.info.InfoFetch
import com.lagcheck.desktop.library.info.InfoFetcher
import com.lagcheck.desktop.library.model.GamePlatform
import com.lagcheck.desktop.library.model.PcGame
import com.lagcheck.desktop.library.scanner.LibraryScanner
import com.lagcheck.desktop.library.scanner.ScanResult
import com.lagcheck.desktop.location.IpLocationTransport
import com.lagcheck.desktop.update.UpdateSourceConfig
import com.lagcheck.domain.model.InconclusiveReason
import com.lagcheck.domain.model.ProbeAcceptancePolicy
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.ProbeSample
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.rules.DiagnosticsHostKind
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReading
import com.lagcheck.domain.rules.DiagnosticsTarget
import com.lagcheck.domain.rules.RegionalPreReadSample
import com.lagcheck.network.diagnostics.CustomServerProbeResult
import com.lagcheck.network.diagnostics.DiagnosticsProber
import com.lagcheck.network.diagnostics.LocalNetworkProbeResult
import com.lagcheck.network.diagnostics.ResolvedIp
import com.lagcheck.network.diagnostics.Stage
import com.lagcheck.network.transport.ProbeCollection
import com.lagcheck.network.transport.ProbeProgress
import com.lagcheck.network.worker.LoadOutcome
import com.lagcheck.session.CheckOrchestrator
import com.lagcheck.session.DiagnosticsInternetCoordinator
import com.lagcheck.session.InternetDiagnosticsResult
import com.lagcheck.session.LoadTransfer
import com.lagcheck.session.ProbeCollector
import com.lagcheck.session.QuickCheckOrchestrator
import com.lagcheck.session.RegionalPreReadCollecting
import com.lagcheck.session.RegionalPreReadCoordinator
import com.lagcheck.session.ResolvedCandidate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RenanEngineHostAuditTest {

    private val regions = listOf(
        "af-south-1", "ap-east-1", "ap-northeast-1", "ap-northeast-2", "ap-south-1", "ap-southeast-1", "ap-southeast-2",
        "ca-central-1", "eu-central-1", "eu-north-1", "eu-south-1", "eu-west-1", "eu-west-2", "eu-west-3",
        "me-south-1", "sa-east-1", "us-east-1", "us-east-2", "us-west-1", "us-west-2", "ap-northeast-3",
    )

    private fun beaconsJson(): String = regions.joinToString(",") {
        """{"id":"$it","label":{"pt-BR":"${GlobalProbeRegions.label(it, "pt-BR")}","en":"${GlobalProbeRegions.label(it, "en")}","es":"${GlobalProbeRegions.label(it, "es")}"},"probe":{"host":"gamelift-ping.$it.api.aws","port":7770,"protocolKind":"gameLiftPing"}}"""
    }

    private fun gameJson(
        id: String,
        name: String = id,
        platforms: List<String> = listOf("PC (Microsoft Windows)"),
        profiles: List<String> = listOf("BATTLE_ROYALE_COMPETITIVE"),
        confirmedRegions: List<String> = listOf("sa-east-1"),
        suggestedRegions: List<String> = emptyList(),
        manual: Boolean = false,
    ): String {
        val platformsJson = platforms.joinToString(",") { "\"$it\"" }
        val profilesJson = profiles.joinToString(",") { "\"$it\"" }
        val confirmedJson = confirmedRegions.joinToString(",") { "\"$it\"" }
        val suggestedJson = suggestedRegions.joinToString(",") { "\"$it\"" }
        return """{"id":"$id","igdbId":100,"name":"$name","platforms":[$platformsJson],"artwork":{"cover":null,"wide":null},"isBaseGame":true,"networkMultiplayer":true,"onlineProof":"product_approval","profiles":[$profilesJson],"regions":{"confirmed":[$confirmedJson],"suggested":[$suggestedJson],"manual":$manual}}"""
    }

    private fun catalogPageJson(games: List<String>, revision: Long = 1L): String =
        """{"schemaVersion":4,"revision":$revision,"beacons":[${beaconsJson()}],"profiles":[{"id":"BATTLE_ROYALE_COMPETITIVE","ruleVersion":"pilot-2026.09.08.1"},{"id":"MOBILE_REALTIME","ruleVersion":"mobile-realtime-2026.09.08.1"},{"id":"CASUAL_REALTIME","ruleVersion":"casual-realtime-2026.09.08.1"}],"games":[${games.joinToString(",")}],"nextCursor":null}"""

    private fun okCatalog(body: String, etag: String = "\"e1\"") =
        RemoteCatalogTransport.Response(200, body.toByteArray(StandardCharsets.UTF_8), etag)

    private fun withTempDir(block: (Path) -> Unit) {
        val dir = Files.createTempDirectory("renan_host_audit")
        try {
            block(dir)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private class Harness(
        dataDir: Path,
        historyDir: Path = dataDir,
        catalogTransport: RemoteCatalogTransport = RemoteCatalogTransport { _, _ -> throw IOException("offline") },
        libraryScanners: List<LibraryScanner> = emptyList(),
        orchestrator: CheckOrchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, _, _ -> ProbeCollection(emptyList(), InconclusiveReason.POOR_SAMPLE_QUALITY) },
            load = LoadTransfer { _, _, _ -> LoadOutcome.Unavailable },
        ),
        quickOrchestrator: QuickCheckOrchestrator = QuickCheckOrchestrator(
            probes = ProbeCollector { _, _, _ -> ProbeCollection(emptyList(), null) },
            local = null,
        ),
        preReadCoordinator: RegionalPreReadCoordinator = RegionalPreReadCoordinator(object : RegionalPreReadCollecting {
            override suspend fun collect(candidate: ResolvedCandidate): List<RegionalPreReadSample> =
                List(3) { RegionalPreReadSample(ProbeOutcome.RECEIVED, 20.0) }
        }),
        clockMillis: () -> Long = { 1_760_000_000_000L },
        diagnosticsGateway: DiagnosticsGateway? = null,
        onBeforePersistHistory: () -> Unit = {},
        onBeforePersistDiagnosticsHistory: () -> Unit = {},
    ) : AutoCloseable {
        private val inbox = LinkedBlockingQueue<String>()
        private val outbox = LinkedBlockingQueue<String>()
        private val stopToken = "__END__"
        val received = mutableListOf<JsonObject>()
        private val thread: Thread

        init {
            val host = EngineHost(
                input = {
                    val line = inbox.take()
                    if (line == stopToken) null else line
                },
                output = { line -> outbox.offer(line) },
                dataDir = dataDir,
                historyDir = historyDir,
                catalogTransport = catalogTransport,
                catalogNowSeconds = { 1_000_000L },
                catalogFirstLoadTimeoutMs = 2_000L,
                catalogArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
                libraryArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
                libraryInfoFetcher = InfoFetcher { InfoFetch.NotFound },
                libraryScanners = libraryScanners,
                orchestrator = orchestrator,
                locationTransport = IpLocationTransport { error("sem rede em teste") },
                updateSource = UpdateSourceConfig("", "", emptySet()),
                ga4Config = Ga4Config(false, "", ""),
                ga4Transport = Ga4Transport { _, _ -> },
                preReadCoordinator = preReadCoordinator,
                quickOrchestrator = quickOrchestrator,
                clockMillis = clockMillis,
                diagnosticsProber = DiagnosticsProber(),
                diagnosticsInternetCoordinator = DiagnosticsInternetCoordinator(preReadCoordinator = preReadCoordinator),
                diagnosticsGateway = diagnosticsGateway,
                onBeforePersistHistory = onBeforePersistHistory,
                onBeforePersistDiagnosticsHistory = onBeforePersistDiagnosticsHistory,
            )
            thread = Thread({ host.run() }, "renan-host-audit").apply {
                isDaemon = true
                start()
            }
        }

        fun send(line: String) {
            inbox.offer(line)
        }

        fun helloV2(requestId: String = "hello-v2"): JsonObject {
            send("""{"type":"hello","requestId":"$requestId","clientVersion":"2.0.0"}""")
            return awaitMessage { it.str("requestId") == requestId }
        }

        fun awaitMessage(timeoutMs: Long = 5_000L, predicate: (JsonObject) -> Boolean): JsonObject {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) error("Timeout aguardando mensagem. Recebidas: $received")
                val line = outbox.poll(remaining, TimeUnit.MILLISECONDS)
                    ?: error("Timeout aguardando mensagem. Recebidas: $received")
                val obj = Json.parseToJsonElement(line).jsonObject
                received += obj
                if (predicate(obj)) return obj
            }
        }

        override fun close() {
            inbox.offer(stopToken)
            thread.join(2_000L)
        }
    }

    @Test
    fun `cancel arriving right after check measurement completes must not emit result or persist history`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val samples60 = List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) {
            ProbeSample(it, 18.0, ProbeOutcome.RECEIVED, it)
        }
        val measurementDone = AtomicBoolean(false)
        val atPostMeasureClock = CountDownLatch(1)
        val cancelAcked = CountDownLatch(1)

        val orchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, plan, onProgress ->
                samples60.forEach { s ->
                    onProgress(ProbeProgress.Sent(s.sequence, plan.count))
                    onProgress(ProbeProgress.Received(s))
                }
                ProbeCollection(samples60, null)
            },
            load = LoadTransfer { _, onFirstByte, onFraction ->
                onFirstByte()
                onFraction(1.0f)
                measurementDone.set(true)
                LoadOutcome.Completed(10_000_000L)
            },
        )

        Harness(
            dataDir = dir,
            catalogTransport = transport,
            orchestrator = orchestrator,
            clockMillis = {
                if (measurementDone.compareAndSet(true, false)) {
                    atPostMeasureClock.countDown()
                    cancelAcked.await(5, TimeUnit.SECONDS)
                }
                1_760_000_000_000L
            },
        ).use { host ->
            host.helloV2()
            host.send("""{"type":"start","requestId":"r-race","sessionId":"s-race","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            assertTrue(atPostMeasureClock.await(5, TimeUnit.SECONDS))

            host.send("""{"type":"cancel","requestId":"c-race","sessionId":"s-race","reason":"network_changed"}""")
            val cancelled = host.awaitMessage { it.str("type") == "cancelled" && it.str("sessionId") == "s-race" }
            assertEquals("network_changed", cancelled.str("reason"))
            cancelAcked.countDown()

            val terminal = host.awaitMessage {
                it.str("sessionId") == "s-race" &&
                    (it.str("type") == "result" || (it.str("type") == "error" && it.str("code") == "CANCELLED"))
            }
            assertEquals("error", terminal.str("type"))
            assertEquals("CANCELLED", terminal.str("code"))

            host.send("""{"type":"history.snapshot","requestId":"h-race"}""")
            val entries = host.awaitMessage { it.str("requestId") == "h-race" }["entries"]!!.jsonArray
            assertEquals(0, entries.size)
        }
    }

    @Test
    fun `diagnostics cancel arriving right after probe completes must not emit diagnostics result or record history`() = withTempDir { dir ->
        val probeDone = AtomicBoolean(false)
        val atPostProbeClock = CountDownLatch(1)
        val cancelAcked = CountDownLatch(1)

        val gateway = object : DiagnosticsGateway {
            override suspend fun resolveTargetAddresses(target: DiagnosticsTarget): List<ResolvedIp> =
                listOf(ResolvedIp("192.0.2.10", DiagnosticsHostKind.IPV4))

            override suspend fun probeCustomServer(
                target: DiagnosticsTarget,
                resolvedIps: List<ResolvedIp>,
                onStage: (Stage) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): CustomServerProbeResult {
                val samples = List(5) { ProbeSample(it, 14.0, ProbeOutcome.RECEIVED, it) }
                probeDone.set(true)
                return CustomServerProbeResult(
                    reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_STEAM_A2S, samples),
                    resolvedIps = resolvedIps,
                    usedIp = resolvedIps.first(),
                    stage = Stage.UDP_STEAM_A2S,
                    tcpAbortedAfter5Failures = false,
                )
            }

            override suspend fun probeLocalNetwork(
                transportType: RadioTelemetrySnapshot.TransportType,
                gatewayAddress: String?,
                allowEthernet: Boolean,
            ): LocalNetworkProbeResult = error("unused")

            override suspend fun probeInternet(
                selectedRegionOrClosest: String?,
                availableRegionIds: List<String>,
                onRegionResolved: (String) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): InternetDiagnosticsResult = error("unused")
        }

        Harness(
            dataDir = dir,
            diagnosticsGateway = gateway,
            clockMillis = {
                if (probeDone.compareAndSet(true, false)) {
                    atPostProbeClock.countDown()
                    cancelAcked.await(5, TimeUnit.SECONDS)
                }
                1_760_000_000_000L
            },
        ).use { host ->
            host.helloV2()
            host.send("""{"type":"diagnostics.server.start","requestId":"dx-race","sessionId":"s-dx-race","host":"192.0.2.10","port":27015}""")
            assertTrue(atPostProbeClock.await(5, TimeUnit.SECONDS))

            host.send("""{"type":"diagnostics.cancel","requestId":"dc-race","sessionId":"s-dx-race","reason":"network_changed"}""")
            val cancelled = host.awaitMessage { it.str("type") == "diagnostics.cancelled" && it.str("sessionId") == "s-dx-race" }
            assertEquals("network_changed", cancelled.str("reason"))
            cancelAcked.countDown()

            val terminal = host.awaitMessage {
                it.str("sessionId") == "s-dx-race" &&
                    (it.str("type") == "diagnostics.result" || (it.str("type") == "error" && it.str("code") == "CANCELLED"))
            }
            assertEquals("error", terminal.str("type"))
            assertEquals("CANCELLED", terminal.str("code"))

            host.send("""{"type":"diagnostics.history.list","requestId":"dh-race"}""")
            val entries = host.awaitMessage { it.str("requestId") == "dh-race" }["entries"]!!.jsonArray
            assertEquals(0, entries.size)
        }
    }

    @Test
    fun `library snapshot must not announce Sao Paulo for games confirmed outside Brazil or without confirmed region`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(
                catalogPageJson(
                    listOf(
                        gameJson("clash-royale", "Clash Royale", platforms = listOf("iOS", "Android"), confirmedRegions = listOf("us-east-1")),
                        gameJson("genshin-impact", "Genshin Impact", platforms = listOf("PC (Microsoft Windows)"), confirmedRegions = emptyList(), suggestedRegions = listOf("us-east-1")),
                    )
                )
            )
        }
        val scanner = object : LibraryScanner {
            override val name = "fake-steam"
            override val platform = GamePlatform.STEAM
            override fun scan(): ScanResult = ScanResult.Found(
                listOf(
                    PcGame("steam_1", "Clash Royale", GamePlatform.STEAM),
                    PcGame("steam_2", "Genshin Impact", GamePlatform.STEAM),
                )
            )
        }

        Harness(dir, catalogTransport = transport, libraryScanners = listOf(scanner)).use { host ->
            host.helloV2()
            host.send("""{"type":"library.rescan","requestId":"lib-scan"}""")
            val pushed = host.awaitMessage {
                it.str("type") == "library.snapshot" &&
                    it["snapshot"]?.jsonObject?.get("hasScanned")?.jsonPrimitive?.booleanOrNull == true &&
                    it["snapshot"]?.jsonObject?.get("games")?.jsonArray?.any { g ->
                        g.jsonObject.str("diagnosticGameId") == "clash-royale"
                    } == true
            }
            val games = pushed["snapshot"]!!.jsonObject["games"]!!.jsonArray
                .associateBy { it.jsonObject.str("diagnosticGameId")!! }

            val clashLabel = games.getValue("clash-royale").jsonObject.str("networkLabel")
            val genshinLabel = games.getValue("genshin-impact").jsonObject.str("networkLabel")
            assertNotEquals("São Paulo", clashLabel)
            assertNotEquals("São Paulo", genshinLabel)
        }
    }

    @Test
    fun `corrupted update properties and unwritable preferences must not crash EngineHost`() = withTempDir { dir ->
        // 1. update.properties corrompido (escape \u inválido para Properties.load)
        val corruptedDir = dir.resolve("corrupt-update")
        Files.createDirectories(corruptedDir)
        corruptedDir.resolve("update.properties").toFile().writeText("etag=\\uZZZZ\n", StandardCharsets.UTF_8)

        Harness(corruptedDir).use { host ->
            val v2 = host.helloV2("h-corrupt-upd")
            assertEquals("lagcheck-engine-v2", v2.str("protocol"))
        }

        // 2. desktop-preferences.properties bloqueado (diretório não vazio impede substituição)
        val lockedDir = dir.resolve("locked-prefs")
        val prefsBlocker = lockedDir.resolve("desktop-preferences.properties")
        Files.createDirectories(prefsBlocker.resolve("blocker"))

        Harness(lockedDir).use { host ->
            host.helloV2("h-locked")
            host.send("""{"type":"settings.set","requestId":"s-locked","settings":{"reduceMotion":true}}""")
            val resp = host.awaitMessage { it.str("requestId") == "s-locked" }
            assertTrue(resp.str("type") == "settings" || resp.str("type") == "error")

            // Loop de comandos continua vivo após falha de disco
            host.send("""{"type":"settings.get","requestId":"s-alive"}""")
            val alive = host.awaitMessage { it.str("requestId") == "s-alive" }
            assertEquals("settings", alive.str("type"))
        }
    }

    @Test
    fun `two HistoryV2Store instances sharing historyDir must not overwrite each other entries`() = withTempDir { dir ->
        val storeA = HistoryV2Store(dir, clockMillis = { 1_760_000_000_000L })
        val storeB = HistoryV2Store(dir, clockMillis = { 1_760_000_000_000L })

        // Ambas já carregaram antes da escrita concorrente
        assertEquals(0, storeA.snapshot().size)
        assertEquals(0, storeB.snapshot().size)

        fun sampleEntry(sessionId: String, capturedAt: Long) = HistoryEntryV2(
            sessionId = sessionId,
            capturedAtEpochMs = capturedAt,
            gameId = "cs2",
            gameTitle = "Counter-Strike 2",
            effectivePlatform = "pc",
            isEstimate = false,
            observedTransport = "ethernet",
            verdict = "ready",
            headline = "PRONTO PARA RANKED",
            subtitle = "ok",
            primaryWeight = "Rota estável",
            score = 92,
            pingMs = 18.0,
            jitterMs = 1.0,
            packetLossPercentage = 0.0,
            worstSpikeMs = 20.0,
            p95Ms = 19.0,
            p99Ms = 20.0,
            validResponseCount = 60,
            plannedCount = 60,
            regionId = "sa-east-1",
            regionLabel = "São Paulo",
            regionSource = "confirmed",
            profileId = "BATTLE_ROYALE_COMPETITIVE",
            loadMeasured = true,
            loadTransfer = "MEASURED",
            loadDeltaMs = 2.0,
            bufferbloatGrade = "A+",
            findings = emptyList(),
            recommendations = emptyList(),
            ruleVersions = mapOf("readiness" to "readiness-v3.0"),
        )

        storeA.record(sampleEntry("inst-a", 1_760_000_000_000L))
        storeB.record(sampleEntry("inst-b", 1_760_000_001_000L))

        val reopened = HistoryV2Store(dir, clockMillis = { 1_760_000_002_000L }).snapshot()
        assertEquals(setOf("inst-a", "inst-b"), reopened.map { it.sessionId }.toSet())
    }

    @Test
    fun `cancel arriving during history persist must keep session busy, complete result and not emit SESSION_NOT_FOUND`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val samples60 = List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) {
            ProbeSample(it, 18.0, ProbeOutcome.RECEIVED, it)
        }
        val orchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, plan, onProgress ->
                samples60.forEach { s ->
                    onProgress(ProbeProgress.Sent(s.sequence, plan.count))
                    onProgress(ProbeProgress.Received(s))
                }
                ProbeCollection(samples60, null)
            },
            load = LoadTransfer { _, onFirstByte, onFraction ->
                onFirstByte()
                onFraction(1.0f)
                LoadOutcome.Completed(10_000_000L)
            },
        )
        val persistCount = AtomicBoolean(false)
        val atPersist = CountDownLatch(1)
        val releasePersist = CountDownLatch(1)

        Harness(
            dataDir = dir,
            catalogTransport = transport,
            orchestrator = orchestrator,
            onBeforePersistHistory = {
                if (persistCount.compareAndSet(false, true)) {
                    atPersist.countDown()
                    releasePersist.await(5, TimeUnit.SECONDS)
                }
            },
        ).use { host ->
            host.helloV2()
            host.send("""{"type":"start","requestId":"r-persist","sessionId":"s-persist","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            assertTrue(atPersist.await(5, TimeUnit.SECONDS))

            // Enquanto a gravação está em curso, a sessão continua ocupada
            host.send("""{"type":"start","requestId":"r-busy","sessionId":"s-busy","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            val busyError = host.awaitMessage { it.str("requestId") == "r-busy" }
            assertEquals("SESSION_ACTIVE", busyError.str("code"))

            // Cancelamento durante a gravação não pode emitir SESSION_NOT_FOUND
            host.send("""{"type":"cancel","requestId":"c-persist","sessionId":"s-persist","reason":"user_cancelled"}""")
            host.send("""{"type":"settings.get","requestId":"s-sync"}""")
            host.awaitMessage { it.str("requestId") == "s-sync" }

            releasePersist.countDown()
            val result = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-persist" }
            assertEquals("completed", result.str("status"))
            assertTrue(host.received.none { it.str("requestId") == "c-persist" })
            assertTrue(host.received.none { it.str("sessionId") == "s-persist" && it.str("code") == "CANCELLED" })

            // Após gravar e emitir o resultado, a coordenadora libera para a próxima sessão
            host.send("""{"type":"start","requestId":"r-after","sessionId":"s-after","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            val nextResult = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-after" }
            assertEquals("completed", nextResult.str("status"))

            host.send("""{"type":"history.snapshot","requestId":"h-persist"}""")
            val entries = host.awaitMessage { it.str("requestId") == "h-persist" }["entries"]!!.jsonArray
            assertTrue(entries.any { it.jsonObject.str("sessionId") == "s-persist" })
        }
    }

    @Test
    fun `diagnostics cancel arriving during server history persist must keep session busy, complete result and not emit SESSION_NOT_FOUND`() = withTempDir { dir ->
        val atPersist = CountDownLatch(1)
        val releasePersist = CountDownLatch(1)
        val firstPersist = AtomicBoolean(false)

        val gateway = object : DiagnosticsGateway {
            override suspend fun resolveTargetAddresses(target: DiagnosticsTarget): List<ResolvedIp> =
                listOf(ResolvedIp("192.0.2.10", DiagnosticsHostKind.IPV4))

            override suspend fun probeCustomServer(
                target: DiagnosticsTarget,
                resolvedIps: List<ResolvedIp>,
                onStage: (Stage) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): CustomServerProbeResult {
                val samples = List(5) { ProbeSample(it, 14.0, ProbeOutcome.RECEIVED, it) }
                return CustomServerProbeResult(
                    reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_STEAM_A2S, samples),
                    resolvedIps = resolvedIps,
                    usedIp = resolvedIps.first(),
                    stage = Stage.UDP_STEAM_A2S,
                    tcpAbortedAfter5Failures = false,
                )
            }

            override suspend fun probeLocalNetwork(
                transportType: RadioTelemetrySnapshot.TransportType,
                gatewayAddress: String?,
                allowEthernet: Boolean,
            ): LocalNetworkProbeResult = LocalNetworkProbeResult.UnsupportedTransport(transportType)

            override suspend fun probeInternet(
                selectedRegionOrClosest: String?,
                availableRegionIds: List<String>,
                onRegionResolved: (String) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): InternetDiagnosticsResult = error("unused")
        }

        Harness(
            dataDir = dir,
            diagnosticsGateway = gateway,
            onBeforePersistDiagnosticsHistory = {
                if (firstPersist.compareAndSet(false, true)) {
                    atPersist.countDown()
                    releasePersist.await(5, TimeUnit.SECONDS)
                }
            },
        ).use { host ->
            host.helloV2()
            host.send("""{"type":"diagnostics.server.start","requestId":"dx-p","sessionId":"s-dx-p","host":"192.0.2.10","port":27015}""")
            assertTrue(atPersist.await(5, TimeUnit.SECONDS))

            host.send("""{"type":"diagnostics.local.start","requestId":"dx-busy","sessionId":"s-dx-busy","environment":{"transportType":"unknown"}}""")
            val busyError = host.awaitMessage { it.str("requestId") == "dx-busy" }
            assertEquals("SESSION_ACTIVE", busyError.str("code"))

            host.send("""{"type":"diagnostics.cancel","requestId":"dc-p","sessionId":"s-dx-p","reason":"user_cancelled"}""")
            // Sincroniza com um comando que não usa a trava do histórico, segurada pelo gancho de gravação.
            host.send("""{"type":"qr.encode","requestId":"dt-sync","content":"sync"}""")
            host.awaitMessage { it.str("requestId") == "dt-sync" }

            releasePersist.countDown()
            val result = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "s-dx-p" }
            assertEquals("server", result.str("tab"))
            assertTrue(host.received.none { it.str("requestId") == "dc-p" })
            assertTrue(host.received.none { it.str("sessionId") == "s-dx-p" && it.str("code") == "CANCELLED" })

            host.send("""{"type":"diagnostics.local.start","requestId":"dx-after","sessionId":"s-dx-after","environment":{"transportType":"unknown"}}""")
            val nextResult = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "s-dx-after" }
            assertEquals("local", nextResult.str("tab"))

            host.send("""{"type":"diagnostics.history.list","requestId":"dh-p"}""")
            val entries = host.awaitMessage { it.str("requestId") == "dh-p" }["entries"]!!.jsonArray
            assertEquals(1, entries.size)
        }
    }

}

private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
