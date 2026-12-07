import SwiftUI
import CoreSpotlight
import Network
import UIKit
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

/// Casca da jornada de medição: hospeda Home, Histórico e Configurações na mesma
/// `NavigationStack`, e mantém o estado compartilhado que as features de
/// Home, Game/Measurement, Result, Status e Histórico consultam por extensão
/// (ver `Features/` neste alvo). Cada tela vive no seu próprio arquivo; este
/// arquivo concentra somente orquestração: estado, ciclo de vida e navegação.
struct QuickCheckFeatureView: View {
    @Environment(\.scenePhase) var scenePhase
    @Environment(\.accessibilityReduceTransparency) var reduceTransparency
    @Environment(\.accessibilityReduceMotion) var reduceMotion
    @Environment(\.locale) var locale
    @State var presentation: QuickCheckPresentation = .context
    @State var coordinator: MeasurementSessionCoordinator
    @State var partialSamples: [ProbeSample] = []
    @State var completedEntry: MeasurementHistoryEntry?
    @State var history: [MeasurementHistoryEntry] = []
    @State var showingDetails = false
    @State var destination: AppDestination = .home
    @State var selectedTab: AppTab = {
        let arguments = ProcessInfo.processInfo.arguments
        if arguments.contains("-ui-fixture-games-tab") { return .games }
        if arguments.contains("-ui-fixture-history-tab") { return .history }
        if arguments.contains("-ui-fixture-settings-tab") { return .settings }
        return .home
    }()
    /// A aba Jogos continua sendo um destino principal da tab bar. Quando a
    /// própria Home a abre como próximo passo, porém, oferecemos retorno
    /// explícito à Home sem criar uma segunda NavigationStack ou uma barra
    /// manual concorrendo com a barra nativa.
    @State var gamesReturnToHome = false
    @State var showingFavoritesSheet = false
    @State var deepCheckDestination: DeepCheckDestination?
    @State var showingRegionalSelection = false
    /// Mapa de medição compartilhado entre a escolha do servidor e o Check, como no site.
    @State var routeMap = RouteMapController()
    /// Mapa estático de fundo do Hero na Home (centralizado na localização do usuário até haver rota medida).
    @State var homeHeroRouteMap = RouteMapController(animate: false, focusUserWhenUnselected: true)
    @State var manualRegionID: String?
    /// `nil` até o usuário escolher explicitamente um jogo (toque na vitrine
    /// ou reteste). Sem escolha explícita e com histórico, a Home não define
    /// um jogo "pronto para medir" sozinha — ver `effectiveGameID`.
    @State var selectedGameID: String?
    @State var selectedRegionalContext: ResolvedMeasurementContext?
    @State var regionalPresentation: RegionalSelectionPresentation = .confirming
    @State var gameQuery = ""
    @State var isGameSearchExpanded = false
    @State var selectedCategory: CatalogCategory = .all
    @State var selectedPlatforms: Set<Platform> = []
    @State var evaluatedScores: [String: MeasurementEvaluation] = [:]
    @State var isBackgroundMeasuring = false
    @State var backgroundMeasurementFailed = false
    @State var selectedGameForDetails: CatalogMeasurementJourney.Game?
    /// Cartões também participam de rolagem. O Check só parte após a ação
    /// explícita da confirmação, evitando uma medição por toque acidental.
    @State var pendingCatalogGame: CatalogMeasurementJourney.Game?
    @State private var confirmedCheck: (CatalogMeasurementJourney.Game, CheckMode)?
    @AppStorage(CheckMode.preferenceKey) var preferredMode: CheckMode = .complete
    /// Contexto escolhido para uma nova leitura. No reteste ele preserva a
    /// plataforma e o vínculo externo declarados, mas nunca reutiliza a rota
    /// histórica: a região é resolvida novamente pelo catálogo atual.
    @State var requestedMeasurementContext: GameContext?
    @State var liveNetworkSignal: LiveNetworkSignal = LiveNetworkSignal()
    @State var showingCockpit = false
    @State var pendingIncomingDuel: HostDuelPayload? = nil
    @State var showingDuelInvitation = false
    @AppStorage(AppLocalization.selectedLanguageKey) var selectedLanguage: String = AppLanguage.system.rawValue
    @ObservedObject var favoritesStore = FavoriteGamesStore.shared
    @State private var hasTrackedAppOpen = false
    @State private var artworkLoaderReady = false
    /// A descoberta expandida é local. Não esperar uma busca remota mantém a
    /// biblioteca utilizável offline e evita tráfego enquanto a pessoa digita.
    @State private var expandedReady = false
    @State var expandedCatalogEntries: [IgdbCatalogEntry] = []
    @State var expandedCatalogGames: [CatalogMeasurementJourney.Game] = []
    @State private var expandedCatalogClassifications: [String: IgdbProfileClassification] = [:]

    let historyRepository: any MeasurementHistoryRepository
    let regionalPreferenceRepository: any RegionalPreferenceRepository
    let remoteCatalog: RemoteCatalogPayload?
    let usesCatalogFallback: Bool
    let usesUIFixture: Bool
    let appConfiguration: NolaggyAppConfiguration
    let analyticsTracker: any AnalyticsTracker
    private let expandedCatalogRepository: IgdbExpandedCatalogRepository

    /// Jogo efetivamente relevante agora: a escolha explícita do usuário, ou,
    /// só na ausência de qualquer histórico (primeiro uso), o primeiro jogo do
    /// catálogo — para que a primeira abertura ainda tenha um caminho rápido.
    /// Com histórico e sem escolha explícita, a Home não compete consigo
    /// mesma: a última medição é a única oferta primária.
    var effectiveGameID: String? {
        selectedGameID ?? (history.isEmpty ? availableGames.first?.id : nil)
    }

