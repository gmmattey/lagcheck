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
import com.lagcheck.network.diagnostics.CustomServerProbeConfig
import com.lagcheck.network.diagnostics.CustomServerProbeResult
import com.lagcheck.network.diagnostics.DiagnosticsProber
import com.lagcheck.network.diagnostics.LocalNetworkProbeResult
import com.lagcheck.network.diagnostics.ResolvedIp
import com.lagcheck.network.diagnostics.Stage
import com.lagcheck.network.local.GatewayExchange
import com.lagcheck.network.local.GatewayProber
import com.lagcheck.network.transport.ProbeCollection
import com.lagcheck.network.transport.ProbeProgress
import com.lagcheck.network.worker.LoadOutcome
import com.lagcheck.session.CheckOrchestrator
import com.lagcheck.session.DiagnosticsInternetCoordinator
import com.lagcheck.session.InternetDiagnosticsResult
import com.lagcheck.session.LoadTransfer
import com.lagcheck.session.LocalDiagnostics
import com.lagcheck.session.ProbeCollector
import com.lagcheck.session.QuickCheckOrchestrator
import com.lagcheck.session.RegionalPreReadCollecting
import com.lagcheck.session.RegionalPreReadCoordinator
import com.lagcheck.session.ResolvedCandidate
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpHeaders
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProtocolV2Test {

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
        coverUrl: String? = null,
        wideUrl: String? = null,
        confirmedRegions: List<String> = listOf("sa-east-1"),
        suggestedRegions: List<String> = emptyList(),
        manual: Boolean = false,
    ): String {
        val platformsJson = platforms.joinToString(",") { "\"$it\"" }
        val profilesJson = profiles.joinToString(",") { "\"$it\"" }
        val confirmedJson = confirmedRegions.joinToString(",") { "\"$it\"" }
        val suggestedJson = suggestedRegions.joinToString(",") { "\"$it\"" }
        val cover = coverUrl?.let { "\"$it\"" } ?: "null"
        val wide = wideUrl?.let { "\"$it\"" } ?: "null"
        return """{"id":"$id","igdbId":100,"name":"$name","platforms":[$platformsJson],"artwork":{"cover":$cover,"wide":$wide},"isBaseGame":true,"networkMultiplayer":true,"onlineProof":"product_approval","profiles":[$profilesJson],"regions":{"confirmed":[$confirmedJson],"suggested":[$suggestedJson],"manual":$manual}}"""
    }

    private fun catalogPageJson(
        games: List<String>,
        cursor: String? = null,
        revision: Long = 1L,
    ): String {
        val next = cursor?.let { "\"$it\"" } ?: "null"
        return """{"schemaVersion":4,"revision":$revision,"beacons":[${beaconsJson()}],"profiles":[{"id":"BATTLE_ROYALE_COMPETITIVE","ruleVersion":"pilot-2026.09.08.1"},{"id":"MOBILE_REALTIME","ruleVersion":"mobile-realtime-2026.09.08.1"},{"id":"CASUAL_REALTIME","ruleVersion":"casual-realtime-2026.09.08.1"}],"games":[${games.joinToString(",")}],"nextCursor":$next}"""
    }

    private fun okCatalog(body: String, etag: String = "\"e1\"") =
        RemoteCatalogTransport.Response(200, body.toByteArray(StandardCharsets.UTF_8), etag)

    private fun fakeJpeg(): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(64)

    private fun httpStringResponse(uri: URI, status: Int, body: String): HttpResponse<String> =
        object : HttpResponse<String> {
            override fun statusCode(): Int = status
            override fun request(): HttpRequest = HttpRequest.newBuilder(uri).build()
            override fun previousResponse(): Optional<HttpResponse<String>> = Optional.empty()
            override fun headers(): HttpHeaders = HttpHeaders.of(emptyMap()) { _, _ -> true }
            override fun body(): String = body
            override fun sslSession(): Optional<SSLSession> = Optional.empty()
            override fun uri(): URI = uri
            override fun version(): HttpClient.Version = HttpClient.Version.HTTP_1_1
        }

    private fun withTempDir(block: (Path) -> Unit) {
        val dir = Files.createTempDirectory("lc_host_v2_test")
        try {
            block(dir)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun preReadWinner(winnerRegion: String = "sa-east-1"): RegionalPreReadCoordinator =
        RegionalPreReadCoordinator(object : RegionalPreReadCollecting {
            override suspend fun collect(candidate: ResolvedCandidate): List<RegionalPreReadSample> {
                val rtt = if (candidate.regionId == winnerRegion) 14.0 else 80.0
                return List(3) { RegionalPreReadSample(ProbeOutcome.RECEIVED, rtt) }
            }
        })

    private fun failingPreRead(): RegionalPreReadCoordinator =
        RegionalPreReadCoordinator(object : RegionalPreReadCollecting {
            override suspend fun collect(candidate: ResolvedCandidate): List<RegionalPreReadSample> =
                List(3) { RegionalPreReadSample(ProbeOutcome.TIMEOUT, null) }
        })

    private class AsyncV2Host(
        dataDir: Path,
        historyDir: Path = dataDir,
        catalogTransport: RemoteCatalogTransport = RemoteCatalogTransport { _, _ -> throw IOException("offline") },
        catalogNowSeconds: () -> Long = { 1_000_000L },
        catalogFirstLoadTimeoutMs: Long = 2_000L,
        catalogArtworkFetcher: ArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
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
        locationTransport: IpLocationTransport = IpLocationTransport { error("sem rede em teste") },
        ga4Config: Ga4Config = Ga4Config(false, "", ""),
        ga4Transport: Ga4Transport = Ga4Transport { _, _ -> },
        clockMillis: () -> Long = { 1_760_000_000_000L },
        diagnosticsProber: DiagnosticsProber = DiagnosticsProber(),
        diagnosticsInternetCoordinator: DiagnosticsInternetCoordinator = DiagnosticsInternetCoordinator(
            prober = diagnosticsProber,
            preReadCoordinator = preReadCoordinator,
        ),
        diagnosticsGateway: DiagnosticsGateway? = null,
    ) : AutoCloseable {
        private val inbox = LinkedBlockingQueue<String>()
        private val outbox = LinkedBlockingQueue<String>()
        private val stopToken = "__END_OF_STREAM__"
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
                catalogNowSeconds = catalogNowSeconds,
                catalogFirstLoadTimeoutMs = catalogFirstLoadTimeoutMs,
                catalogArtworkFetcher = catalogArtworkFetcher,
                libraryArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
                libraryInfoFetcher = InfoFetcher { InfoFetch.NotFound },
                libraryScanners = libraryScanners,
                orchestrator = orchestrator,
                locationTransport = locationTransport,
                updateSource = UpdateSourceConfig("", "", emptySet()),
                ga4Config = ga4Config,
                ga4Transport = ga4Transport,
                preReadCoordinator = preReadCoordinator,
                quickOrchestrator = quickOrchestrator,
                clockMillis = clockMillis,
                diagnosticsProber = diagnosticsProber,
                diagnosticsInternetCoordinator = diagnosticsInternetCoordinator,
                diagnosticsGateway = diagnosticsGateway,
            )
            thread = Thread({ host.run() }, "engine-host-v2-test").apply {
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
    fun `hello switches to v2 only with clientVersion and keeps v1 without it`() = withTempDir { dir ->
        AsyncV2Host(dir).use { host ->
            host.send("""{"type":"hello","requestId":"h1"}""")
            val v1 = host.awaitMessage { it.str("requestId") == "h1" }
            assertEquals("lagcheck-engine-v1", v1.str("protocol"))
            assertNull(v1["capabilities"])

            // No v1, comandos novos do v2 não existem
            host.send("""{"type":"duel.create","requestId":"h-v1-1"}""")
            assertEquals("UNKNOWN_COMMAND", host.awaitMessage { it.str("requestId") == "h-v1-1" }.str("code"))
            host.send("""{"type":"history.compare","requestId":"h-v1-2"}""")
            assertEquals("UNKNOWN_COMMAND", host.awaitMessage { it.str("requestId") == "h-v1-2" }.str("code"))
            host.send("""{"type":"quick_access.list","requestId":"h-v1-3"}""")
            assertEquals("UNKNOWN_COMMAND", host.awaitMessage { it.str("requestId") == "h-v1-3" }.str("code"))
            host.send("""{"type":"diagnostics.server.start","requestId":"h-v1-4"}""")
            assertEquals("UNKNOWN_COMMAND", host.awaitMessage { it.str("requestId") == "h-v1-4" }.str("code"))
            host.send("""{"type":"diagnostics.local.start","requestId":"h-v1-5"}""")
            assertEquals("UNKNOWN_COMMAND", host.awaitMessage { it.str("requestId") == "h-v1-5" }.str("code"))
            host.send("""{"type":"diagnostics.internet.start","requestId":"h-v1-6"}""")
            assertEquals("UNKNOWN_COMMAND", host.awaitMessage { it.str("requestId") == "h-v1-6" }.str("code"))
            host.send("""{"type":"diagnostics.targets.list","requestId":"h-v1-7"}""")
            assertEquals("UNKNOWN_COMMAND", host.awaitMessage { it.str("requestId") == "h-v1-7" }.str("code"))
            host.send("""{"type":"diagnostics.history.list","requestId":"h-v1-8"}""")
            assertEquals("UNKNOWN_COMMAND", host.awaitMessage { it.str("requestId") == "h-v1-8" }.str("code"))

            val v2 = host.helloV2("h2")
            assertEquals("lagcheck-engine-v2", v2.str("protocol"))
            assertEquals("kotlin-jvm", v2.str("engine"))
            val caps = v2["capabilities"]!!.jsonArray.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            assertTrue("catalog-v2" in caps)
            assertTrue("quick-check" in caps)
            assertTrue("xray-cable" in caps)
            assertTrue("history-v2" in caps)
            assertTrue("duel" in caps)

            host.send("""{"type":"hello","requestId":"h3","clientVersion":""}""")
            val badHello = host.awaitMessage { it.str("requestId") == "h3" }
            assertEquals("INVALID_REQUEST", badHello.str("code"))

            host.send("""{malformed json""")
            val badJson = host.awaitMessage { it.str("code") == "INVALID_JSON" }
            assertEquals("INVALID_JSON", badJson.str("code"))

            host.send("""{"requestId":"no-type"}""")
            val missingType = host.awaitMessage { it.str("requestId") == "no-type" }
            assertEquals("INVALID_REQUEST", missingType.str("code"))

            // No v2, comando Raio-X já responde e valida sessionId
            host.send("""{"type":"diagnostics.server.start","requestId":"h7"}""")
            assertEquals("INVALID_SESSION_ID", host.awaitMessage { it.str("requestId") == "h7" }.str("code"))
        }
    }

    @Test
    fun `settings get and set persist all v2 fields and reject invalid inputs`() = withTempDir { dir ->
        AsyncV2Host(dir).use { host ->
            host.helloV2()
            host.send("""{"type":"settings.get","requestId":"sg1"}""")
            val initial = host.awaitMessage { it.str("requestId") == "sg1" }["settings"]!!.jsonObject
            assertEquals(false, initial["reduceMotion"]!!.bool())
            assertEquals(true, initial["artworkDownloadEnabled"]!!.bool())
            assertEquals(true, initial["approximateLocationEnabled"]!!.bool())
            assertEquals(true, initial["analyticsEnabled"]!!.bool())
            assertEquals(false, initial["automaticUpdates"]!!.bool())
            assertEquals("pt-BR", initial.str("language"))
            assertEquals("complete", initial.str("defaultCheckMode"))
            assertNull(initial["manualRegionId"])
            assertEquals(false, initial["onboardingCompleted"]!!.bool())
            assertEquals("", initial.str("gamerNick"))
            assertEquals(false, initial["reminderEnabled"]!!.bool())
            assertEquals(20, initial["reminderHour"]!!.int())
            assertEquals(0, initial["reminderMinute"]!!.int())
            assertNull(initial["reminderGameId"])

            host.send(
                """{"type":"settings.set","requestId":"ss1","settings":{"reduceMotion":true,"artworkDownloadEnabled":false,"approximateLocationEnabled":false,"analyticsEnabled":false,"automaticUpdates":true,"language":"en","defaultCheckMode":"quick","manualRegionId":"us-east-1","onboardingCompleted":true,"gamerNick":"FalleN","reminderEnabled":true,"reminderHour":21,"reminderMinute":30,"reminderGameId":"cs2"}}"""
            )
            val updated = host.awaitMessage { it.str("requestId") == "ss1" }["settings"]!!.jsonObject
            assertEquals(true, updated["reduceMotion"]!!.bool())
            assertEquals("en", updated.str("language"))
            assertEquals("quick", updated.str("defaultCheckMode"))
            assertEquals("us-east-1", updated.str("manualRegionId"))
            assertEquals(true, updated["onboardingCompleted"]!!.bool())
            assertEquals("FalleN", updated.str("gamerNick"))
            assertEquals(true, updated["reminderEnabled"]!!.bool())
            assertEquals(21, updated["reminderHour"]!!.int())
            assertEquals(30, updated["reminderMinute"]!!.int())
            assertEquals("cs2", updated.str("reminderGameId"))

            // Validações de erro
            host.send("""{"type":"settings.set","requestId":"bad-lang","settings":{"language":"fr"}}""")
            assertEquals("INVALID_SETTINGS", host.awaitMessage { it.str("requestId") == "bad-lang" }.str("code"))
            host.send("""{"type":"settings.set","requestId":"bad-hour","settings":{"reminderHour":24}}""")
            assertEquals("INVALID_SETTINGS", host.awaitMessage { it.str("requestId") == "bad-hour" }.str("code"))
            host.send("""{"type":"settings.set","requestId":"bad-reg","settings":{"manualRegionId":"mars-1"}}""")
            assertEquals("INVALID_SETTINGS", host.awaitMessage { it.str("requestId") == "bad-reg" }.str("code"))
            host.send("""{"type":"settings.set","requestId":"bad-mode","settings":{"defaultCheckMode":"turbo"}}""")
            assertEquals("INVALID_SETTINGS", host.awaitMessage { it.str("requestId") == "bad-mode" }.str("code"))
            host.send("""{"type":"settings.set","requestId":"bad-missing"}""")
            assertEquals("INVALID_SETTINGS", host.awaitMessage { it.str("requestId") == "bad-missing" }.str("code"))
        }

        // Reabertura lê todas as preferências persistidas em disco
        AsyncV2Host(dir).use { host ->
            host.helloV2()
            host.send("""{"type":"settings.get","requestId":"sg2"}""")
            val persisted = host.awaitMessage { it.str("requestId") == "sg2" }["settings"]!!.jsonObject
            assertEquals(true, persisted["reduceMotion"]!!.bool())
            assertEquals("en", persisted.str("language"))
            assertEquals("quick", persisted.str("defaultCheckMode"))
            assertEquals("us-east-1", persisted.str("manualRegionId"))
            assertEquals("FalleN", persisted.str("gamerNick"))
            assertEquals(21, persisted["reminderHour"]!!.int())
            assertEquals(30, persisted["reminderMinute"]!!.int())
            assertEquals("cs2", persisted.str("reminderGameId"))

            // Limpar manualRegionId e reminderGameId com null omite os campos
            host.send("""{"type":"settings.set","requestId":"ss-clear","settings":{"manualRegionId":null,"reminderGameId":null}}""")
            val cleared = host.awaitMessage { it.str("requestId") == "ss-clear" }["settings"]!!.jsonObject
            assertNull(cleared["manualRegionId"])
            assertNull(cleared["reminderGameId"])
        }
    }

    @Test
    fun `location commands obey approximateLocationEnabled and never persist location to disk`() = withTempDir { dir ->
        val locationCalls = AtomicInteger(0)
        val locationTransport = IpLocationTransport { uri ->
            locationCalls.incrementAndGet()
            httpStringResponse(uri, 200, """{"city":"São Paulo","country":"BR","lat":-23.55,"lon":-46.63}""")
        }

        AsyncV2Host(dir, locationTransport = locationTransport).use { host ->
            host.helloV2()

            host.send("""{"type":"location.refresh","requestId":"loc1"}""")
            val loc1 = host.awaitMessage { it.str("requestId") == "loc1" }
            assertEquals(true, loc1["enabled"]!!.bool())
            assertEquals("São Paulo", loc1.str("city"))
            assertEquals("BR", loc1.str("country"))
            assertEquals(-23.55, loc1["latitude"]!!.double())
            assertEquals(1, locationCalls.get())
            assertFalse(Files.exists(dir.resolve("approx-location.properties")))

            host.send("""{"type":"location.get","requestId":"loc2"}""")
            val loc2 = host.awaitMessage { it.str("requestId") == "loc2" }
            assertEquals("São Paulo", loc2.str("city"))
            assertEquals(1, locationCalls.get())

            // Desliga localização aproximada: limpa memória e nunca chama rede
            host.send("""{"type":"settings.set","requestId":"loc-off","settings":{"approximateLocationEnabled":false}}""")
            host.awaitMessage { it.str("requestId") == "loc-off" }

            host.send("""{"type":"location.get","requestId":"loc3"}""")
            val loc3 = host.awaitMessage { it.str("requestId") == "loc3" }
            assertEquals(false, loc3["enabled"]!!.bool())
            assertNull(loc3["city"])
            assertNull(loc3["latitude"])

            host.send("""{"type":"location.refresh","requestId":"loc4"}""")
            val loc4 = host.awaitMessage { it.str("requestId") == "loc4" }
            assertEquals(false, loc4["enabled"]!!.bool())
            assertNull(loc4["latitude"])
            assertEquals(1, locationCalls.get())
        }
    }

    @Test
    fun `catalog snapshot pagination, refresh stale and missing, and search work end to end`() = withTempDir { dir ->
        val games = listOf(
            gameJson("valorant", "VALORANT", platforms = listOf("PC (Microsoft Windows)"), coverUrl = "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/co1.jpg"),
            gameJson("clash-royale", "Clash Royale", platforms = listOf("iOS", "Android"), confirmedRegions = listOf("us-east-1")),
            gameJson("cs2", "Counter-Strike 2", platforms = listOf("PC (Microsoft Windows)")),
        )
        var failNetwork = false
        val transport = RemoteCatalogTransport { url, _ ->
            if (failNetwork) throw IOException("offline")
            when {
                "/search" in url && "q=halo" in url -> okCatalog(catalogPageJson(listOf(gameJson("halo-infinite", "Halo Infinite")), revision = 2L))
                else -> okCatalog(catalogPageJson(games, revision = 1L))
            }
        }
        val scanner = object : LibraryScanner {
            override val name = "fake-steam"
            override val platform = GamePlatform.STEAM
            override fun scan(): ScanResult = ScanResult.Found(listOf(PcGame("steam_730", "Counter-Strike 2", GamePlatform.STEAM)))
        }
        var nowSec = 1_000_000L

        AsyncV2Host(dir, catalogTransport = transport, catalogNowSeconds = { nowSec }, libraryScanners = listOf(scanner)).use { host ->
            host.helloV2()
            host.send("""{"type":"library.rescan","requestId":"scan1"}""")
            host.awaitMessage { it.str("type") == "library.snapshot" && it["snapshot"]?.jsonObject?.get("hasScanned")?.bool() == true }

            // Paginação de catalog.snapshot
            host.send("""{"type":"catalog.snapshot","requestId":"cs1","offset":0,"limit":2}""")
            val page1 = host.awaitMessage { it.str("requestId") == "cs1" }
            assertEquals("ready", page1.str("status"))
            assertEquals(1L, page1["revision"]!!.long())
            assertEquals(3, page1["totalGames"]!!.int())
            assertEquals(0, page1["offset"]!!.int())
            assertEquals(2, page1["games"]!!.jsonArray.size)
            val firstGame = page1["games"]!!.jsonArray.first().jsonObject
            assertEquals("IGDB", firstGame.str("coverCredit"))
            assertEquals(true, firstGame["isPcNative"]!!.bool())
            val regionsArr = page1["regions"]!!.jsonArray
            assertEquals(21, regionsArr.size)
            val sp = regionsArr.first { it.jsonObject.str("id") == "sa-east-1" }.jsonObject
            assertEquals("sa", sp.str("area"))
            assertEquals("São Paulo", sp.str("label"))
            assertNotNull(sp["lat"]?.double())
            assertNotNull(sp["lon"]?.double())

            // Segunda página e validação de offset inválido
            host.send("""{"type":"catalog.snapshot","requestId":"cs2","offset":2,"limit":2}""")
            val page2 = host.awaitMessage { it.str("requestId") == "cs2" }
            assertEquals(1, page2["games"]!!.jsonArray.size)
            host.send("""{"type":"catalog.snapshot","requestId":"cs-bad","offset":-1}""")
            assertEquals("INVALID_REQUEST", host.awaitMessage { it.str("requestId") == "cs-bad" }.str("code"))

            // Busca local com filtros e ordenação
            host.send("""{"type":"catalog.search","requestId":"q1","query":"","platformKey":"mobile","sort":"az"}""")
            val q1 = host.awaitMessage { it.str("requestId") == "q1" }
            assertEquals(1, q1["total"]!!.int())
            assertEquals(false, q1["fromServer"]!!.bool())
            assertEquals("clash-royale", q1["games"]!!.jsonArray.single().jsonObject.str("id"))

            host.send("""{"type":"catalog.search","requestId":"q2","query":"","onlyInstalled":true,"sort":"za"}""")
            val q2 = host.awaitMessage { it.str("requestId") == "q2" }
            assertEquals(1, q2["total"]!!.int())
            assertEquals("cs2", q2["games"]!!.jsonArray.single().jsonObject.str("id"))

            // Busca no servidor quando o jogo não está no cache local
            host.send("""{"type":"catalog.search","requestId":"q3","query":"halo"}""")
            val q3 = host.awaitMessage { it.str("requestId") == "q3" }
            assertEquals(1, q3["total"]!!.int())
            assertEquals(true, q3["fromServer"]!!.bool())
            assertEquals("halo-infinite", q3["games"]!!.jsonArray.single().jsonObject.str("id"))

            // Erro de sort inválido
            host.send("""{"type":"catalog.search","requestId":"q-bad","query":"","sort":"rating"}""")
            assertEquals("INVALID_REQUEST", host.awaitMessage { it.str("requestId") == "q-bad" }.str("code"))

            // catalog.refresh falhando com cache existente retorna status = "stale"
            failNetwork = true
            host.send("""{"type":"catalog.refresh","requestId":"ref-fail","force":true}""")
            val staleSnap = host.awaitMessage { it.str("requestId") == "ref-fail" }
            assertEquals("catalog.snapshot", staleSnap.str("type"))
            assertEquals("stale", staleSnap.str("status"))
            assertNotNull(staleSnap.str("errorMessage"))
        }

        // Sem cache e sem rede: catalog.snapshot -> status "missing", catalog.refresh -> CATALOG_UNAVAILABLE
        withTempDir { emptyDir ->
            AsyncV2Host(emptyDir).use { host ->
                host.helloV2()
                host.send("""{"type":"catalog.snapshot","requestId":"miss1"}""")
                val miss = host.awaitMessage { it.str("requestId") == "miss1" }
                assertEquals("missing", miss.str("status"))
                assertEquals(0, miss["totalGames"]!!.int())
                assertEquals(0, miss["games"]!!.jsonArray.size)

                host.send("""{"type":"catalog.refresh","requestId":"ref-miss","force":true}""")
                val err = host.awaitMessage { it.str("requestId") == "ref-miss" }
                assertEquals("error", err.str("type"))
                assertEquals("CATALOG_UNAVAILABLE", err.str("code"))
            }
        }
    }

    @Test
    fun `region decide and remember follow Android precedence and persist across restarts`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(
                catalogPageJson(
                    listOf(
                        gameJson("fortnite", "Fortnite", confirmedRegions = listOf("sa-east-1")),
                        gameJson("genshin-impact", "Genshin Impact", confirmedRegions = emptyList(), suggestedRegions = listOf("us-east-1", "eu-central-1")),
                        gameJson("apex-legends", "Apex Legends", confirmedRegions = emptyList(), suggestedRegions = listOf("us-east-1"), manual = true),
                    )
                )
            )
        }
        val locationTransport = IpLocationTransport { uri ->
            httpStringResponse(uri, 200, """{"city":"São Paulo","country":"BR","lat":-23.55,"lon":-46.63}""")
        }

        AsyncV2Host(dir, catalogTransport = transport, locationTransport = locationTransport).use { host ->
            host.helloV2()

            // Confirmado
            host.send("""{"type":"region.decide","requestId":"rd1","gameId":"fortnite"}""")
            val rd1 = host.awaitMessage { it.str("requestId") == "rd1" }
            assertEquals(false, rd1["ask"]!!.bool())
            assertEquals("confirmed", rd1.str("source"))
            assertEquals(listOf("sa-east-1"), rd1["regionIds"]!!.jsonArray.map { (it as JsonPrimitive).content })
            val groups = rd1["groups"]!!.jsonArray
            assertTrue(groups.isNotEmpty())
            val saGroup = groups.first { it.jsonObject.str("area") == "sa" }.jsonObject
            assertEquals("América do Sul", saGroup.str("name"))
            assertNotNull(saGroup["regions"]!!.jsonArray.first().jsonObject["lat"]?.double())

            // Sem confirmada e fora dos continentes sugeridos (usuário em "sa", jogo só em "na"/"eu") -> ask = true
            host.send("""{"type":"region.decide","requestId":"rd2","gameId":"genshin-impact"}""")
            val rd2 = host.awaitMessage { it.str("requestId") == "rd2" }
            assertEquals(true, rd2["ask"]!!.bool())
            assertEquals("ask", rd2.str("source"))
            assertEquals(true, rd2["suggestedOption"]!!.bool())

            // manualRegion suprime suggestedOption
            host.send("""{"type":"region.decide","requestId":"rd3","gameId":"apex-legends"}""")
            val rd3 = host.awaitMessage { it.str("requestId") == "rd3" }
            assertEquals(true, rd3["ask"]!!.bool())
            assertEquals(true, rd3["manualRegion"]!!.bool())
            assertEquals(false, rd3["suggestedOption"]!!.bool())

            // Lembrar escolha e validar erros
            host.send("""{"type":"region.remember","requestId":"rr-bad1","gameId":"genshin-impact","choiceId":"mars-1"}""")
            assertEquals("INVALID_REGION_CHOICE", host.awaitMessage { it.str("requestId") == "rr-bad1" }.str("code"))
            host.send("""{"type":"region.remember","requestId":"rr-bad2","gameId":"apex-legends","choiceId":"suggested"}""")
            assertEquals("INVALID_REGION_CHOICE", host.awaitMessage { it.str("requestId") == "rr-bad2" }.str("code"))

            host.send("""{"type":"region.remember","requestId":"rr1","gameId":"genshin-impact","choiceId":"eu-central-1"}""")
            val rr1 = host.awaitMessage { it.str("requestId") == "rr1" }
            assertEquals("region.remember", rr1.str("type"))
            assertEquals("eu-central-1", rr1.str("choiceId"))
        }

        // Após reinício, região lembrada continua valendo
        AsyncV2Host(dir, catalogTransport = transport).use { host ->
            host.helloV2()
            host.send("""{"type":"region.decide","requestId":"rd4","gameId":"genshin-impact"}""")
            val rd4 = host.awaitMessage { it.str("requestId") == "rd4" }
            assertEquals(false, rd4["ask"]!!.bool())
            assertEquals("remembered", rd4.str("source"))
            assertEquals(listOf("eu-central-1"), rd4["regionIds"]!!.jsonArray.map { (it as JsonPrimitive).content })
        }
    }

    @Test
    fun `library snapshot v2 exposes supportCase, isEstimate and IGDB coverCredit`() = withTempDir { dir ->
        val coverUrl = "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/co99.jpg"
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(
                catalogPageJson(
                    listOf(
                        gameJson("cs2", "Counter-Strike 2", platforms = listOf("PC (Microsoft Windows)"), coverUrl = coverUrl),
                        gameJson("clash-royale", "Clash Royale", platforms = listOf("iOS", "Android")),
                    )
                )
            )
        }
        // Cache de loja prévio marcando steam_949230 como exclusivamente solo
        val infoDir = dir.resolve("info-cache").toFile().apply { mkdirs() }
        File(infoDir, "steam_949230.json").writeText(
            """{"fetchedAt":9999999999999,"v":3,"info":{"genres":["Simulation"],"modes":["singleplayer"],"isGame":true}}"""
        )

        val scanner = object : LibraryScanner {
            override val name = "fake"
            override val platform = GamePlatform.STEAM
            override fun scan(): ScanResult = ScanResult.Found(
                listOf(
                    PcGame("steam_730", "Counter-Strike 2", GamePlatform.STEAM),
                    PcGame("steam_1", "Clash Royale", GamePlatform.STEAM),
                    PcGame("steam_949230", "Cities: Skylines II", GamePlatform.STEAM),
                    PcGame("steam_555", "Custom Multiplayer Mod", GamePlatform.STEAM),
                )
            )
        }

        AsyncV2Host(
            dir,
            catalogTransport = transport,
            catalogArtworkFetcher = ArtworkFetcher { FetchResult.Bytes(fakeJpeg()) },
            libraryScanners = listOf(scanner),
        ).use { host ->
            host.helloV2()
            host.send("""{"type":"library.rescan","requestId":"lib-v2"}""")
            host.awaitMessage {
                it.str("type") == "library.snapshot" &&
                    it["snapshot"]?.jsonObject?.get("hasScanned")?.bool() == true &&
                    it["snapshot"]?.jsonObject?.get("games")?.jsonArray?.any { g ->
                        g.jsonObject.str("diagnosticGameId") == "cs2"
                    } == true
            }
            // Baixa a capa IGDB de cs2 para testar coverCredit na library.snapshot
            host.send("""{"type":"catalog.artwork.resolve","requestId":"art1","ids":["cs2"]}""")
            host.awaitMessage { it.str("type") == "catalog.artwork.resolved" && it.str("requestId") == "art1" }

            host.send("""{"type":"library.snapshot","requestId":"lib-snap"}""")
            val games = host.awaitMessage { it.str("requestId") == "lib-snap" }["snapshot"]!!.jsonObject["games"]!!.jsonArray
                .associateBy { it.jsonObject.str("id")!! }

            val cs2 = games.getValue("steam_730").jsonObject
            assertEquals("catalog", cs2.str("supportCase"))
            assertEquals(false, cs2["isEstimate"]!!.bool())
            assertEquals("IGDB", cs2.str("coverCredit"))
            assertNotNull(cs2.str("coverArtworkPath"))

            val cr = games.getValue("steam_1").jsonObject
            assertEquals("catalog", cr.str("supportCase"))
            assertEquals(true, cr["isEstimate"]!!.bool())

            val solo = games.getValue("steam_949230").jsonObject
            assertEquals("solo", solo.str("supportCase"))
            assertEquals(false, solo["isEstimate"]!!.bool())

            val general = games.getValue("steam_555").jsonObject
            assertEquals("general", general.str("supportCase"))
            assertEquals(false, general["isEstimate"]!!.bool())
        }
    }

    @Test
    fun `start complete enforces metered consent, ethernet unmetered load, fallback platform, measured region and ReadinessPresenter copy`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(
                catalogPageJson(
                    listOf(
                        gameJson("cs2", "Counter-Strike 2", confirmedRegions = listOf("sa-east-1", "us-east-1")),
                        gameJson("clash-royale", "Clash Royale", platforms = listOf("iOS", "Android"), profiles = listOf("MOBILE_REALTIME"), confirmedRegions = listOf("us-east-1")),
                        gameJson("genshin-impact", "Genshin Impact", confirmedRegions = emptyList(), suggestedRegions = listOf("us-east-1")),
                    )
                )
            )
        }
        val loadUnmeteredSeen = CopyOnWriteArrayList<Boolean>()
        val gatewayCalls = AtomicInteger(0)
        val samples60 = List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) {
            ProbeSample(sequence = it, roundTripMilliseconds = 18.0, outcome = ProbeOutcome.RECEIVED, arrivalIndex = it)
        }
        val orchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, plan, onProgress ->
                samples60.forEach { s ->
                    onProgress(ProbeProgress.Sent(s.sequence, plan.count))
                    onProgress(ProbeProgress.Received(s))
                }
                ProbeCollection(samples60, null)
            },
            load = LoadTransfer { unmetered, onFirstByte, onFraction ->
                loadUnmeteredSeen += unmetered
                onFirstByte()
                onFraction(1.0f)
                LoadOutcome.Completed(10_000_000L)
            },
            local = LocalDiagnostics(
                gateway = GatewayProber(GatewayExchange { _, _ ->
                    gatewayCalls.incrementAndGet()
                    2.5
                })
            ),
        )

        AsyncV2Host(
            dir,
            catalogTransport = transport,
            orchestrator = orchestrator,
            preReadCoordinator = preReadWinner("us-east-1"),
        ).use { host ->
            host.helloV2()

            // Metered sem consentimento -> METERED_CONSENT_REQUIRED
            host.send("""{"type":"start","requestId":"r-mc","sessionId":"s-mc","mode":"complete","environment":{"transportType":"cellular","isMetered":true,"consentGiven":false}}""")
            assertEquals("METERED_CONSENT_REQUIRED", host.awaitMessage { it.str("requestId") == "r-mc" }.str("code"))

            // Jogo sem região confirmada e sem regionChoice -> INVALID_REGION_CHOICE
            host.send("""{"type":"start","requestId":"r-ask","sessionId":"s-ask","gameId":"genshin-impact","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            assertEquals("INVALID_REGION_CHOICE", host.awaitMessage { it.str("sessionId") == "s-ask" && it.str("type") == "error" }.str("code"))

            // Ethernet sem limite usa carga unmetered = true (300 MB) e não sonda gateway Wi-Fi; mede região escolhida pela pré-leitura (us-east-1)
            host.send("""{"type":"start","requestId":"r-eth","sessionId":"s-eth","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"gatewayAddress":"192.168.1.1","consentGiven":true}}""")
            val startedEth = host.awaitMessage { it.str("type") == "started" && it.str("sessionId") == "s-eth" }
            assertEquals("lagcheck-engine-v2", startedEth.str("protocol"))
            assertEquals("complete", startedEth.str("mode"))
            assertEquals("pc", startedEth.str("effectivePlatform"))
            assertEquals(false, startedEth["isEstimate"]!!.bool())

            val resultEth = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-eth" }
            assertEquals("completed", resultEth.str("status"))
            assertEquals("ready", resultEth.str("verdict"))
            assertEquals("PRONTO PARA RANKED", resultEth.str("headline"))
            assertEquals("us-east-1", resultEth.str("regionId"))
            assertEquals("Virgínia do Norte", resultEth.str("regionLabel"))
            assertEquals("confirmed", resultEth.str("regionSource"))
            assertEquals(true, resultEth["regionIsGameScope"]!!.bool())
            assertEquals("ethernet", resultEth.str("observedTransport"))
            assertEquals("MEASURED", resultEth.str("loadTransfer"))
            assertEquals(true, resultEth["loadMeasured"]!!.bool())
            assertTrue(resultEth["whatItProves"]!!.jsonArray.isNotEmpty())
            assertTrue(resultEth["whatItDoesNotProve"]!!.jsonArray.isNotEmpty())
            assertEquals(0, gatewayCalls.get())

            // Troca idioma para EN, Wi-Fi sonda gateway local e jogo mobile usa plataforma fallback com isEstimate = true
            host.send("""{"type":"settings.set","requestId":"lang-en","settings":{"language":"en"}}""")
            host.awaitMessage { it.str("requestId") == "lang-en" }

            host.send("""{"type":"start","requestId":"r-wifi","sessionId":"s-wifi","gameId":"clash-royale","mode":"complete","environment":{"transportType":"wifi","isMetered":false,"gatewayAddress":"192.168.1.1","consentGiven":true}}""")
            val startedWifi = host.awaitMessage { it.str("type") == "started" && it.str("sessionId") == "s-wifi" }
            assertEquals("iphone", startedWifi.str("effectivePlatform"))
            assertEquals(true, startedWifi["isEstimate"]!!.bool())

            val localProg = host.awaitMessage { it.str("type") == "progress" && it.str("sessionId") == "s-wifi" && it.str("phase") == "local" && it["localReading"] != null }
            assertEquals(2.5, localProg["localReading"]!!.jsonObject["typical"]!!.double())

            val resultWifi = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-wifi" }
            assertEquals("READY FOR RANKED", resultWifi.str("headline"))
            assertEquals("N. Virginia", resultWifi.str("regionLabel"))
            assertEquals(true, resultWifi["isEstimate"]!!.bool())
            assertEquals("iphone", resultWifi.str("effectivePlatform"))
            assertTrue(gatewayCalls.get() >= 5)

            // Unknown nunca presume Wi-Fi ou Ethernet (unmetered = false, 50 MB)
            host.send("""{"type":"start","requestId":"r-unk","sessionId":"s-unk","mode":"complete","environment":{"transportType":"unknown","isMetered":false,"gatewayAddress":"192.168.1.1","consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-unk" }

            assertEquals(listOf(true, true, false), loadUnmeteredSeen.toList())
        }
    }

    @Test
    fun `metered consent rule follows published Android without local divergence`() = withTempDir { dir ->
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
        val quickOrchestrator = QuickCheckOrchestrator(
            probes = ProbeCollector { _, _, _ ->
                ProbeCollection(List(20) { ProbeSample(it, 18.0, ProbeOutcome.RECEIVED, it) }, null)
            },
            local = null,
        )

        AsyncV2Host(
            dir,
            catalogTransport = transport,
            orchestrator = orchestrator,
            quickOrchestrator = quickOrchestrator,
            preReadCoordinator = preReadWinner("sa-east-1"),
        ).use { host ->
            host.helloV2()

            // Rede móvel (cellular) exige consentimento mesmo quando isMetered vem false
            host.send("""{"type":"start","requestId":"r-cell","sessionId":"s-cell","gameId":"cs2","mode":"complete","environment":{"transportType":"cellular","isMetered":false,"consentGiven":false}}""")
            assertEquals("METERED_CONSENT_REQUIRED", host.awaitMessage { it.str("requestId") == "r-cell" }.str("code"))

            // Wi-Fi marcado como limitado exige consentimento
            host.send("""{"type":"start","requestId":"r-wifi-metered","sessionId":"s-wifi-metered","gameId":"cs2","mode":"complete","environment":{"transportType":"wifi","isMetered":true,"consentGiven":false}}""")
            assertEquals("METERED_CONSENT_REQUIRED", host.awaitMessage { it.str("requestId") == "r-wifi-metered" }.str("code"))

            // Ethernet marcada como limitada exige consentimento (Decisão 192 no Windows)
            host.send("""{"type":"start","requestId":"r-eth-metered","sessionId":"s-eth-metered","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":true,"consentGiven":false}}""")
            assertEquals("METERED_CONSENT_REQUIRED", host.awaitMessage { it.str("requestId") == "r-eth-metered" }.str("code"))

            // Unknown sem isMetered não bloqueia com erro de consentimento (usa teto conservador no motor)
            host.send("""{"type":"start","requestId":"r-unk-noconsent","sessionId":"s-unk-noconsent","gameId":"cs2","mode":"complete","environment":{"transportType":"unknown","isMetered":false,"consentGiven":false}}""")
            assertEquals("completed", host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-unk-noconsent" }.str("status"))

            // Teste rápido não consome carga e não exige consentimento mesmo em cellular
            host.send("""{"type":"start","requestId":"r-quick-cell","sessionId":"s-quick-cell","gameId":"cs2","mode":"quick","environment":{"transportType":"cellular","isMetered":true,"consentGiven":false}}""")
            assertEquals("completed", host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-quick-cell" }.str("status"))
        }
    }

    @Test
    fun `inconclusive complete result returns result event without score or fabricated metrics`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val deadProbes = ProbeCollector { _, _, _ ->
            ProbeCollection(List(6) { ProbeSample(it, outcome = ProbeOutcome.TIMEOUT) }, InconclusiveReason.POOR_SAMPLE_QUALITY)
        }
        val orchestrator = CheckOrchestrator(deadProbes, LoadTransfer { _, _, _ -> LoadOutcome.Unavailable })

        AsyncV2Host(dir, catalogTransport = transport, orchestrator = orchestrator).use { host ->
            host.helloV2()
            host.send("""{"type":"start","requestId":"r-inc","sessionId":"s-inc","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            val res = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-inc" }
            assertEquals("inconclusive", res.str("status"))
            assertEquals("inconclusive", res.str("verdict"))
            assertNull(res["score"])
            assertNull(res["pingMs"])
            assertNull(res["jitterMs"])
            assertNull(res["packetLossPercentage"])
            assertNull(res["worstSpikeMs"])
            assertNull(res["p95Ms"])
            assertNull(res["p99Ms"])
            assertEquals(6, res["plannedCount"]!!.int())
            assertEquals(0, res["validResponseCount"]!!.int())
            assertEquals(6, res["timeoutCount"]!!.int())
            assertEquals("NOT_RUN", res.str("loadTransfer"))
            assertEquals("POOR_SAMPLE_QUALITY", res.str("inconclusiveReason"))
            assertTrue(host.received.none { it.str("type") == "error" && it.str("sessionId") == "s-inc" })
        }
    }

    @Test
    fun `quick mode emits stage progress and result without verdict, score or history, and handles insufficient samples`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val enoughQuick = QuickCheckOrchestrator(
            probes = ProbeCollector { _, plan, onProgress ->
                val samples = List(30) { seq ->
                    val s = ProbeSample(seq, 21.0 + (seq % 3), ProbeOutcome.RECEIVED, seq)
                    onProgress(ProbeProgress.Sent(seq, plan.count))
                    onProgress(ProbeProgress.Received(s))
                    s
                }
                ProbeCollection(samples, null)
            },
            local = LocalDiagnostics(gateway = GatewayProber(GatewayExchange { _, _ -> 3.0 })),
            plannedRouteProbes = 30,
        )

        AsyncV2Host(dir, catalogTransport = transport, quickOrchestrator = enoughQuick).use { host ->
            host.helloV2()
            host.send("""{"type":"start","requestId":"rq1","sessionId":"sq1","gameId":"cs2","mode":"quick","environment":{"transportType":"wifi","isMetered":true,"gatewayAddress":"192.168.1.1","consentGiven":false}}""")
            val started = host.awaitMessage { it.str("type") == "started" && it.str("sessionId") == "sq1" }
            assertEquals("quick", started.str("mode"))

            val routeStage = host.awaitMessage { it.str("type") == "progress" && it.str("sessionId") == "sq1" && it.str("stage") == "route" }
            assertEquals("quick", routeStage.str("mode"))

            val result = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "sq1" }
            assertEquals("quick", result.str("mode"))
            assertEquals("completed", result.str("status"))
            assertNull(result["verdict"])
            assertNull(result["score"])
            assertNull(result["recommendations"])
            assertEquals(30, result["validRouteResponseCount"]!!.int())
            val routeReading = result["routeReading"]!!.jsonObject
            assertEquals(true, routeReading["sufficient"]!!.bool())
            assertNotNull(routeReading["p50Ms"]?.double())
            assertNotNull(routeReading["maxMs"]?.double())
            assertNotNull(routeReading["jitterMs"]?.double())
            val wifiReading = result["wifiReading"]!!.jsonObject
            assertEquals(true, wifiReading["sufficient"]!!.bool())
            assertEquals(3.0, wifiReading["p50Ms"]!!.double())
        }

        // Menos de 20 amostras no Rápido -> insufficient_samples sem métricas inventadas
        val fewQuick = QuickCheckOrchestrator(
            probes = ProbeCollector { _, _, _ ->
                ProbeCollection(List(5) { ProbeSample(it, 19.0, ProbeOutcome.RECEIVED, it) }, null)
            },
            local = null,
            plannedRouteProbes = 30,
        )
        AsyncV2Host(dir, catalogTransport = transport, quickOrchestrator = fewQuick).use { host ->
            host.helloV2()
            host.send("""{"type":"start","requestId":"rq2","sessionId":"sq2","mode":"quick","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            val result = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "sq2" }
            assertEquals("insufficient_samples", result.str("status"))
            val routeReading = result["routeReading"]!!.jsonObject
            assertEquals(false, routeReading["sufficient"]!!.bool())
            assertEquals(5, routeReading["validCount"]!!.int())
            assertNull(routeReading["p50Ms"])
            assertNull(routeReading["maxMs"])
            assertNull(routeReading["jitterMs"])
        }
    }

    @Test
    fun `cancel with reason terminates active session and discards partial results`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val slowOrchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, _, onProgress ->
                onProgress(ProbeProgress.Sent(0, 60))
                delay(10_000L)
                ProbeCollection(emptyList(), null)
            },
            load = LoadTransfer { _, _, _ -> LoadOutcome.Unavailable },
        )
        val events = CopyOnWriteArrayList<String>()
        val ga4 = Ga4Transport { _, body -> events += body }

        AsyncV2Host(
            dir,
            catalogTransport = transport,
            orchestrator = slowOrchestrator,
            ga4Config = Ga4Config(true, "G-TEST", "sec"),
            ga4Transport = ga4,
        ).use { host ->
            host.helloV2()
            host.send("""{"type":"start","requestId":"rc1","sessionId":"sc1","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "progress" && it.str("sessionId") == "sc1" && it.str("phase") == "rest" }

            host.send("""{"type":"cancel","requestId":"can1","sessionId":"sc1","reason":"network_changed"}""")
            val cancelled = host.awaitMessage { it.str("type") == "cancelled" && it.str("sessionId") == "sc1" }
            assertEquals("network_changed", cancelled.str("reason"))
            val err = host.awaitMessage { it.str("type") == "error" && it.str("sessionId") == "sc1" }
            assertEquals("CANCELLED", err.str("code"))
            assertTrue(host.received.none { it.str("type") == "result" && it.str("sessionId") == "sc1" })

            host.send("""{"type":"cancel","requestId":"can2","sessionId":"sc1"}""")
            assertEquals("SESSION_NOT_FOUND", host.awaitMessage { it.str("requestId") == "can2" }.str("code"))

            val deadline = System.currentTimeMillis() + 2_000L
            while (events.none { "lagcheck_cancelled" in it } && System.currentTimeMillis() < deadline) Thread.sleep(20)
            assertTrue(events.any { "lagcheck_cancelled" in it && "network_changed" in it })
        }
    }

    @Test
    fun `analytics track validates catalog gameId and sends UI events only when enabled`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val payloads = CopyOnWriteArrayList<String>()
        val ga4 = Ga4Transport { _, body -> payloads += body }

        AsyncV2Host(
            dir,
            catalogTransport = transport,
            ga4Config = Ga4Config(true, "G-TEST", "sec"),
            ga4Transport = ga4,
        ).use { host ->
            host.helloV2()

            host.send("""{"type":"analytics.track","requestId":"at1","event":"result_viewed","gameId":"cs2","resultClass":"ready"}""")
            assertEquals("analytics.tracked", host.awaitMessage { it.str("requestId") == "at1" }.str("type"))

            host.send("""{"type":"analytics.track","requestId":"at2","event":"details_viewed","gameId":"generic-gaming","resultClass":"caution"}""")
            assertEquals("analytics.tracked", host.awaitMessage { it.str("requestId") == "at2" }.str("type"))

            host.send("""{"type":"analytics.track","requestId":"at3","event":"result_shared","gameId":"cs2","resultClass":"ready","channel":"discord"}""")
            assertEquals("analytics.tracked", host.awaitMessage { it.str("requestId") == "at3" }.str("type"))

            host.send("""{"type":"analytics.track","requestId":"at-bad-game","event":"retest_started","gameId":"desconhecido"}""")
            assertEquals("GAME_NOT_FOUND", host.awaitMessage { it.str("requestId") == "at-bad-game" }.str("code"))

            host.send("""{"type":"analytics.track","requestId":"at-bad-evt","event":"made_up_event","gameId":"cs2"}""")
            assertEquals("INVALID_REQUEST", host.awaitMessage { it.str("requestId") == "at-bad-evt" }.str("code"))

            val deadline = System.currentTimeMillis() + 2_000L
            while (payloads.size < 3 && System.currentTimeMillis() < deadline) Thread.sleep(20)
            assertTrue(payloads.any { "result_viewed" in it && "cs2" in it })
            assertTrue(payloads.any { "details_viewed" in it && "generic-gaming" in it })
            assertTrue(payloads.any { "result_shared" in it && "discord" in it })

            // Desligar analytics suprime envios
            host.send("""{"type":"settings.set","requestId":"an-off","settings":{"analyticsEnabled":false}}""")
            host.awaitMessage { it.str("requestId") == "an-off" }
            val countBefore = payloads.size
            host.send("""{"type":"analytics.track","requestId":"at4","event":"retest_started","gameId":"cs2"}""")
            assertEquals("analytics.tracked", host.awaitMessage { it.str("requestId") == "at4" }.str("type"))
            Thread.sleep(100)
            assertEquals(countBefore, payloads.size)
        }
    }

    @Test
    fun `history v2 migrates v1 once without deleting v1, records complete and inconclusive, excludes quick, and enforces retention`() = withTempDir { dir ->
        val nowMs = 1_760_000_000_000L // 2025-10-09T08:53:20Z
        val v1File = dir.resolve("history-v1.json").toFile()
        val v1OriginalJson = """{"version":1,"entries":[{"sessionId":"v1-cs2","verdict":"ready","pingMs":19.5,"jitterMs":1.8,"packetLossPercentage":0.0,"regionId":"sa-east-1","capturedAt":"2025-10-09T08:00:00Z","gameId":"cs2","gameTitle":"Counter-Strike 2","loadDeltaMs":4.0,"worstSpikeMs":28.0},{"sessionId":"v1-gen","verdict":"CONDIÇÕES INSTÁVEIS","pingMs":32.0,"jitterMs":9.0,"packetLossPercentage":0.0,"regionId":"sa-east-1","capturedAt":"2025-10-08T12:00:00Z","gameId":"general"},{"sessionId":"v1-old","verdict":"ready","pingMs":20.0,"jitterMs":1.0,"packetLossPercentage":0.0,"regionId":"sa-east-1","capturedAt":"2025-01-01T00:00:00Z","gameId":"valorant"}]}"""
        v1File.writeText(v1OriginalJson, StandardCharsets.UTF_8)

        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val samples60 = List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) {
            ProbeSample(it, 17.0, ProbeOutcome.RECEIVED, it)
        }
        val okOrch = CheckOrchestrator(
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
        val quickOrch = QuickCheckOrchestrator(
            probes = ProbeCollector { _, _, _ ->
                ProbeCollection(List(25) { ProbeSample(it, 15.0, ProbeOutcome.RECEIVED, it) }, null)
            },
            local = null,
            plannedRouteProbes = 25,
        )

        var clock = nowMs
        AsyncV2Host(
            dir,
            catalogTransport = transport,
            orchestrator = okOrch,
            quickOrchestrator = quickOrch,
            clockMillis = { clock },
        ).use { host ->
            host.helloV2()

            host.send("""{"type":"history.snapshot","requestId":"hs1"}""")
            val snap1 = host.awaitMessage { it.str("requestId") == "hs1" }
            val migrated = snap1["entries"]!!.jsonArray
            // v1-old (>90 dias) é descartado pela retenção; v1-cs2 e v1-gen migram sem perda
            assertEquals(2, migrated.size)
            assertEquals("v1-cs2", migrated[0].jsonObject.str("sessionId"))
            assertEquals("ready", migrated[0].jsonObject.str("verdict"))
            assertEquals(19.5, migrated[0].jsonObject["pingMs"]!!.double())
            assertEquals(4.0, migrated[0].jsonObject["loadDeltaMs"]!!.double())
            assertEquals("v1-gen", migrated[1].jsonObject.str("sessionId"))
            assertEquals("generic-gaming", migrated[1].jsonObject.str("gameId"))
            assertEquals("caution", migrated[1].jsonObject.str("verdict"))
            assertTrue(v1File.isFile)
            assertEquals(v1OriginalJson, v1File.readText(StandardCharsets.UTF_8))
            assertTrue(dir.resolve("history-v2.json").toFile().isFile)

            // Teste rápido NUNCA grava histórico
            host.send("""{"type":"start","requestId":"rq-nohist","sessionId":"sq-nohist","gameId":"cs2","mode":"quick","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "sq-nohist" }

            // Teste completo grava no histórico
            clock += 5_000L
            host.send("""{"type":"start","requestId":"rc-hist","sessionId":"sc-hist","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "sc-hist" }

            host.send("""{"type":"history.snapshot","requestId":"hs2"}""")
            val snap2 = host.awaitMessage { it.str("requestId") == "hs2" }["entries"]!!.jsonArray
            assertEquals(3, snap2.size)
            assertEquals("sc-hist", snap2[0].jsonObject.str("sessionId"))
            assertTrue(snap2.none { it.jsonObject.str("sessionId") == "sq-nohist" })

            // Limpar histórico não apaga history-v1.json e não remigra depois
            host.send("""{"type":"history.clear","requestId":"hc1"}""")
            val cleared = host.awaitMessage { it.str("requestId") == "hc1" }
            assertEquals("history.snapshot", cleared.str("type"))
            assertEquals(0, cleared["entries"]!!.jsonArray.size)
            assertTrue(v1File.isFile)
        }

        // Reabrir após clear NÃO reimporta history-v1.json e grava inclusive complete inconclusivo
        val deadOrch = CheckOrchestrator(
            probes = ProbeCollector { _, _, _ ->
                ProbeCollection(List(5) { ProbeSample(it, outcome = ProbeOutcome.TIMEOUT) }, InconclusiveReason.POOR_SAMPLE_QUALITY)
            },
            load = LoadTransfer { _, _, _ -> LoadOutcome.Unavailable },
        )
        AsyncV2Host(dir, catalogTransport = transport, orchestrator = deadOrch, clockMillis = { clock + 10_000L }).use { host ->
            host.helloV2()
            host.send("""{"type":"history.snapshot","requestId":"hs3"}""")
            assertEquals(0, host.awaitMessage { it.str("requestId") == "hs3" }["entries"]!!.jsonArray.size)

            host.send("""{"type":"start","requestId":"r-inc-h","sessionId":"s-inc-h","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-inc-h" }

            host.send("""{"type":"history.snapshot","requestId":"hs4"}""")
            val entries = host.awaitMessage { it.str("requestId") == "hs4" }["entries"]!!.jsonArray
            assertEquals(1, entries.size)
            assertEquals("s-inc-h", entries[0].jsonObject.str("sessionId"))
            assertEquals("inconclusive", entries[0].jsonObject.str("verdict"))
        }

        // Retenção de 100 registros por jogo (verificando store direto para 105 entradas)
        val store = HistoryV2Store(dir.resolve("retention-test"), clockMillis = { nowMs })
        repeat(105) { i ->
            store.record(
                HistoryEntryV2(
                    sessionId = "cs-$i",
                    capturedAtEpochMs = nowMs - (104 - i) * 1_000L,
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
            )
        }
        store.record(
            HistoryEntryV2(
                sessionId = "val-1",
                capturedAtEpochMs = nowMs,
                gameId = "valorant",
                gameTitle = "VALORANT",
                effectivePlatform = "pc",
                isEstimate = false,
                observedTransport = "ethernet",
                verdict = "ready",
                headline = "PRONTO PARA RANKED",
                subtitle = "ok",
                primaryWeight = "Rota estável",
                score = 95,
                pingMs = 15.0,
                jitterMs = 1.0,
                packetLossPercentage = 0.0,
                worstSpikeMs = 17.0,
                p95Ms = 16.0,
                p99Ms = 17.0,
                validResponseCount = 60,
                plannedCount = 60,
                regionId = "sa-east-1",
                regionLabel = "São Paulo",
                regionSource = "confirmed",
                profileId = "BATTLE_ROYALE_COMPETITIVE",
                loadMeasured = true,
                loadTransfer = "MEASURED",
                loadDeltaMs = 1.0,
                bufferbloatGrade = "A+",
                findings = emptyList(),
                recommendations = emptyList(),
                ruleVersions = mapOf("readiness" to "readiness-v3.0"),
            )
        )
        val retained = store.snapshot()
        assertEquals(101, retained.size)
        assertEquals(100, retained.count { it.gameId == "cs2" })
        assertTrue(retained.none { it.sessionId == "cs-0" })
        assertTrue(retained.any { it.sessionId == "cs-104" })
        assertTrue(retained.any { it.sessionId == "val-1" })
    }

    @Test
    fun `corrupted history-v2 json never crashes host and is never overwritten`() = withTempDir { dir ->
        val corruptedFile = dir.resolve("history-v2.json").toFile()
        val corruptedContent = "{not-valid-json!!!"
        corruptedFile.writeText(corruptedContent, StandardCharsets.UTF_8)

        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val samples60 = List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) {
            ProbeSample(it, 20.0, ProbeOutcome.RECEIVED, it)
        }
        val okOrch = CheckOrchestrator(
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

        AsyncV2Host(dir, catalogTransport = transport, orchestrator = okOrch).use { host ->
            host.helloV2()
            host.send("""{"type":"history.snapshot","requestId":"hs-corrupt"}""")
            val snap = host.awaitMessage { it.str("requestId") == "hs-corrupt" }
            assertEquals(0, snap["entries"]!!.jsonArray.size)

            host.send("""{"type":"start","requestId":"r-after","sessionId":"s-after","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            val result = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-after" }
            assertEquals("completed", result.str("status"))

            host.send("""{"type":"history.clear","requestId":"hc-corrupt"}""")
            host.awaitMessage { it.str("requestId") == "hc-corrupt" }
        }

        assertEquals(corruptedContent, corruptedFile.readText(StandardCharsets.UTF_8))
    }

    @Test
    fun `history stability and compare work with KMP evaluator, active language and incompatibility checks`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(
                catalogPageJson(
                    listOf(
                        gameJson("cs2", "Counter-Strike 2", confirmedRegions = listOf("sa-east-1", "us-east-1")),
                        gameJson("valorant", "VALORANT", confirmedRegions = listOf("sa-east-1")),
                    )
                )
            )
        }
        var currentRtt = 20.0
        var failNext = false
        val orchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, plan, onProgress ->
                if (failNext) {
                    ProbeCollection(List(4) { ProbeSample(it, outcome = ProbeOutcome.TIMEOUT) }, InconclusiveReason.POOR_SAMPLE_QUALITY)
                } else {
                    val samples = List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) {
                        ProbeSample(it, currentRtt, ProbeOutcome.RECEIVED, it)
                    }
                    samples.forEach { s ->
                        onProgress(ProbeProgress.Sent(s.sequence, plan.count))
                        onProgress(ProbeProgress.Received(s))
                    }
                    ProbeCollection(samples, null)
                }
            },
            load = LoadTransfer { _, onFirstByte, onFraction ->
                onFirstByte()
                onFraction(1.0f)
                LoadOutcome.Completed(10_000_000L)
            },
        )
        var clock = 1_760_000_000_000L

        AsyncV2Host(
            dir,
            catalogTransport = transport,
            orchestrator = orchestrator,
            preReadCoordinator = preReadWinner("sa-east-1"),
            clockMillis = { clock },
        ).use { host ->
            host.helloV2()

            // 3 medições comparáveis em cs2/ethernet/sa-east-1
            currentRtt = 24.0
            host.send("""{"type":"start","requestId":"r1","sessionId":"s1","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s1" }

            clock += 60_000L
            currentRtt = 18.0
            host.send("""{"type":"start","requestId":"r2","sessionId":"s2","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s2" }

            clock += 60_000L
            currentRtt = 19.0
            host.send("""{"type":"start","requestId":"r3","sessionId":"s3","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s3" }

            // 1 medição em wifi e 1 em outro jogo e 1 inconclusiva
            clock += 60_000L
            host.send("""{"type":"start","requestId":"r4","sessionId":"s-wifi","gameId":"cs2","mode":"complete","environment":{"transportType":"wifi","isMetered":false,"gatewayAddress":"192.168.1.1","consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-wifi" }

            clock += 60_000L
            host.send("""{"type":"start","requestId":"r5","sessionId":"s-val","gameId":"valorant","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-val" }

            clock += 60_000L
            failNext = true
            host.send("""{"type":"start","requestId":"r6","sessionId":"s-inc","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-inc" }

            // history.stability em PT-BR
            host.send("""{"type":"history.stability","requestId":"st-pt","windowDays":14,"gameIdFilter":"cs2","networkFilter":"ETHERNET"}""")
            val stPt = host.awaitMessage { it.str("requestId") == "st-pt" }["summary"]!!.jsonObject
            assertEquals("stability-summary-v2", stPt.str("ruleVersion"))
            assertEquals("stability.headline.stable", stPt.str("headlineKey"))
            assertEquals("Rede estável", stPt.str("headline"))
            assertEquals(true, stPt["canDrawCurve"]!!.bool())
            assertNotNull(stPt["rings"]?.jsonObject?.get("ping"))

            // history.stability em EN traduz headline
            host.send("""{"type":"settings.set","requestId":"set-en","settings":{"language":"en"}}""")
            host.awaitMessage { it.str("requestId") == "set-en" }
            host.send("""{"type":"history.stability","requestId":"st-en","windowDays":7,"gameIdFilter":"cs2","networkFilter":"ETHERNET"}""")
            val stEn = host.awaitMessage { it.str("requestId") == "st-en" }["summary"]!!.jsonObject
            assertEquals("Stable network", stEn.str("headline"))

            // Validação de windowDays inválido
            host.send("""{"type":"history.stability","requestId":"st-bad","windowDays":5}""")
            assertEquals("INVALID_REQUEST", host.awaitMessage { it.str("requestId") == "st-bad" }.str("code"))

            // Comparação compatível s1 -> s2 (24 -> 18 ms)
            host.send("""{"type":"history.compare","requestId":"cmp-ok","sessionIdA":"s1","sessionIdB":"s2"}""")
            val cmpOk = host.awaitMessage { it.str("requestId") == "cmp-ok" }
            assertEquals(true, cmpOk["comparable"]!!.bool())
            assertNull(cmpOk["incompatibilityReason"])
            assertEquals(-6.0, cmpOk["deltas"]!!.jsonObject["pingMs"]!!.double())
            assertTrue(cmpOk.str("summaryText")!!.contains("24"))
            assertTrue(cmpOk.str("summaryText")!!.contains("18"))

            // Comparação incompatível (rede diferente, jogo diferente, inconclusivo)
            host.send("""{"type":"history.compare","requestId":"cmp-net","sessionIdA":"s1","sessionIdB":"s-wifi"}""")
            val cmpNet = host.awaitMessage { it.str("requestId") == "cmp-net" }
            assertEquals(false, cmpNet["comparable"]!!.bool())
            assertNotNull(cmpNet.str("incompatibilityReason"))
            assertEquals(0, cmpNet["deltas"]!!.jsonObject.size)

            host.send("""{"type":"history.compare","requestId":"cmp-game","sessionIdA":"s1","sessionIdB":"s-val"}""")
            assertEquals(false, host.awaitMessage { it.str("requestId") == "cmp-game" }["comparable"]!!.bool())

            host.send("""{"type":"history.compare","requestId":"cmp-inc","sessionIdA":"s1","sessionIdB":"s-inc"}""")
            assertEquals(false, host.awaitMessage { it.str("requestId") == "cmp-inc" }["comparable"]!!.bool())

            host.send("""{"type":"history.compare","requestId":"cmp-miss","sessionIdA":"s1","sessionIdB":"missing"}""")
            assertEquals("HISTORY_ENTRY_NOT_FOUND", host.awaitMessage { it.str("requestId") == "cmp-miss" }.str("code"))
        }
    }

    @Test
    fun `quick access enforces 3 slots, returns QUICK_ACCESS_FULL with items, supports replace and remove, and persists`() = withTempDir { dir ->
        val coverUrl = "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/co123.jpg"
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(
                catalogPageJson(
                    listOf(
                        gameJson("cs2", "Counter-Strike 2", coverUrl = coverUrl),
                        gameJson("valorant", "VALORANT"),
                        gameJson("fortnite", "Fortnite"),
                        gameJson("rocket-league", "Rocket League"),
                    )
                )
            )
        }
        val samples60 = List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) {
            ProbeSample(it, 16.0, ProbeOutcome.RECEIVED, it)
        }
        val okOrch = CheckOrchestrator(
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

        AsyncV2Host(
            dir,
            catalogTransport = transport,
            catalogArtworkFetcher = ArtworkFetcher { FetchResult.Bytes(fakeJpeg()) },
            orchestrator = okOrch,
        ).use { host ->
            host.helloV2()

            host.send("""{"type":"catalog.artwork.resolve","requestId":"qa-art","ids":["cs2"]}""")
            host.awaitMessage { it.str("type") == "catalog.artwork.resolved" && it.str("requestId") == "qa-art" }

            host.send("""{"type":"start","requestId":"qa-check","sessionId":"s-qa","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-qa" }

            host.send("""{"type":"quick_access.add","requestId":"qa1","gameId":"cs2"}""")
            val qa1 = host.awaitMessage { it.str("requestId") == "qa1" }
            assertEquals("quick_access.list", qa1.str("type"))
            assertEquals(3, qa1["maxSlots"]!!.int())
            val csItem = qa1["items"]!!.jsonArray.single().jsonObject
            assertEquals("cs2", csItem.str("gameId"))
            assertEquals("Counter-Strike 2", csItem.str("name"))
            assertNotNull(csItem.str("coverPath"))
            assertEquals("ready", csItem.str("lastVerdict"))
            assertEquals(16.0, csItem["lastPingMs"]!!.double())
            assertNotNull(csItem["lastTestedEpochMs"]?.long())

            host.send("""{"type":"quick_access.add","requestId":"qa2","gameId":"valorant"}""")
            assertEquals(2, host.awaitMessage { it.str("requestId") == "qa2" }["items"]!!.jsonArray.size)

            host.send("""{"type":"quick_access.add","requestId":"qa3","gameId":"fortnite"}""")
            assertEquals(3, host.awaitMessage { it.str("requestId") == "qa3" }["items"]!!.jsonArray.size)

            // 4º item dispara QUICK_ACCESS_FULL com items[]
            host.send("""{"type":"quick_access.add","requestId":"qa4","gameId":"rocket-league"}""")
            val fullErr = host.awaitMessage { it.str("requestId") == "qa4" }
            assertEquals("error", fullErr.str("type"))
            assertEquals("QUICK_ACCESS_FULL", fullErr.str("code"))
            assertEquals(3, fullErr["items"]!!.jsonArray.size)

            // Adicionar generic-gaming ou jogo desconhecido falha
            host.send("""{"type":"quick_access.add","requestId":"qa-gen","gameId":"generic-gaming"}""")
            assertEquals("UNSUPPORTED_GAME", host.awaitMessage { it.str("requestId") == "qa-gen" }.str("code"))
            host.send("""{"type":"quick_access.add","requestId":"qa-unk","gameId":"nao-existe"}""")
            assertEquals("GAME_NOT_FOUND", host.awaitMessage { it.str("requestId") == "qa-unk" }.str("code"))

            // Replace e remove
            host.send("""{"type":"quick_access.replace","requestId":"qa-rep","removeGameId":"valorant","addGameId":"rocket-league"}""")
            val replaced = host.awaitMessage { it.str("requestId") == "qa-rep" }["items"]!!.jsonArray.map { it.jsonObject.str("gameId") }
            assertEquals(listOf("cs2", "rocket-league", "fortnite"), replaced)

            host.send("""{"type":"quick_access.remove","requestId":"qa-rem","gameId":"fortnite"}""")
            val removed = host.awaitMessage { it.str("requestId") == "qa-rem" }["items"]!!.jsonArray.map { it.jsonObject.str("gameId") }
            assertEquals(listOf("cs2", "rocket-league"), removed)
        }

        // Persiste após reinício
        AsyncV2Host(dir, catalogTransport = transport).use { host ->
            host.helloV2()
            host.send("""{"type":"quick_access.list","requestId":"qa-list2"}""")
            val persisted = host.awaitMessage { it.str("requestId") == "qa-list2" }["items"]!!.jsonArray.map { it.jsonObject.str("gameId") }
            assertEquals(listOf("cs2", "rocket-league"), persisted)
        }
    }

    @Test
    fun `duel create, parse and resolve enforce catalog games, expiration, inconclusive guard and HostDuelResolver`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        var currentRtt = 28.0
        var failNext = false
        val orchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, plan, onProgress ->
                if (failNext) {
                    ProbeCollection(List(4) { ProbeSample(it, outcome = ProbeOutcome.TIMEOUT) }, InconclusiveReason.POOR_SAMPLE_QUALITY)
                } else {
                    val samples = List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) {
                        ProbeSample(it, currentRtt, ProbeOutcome.RECEIVED, it)
                    }
                    samples.forEach { s ->
                        onProgress(ProbeProgress.Sent(s.sequence, plan.count))
                        onProgress(ProbeProgress.Received(s))
                    }
                    ProbeCollection(samples, null)
                }
            },
            load = LoadTransfer { _, onFirstByte, onFraction ->
                onFirstByte()
                onFraction(1.0f)
                LoadOutcome.Completed(10_000_000L)
            },
        )
        var clock = 1_760_000_000_000L

        AsyncV2Host(dir, catalogTransport = transport, orchestrator = orchestrator, clockMillis = { clock }).use { host ->
            host.helloV2()

            // Sessão do desafiante (28 ms), oponente (15 ms), genérico (20 ms) e inconclusivo
            currentRtt = 28.0
            host.send("""{"type":"start","requestId":"d-s1","sessionId":"s-ch","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-ch" }

            currentRtt = 15.0
            host.send("""{"type":"start","requestId":"d-s2","sessionId":"s-op","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-op" }

            currentRtt = 20.0
            host.send("""{"type":"start","requestId":"d-s3","sessionId":"s-gen","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-gen" }

            failNext = true
            host.send("""{"type":"start","requestId":"d-s4","sessionId":"s-inc","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-inc" }

            // duel.create com jogo do catálogo e com generic-gaming
            host.send("""{"type":"duel.create","requestId":"dc1","sessionId":"s-ch","challengerNick":"FalleN"}""")
            val dc1 = host.awaitMessage { it.str("requestId") == "dc1" }
            assertEquals("duel.create", dc1.str("type"))
            val webUrl = assertNotNull(dc1.str("webUrl"))
            assertTrue(webUrl.startsWith("https://lagcheck.signallq.com/vs?"))
            assertTrue(assertNotNull(dc1.str("customSchemeUrl")).startsWith("lagcheck://vs?"))
            assertTrue(assertNotNull(dc1.str("discordText")).contains("FalleN"))
            assertEquals(clock + 1_800_000L, dc1["expiresAtEpochMs"]!!.long())
            val qrObj = assertNotNull(dc1["qr"]?.jsonObject)
            assertEquals(webUrl, QrCodeGeneratorTest.decodeJsonQr(qrObj))

            host.send("""{"type":"duel.create","requestId":"dc-gen","sessionId":"s-gen"}""")
            assertEquals("duel.create", host.awaitMessage { it.str("requestId") == "dc-gen" }.str("type"))

            // Erros de duel.create
            host.send("""{"type":"duel.create","requestId":"dc-inc","sessionId":"s-inc"}""")
            assertEquals("DUEL_INCONCLUSIVE_SOURCE", host.awaitMessage { it.str("requestId") == "dc-inc" }.str("code"))
            host.send("""{"type":"duel.create","requestId":"dc-miss","sessionId":"nao-existe"}""")
            assertEquals("HISTORY_ENTRY_NOT_FOUND", host.awaitMessage { it.str("requestId") == "dc-miss" }.str("code"))

            // duel.parse válido
            host.send("""{"type":"duel.parse","requestId":"dp1","uri":"$webUrl"}""")
            val dp1 = host.awaitMessage { it.str("requestId") == "dp1" }
            assertEquals(false, dp1["expired"]!!.bool())
            assertEquals(1800L, dp1["remainingSeconds"]!!.long())
            val challenger = dp1["challenger"]!!.jsonObject
            assertEquals("cs2", challenger.str("gameId"))
            assertEquals("Counter-Strike 2", challenger.str("gameName"))
            assertEquals("São Paulo", challenger.str("regionLabel"))
            assertEquals("ready", challenger.str("verdict"))
            assertEquals("FalleN", challenger.str("challengerNick"))

            // duel.parse rejeita URI inválida e jogo fora do catálogo
            host.send("""{"type":"duel.parse","requestId":"dp-bad","uri":"https://example.com/vs?g=cs2"}""")
            assertEquals("DUEL_INVALID_URI", host.awaitMessage { it.str("requestId") == "dp-bad" }.str("code"))
            host.send("""{"type":"duel.parse","requestId":"dp-unk","uri":"lagcheck://vs?g=jogo-inventado&r=sa-east-1&p=20.0&l=0.0&j=2.0&v=ready&t=1760000000"}""")
            assertEquals("DUEL_UNSUPPORTED_GAME", host.awaitMessage { it.str("requestId") == "dp-unk" }.str("code"))

            // duel.resolve (oponente 15 ms vence desafiante 28 ms)
            host.send("""{"type":"duel.resolve","requestId":"dr1","challengerUri":"$webUrl","opponentSessionId":"s-op"}""")
            val dr1 = host.awaitMessage { it.str("requestId") == "dr1" }
            assertEquals("OPPONENT", dr1.str("winner"))
            assertEquals(false, dr1["challengerLead"]!!.bool())
            assertEquals(13.0, dr1["deltaMs"]!!.double())
            assertTrue(dr1.str("headline")!!.isNotBlank())
            assertTrue(dr1.str("subheadline")!!.isNotBlank())
            assertEquals(15.0, dr1["opponent"]!!.jsonObject["p50Ms"]!!.double())

            // duel.resolve rejeita inconclusivo como oponente
            host.send("""{"type":"duel.resolve","requestId":"dr-inc","challengerUri":"$webUrl","opponentSessionId":"s-inc"}""")
            assertEquals("DUEL_INCONCLUSIVE_SOURCE", host.awaitMessage { it.str("requestId") == "dr-inc" }.str("code"))

            // Após 30 minutos: duel.parse marca expired = true e duel.resolve retorna DUEL_EXPIRED
            clock += 1_801_000L
            host.send("""{"type":"duel.parse","requestId":"dp-exp","uri":"$webUrl"}""")
            val dpExp = host.awaitMessage { it.str("requestId") == "dp-exp" }
            assertEquals(true, dpExp["expired"]!!.bool())
            assertEquals(0L, dpExp["remainingSeconds"]!!.long())

            host.send("""{"type":"duel.resolve","requestId":"dr-exp","challengerUri":"$webUrl","opponentSessionId":"s-op"}""")
            assertEquals("DUEL_EXPIRED", host.awaitMessage { it.str("requestId") == "dr-exp" }.str("code"))
        }
    }

    @Test
    fun `diagnostics local start probes wifi and ethernet with allowEthernet and returns UNOBSERVABLE otherwise`() = withTempDir { dir ->
        val gatewayCalls = CopyOnWriteArrayList<String>()
        val prober = DiagnosticsProber(
            gatewayProber = GatewayProber(GatewayExchange { address, _ ->
                gatewayCalls += address
                2.5
            })
        )

        AsyncV2Host(dir, diagnosticsProber = prober).use { host ->
            host.helloV2()

            // Ethernet com gateway IPv4 válido (inclusive com isMetered/sem consentimento: rede limitada não muda o Raio-X)
            host.send("""{"type":"diagnostics.local.start","requestId":"dl-eth","sessionId":"dx-eth","environment":{"transportType":"ethernet","gatewayAddress":"192.168.1.1","localIp":"192.168.1.20","isMetered":true,"consentGiven":false}}""")
            val startedEth = host.awaitMessage { it.str("requestId") == "dl-eth" && it.str("type") == "diagnostics.started" }
            assertEquals("local", startedEth.str("tab"))
            val progEth = host.awaitMessage { it.str("type") == "diagnostics.progress" && it.str("sessionId") == "dx-eth" }
            assertEquals("probing_gateway_dns", progEth.str("stage"))
            assertEquals(5, progEth["planned"]!!.int())

            val resEth = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-eth" }
            assertEquals("local", resEth.str("tab"))
            assertEquals("ethernet", resEth.str("observedTransport"))
            assertEquals(false, resEth["tcpAbortedAfter5Failures"]!!.bool())
            val ethReading = resEth["reading"]!!.jsonObject
            assertEquals("diagnostics-reading-v1", ethReading.str("ruleVersion"))
            assertEquals("UDP_DNS_LOCAL", ethReading.str("protocol"))
            assertEquals("COMPLETED", ethReading.str("status"))
            assertEquals(5, ethReading["plannedCount"]!!.int())
            assertEquals(5, ethReading["validCount"]!!.int())
            assertEquals(2.5, ethReading["p50Ms"]!!.double())
            assertEquals(5, gatewayCalls.size)

            // Wi-Fi com gateway IPv4 válido
            host.send("""{"type":"diagnostics.local.start","requestId":"dl-wifi","sessionId":"dx-wifi","environment":{"transportType":"wifi","gatewayAddress":"10.0.0.1"}}""")
            val resWifi = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-wifi" }
            assertEquals("wifi", resWifi.str("observedTransport"))
            assertEquals("COMPLETED", resWifi["reading"]!!.jsonObject.str("status"))
            assertEquals(10, gatewayCalls.size)

            // Ethernet sem gateway -> UNOBSERVABLE sem métricas inventadas
            host.send("""{"type":"diagnostics.local.start","requestId":"dl-nogw","sessionId":"dx-nogw","environment":{"transportType":"ethernet"}}""")
            val resNoGw = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-nogw" }
            val noGwReading = resNoGw["reading"]!!.jsonObject
            assertEquals("UNOBSERVABLE", noGwReading.str("status"))
            assertEquals(0, noGwReading["plannedCount"]!!.int())
            assertNull(noGwReading["p50Ms"])
            assertNull(noGwReading["jitterMs"])

            // Cellular e Unknown (mesmo com gatewayAddress informado) -> UNOBSERVABLE sem sondar gateway
            host.send("""{"type":"diagnostics.local.start","requestId":"dl-cell","sessionId":"dx-cell","environment":{"transportType":"cellular","gatewayAddress":"192.168.1.1"}}""")
            val resCell = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-cell" }
            assertEquals("cellular", resCell.str("observedTransport"))
            assertEquals("UNOBSERVABLE", resCell["reading"]!!.jsonObject.str("status"))

            host.send("""{"type":"diagnostics.local.start","requestId":"dl-unk","sessionId":"dx-unk","environment":{"transportType":"unknown","gatewayAddress":"192.168.1.1"}}""")
            val resUnk = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-unk" }
            assertEquals("unknown", resUnk.str("observedTransport"))
            assertEquals("UNOBSERVABLE", resUnk["reading"]!!.jsonObject.str("status"))
            assertEquals(10, gatewayCalls.size)

            // Validação de entrada
            host.send("""{"type":"diagnostics.local.start","requestId":"dl-bad-sid","sessionId":"","environment":{"transportType":"wifi"}}""")
            assertEquals("INVALID_SESSION_ID", host.awaitMessage { it.str("requestId") == "dl-bad-sid" }.str("code"))
            host.send("""{"type":"diagnostics.local.start","requestId":"dl-bad-env","sessionId":"dx-bad-env","environment":{"transportType":"bluetooth"}}""")
            assertEquals("INVALID_REQUEST", host.awaitMessage { it.str("requestId") == "dl-bad-env" }.str("code"))
        }
    }

    @Test
    fun `diagnostics server start covers target validation, DNS failure, TCP fallback with tcpAbortedAfter5Failures, and UDP A2S`() = withTempDir { dir ->
        var failTcpConnect = true
        var returnEmptyDns = false
        val fakeUdpSocket: () -> DatagramSocket = {
            object : DatagramSocket(null as SocketAddress?) {
                override fun connect(address: InetAddress?, port: Int) {}
                override fun setSoTimeout(timeout: Int) {}
                override fun send(p: DatagramPacket?) {}
                override fun receive(p: DatagramPacket?) {
                    throw SocketTimeoutException("sem resposta UDP A2S")
                }
                override fun close() {
                    super.close()
                }
            }
        }
        val fakeTcpSocket: () -> Socket = {
            object : Socket() {
                override fun connect(endpoint: SocketAddress?, timeout: Int) {
                    if (failTcpConnect) throw SocketTimeoutException("tcp timeout")
                }
                override fun close() {}
            }
        }
        val prober = DiagnosticsProber(
            customConfig = CustomServerProbeConfig(
                handshakeAttempts = 1,
                handshakeTimeoutMillis = 5L,
                probeCount = 20,
                probeIntervalMillis = 1L,
                probeTimeoutMillis = 15L,
            ),
            udpSocketFactory = fakeUdpSocket,
            tcpSocketFactory = fakeTcpSocket,
            dnsLookup = {
                if (returnEmptyDns) emptyList()
                else listOf(InetAddress.getByAddress("192.0.2.10", byteArrayOf(192.toByte(), 0, 2, 10)))
            },
        )

        AsyncV2Host(dir, diagnosticsProber = prober).use { host ->
            host.helloV2()

            // Alvos inválidos -> INVALID_TARGET
            host.send("""{"type":"diagnostics.server.start","requestId":"ds-bad1","sessionId":"dx-bad1","host":"0.0.0.0","port":27015}""")
            assertEquals("INVALID_TARGET", host.awaitMessage { it.str("requestId") == "ds-bad1" }.str("code"))
            host.send("""{"type":"diagnostics.server.start","requestId":"ds-bad2","sessionId":"dx-bad2","host":"play.example.com"}""")
            assertEquals("INVALID_TARGET", host.awaitMessage { it.str("requestId") == "ds-bad2" }.str("code"))
            host.send("""{"type":"diagnostics.server.start","requestId":"ds-bad3","sessionId":"dx-bad3","host":"","port":27015}""")
            assertEquals("INVALID_TARGET", host.awaitMessage { it.str("requestId") == "ds-bad3" }.str("code"))

            // Fallback TCP falhando 5 vezes seguidas -> encerra cedo com tcpAbortedAfter5Failures = true
            failTcpConnect = true
            host.send("""{"type":"diagnostics.server.start","requestId":"ds-tcp5","sessionId":"dx-tcp5","host":"play.example.com","port":27015}""")
            assertEquals("diagnostics.started", host.awaitMessage { it.str("requestId") == "ds-tcp5" }.str("type"))
            val tcpFallbackStage = host.awaitMessage {
                it.str("type") == "diagnostics.progress" &&
                    it.str("sessionId") == "dx-tcp5" &&
                    it.str("stage") == "probing_tcp_connect"
            }
            assertEquals("server", tcpFallbackStage.str("tab"))
            assertEquals(1, tcpFallbackStage["resolvedIps"]!!.jsonArray.size)

            val tcpAbortRes = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-tcp5" }
            assertEquals("server", tcpAbortRes.str("tab"))
            assertEquals("play.example.com:27015", tcpAbortRes.str("targetKey"))
            assertEquals("play.example.com", tcpAbortRes.str("host"))
            assertEquals(27015, tcpAbortRes["port"]!!.int())
            assertEquals("192.0.2.10", tcpAbortRes["usedIp"]!!.jsonObject.str("address"))
            assertEquals(true, tcpAbortRes["tcpAbortedAfter5Failures"]!!.bool())
            val abortReading = tcpAbortRes["reading"]!!.jsonObject
            assertEquals("TCP_CONNECT", abortReading.str("protocol"))
            assertEquals("NO_RESPONSE", abortReading.str("status"))
            assertEquals(5, abortReading["plannedCount"]!!.int())
            assertEquals(0, abortReading["validCount"]!!.int())
            assertEquals(5, abortReading["failureCount"]!!.int())
            assertEquals(5, abortReading["timeoutCount"]!!.int())
            assertNull(abortReading["p50Ms"])

            // Fallback TCP respondendo -> completa 20 sondas com tcpAbortedAfter5Failures = false
            failTcpConnect = false
            host.send("""{"type":"diagnostics.server.start","requestId":"ds-tcp-ok","sessionId":"dx-tcp-ok","host":"play.example.com:27015"}""")
            val tcpOkRes = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-tcp-ok" }
            assertEquals(false, tcpOkRes["tcpAbortedAfter5Failures"]!!.bool())
            val okReading = tcpOkRes["reading"]!!.jsonObject
            assertEquals("TCP_CONNECT", okReading.str("protocol"))
            assertEquals("COMPLETED", okReading.str("status"))
            assertEquals(20, okReading["plannedCount"]!!.int())
            assertEquals(20, okReading["validCount"]!!.int())
            assertNotNull(okReading["p95Ms"]?.double())

            // DNS sem resposta -> UNOBSERVABLE sem gravar histórico
            returnEmptyDns = true
            host.send("""{"type":"diagnostics.server.start","requestId":"ds-dns0","sessionId":"dx-dns0","host":"missing.example.com","port":27015}""")
            val dnsRes = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-dns0" }
            assertEquals("UNOBSERVABLE", dnsRes["reading"]!!.jsonObject.str("status"))
            assertEquals(0, dnsRes["resolvedIps"]!!.jsonArray.size)
            assertNull(dnsRes["usedIp"])
            assertEquals(false, dnsRes["tcpAbortedAfter5Failures"]!!.bool())

            host.send("""{"type":"diagnostics.history.list","requestId":"dh-check"}""")
            val historyEntries = host.awaitMessage { it.str("requestId") == "dh-check" }["entries"]!!.jsonArray
            assertEquals(2, historyEntries.size)
            assertTrue(historyEntries.none { it.jsonObject.str("host") == "missing.example.com" })
        }

        // Caminho UDP Steam A2S via DiagnosticsGateway fake sem rede
        val a2sGateway = object : DiagnosticsGateway {
            override suspend fun resolveTargetAddresses(target: DiagnosticsTarget): List<ResolvedIp> =
                listOf(ResolvedIp("203.0.113.5", DiagnosticsHostKind.IPV4))

            override suspend fun probeCustomServer(
                target: DiagnosticsTarget,
                resolvedIps: List<ResolvedIp>,
                onStage: (Stage) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): CustomServerProbeResult {
                onStage(Stage.UDP_STEAM_A2S)
                onProgress(1, 20, 14.5)
                val samples = List(20) { ProbeSample(it, 14.5, ProbeOutcome.RECEIVED, it) }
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

        AsyncV2Host(dir, diagnosticsGateway = a2sGateway).use { host ->
            host.helloV2()
            host.send("""{"type":"diagnostics.server.start","requestId":"ds-udp","sessionId":"dx-udp","host":"203.0.113.5","port":"27015"}""")
            val progUdp = host.awaitMessage {
                it.str("type") == "diagnostics.progress" && it.str("sessionId") == "dx-udp" && it.str("stage") == "probing_udp_a2s" && it["latestPingMs"] != null
            }
            assertEquals(14.5, progUdp["latestPingMs"]!!.double())

            val resUdp = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-udp" }
            assertEquals("UDP_STEAM_A2S", resUdp["reading"]!!.jsonObject.str("protocol"))
            assertEquals("COMPLETED", resUdp["reading"]!!.jsonObject.str("status"))
            assertEquals("203.0.113.5", resUdp["usedIp"]!!.jsonObject.str("address"))
            assertEquals(false, resUdp["tcpAbortedAfter5Failures"]!!.bool())
        }
    }

    @Test
    fun `diagnostics internet start resolves closest and explicit regions with localized labels and validates regionId`() = withTempDir { dir ->
        val coordinator = DiagnosticsInternetCoordinator(preReadCoordinator = preReadWinner("eu-central-1"))
        val fakeInternetGateway = object : DiagnosticsGateway {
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
            ): LocalNetworkProbeResult = error("unused")
            override suspend fun probeInternet(
                selectedRegionOrClosest: String?,
                availableRegionIds: List<String>,
                onRegionResolved: (String) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): InternetDiagnosticsResult {
                val chosen = if (selectedRegionOrClosest == DiagnosticsInternetCoordinator.CLOSEST_OPTION_ID) {
                    coordinator.resolveClosestRegion(availableRegionIds)
                } else {
                    selectedRegionOrClosest!!
                }
                onRegionResolved(chosen)
                onProgress(1, 20, 22.0)
                val samples = List(20) { ProbeSample(it, 22.0, ProbeOutcome.RECEIVED, it) }
                return InternetDiagnosticsResult(
                    regionId = chosen,
                    reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_GAMELIFT, samples),
                )
            }
        }

        AsyncV2Host(dir, diagnosticsGateway = fakeInternetGateway).use { host ->
            host.helloV2()

            host.send("""{"type":"diagnostics.internet.start","requestId":"di-closest","sessionId":"dx-closest","regionId":"closest"}""")
            val selProg = host.awaitMessage {
                it.str("type") == "diagnostics.progress" && it.str("sessionId") == "dx-closest" && it.str("stage") == "selecting_region"
            }
            assertEquals("internet", selProg.str("tab"))

            val probeProg = host.awaitMessage {
                it.str("type") == "diagnostics.progress" && it.str("sessionId") == "dx-closest" && it.str("stage") == "probing_gamelift" && it["latestPingMs"] != null
            }
            assertEquals("eu-central-1", probeProg.str("regionId"))
            assertEquals("Frankfurt", probeProg.str("regionLabel"))

            val closestRes = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-closest" }
            assertEquals("internet", closestRes.str("tab"))
            assertEquals("eu-central-1", closestRes.str("regionId"))
            assertEquals("Frankfurt", closestRes.str("regionLabel"))
            assertEquals("UDP_GAMELIFT", closestRes["reading"]!!.jsonObject.str("protocol"))
            assertEquals("COMPLETED", closestRes["reading"]!!.jsonObject.str("status"))

            // Região explícita em EN usa label localizado
            host.send("""{"type":"settings.set","requestId":"di-en","settings":{"language":"en"}}""")
            host.awaitMessage { it.str("requestId") == "di-en" }

            host.send("""{"type":"diagnostics.internet.start","requestId":"di-us","sessionId":"dx-us","regionId":"us-east-1"}""")
            val usRes = host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-us" }
            assertEquals("us-east-1", usRes.str("regionId"))
            assertEquals("N. Virginia", usRes.str("regionLabel"))

            // Erros de validação
            host.send("""{"type":"diagnostics.internet.start","requestId":"di-missing","sessionId":"dx-m"}""")
            assertEquals("INVALID_REQUEST", host.awaitMessage { it.str("requestId") == "di-missing" }.str("code"))
            host.send("""{"type":"diagnostics.internet.start","requestId":"di-bad-reg","sessionId":"dx-r","regionId":"mars-1"}""")
            assertEquals("INVALID_REGION_CHOICE", host.awaitMessage { it.str("requestId") == "di-bad-reg" }.str("code"))
        }
    }

    @Test
    fun `diagnostics cancel discards partial reading and enforces mutual exclusion with Check via SESSION_ACTIVE`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
        }
        val slowOrchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, _, onProgress ->
                onProgress(ProbeProgress.Sent(0, 60))
                delay(10_000L)
                ProbeCollection(emptyList(), null)
            },
            load = LoadTransfer { _, _, _ -> LoadOutcome.Unavailable },
        )
        val slowGateway = object : DiagnosticsGateway {
            override suspend fun resolveTargetAddresses(target: DiagnosticsTarget): List<ResolvedIp> =
                listOf(ResolvedIp("192.0.2.50", DiagnosticsHostKind.IPV4))

            override suspend fun probeCustomServer(
                target: DiagnosticsTarget,
                resolvedIps: List<ResolvedIp>,
                onStage: (Stage) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): CustomServerProbeResult {
                onStage(Stage.UDP_STEAM_A2S)
                onProgress(1, 20, 12.0)
                delay(10_000L)
                error("unreachable")
            }

            override suspend fun probeLocalNetwork(
                transportType: RadioTelemetrySnapshot.TransportType,
                gatewayAddress: String?,
                allowEthernet: Boolean,
            ): LocalNetworkProbeResult =
                LocalNetworkProbeResult.Supported(
                    reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_DNS_LOCAL, emptyList()),
                    gatewayAddress = null,
                    isWiFi = false,
                )

            override suspend fun probeInternet(
                selectedRegionOrClosest: String?,
                availableRegionIds: List<String>,
                onRegionResolved: (String) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): InternetDiagnosticsResult {
                onRegionResolved("sa-east-1")
                delay(10_000L)
                error("unreachable")
            }
        }

        AsyncV2Host(
            dir,
            catalogTransport = transport,
            orchestrator = slowOrchestrator,
            diagnosticsGateway = slowGateway,
        ).use { host ->
            host.helloV2()

            // Raio-X ativo bloqueia Check e outro Raio-X com SESSION_ACTIVE
            host.send("""{"type":"diagnostics.server.start","requestId":"dx-s1","sessionId":"dx-slow","host":"192.0.2.50","port":27015}""")
            host.awaitMessage {
                it.str("type") == "diagnostics.progress" && it.str("sessionId") == "dx-slow" && it.str("stage") == "probing_udp_a2s"
            }

            host.send("""{"type":"start","requestId":"chk-blocked","sessionId":"chk-b","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            assertEquals("SESSION_ACTIVE", host.awaitMessage { it.str("requestId") == "chk-blocked" }.str("code"))

            host.send("""{"type":"diagnostics.local.start","requestId":"dx-blocked","sessionId":"dx-b","environment":{"transportType":"ethernet","gatewayAddress":"192.168.1.1"}}""")
            assertEquals("SESSION_ACTIVE", host.awaitMessage { it.str("requestId") == "dx-blocked" }.str("code"))

            // cancel de Check não cancela Raio-X
            host.send("""{"type":"cancel","requestId":"wrong-can","sessionId":"dx-slow"}""")
            assertEquals("SESSION_NOT_FOUND", host.awaitMessage { it.str("requestId") == "wrong-can" }.str("code"))

            // diagnostics.cancel descarta leitura parcial e não grava no histórico
            host.send("""{"type":"diagnostics.cancel","requestId":"dx-can1","sessionId":"dx-slow"}""")
            val cancelled = host.awaitMessage { it.str("type") == "diagnostics.cancelled" && it.str("sessionId") == "dx-slow" }
            assertEquals("user_cancelled", cancelled.str("reason"))
            val cancelErr = host.awaitMessage { it.str("type") == "error" && it.str("sessionId") == "dx-slow" }
            assertEquals("CANCELLED", cancelErr.str("code"))
            assertTrue(host.received.none { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-slow" })

            host.send("""{"type":"diagnostics.history.list","requestId":"dx-h-empty"}""")
            assertEquals(0, host.awaitMessage { it.str("requestId") == "dx-h-empty" }["entries"]!!.jsonArray.size)

            host.send("""{"type":"diagnostics.cancel","requestId":"dx-can2","sessionId":"dx-slow"}""")
            assertEquals("SESSION_NOT_FOUND", host.awaitMessage { it.str("requestId") == "dx-can2" }.str("code"))

            // Check ativo bloqueia Raio-X com SESSION_ACTIVE
            host.send("""{"type":"start","requestId":"chk-s1","sessionId":"chk-slow","gameId":"cs2","mode":"complete","environment":{"transportType":"ethernet","isMetered":false,"consentGiven":true}}""")
            host.awaitMessage { it.str("type") == "progress" && it.str("sessionId") == "chk-slow" && it.str("phase") == "rest" }

            host.send("""{"type":"diagnostics.internet.start","requestId":"dx-blk2","sessionId":"dx-b2","regionId":"sa-east-1"}""")
            assertEquals("SESSION_ACTIVE", host.awaitMessage { it.str("requestId") == "dx-blk2" }.str("code"))

            host.send("""{"type":"diagnostics.cancel","requestId":"wrong-dx-can","sessionId":"chk-slow"}""")
            assertEquals("SESSION_NOT_FOUND", host.awaitMessage { it.str("requestId") == "wrong-dx-can" }.str("code"))

            host.send("""{"type":"cancel","requestId":"chk-can","sessionId":"chk-slow"}""")
            host.awaitMessage { it.str("type") == "error" && it.str("sessionId") == "chk-slow" && it.str("code") == "CANCELLED" }

            // Após cancelar o Check, Raio-X volta a executar normalmente
            host.send("""{"type":"diagnostics.local.start","requestId":"dx-after","sessionId":"dx-after","environment":{"transportType":"ethernet"}}""")
            assertEquals("diagnostics.result", host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-after" }.str("type"))
        }
    }

    @Test
    fun `diagnostics targets and history persist atomically across restarts, enforce 90 days and 100 per target, and ignore corrupted files`() = withTempDir { dir ->
        var clock = 1_760_000_000_000L
        val a2sGateway = object : DiagnosticsGateway {
            override suspend fun resolveTargetAddresses(target: DiagnosticsTarget): List<ResolvedIp> =
                listOf(ResolvedIp("192.0.2.10", DiagnosticsHostKind.IPV4))

            override suspend fun probeCustomServer(
                target: DiagnosticsTarget,
                resolvedIps: List<ResolvedIp>,
                onStage: (Stage) -> Unit,
                onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
            ): CustomServerProbeResult {
                val samples = List(5) { ProbeSample(it, 15.0, ProbeOutcome.RECEIVED, it) }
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

        AsyncV2Host(dir, clockMillis = { clock }, diagnosticsGateway = a2sGateway).use { host ->
            host.helloV2()

            host.send("""{"type":"diagnostics.targets.list","requestId":"dt0"}""")
            assertEquals(0, host.awaitMessage { it.str("requestId") == "dt0" }["targets"]!!.jsonArray.size)

            host.send("""{"type":"diagnostics.targets.save","requestId":"dt1","host":"192.0.2.10","port":27015,"label":"Servidor BR"}""")
            val dt1 = host.awaitMessage { it.str("requestId") == "dt1" }["targets"]!!.jsonArray
            assertEquals(1, dt1.size)
            assertEquals("192.0.2.10:27015", dt1[0].jsonObject.str("targetKey"))
            assertEquals("IPV4", dt1[0].jsonObject.str("kind"))
            assertEquals("Servidor BR", dt1[0].jsonObject.str("label"))
            assertEquals(clock, dt1[0].jsonObject["savedAtEpochMs"]!!.long())

            host.send("""{"type":"diagnostics.targets.save","requestId":"dt2","host":"[2001:db8::1]:7777"}""")
            val dt2 = host.awaitMessage { it.str("requestId") == "dt2" }["targets"]!!.jsonArray
            assertEquals(2, dt2.size)
            assertEquals("[2001:db8::1]:7777", dt2[0].jsonObject.str("targetKey"))
            assertEquals("IPV6", dt2[0].jsonObject.str("kind"))
            assertNull(dt2[0].jsonObject["label"])

            // Alvo inválido -> INVALID_TARGET
            host.send("""{"type":"diagnostics.targets.save","requestId":"dt-bad","host":"0.0.0.0:27015"}""")
            assertEquals("INVALID_TARGET", host.awaitMessage { it.str("requestId") == "dt-bad" }.str("code"))

            // Atualiza label do mesmo destino sem duplicar
            clock += 1_000L
            host.send("""{"type":"diagnostics.targets.save","requestId":"dt3","host":"192.0.2.10","port":"27015","label":"Atualizado"}""")
            val dt3 = host.awaitMessage { it.str("requestId") == "dt3" }["targets"]!!.jsonArray
            assertEquals(2, dt3.size)
            assertEquals("Atualizado", dt3[0].jsonObject.str("label"))

            host.send("""{"type":"diagnostics.targets.remove","requestId":"dt4","targetKey":"[2001:db8::1]:7777"}""")
            val dt4 = host.awaitMessage { it.str("requestId") == "dt4" }["targets"]!!.jsonArray
            assertEquals(1, dt4.size)
            assertEquals("192.0.2.10:27015", dt4.single().jsonObject.str("targetKey"))

            host.send("""{"type":"diagnostics.targets.remove","requestId":"dt-rem-bad","targetKey":""}""")
            assertEquals("INVALID_REQUEST", host.awaitMessage { it.str("requestId") == "dt-rem-bad" }.str("code"))

            // Grava uma medição de servidor no histórico DX-04
            host.send("""{"type":"diagnostics.server.start","requestId":"dh-s1","sessionId":"dx-h1","host":"192.0.2.10","port":27015}""")
            host.awaitMessage { it.str("type") == "diagnostics.result" && it.str("sessionId") == "dx-h1" }
        }

        // Reabertura lê alvos e histórico persistidos e suporta clear
        AsyncV2Host(dir, clockMillis = { clock }, diagnosticsGateway = a2sGateway).use { host ->
            host.helloV2()
            host.send("""{"type":"diagnostics.targets.list","requestId":"dt-reopen"}""")
            val targets = host.awaitMessage { it.str("requestId") == "dt-reopen" }["targets"]!!.jsonArray
            assertEquals(1, targets.size)
            assertEquals("Atualizado", targets.single().jsonObject.str("label"))

            host.send("""{"type":"diagnostics.history.list","requestId":"dh-reopen"}""")
            val entries = host.awaitMessage { it.str("requestId") == "dh-reopen" }["entries"]!!.jsonArray
            assertEquals(1, entries.size)
            assertEquals("192.0.2.10:27015", entries.single().jsonObject.str("targetKey"))

            host.send("""{"type":"diagnostics.history.clear","requestId":"dh-clear"}""")
            assertEquals(0, host.awaitMessage { it.str("requestId") == "dh-clear" }["entries"]!!.jsonArray.size)
        }

        // Retenção direta de 90 dias e 100 entradas por destino
        var storeClock = 1_760_000_000_000L
        val retentionDir = dir.resolve("dx-retention")
        val store = DiagnosticsStore(retentionDir, clockMillis = { storeClock })
        val targetA = DiagnosticsTarget("192.0.2.1", 27015, DiagnosticsHostKind.IPV4)
        val targetB = DiagnosticsTarget("192.0.2.2", 27015, DiagnosticsHostKind.IPV4)
        val sampleReading = DiagnosticsReading.evaluate(
            DiagnosticsProtocol.UDP_STEAM_A2S,
            List(5) { ProbeSample(it, 20.0, ProbeOutcome.RECEIVED, it) },
        )

        // Registro com mais de 90 dias deve expirar
        val baseTime = storeClock
        storeClock = baseTime - 91L * 86_400_000L
        store.recordHistory(targetB, sampleReading, "192.0.2.2", listOf("192.0.2.2"), "ethernet", false)

        storeClock = baseTime
        repeat(105) { i ->
            storeClock = baseTime + i * 1_000L
            store.recordHistory(targetA, sampleReading, "192.0.2.1", listOf("192.0.2.1"), "ethernet", false)
        }
        storeClock += 1_000L
        store.recordHistory(targetB, sampleReading, "192.0.2.2", listOf("192.0.2.2"), "ethernet", false)

        val retained = store.listHistory()
        assertEquals(101, retained.size)
        assertEquals(100, retained.count { it.targetKey == "192.0.2.1:27015" })
        assertEquals(1, retained.count { it.targetKey == "192.0.2.2:27015" })

        // Arquivo corrompido nunca derruba o host e nunca é sobrescrito
        val corruptDir = dir.resolve("dx-corrupt")
        Files.createDirectories(corruptDir)
        val badTargetsFile = corruptDir.resolve(DiagnosticsStore.TARGETS_FILE_NAME).toFile()
        val badHistoryFile = corruptDir.resolve(DiagnosticsStore.HISTORY_FILE_NAME).toFile()
        badTargetsFile.writeText("{corrupted-targets", StandardCharsets.UTF_8)
        badHistoryFile.writeText("{corrupted-history", StandardCharsets.UTF_8)

        AsyncV2Host(corruptDir, diagnosticsGateway = a2sGateway).use { host ->
            host.helloV2()
            host.send("""{"type":"diagnostics.targets.list","requestId":"dc-t1"}""")
            assertEquals(0, host.awaitMessage { it.str("requestId") == "dc-t1" }["targets"]!!.jsonArray.size)
            host.send("""{"type":"diagnostics.history.list","requestId":"dc-h1"}""")
            assertEquals(0, host.awaitMessage { it.str("requestId") == "dc-h1" }["entries"]!!.jsonArray.size)
            host.send("""{"type":"diagnostics.targets.save","requestId":"dc-t2","host":"192.0.2.10","port":27015}""")
            host.awaitMessage { it.str("requestId") == "dc-t2" }
            host.send("""{"type":"diagnostics.history.clear","requestId":"dc-h2"}""")
            host.awaitMessage { it.str("requestId") == "dc-h2" }
        }
        assertEquals("{corrupted-targets", badTargetsFile.readText(StandardCharsets.UTF_8))
        assertEquals("{corrupted-history", badHistoryFile.readText(StandardCharsets.UTF_8))
    }

    private fun kotlinx.serialization.json.JsonElement.int(): Int? = (this as? JsonPrimitive)?.intOrNull
    private fun kotlinx.serialization.json.JsonElement.long(): Long? = (this as? JsonPrimitive)?.longOrNull
    private fun kotlinx.serialization.json.JsonElement.double(): Double? = (this as? JsonPrimitive)?.doubleOrNull
    private fun kotlinx.serialization.json.JsonElement.bool(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull
}

private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
