package com.lagcheck.android.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lagcheck.android.BuildConfig
import com.lagcheck.android.analytics.AnalyticsCollectionPreference
import com.lagcheck.android.analytics.CollectionGatedProductAnalyticsTracker
import com.lagcheck.android.analytics.FirebaseAnalyticsRuntime
import com.lagcheck.android.analytics.FirebaseProductAnalyticsTracker
import com.lagcheck.android.analytics.NoopProductAnalyticsTracker
import com.lagcheck.android.analytics.ProductAnalyticsEvent
import com.lagcheck.android.analytics.ProductAnalyticsTracker
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.data.HistoryRepository
import com.lagcheck.android.data.NetworkPathWatcher
import com.lagcheck.android.data.PreferencesRepository
import com.lagcheck.android.data.PrefsInstallationIdStore
import com.lagcheck.android.widget.WidgetSnapshotStore
import com.lagcheck.android.data.toAppLanguage
import com.lagcheck.catalog.CatalogPayload
import com.lagcheck.catalog.RemoteCatalogVerifier
import com.lagcheck.core.telemetry.radio.AndroidRadioTelemetryProvider
import com.lagcheck.domain.model.CatalogGame
import com.lagcheck.domain.model.FavoriteGames
import com.lagcheck.domain.model.GameReadinessEvaluation
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.HostDuelPayload
import com.lagcheck.domain.model.OfficialGameCatalog
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.presentation.ReadinessLanguage
import com.lagcheck.domain.presentation.ReadinessPresenter
import com.lagcheck.domain.rules.CheckReadingResult
import com.lagcheck.network.health.PlatformHealth
import com.lagcheck.network.health.PlatformHealthClient
import com.lagcheck.network.transport.UdpProbeTransport
import com.lagcheck.network.worker.HttpLoadTransport
import com.lagcheck.session.CheckEnvironment
import com.lagcheck.session.CheckMode
import com.lagcheck.session.CheckOrchestrator
import com.lagcheck.session.LocalDiagnostics
import com.lagcheck.session.LocalNetworkReport
import com.lagcheck.session.LocalNetworkReporter
import com.lagcheck.session.CheckPhase
import com.lagcheck.session.MeasurementPlanner
import com.lagcheck.session.PlanResult
import com.lagcheck.session.PlatformLabels
import com.lagcheck.session.QuickCheckOrchestrator
import com.lagcheck.session.QuickCheckStage
import com.lagcheck.session.TelemetryReporter
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Por que um check foi cancelado. A tela diz a verdade sobre o motivo em vez de sempre dizer "a conexão mudou". */
enum class CancelReason { NETWORK_CHANGED, BACKGROUND, POOR_QUALITY, UNAVAILABLE }

enum class RegionalFailureReason { CATALOG_UNAVAILABLE, NO_CANDIDATES, NO_VIABLE_ROUTE }

enum class WifiStageStatus { NOT_WIFI, MEASURING, COMPLETED }

fun CancelReason?.headline(): String = when (this) {
    null, CancelReason.NETWORK_CHANGED -> "A conexão mudou."
    CancelReason.BACKGROUND -> "O teste foi interrompido."
    CancelReason.POOR_QUALITY -> "Sem resposta suficiente na rota."
    CancelReason.UNAVAILABLE -> "Rota indisponível agora."
}

sealed class Screen {
    data object Home : Screen()
    data object GameSelection : Screen()
    data class ConnectionRequired(val game: CatalogGame) : Screen()
    data class RegionalSelection(
        val game: CatalogGame,
        val platform: String,
        val connectionType: String,
        val isConfirming: Boolean = true,
        val failureReason: RegionalFailureReason? = null,
        val mode: CheckMode = CheckMode.COMPLETE
    ) : Screen()
    data class RestBaselineSummary(
        val p50Ms: Double,
        val jitterMs: Double
    )

    data class Measurement(
        val game: CatalogGame,
        val platform: String,
        val connectionType: String,
        val progressRatio: Float = 0f,
        val currentPingMs: Double? = null,
        val isPhaseRest: Boolean = true,
        val isCancelled: Boolean = false,
        val showMobileDataConsent: Boolean = false,
        val cancelReason: CancelReason? = null,
        val destinationName: String = "",
        /** Região medida (id do catálogo); o mapa em si vive em [MainViewModel.routeMap]. */
        val routeRegionId: String? = null,
        val restBaseline: RestBaselineSummary? = null,
        val mode: CheckMode = CheckMode.COMPLETE,
        val wifiStageStatus: WifiStageStatus = WifiStageStatus.NOT_WIFI,
        val wifiReading: CheckReadingResult? = null
    ) : Screen()
    data class Verdict(
        val game: CatalogGame,
        val evaluation: GameReadinessEvaluation,
        /** Região medida, para o mapa estático da rota. Nulo quando não há região conhecida. */
        val routeRegionId: String? = null,
        val validResponseCount: Int? = null,
        val totalResponseCount: Int? = null,
        val wifiReading: CheckReadingResult? = null,
        val isWiFiConnection: Boolean = false
    ) : Screen()
    data class QuickResult(
        val game: CatalogGame,
        val platform: String,
        val connectionType: String,
        val routeRegionId: String? = null,
        val regionLabel: String = "",
        val routeReading: CheckReadingResult? = null,
        val wifiReading: CheckReadingResult? = null,
        val isWiFi: Boolean = false,
    ) : Screen()
    data class HostDuelVersus(
        val challenger: com.lagcheck.domain.model.HostDuelPayload,
        val opponent: com.lagcheck.domain.model.HostDuelPayload,
        val gameTitle: String
    ) : Screen()
    data class TechnicalDetails(
        val game: CatalogGame,
        val evaluation: GameReadinessEvaluation,
        val fromHistory: Boolean = false,
        /** Preserva a região do Veredito de origem para o mapa voltar igual. */
        val routeRegionId: String? = null,
        val wifiReading: CheckReadingResult? = null
    ) : Screen()
    data class HistoryDetails(
        val item: CheckHistoryItem,
        val fromHome: Boolean = false
    ) : Screen()
    data object History : Screen()
    data object Settings : Screen()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val radioTelemetryProvider = AndroidRadioTelemetryProvider(application)
    private val localDiagnostics = LocalDiagnostics()
    private val orchestrator = CheckOrchestrator(UdpProbeTransport(), HttpLoadTransport(), localDiagnostics)
    private val quickOrchestrator = QuickCheckOrchestrator(UdpProbeTransport(), localDiagnostics)
    /**
     * Mapa de medição (comportamento do site), compartilhado entre a escolha do servidor e o Check: a varredura recebe
     * cada envio e resposta reais da pré-leitura; o Check, uma sonda por resposta UDP válida. Só a thread principal mexe.
     */
    val routeMap = com.lagcheck.core.designsystem.components.map.RouteMapController()

    /**
     * "Você" no mapa: resultado em memória na hora; senão a varredura espera (como o site) enquanto o IP é consultado
     * em paralelo ao check. Se a consulta falhar, usa o país do aparelho.
     */
    private fun resolveRouteUser() {
        val cached = com.lagcheck.android.data.ApproxLocationClient.cachedLocation()
        if (cached != null) {
            routeMap.setUser(com.lagcheck.core.designsystem.components.map.MapGeoPoint(cached.lat, cached.lon), cached.city)
            return
        }
        routeMap.clearUser()
        viewModelScope.launch {
            val location = com.lagcheck.android.data.ApproxLocationClient.location()
            if (location != null) {
                routeMap.setUser(com.lagcheck.core.designsystem.components.map.MapGeoPoint(location.lat, location.lon), location.city)
            } else {
                routeMap.setUser(com.lagcheck.android.ui.components.RouteMapSupport.countryPoint())
            }
        }
    }

    private fun onRouteMapThread(block: com.lagcheck.core.designsystem.components.map.RouteMapController.() -> Unit) {
        viewModelScope.launch(Dispatchers.Main.immediate) { routeMap.block() }
    }

    private val regionalPreReadCoordinator = com.lagcheck.session.RegionalPreReadCoordinator(
        com.lagcheck.session.RegionalPreReadCollector(onEvent = { regionId, event ->
            onRouteMapThread {
                when (event) {
                    com.lagcheck.session.RegionalPreReadEvent.Sent -> regionSent(regionId)
                    is com.lagcheck.session.RegionalPreReadEvent.Answered -> regionSample(regionId, event.rttMs)
                    com.lagcheck.session.RegionalPreReadEvent.Unanswered -> regionSample(regionId, null)
                }
            }
        })
    )
    private val routePreflight = com.lagcheck.network.preflight.SteamA2sRoutePreflight()
    private val pathWatcher = NetworkPathWatcher(application)
    private val telemetry = TelemetryReporter(viewModelScope, PrefsInstallationIdStore(application))
    private val analyticsCollectionPreference = AnalyticsCollectionPreference.from(
        application,
        buildAllowsCollection = BuildConfig.FIREBASE_ANALYTICS_ENABLED
    )
    private val productAnalytics: ProductAnalyticsTracker = if (BuildConfig.FIREBASE_ANALYTICS_ENABLED) {
        val firebase = FirebaseAnalyticsRuntime.configure(
            application,
            analyticsCollectionPreference.isCollectionEnabled,
            BuildConfig.ANALYTICS_ENVIRONMENT
        )
        CollectionGatedProductAnalyticsTracker(analyticsCollectionPreference, FirebaseProductAnalyticsTracker(firebase))
    } else {
        NoopProductAnalyticsTracker
    }