    var context: GameContext? {
        if effectiveGameID == GameContext.genericGamingID {
            let market = remoteCatalog.map { CatalogMeasurementJourney.resolvedMarket(in: $0) } ?? "BR"
            return GameContext.genericGaming(market: market, platform: .iphone, declaredExternalLink: nil)
        }
        return availableGames.first(where: { $0.id == effectiveGameID })?.context
    }

    init(
        historyRepository: any MeasurementHistoryRepository = NoopMeasurementHistoryRepository(),
        regionalPreferenceRepository: any RegionalPreferenceRepository = NoopRegionalPreferenceRepository(),
        remoteCatalog: RemoteCatalogPayload? = nil,
        usesCatalogFallback: Bool = false,
        appConfiguration: NolaggyAppConfiguration = NolaggyAppConfiguration(),
        analyticsTracker: any AnalyticsTracker = NoopAnalyticsTracker()
    ) {
        self.historyRepository = historyRepository
        self.regionalPreferenceRepository = regionalPreferenceRepository
        self.remoteCatalog = remoteCatalog
        self.usesCatalogFallback = usesCatalogFallback
        self.appConfiguration = appConfiguration
        self.analyticsTracker = analyticsTracker
        expandedCatalogRepository = IgdbExpandedCatalogRepository()
        let measuringFixture = UITestFixtures.isEnabled("-ui-fixture-measuring")
        let inconclusiveFixture = UITestFixtures.isEnabled("-ui-fixture-inconclusive-history")
        let validResultFixture = UITestFixtures.isEnabled(UITestFixtures.launchArgument)
        usesUIFixture = validResultFixture || inconclusiveFixture
        let fixture = validResultFixture ? UITestFixtures.validEntry : nil

        let initialPresentation: QuickCheckPresentation
        let initialCompletedEntry: MeasurementHistoryEntry?
        let initialHistory: [MeasurementHistoryEntry]
        let initialPartialSamples: [ProbeSample]
        let initialSelectedRegionalContext: ResolvedMeasurementContext?

        if inconclusiveFixture {
            let entry = UITestFixtures.inconclusiveEntry
            initialPresentation = .context
            initialCompletedEntry = entry
            initialHistory = [entry]
            initialPartialSamples = []
            initialSelectedRegionalContext = entry.resolvedContext
        } else if let fixture {
            initialPresentation = .result(fixture.result!)
            initialCompletedEntry = fixture
            initialHistory = [fixture]
            initialPartialSamples = UITestFixtures.validSamples
            initialSelectedRegionalContext = fixture.resolvedContext
        } else if measuringFixture {
            initialPresentation = .measuring
            initialCompletedEntry = nil
            initialHistory = []
            initialPartialSamples = []
            initialSelectedRegionalContext = nil
        } else {
            initialPresentation = .context
            initialCompletedEntry = nil
            initialHistory = []
            initialPartialSamples = []
            initialSelectedRegionalContext = nil
        }

        _presentation = State(initialValue: initialPresentation)
        _completedEntry = State(initialValue: initialCompletedEntry)
        _history = State(initialValue: initialHistory)
        _partialSamples = State(initialValue: initialPartialSamples)
        // Uma entrada preserva o contexto resolvido que produziu seu score.
        // A fixture de resultado precisa mantê-lo também para que a jornada
        // Quick resultado → Deep use o mesmo contexto, não um catálogo inferido.
        _selectedRegionalContext = State(initialValue: initialSelectedRegionalContext)
        _coordinator = State(initialValue: MeasurementSessionCoordinator(
            transport: MeasurementTransportFactory.quickCheckTransport(),
            pathObserver: MeasurementTransportFactory.pathObserver(),
            historyRepository: historyRepository
        ))
    }

    @AppStorage(GamingWelcome.preferenceKey) private var sawWelcome = false
    @State private var deferredURL: URL?

    var body: some View {
        Group {
            if !sawWelcome && !GamingWelcome.bypassForFixture {
                GamingWelcome { sawWelcome = true }
            } else {
                mainJourney
                    .task {
                        IOSAdConsent.shared.updateForLaunchOrForeground()
                        // A atualização é complementar. URL de entrada, onboarding e
                        // medição nunca aguardam a rede do catálogo.
                        let local = await expandedCatalogRepository.loadLocal()
                        await applyExpandedCatalog(local.results)
                        expandedReady = true
                        if let url = deferredURL {
                            deferredURL = nil
                            handleIncomingURL(url)
                        }
                        if !usesUIFixture, let updated = await expandedCatalogRepository.syncIfNewer(than: local) {
                            await applyExpandedCatalog(updated.results)
                        }
                    }
            }
        }
        .onOpenURL(perform: receiveURL)
        .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { userActivity in
            guard let url = userActivity.webpageURL else { return }
            receiveURL(url)
        }
        .onContinueUserActivity(CSSearchableItemActionType) { userActivity in
            guard let identifier = userActivity.userInfo?[CSSearchableItemActivityIdentifier] as? String else { return }
            let prefix = "lagcheck.game."
            if identifier.hasPrefix(prefix) {
                let gameID = String(identifier.dropFirst(prefix.count))
                let encodedID = gameID.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? gameID
                if let url = URL(string: "lagcheck://check?game=\(encodedID)") {
                    receiveURL(url)
                }
            }
        }
    }

    @MainActor
    private func applyExpandedCatalog(_ entries: [IgdbCatalogEntry]) async {
        let market = remoteCatalog.map { CatalogMeasurementJourney.resolvedMarket(in: $0) } ?? "BR"
        let projection = await Task.detached {
            Self.projectExpandedCatalog(entries: entries, market: market)
        }.value
        expandedCatalogEntries = entries
        expandedCatalogGames = projection.games
        expandedCatalogClassifications = projection.classifications
    }

