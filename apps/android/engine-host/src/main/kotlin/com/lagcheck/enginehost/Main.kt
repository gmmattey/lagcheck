package com.lagcheck.enginehost

import com.lagcheck.catalog.HttpUrlConnectionRemoteCatalogTransport
import com.lagcheck.catalog.RemoteCatalogClient
import com.lagcheck.catalog.RemoteCatalogTransport
import com.lagcheck.desktop.LocalData
import com.lagcheck.desktop.analytics.Ga4Client
import com.lagcheck.desktop.analytics.Ga4Config
import com.lagcheck.desktop.analytics.Ga4Transport
import com.lagcheck.desktop.analytics.InstallationId
import com.lagcheck.desktop.library.artwork.ArtworkFetcher
import com.lagcheck.desktop.library.artwork.HttpArtworkFetcher
import com.lagcheck.desktop.library.info.HttpInfoFetcher
import com.lagcheck.desktop.library.info.InfoFetcher
import com.lagcheck.desktop.library.scanner.LibraryScanner
import com.lagcheck.desktop.location.IpLocationClient
import com.lagcheck.desktop.location.IpLocationTransport
import com.lagcheck.desktop.update.UpdateSourceConfig
import com.lagcheck.network.diagnostics.DiagnosticsProber
import com.lagcheck.network.transport.UdpProbeTransport
import com.lagcheck.network.worker.HttpLoadTransport
import com.lagcheck.session.CheckOrchestrator
import com.lagcheck.session.DiagnosticsInternetCoordinator
import com.lagcheck.session.LocalDiagnostics
import com.lagcheck.session.QuickCheckOrchestrator
import com.lagcheck.session.RegionalPreReadCoordinator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Fronteira local entre WinUI e o motor Kotlin. Não abre porta nem pipe de rede:
 * cada mensagem UTF-8 chega por stdin e cada resposta ocupa uma única linha em stdout.
 */
private const val PROTOCOL_V1 = "lagcheck-engine-v1"
private const val PROTOCOL_V2 = "lagcheck-engine-v2"

internal enum class TerminalKind { COMPLETED, INCONCLUSIVE }
internal fun terminalKind(abortReason: String?): TerminalKind =
    if (abortReason == null) TerminalKind.COMPLETED else TerminalKind.INCONCLUSIVE

fun main() = EngineHost().run()

// Windows pode iniciar a JVM sob uma codepage legada; o contrato NDJSON é sempre UTF-8.
private val protocolInput = BufferedReader(InputStreamReader(System.`in`, StandardCharsets.UTF_8))
private val protocolOutput = BufferedWriter(OutputStreamWriter(System.out, StandardCharsets.UTF_8))
private fun readProtocolLine(): String? = protocolInput.readLine()
private fun writeProtocolLine(line: String) {
    protocolOutput.write(line)
    protocolOutput.newLine()
    protocolOutput.flush()
}

