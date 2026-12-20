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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EngineHostFixesTest {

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
        val dir = Files.createTempDirectory("engine_host_fixes")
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
            )
            thread = Thread({ host.run() }, "engine-host-fixes-test").apply {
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
    fun `catalog search adding new game triggers onCatalogChanged and reclassifies installed library`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { url, _ ->
            if ("/search" in url && "q=halo" in url) {
                okCatalog(catalogPageJson(listOf(gameJson("halo-infinite", "Halo Infinite")), revision = 2L))
            } else {
                okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2")), revision = 1L))
            }
        }
        val scanner = object : LibraryScanner {
            override val name = "fake-steam"
            override val platform = GamePlatform.STEAM
            override fun scan(): ScanResult = ScanResult.Found(
                listOf(PcGame("steam_1240440", "Halo Infinite", GamePlatform.STEAM))
            )
        }

        Harness(dir, catalogTransport = transport, libraryScanners = listOf(scanner)).use { host ->
            host.helloV2()
            host.send("""{"type":"library.rescan","requestId":"scan-1"}""")
            val initialLib = host.awaitMessage {
                it.str("type") == "library.snapshot" &&
                    it["snapshot"]?.jsonObject?.get("hasScanned")?.jsonPrimitive?.booleanOrNull == true
            }
            val haloBefore = initialLib["snapshot"]!!.jsonObject["games"]!!.jsonArray.single().jsonObject
            assertEquals("generalConnectionOnly", haloBefore.str("networkKind"))

            host.send("""{"type":"catalog.search","requestId":"q-halo","query":"halo"}""")
            val pushedLib = host.awaitMessage {
                it.str("type") == "library.snapshot" &&
                    it.str("requestId") == null &&
                    it["snapshot"]?.jsonObject?.get("games")?.jsonArray?.any { g ->
                        g.jsonObject.str("id") == "steam_1240440" &&
                            g.jsonObject.str("networkKind") == "lagcheckSupported"
                    } == true
            }
            val haloAfter = pushedLib["snapshot"]!!.jsonObject["games"]!!.jsonArray.single().jsonObject
            assertEquals("halo-infinite", haloAfter.str("diagnosticGameId"))

            // A atualização da biblioteca sai antes da resposta da busca; esperar a resposta antes a descartaria.
            val searchResp = host.awaitMessage { it.str("requestId") == "q-halo" }
            assertEquals(true, searchResp["fromServer"]!!.jsonPrimitive.booleanOrNull)
        }
    }

    @Test
    fun `library snapshot v1 and v2 only announce city when it matches the region that will actually be measured`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(
                catalogPageJson(
                    listOf(
                        gameJson("cs2", "Counter-Strike 2", confirmedRegions = listOf("sa-east-1")),
                        gameJson("clash-royale", "Clash Royale", platforms = listOf("iOS", "Android"), confirmedRegions = listOf("us-east-1")),
                        gameJson("valorant", "VALORANT", confirmedRegions = listOf("sa-east-1", "us-east-1")),
                        gameJson("genshin-impact", "Genshin Impact", confirmedRegions = emptyList(), suggestedRegions = listOf("us-east-1")),
                    )
                )
            )
        }
        val scanner = object : LibraryScanner {
            override val name = "fake-steam"
            override val platform = GamePlatform.STEAM
            override fun scan(): ScanResult = ScanResult.Found(
                listOf(
                    PcGame("steam_730", "Counter-Strike 2", GamePlatform.STEAM),
                    PcGame("steam_1", "Clash Royale", GamePlatform.STEAM),
                    PcGame("steam_2", "VALORANT", GamePlatform.STEAM),
                    PcGame("steam_3", "Genshin Impact", GamePlatform.STEAM),
                )
            )
        }

        Harness(dir, catalogTransport = transport, libraryScanners = listOf(scanner)).use { host ->
            // 1. V1 em PT-BR: só sa-east-1 casa com o teste V1 (referência sa-east-1); os outros usam rótulo neutro
            host.send("""{"type":"library.rescan","requestId":"v1-scan"}""")
            val v1Snap = host.awaitMessage {
                it.str("type") == "library.snapshot" &&
                    it["snapshot"]?.jsonObject?.get("hasScanned")?.jsonPrimitive?.booleanOrNull == true &&
                    it["snapshot"]?.jsonObject?.get("games")?.jsonArray?.any { g ->
                        g.jsonObject.str("diagnosticGameId") == "cs2"
                    } == true
            }
            val v1Games = v1Snap["snapshot"]!!.jsonObject["games"]!!.jsonArray
                .associateBy { it.jsonObject.str("diagnosticGameId")!! }
            assertEquals("São Paulo", v1Games.getValue("cs2").jsonObject.str("networkLabel"))
            assertEquals("Medição disponível", v1Games.getValue("clash-royale").jsonObject.str("networkLabel"))
            assertEquals("Medição disponível", v1Games.getValue("valorant").jsonObject.str("networkLabel"))
            assertEquals("Medição disponível", v1Games.getValue("genshin-impact").jsonObject.str("networkLabel"))

            // 2. V2 em PT-BR: região confirmada única anuncia a cidade real; múltiplas ou vazias usam rótulo neutro
            host.helloV2()
            host.send("""{"type":"library.snapshot","requestId":"v2-pt"}""")
            val v2Pt = host.awaitMessage { it.str("requestId") == "v2-pt" }["snapshot"]!!.jsonObject["games"]!!.jsonArray
                .associateBy { it.jsonObject.str("diagnosticGameId")!! }
            assertEquals("São Paulo", v2Pt.getValue("cs2").jsonObject.str("networkLabel"))
            assertEquals("Virgínia do Norte", v2Pt.getValue("clash-royale").jsonObject.str("networkLabel"))
            assertEquals("Medição disponível", v2Pt.getValue("valorant").jsonObject.str("networkLabel"))
            assertEquals("Medição disponível", v2Pt.getValue("genshin-impact").jsonObject.str("networkLabel"))

            // 3. Troca idioma para EN e fixa região manual para eu-central-1
            host.send("""{"type":"settings.set","requestId":"set-en","settings":{"language":"en","manualRegionId":"eu-central-1"}}""")
            host.awaitMessage { it.str("requestId") == "set-en" }
            host.send("""{"type":"library.snapshot","requestId":"v2-en"}""")
            val v2En = host.awaitMessage { it.str("requestId") == "v2-en" }["snapshot"]!!.jsonObject["games"]!!.jsonArray
                .associateBy { it.jsonObject.str("diagnosticGameId")!! }
            assertEquals("Frankfurt", v2En.getValue("valorant").jsonObject.str("networkLabel"))
            assertEquals("Frankfurt", v2En.getValue("genshin-impact").jsonObject.str("networkLabel"))

            // Sem região manual e em EN, rótulo neutro localizado aparece em inglês
            host.send("""{"type":"settings.set","requestId":"set-auto","settings":{"manualRegionId":null}}""")
            host.awaitMessage { it.str("requestId") == "set-auto" }
            host.send("""{"type":"library.snapshot","requestId":"v2-en-auto"}""")
            val v2EnAuto = host.awaitMessage { it.str("requestId") == "v2-en-auto" }["snapshot"]!!.jsonObject["games"]!!.jsonArray
                .associateBy { it.jsonObject.str("diagnosticGameId")!! }
            assertEquals("N. Virginia", v2EnAuto.getValue("clash-royale").jsonObject.str("networkLabel"))
            assertEquals("Test available", v2EnAuto.getValue("genshin-impact").jsonObject.str("networkLabel"))
        }
    }

    @Test
    fun `quick mode and diagnostics local and internet enforce atomic cancel vs result termination`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val quickReached = CountDownLatch(1)
        val quickRelease = CountDownLatch(1)
        val quickOrch = QuickCheckOrchestrator(
            probes = ProbeCollector { _, _, _ ->
                quickReached.countDown()
                quickRelease.await(5, TimeUnit.SECONDS)
                ProbeCollection(List(25) { ProbeSample(it, 15.0, ProbeOutcome.RECEIVED, it) }, null)
            },
            local = null,
            plannedRouteProbes = 25,
        )

        val localReached = CountDownLatch(1)
        val localRelease = CountDownLatch(1)
        val internetReached = CountDownLatch(1)
        val internetRelease = CountDownLatch(1)
        val gateway = object : DiagnosticsGateway {
            override suspend fun resolveTargetAddresses(target: DiagnosticsTarget): List<ResolvedIp> = emptyList()
            override suspend fun probeCustomServer(
                target: DiagnosticsTarget,
                resolvedIps: List<ResolvedIp>,
                onStage: (Stage) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): CustomServerProbeResult = error("unused")

            override suspend fun probeLocalNetwork(
                transportType: RadioTelemetrySnapshot.TransportType,
                gatewayAddress: String?,
                allowEthernet: Boolean,
            ): LocalNetworkProbeResult {
                localReached.countDown()
                localRelease.await(5, TimeUnit.SECONDS)
                return LocalNetworkProbeResult.Supported(
                    reading = DiagnosticsReading.evaluate(
                        DiagnosticsProtocol.UDP_DNS_LOCAL,
                        List(5) { ProbeSample(it, 2.0, ProbeOutcome.RECEIVED, it) },
                    ),
                    gatewayAddress = gatewayAddress,
                    isWiFi = false,
                )
            }

            override suspend fun probeInternet(
                selectedRegionOrClosest: String?,
                availableRegionIds: List<String>,
                onRegionResolved: (String) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): InternetDiagnosticsResult {
                internetReached.countDown()
                internetRelease.await(5, TimeUnit.SECONDS)
                return InternetDiagnosticsResult(
                    regionId = "sa-east-1",
                    reading = DiagnosticsReading.evaluate(
                        DiagnosticsProtocol.UDP_GAMELIFT,
                        List(20) { ProbeSample(it, 18.0, ProbeOutcome.RECEIVED, it) },
                    ),
                )
            }
        }

        Harness(
            dataDir = dir,
            catalogTransport = transport,
            quickOrchestrator = quickOrch,
            diagnosticsGateway = gateway,
        ).use { host ->
            host.helloV2()

            // Quick mode cancelado enquanto probe retorna
            host.send("""{"type":"start","requestId":"rq","sessionId":"sq-race","gameId":"cs2","mode":"quick","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            assertTrue(quickReached.await(5, TimeUnit.SECONDS))
            host.send("""{"type":"cancel","requestId":"cq","sessionId":"sq-race","reason":"user_cancelled"}""")
            host.awaitMessage { it.str("type") == "cancelled" && it.str("sessionId") == "sq-race" }
            quickRelease.countDown()
            val qTerm = host.awaitMessage {
                it.str("sessionId") == "sq-race" && (it.str("type") == "result" || it.str("code") == "CANCELLED")
            }
            assertEquals("error", qTerm.str("type"))
            assertEquals("CANCELLED", qTerm.str("code"))

            // Raio-X Local cancelado enquanto probe retorna
            host.send("""{"type":"diagnostics.local.start","requestId":"dl","sessionId":"sdl-race","environment":{"transportType":"ethernet","gatewayAddress":"192.168.1.1"}}""")
            assertTrue(localReached.await(5, TimeUnit.SECONDS))
            host.send("""{"type":"diagnostics.cancel","requestId":"cdl","sessionId":"sdl-race"}""")
            host.awaitMessage { it.str("type") == "diagnostics.cancelled" && it.str("sessionId") == "sdl-race" }
            localRelease.countDown()
            val lTerm = host.awaitMessage {
                it.str("sessionId") == "sdl-race" && (it.str("type") == "diagnostics.result" || it.str("code") == "CANCELLED")
            }
            assertEquals("error", lTerm.str("type"))
            assertEquals("CANCELLED", lTerm.str("code"))

            // Raio-X Internet cancelado enquanto probe retorna
            host.send("""{"type":"diagnostics.internet.start","requestId":"di","sessionId":"sdi-race","regionId":"sa-east-1"}""")
            assertTrue(internetReached.await(5, TimeUnit.SECONDS))
            host.send("""{"type":"diagnostics.cancel","requestId":"cdi","sessionId":"sdi-race"}""")
            host.awaitMessage { it.str("type") == "diagnostics.cancelled" && it.str("sessionId") == "sdi-race" }
            internetRelease.countDown()
            val iTerm = host.awaitMessage {
                it.str("sessionId") == "sdi-race" && (it.str("type") == "diagnostics.result" || it.str("code") == "CANCELLED")
            }
            assertEquals("error", iTerm.str("type"))
            assertEquals("CANCELLED", iTerm.str("code"))
        }
    }

    @Test
    fun `two DiagnosticsStore instances sharing dataDir do not overwrite targets or history`() = withTempDir { dir ->
        val storeA = DiagnosticsStore(dir, clockMillis = { 1_760_000_000_000L })
        val storeB = DiagnosticsStore(dir, clockMillis = { 1_760_000_001_000L })

        assertEquals(0, storeA.listTargets().size)
        assertEquals(0, storeB.listTargets().size)
        assertEquals(0, storeA.listHistory().size)
        assertEquals(0, storeB.listHistory().size)

        val targetA = DiagnosticsTarget("192.0.2.1", 27015, DiagnosticsHostKind.IPV4)
        val targetB = DiagnosticsTarget("192.0.2.2", 27015, DiagnosticsHostKind.IPV4)
        val reading = DiagnosticsReading.evaluate(
            DiagnosticsProtocol.UDP_STEAM_A2S,
            List(5) { ProbeSample(it, 15.0, ProbeOutcome.RECEIVED, it) },
        )

        storeA.saveTarget(targetA, "A")
        storeB.saveTarget(targetB, "B")
        storeA.recordHistory(targetA, reading, "192.0.2.1", listOf("192.0.2.1"), "ethernet", false)
        storeB.recordHistory(targetB, reading, "192.0.2.2", listOf("192.0.2.2"), "ethernet", false)

        val reopened = DiagnosticsStore(dir, clockMillis = { 1_760_000_002_000L })
        assertEquals(setOf("192.0.2.1:27015", "192.0.2.2:27015"), reopened.listTargets().map { it.targetKey }.toSet())
        assertEquals(setOf("192.0.2.1:27015", "192.0.2.2:27015"), reopened.listHistory().map { it.targetKey }.toSet())
    }

    @Test
    fun `stdin EOF during active session emits nothing after run returns and persists no cancelled history`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val measurementDone = AtomicBoolean(false)
        val clockReached = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)

        val orchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, _, _ ->
                ProbeCollection(
                    List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) { ProbeSample(it, 18.0, ProbeOutcome.RECEIVED, it) },
                    null,
                )
            },
            load = LoadTransfer { _, onFirstByte, onFraction ->
                onFirstByte()
                onFraction(1.0f)
                measurementDone.set(true)
                LoadOutcome.Completed(10_000_000L)
            },
        )

        val inbox = LinkedBlockingQueue<String>()
        val emittedAfterRun = CopyOnWriteArrayList<String>()
        val runReturned = AtomicBoolean(false)

        val host = EngineHost(
            input = {
                val line = inbox.take()
                if (line == "__EOF__") null else line
            },
            output = { line ->
                if (runReturned.get()) emittedAfterRun += line
            },
            dataDir = dir,
            historyDir = dir,
            catalogTransport = transport,
            catalogNowSeconds = { 1_000_000L },
            catalogFirstLoadTimeoutMs = 2_000L,
            catalogArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
            libraryArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
            libraryInfoFetcher = InfoFetcher { InfoFetch.NotFound },
            libraryScanners = emptyList(),
            orchestrator = orchestrator,
            locationTransport = IpLocationTransport { error("sem rede em teste") },
            updateSource = UpdateSourceConfig("", "", emptySet()),
            ga4Config = Ga4Config(false, "", ""),
            ga4Transport = Ga4Transport { _, _ -> },
            clockMillis = {
                if (measurementDone.compareAndSet(true, false)) {
                    clockReached.countDown()
                    allowFinish.await(5, TimeUnit.SECONDS)
                }
                1_760_000_000_000L
            },
        )

        val thread = Thread({
            host.run()
            runReturned.set(true)
        }, "eof-test").apply {
            isDaemon = true
            start()
        }

        inbox.offer("""{"type":"hello","requestId":"h-eof","clientVersion":"2.0.0"}""")
        inbox.offer("""{"type":"start","requestId":"r-eof","sessionId":"s-eof","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
        assertTrue(clockReached.await(5, TimeUnit.SECONDS))

        inbox.offer("__EOF__")
        allowFinish.countDown()
        thread.join(5_000L)
        assertTrue(runReturned.get())
        Thread.sleep(50)
        assertEquals(0, emittedAfterRun.size)

        val persisted = HistoryV2Store(dir, clockMillis = { 1_760_000_000_000L }).snapshot()
        assertEquals(0, persisted.size)
    }
}

private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