    nonisolated private static func projectExpandedCatalog(
        entries: [IgdbCatalogEntry],
        market: String
    ) -> (games: [CatalogMeasurementJourney.Game], classifications: [String: IgdbProfileClassification]) {
        var games: [CatalogMeasurementJourney.Game] = []
        var classifications: [String: IgdbProfileClassification] = [:]
        for entry in entries {
            let classification = entry.profileClassification
            let id = "igdb-\(entry.igdbId)"
            classifications[id] = classification
            let profileID = classification.primaryProfile.flatMap(QualityProfileID.init(rawValue:))
                ?? classification.candidateProfiles.compactMap(QualityProfileID.init(rawValue:)).first
            guard classification.eligible,
                  let profileID,
                  let platform = IgdbExpandedCatalogRepository.preferredPlatform(for: entry) else { continue }
            games.append(CatalogMeasurementJourney.Game(
                id: id,
                name: entry.name,
                context: GameContext(gameID: id, market: market, platform: platform),
                profileID: profileID,
                igdbArtworkCandidates: entry.artworkCandidates.map {
                    RemoteCatalogArtworkCandidate(source: $0.source, url: $0.url)
                }
            ))
        }
        return (games, classifications)
    }

    private func receiveURL(_ url: URL) {
        if !expandedReady || (!sawWelcome && !GamingWelcome.bypassForFixture) {
            if DeepLinkParser.parse(url: url) != nil { deferredURL = url }
        } else {
            handleIncomingURL(url)
        }
    }