    // Catálogo embarcado no APK como fallback imediato e sincronizado em segundo plano
    // via https://lagcheck.signallq.com/api/catalog-v3.json com validação de schema e regiões.
    private val remoteCatalogSyncDeferred = viewModelScope.async(Dispatchers.IO) {
        val bundledEnvelope = getApplication<Application>().assets.open("catalog-base.json").use { it.readBytes() }
        com.lagcheck.android.data.RemoteCatalogSyncRepository(getApplication(), bundledEnvelope)
    }
    @Volatile
    private var catalog: Deferred<CatalogPayload?> = viewModelScope.async(Dispatchers.IO) { loadCatalog() }
    private val catalogSyncMutex = Mutex()
    private val _catalogPayload = MutableStateFlow<CatalogPayload?>(null)
    val games: StateFlow<List<CatalogGame>> = _catalogPayload.map { payload ->
        payload?.let(com.lagcheck.session.CatalogPresentation::games) ?: emptyList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Decisão 160 (corrigida em 29/11/2026): busca que não achou nada no catálogo local
    // consulta o IGDB ao vivo. Jogo elegível (`AutomaticProfileClassifier v1`) é medível
    // na hora — sem curadoria humana, sem fila. A classificação fica guardada por id até
    // a próxima busca, pra `startCheck` achar na hora de montar a rota de medição.
    private val igdbCatalogClient = com.lagcheck.android.data.IgdbCatalogClient()
    private val igdbClassifications = java.util.concurrent.ConcurrentHashMap<String, com.lagcheck.domain.model.AutomaticProfileClassification>()
    private val _igdbSearchResults = MutableStateFlow<List<CatalogGame>>(emptyList())
    val igdbSearchResults: StateFlow<List<CatalogGame>> = _igdbSearchResults.asStateFlow()
    private val _igdbSearchInFlight = MutableStateFlow(false)
    val igdbSearchInFlight: StateFlow<Boolean> = _igdbSearchInFlight.asStateFlow()
    private var igdbSearchJob: Job? = null
    /**
     * Guarda de corrida (achado do Camillo/Renan, 2a rodada): `IgdbCatalogClient.search` é
     * uma chamada bloqueante (`HttpURLConnection`), que não é interrompida só por cancelar a
     * coroutine. A 1a correção checava a geração antes de aplicar o resultado, mas a checagem
     * e a aplicação (cache + lista + flag) eram passos separados — uma busca nova podia
     * invalidar a geração exatamente entre a checagem e a gravação da busca antiga, que
     * gravaria mesmo assim. Agora a checagem e a aplicação inteira (cache, lista, flag) são
     * uma única seção crítica em `igdbSearchLock`, e o incremento de geração em `searchIgdb`/
     * `clearIgdbSearch` usa o mesmo lock — não existe mais janela entre os dois.
     */
    private val igdbSearchGeneration = java.util.concurrent.atomic.AtomicInteger(0)
    private val igdbSearchLock = Any()

    /**
     * Chamado quando a busca local não achou nada. Falha de rede ou nenhum resultado
     * elegível nunca aparece como erro — só fica sem resultado, como hoje.
     */
    fun searchIgdb(query: String) {
        igdbSearchJob?.cancel()
        val trimmed = query.trim()
        // Achado do Renan (4a rodada): o caminho de texto vazio também grava estado
        // (resultados, carregando) — precisa da MESMA seção crítica que o incremento de
        // geração, senão uma busca vazia que resume depois de uma busca nova (ou outra busca
        // vazia) pode desligar o carregando ou limpar a lista da geração atual.
        val generation = synchronized(igdbSearchLock) {
            val gen = igdbSearchGeneration.incrementAndGet()
            if (trimmed.isEmpty()) {
                _igdbSearchResults.value = emptyList()
                _igdbSearchInFlight.value = false
            }
            gen
        }
        if (trimmed.isEmpty()) return
        igdbSearchJob = viewModelScope.launch(Dispatchers.IO) {
            // Achado do Renan (3a rodada): o próprio "ligar o carregando" precisa pertencer
            // à geração — senão uma busca já invalidada pode religar o carregando DEPOIS de
            // um clearIgdbSearch() já ter desligado, deixando a tela presa em "procurando".
            val shouldProceed = synchronized(igdbSearchLock) {
                if (igdbSearchGeneration.get() != generation) false
                else { _igdbSearchInFlight.value = true; true }
            }
            if (!shouldProceed) return@launch
            val entries = igdbCatalogClient.search(trimmed).filter { it.classification.eligible }
            synchronized(igdbSearchLock) {
                // Resultado de uma busca já substituída por outra mais nova (ou por um
                // clearIgdbSearch) nunca é aplicado — checagem e gravação são atômicas.
                if (igdbSearchGeneration.get() != generation) return@launch
                entries.forEach { igdbClassifications[igdbGameId(it)] = it.classification }
                _igdbSearchResults.value = entries.map(::toCatalogGame)
                _igdbSearchInFlight.value = false
            }
        }
    }

    fun clearIgdbSearch() {
        igdbSearchJob?.cancel()
        synchronized(igdbSearchLock) {
            igdbSearchGeneration.incrementAndGet()
            _igdbSearchResults.value = emptyList()
            _igdbSearchInFlight.value = false
            // Classificação de uma busca encerrada não serve mais pra decidir rota de
            // medição; o jogo precisa ser achado de novo pra entrar no fluxo automático outra vez.
            igdbClassifications.clear()
        }
    }

    /**
     * Sempre prefixado com "igdb-" (achado do Camillo/Renan): um jogo achado via busca
     * nunca pode ter o mesmo id de um jogo curado do catálogo (`OfficialGameCatalog`,
     * ex.: "fortnite", "valorant", "cs2"). Sem esse prefixo, buscar por um desses nomes
     * faria `startCheck` tratar o jogo curado como automático e perder a rota própria
     * (Steam A2S) dele.
     */
    private fun igdbGameId(entry: com.lagcheck.android.data.IgdbCatalogEntry): String =
        "igdb-" + (entry.slug ?: entry.igdbId.toString())

    private fun igdbPlatformLabels(raw: List<String>): List<String> {
        val labels = mutableSetOf<String>()
        raw.forEach { p ->
            val l = p.lowercase()
            when {
                "playstation" in l -> labels += "PlayStation"
                "xbox" in l -> labels += "Xbox"
                "nintendo" in l || "switch" in l -> labels += "Nintendo"
                "pc" in l || "windows" in l || "mac" in l || "linux" in l -> labels += "PC"
                "android" in l || "ios" in l || "iphone" in l -> labels += "Mobile"
            }
        }
        return labels.toList().ifEmpty { listOf("Mobile") }
    }

    private fun toCatalogGame(entry: com.lagcheck.android.data.IgdbCatalogEntry): CatalogGame = CatalogGame(
        id = igdbGameId(entry),
        name = entry.name,
        category = entry.category,
        platforms = igdbPlatformLabels(entry.platforms),
        drawableResName = "",
        artworkUrl = entry.artworkCandidates.firstOrNull()?.url,
        artworkRevision = entry.igdbId.toString()
    )

    private val historyRepository = HistoryRepository(application)
    private val preferencesRepository = PreferencesRepository(application)
    private val preMatchReminder = com.lagcheck.android.data.PreMatchReminder(application)
    private val _reminderEnabled = MutableStateFlow(preMatchReminder.enabled)
    val reminderEnabledState: StateFlow<Boolean> = _reminderEnabled.asStateFlow()
    private val _reminderPermissionDenied = MutableStateFlow(preMatchReminder.permissionDenied)
    val reminderPermissionDenied: StateFlow<Boolean> = _reminderPermissionDenied.asStateFlow()
    private var pendingReminderGameID: String? = null
    private val reviewPromptStore = com.lagcheck.android.data.PreferencesReviewPromptStore(application)
    private val reviewPromptCoordinator = com.lagcheck.session.ReviewPromptCoordinator(
        store = reviewPromptStore,
        appVersionProvider = {
            try {
                application.packageManager.getPackageInfo(application.packageName, 0).versionName ?: "1.0"
            } catch (_: Exception) {
                "1.0"
            }
        }
    )
    private val _reviewPromptTrigger = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val reviewPromptTrigger: kotlinx.coroutines.flow.Flow<Unit> = _reviewPromptTrigger.receiveAsFlow()
    private var reviewPromptJob: Job? = null

    val updateCoordinator = com.lagcheck.android.update.AppUpdateCoordinator(
        context = application,
        scope = viewModelScope,
        installedVersionName = BuildConfig.VERSION_NAME,
        installedVersionCode = BuildConfig.VERSION_CODE
    )
    val updateUiState = updateCoordinator.uiState

    fun checkForUpdates(manual: Boolean = true) {
        updateCoordinator.checkForUpdates(manual = manual)
    }

    fun startUpdate(activity: android.app.Activity) {
        updateCoordinator.startUpdate(activity)
    }

    fun dismissUpdatePrompt() {
        updateCoordinator.dismissUpdatePrompt()
    }

    fun cancelUpdateDownload() {
        updateCoordinator.cancelDownload()
    }

    fun proceedWithApkInstall(apkFile: java.io.File) {
        updateCoordinator.proceedWithInstallation(apkFile)
    }

    fun openUpdateInBrowser() {
        updateCoordinator.openInBrowser(getApplication())
    }

    fun openUpdateInStore() {
        updateCoordinator.openStore(getApplication())
    }

    private val _currentScreen = MutableStateFlow<Screen>(Screen.Home)
    val currentScreen: StateFlow<Screen> = _currentScreen.asStateFlow()

    private val _selectedGame = MutableStateFlow(
        OfficialGameCatalog.findById(preferencesRepository.selectedGameId.value)
    )
    val selectedGame: StateFlow<CatalogGame> = _selectedGame.asStateFlow()

    private val _selectedPlatform = MutableStateFlow(preferencesRepository.selectedPlatform.value)
    val selectedPlatform: StateFlow<String> = _selectedPlatform.asStateFlow()

    private val _selectedConnectionType = MutableStateFlow(preferencesRepository.selectedConnectionType.value)
    val selectedConnectionType: StateFlow<String> = _selectedConnectionType.asStateFlow()

    private val _declaredExternalLink = MutableStateFlow<com.lagcheck.domain.model.ExternalEquipmentLink?>(null)
    val declaredExternalLink: StateFlow<com.lagcheck.domain.model.ExternalEquipmentLink?> = _declaredExternalLink.asStateFlow()

    val historyItems: StateFlow<List<CheckHistoryItem>> = historyRepository.history

    val latestCheck: StateFlow<CheckHistoryItem?> = historyRepository.history.map {
        it.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, historyRepository.history.value.firstOrNull())

    val language: StateFlow<String> = preferencesRepository.language
    val onboardingCompleted: StateFlow<Boolean> = preferencesRepository.onboardingCompleted

    fun completeGamingOnboarding() = preferencesRepository.completeGamingOnboarding()

    /** Só existe no Release: Debug não inclui configuração Firebase. */
    val analyticsCollectionAvailable: Boolean = BuildConfig.FIREBASE_ANALYTICS_ENABLED
    private val _analyticsCollectionEnabled = MutableStateFlow(analyticsCollectionPreference.isCollectionEnabled)
    val analyticsCollectionEnabled: StateFlow<Boolean> = _analyticsCollectionEnabled.asStateFlow()

    fun setAnalyticsCollectionEnabled(enabled: Boolean) {
        if (!analyticsCollectionAvailable) return
        analyticsCollectionPreference.setOwnerExcluded(!enabled)
        _analyticsCollectionEnabled.value = analyticsCollectionPreference.isCollectionEnabled
        FirebaseAnalyticsRuntime.setCollectionEnabled(
            getApplication(),
            _analyticsCollectionEnabled.value,
            BuildConfig.ANALYTICS_ENVIRONMENT
        )
    }


    data class RegionCandidate(val id: String, val label: String)

    val regionCandidates: StateFlow<List<RegionCandidate>> = kotlinx.coroutines.flow.combine(
        _catalogPayload, language
    ) { payload, lang ->
        if (payload == null) return@combine emptyList()
        val langKey = lang.toAppLanguage().catalogLabelKey()
        val list = mutableListOf<RegionCandidate>()
        list.add(RegionCandidate("automatic", com.lagcheck.domain.presentation.UiStrings.translate("Automática", lang.toAppLanguage())))
        payload.regions.forEach { r ->
            list.add(RegionCandidate(r.id, r.label[langKey] ?: r.id))
        }
        list
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val manualRegionId: StateFlow<String?> = preferencesRepository.manualRegionId

    fun setManualRegionId(regionId: String?) {
        preferencesRepository.setManualRegionId(regionId)
        productAnalytics.track(ProductAnalyticsEvent.ReferenceRegionChanged(regionId ?: "automatic"))
    }

    val favorites: StateFlow<FavoriteGames> = preferencesRepository.favorites
    fun toggleFavorite(gameId: String) {
        val isFavorite = gameId !in favorites.value
        if (!preferencesRepository.toggleFavorite(gameId)) return
        productAnalytics.track(ProductAnalyticsEvent.FavoriteChanged(gameId, isFavorite))
    }

    // Status público da rede do console escolhido (PSN/Xbox/Nintendo). Nulo = nada a avisar (inclui falha de leitura).
    private val platformHealthClient = PlatformHealthClient()
    private val _platformHealth = MutableStateFlow<PlatformHealth?>(null)
    val platformHealth: StateFlow<PlatformHealth?> = _platformHealth.asStateFlow()
    private var platformHealthJob: Job? = null

    private fun refreshPlatformHealth() {
        platformHealthJob?.cancel()
        val platform = PlatformLabels.toPlatform(_selectedPlatform.value)
        _platformHealth.value = null
        platformHealthJob = viewModelScope.launch(Dispatchers.IO) {
            _platformHealth.value = runCatching { platformHealthClient.check(platform) }.getOrNull()?.takeIf { it.isIssueReported }
        }
    }

    private val _liveRadioTelemetry = MutableStateFlow<RadioTelemetrySnapshot?>(null)
    val liveRadioTelemetry: StateFlow<RadioTelemetrySnapshot?> = _liveRadioTelemetry.asStateFlow()

    // Decisão 112: Duelo de Host (Lobby 1v1)
    private val _pendingDuelInvitation = MutableStateFlow<HostDuelPayload?>(null)
    val pendingDuelInvitation: StateFlow<HostDuelPayload?> = _pendingDuelInvitation.asStateFlow()
    private var activeDuelChallenger: HostDuelPayload? = null
    private val _lastDuelResolution = MutableStateFlow<Pair<HostDuelPayload, HostDuelPayload>?>(null)
    val lastDuelResolution: StateFlow<Pair<HostDuelPayload, HostDuelPayload>?> = _lastDuelResolution.asStateFlow()

    fun getSavedGamerNick(): String = preferencesRepository.getGamerNick()

    fun saveGamerNick(nick: String) {
        preferencesRepository.setGamerNick(nick)
    }

    fun handleIncomingDuel(payload: HostDuelPayload) {
        if (payload.isExpired()) {
            return
        }
        _pendingDuelInvitation.value = payload
    }

    fun declineDuelInvitation() {
        _pendingDuelInvitation.value = null
    }

    fun acceptDuelInvitation(payload: HostDuelPayload) {
        _pendingDuelInvitation.value = null
        if (payload.isExpired()) return

        val targetGame = games.value.firstOrNull { it.id.equals(payload.gameId, ignoreCase = true) }
            ?: games.value.firstOrNull() ?: _selectedGame.value

        activeDuelChallenger = payload
        startCheck(targetGame = targetGame, mode = CheckMode.COMPLETE)
    }

    private var measurementJob: Job? = null
    private val measurementGeneration = java.util.concurrent.atomic.AtomicInteger(0)
    private var hasConsentedMobileData: Boolean = false
    private var nextStartIsRetest: Boolean = false
    private var activeAnalyticsMeasurement: ActiveAnalyticsMeasurement? = null

    private data class ActiveAnalyticsMeasurement(
        val gameId: String,
        val gamePlatform: String,
        val networkType: String,
        val regionId: String,
        val startedAtElapsedRealtime: Long
    )

    init {
        refreshRadioTelemetry()
        refreshPlatformHealth()
        telemetry.appOpen()
        updateCoordinator.checkForUpdates(manual = false)
        // Valida o cache/bundle local fora da thread principal e sincroniza o catálogo remoto em seguida.
        viewModelScope.launch(Dispatchers.IO) {
            synchronizeCatalogIfNeeded(publishLocalCatalog = true)
        }
    }

    /** Reavalia o catálogo ao voltar ao app; o repositório mantém o intervalo de seis horas. */
    fun resyncCatalogIfNeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            synchronizeCatalogIfNeeded()
        }
    }

