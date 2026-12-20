package com.lagcheck.enginehost

import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.catalog.RemoteCatalogTransport
import com.lagcheck.desktop.analytics.Ga4Config
import com.lagcheck.desktop.analytics.Ga4Transport
import com.lagcheck.desktop.library.artwork.ArtworkFetcher
import com.lagcheck.desktop.library.artwork.FetchResult
import com.lagcheck.desktop.library.info.InfoFetch
import com.lagcheck.desktop.library.info.InfoFetcher
import com.lagcheck.desktop.library.model.GameNetworkSupport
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
import com.lagcheck.network.transport.ProbeCollection
import com.lagcheck.network.transport.ProbeProgress
import com.lagcheck.network.worker.LoadOutcome
import com.lagcheck.session.CheckOrchestrator
import com.lagcheck.session.LoadTransfer
import com.lagcheck.session.ProbeCollector
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProtocolTest {

    private val regions = listOf(
        "af-south-1", "ap-east-1", "ap-northeast-1", "ap-northeast-2", "ap-south-1", "ap-southeast-1", "ap-southeast-2",
        "ca-central-1", "eu-central-1", "eu-north-1", "eu-south-1", "eu-west-1", "eu-west-2", "eu-west-3",
        "me-south-1", "sa-east-1", "us-east-1", "us-east-2", "us-west-1", "us-west-2", "ap-northeast-3",
    )

    private fun beaconsJson(): String = regions.joinToString(",") {
        """{"id":"$it","label":{"pt-BR":"${GlobalProbeRegions.label(it, "pt-BR")}","en":"${GlobalProbeRegions.label(it, "en")}"},"probe":{"host":"gamelift-ping.$it.api.aws","port":7770,"protocolKind":"gameLiftPing"}}"""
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
    ): String {
        val platformsJson = platforms.joinToString(",") { "\"$it\"" }
        val profilesJson = profiles.joinToString(",") { "\"$it\"" }
        val confirmedJson = confirmedRegions.joinToString(",") { "\"$it\"" }
        val suggestedJson = suggestedRegions.joinToString(",") { "\"$it\"" }
        val cover = coverUrl?.let { "\"$it\"" } ?: "null"
        val wide = wideUrl?.let { "\"$it\"" } ?: "null"
        return """{"id":"$id","igdbId":100,"name":"$name","platforms":[$platformsJson],"artwork":{"cover":$cover,"wide":$wide},"isBaseGame":true,"networkMultiplayer":true,"onlineProof":"product_approval","profiles":[$profilesJson],"regions":{"confirmed":[$confirmedJson],"suggested":[$suggestedJson]}}"""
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

    private fun withTempDir(block: (Path) -> Unit) {
        val dir = Files.createTempDirectory("lc_host_test")
        try {
            block(dir)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    private fun passingOrchestrator(rttMs: Double = 24.0): CheckOrchestrator {
        val samples = List(ProbeAcceptancePolicy.PLANNED_PROBE_COUNT) {
            ProbeSample(sequence = it, roundTripMilliseconds = rttMs, outcome = ProbeOutcome.RECEIVED)
        }
        val probes = ProbeCollector { _, _, onProgress ->
            samples.forEach { sample ->
                onProgress(ProbeProgress.Sent(sample.sequence, ProbeAcceptancePolicy.PLANNED_PROBE_COUNT))
                onProgress(ProbeProgress.Received(sample))
            }
            ProbeCollection(samples, null)
        }
        val load = LoadTransfer { _, onFirstByte, onFraction ->
            onFirstByte()
            onFraction(1.0f)
            LoadOutcome.Completed(10_000_000L)
        }
        return CheckOrchestrator(probes = probes, load = load)
    }

    private fun newHost(
        dataDir: Path,
        lines: ArrayDeque<String>,
        out: MutableList<String>,
        catalogTransport: RemoteCatalogTransport = RemoteCatalogTransport { _, _ -> throw IOException("offline") },
    ): EngineHost = EngineHost(
        input = { lines.removeFirstOrNull() },
        output = out::add,
        dataDir = dataDir,
        catalogTransport = catalogTransport,
        catalogArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
        libraryArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
        libraryInfoFetcher = InfoFetcher { InfoFetch.NotFound },
        libraryScanners = emptyList(),
        orchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, _, _ -> ProbeCollection(emptyList(), InconclusiveReason.POOR_SAMPLE_QUALITY) },
            load = LoadTransfer { _, _, _ -> LoadOutcome.Unavailable },
        ),
        locationTransport = IpLocationTransport { error("sem rede em teste") },
        updateSource = UpdateSourceConfig("", "", emptySet()),
        ga4Config = Ga4Config(false, "", ""),
        ga4Transport = Ga4Transport { _, _ -> },
    )

    private class AsyncTestHost(
        dataDir: Path,
        catalogTransport: RemoteCatalogTransport = RemoteCatalogTransport { _, _ -> throw IOException("offline") },
        catalogNowSeconds: () -> Long = { 1_000_000L },
        catalogFirstLoadTimeoutMs: Long = 2_000L,
        catalogArtworkFetcher: ArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
        libraryScanners: List<LibraryScanner> = emptyList(),
        libraryInfoFetcher: InfoFetcher = InfoFetcher { InfoFetch.NotFound },
        orchestrator: CheckOrchestrator = CheckOrchestrator(
            probes = ProbeCollector { _, _, _ -> ProbeCollection(emptyList(), InconclusiveReason.POOR_SAMPLE_QUALITY) },
            load = LoadTransfer { _, _, _ -> LoadOutcome.Unavailable },
        ),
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
                catalogTransport = catalogTransport,
                catalogNowSeconds = catalogNowSeconds,
                catalogFirstLoadTimeoutMs = catalogFirstLoadTimeoutMs,
                catalogArtworkFetcher = catalogArtworkFetcher,
                libraryArtworkFetcher = ArtworkFetcher { FetchResult.NotFound },
                libraryInfoFetcher = libraryInfoFetcher,
                libraryScanners = libraryScanners,
                orchestrator = orchestrator,
                locationTransport = IpLocationTransport { error("sem rede em teste") },
                updateSource = UpdateSourceConfig("", "", emptySet()),
                ga4Config = Ga4Config(false, "", ""),
                ga4Transport = Ga4Transport { _, _ -> },
            )
            thread = Thread({ host.run() }, "engine-host-protocol-test").apply {
                isDaemon = true
                start()
            }
        }

        fun send(line: String) {
            inbox.offer(line)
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

    @Test fun `aborted measurement is never classified as completed`() {
        assertEquals(TerminalKind.INCONCLUSIVE, terminalKind("insufficient_udp_responses"))
        assertEquals(TerminalKind.COMPLETED, terminalKind(null))
    }

    @Test fun `hello advertises a stable protocol`() = withTempDir { dir ->
        val out = mutableListOf<String>()
        val lines = ArrayDeque(listOf("{\"type\":\"hello\",\"requestId\":\"r1\"}"))
        newHost(dir, lines, out).run()
        assertEquals(1, out.size)
        assertTrue(out.single().contains("\"type\":\"hello\""))
        assertTrue(out.single().contains("\"protocol\":\"lagcheck-engine-v1\""))
        assertTrue(out.single().contains("\"requestId\":\"r1\""))
    }

    @Test fun `unknown command returns structured error`() = withTempDir { dir ->
        val out = mutableListOf<String>()
        val lines = ArrayDeque(listOf("{\"type\":\"nope\",\"requestId\":\"r2\"}"))
        newHost(dir, lines, out).run()
        assertTrue(out.single().contains("\"code\":\"UNKNOWN_COMMAND\""))
    }

    @Test fun `cancel error remains valid UTF-8 with Portuguese accents`() = withTempDir { dir ->
        val out = mutableListOf<String>()
        val lines = ArrayDeque(listOf("{\"type\":\"cancel\",\"requestId\":\"r3\",\"sessionId\":\"s1\"}"))
        newHost(dir, lines, out).run()
        val wire = out.single().toByteArray(StandardCharsets.UTF_8).toString(StandardCharsets.UTF_8)
        assertTrue(wire.contains("Nenhuma medição ativa"))
        assertTrue(wire.contains("\"code\":\"SESSION_NOT_FOUND\""))
    }

    @Test fun `library diagnostic id uses only the homologated catalog id`() {
        val supported = PcGame(
            id = "steam_1938090",
            title = "Call of Duty",
            platform = GamePlatform.STEAM,
            networkSupport = GameNetworkSupport.LagcheckSupported("warzone"),
        )
        val general = PcGame(
            id = "steam_123",
            title = "Jogo geral",
            platform = GamePlatform.STEAM,
            networkSupport = GameNetworkSupport.GeneralConnectionOnly(),
        )

        assertEquals("warzone", supported.diagnosticGameId())
        assertNull(general.diagnosticGameId())
    }

    @Test fun `history stability delegates to shared KMP evaluator`() = withTempDir { dir ->
        val out = mutableListOf<String>()
        val payload = """
            {
              "type": "history.stability",
              "requestId": "r4",
              "request": {
                "windowDays": 14,
                "nowEpochMs": 1760000000000,
                "maxPoints": 30,
                "entries": [
                  { "capturedAtEpochMs": 1759990000000, "pingMs": 20.0, "jitterMs": 2.0, "packetLossPercentage": 0.0, "loadDeltaMs": 4.0, "verdict": "READY", "validResponseCount": 30, "gameId": "valorant", "networkType": "ETHERNET", "regionId": "sa-east-1", "ruleVersion": "readiness-v3.0" },
                  { "capturedAtEpochMs": 1759995000000, "pingMs": 22.0, "jitterMs": 3.0, "packetLossPercentage": 0.0, "loadDeltaMs": 6.0, "verdict": "READY", "validResponseCount": 30, "gameId": "valorant", "networkType": "ETHERNET", "regionId": "sa-east-1", "ruleVersion": "readiness-v3.0" },
                  { "capturedAtEpochMs": 1760000000000, "pingMs": 21.0, "jitterMs": 2.5, "packetLossPercentage": 0.0, "loadDeltaMs": 5.0, "verdict": "READY", "validResponseCount": 30, "gameId": "valorant", "networkType": "ETHERNET", "regionId": "sa-east-1", "ruleVersion": "readiness-v3.0" }
                ]
              }
            }
        """.trimIndent().replace("\n", " ")
        val lines = ArrayDeque(listOf(payload))
        newHost(dir, lines, out).run()
        assertEquals(1, out.size)
        val response = out.single()
        assertTrue(response.contains("\"type\":\"history.stability\""))
        assertTrue(response.contains("\"requestId\":\"r4\""))
        assertTrue(response.contains("\"ruleVersion\":\"stability-summary-v2\""))
        assertTrue(response.contains("\"canDrawCurve\":true"))
        assertTrue(response.contains("\"stabilityPercentage\":100"))
    }

    @Test fun `full catalog downloads to dataDir with empty pinned without blocking command loop and respects 24h ttl`() = withTempDir { dir ->
        val gate = CountDownLatch(1)
        val requests = CopyOnWriteArrayList<Pair<String, String?>>()
        var now = 1_000_000L
        val transport = RemoteCatalogTransport { url, etag ->
            requests += url to etag
            if ("cursor=c1" in url) {
                okCatalog(catalogPageJson(listOf(gameJson("valorant", "VALORANT")), cursor = null))
            } else {
                gate.await(5, TimeUnit.SECONDS)
                okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2")), cursor = "c1"), etag = "\"e-full\"")
            }
        }

        AsyncTestHost(dir, catalogTransport = transport, catalogNowSeconds = { now }).use { host ->
            // O laço de comandos responde imediatamente mesmo com a carga inicial aguardando rede.
            host.send("""{"type":"hello","requestId":"r-hello"}""")
            val hello = host.awaitMessage { it.str("requestId") == "r-hello" }
            assertEquals("hello", hello.str("type"))
            gate.countDown()

            host.send("""{"type":"catalog.snapshot","requestId":"r-cat"}""")
            val snap = host.awaitMessage { it.str("requestId") == "r-cat" }
            val games = snap["games"]!!.jsonArray
            assertEquals(listOf("cs2", "valorant"), games.map { it.jsonObject.str("id") })
        }

        val cacheFile = dir.resolve("catalog-v2.json").toFile()
        assertTrue(cacheFile.isFile)
        assertTrue(requests.none { "/games/" in it.first })

        // Reabertura dentro das 24 h usa o cache sem bater na rede.
        val countBeforeReopen = requests.size
        AsyncTestHost(dir, catalogTransport = transport, catalogNowSeconds = { now + 3_600L }).use { host ->
            host.send("""{"type":"catalog.snapshot","requestId":"r-cached"}""")
            val snap = host.awaitMessage { it.str("requestId") == "r-cached" }
            assertEquals(2, snap["games"]!!.jsonArray.size)
        }
        assertEquals(countBeforeReopen, requests.size)

        // Após 24 h renova usando o ETag do cache completo.
        val refreshTransport = RemoteCatalogTransport { url, etag ->
            requests += url to etag
            RemoteCatalogTransport.Response(304, ByteArray(0), etag)
        }
        now += 25L * 3_600L
        AsyncTestHost(dir, catalogTransport = refreshTransport, catalogNowSeconds = { now }).use { host ->
            host.send("""{"type":"hello","requestId":"r-hello2"}""")
            host.awaitMessage { it.str("requestId") == "r-hello2" }
            val deadline = System.currentTimeMillis() + 3_000L
            while (requests.size == countBeforeReopen && System.currentTimeMillis() < deadline) Thread.sleep(20)
        }
        assertTrue(requests.size > countBeforeReopen)
        assertEquals("\"e-full\"", requests.last().second)
    }

    @Test fun `catalog snapshot returns all games in v1 format and always includes games array even when missing or timed out`() = withTempDir { dir ->
        val manyGames = (1..120).map { i ->
            gameJson("game-$i", "Game $i", confirmedRegions = if (i == 1) listOf("us-east-1") else listOf("sa-east-1"))
        }
        val transport = RemoteCatalogTransport { url, _ ->
            when {
                "cursor=c1" in url -> okCatalog(catalogPageJson(manyGames.subList(50, 100), cursor = "c2"))
                "cursor=c2" in url -> okCatalog(catalogPageJson(manyGames.subList(100, 120), cursor = null))
                else -> okCatalog(catalogPageJson(manyGames.subList(0, 50), cursor = "c1"))
            }
        }
        AsyncTestHost(dir, catalogTransport = transport).use { host ->
            host.send("""{"type":"catalog.snapshot","requestId":"r-all"}""")
            val snap = host.awaitMessage { it.str("requestId") == "r-all" }
            val games = snap["games"]!!.jsonArray
            assertEquals(120, games.size)
            val first = games.first().jsonObject
            assertEquals("game-1", first.str("id"))
            assertEquals("Game 1", first.str("name"))
            // game-1 tem região oficial na Virgínia, mas o teste de hoje mede a referência: a tela diz a medida.
            assertEquals("sa-east-1", first.str("regionId"))
            assertEquals("São Paulo", first.str("regionLabel"))
        }

        // Sem cache e com falha de rede, responde games: [].
        withTempDir { emptyDir ->
            AsyncTestHost(emptyDir).use { host ->
                host.send("""{"type":"catalog.snapshot","requestId":"r-empty"}""")
                val snap = host.awaitMessage { it.str("requestId") == "r-empty" }
                val games = snap["games"] as? JsonArray
                assertNotNull(games)
                assertEquals(0, games.size)
            }
        }

        // Sem cache e com servidor travado, respeita o limite de tempo e responde games: [].
        withTempDir { slowDir ->
            val release = CountDownLatch(1)
            val slowTransport = RemoteCatalogTransport { _, _ ->
                release.await(5, TimeUnit.SECONDS)
                okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2"))))
            }
            AsyncTestHost(slowDir, catalogTransport = slowTransport, catalogFirstLoadTimeoutMs = 150L).use { host ->
                host.send("""{"type":"catalog.snapshot","requestId":"r-timeout"}""")
                val snap = host.awaitMessage(timeoutMs = 2_000L) { it.str("requestId") == "r-timeout" }
                assertEquals(0, snap["games"]!!.jsonArray.size)
                release.countDown()
            }
        }
    }

    @Test fun `start uses remote catalog for general check and platform fallback and fails with CATALOG_UNAVAILABLE without catalog`() = withTempDir { dir ->
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(
                catalogPageJson(
                    listOf(
                        gameJson("clash-royale", "Clash Royale", platforms = listOf("iOS", "Android"), profiles = listOf("MOBILE_REALTIME")),
                        gameJson("cs2", "Counter-Strike 2", platforms = listOf("PC (Microsoft Windows)"), profiles = listOf("BATTLE_ROYALE_COMPETITIVE")),
                    )
                )
            )
        }
        AsyncTestHost(dir, catalogTransport = transport, orchestrator = passingOrchestrator()).use { host ->
            // Teste geral (sem gameId)
            host.send("""{"type":"start","requestId":"r-gen","sessionId":"s-gen"}""")
            assertEquals("started", host.awaitMessage { it.str("type") == "started" && it.str("sessionId") == "s-gen" }.str("type"))
            val generalResult = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-gen" }
            assertEquals("completed", generalResult.str("status"))
            assertEquals("ready", generalResult.str("verdict"))
            assertEquals("sa-east-1", generalResult.str("regionId"))
            assertEquals("BATTLE_ROYALE_COMPETITIVE", generalResult.str("profileId"))

            // Jogo sem plataforma pc cai para a primeira plataforma do jogo (mobile)
            host.send("""{"type":"start","requestId":"r-cr","sessionId":"s-cr","gameId":"clash-royale"}""")
            val mobileResult = host.awaitMessage { it.str("type") == "result" && it.str("sessionId") == "s-cr" }
            assertEquals("completed", mobileResult.str("status"))
            assertEquals("MOBILE_REALTIME", mobileResult.str("profileId"))

            // Jogo inexistente no catálogo retorna UNSUPPORTED_GAME
            host.send("""{"type":"start","requestId":"r-bad","sessionId":"s-bad","gameId":"inexistente"}""")
            val badError = host.awaitMessage { it.str("type") == "error" && it.str("sessionId") == "s-bad" }
            assertEquals("UNSUPPORTED_GAME", badError.str("code"))
        }

        // Sem catálogo, start retorna CATALOG_UNAVAILABLE mesmo para teste geral.
        withTempDir { offlineDir ->
            AsyncTestHost(offlineDir, orchestrator = passingOrchestrator()).use { host ->
                host.send("""{"type":"start","requestId":"r-off","sessionId":"s-off"}""")
                val error = host.awaitMessage { it.str("type") == "error" && it.str("sessionId") == "s-off" }
                assertEquals("CATALOG_UNAVAILABLE", error.str("code"))
                assertTrue(error.str("message")!!.isNotBlank())
                assertTrue(host.received.none { it.str("type") == "started" || it.str("type") == "result" })
            }
        }
    }

    @Test fun `catalog artwork resolve caches IGDB urls locally and respects artworkDownloadEnabled`() = withTempDir { dir ->
        val coverUrl = "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/co1234.jpg"
        val wideUrl = "https://images.igdb.com/igdb/image/upload/t_1080p/sc5678.png"
        val transport = RemoteCatalogTransport { _, _ ->
            okCatalog(catalogPageJson(listOf(gameJson("cs2", "Counter-Strike 2", coverUrl = coverUrl, wideUrl = wideUrl))))
        }
        val fetchCalls = AtomicInteger(0)
        val fetcher = ArtworkFetcher {
            fetchCalls.incrementAndGet()
            FetchResult.Bytes(fakeJpeg())
        }

        AsyncTestHost(dir, catalogTransport = transport, catalogArtworkFetcher = fetcher).use { host ->
            // Desliga download antes de resolver: não pode chamar a rede.
            host.send("""{"type":"settings.set","requestId":"s1","settings":{"artworkDownloadEnabled":false}}""")
            host.awaitMessage { it.str("requestId") == "s1" }

            host.send("""{"type":"catalog.artwork.resolve","requestId":"a1","ids":["cs2"]}""")
            assertEquals("catalog.artwork.resolving", host.awaitMessage { it.str("requestId") == "a1" }.str("type"))
            val resolvedOff = host.awaitMessage { it.str("requestId") == "a1" && it.str("type") == "catalog.artwork.resolved" }
            assertEquals(1, resolvedOff["count"]!!.int())
            assertEquals(0, resolvedOff["available"]!!.int())
            assertEquals(0, fetchCalls.get())

            // Liga download: baixa e grava no diretório do host.
            host.send("""{"type":"settings.set","requestId":"s2","settings":{"artworkDownloadEnabled":true}}""")
            host.awaitMessage { it.str("requestId") == "s2" }

            host.send("""{"type":"catalog.artwork.resolve","requestId":"a2","ids":["cs2"]}""")
            val art = host.awaitMessage { it.str("requestId") == "a2" && it.str("type") == "catalog.artwork" }
            val coverPath = assertNotNull(art.str("coverPath"))
            val widePath = assertNotNull(art.str("widePath"))
            assertTrue(File(coverPath).isFile)
            assertTrue(File(widePath).isFile)
            assertTrue(Path.of(coverPath).startsWith(dir))
            val resolvedOn = host.awaitMessage { it.str("requestId") == "a2" && it.str("type") == "catalog.artwork.resolved" }
            assertEquals(1, resolvedOn["available"]!!.int())
            assertEquals(2, fetchCalls.get())

            // Desliga de novo: continua servindo o cache local sem rede.
            host.send("""{"type":"settings.set","requestId":"s3","settings":{"artworkDownloadEnabled":false}}""")
            host.awaitMessage { it.str("requestId") == "s3" }

            host.send("""{"type":"catalog.artwork.resolve","requestId":"a3","ids":["cs2"]}""")
            val artFromCache = host.awaitMessage { it.str("requestId") == "a3" && it.str("type") == "catalog.artwork" }
            assertEquals(coverPath, artFromCache.str("coverPath"))
            assertEquals(2, fetchCalls.get())

            // Validação de entrada e jogo desconhecido.
            host.send("""{"type":"catalog.artwork.resolve","requestId":"a4","ids":[]}""")
            assertEquals("INVALID_ARTWORK_REQUEST", host.awaitMessage { it.str("requestId") == "a4" }.str("code"))
            host.send("""{"type":"catalog.artwork.resolve","requestId":"a5","ids":["nao-existe"]}""")
            assertEquals("GAME_NOT_FOUND", host.awaitMessage { it.str("requestId") == "a5" }.str("code"))
        }
    }

    @Test fun `installed library reclassifies by normalized name and emits library snapshot when catalog arrives`() = withTempDir { dir ->
        val catalogGate = CountDownLatch(1)
        val transport = RemoteCatalogTransport { _, _ ->
            catalogGate.await(5, TimeUnit.SECONDS)
            okCatalog(catalogPageJson(listOf(gameJson("rocket-league", "Rocket League"))))
        }
        val scanner = object : LibraryScanner {
            override val name = "fake-steam"
            override val platform = GamePlatform.STEAM
            override fun scan(): ScanResult = ScanResult.Found(
                listOf(
                    PcGame("steam_252950", "Rocket League®", GamePlatform.STEAM),
                    PcGame("steam_949230", "Cities: Skylines II", GamePlatform.STEAM),
                )
            )
        }

        AsyncTestHost(dir, catalogTransport = transport, libraryScanners = listOf(scanner)).use { host ->
            host.send("""{"type":"library.rescan","requestId":"lib1"}""")
            val before = host.awaitMessage {
                it.str("type") == "library.snapshot" &&
                    it["snapshot"]?.jsonObject?.get("hasScanned")?.let { flag -> (flag as? JsonPrimitive)?.booleanOrNull } == true
            }
            val gamesBefore = before["snapshot"]!!.jsonObject["games"]!!.jsonArray
            val rocketBefore = gamesBefore.first { it.jsonObject.str("id") == "steam_252950" }.jsonObject
            assertEquals("generalConnectionOnly", rocketBefore.str("networkKind"))

            // Quando o catálogo chega, reclassifica pelo nome normalizado e emite novo library.snapshot.
            catalogGate.countDown()
            val pushed = host.awaitMessage {
                it.str("type") == "library.snapshot" &&
                    it.str("requestId") == null &&
                    it["snapshot"]?.jsonObject?.get("games")?.jsonArray?.any { g ->
                        g.jsonObject.str("id") == "steam_252950" && g.jsonObject.str("networkKind") == "lagcheckSupported"
                    } == true
            }
            val gamesAfter = pushed["snapshot"]!!.jsonObject["games"]!!.jsonArray
            val rocketAfter = gamesAfter.first { it.jsonObject.str("id") == "steam_252950" }.jsonObject
            assertEquals("rocket-league", rocketAfter.str("diagnosticGameId"))
            // Sem prova da loja e fora do catálogo: nunca vira solo por tabela fixa.
            val citiesAfter = gamesAfter.first { it.jsonObject.str("id") == "steam_949230" }.jsonObject
            assertEquals("generalConnectionOnly", citiesAfter.str("networkKind"))
        }
    }

    private fun JsonObject.str(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
    private fun kotlinx.serialization.json.JsonElement.int(): Int? = (this as? JsonPrimitive)?.intOrNull
}