    private var mainJourney: some View {
        TabView(selection: $selectedTab) {
            // Tab 1: Início
            NavigationStack {
                measurementJourney
                    .background(NolaggyScreenBackground())
                    .toolbarBackground(.hidden, for: .navigationBar)
                    .toolbarColorScheme(.dark, for: .navigationBar)
                    .navigationDestination(isPresented: $showingRegionalSelection) {
                        RegionalSelectionFeatureView(
                            gameTitle: selectedGameName,
                            routeMap: routeMap,
                            presentation: $regionalPresentation,
                            onRetry: retryRegionalPreRead,
                            onBackOrCancel: cancelRegionalSelection
                        )
                        .onAppear {
                            analyticsTracker.track(.screenViewed(screenName: "regional_selection"))
                        }
                        .toolbar(.hidden, for: .tabBar)
                    }
                    .navigationDestination(item: $selectedGameForDetails) { game in
                        GameDetailView(
                            game: game,
                            scoreState: scoreState(for: game),
                            evaluation: evaluatedScores[game.id],
                            resolvedContext: resolveGameContext(game),
                            gameHistory: history.filter { $0.resolvedContext.context.gameID == game.id },
                            onStartDeepCheck: {
                                startCheckDirectly(for: game)
                            },
                            onOpenHistory: {
                                selectedGameForDetails = nil
                                selectedTab = .history
                            },
                            analyticsTracker: analyticsTracker
                        )
                    }
            }
            .tabItem {
                Label(LocalizedStringKey("navigation.home"), systemImage: "house.fill")
            }
            .tag(AppTab.home)

            // Tab 2: Jogos
            NavigationStack {
                gamesCatalogView
                    .background(NolaggyScreenBackground())
                    .toolbarBackground(.hidden, for: .navigationBar)
                    .toolbarColorScheme(.dark, for: .navigationBar)
                    .navigationDestination(item: $selectedGameForDetails) { game in
                        GameDetailView(
                            game: game,
                            scoreState: scoreState(for: game),
                            evaluation: evaluatedScores[game.id],
                            resolvedContext: resolveGameContext(game),
                            gameHistory: history.filter { $0.resolvedContext.context.gameID == game.id },
                            onStartDeepCheck: {
                                startCheckDirectly(for: game)
                            },
                            onOpenHistory: {
                                selectedGameForDetails = nil
                                selectedTab = .history
                            },
                            analyticsTracker: analyticsTracker
                        )
                    }
            }
            .tabItem {
                Label(LocalizedStringKey("navigation.games"), systemImage: "gamecontroller.fill")
            }
            .tag(AppTab.games)

            // Tab 3: Histórico. É um destino principal, não uma tela escondida
            // atrás da Home ou de Ajustes.
            NavigationStack {
                historyTabContent
                .background(NolaggyScreenBackground())
                .toolbarBackground(.hidden, for: .navigationBar)
                .toolbarColorScheme(.dark, for: .navigationBar)
            }
            .tabItem {
                Label(LocalizedStringKey("history.title"), systemImage: "clock.arrow.trianglehead.counterclockwise.rotate.90")
            }
            .tag(AppTab.history)

            // Tab 4: Ajustes. Mantém a composição e os controles iOS, sem
            // trazer recursos exclusivos do Android para esta plataforma.
            NavigationStack {
                SettingsView(
                    configuration: appConfiguration,
                    regionCandidates: regionCandidates,
                    manualRegionID: manualRegionID,
                    onSelectRegion: { candidate in
                        selectRegionPreference(candidate)
                        analyticsTracker.track(.referenceRegionChanged(regionID: candidate.id))
                    },
                    deleteHistory: deleteHistory,
                    historyEntryCount: history.count,
                    selectedGameID: selectedGameID,
                    selectedGameName: selectedGameID.flatMap { id in availableGames.first(where: { $0.id == id })?.name },
                    showsBackHeader: false,
                    analyticsTracker: analyticsTracker
                )
                .background(NolaggyScreenBackground())
                .toolbarBackground(.hidden, for: .navigationBar)
                .toolbarColorScheme(.dark, for: .navigationBar)
            }
            .tabItem {
                Label(LocalizedStringKey("navigation.settings"), systemImage: "gearshape.fill")
            }
            .tag(AppTab.settings)
        }
        .tint(NLColor.accentPrimary)
        // Barra opaca para capas claras e textos não vazarem por baixo dela.
        .toolbarBackground(NLColor.backgroundBase, for: .tabBar)
        .toolbarBackground(.visible, for: .tabBar)
        .toolbarColorScheme(.dark, for: .tabBar)
        .preferredColorScheme(.dark)
        .onChange(of: isMeasurementHapticsActive) { _, isActive in
            if !isActive {
                MeasurementHaptics.stop()
            }
        }
        .onChange(of: selectedTab, initial: false) { previousTab, tab in
            analyticsTracker.track(.navigationTabSelected(tabName: tab.rawValue))
            analyticsTracker.track(.screenViewed(screenName: tab.rawValue))
            if previousTab == .games, tab != .games {
                UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
            }
            // Ao sair da aba, uma entrada seguinte pela tab bar volta a ser um
            // destino de nível superior — portanto não herda um "Voltar" de
            // uma abertura anterior feita pela Home.
            if tab != .games {
                gamesReturnToHome = false
            }
            if tab == .home {
                Task { @MainActor in
                    await loadRegionalPreference()
                }
            }
        }
        .onChange(of: scenePhase, initial: false) { _, phase in
            if phase == .active {
                IOSAdConsent.shared.updateForLaunchOrForeground()
                Task { @MainActor in
                    await refreshLiveNetworkSignal()
                    _ = await PreMatchReminderStore.shared.revalidatePermission()
                    guard expandedReady, !usesUIFixture, scenePhase == .active else { return }
                    let local = await expandedCatalogRepository.loadLocal()
                    if let updated = await expandedCatalogRepository.syncIfNewer(than: local) {
                        await applyExpandedCatalog(updated.results)
                    }
                }
            }
            guard phase == .background else { return }
            Task { @MainActor in
                await coordinator.appDidEnterBackground()
                // O Deep Check é descartado ao sair de primeiro plano. Fechar
                // a cobertura devolve a pessoa ao jogo escolhido, sem reter
                // resultado parcial nem deixar uma tela de medição órfã.
                deepCheckDestination = nil
                showingRegionalSelection = false
                let next = QuickCheckPresentationMapper.map(await coordinator.sessionState())
                if next != .measuring {
                    presentation = next
                }
            }
        }
        .task {
            if !hasTrackedAppOpen {
                hasTrackedAppOpen = true
                analyticsTracker.track(.appOpen)
                analyticsTracker.track(.screenViewed(screenName: selectedTab.rawValue))
            }
        }
        .environment(\.artworkDownloadsAllowed, artworkLoaderReady && !showingRegionalSelection && deepCheckDestination == nil && presentation != .measuring && scenePhase == .active)
        .task(id: showingRegionalSelection || deepCheckDestination != nil || presentation == .measuring || scenePhase != .active) {
            artworkLoaderReady = false
            let allowed = !showingRegionalSelection && deepCheckDestination == nil && presentation != .measuring && scenePhase == .active
            await VerifiedRemoteArtworkLoader.shared.setDownloadsEnabled(
                allowed
            )
            guard !Task.isCancelled else { return }
            artworkLoaderReady = allowed
        }
        .task { await loadHistory() }
        .task { await loadRegionalPreference() }
        .task {
            if ProcessInfo.processInfo.arguments.contains("-ui-fixture-games-tab") {
                selectedTab = .games
            }
        }
        .task {
            // Monitora o caminho de rede continuamente e reage a trocas (Wi-Fi, Celular, Offline)
            let stream = AsyncStream<Void> { continuation in
                let monitor = NWPathMonitor()
                let queue = DispatchQueue(label: "com.nolaggy.live-network-signal")
                monitor.pathUpdateHandler = { _ in
                    continuation.yield()
                }
                continuation.onTermination = { @Sendable _ in
                    monitor.cancel()
                }
                monitor.start(queue: queue)
            }
            for await _ in stream {
                await refreshLiveNetworkSignal()
            }
        }
        .sheet(isPresented: $showingDetails) {
            if let completedEntry {
                NavigationStack {
                    MeasurementDetailsView(
                        entry: completedEntry,
                        samples: partialSamples,
                        onRetry: { retryFromHistory(completedEntry) }
                    )
                    .onAppear {
                        analyticsTracker.track(.screenViewed(screenName: "technical_details"))
                    }
                }
            }
        }
        .fullScreenCover(item: $deepCheckDestination, onDismiss: { Task { await loadHistory() } }) { destination in
            DeepCheckFeatureView(
                resolvedContext: destination.resolvedContext,
                gameName: destination.gameName,
                igdbArtworkCandidates: destination.igdbArtworkCandidates,
                historyRepository: historyRepository,
                analyticsTracker: analyticsTracker,
                incomingDuel: destination.incomingDuel,
                routeMap: destination.routeMap,
                regionalSnapshotProvider: destination.regionalSnapshotProvider,
                onMeasurementCompleted: { samples, entry in
                    partialSamples = samples
                    if let entry {
                        completedEntry = entry
                    }
                },
                mode: destination.mode
            )
        }
        .sheet(item: $pendingCatalogGame, onDismiss: startConfirmedCheck) { game in
            CheckConfirmationSheet(game: game, mode: preferredMode) { mode in
                confirmedCheck = (game, mode)
                pendingCatalogGame = nil
            }
        }
        .sheet(isPresented: $showingCockpit) {
            NetworkCockpitView()
                .onAppear {
                    analyticsTracker.track(.screenViewed(screenName: "network_cockpit"))
                }
        }
        .sheet(isPresented: $showingDuelInvitation) {
            if let duel = pendingIncomingDuel {
                let targetGame = availableGames.first(where: { $0.id == duel.gameID })
                let gameTitle = targetGame?.name ?? duel.gameID.capitalized
                HostDuelInvitationSheet(
                    duel: duel,
                    gameName: gameTitle,
                    onAccept: {
                        if let targetGame, let resolved = resolveGameContext(targetGame) {
                            openDeepCheck(resolvedContext: resolved, incomingDuel: duel)
                        } else if let firstGame = availableGames.first, let resolved = resolveGameContext(firstGame) {
                            openDeepCheck(resolvedContext: resolved, incomingDuel: duel)
                        }
                    },
                    onDecline: {
                        pendingIncomingDuel = nil
                    }
                )
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: .lagCheckReminderOpened)) { note in
            guard let gameID = note.userInfo?["gameID"] as? String,
                  let game = availableGames.first(where: { $0.id == gameID }) else { return }
            UserDefaults.standard.removeObject(forKey: "pendingPreMatchReminderGameID")
            analyticsTracker.track(.preMatchReminderTriggered(gameID: gameID))
            selectedTab = .home
            selectedGameID = game.id
            presentation = .context
        }
        .onAppear { consumePendingPreMatchReminder() }
        .onChange(of: availableGames.map(\.id), initial: false) { _, ids in
            let reminder = PreMatchReminderStore.shared.value
            if expandedReady, reminder.enabled, let gameID = reminder.gameID, !ids.contains(gameID) { PreMatchReminderStore.shared.disable() }
            consumePendingPreMatchReminder()
        }

    }