    private suspend fun synchronizeCatalogIfNeeded(publishLocalCatalog: Boolean = false) {
        catalogSyncMutex.withLock {
            val current = currentCatalog()
            if (publishLocalCatalog) {
                publishCatalog(current)
                val savedRegion = preferencesRepository.manualRegionId.value
                if (savedRegion != null && savedRegion != "automatic" &&
                    _catalogPayload.value?.regions?.none { it.id == savedRegion } == true) {
                    preferencesRepository.setManualRegionId(null)
                }
            }
            val synced = remoteCatalogSyncDeferred.await().syncIfNeeded()
            if (synced != null && synced.catalogVersion != current?.catalogVersion) {
                catalog = kotlinx.coroutines.CompletableDeferred(synced)
                publishCatalog(synced)
            }
        }
    }

    private fun publishCatalog(payload: CatalogPayload?) {
        _catalogPayload.value = payload
        val available = payload?.let(com.lagcheck.session.CatalogPresentation::games) ?: return
        preMatchReminder.clearIfGameUnavailable(available.mapTo(mutableSetOf()) { it.id })
        _reminderEnabled.value = preMatchReminder.enabled
        pendingReminderGameID?.let { pending ->
            available.firstOrNull { it.id == pending }?.let { game ->
                pendingReminderGameID = null; chooseGame(game); navigateTo(Screen.Home)
            }
        }
        val selected = available.firstOrNull { it.id == preferencesRepository.selectedGameId.value }
            ?: available.firstOrNull() ?: return
        _selectedGame.value = selected
        // Sem escolha de dispositivo (Decisão 80): Mobile quando o jogo tem contexto Mobile, senão o primeiro.
        val routePlatform = selected.platforms.firstOrNull { it.equals("Mobile", ignoreCase = true) } ?: selected.platforms.first()
        if (_selectedPlatform.value != routePlatform) _selectedPlatform.value = routePlatform
    }