internal class EngineHost(
    private val input: () -> String? = ::readProtocolLine,
    private val output: (String) -> Unit = ::writeProtocolLine,
    private val dataDir: Path = LocalData.directory,
    historyDir: Path = defaultHistoryDir(),
    catalogTransport: RemoteCatalogTransport = HttpUrlConnectionRemoteCatalogTransport(),
    catalogBaseUrl: String = RemoteCatalogClient.DEFAULT_URL,
    catalogNowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
    catalogFirstLoadTimeoutMs: Long = 15_000L,
    catalogArtworkFetcher: ArtworkFetcher = HttpArtworkFetcher(allowedHosts = setOf(CatalogArtworkCache.IGDB_HOST)),
    libraryArtworkFetcher: ArtworkFetcher = HttpArtworkFetcher(),
    libraryInfoFetcher: InfoFetcher = HttpInfoFetcher(),
    libraryScanners: List<LibraryScanner>? = null,
    orchestrator: CheckOrchestrator = CheckOrchestrator(UdpProbeTransport(), HttpLoadTransport(), LocalDiagnostics()),
    locationTransport: IpLocationTransport? = null,
    updateSource: UpdateSourceConfig = UpdateSourceConfig.current(),
    ga4Config: Ga4Config = Ga4Config.load(),
    ga4Transport: Ga4Transport? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    preReadCoordinator: RegionalPreReadCoordinator = RegionalPreReadCoordinator(),
    quickOrchestrator: QuickCheckOrchestrator = QuickCheckOrchestrator(UdpProbeTransport(), LocalDiagnostics()),
    clockMillis: () -> Long = System::currentTimeMillis,
    diagnosticsProber: DiagnosticsProber = DiagnosticsProber(),
    diagnosticsInternetCoordinator: DiagnosticsInternetCoordinator = DiagnosticsInternetCoordinator(
        prober = diagnosticsProber,
        preReadCoordinator = preReadCoordinator,
    ),
    diagnosticsGateway: DiagnosticsGateway? = null,
    onBeforePersistHistory: () -> Unit = {},
    onBeforePersistDiagnosticsHistory: () -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val outputLock = Any()
    private val shuttingDown = AtomicBoolean(false)
    private val protocolVersion = AtomicReference(ProtocolVersion.V1)
    private val settings = SettingsBridge(dataDir, updateSource)
    private val catalog = CatalogBridge(
        cacheFile = dataDir.resolve("catalog-v2.json").toFile(),
        baseUrl = catalogBaseUrl,
        transport = catalogTransport,
        nowSeconds = catalogNowSeconds,
        firstLoadTimeoutMs = catalogFirstLoadTimeoutMs,
        ioDispatcher = ioDispatcher,
        scope = scope,
        onCatalogChanged = ::onCatalogChanged,
    )
    private val catalogArtwork = CatalogArtworkCache(
        cacheDir = dataDir.resolve("catalog-artwork-cache"),
        scope = scope,
        fetcher = catalogArtworkFetcher,
        remoteEnabled = settings::artworkDownloadEnabled,
        ioDispatcher = ioDispatcher,
    )
    private val library = LibraryBridge(
        dataDir = dataDir,
        catalog = catalog,
        catalogArtwork = catalogArtwork,
        artworkEnabled = settings::artworkDownloadEnabled,
        artworkFetcher = libraryArtworkFetcher,
        infoFetcher = libraryInfoFetcher,
        scannersOverride = libraryScanners,
        ioDispatcher = ioDispatcher,
        manualRegionId = settings::manualRegionId,
        rememberedRegion = settings::rememberedRegion,
        languageProvider = settings::language,
    )
    private val analyticsIdFile = dataDir.resolve("analytics-client-id")
    private val ga4Client = if (ga4Transport != null) {
        Ga4Client(config = ga4Config, transport = ga4Transport) { InstallationId.current(analyticsIdFile) }
    } else {
        Ga4Client(config = ga4Config) { InstallationId.current(analyticsIdFile) }
    }
    private val analytics = AnalyticsBridge(
        analyticsIdFile = analyticsIdFile,
        analytics = ga4Client,
        settings = settings,
        catalog = catalog,
        scope = scope,
        ioDispatcher = ioDispatcher,
    )
    private val location = LocationBridge(
        settings = settings,
        client = if (locationTransport != null) {
            IpLocationClient(transport = locationTransport, legacyCacheFile = dataDir.resolve("approx-location.properties"))
        } else {
            IpLocationClient(legacyCacheFile = dataDir.resolve("approx-location.properties"))
        },
        ioDispatcher = ioDispatcher,
    )
    private val regionBridge = RegionBridge(
        catalog = catalog,
        settings = settings,
        location = location,
        preReadCoordinator = preReadCoordinator,
    )
    private val historyStore = HistoryV2Store(
        historyDir = historyDir,
        clockMillis = clockMillis,
        defaultLanguage = settings::readinessLanguage,
        onBeforePersist = onBeforePersistHistory,
    )
    private val historyBridge = HistoryBridge(
        store = historyStore,
        settings = settings,
        clockMillis = clockMillis,
    )
    private val quickAccess = QuickAccessBridge(
        catalog = catalog,
        catalogArtwork = catalogArtwork,
        settings = settings,
        history = historyStore,
    )
    private val duel = DuelBridge(
        catalog = catalog,
        history = historyStore,
        settings = settings,
        clockMillis = clockMillis,
    )
    private val sessionCoordinator = ActiveSessionCoordinator()
    private val sessions = DiagnosticSessionRunner(
        catalog = catalog,
        regionBridge = regionBridge,
        preReadCoordinator = preReadCoordinator,
        settings = settings,
        orchestrator = orchestrator,
        quickOrchestrator = quickOrchestrator,
        analytics = analytics,
        historyV2 = historyStore,
        scope = scope,
        clockMillis = clockMillis,
        emit = ::emit,
        sessionCoordinator = sessionCoordinator,
    )
    private val diagnosticsStore = DiagnosticsStore(
        dataDir = dataDir,
        clockMillis = clockMillis,
        onBeforePersistHistory = onBeforePersistDiagnosticsHistory,
    )
    private val diagnostics = DiagnosticsBridge(
        gateway = diagnosticsGateway ?: RealDiagnosticsGateway(diagnosticsProber, diagnosticsInternetCoordinator),
        store = diagnosticsStore,
        catalog = catalog,
        settings = settings,
        sessionCoordinator = sessionCoordinator,
        scope = scope,
        emit = ::emit,
    )

    init {
        // Mantém a política existente: só consulta no ciclo de abertura quando a pessoa habilitou automático.
        if (settings.automaticUpdates()) scope.launch(ioDispatcher) { settings.checkUpdate(force = false) }
        catalog.startBackgroundRefresh()
    }

    fun run() {
        try {
            while (true) {
                val line = input() ?: break
                handle(line)
            }
        } finally {
            synchronized(outputLock) {
                shuttingDown.set(true)
            }
            val activeJob = sessionCoordinator.cancelAll()
            library.close()
            scope.cancel()
            if (activeJob != null) {
                runBlocking {
                    withTimeoutOrNull(500L) { activeJob.join() }
                }
            }
        }
    }

    private fun handle(line: String) {
        val command = try {
            HostJson.parse(line)
        } catch (_: Exception) {
            emitError(code = ErrorCodes.INVALID_JSON, message = "Mensagem NDJSON inválida")
            return
        }
        val requestId = command.string("requestId")
        val type = command.string("type")
        val version = protocolVersion.get()

        try {
            if (version == ProtocolVersion.V2) {
                if (command.containsKey("requestId") && !command.isExplicitNull("requestId")) {
                    val strictReq = command.strictString("requestId")
                    if (!strictReq.isValidId()) {
                        emitError(code = ErrorCodes.INVALID_REQUEST, message = "requestId inválido")
                        return
                    }
                }
                if (type.isNullOrBlank()) {
                    emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "type é obrigatório")
                    return
                }
            }

            when (type) {
                "hello" -> handleHello(command, requestId)
                "start" -> sessions.start(command, requestId, version)
                "cancel" -> sessions.cancel(command, requestId, version)
                "library.snapshot" -> emitLibrarySnapshot(requestId, version)
                "library.rescan" -> libraryRescan(requestId, version)
                "library.favorite" -> libraryFavorite(command, requestId, version)
                "library.select" -> librarySelect(command, requestId, version)
                "library.launch" -> libraryLaunch(command, requestId, version)
                "library.artwork.refresh" -> libraryArtworkRefresh(command, requestId, version)
                "library.artwork.resolve" -> libraryArtworkResolve(command, requestId)
                "catalog.snapshot" -> catalogSnapshot(command, requestId, version)
                "catalog.refresh" -> if (version == ProtocolVersion.V2) catalogRefresh(command, requestId) else unknownCommand(requestId)
                "catalog.search" -> if (version == ProtocolVersion.V2) catalogSearch(command, requestId) else unknownCommand(requestId)
                "catalog.artwork.resolve" -> catalogArtworkResolve(command, requestId)
                "region.decide" -> if (version == ProtocolVersion.V2) regionDecide(command, requestId) else unknownCommand(requestId)
                "region.remember" -> if (version == ProtocolVersion.V2) regionRemember(command, requestId) else unknownCommand(requestId)
                "quick_access.list" -> if (version == ProtocolVersion.V2) scope.launch { emit(quickAccess.list(requestId)) } else unknownCommand(requestId)
                "quick_access.add" -> if (version == ProtocolVersion.V2) scope.launch { emit(quickAccess.add(command, requestId)) } else unknownCommand(requestId)
                "quick_access.remove" -> if (version == ProtocolVersion.V2) emit(quickAccess.remove(command, requestId)) else unknownCommand(requestId)
                "quick_access.replace" -> if (version == ProtocolVersion.V2) scope.launch { emit(quickAccess.replace(command, requestId)) } else unknownCommand(requestId)
                "history.snapshot" -> if (version == ProtocolVersion.V1) sessions.emitV1History(requestId) else emit(historyBridge.snapshot(requestId))
                "history.stability" -> if (version == ProtocolVersion.V1) sessions.emitHistoryStability(command, requestId) else emit(historyBridge.stability(command, requestId))
                "history.compare" -> if (version == ProtocolVersion.V2) emit(historyBridge.compare(command, requestId)) else unknownCommand(requestId)
                "history.clear" -> if (version == ProtocolVersion.V2) {
                    sessions.clearLastTested()
                    emit(historyBridge.clear(requestId))
                } else unknownCommand(requestId)
                "duel.create" -> if (version == ProtocolVersion.V2) scope.launch { emit(duel.create(command, requestId)) } else unknownCommand(requestId)
                "duel.parse" -> if (version == ProtocolVersion.V2) scope.launch { emit(duel.parse(command, requestId)) } else unknownCommand(requestId)
                "duel.resolve" -> if (version == ProtocolVersion.V2) scope.launch { emit(duel.resolve(command, requestId)) } else unknownCommand(requestId)
                "qr.encode" -> handleQrEncode(command, requestId)
                "diagnostics.server.start" -> if (version == ProtocolVersion.V2) diagnostics.serverStart(command, requestId) else unknownCommand(requestId)
                "diagnostics.local.start" -> if (version == ProtocolVersion.V2) diagnostics.localStart(command, requestId) else unknownCommand(requestId)
                "diagnostics.internet.start" -> if (version == ProtocolVersion.V2) diagnostics.internetStart(command, requestId) else unknownCommand(requestId)
                "diagnostics.cancel" -> if (version == ProtocolVersion.V2) diagnostics.cancel(command, requestId) else unknownCommand(requestId)
                "diagnostics.targets.list" -> if (version == ProtocolVersion.V2) emit(diagnostics.targetsList(requestId)) else unknownCommand(requestId)
                "diagnostics.targets.save" -> if (version == ProtocolVersion.V2) emit(diagnostics.targetsSave(command, requestId)) else unknownCommand(requestId)
                "diagnostics.targets.remove" -> if (version == ProtocolVersion.V2) emit(diagnostics.targetsRemove(command, requestId)) else unknownCommand(requestId)
                "diagnostics.history.list" -> if (version == ProtocolVersion.V2) emit(diagnostics.historyList(requestId)) else unknownCommand(requestId)
                "diagnostics.history.clear" -> if (version == ProtocolVersion.V2) emit(diagnostics.historyClear(requestId)) else unknownCommand(requestId)
                "settings.get" -> emitSettings(requestId, version)
                "settings.set" -> setSettings(command, requestId, version)
                "location.get" -> emitLocation(requestId, refresh = false, version = version)
                "location.refresh" -> emitLocation(requestId, refresh = true, version = version)
                "update.status" -> emitUpdate(requestId)
                "update.check" -> checkUpdate(requestId)
                "analytics.renew_id" -> emit(analytics.renewId(requestId))
                "analytics.track" -> if (version == ProtocolVersion.V2) analyticsTrack(command, requestId) else unknownCommand(requestId)
                else -> unknownCommand(requestId)
            }
        } catch (e: Exception) {
            System.err.println("engine-host: ${e.javaClass.simpleName}")
            emitError(requestId, code = ErrorCodes.ENGINE_FAILURE, message = "Falha interna ao processar comando")
        }
    }

    private fun handleHello(command: JsonObject, requestId: String?) {
        if (command.containsKey("clientVersion") && !command.isExplicitNull("clientVersion")) {
            val clientVersion = command.strictString("clientVersion")?.trim()?.takeIf { it.isNotEmpty() }
            if (clientVersion == null) {
                emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "clientVersion inválido")
                return
            }
            if (command.containsKey("requestId") && !command.isExplicitNull("requestId")) {
                val strictReq = command.strictString("requestId")
                if (!strictReq.isValidId()) {
                    emitError(code = ErrorCodes.INVALID_REQUEST, message = "requestId inválido")
                    return
                }
            }
            protocolVersion.set(ProtocolVersion.V2)
            emit(HostJson.message("hello", requestId) {
                put("protocol", PROTOCOL_V2)
                put("engine", "kotlin-jvm")
                put("capabilities", buildJsonArray {
                    add(JsonPrimitive("catalog-v2"))
                    add(JsonPrimitive("quick-check"))
                    add(JsonPrimitive("xray-cable"))
                    add(JsonPrimitive("history-v2"))
                    add(JsonPrimitive("duel"))
                })
            })
        } else {
            protocolVersion.set(ProtocolVersion.V1)
            emit(HostJson.message("hello", requestId) {
                put("protocol", PROTOCOL_V1)
                put("engine", "kotlin-jvm")
            })
        }
    }

    private fun unknownCommand(requestId: String?) {
        emitError(requestId, code = ErrorCodes.UNKNOWN_COMMAND, message = "Comando não suportado")
    }

    private fun onCatalogChanged() {
        library.reclassify()
        emitLibrarySnapshot(null, protocolVersion.get())
    }

    private fun libraryRescan(requestId: String?, version: ProtocolVersion) {
        val job = library.rescan()
        emitLibrarySnapshot(requestId, version)
        job.invokeOnCompletion { emitLibrarySnapshot(null, protocolVersion.get()) }
    }

    private fun libraryFavorite(command: JsonObject, requestId: String?, version: ProtocolVersion) {
        val id = command.string("id")
        val favorite = command.boolean("favorite")
        val errCode = if (version == ProtocolVersion.V2) ErrorCodes.INVALID_REQUEST else ErrorCodes.INVALID_LIBRARY_COMMAND
        if (id.isNullOrBlank() || favorite == null) {
            emitError(requestId, code = errCode, message = "id e favorite são obrigatórios")
            return
        }
        when (library.setFavorite(id, favorite)) {
            LibraryAction.NotFound -> emitError(requestId, code = ErrorCodes.GAME_NOT_FOUND, message = "Jogo não encontrado")
            LibraryAction.Done -> emitLibrarySnapshot(requestId, version)
        }
    }

    private fun librarySelect(command: JsonObject, requestId: String?, version: ProtocolVersion) {
        val errCode = if (version == ProtocolVersion.V2) ErrorCodes.INVALID_REQUEST else ErrorCodes.INVALID_LIBRARY_COMMAND
        val id = command.string("id") ?: return emitError(requestId, code = errCode, message = "id é obrigatório")
        when (library.select(id)) {
            LibraryAction.NotFound -> emitError(requestId, code = ErrorCodes.GAME_NOT_FOUND, message = "Jogo não encontrado")
            LibraryAction.Done -> emitLibrarySnapshot(requestId, version)
        }
    }

    private fun libraryLaunch(command: JsonObject, requestId: String?, version: ProtocolVersion) {
        val errCode = if (version == ProtocolVersion.V2) ErrorCodes.INVALID_REQUEST else ErrorCodes.INVALID_LIBRARY_COMMAND
        val id = command.string("id") ?: return emitError(requestId, code = errCode, message = "id é obrigatório")
        when (val result = library.launch(id)) {
            is LaunchAction.NotFound -> emitError(requestId, code = ErrorCodes.GAME_NOT_FOUND, message = "Jogo não encontrado")
            is LaunchAction.Done -> {
                emit(HostJson.message("library.launch", requestId) {
                    put("started", result.started)
                    put("message", result.message)
                    put("snapshot", library.snapshot(version, settings.language()))
                })
            }
        }
    }

    private fun libraryArtworkRefresh(command: JsonObject, requestId: String?, version: ProtocolVersion) {
        val errCode = if (version == ProtocolVersion.V2) ErrorCodes.INVALID_REQUEST else ErrorCodes.INVALID_LIBRARY_COMMAND
        val id = command.string("id") ?: return emitError(requestId, code = errCode, message = "id é obrigatório")
        if (!library.hasGame(id)) return emitError(requestId, code = ErrorCodes.GAME_NOT_FOUND, message = "Jogo não encontrado")
        emit(HostJson.message("library.artwork.refreshing", requestId) { put("id", id) })
        scope.launch {
            when (val result = library.refreshArtwork(id)) {
                ArtworkAction.NotFound -> emitError(requestId, code = ErrorCodes.GAME_NOT_FOUND, message = "Jogo não encontrado")
                is ArtworkAction.Done -> emitLibraryArtwork(requestId, id, result)
            }
        }
    }

    /** Resolve apenas capas visíveis: nunca varre nem baixa a biblioteca inteira na abertura. */
    private fun libraryArtworkResolve(command: JsonObject, requestId: String?) {
        val ids = (command["ids"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .distinct()
        if (ids.isEmpty() || ids.size > 8) {
            emitError(requestId, code = ErrorCodes.INVALID_ARTWORK_REQUEST, message = "ids deve ter entre 1 e 8 jogos visíveis")
            return
        }
        val known = ids.filter(library::hasGame)
        if (known.isEmpty()) {
            emitError(requestId, code = ErrorCodes.GAME_NOT_FOUND, message = "Nenhum jogo solicitado foi encontrado")
            return
        }
        emit(HostJson.message("library.artwork.resolving", requestId) { put("count", known.size) })
        scope.launch {
            var processed = 0
            var available = 0
            try {
                known.forEach { id ->
                    val result = runCatching { library.resolveArtwork(id) }.getOrElse { ArtworkAction.NotFound }
                    processed++
                    if (result is ArtworkAction.Done) {
                        if (result.coverPath != null || result.heroPath != null || result.logoPath != null) available++
                        emitLibraryArtwork(requestId, id, result)
                    }
                }
            } finally {
                // Terminal correlacionado mesmo sem arte, falha pontual ou fallback neutro.
                emit(HostJson.message("library.artwork.resolved", requestId) {
                    put("count", processed)
                    put("available", available)
                })
            }
        }
    }

    private fun catalogSnapshot(command: JsonObject, requestId: String?, version: ProtocolVersion) {
        if (version == ProtocolVersion.V1) {
            val current = catalog.current()
            if (current != null) {
                emitCatalogSnapshotV1(requestId, current)
                return
            }
            scope.launch {
                val loaded = catalog.currentOrAwait()
                emitCatalogSnapshotV1(requestId, loaded)
            }
            return
        }

        val offset = if (command.containsKey("offset") && !command.isExplicitNull("offset")) {
            command.strictInt("offset")?.takeIf { it >= 0 }
                ?: return emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "offset inválido")
        } else 0
        val limit = if (command.containsKey("limit") && !command.isExplicitNull("limit")) {
            command.strictInt("limit")?.takeIf { it >= 1 }?.coerceAtMost(600)
                ?: return emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "limit inválido")
        } else 100

        val current = catalog.current()
        if (current != null) {
            emit(catalog.snapshotV2Json(requestId, offset, limit, settings.language(), catalogArtwork))
            return
        }
        scope.launch {
            catalog.currentOrAwait()
            emit(catalog.snapshotV2Json(requestId, offset, limit, settings.language(), catalogArtwork))
        }
    }

    private fun catalogRefresh(command: JsonObject, requestId: String?) {
        val force = if (command.containsKey("force") && !command.isExplicitNull("force")) {
            command.strictBoolean("force")
                ?: return emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "force deve ser booleano")
        } else false

        scope.launch {
            when (val outcome = catalog.refreshNow(force)) {
                is CatalogBridge.RefreshOutcome.Fresh,
                is CatalogBridge.RefreshOutcome.Updated ->
                    emit(catalog.snapshotV2Json(requestId, offset = 0, limit = 100, language = settings.language(), artworkCache = catalogArtwork))
                is CatalogBridge.RefreshOutcome.Failed -> {
                    if (outcome.existing != null) {
                        emit(
                            catalog.snapshotV2Json(
                                requestId = requestId,
                                offset = 0,
                                limit = 100,
                                language = settings.language(),
                                artworkCache = catalogArtwork,
                                forceStale = true,
                            )
                        )
                    } else {
                        emitError(requestId, code = ErrorCodes.CATALOG_UNAVAILABLE, message = outcome.message)
                    }
                }
            }
        }
    }

    private fun catalogSearch(command: JsonObject, requestId: String?) {
        val query = command.strictString("query")
            ?: return emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "query é obrigatório")
        if (command.containsKey("platformKey") && !command.isExplicitNull("platformKey") && command.strictString("platformKey") == null) {
            return emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "platformKey inválido")
        }
        if (command.containsKey("onlyInstalled") && !command.isExplicitNull("onlyInstalled") && command.strictBoolean("onlyInstalled") == null) {
            return emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "onlyInstalled inválido")
        }
        val sort = if (command.containsKey("sort") && !command.isExplicitNull("sort")) {
            command.strictString("sort")?.takeIf { it in VALID_CATALOG_SORTS }
                ?: return emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "sort inválido")
        } else "az"
        val offset = if (command.containsKey("offset") && !command.isExplicitNull("offset")) {
            command.strictInt("offset")?.takeIf { it >= 0 }
                ?: return emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "offset inválido")
        } else 0
        val limit = if (command.containsKey("limit") && !command.isExplicitNull("limit")) {
            command.strictInt("limit")?.takeIf { it >= 1 }?.coerceAtMost(600)
                ?: return emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "limit inválido")
        } else 100

        val platformKey = command.strictString("platformKey")
        val onlyInstalled = command.strictBoolean("onlyInstalled") ?: false

        scope.launch {
            val outcome = catalog.searchV2(
                query = query,
                platformKey = platformKey,
                onlyInstalled = onlyInstalled,
                sort = sort,
                offset = offset,
                limit = limit,
                installedCatalogIds = library.installedCatalogIds(),
                lastTestedByGameId = sessions.lastTestedSnapshot(),
                artworkCache = catalogArtwork,
            )
            if (outcome == null) {
                emitError(requestId, code = ErrorCodes.CATALOG_UNAVAILABLE, message = "Catálogo indisponível no momento.")
            } else {
                emit(HostJson.message("catalog.search", requestId) {
                    put("total", outcome.total)
                    put("fromServer", outcome.fromServer)
                    put("games", buildJsonArray { outcome.games.forEach { add(it) } })
                })
            }
        }
    }

    private fun catalogArtworkResolve(command: JsonObject, requestId: String?) {
        val ids = (command["ids"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
            .distinct()
        if (ids.isEmpty() || ids.size > 12) {
            return emitError(requestId, code = ErrorCodes.INVALID_ARTWORK_REQUEST, message = "ids deve ter entre 1 e 12 jogos do catálogo")
        }
        scope.launch {
            val state = catalog.currentOrAwait()
            if (state == null) {
                emitError(requestId, code = ErrorCodes.CATALOG_UNAVAILABLE, message = "Catálogo indisponível no momento.")
                return@launch
            }
            val known = ids.mapNotNull { state.gamesById[it] }
            if (known.isEmpty()) {
                emitError(requestId, code = ErrorCodes.GAME_NOT_FOUND, message = "Nenhum jogo solicitado foi encontrado")
                return@launch
            }
            emit(HostJson.message("catalog.artwork.resolving", requestId) { put("count", known.size) })
            var processed = 0
            var available = 0
            try {
                known.forEach { game ->
                    val coverPath = catalogArtwork.resolveCover(game.id, game.coverUrl)
                    val widePath = catalogArtwork.resolveWide(game.id, game.wideUrl)
                    processed++
                    if (coverPath != null || widePath != null) {
                        available++
                        emit(HostJson.message("catalog.artwork", requestId) {
                            put("id", game.id)
                            coverPath?.let { put("coverPath", it) }
                            widePath?.let { put("widePath", it) }
                        })
                    }
                }
            } finally {
                emit(HostJson.message("catalog.artwork.resolved", requestId) {
                    put("count", processed)
                    put("available", available)
                })
            }
        }
    }

    private fun regionDecide(command: JsonObject, requestId: String?) {
        if (command.containsKey("gameId") && !command.isExplicitNull("gameId") && command.strictString("gameId") == null) {
            emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "gameId inválido")
            return
        }
        val rawGameId = command.strictString("gameId")
        scope.launch {
            emit(regionBridge.decide(requestId, rawGameId))
        }
    }

    private fun regionRemember(command: JsonObject, requestId: String?) {
        val gameId = command.strictString("gameId")
        val choiceId = command.strictString("choiceId")
        scope.launch {
            emit(regionBridge.remember(requestId, gameId, choiceId))
        }
    }

    private fun handleQrEncode(command: JsonObject, requestId: String?) {
        val raw = if (command.containsKey("content") && !command.isExplicitNull("content")) {
            command.strictString("content")
        } else {
            null
        }
        val content = raw?.trim()?.takeIf { it.isNotEmpty() && it.length <= QrCodeGenerator.MAX_CONTENT_LENGTH }
        if (content == null) {
            emitError(requestId, code = ErrorCodes.INVALID_REQUEST, message = "content inválido")
            return
        }
        val matrix = QrCodeGenerator.encode(content)
        emit(HostJson.message("qr.encode", requestId) {
            put("content", content)
            put("qr", QrCodeGenerator.toJson(matrix))
        })
    }

    private fun analyticsTrack(command: JsonObject, requestId: String?) {
        scope.launch {
            emit(analytics.track(command, requestId))
        }
    }

    private fun emitLibraryArtwork(requestId: String?, id: String, result: ArtworkAction.Done) =
        emit(HostJson.message("library.artwork", requestId) {
            put("id", id)
            result.coverPath?.let { put("coverArtworkPath", it) }
            result.heroPath?.let { put("heroArtworkPath", it) }
            result.logoPath?.let { put("logoArtworkPath", it) }
        })

    private fun emitLibrarySnapshot(requestId: String?, version: ProtocolVersion) =
        emit(HostJson.message("library.snapshot", requestId) {
            put("snapshot", library.snapshot(version, settings.language()))
        })

    private fun emitCatalogSnapshotV1(requestId: String?, state: CatalogBridge.CatalogState?) = emit(
        HostJson.message("catalog.snapshot", requestId) {
            put("games", buildJsonArray {
                state?.cache?.page?.games?.forEach { game ->
                    add(buildJsonObject {
                        put("id", game.id)
                        put("name", game.name)
                        catalog.representativeRegionId(game.id, state)?.let { regionId ->
                            put("regionId", regionId)
                            catalog.regionLabel(game.id, state = state)?.let { put("regionLabel", it) }
                        }
                    })
                }
            })
        }
    )

    private fun emitSettings(requestId: String?, version: ProtocolVersion) =
        emit(HostJson.message("settings", requestId) {
            put("settings", if (version == ProtocolVersion.V2) settings.snapshotV2() else settings.snapshotV1())
        })

    private fun setSettings(command: JsonObject, requestId: String?, version: ProtocolVersion) {
        val values = command["settings"] as? JsonObject
            ?: return emitError(requestId, code = ErrorCodes.INVALID_SETTINGS, message = "settings é obrigatório")
        if (version == ProtocolVersion.V2) {
            val error = settings.applyV2(values)
            if (error != null) {
                emitError(requestId, code = ErrorCodes.INVALID_SETTINGS, message = error)
                return
            }
        } else {
            settings.applyV1(values)
        }
        if (!settings.locationEnabled()) {
            location.clear()
        }
        emitSettings(requestId, version)
    }

    private fun emitLocation(requestId: String?, refresh: Boolean, version: ProtocolVersion) {
        scope.launch {
            val value = if (refresh) location.refresh() else location.cached()
            emit(location.responseJson(requestId, value, version))
        }
    }

    private fun emitUpdate(requestId: String?) =
        emit(HostJson.message("update.status", requestId) { put("update", settings.updateSnapshot()) })

    private fun checkUpdate(requestId: String?) {
        scope.launch(ioDispatcher) {
            settings.checkUpdate(force = true)
            emitUpdate(requestId)
        }
    }

    private fun emitError(requestId: String? = null, sessionId: String? = null, code: String, message: String) = emit(
        HostJson.message("error", requestId, sessionId) {
            put("code", code)
            put("message", message)
        }
    )

    private fun emit(message: JsonObject) = synchronized(outputLock) {
        if (!shuttingDown.get()) {
            output(HostJson.encode(message))
        }
    }

    companion object {
        private val VALID_CATALOG_SORTS = setOf("az", "za", "last_tested")
    }
}