    /// Trata chamadas de deep link externas (esquema nativo ou Universal Links).
    /// Suporta:
    /// - `lagcheck://check?game=valorant` ou `https://lagcheck.signallq.com/check?game=valorant`: inicia o teste para o jogo.
    /// - `lagcheck://quicktest`: inicia o teste imediatamente em 1 toque na Home.
    /// - `lagcheck://network`: abre a aba de Dados da Rede (Cockpit).
    /// - `lagcheck://games`: navega para o catálogo de jogos.
    /// - `lagcheck://home`: navega para a tela inicial.
    func handleIncomingURL(_ url: URL) {
        guard let deepLink = DeepLinkParser.parse(url: url) else { return }

        switch deepLink {
        case let .quickCheck(gameID, platform, declaredExternalLink):
            selectedTab = .home
            Task { @MainActor in
                try? await Task.sleep(nanoseconds: 100_000_000)
                if let gameID {
                    if let target = availableGames.first(where: { $0.id == gameID }) {
                        startCheckDirectly(for: target, platform: platform, declaredExternalLink: declaredExternalLink)
                    } else {
                        // Integridade diagnóstica (Decisão 50/76): Jogo desconhecido na URL
                        // NUNCA dispara teste silencioso de outro título; mantém na Home.
                    }
                } else {
                    // Sem parâmetro de jogo: inicia o check padrão da Home
                    startLagCheckFromCTA()
                }
            }
        case .gamesCatalog:
            selectedTab = .games
        case .networkCockpit:
            selectedTab = .home
            showingCockpit = true
        case .home:
            selectedTab = .home
        case let .hostDuel(payload):
            selectedTab = .home
            if !payload.isExpired() {
                pendingIncomingDuel = payload
                showingDuelInvitation = true
            } else if let target = availableGames.first(where: { $0.id == payload.gameID }) {
                selectedGameID = target.id
            }
        }
    }

    private func consumePendingPreMatchReminder() {
        guard let gameID = UserDefaults.standard.string(forKey: "pendingPreMatchReminderGameID"),
              let game = availableGames.first(where: { $0.id == gameID }) else { return }
        UserDefaults.standard.removeObject(forKey: "pendingPreMatchReminderGameID")
        analyticsTracker.track(.preMatchReminderTriggered(gameID: gameID))
        selectedTab = .home; selectedGameID = game.id; presentation = .context
    }

    @ViewBuilder
    var measurementJourney: some View {
        switch presentation {
        case .context:
            contextView
        case .measuring:
            measurementView
        case let .result(result):
            if usesUIFixture {
                CheckCompletoResultView(
                    result: UITestFixtures.validDeepResult,
                    profileID: selectedRegionalContext?.profileID ?? .battleRoyaleCompetitive,
                    gameID: selectedRegionalContext?.context.gameID ?? "fortnite",
                    gameName: selectedGameName == "—" ? "Fortnite" : selectedGameName,
                    platform: .iphone,
                    regionFriendlyName: selectedRegionFriendlyName,
                    regionID: selectedRegionalContext?.regionID ?? "sa-east-1",
                    destinationKind: .regionalReference,
                    isWiFi: true,
                    showDetails: { showingDetails = true },
                    retry: restart,
                    exit: back
                )
                .toolbar(.hidden, for: .tabBar)
            } else {
                resultView(result: result)
            }
        case .inconclusive:
            statusView(kind: .inconclusive)
        case let .cancelled(reason):
            if reason == .poorSampleQuality {
                statusView(kind: .inconclusive)
            } else {
                statusView(kind: .cancelled(reason))
            }
        }
    }

    private var historyTabContent: some View {
        HistoryView(
            entries: history,
            gameName: { entry in gameName(for: entry) },
            catalogGame: catalogGameForHistory,
            retry: { entry in retryFromHistory(entry) },
            returnToHome: { selectedTab = .home },
            chooseGame: { selectedTab = .games },
            showsBackHeader: false,
            deleteHistory: deleteHistory,
            analyticsTracker: analyticsTracker
        )
    }