    /** Catálogo vigente. Se o catálogo local não validar, não mede nem inventa destino. */
    private suspend fun currentCatalog(): CatalogPayload? = catalog.await()

    /** Catálogo local/cache validado, ou nulo se o catálogo embarcado for inválido. Nulo = não mede. */
    private suspend fun loadCatalog(): CatalogPayload? = remoteCatalogSyncDeferred.await().loadLocal()

    fun navigateTo(screen: Screen) {
        reviewPromptJob?.cancel()
        reviewPromptJob = null
        com.lagcheck.android.data.RemoteArtworkRepository.setDownloadsEnabled(
            screen is Screen.Home || screen is Screen.GameSelection || screen is Screen.History
        )
        _currentScreen.value = screen
    }

    /** Compose roda numa Activity única; as telas internas precisam ser registradas manualmente. */
    fun onScreenViewed(screen: Screen) {
        val screenName = when (screen) {
            is Screen.Home -> "home"
            is Screen.GameSelection -> "games"
            is Screen.History -> "history"
            is Screen.Settings -> "settings"
            is Screen.ConnectionRequired -> "connection_required"
            is Screen.RegionalSelection -> "regional_selection"
            is Screen.Measurement -> if (screen.showMobileDataConsent) "mobile_data_consent" else "measurement"
            is Screen.Verdict -> "verdict"
            is Screen.QuickResult -> "quick_result"
            is Screen.TechnicalDetails -> "technical_details"
            is Screen.HistoryDetails -> "history_details"
            is Screen.HostDuelVersus -> "duel_versus"
        }
        productAnalytics.track(ProductAnalyticsEvent.ScreenViewed(screenName))
    }

    fun selectNavigationTab(tabName: String, screen: Screen) {
        productAnalytics.track(ProductAnalyticsEvent.NavigationTabSelected(tabName))
        navigateTo(screen)
    }

    fun onGameSearchStarted(queryLength: Int) {
        productAnalytics.track(ProductAnalyticsEvent.GameSearchStarted(queryLength))
    }

    fun onHistoryFilterChanged(filterType: String, filterValue: String) {
        productAnalytics.track(ProductAnalyticsEvent.HistoryFilterChanged(filterType, filterValue))
    }

    fun onHistoryGroupToggled(gameId: String, isExpanded: Boolean) {
        productAnalytics.track(ProductAnalyticsEvent.HistoryGroupToggled(gameId, isExpanded))
    }

    /** O que o aparelho sabe do ambiente local agora, vindo só do sistema operacional. */
    private fun environmentOf(radio: RadioTelemetrySnapshot?) = CheckEnvironment(
        isWiFi = radio?.transportType == RadioTelemetrySnapshot.TransportType.WIFI,
        gatewayAddress = radio?.gatewayAddress,
        localIp = radio?.localAddress,
        wifiRadio = radio?.wifiDetails
    )

    fun selectGame(game: CatalogGame, platform: String, connectionType: String, declaredExternalLink: com.lagcheck.domain.model.ExternalEquipmentLink? = null) {
        _selectedGame.value = game
        _selectedPlatform.value = platform
        _declaredExternalLink.value = declaredExternalLink.takeIf { PlatformLabels.toPlatform(platform) != com.lagcheck.catalog.Platform.MOBILE }
        // A conexão não é escolha da pessoa: vem do sistema (`refreshRadioTelemetry`). O parâmetro fica por compatibilidade.
        preferencesRepository.setSelectedGame(game.id)
        preferencesRepository.setSelectedPlatform(platform)
        refreshPlatformHealth()
    }

    private fun preferredPlatformFor(game: CatalogGame): String =
        game.platforms.firstOrNull { it.equals("Mobile", ignoreCase = true) }
            ?: game.platforms.firstOrNull()
            ?: "Mobile"

    /**
     * Escolhe o jogo atual sem perguntar dispositivo (Decisão 80): o aparelho é o celular.
     * A plataforma de rota vem do catálogo: Mobile quando existir, senão o primeiro contexto do jogo.
     */
    fun chooseGame(game: CatalogGame) {
        selectGame(game, preferredPlatformFor(game), _selectedConnectionType.value, null)
        productAnalytics.track(ProductAnalyticsEvent.GameSelected(game.id))
    }

    val defaultCheckMode: StateFlow<CheckMode> = preferencesRepository.checkMode

    fun setDefaultCheckMode(mode: CheckMode) {
        preferencesRepository.setCheckMode(mode)
    }

    fun setLanguage(lang: String) {
        if (language.value != lang) {
            productAnalytics.track(ProductAnalyticsEvent.LanguageChanged(languageCodeForAnalytics(lang)))
        }
        preferencesRepository.setLanguage(lang)
        if (preMatchReminder.enabled) preMatchReminder.gameId?.let { preMatchReminder.schedule(it, preMatchReminder.hour, preMatchReminder.minute) }
    }

    fun reminderHour(): Int = preMatchReminder.hour
    fun reminderMinute(): Int = preMatchReminder.minute
    fun enableReminder() {
        preMatchReminder.markPermissionGranted()
        preMatchReminder.schedule(_selectedGame.value.id)
        _reminderEnabled.value = true
        _reminderPermissionDenied.value = false
        productAnalytics.track(ProductAnalyticsEvent.PreMatchReminderChanged("enabled", _selectedGame.value.id))
    }
    fun changeReminderTime(hour: Int, minute: Int) {
        preMatchReminder.gameId?.let {
            preMatchReminder.schedule(it, hour, minute)
            productAnalytics.track(ProductAnalyticsEvent.PreMatchReminderChanged("time_changed", it))
        }
    }
    fun disableReminder() {
        val gameId = preMatchReminder.gameId ?: _selectedGame.value.id
        preMatchReminder.cancel()
        _reminderEnabled.value = false
        productAnalytics.track(ProductAnalyticsEvent.PreMatchReminderChanged("disabled", gameId))
    }
    fun reminderPermissionDenied() {
        val gameId = preMatchReminder.gameId ?: _selectedGame.value.id
        preMatchReminder.markPermissionDenied()
        _reminderEnabled.value = false
        _reminderPermissionDenied.value = true
        productAnalytics.track(ProductAnalyticsEvent.PreMatchReminderChanged("permission_denied", gameId))
    }
    fun refreshReminderPermission(granted: Boolean) {
        if (granted) { preMatchReminder.markPermissionGranted(); _reminderPermissionDenied.value = false }
        else if (preMatchReminder.enabled || preMatchReminder.permissionDenied) reminderPermissionDenied()
    }
    fun openReminderGame(gameId: String) {
        val game = games.value.firstOrNull { it.id == gameId }
        if (game == null) pendingReminderGameID = gameId else { chooseGame(game); navigateTo(Screen.Home) }
    }

    /** Revalida o contexto do widget contra o catálogo vigente antes de iniciar um Check. */
    fun startCheckFromWidget(gameId: String, platform: String, declaredExternalLink: String?) {
        viewModelScope.launch {
            val available = games.value.ifEmpty { games.filter { it.isNotEmpty() }.first() }
            val game = available.firstOrNull { it.id == gameId } ?: return@launch
            if (platform !in game.platforms) return@launch
            val link = declaredExternalLink?.let {
                runCatching { com.lagcheck.domain.model.ExternalEquipmentLink.valueOf(it) }.getOrNull()
            }
            productAnalytics.track(ProductAnalyticsEvent.WidgetCheckStarted(game.id, analyticsPlatform(platform)))
            startCheck(game, platform, _selectedConnectionType.value, link)
        }
    }

    fun onWidgetOpened() {
        productAnalytics.track(ProductAnalyticsEvent.WidgetOpened)
    }

    fun clearHistory() {
        productAnalytics.track(ProductAnalyticsEvent.HistoryCleared(historyItems.value.size))
        historyRepository.clearAll()
    }

    fun refreshRadioTelemetry() {
        val snapshot = radioTelemetryProvider.captureCurrentSnapshot()
        _liveRadioTelemetry.value = snapshot
        _selectedConnectionType.value = observedConnectionLabel(snapshot)
    }