    private func catalogGameForHistory(_ entry: MeasurementHistoryEntry) -> CatalogMeasurementJourney.Game? {
        availableGames.first(where: { $0.id == entry.resolvedContext.context.gameID })
    }

    var isMeasurementHapticsActive: Bool {
        presentation == .measuring
    }

    @ViewBuilder
    func header(title: LocalizedStringKey?, showsBack: Bool, showsSearch: Bool = false) -> some View {
        if !showsBack {
            NolaggyAppHeader(
                openSettings: { selectedTab = .settings }
            )
        } else {
            NolaggyBackHeader(action: back, accessibilityIdentifier: "measurement-back")
        }
    }

    func localized(_ key: String) -> LocalizedStringKey { LocalizedStringKey(key) }

    func localizedString(_ key: String) -> String { AppLocalization.string(key, comment: "") }

    func milliseconds(_ value: Double?) -> String {
        guard let value else { return "—" }
        return String(Int(value.rounded()))
    }

    func percentage(_ value: Double) -> String {
        "\(Int(value.rounded()))%"
    }

    var regionLanguage: String {
        let ident = locale.identifier.lowercased()
        if ident.hasPrefix("pt") { return "pt-BR" }
        if ident.hasPrefix("es") { return "es" }
        return "en"
    }

    var regionCandidates: [RegionalReferenceCandidate] {
        guard remoteCatalog != nil else { return [] }
        let automatic = RegionalReferenceCandidate(
            id: RegionalPreferenceIdentifiers.automatic,
            label: AppLocalization.string("settings.region.automatic", comment: ""),
            continentKey: nil
        )
        let globalCandidates = GlobalProbeRegistry.allRegions.map { def in
            RegionalReferenceCandidate(
                id: def.id,
                label: def.localizedLabel(for: regionLanguage),
                continentKey: def.continent.localizationKey
            )
        }
        return [automatic] + globalCandidates
    }

    var selectedRegionFriendlyName: String {
        guard let regionID = selectedRegionalContext?.regionID else {
            return AppLocalization.string("quick_check.region.reference")
        }
        return AppLocalization.regionName(regionID)
    }

    var selectedRegionRouteSubtitle: String {
        String(format: AppLocalization.string("quick_check.measuring.region_format %@", comment: ""), selectedRegionFriendlyName)
    }

    func resolveGameContext(
        _ game: CatalogMeasurementJourney.Game,
        platform: Platform? = nil,
        declaredExternalLink: ExternalEquipmentLink? = nil
    ) -> ResolvedMeasurementContext? {
        guard let remoteCatalog else { return nil }

        // 1. Se uma plataforma específica foi solicitada, tenta ela primeiro
        if let platform {
            let context = GameContext(
                gameID: game.id,
                market: game.context.market,
                platform: platform,
                declaredExternalLink: platform == .iphone ? nil : declaredExternalLink
            )
            if case let .available(resolved) = try? RemoteCatalogVerifier.resolve(context, in: remoteCatalog) {
                return resolved
            }
        }

        // 2. Sem seleção de plataforma (Decisão 147): tenta sempre iPhone primeiro,
        //    usando o contexto publicado pelo catálogo apenas como rota quando não houver entrada iPhone.
        var candidates: [Platform] = []
        candidates.append(.iphone)
        candidates.append(game.context.platform)
        candidates.append(contentsOf: supportedPlatforms(for: game))

        for candidate in candidates {
            let context = GameContext(
                gameID: game.id,
                market: game.context.market,
                platform: candidate,
                declaredExternalLink: candidate == .iphone ? nil : declaredExternalLink
            )
            if case let .available(resolved) = try? RemoteCatalogVerifier.resolve(context, in: remoteCatalog) {
                return resolved
            }
        }

        // 3. Fallback de resiliência: se o jogo existe no catálogo, usa o primeiro contexto disponível
        if let catalogGame = remoteCatalog.games.first(where: { $0.id == game.id }),
           let firstContext = catalogGame.contexts.first(where: { $0.market == game.context.market && $0.availability == .available }),
           let fallbackPlatform = firstContext.platforms.first {
            let context = GameContext(
                gameID: game.id,
                market: game.context.market,
                platform: fallbackPlatform,
                declaredExternalLink: fallbackPlatform == .iphone ? nil : declaredExternalLink
            )
            if case let .available(resolved) = try? RemoteCatalogVerifier.resolve(context, in: remoteCatalog) {
                return resolved
            }
        }

        return nil
    }

    /// Entrada exclusiva da vitrine Jogos da Decisão 102. Não compartilha a
    /// política de fallback dos retestes, detalhes, widgets ou deep links.
    func resolveIPhoneGameContext(_ game: CatalogMeasurementJourney.Game) -> ResolvedMeasurementContext? {
        guard let remoteCatalog else { return nil }
        let context = GameContext(
            gameID: game.id,
            market: game.context.market,
            platform: .iphone,
            declaredExternalLink: nil
        )
        guard case let .available(resolved) = try? RemoteCatalogVerifier.resolve(context, in: remoteCatalog) else {
            return nil
        }
        return resolved
    }