    /** Conexão em uso, lida do sistema. Nunca vem de preferência da pessoa. */
    private fun observedConnectionLabel(radio: RadioTelemetrySnapshot?): String = when (radio?.transportType) {
        RadioTelemetrySnapshot.TransportType.WIFI -> "Wi-Fi"
        RadioTelemetrySnapshot.TransportType.CELLULAR -> "Dados móveis"
        RadioTelemetrySnapshot.TransportType.ETHERNET -> "Ethernet"
        else -> "—"
    }

    private fun cancelActiveSession() {
        measurementGeneration.incrementAndGet()
        measurementJob?.cancel()
        measurementJob = null
        pathWatcher.stop()
        activeAnalyticsMeasurement = null
    }

    /** Inicia medição da Conexão Geral na melhor rota regional (Decisão 113). */
    fun startGeneralCheck(mode: CheckMode = defaultCheckMode.value) {
        startCheck(targetGame = OfficialGameCatalog.genericGaming, mode = mode)
    }

    /** Inicia uma nova sessão completa (com consentimento em dados móveis, se necessário). */
    fun startCompleteCheck(targetGame: CatalogGame, platform: String) {
        startCheck(
            targetGame = targetGame,
            platform = platform,
            connectionType = _selectedConnectionType.value,
            declaredExternalLink = _declaredExternalLink.value,
            mode = CheckMode.COMPLETE
        )
    }

    fun startCheck(
        targetGame: CatalogGame = _selectedGame.value,
        platform: String = _selectedPlatform.value,
        connectionType: String = _selectedConnectionType.value,
        declaredExternalLink: com.lagcheck.domain.model.ExternalEquipmentLink? = _declaredExternalLink.value,
        mode: CheckMode = defaultCheckMode.value
    ) {
        cancelActiveSession()
        // Jogo iniciado direto da Home (ex.: CS2 em POPULARES) não pode herdar plataforma incompatível do check anterior.
        val resolvedPlatform = when {
            com.lagcheck.session.PlatformLabels.isGenericGameId(targetGame.id) ->
                platform.takeIf { it.isNotBlank() } ?: "Mobile"
            targetGame.platforms.isEmpty() || targetGame.platforms.any { it.equals(platform, ignoreCase = true) } ->
                platform
            else -> preferredPlatformFor(targetGame)
        }
        selectGame(targetGame, resolvedPlatform, connectionType, declaredExternalLink)
        com.lagcheck.android.data.RemoteArtworkRepository.setDownloadsEnabled(false)
        refreshRadioTelemetry()
        val radioSnapshot = _liveRadioTelemetry.value
        val observedConnection = observedConnectionLabel(radioSnapshot)

        // O aviso de dados móveis depende do que o sistema reporta, não do que foi escolhido na tela.
        val isMobile = radioSnapshot?.transportType == RadioTelemetrySnapshot.TransportType.CELLULAR

        if (radioSnapshot?.transportType != RadioTelemetrySnapshot.TransportType.WIFI && !isMobile) {
            if (mode == CheckMode.COMPLETE) {
                trackCheckSetupInconclusive(targetGame, resolvedPlatform, "connection_required")
            }
            _currentScreen.value = Screen.ConnectionRequired(targetGame)
            return
        }

        // Completo via dados móveis sempre exige consentimento prévio (até 10 MB de carga).
        if (mode == CheckMode.COMPLETE && isMobile && !hasConsentedMobileData) {
            productAnalytics.track(ProductAnalyticsEvent.MobileDataConsentShown(targetGame.id, analyticsPlatform(resolvedPlatform)))
            _currentScreen.value = Screen.Measurement(
                game = targetGame,
                platform = resolvedPlatform,
                connectionType = observedConnection,
                showMobileDataConsent = true,
                mode = CheckMode.COMPLETE
            )
            return
        }

        executeActualCheck(targetGame, resolvedPlatform, observedConnection, _declaredExternalLink.value, radioSnapshot, mode)
    }

    fun confirmMobileDataAndStart() {
        hasConsentedMobileData = true
        productAnalytics.track(
            ProductAnalyticsEvent.MobileDataConsentAction(
                _selectedGame.value.id,
                analyticsPlatform(_selectedPlatform.value),
                "accepted"
            )
        )
        refreshRadioTelemetry()
        val observed = _liveRadioTelemetry.value?.transportType
        if (observed != RadioTelemetrySnapshot.TransportType.WIFI && observed != RadioTelemetrySnapshot.TransportType.CELLULAR) {
            trackCheckSetupInconclusive(_selectedGame.value, _selectedPlatform.value, "connection_required")
            _currentScreen.value = Screen.ConnectionRequired(_selectedGame.value)
            return
        }
        executeActualCheck(
            _selectedGame.value,
            _selectedPlatform.value,
            _selectedConnectionType.value,
            _declaredExternalLink.value,
            _liveRadioTelemetry.value,
            CheckMode.COMPLETE
        )
    }

    private fun executeActualCheck(
        targetGame: CatalogGame,
        platform: String,
        connectionType: String,
        declaredExternalLink: com.lagcheck.domain.model.ExternalEquipmentLink?,
        radioSnapshot: RadioTelemetrySnapshot?,
        mode: CheckMode = CheckMode.COMPLETE
    ) {
        val sessionGen = measurementGeneration.incrementAndGet()
        measurementJob?.cancel()
        pathWatcher.stop()
        hasConsentedMobileData = false // o consentimento vale para esta sessão de medição, não para as próximas

        if (mode == CheckMode.QUICK) {
            nextStartIsRetest = false
            executeQuickCheck(sessionGen, targetGame, platform, connectionType, radioSnapshot)
            return
        }

        val isRetest = nextStartIsRetest
        nextStartIsRetest = false
        val platformEnum = PlatformLabels.toPlatform(platform)
        if (isRetest) telemetry.retestStarted(targetGame.id, platformEnum) else telemetry.checkStarted(targetGame.id, platformEnum)

        _currentScreen.value = Screen.RegionalSelection(targetGame, platform, connectionType, isConfirming = true)
        // Começo de um check: visão de todos os servidores; "Você" vem da localização aproximada pelo IP, como no site.
        routeMap.reset()
        resolveRouteUser()
        val env = environmentOf(radioSnapshot)
        measurementJob = viewModelScope.launch {
            val payload = currentCatalog()
            if (payload == null) {
                trackCheckSetupInconclusive(targetGame, platform, "catalog_unavailable")
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.RegionalSelection(
                        targetGame, platform, connectionType, isConfirming = false,
                        failureReason = RegionalFailureReason.CATALOG_UNAVAILABLE
                    )
                }
                return@launch
            }

            // Decisão 160: jogo achado via busca IGDB (nunca no catálogo curado) usa a
            // classificação automática e a referência regional genérica — nunca a rota
            // própria por Steam A2S, que é exclusiva dos jogos curados do catálogo v3.
            val igdbClassification = igdbClassifications[targetGame.id]
            val isGameOwnedRoute: Boolean
            val regionalSnapshot = if (igdbClassification != null) {
                isGameOwnedRoute = false
                MeasurementPlanner.planRegionalAutomaticIgdb(payload, targetGame.id, igdbClassification, platform)
            } else {
                // Rota própria (Steam A2S) só entra após pré-validação completa de identidade; sem ela, vale a AWS assinada.
                val regionalPlan = MeasurementPlanner.planRegionalAutomatic(payload, targetGame.id, platform, routePreflight)
                isGameOwnedRoute = regionalPlan?.isGameOwned == true
                regionalPlan?.snapshot
            }
            if (regionalSnapshot == null || regionalSnapshot.candidates.isEmpty()) {
                trackCheckSetupInconclusive(targetGame, platform, "no_regional_candidates")
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.RegionalSelection(
                        targetGame, platform, connectionType, isConfirming = false,
                        failureReason = RegionalFailureReason.NO_CANDIDATES
                    )
                }
                return@launch
            }

            if (measurementGeneration.get() == sessionGen) {
                _currentScreen.value = Screen.RegionalSelection(targetGame, platform, connectionType, isConfirming = true)
            }

            val job = this.coroutineContext[Job]
            fun cancelledScreen(reason: CancelReason) {
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.Measurement(
                        game = targetGame, platform = platform, connectionType = connectionType,
                        isCancelled = true, showMobileDataConsent = false, cancelReason = reason,
                        mode = CheckMode.COMPLETE
                    )
                }
            }

            // Troca de rede durante a medição ou pré-leitura descarta o resultado parcial.
            pathWatcher.start { viewModelScope.launch {
                if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                    val wasSelectingRegion = _currentScreen.value is Screen.RegionalSelection
                    measurementGeneration.incrementAndGet()
                    job.cancel()
                    pathWatcher.stop()
                    if (wasSelectingRegion) {
                        trackCancellation("network_changed")
                        _currentScreen.value = Screen.Home
                    }
                    else {
                        trackCancellation("network_changed")
                        _currentScreen.value = Screen.Measurement(
                            game = targetGame, platform = platform, connectionType = connectionType,
                            isCancelled = true, showMobileDataConsent = false, cancelReason = CancelReason.NETWORK_CHANGED,
                            mode = CheckMode.COMPLETE
                        )
                    }
                }
            } }
            val prefRegion = preferencesRepository.manualRegionId.value
                ?.takeIf { id -> !isGameOwnedRoute && id != "automatic" && regionalSnapshot.candidates.any { it.regionId == id } }
            val decision = try {
                regionalPreReadCoordinator.select(regionalSnapshot, prefRegion)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                com.lagcheck.domain.rules.RegionalSelectionDecision.Inconclusive(com.lagcheck.domain.rules.RegionalSelectionInconclusiveReason.NO_VIABLE_REGIONAL_CANDIDATE)
            }

            if (decision is com.lagcheck.domain.rules.RegionalSelectionDecision.Inconclusive) {
                pathWatcher.stop()
                trackCheckSetupInconclusive(targetGame, platform, "regional_selection_inconclusive")
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.RegionalSelection(
                        targetGame, platform, connectionType, isConfirming = false,
                        failureReason = RegionalFailureReason.NO_VIABLE_ROUTE
                    )
                }
                return@launch
            }

            val selectedContext = (decision as com.lagcheck.domain.rules.RegionalSelectionDecision.Selected).result.selected.resolvedContext

            var destinationLabel = ""
            // A região escolhida: a câmera do mapa se aproxima dela sem exibir ping provisório.
            routeMap.selectRegion(selectedContext.regionId)
            routeMap.updateSelectedMs(null)
            val restRtts = mutableListOf<Double>()
            var cachedRestBaseline: Screen.RestBaselineSummary? = null
            var wifiStageStatus = if (env.isWiFi) WifiStageStatus.MEASURING else WifiStageStatus.NOT_WIFI
            var wifiReadingState: CheckReadingResult? = null
            fun computeRestBaseline(): Screen.RestBaselineSummary? = synchronized(restRtts) {
                if (restRtts.size < 2) return@synchronized null
                val sorted = restRtts.sorted()
                val mid = sorted.size / 2
                val p50 = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
                val jitter = restRtts.zipWithNext { a, b -> kotlin.math.abs(b - a) }.average()
                Screen.RestBaselineSummary(p50Ms = p50, jitterMs = jitter)
            }
            fun measuring(ratio: Float, ping: Double?, rest: Boolean) {
                // Eventos tardios de um check já cancelado não podem sobrescrever a tela atual.
                if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                    if (!rest && cachedRestBaseline == null) {
                        cachedRestBaseline = computeRestBaseline()
                    }
                    _currentScreen.value = Screen.Measurement(
                        game = targetGame, platform = platform, connectionType = connectionType,
                        progressRatio = ratio.coerceIn(0.04f, 1f), currentPingMs = ping, isPhaseRest = rest,
                        isCancelled = false, showMobileDataConsent = false, destinationName = destinationLabel,
                        routeRegionId = selectedContext.regionId,
                        restBaseline = if (rest) null else cachedRestBaseline,
                        mode = CheckMode.COMPLETE,
                        wifiStageStatus = wifiStageStatus,
                        wifiReading = wifiReadingState
                    )
                }
            }

            measuring(0.04f, null, true)
            val regionLabel = payload.regions.firstOrNull { it.id == selectedContext.regionId }
                ?.label?.get(readinessLanguage().catalogLabelKey())?.takeIf { it.isNotBlank() && it != selectedContext.regionId } ?: referenceRegionLabel()
            destinationLabel = if (selectedContext.routeKind == com.lagcheck.catalog.RouteKind.GAME_OWNED) gameServerLabel() else regionLabel

            try {
                startAnalyticsMeasurement(
                    gameId = targetGame.id,
                    platform = analyticsPlatform(platform),
                    networkType = analyticsNetworkType(radioSnapshot),
                    regionId = selectedContext.regionId,
                    isRetest = isRetest
                )
                var lastPing: Double? = null
                val result = orchestrator.run(
                    context = selectedContext,
                    env = env,
                    onLocalMeasured = { reading ->
                        wifiReadingState = reading
                        wifiStageStatus = WifiStageStatus.COMPLETED
                        measuring(0.06f, lastPing, true)
                    }
                ) { p ->
                    if (env.isWiFi && wifiStageStatus == WifiStageStatus.MEASURING) {
                        wifiStageStatus = WifiStageStatus.COMPLETED
                    }
                    // CheckProgress com RTT é uma resposta válida já correlacionada (`ProbeProgress.Received`).
                    val ping = p.latestPingMs
                    if (ping != null) {
                        lastPing = ping
                        val restMedian = if (p.phase == CheckPhase.REST) {
                            synchronized(restRtts) { restRtts.add(ping); restRtts.sorted() }.let { sorted ->
                                val mid = sorted.size / 2
                                if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
                            }
                        } else null
                        // Como no site: cada resposta real sai de "Você", chega e volta; o rótulo mostra a mediana do repouso.
                        onRouteMapThread {
                            if (measurementGeneration.get() == sessionGen) {
                                probe(ping)
                                if (restMedian != null) updateSelectedMs(restMedian)
                            }
                        }
                    }
                    measuring(p.ratio, lastPing, p.phase == CheckPhase.REST)
                }

                // Conexão que caiu no meio (watchdog) é cancelamento por integridade, não veredito.
                if (result.abortReason != null) {
                    trackInconclusive("insufficient_responses")
                    cancelledScreen(CancelReason.POOR_QUALITY)
                    return@launch
                }

                // Decisão 160 (achado do Camillo/Renan): quando o jogo é ambíguo, o veredito
                // já saiu da régua mais rigorosa (evaluateConservative, no CheckOrchestrator).
                // As métricas de detalhe/histórico precisam vir da MESMA régua, não sempre do
                // perfil "principal" — senão a manchete é conservadora mas o número técnico
                // salvo no histórico conta a história do perfil mais leniente.
                val metricsProfileId = selectedContext.candidateProfileIds
                    ?.firstOrNull { candidate ->
                        com.lagcheck.domain.rules.GameReadinessEvaluator.evaluate(
                            result.restSamples, result.loadSamples, candidate
                        ).verdict == result.assessment.verdict
                    }
                    ?: selectedContext.profileId
                val deepCheckResult = com.lagcheck.domain.rules.DeepCheckEvaluator.evaluate(
                    restSamples = result.restSamples,
                    loadSamples = result.loadSamples,
                    profile = metricsProfileId
                )
                val completedDeepCheck = deepCheckResult as? com.lagcheck.domain.rules.DeepCheckEvaluation.Completed
                val metrics = completedDeepCheck?.result?.metrics

                val evaluation = ReadinessPresenter.present(
                    assessment = result.assessment,
                    language = readinessLanguage(),
                    platform = platform,
                    connectionType = connectionType,
                    declaredExternalLink = declaredExternalLink,
                    destinationName = if (selectedContext.routeKind == com.lagcheck.catalog.RouteKind.GAME_OWNED) {
                        gameServerLabel()
                    } else trf("%s · rota regional de referência", regionLabel),
                    confidence = selectedContext.confidence,
                    latencySeries = result.latencySeries,
                    radio = radioSnapshot,
                    regionLabel = regionLabel,
                    // Onde a fase sob carga começa na série. Sem carga medida, não há trecho "sob carga" para rotular.
                    loadStartIndex = if (result.loadMeasured) result.restSamples.count { it.isValidResponse } else null,
                    metrics = metrics
                )

                // Um resultado final, inclusive inconclusivo por amostra insuficiente,
                // entra no ritual. Cancelamentos e troca de rede retornam antes daqui.
                historyRepository.recordCheck(
                    game = targetGame,
                    evaluation = evaluation,
                    profileRuleVersion = selectedContext.profileRuleVersion,
                    regionId = selectedContext.regionId,
                    observedNetwork = radioSnapshot?.transportType?.name,
                    validResponseCount = result.restSamples.count { it.isValidResponse }
                )
                // O widget só recebe um resultado conclusivo com p50 real e a arte local do catálogo Android.
                if (evaluation.verdict != GameReadinessVerdict.INCONCLUSIVE) {
                    historyRepository.history.value.firstOrNull()?.let { item ->
                        WidgetSnapshotStore(getApplication()).save(targetGame, item, regionLabel)
                    }
                } else {
                    WidgetSnapshotStore(getApplication()).clear()
                }

                // Decisão 77: Sistema Unificado de Avaliação In-App (Google Play In-App Review)
                // Disparo de delight oportuno: estritamente veredito READY, 3 checks acumulados e cancelável se sair da tela/background
                if (evaluation.verdict == GameReadinessVerdict.READY) {
                    val shouldPrompt = reviewPromptCoordinator.recordMeasurementCompleted(GameReadinessVerdict.READY)
                    if (shouldPrompt) {
                        reviewPromptJob?.cancel()
                        reviewPromptJob = viewModelScope.launch {
                            kotlinx.coroutines.delay(1500)
                            if (_currentScreen.value is Screen.Verdict) {
                                reviewPromptCoordinator.recordPromptPresented()
                                _reviewPromptTrigger.send(Unit)
                            }
                        }
                    }
                }

                if (evaluation.verdict == GameReadinessVerdict.INCONCLUSIVE) {
                    trackInconclusive("insufficient_samples")
                } else {
                    completedDeepCheck?.result?.restResult?.resultClass?.analyticsValue()
                        ?.let(::trackCompletion)
                        ?: trackInconclusive("missing_result_class")
                }
                telemetry.verdictViewed(targetGame.id, platformEnum, evaluation.verdict)
                val duelChallenger = activeDuelChallenger
                if (duelChallenger != null && evaluation.verdict != GameReadinessVerdict.INCONCLUSIVE) {
                    val myNick = preferencesRepository.getGamerNick()
                    val opponent = HostDuelPayload(
                        gameId = targetGame.id,
                        regionId = selectedContext.regionId,
                        p50Ms = evaluation.pingMs ?: 0.0,
                        packetLossPercent = evaluation.packetLossPercentage ?: 0.0,
                        jitterMs = evaluation.jitterMs ?: 0.0,
                        verdict = evaluation.verdict,
                        challengerNick = myNick
                    )
                    _lastDuelResolution.value = duelChallenger to opponent
                    activeDuelChallenger = null
                    _currentScreen.value = Screen.HostDuelVersus(duelChallenger, opponent, targetGame.name)
                } else {
                    activeDuelChallenger = null
                    _currentScreen.value = Screen.Verdict(
                        game = targetGame,
                        evaluation = evaluation,
                        routeRegionId = selectedContext.regionId,
                        validResponseCount = result.restSamples.count { it.isValidResponse },
                        totalResponseCount = result.restSamples.size.takeIf { it > 0 },
                        wifiReading = result.wifiReading,
                        isWiFiConnection = env.isWiFi
                    )
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                trackInconclusive("measurement_error")
                cancelledScreen(CancelReason.UNAVAILABLE)
            } finally {
                if (measurementGeneration.get() == sessionGen) {
                    pathWatcher.stop()
                }
            }
        }
    }

    /**
     * Leitura rápida de 20 s (Decisão 168): orçamento monotônico desde o início autorizado incluindo preparo
     * regional, apenas UDP real em repouso, sem carga, sem veredito Ranked/score, sem histórico/ads/analytics.
     */
    private fun executeQuickCheck(
        sessionGen: Int,
        targetGame: CatalogGame,
        platform: String,
        connectionType: String,
        radioSnapshot: RadioTelemetrySnapshot?
    ) {
        val startedAtNanos = System.nanoTime()
        val env = environmentOf(radioSnapshot)
        _currentScreen.value = Screen.RegionalSelection(targetGame, platform, connectionType, isConfirming = true, mode = CheckMode.QUICK)
        routeMap.reset()
        resolveRouteUser()

        measurementJob = viewModelScope.launch {
            val job = this.coroutineContext[Job]
            fun cancelledScreen(reason: CancelReason) {
                if (measurementGeneration.get() == sessionGen) {
                    _currentScreen.value = Screen.Measurement(
                        game = targetGame,
                        platform = platform,
                        connectionType = connectionType,
                        isCancelled = true,
                        showMobileDataConsent = false,
                        cancelReason = reason,
                        mode = CheckMode.QUICK
                    )
                }
            }

            pathWatcher.start {
                viewModelScope.launch {
                    if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                        val wasSelectingRegion = _currentScreen.value is Screen.RegionalSelection
                        measurementGeneration.incrementAndGet()
                        job.cancel()
                        pathWatcher.stop()
                        if (wasSelectingRegion) {
                            _currentScreen.value = Screen.Home
                        } else {
                            _currentScreen.value = Screen.Measurement(
                                game = targetGame,
                                platform = platform,
                                connectionType = connectionType,
                                isCancelled = true,
                                showMobileDataConsent = false,
                                cancelReason = CancelReason.NETWORK_CHANGED,
                                mode = CheckMode.QUICK
                            )
                        }
                    }
                }
            }

            var setupFailure: RegionalFailureReason? = null
            var resolvedRegionLabel = referenceRegionLabel()
            var destinationLabel = ""
            var selectedRegionId: String? = null
            val quickRtts = mutableListOf<Double>()
            var lastPing: Double? = null

            try {
                val quickResult = quickOrchestrator.run(
                    env = env,
                    startedAtNanos = startedAtNanos,
                    prepareRegional = prepare@{
                        val payload = currentCatalog()
                        if (payload == null) {
                            setupFailure = RegionalFailureReason.CATALOG_UNAVAILABLE
                            return@prepare null
                        }
                        val igdbClassification = igdbClassifications[targetGame.id]
                        val isGameOwnedRoute: Boolean
                        val regionalSnapshot = if (igdbClassification != null) {
                            isGameOwnedRoute = false
                            MeasurementPlanner.planRegionalAutomaticIgdb(payload, targetGame.id, igdbClassification, platform)
                        } else {
                            val regionalPlan = MeasurementPlanner.planRegionalAutomatic(payload, targetGame.id, platform, routePreflight)
                            isGameOwnedRoute = regionalPlan?.isGameOwned == true
                            regionalPlan?.snapshot
                        }
                        if (regionalSnapshot == null || regionalSnapshot.candidates.isEmpty()) {
                            setupFailure = RegionalFailureReason.NO_CANDIDATES
                            return@prepare null
                        }
                        val prefRegion = preferencesRepository.manualRegionId.value
                            ?.takeIf { id -> !isGameOwnedRoute && id != "automatic" && regionalSnapshot.candidates.any { it.regionId == id } }
                        val decision = try {
                            regionalPreReadCoordinator.select(regionalSnapshot, prefRegion)
                        } catch (e: Exception) {
                            if (e is kotlinx.coroutines.CancellationException) throw e
                            com.lagcheck.domain.rules.RegionalSelectionDecision.Inconclusive(
                                com.lagcheck.domain.rules.RegionalSelectionInconclusiveReason.NO_VIABLE_REGIONAL_CANDIDATE
                            )
                        }
                        if (decision is com.lagcheck.domain.rules.RegionalSelectionDecision.Inconclusive) {
                            return@prepare null
                        }
                        val selectedContext = (decision as com.lagcheck.domain.rules.RegionalSelectionDecision.Selected).result.selected.resolvedContext
                        selectedRegionId = selectedContext.regionId
                        resolvedRegionLabel = payload.regions.firstOrNull { it.id == selectedContext.regionId }
                            ?.label?.get(readinessLanguage().catalogLabelKey())
                            ?.takeIf { it.isNotBlank() && it != selectedContext.regionId }
                            ?: referenceRegionLabel()
                        destinationLabel = if (selectedContext.routeKind == com.lagcheck.catalog.RouteKind.GAME_OWNED) {
                            gameServerLabel()
                        } else {
                            resolvedRegionLabel
                        }
                        routeMap.selectRegion(selectedContext.regionId)
                        routeMap.updateSelectedMs(null)
                        if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                            _currentScreen.value = Screen.Measurement(
                                game = targetGame,
                                platform = platform,
                                connectionType = connectionType,
                                progressRatio = 0.04f,
                                currentPingMs = null,
                                isPhaseRest = true,
                                isCancelled = false,
                                showMobileDataConsent = false,
                                destinationName = destinationLabel,
                                routeRegionId = selectedContext.regionId,
                                mode = CheckMode.QUICK,
                                wifiStageStatus = if (env.isWiFi) WifiStageStatus.MEASURING else WifiStageStatus.NOT_WIFI
                            )
                        }
                        selectedContext
                    }
                ) { p ->
                    if (measurementGeneration.get() == sessionGen && job?.isActive == true) {
                        val ping = p.latestPingMs
                        if (ping != null) {
                            lastPing = ping
                            val median = synchronized(quickRtts) {
                                quickRtts.add(ping)
                                val sorted = quickRtts.sorted()
                                val mid = sorted.size / 2
                                if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
                            }
                            onRouteMapThread {
                                if (measurementGeneration.get() == sessionGen) {
                                    probe(ping)
                                    updateSelectedMs(median)
                                }
                            }
                        }
                        val wifiDone = !env.isWiFi || p.stage != QuickCheckStage.WIFI
                        _currentScreen.value = Screen.Measurement(
                            game = targetGame,
                            platform = platform,
                            connectionType = connectionType,
                            progressRatio = p.ratio.coerceIn(0.04f, 1f),
                            currentPingMs = lastPing,
                            isPhaseRest = true,
                            isCancelled = false,
                            showMobileDataConsent = false,
                            destinationName = destinationLabel,
                            routeRegionId = p.regionId ?: selectedRegionId,
                            mode = CheckMode.QUICK,
                            wifiStageStatus = when {
                                !env.isWiFi -> WifiStageStatus.NOT_WIFI
                                wifiDone -> WifiStageStatus.COMPLETED
                                else -> WifiStageStatus.MEASURING
                            },
                            wifiReading = p.wifiReading
                        )
                    }
                }

                if (measurementGeneration.get() != sessionGen) return@launch
                val failure = setupFailure
                if (failure != null) {
                    _currentScreen.value = Screen.RegionalSelection(
                        game = targetGame,
                        platform = platform,
                        connectionType = connectionType,
                        isConfirming = false,
                        failureReason = failure
                    )
                    return@launch
                }

                _currentScreen.value = Screen.QuickResult(
                    game = targetGame,
                    platform = platform,
                    connectionType = connectionType,
                    routeRegionId = quickResult.context?.regionId ?: selectedRegionId,
                    regionLabel = resolvedRegionLabel,
                    routeReading = quickResult.routeReading,
                    wifiReading = quickResult.wifiReading,
                    isWiFi = env.isWiFi,
                )
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                cancelledScreen(CancelReason.UNAVAILABLE)
            } finally {
                if (measurementGeneration.get() == sessionGen) {
                    pathWatcher.stop()
                }
            }
        }
    }

    private fun readinessLanguage(): ReadinessLanguage = language.value.toAppLanguage()

    /** Nome da região no idioma do app, para os rótulos do mapa de medição (sem expor identificadores internos). */
    fun routeRegionName(regionId: String): String =
        _catalogPayload.value?.regions?.firstOrNull { it.id == regionId }
            ?.label?.get(readinessLanguage().catalogLabelKey())?.takeIf { it.isNotBlank() && it != regionId }
            ?: referenceRegionLabel()

    private fun referenceRegionLabel(): String = when (readinessLanguage()) {
        ReadinessLanguage.PT_BR -> "Região de referência"
        ReadinessLanguage.EN -> "Reference region"
        ReadinessLanguage.ES -> "Región de referencia"
    }

    /** Sem host/porta na UI: só a distinção entre servidor de jogo (rota própria validada) e referência regional. */
    private fun gameServerLabel(): String = when (readinessLanguage()) {
        ReadinessLanguage.PT_BR -> "Servidor de jogo"
        ReadinessLanguage.EN -> "Game server"
        ReadinessLanguage.ES -> "Servidor de juego"
    }

    /** Chave do idioma nos rótulos de região do catálogo (`pt-BR`, `en`, `es`). */
    private fun ReadinessLanguage.catalogLabelKey(): String = when (this) {
        ReadinessLanguage.PT_BR -> "pt-BR"
        ReadinessLanguage.EN -> "en"
        ReadinessLanguage.ES -> "es"
    }

    /** Fechar o app ou ir para segundo plano durante a medição descarta o resultado parcial. */
    fun onAppBackgrounded() {
        reviewPromptJob?.cancel()
        reviewPromptJob = null
        val screen = _currentScreen.value
        if (activeAnalyticsMeasurement != null) trackCancellation("background")
        if (screen is Screen.Measurement && !screen.isCancelled && !screen.showMobileDataConsent) {
            cancelActiveSession()
            _currentScreen.value = screen.copy(isCancelled = true, cancelReason = CancelReason.BACKGROUND)
        } else if (screen is Screen.RegionalSelection && screen.isConfirming) {
            cancelActiveSession()
            _currentScreen.value = Screen.Home
        }
    }

    fun cancelCheck() {
        val screen = _currentScreen.value
        if (screen is Screen.Measurement && screen.showMobileDataConsent) {
            productAnalytics.track(
                ProductAnalyticsEvent.MobileDataConsentAction(
                    screen.game.id,
                    analyticsPlatform(screen.platform),
                    "declined"
                )
            )
        }
        trackCancellation("user_cancelled")
        cancelActiveSession()
        _currentScreen.value = Screen.Home
    }

    fun retryCheck() {
        val mode = (_currentScreen.value as? Screen.Measurement)?.mode ?: defaultCheckMode.value
        nextStartIsRetest = (mode == CheckMode.COMPLETE)
        startCheck(_selectedGame.value, _selectedPlatform.value, _selectedConnectionType.value, _declaredExternalLink.value, mode = mode)
    }

    /** Chamado pela tela já composta: não confunde navegar com resultado visto. */
    fun onResultViewed(game: CatalogGame, evaluation: GameReadinessEvaluation) {
        productAnalytics.track(
            ProductAnalyticsEvent.ResultViewed(
                gameId = game.id,
                gamePlatform = analyticsPlatform(_selectedPlatform.value),
                resultClass = evaluation.verdict.name.lowercase()
            )
        )
    }

    private fun startAnalyticsMeasurement(
        gameId: String,
        platform: String,
        networkType: String,
        regionId: String,
        isRetest: Boolean
    ) {
        val measurement = ActiveAnalyticsMeasurement(gameId, platform, networkType, regionId, SystemClock.elapsedRealtime())
        activeAnalyticsMeasurement = measurement
        productAnalytics.track(ProductAnalyticsEvent.LagcheckStarted(gameId, platform, networkType, regionId))
        if (isRetest) productAnalytics.track(ProductAnalyticsEvent.RetestStarted(gameId, platform))
    }

    private fun trackCompletion(resultClass: String) {
        val measurement = activeAnalyticsMeasurement ?: return
        activeAnalyticsMeasurement = null
        productAnalytics.track(
            ProductAnalyticsEvent.LagcheckCompleted(
                measurement.gameId,
                measurement.gamePlatform,
                measurement.networkType,
                measurement.regionId,
                resultClass,
                (SystemClock.elapsedRealtime() - measurement.startedAtElapsedRealtime) / 1_000
            )
        )
    }

    private fun trackInconclusive(reason: String) {
        val measurement = activeAnalyticsMeasurement ?: return
        activeAnalyticsMeasurement = null
        productAnalytics.track(ProductAnalyticsEvent.LagcheckInconclusive(
            measurement.gameId, measurement.gamePlatform, measurement.networkType, measurement.regionId, reason
        ))
    }

    private fun trackCheckSetupInconclusive(game: CatalogGame, platform: String, reason: String) {
        productAnalytics.track(
            ProductAnalyticsEvent.CheckSetupInconclusive(game.id, analyticsPlatform(platform), reason)
        )
    }

    private fun currentCancellationStage(): String = when (val s = _currentScreen.value) {
        is Screen.RegionalSelection -> "preread"
        is Screen.Measurement -> when {
            s.showMobileDataConsent -> "consent"
            s.isPhaseRest -> "rest"
            else -> "load"
        }
        else -> "unknown"
    }

    private fun trackCancellation(reason: String, stage: String = currentCancellationStage()) {
        val measurement = activeAnalyticsMeasurement ?: return
        activeAnalyticsMeasurement = null
        productAnalytics.track(ProductAnalyticsEvent.LagcheckCancelled(
            measurement.gameId, measurement.gamePlatform, measurement.networkType, measurement.regionId, reason, stage
        ))
    }

    fun onDetailsViewed(game: CatalogGame, evaluation: GameReadinessEvaluation) {
        val platform = analyticsPlatform(evaluation.platform)
        productAnalytics.track(
            ProductAnalyticsEvent.DetailsViewed(game.id, platform, evaluation.verdict.name.lowercase())
        )
        if (evaluation.recommendations.isNotEmpty()) {
            productAnalytics.track(
                ProductAnalyticsEvent.RecommendationsViewed(game.id, platform, evaluation.recommendations.size)
            )
        }
    }

    fun onResultShared(game: CatalogGame, platform: String, channel: String) {
        productAnalytics.track(
            ProductAnalyticsEvent.ResultShared(game.id, analyticsPlatform(platform), channel)
        )
    }

    fun onReviewPromptRequested() {
        productAnalytics.track(ProductAnalyticsEvent.ReviewPromptRequested)
    }

    fun onReviewPromptLaunched() {
        productAnalytics.track(ProductAnalyticsEvent.ReviewPromptLaunched)
    }

    private fun analyticsNetworkType(radio: RadioTelemetrySnapshot?): String = when (radio?.transportType) {
        RadioTelemetrySnapshot.TransportType.WIFI -> "wifi"
        RadioTelemetrySnapshot.TransportType.CELLULAR -> "cellular"
        RadioTelemetrySnapshot.TransportType.ETHERNET -> "other"
        else -> "other"
    }

    private fun analyticsPlatform(platform: String): String =
        com.lagcheck.android.analytics.analyticsGamePlatform(platform)

    private fun languageCodeForAnalytics(language: String): String = when (language.toAppLanguage()) {
        ReadinessLanguage.PT_BR -> "pt_br"
        ReadinessLanguage.EN -> "en"
        ReadinessLanguage.ES -> "es"
    }

    private fun com.lagcheck.domain.model.ResultClass.analyticsValue(): String = when (this) {
        com.lagcheck.domain.model.ResultClass.EXCELLENT -> "excellent"
        com.lagcheck.domain.model.ResultClass.GREAT -> "great"
        com.lagcheck.domain.model.ResultClass.UNSTABLE -> "unstable"
        com.lagcheck.domain.model.ResultClass.LAG_RISK -> "lagRisk"
    }

    override fun onCleared() {
        pathWatcher.stop()
        super.onCleared()
    }

    fun openLatestResult() {
        val check = latestCheck.value ?: return
        productAnalytics.track(
            ProductAnalyticsEvent.HistoryCheckOpened(
                check.gameId,
                analyticsPlatform(check.platform),
                check.verdict.name.lowercase()
            )
        )
        _currentScreen.value = Screen.HistoryDetails(check, fromHome = true)
    }

    fun openCheckDetails(check: CheckHistoryItem) {
        productAnalytics.track(
            ProductAnalyticsEvent.HistoryCheckOpened(
                check.gameId,
                analyticsPlatform(check.platform),
                check.verdict.name.lowercase()
            )
        )
        _currentScreen.value = Screen.HistoryDetails(check)
    }
}