    func supportedPlatforms(for game: CatalogMeasurementJourney.Game) -> [Platform] {
        let order: [Platform] = [.iphone, .playstation, .xbox, .nintendo, .pc]
        if game.id == GameContext.genericGamingID {
            return order
        }
        if game.id.hasPrefix("igdb-"), let entry = igdbEntry(for: game.id) {
            return order.filter { platform in
                entry.platforms.contains { IgdbExpandedCatalogRepository.platform(for: $0) == platform }
            }
        }
        guard let remoteCatalog,
              let catalogGame = remoteCatalog.games.first(where: { $0.id == game.id }) else {
            return []
        }
        return order.filter { platform in
            let context = GameContext(
                gameID: game.id,
                market: game.context.market,
                platform: platform,
                declaredExternalLink: nil
            )
            guard catalogGame.contexts.contains(where: {
                $0.market == game.context.market
                    && $0.platforms.contains(platform)
                    && $0.availability == .available
            }) else {
                return false
            }
            if case .available = try? RemoteCatalogVerifier.resolve(context, in: remoteCatalog) {
                return true
            }
            return false
        }
    }

    /// Inicia a medição de 1 toque diretamente para o jogo alvo sem abrir modal intermediário (Decisão 56).
    func startCheckDirectly(for game: CatalogMeasurementJourney.Game, platform: Platform? = nil, declaredExternalLink: ExternalEquipmentLink? = nil, mode: CheckMode? = nil) {
        if game.id.hasPrefix("igdb-") {
            guard let entry = igdbEntry(for: game.id) else { return }
            startCheckDirectlyIgdb(
                for: entry,
                classification: igdbClassification(for: entry),
                platform: platform,
                mode: mode ?? preferredMode
            )
            return
        }
        analyticsTracker.track(.gameSelected(gameID: game.id))
        if let resolved = resolveGameContext(game, platform: platform, declaredExternalLink: declaredExternalLink) {
            openDeepCheck(resolvedContext: resolved, mode: mode)
        } else if game.id != GameContext.genericGamingID {
            startGeneralGamingCheckDirectly(mode: mode)
        }
    }

    /// A descoberta IGDB só libera o Check após o classificador automático
    /// declarar o jogo elegível. A medição continua usando exclusivamente as
    /// referências regionais homologadas no catálogo local.
    func startCheckDirectlyIgdb(
        for entry: IgdbCatalogEntry,
        classification: IgdbProfileClassification,
        platform requestedPlatform: Platform? = nil,
        mode: CheckMode
    ) {
        let entryPlatforms = Set(entry.platforms.compactMap(IgdbExpandedCatalogRepository.platform(for:)))
        guard classification.eligible,
              let platform = requestedPlatform.flatMap({ entryPlatforms.contains($0) ? $0 : nil })
                    ?? IgdbExpandedCatalogRepository.preferredPlatform(for: entry),
              let remoteCatalog else { return }

        let context = GameContext(
            gameID: "igdb-\(entry.igdbId)",
            market: CatalogMeasurementJourney.resolvedMarket(in: remoteCatalog),
            platform: platform
        )
        guard let snapshot = CatalogMeasurementJourney.automaticIgdbRegionalSnapshot(
            for: context,
            eligible: classification.eligible,
            candidateProfileRawValues: classification.candidateProfiles,
            primaryProfileRawValue: classification.primaryProfile,
            in: remoteCatalog
        ) else { return }

        analyticsTracker.track(.gameSelected(gameID: context.gameID))
        selectedGameID = context.gameID
        // A pré-leitura faz parte dos 20 s. A primeira região é só o contexto inicial.
        guard let initial = snapshot.candidates.first?.resolvedContext else { return }
        let preferences = regionalPreferenceRepository
        openDeepCheck(resolvedContext: initial, selectedGameName: entry.name, mode: mode, snapshotOverride: {
            RegionalSnapshotRequest(snapshot: snapshot, manualRegionID: await preferences.manualRegionID())
        })
    }

    /// Ação de um toque da vitrine completa (Decisão 107). Usa somente o
    /// contexto publicado pelo catálogo, priorizando iPhone quando houver e
    /// nunca trocando silenciosamente para o Check Geral.
    func startCatalogCheckDirectly(for game: CatalogMeasurementJourney.Game, mode: CheckMode? = nil) {
        if game.id.hasPrefix("igdb-") {
            startCheckDirectly(for: game, mode: mode)
            return
        }
        analyticsTracker.track(.gameSelected(gameID: game.id))
        guard let resolved = resolveGameContext(game) else { return }
        openDeepCheck(resolvedContext: resolved, mode: mode)
    }

    /// Use somente em capas, linhas e resultados de busca. CTAs nomeados
    /// continuam diretos, pois já descrevem claramente o início do Check.
    func requestCatalogCheckConfirmation(for game: CatalogMeasurementJourney.Game) {
        pendingCatalogGame = game
    }

    private func startConfirmedCheck() {
        guard let (game, mode) = confirmedCheck else { return }
        confirmedCheck = nil
        guard scenePhase == .active, deepCheckDestination == nil else { return }
        selectedGameID = game.id
        startCatalogCheckDirectly(for: game, mode: mode)
    }

    func igdbEntry(for gameID: String) -> IgdbCatalogEntry? {
        expandedCatalogEntries.first(where: { "igdb-\($0.igdbId)" == gameID })
    }

    func igdbClassification(for entry: IgdbCatalogEntry) -> IgdbProfileClassification {
        let id = "igdb-\(entry.igdbId)"
        return expandedCatalogClassifications[id] ?? entry.profileClassification
    }

    /// Caminho exclusivo do Check Geral, cujo contexto é sempre o iPhone.
    func startIPhoneCheckDirectly(for game: CatalogMeasurementJourney.Game) {
        analyticsTracker.track(.gameSelected(gameID: game.id))
        guard let resolved = resolveIPhoneGameContext(game) else { return }
        openDeepCheck(resolvedContext: resolved)
    }

    /// Inicia a medição de 1 toque diretamente da rota genérica de referência (Decisão 56).
    func startGeneralGamingCheckDirectly(mode: CheckMode? = nil) {
        let market = remoteCatalog.map { CatalogMeasurementJourney.resolvedMarket(in: $0) } ?? "BR"
        let genericGame = CatalogMeasurementJourney.genericGamingGame(
            market: market,
            platform: .iphone,
            declaredExternalLink: nil,
            localizedName: AppLocalization.string("generic_gaming.name", comment: "")
        )
        startCheckDirectly(for: genericGame, mode: mode)
    }

    func startGeneralGamingCheckFromGames() {
        let market = remoteCatalog.map { CatalogMeasurementJourney.resolvedMarket(in: $0) } ?? "BR"
        let genericGame = CatalogMeasurementJourney.genericGamingGame(
            market: market,
            platform: .iphone,
            declaredExternalLink: nil,
            localizedName: AppLocalization.string("generic_gaming.name", comment: "")
        )
        startIPhoneCheckDirectly(for: genericGame)
    }
}

private extension RemoteCatalogResolution {
    var isAvailable: Bool {
        if case .available = self { return true }
        return false
    }
}

struct DeepCheckDestination: Identifiable {
    let mode: CheckMode
    let id = UUID()
    let resolvedContext: ResolvedMeasurementContext
    let gameName: String
    let igdbArtworkCandidates: [RemoteCatalogArtworkCandidate]
    let incomingDuel: HostDuelPayload?
    /// Mapa que já fez a varredura da escolha do servidor; nil quando o check abre direto.
    let routeMap: RouteMapController?
    /// Candidatos para a pré-leitura regional feita dentro do Check.
    let regionalSnapshotProvider: RegionalSnapshotProvider?

    init(
        resolvedContext: ResolvedMeasurementContext,
        gameName: String,
        igdbArtworkCandidates: [RemoteCatalogArtworkCandidate] = [],
        incomingDuel: HostDuelPayload? = nil,
        routeMap: RouteMapController? = nil,
        regionalSnapshotProvider: RegionalSnapshotProvider? = nil,
        mode: CheckMode
    ) {
        self.mode = mode
        self.routeMap = routeMap
        self.regionalSnapshotProvider = regionalSnapshotProvider
        self.resolvedContext = resolvedContext
        self.gameName = gameName
        self.igdbArtworkCandidates = igdbArtworkCandidates
        self.incomingDuel = incomingDuel
    }
}

extension CheckMode {
    static let preferenceKey = "check_default_mode"
    var label: String { AppLocalization.string(self == .quick ? "check_mode.quick" : "check_mode.complete") }
    var durationLabel: String { AppLocalization.string(self == .quick ? "check_mode.quick.time" : "check_mode.complete.time") }
    var explanation: String { AppLocalization.string(self == .quick ? "check_mode.quick.info" : "check_mode.complete.info") }
}

struct CheckModeOptions: View {
    @Binding var selection: CheckMode
    let identifier: String
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        VStack(alignment: .leading, spacing: NLSpacing.sm) {
            let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(spacing: NLSpacing.sm)) : AnyLayout(HStackLayout(spacing: NLSpacing.sm))
            layout {
                ForEach(CheckMode.allCases, id: \.rawValue) { mode in
                    let selected = selection == mode
                    Button { selection = mode } label: {
                        HStack(spacing: NLSpacing.xs) {
                            Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                .foregroundStyle(selected ? NLColor.gamerPurpleLight : NLColor.textSecondary)
                                .accessibilityHidden(true)
                            VStack(alignment: .leading, spacing: NLSpacing.xxs) {
                                Text(mode.label).font(NLTypography.bodyEmphasis)
                                Text(mode.durationLabel).font(NLTypography.footnote).foregroundStyle(NLColor.textSecondary)
                            }
                        }
                        .foregroundStyle(NLColor.textPrimary)
                        .padding(.vertical, NLSpacing.sm)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(selected ? NLColor.panel : NLColor.deep, in: RoundedRectangle(cornerRadius: NLRadius.md))
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("\(identifier)-mode-\(mode.rawValue)")
                    .accessibilityHint(mode.explanation)
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
            Text(selection.explanation)
                .font(NLTypography.callout)
                .foregroundStyle(NLColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

private struct CheckConfirmationSheet: View {
    @Environment(\.dismiss) private var dismiss
    let game: CatalogMeasurementJourney.Game
    @State var mode: CheckMode
    let start: (CheckMode) -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: NLSpacing.md) {
                HStack(spacing: NLSpacing.md) {
                    if game.id != GameContext.genericGamingID {
                        VerifiedGameArtwork(game: game, aspectRatio: 0.75)
                            .frame(width: 54, height: 72)
                            .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm))
                            .accessibilityHidden(true)
                    }
                    Text(verbatim: game.name)
                        .font(NLTypography.headline)
                        .foregroundStyle(NLColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Text("check_mode.once").font(NLTypography.sectionHeader).foregroundStyle(NLColor.textSecondary)
                CheckModeOptions(selection: $mode, identifier: "catalog")
                PrimaryButton(title: "home.gauge.test_now", accessibilityIdentifier: "catalog-confirm-test") {
                    start(mode)
                }
                Button(role: .cancel) { dismiss() } label: {
                    Text("common.cancel").font(NLTypography.bodyEmphasis)
                        .foregroundStyle(NLColor.textSecondary)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .accessibilityIdentifier("catalog-confirm-cancel")
            }
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)
            .padding(.top, NLSpacing.xl)
        }
        .presentationBackground(NLColor.surface)
        .presentationDetents([.height(432), .large])
        .presentationDragIndicator(.visible)
        .preferredColorScheme(.dark)
    }
}
