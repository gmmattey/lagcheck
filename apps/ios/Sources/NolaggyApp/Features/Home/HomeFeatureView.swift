import SwiftUI
import UIKit
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

/// Estado e composição da Home (Nova Jornada de Produto).
/// A Home agora é focada, calma e não executa testes automáticos em segundo plano.
/// Exibe o carrossel dos últimos jogos testados, o CTA principal e a prateleira de jogos populares automatizada.
extension QuickCheckFeatureView {
    var contextView: some View { discoveryView }

    var favoriteGamesList: [CatalogMeasurementJourney.Game] {
        let favIDs = favoritesStore.favoriteGameIDs
        let nonGenericGames = availableGames.filter { $0.id != GameContext.genericGamingID }
        var result: [CatalogMeasurementJourney.Game] = []
        for id in favIDs {
            if let g = nonGenericGames.first(where: { $0.id == id }) {
                result.append(g)
            }
        }
        return Array(result.prefix(FavoriteGamesStore.maxFavorites))
    }

    var currentHomeGame: CatalogMeasurementJourney.Game {
        if let target = targetGameForCTA {
            return target
        }
        if let latest = latestHistoryEntry, let g = availableGames.first(where: { $0.id == latest.resolvedContext.context.gameID }) {
            return g
        }
        if let fortnite = availableGames.first(where: { $0.id == "fortnite" }) {
            return fortnite
        }
        return availableGames.first ?? CatalogMeasurementJourney.genericGamingGame(
            market: "BR",
            platform: .iphone,
            declaredExternalLink: nil,
            localizedName: localizedString("generic_gaming.name")
        )
    }

    var currentHomeSubtitle: String {
        let platformName = effectivePlatform?.displayName ?? Platform.iphone.displayName
        let networkName: String
        switch liveNetworkSignal.connection {
        case .offline:
            networkName = localizedString("network.offline")
        case .cellular:
            networkName = localizedString("network.cellular")
        case .wifi(let band, _):
            networkName = (band == .fiveGHz) ? "Wi-Fi 5 GHz" : "Wi-Fi"
        }
        return "\(platformName) · \(networkName)"
    }

    func latestResultSummaryText(_ entry: MeasurementHistoryEntry) -> String {
        if entry.isInconclusive {
            return localizedString("game_readiness.verdict.inconclusive.headline")
        }
        if let verdict = entry.readinessVerdict {
            switch verdict {
            case .ready:
                return localizedString("game_readiness.verdict.ready.headline")
            case .caution:
                return localizedString("game_readiness.verdict.caution.headline")
            case .notReady:
                return localizedString("game_readiness.verdict.not_ready.headline")
            case .inconclusive:
                return localizedString("game_readiness.verdict.inconclusive.headline")
            }
        }
        return localizedString("game_readiness.verdict.inconclusive.headline")
    }

    func latestResultSymbol(_ entry: MeasurementHistoryEntry) -> String {
        if entry.isInconclusive {
            return "—"
        }
        switch entry.readinessVerdict {
        case .ready:
            return "●"
        case .caution, .notReady:
            return "▲"
        case .inconclusive, .none:
            return "—"
        }
    }

    func latestResultColor(_ entry: MeasurementHistoryEntry) -> Color {
        if entry.isInconclusive {
            return NLColor.textSecondary
        }
        switch entry.readinessVerdict {
        case .ready:
            return NLColor.semanticReady
        case .caution:
            return NLColor.semanticCaution
        case .notReady:
            return NLColor.semanticNotReady
        case .inconclusive, .none:
            return NLColor.textSecondary
        }
    }

    func relativeTimeString(for date: Date) -> String {
        let formatter = RelativeDateTimeFormatter()
        formatter.unitsStyle = .short
        return formatter.localizedString(for: date, relativeTo: Date())
    }

    var discoveryView: some View {
        GeometryReader { proxy in
            let topSafeArea = proxy.safeAreaInsets.top
            let containerWidth = proxy.size.width

            ZStack(alignment: .top) {
                ScrollView(.vertical, showsIndicators: false) {
                    VStack(spacing: 0) {
                        if remoteCatalog == nil {
                            catalogUnavailable
                                .padding(.horizontal, NLSpacing.screenMarginHorizontal)
                                .padding(.top, topSafeArea + 96)
                        } else {
                            // 1. Hero full-bleed até o topo + 2. Busca logo abaixo da capa
                            HomeHeroCarousel(
                                recentGameChecks: recentGameHeroSlides,
                                fallbackLatestEntry: latestHistoryEntry,
                                containerWidth: containerWidth,
                                topSafeArea: topSafeArea,
                                verdictSymbol: { latestResultSymbol($0) },
                                verdictColor: { latestResultColor($0) },
                                verdictTitle: { latestResultSummaryText($0) },
                                onStartGeneralCheck: { handlePrimaryCTA() },
                                onStartGameCheck: { game in
                                    selectedGameID = game.id
                                    startCatalogCheckDirectly(for: game)
                                },
                                onOpenEntry: { entry in
                                    completedEntry = entry
                                    showingDetails = true
                                }
                            )

                            Button(action: openGamesFromHome) {
                                HStack(spacing: NLSpacing.sm) {
                                    Image(systemName: "magnifyingglass")
                                        .font(.system(size: 16, weight: .medium))
                                        .foregroundStyle(NLColor.textTertiary)
                                    Text(LocalizedStringKey("catalog.search.placeholder"))
                                        .font(NLTypography.body)
                                        .foregroundStyle(NLColor.textTertiary)
                                        .lineLimit(1)
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, NLSpacing.md)
                                .padding(.vertical, 12)
                                .frame(minHeight: 46)
                                .background(
                                    NLColor.surface,
                                    in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous)
                                )
                            }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("home-search-bar")
                            .padding(.horizontal, NLSpacing.screenMarginHorizontal)
                            .padding(.top, NLSpacing.md)
                            .padding(.bottom, NLSpacing.lg)

                            // 3. Trilho 1: Jogos Favoritos (pôsteres 3:4)
                            HomeFavoriteGamesRail(
                                favoriteGames: favoriteGamesList,
                                selectedGameID: selectedGameID,
                                onSelectGame: { game in
                                    selectedGameID = game.id
                                    startCatalogCheckDirectly(for: game)
                                },
                                onManageFavorites: {
                                    openGamesFromHome()
                                }
                            )
                            .padding(.bottom, NLSpacing.lg)

                            // 4. Grade 2x3: Jogos Populares (pôsteres 3:4)
                            if !popularGamesList.isEmpty {
                                HomePopularGamesRail(
                                    popularGames: popularGamesList,
                                    selectedGameID: selectedGameID,
                                    onSelectGame: { game in
                                        selectedGameID = game.id
                                        startCatalogCheckDirectly(for: game)
                                    },
                                    onSeeAll: {
                                        openGamesFromHome()
                                    }
                                )
                                .padding(.bottom, NLSpacing.lg)
                            }

                            NativeAdSlot(placement: .home)
                                .padding(.horizontal, NLSpacing.screenMarginHorizontal)
                        }
                    }
                    .frame(width: containerWidth)
                }
                .scrollContentBackground(.hidden)
                .ignoresSafeArea(edges: .top)
                .safeAreaPadding(.bottom, NLSizing.touchTarget * 2)

                // Protege a leitura da barra de status durante a rolagem sobre a arte e o conteúdo
                LinearGradient(
                    colors: [
                        NLColor.backgroundBase.opacity(0.85),
                        NLColor.backgroundBase.opacity(0.35)
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .frame(width: containerWidth, height: topSafeArea)
                .ignoresSafeArea(edges: .top)
                .allowsHitTesting(false)
            }
        }
        .toolbarBackground(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .navigationBar)
    }

    var catalogUnavailable: some View {
        CatalogAvailabilityState(title: "catalog.unavailable.title", message: "catalog.unavailable.message")
            .accessibilityIdentifier("catalog-unavailable")
    }

    var availableGames: [CatalogMeasurementJourney.Game] {
        guard let remoteCatalog else { return [] }
        let market = CatalogMeasurementJourney.resolvedMarket(in: remoteCatalog)
        var seen = Set<String>()
        return Platform.allCases
            .flatMap { CatalogMeasurementJourney.availableGames(in: remoteCatalog, market: market, platform: $0) }
            .filter { seen.insert($0.id).inserted }
    }

    var popularGamesList: [CatalogMeasurementJourney.Game] {
        let favoriteIDs = Set(favoriteGamesList.map(\.id))
        let heroIDs = Set(recentGameHeroSlides.map(\.game.id))
        let preferredOrder = [
            "valorant",
            "cs2",
            "fortnite",
            "league_of_legends",
            "ea_fc",
            "cod_mobile",
            "apex_legends",
            "warzone"
        ]
        let byID = Dictionary(uniqueKeysWithValues: availableGames.map { ($0.id, $0) })
        let prioritized = preferredOrder.compactMap { byID[$0] } +
            availableGames.filter { !preferredOrder.contains($0.id) }
        return Array(
            prioritized
                .filter { $0.id != GameContext.genericGamingID && !favoriteIDs.contains($0.id) && !heroIDs.contains($0.id) }
                .prefix(6)
        )
    }

    var recentGameHeroSlides: [(game: CatalogMeasurementJourney.Game, entry: MeasurementHistoryEntry)] {
        let byID = Dictionary(uniqueKeysWithValues: availableGames.map { ($0.id, $0) })
        var seen = Set<String>()
        var slides: [(game: CatalogMeasurementJourney.Game, entry: MeasurementHistoryEntry)] = []
        for entry in history.sorted(by: { $0.completedAt > $1.completedAt }) {
            let gameID = entry.resolvedContext.context.gameID
            guard gameID != GameContext.genericGamingID,
                  seen.insert(gameID).inserted,
                  let game = byID[gameID] else {
                continue
            }
            slides.append((game: game, entry: entry))
            if slides.count >= 3 { break }
        }
        return slides
    }

    var selectedGameName: String {
        if effectiveGameID == GameContext.genericGamingID {
            return localizedString("generic_gaming.name")
        }
        return availableGames.first(where: { $0.id == effectiveGameID })?.name ?? "—"
    }

    /// O aparelho do teste é sempre o iPhone (Decisão 147).
    var effectivePlatform: Platform? {
        .iphone
    }

    /// A Home fala primeiro da última observação real, sem atribuir um score
    /// antigo ao jogo que a pessoa ainda nem escolheu nesta sessão.
    var latestHistoryEntry: MeasurementHistoryEntry? {
        history.max(by: { $0.completedAt < $1.completedAt })
    }

    var gameForLatestHistoryEntry: CatalogMeasurementJourney.Game? {
        guard let gameID = latestHistoryEntry?.resolvedContext.context.gameID else { return nil }
        if gameID == GameContext.genericGamingID {
            let market = remoteCatalog.map { CatalogMeasurementJourney.resolvedMarket(in: $0) } ?? "BR"
            let platform = latestHistoryEntry?.resolvedContext.context.platform ?? .iphone
            let link = latestHistoryEntry?.resolvedContext.context.declaredExternalLink
            return CatalogMeasurementJourney.genericGamingGame(
                market: market,
                platform: platform,
                declaredExternalLink: link,
                localizedName: localizedString("generic_gaming.name")
            )
        }
        return availableGames.first(where: { $0.id == gameID })
    }

    /// Última entrada de histórico para o jogo ativo (ou a mais recente geral se nenhum jogo filtrado).
    var lastHistoryEntryForEffectiveGame: MeasurementHistoryEntry? {
        if let target = targetGameForCTA {
            return history.first(where: { $0.resolvedContext.context.gameID == target.id })
        }
        return history.first
    }

    /// Até os últimos 3 jogos medidos com entradas no histórico (sem duplicatas).
    var recentTestedItems: [HomeRecentTestsSection.RecentItem] {
        var seen = Set<String>()
        var result: [HomeRecentTestsSection.RecentItem] = []
        for entry in history {
            let gid = entry.resolvedContext.context.gameID
            if !seen.contains(gid) {
                seen.insert(gid)
                if gid == GameContext.genericGamingID {
                    let market = remoteCatalog.map { CatalogMeasurementJourney.resolvedMarket(in: $0) } ?? "BR"
                    let g = CatalogMeasurementJourney.genericGamingGame(
                        market: market,
                        platform: entry.resolvedContext.context.platform,
                        declaredExternalLink: entry.resolvedContext.context.declaredExternalLink,
                        localizedName: localizedString("generic_gaming.name")
                    )
                    result.append(HomeRecentTestsSection.RecentItem(game: g, lastEntry: entry))
                } else if let g = availableGames.first(where: { $0.id == gid }) {
                    result.append(HomeRecentTestsSection.RecentItem(game: g, lastEntry: entry))
                }
            }
            if result.count == 3 { break }
        }
        return result
    }

    /// Jogos disponíveis em formato recente para compatibilidade.
    var recentGames: [CatalogMeasurementJourney.Game] {
        recentTestedItems.map(\.game)
    }

    /// Jogos mais populares do momento ordenados por dados editoriais oficiais.
    var popularGames: [CatalogMeasurementJourney.Game] {
        let historyGameIDs = history.map { $0.resolvedContext.context.gameID }
        let allIDs = availableGames.map(\.id)
        let rankedIDs = GamePopularityRanking.popularGames(from: allIDs, localHistory: historyGameIDs)
        let gameMap = Dictionary(uniqueKeysWithValues: availableGames.map { ($0.id, $0) })
        return rankedIDs.compactMap { gameMap[$0] }
    }

    /// A lista curta mantém o último jogo no começo e não transforma a Home
    /// em catálogo. A busca e os filtros pertencem exclusivamente à aba Jogos.
    var homeGames: [CatalogMeasurementJourney.Game] {
        var seen = Set<String>()
        return (recentTestedItems.map(\.game) + popularGames)
            .filter { seen.insert($0.id).inserted }
    }

    /// Jogo alvo para o botão CTA principal: o explicitamente selecionado pelo jogador.
    /// Se nil (desmarcado), a Home assume teste direto de Conexão Geral (rota de referência neutra).
    var targetGameForCTA: CatalogMeasurementJourney.Game? {
        guard let explicitID = selectedGameID, explicitID != GameContext.genericGamingID else {
            return nil
        }
        return availableGames.first(where: { $0.id == explicitID })
    }

    func selectGame(_ game: CatalogMeasurementJourney.Game) {
        analyticsTracker.track(.gameSelected(gameID: game.id))
        selectedGameID = game.id
        startCheckDirectly(for: game)
    }

    func selectGenericGaming() {
        selectedGameID = nil
        startGeneralGamingCheckDirectly()
    }

    func handlePrimaryCTA() {
        startGeneralGamingCheckDirectly()
    }

    /// A Home dispara o Deep Check direto em 1 toque (Decisão 56).
    func startLagCheckFromCTA() {
        let game = targetGameForCTA ?? currentHomeGame
        if game.id != GameContext.genericGamingID {
            selectedGameID = game.id
            startCatalogCheckDirectly(for: game)
        } else {
            startGeneralGamingCheckDirectly()
        }
    }

    /// Inicia diretamente a medição da rota neutra de referência em 1 toque (Decisões 49, 54 e 56).
    func startGeneralGamingCheckFromCTA() {
        startGeneralGamingCheckDirectly()
    }

    /// Abre o catálogo como continuação da Home. A aba mantém sua identidade
    /// de destino principal quando é escolhida diretamente na tab bar.
    func openGamesFromHome() {
        gamesReturnToHome = true
        selectedTab = .games
    }

    func category(for profile: QualityProfileID) -> CatalogCategory {
        switch profile {
        case .battleRoyaleCompetitive: .battle
        case .mobileRealtime: .competitive
        case .casualRealtime: .casual
        }
    }

    func categoryTitle(for game: CatalogMeasurementJourney.Game) -> String {
        localizedString(category(for: game.profileID).localizationKey)
    }

    private func gameScoreNumber(for game: CatalogMeasurementJourney.Game) -> Int? {
        guard case let .completed(result)? = evaluatedScores[game.id] else { return nil }
        return result.finalScore
    }

    private func gameScoreLatencyText(for game: CatalogMeasurementJourney.Game) -> String? {
        guard case let .completed(result)? = evaluatedScores[game.id], let latency = result.metrics.p50Milliseconds else { return nil }
        return "\(Int(latency.rounded())) ms"
    }

    /// Atualiza pontualmente a telemetria passiva da rede local e status da rota para exibição na Home (Decisão 54).
    /// Não realiza sondagem contínua e não consome dados móveis nem bateria.
    func refreshLiveNetworkSignal() async {
        let availability = NWPathWiFiAvailability()
        let interface = await availability.currentInterface()
        // Decisão 50: sem rota resolvida ainda, não se inventa uma cidade específica.
        let regionalName = selectedRegionFriendlyName.isEmpty
            ? AppLocalization.string("settings.region.automatic", comment: "")
            : selectedRegionFriendlyName

        switch interface {
        case .none:
            liveNetworkSignal = LiveNetworkSignal(
                connection: .offline,
                regionalRouteName: regionalName,
                isRegionalRouteOperational: false
            )
        case .cellular:
            liveNetworkSignal = LiveNetworkSignal(
                connection: .cellular(technology: "Móvel"),
                regionalRouteName: regionalName,
                isRegionalRouteOperational: true
            )
        case .wifi:
            let prober = BSDWiFiLocalGatewayProber()
            let telemetry = await prober.probeLocalGateway(sampleCount: 1, timeoutPerSampleSeconds: 0.3)
            liveNetworkSignal = LiveNetworkSignal(
                connection: .wifi(band: .standard, gatewayRTTMs: telemetry.gatewayRTTMedianMs),
                regionalRouteName: regionalName,
                isRegionalRouteOperational: true
            )
        case .other:
            liveNetworkSignal = LiveNetworkSignal(
                connection: .wifi(band: .standard, gatewayRTTMs: nil),
                regionalRouteName: regionalName,
                isRegionalRouteOperational: true
            )
        }
    }

    // MARK: - Catálogo de Jogos (Aba Jogos)

    var gamesCatalogView: some View {
        HomeCatalogView(
            title: localizedString("navigation.games"),
            isActive: selectedTab == .games,
            query: $gameQuery,
            allGames: availableGames,
            igdbResults: igdbSearchResults,
            igdbSearchInFlight: igdbSearchInFlight,
            recentItems: recentTestedItems.filter { recent in
                availableGames.contains(where: { $0.id == recent.game.id })
            },
            searchPlaceholder: localizedString("catalog.search.placeholder"),
            clearSearchAccessibilityLabel: localizedString("catalog.search.close"),
            onReturnToHome: gamesReturnToHome ? {
                UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
                selectedTab = .home
            } : nil,
            onSelectGenericGaming: {
                startGeneralGamingCheckFromGames()
            },
            onIgdbSearch: searchIgdb,
            select: { game in
                if game.id.hasPrefix("igdb-"),
                   let entry = igdbSearchResults.first(where: { "igdb-\($0.igdbId)" == game.id }),
                   let classification = igdbClassifications[game.id] {
                    startCheckDirectlyIgdb(for: entry, classification: classification)
                    return
                }
                selectedGameID = game.id
                startCatalogCheckDirectly(for: game)
            },
            onGameSearchStarted: { queryLength in
                analyticsTracker.track(.gameSearchStarted(queryLength: queryLength))
            },
            onFavoriteChanged: { game, isFavorite in
                analyticsTracker.track(.favoriteChanged(gameID: game.id, isFavorite: isFavorite))
            }
        )
    }
}

// MARK: - SwiftUI Previews de Todos os Estados da Home

#Preview("Home - 1. Novo Usuário (Sem Histórico)") {
    let context = GameContext(gameID: "fortnite", market: "br", platform: .iphone)
    let game = CatalogMeasurementJourney.Game(id: "fortnite", name: "Fortnite", context: context, profileID: .battleRoyaleCompetitive)

    return NavigationStack {
        VStack(spacing: NLSpacing.lg) {
            HomeStateEditorialHero(
                game: game,
                platform: .iphone,
                regionName: "São Paulo · Brasil",
                lastEntry: nil,
                isMeasuring: false,
                onSelectGame: {}
            )
            .padding(.horizontal, NLSpacing.md)

            HomeDominantCTA(
                targetGame: game,
                isMeasuring: false,
                onStartLagCheck: {},
                onChooseAnotherGame: {}
            )
            .padding(.horizontal, NLSpacing.md)

            HomeRecentTestsSection(
                items: [],
                onSelectGame: { _ in },
                onExploreGames: {}
            )
        }
        .padding(.top, NLSpacing.md)
        .background(NLColor.backgroundBase)
        .navigationTitle("Início")
    }
    .preferredColorScheme(.dark)
}

#Preview("Home - 2. Última Medição Saudável") {
    let entry = UITestFixtures.validEntry
    let game = CatalogMeasurementJourney.Game(id: "fortnite", name: "Fortnite", context: entry.resolvedContext.context, profileID: .battleRoyaleCompetitive)

    return NavigationStack {
        VStack(spacing: NLSpacing.lg) {
            HomeStateEditorialHero(
                game: game,
                platform: .iphone,
                regionName: "São Paulo · Brasil",
                lastEntry: entry,
                isMeasuring: false,
                onSelectGame: {}
            )
            .padding(.horizontal, NLSpacing.md)

            HomeDominantCTA(
                targetGame: game,
                isMeasuring: false,
                onStartLagCheck: {},
                onChooseAnotherGame: {}
            )
            .padding(.horizontal, NLSpacing.md)

            HomeRecentTestsSection(
                items: [HomeRecentTestsSection.RecentItem(game: game, lastEntry: entry)],
                onSelectGame: { _ in },
                onExploreGames: {}
            )
        }
        .padding(.top, NLSpacing.md)
        .background(NLColor.backgroundBase)
        .navigationTitle("Início")
    }
    .preferredColorScheme(.dark)
}

#Preview("Home - 3. Última Medição Instável") {
    let base = UITestFixtures.validEntry
    let unstableMetrics = QualityMetrics(
        validResponseCount: 30, timeoutCount: 3, invalidResponseCount: 0,
        p50Milliseconds: 65, p95Milliseconds: 140, p99Milliseconds: 180, jitterMilliseconds: 18,
        packetLossPercentage: 3.5, spikeCount: 4, severeSpikeCount: 1, spikeRatePercentage: 12.0,
        p95ToP50Ratio: 2.1, worstSpikeMilliseconds: 210, components: nil
    )
    let entry = MeasurementHistoryEntry(
        completedAt: Date().addingTimeInterval(-1800),
        resolvedContext: base.resolvedContext,
        profileRuleVersion: base.profileRuleVersion,
        result: QualityResult(
            metrics: unstableMetrics,
            rawScore: 58,
            finalScore: 58,
            resultClass: .unstable,
            appliedGuardrails: [.severeSpikes]
        ),
        primaryCause: .highJitter
    )
    let game = CatalogMeasurementJourney.Game(id: "warzone", name: "Call of Duty: Warzone", context: base.resolvedContext.context, profileID: .battleRoyaleCompetitive)

    return NavigationStack {
        VStack(spacing: NLSpacing.lg) {
            HomeStateEditorialHero(
                game: game,
                platform: .playstation,
                regionName: "São Paulo · Brasil",
                lastEntry: entry,
                isMeasuring: false,
                onSelectGame: {}
            )
            .padding(.horizontal, NLSpacing.md)

            HomeDominantCTA(
                targetGame: game,
                isMeasuring: false,
                onStartLagCheck: {},
                onChooseAnotherGame: {}
            )
            .padding(.horizontal, NLSpacing.md)
        }
        .padding(.top, NLSpacing.md)
        .background(NLColor.backgroundBase)
        .navigationTitle("Início")
    }
    .preferredColorScheme(.dark)
}

#Preview("Home - 4. Medição em Andamento") {
    let context = GameContext(gameID: "fortnite", market: "br", platform: .iphone)
    let game = CatalogMeasurementJourney.Game(id: "fortnite", name: "Fortnite", context: context, profileID: .battleRoyaleCompetitive)

    return NavigationStack {
        VStack(spacing: NLSpacing.lg) {
            HomeStateEditorialHero(
                game: game,
                platform: .iphone,
                regionName: "São Paulo · Brasil",
                lastEntry: nil,
                isMeasuring: true,
                onSelectGame: {}
            )
            .padding(.horizontal, NLSpacing.md)

            HomeDominantCTA(
                targetGame: game,
                isMeasuring: true,
                onStartLagCheck: {},
                onChooseAnotherGame: {}
            )
            .padding(.horizontal, NLSpacing.md)
        }
        .padding(.top, NLSpacing.md)
        .background(NLColor.backgroundBase)
        .navigationTitle("Início")
    }
    .preferredColorScheme(.dark)
}

#Preview("Home - 5. Catálogo Indisponível") {
    NavigationStack {
        CatalogAvailabilityState(title: "catalog.unavailable.title", message: "catalog.unavailable.message")
            .padding(.horizontal, NLSpacing.md)
            .padding(.top, NLSpacing.lg)
            .navigationTitle("Início")
    }
    .preferredColorScheme(.dark)
}

#Preview("Home - 6. Última Medição Inconclusiva") {
    let base = UITestFixtures.validEntry
    let metrics = QualityMetrics(
        validResponseCount: 0, timeoutCount: 30, invalidResponseCount: 0,
        p50Milliseconds: nil, p95Milliseconds: nil, p99Milliseconds: nil, jitterMilliseconds: nil,
        packetLossPercentage: 100.0, spikeCount: 0, severeSpikeCount: 0, spikeRatePercentage: 0.0,
        p95ToP50Ratio: nil, worstSpikeMilliseconds: nil, components: nil
    )
    let entry = MeasurementHistoryEntry(
        completedAt: Date().addingTimeInterval(-600),
        resolvedContext: base.resolvedContext,
        profileRuleVersion: base.profileRuleVersion,
        result: QualityResult(
            metrics: metrics,
            rawScore: 0,
            finalScore: 0,
            resultClass: .unstable,
            appliedGuardrails: []
        ),
        primaryCause: .packetLoss
    )
    let game = CatalogMeasurementJourney.Game(id: "fortnite", name: "Fortnite", context: base.resolvedContext.context, profileID: .battleRoyaleCompetitive)

    return NavigationStack {
        VStack(spacing: NLSpacing.lg) {
            HomeStateEditorialHero(
                game: game,
                platform: .iphone,
                regionName: "São Paulo · Brasil",
                lastEntry: entry,
                isMeasuring: false,
                onSelectGame: {}
            )
            .padding(.horizontal, NLSpacing.md)

            HomeDominantCTA(
                targetGame: game,
                isMeasuring: false,
                onStartLagCheck: {},
                onChooseAnotherGame: {}
            )
            .padding(.horizontal, NLSpacing.md)
        }
        .padding(.top, NLSpacing.md)
        .background(NLColor.backgroundBase)
        .navigationTitle("Início")
    }
    .preferredColorScheme(.dark)
}

private struct HomeHeroCarousel: View {
    let recentGameChecks: [(game: CatalogMeasurementJourney.Game, entry: MeasurementHistoryEntry)]
    let fallbackLatestEntry: MeasurementHistoryEntry?
    let containerWidth: CGFloat
    let topSafeArea: CGFloat
    let verdictSymbol: (MeasurementHistoryEntry) -> String
    let verdictColor: (MeasurementHistoryEntry) -> Color
    let verdictTitle: (MeasurementHistoryEntry) -> String
    let onStartGeneralCheck: () -> Void
    let onStartGameCheck: (CatalogMeasurementJourney.Game) -> Void
    let onOpenEntry: (MeasurementHistoryEntry) -> Void

    @State private var currentPage: Int = 0

    private var heroHeight: CGFloat { 290 + topSafeArea }

    var body: some View {
        if recentGameChecks.isEmpty {
            HomeHeroSlideCard(
                gameTitle: nil,
                latestEntry: fallbackLatestEntry,
                topSafeArea: topSafeArea,
                verdictSymbol: fallbackLatestEntry.map(verdictSymbol) ?? "—",
                verdictColor: fallbackLatestEntry.map(verdictColor) ?? NLColor.textTertiary,
                verdictTitle: fallbackLatestEntry.map(verdictTitle),
                onStart: onStartGeneralCheck,
                onOpenCheck: {
                    if let fallbackLatestEntry {
                        onOpenEntry(fallbackLatestEntry)
                    }
                }
            ) {
                Image("home_hero_default")
                    .resizable()
                    .scaledToFill()
            }
            .frame(width: containerWidth, height: heroHeight)
            .clipped()
        } else {
            VStack(spacing: NLSpacing.xs) {
                TabView(selection: $currentPage) {
                    ForEach(Array(recentGameChecks.enumerated()), id: \.element.game.id) { index, item in
                        HomeHeroGameSlideCard(
                            game: item.game,
                            latestEntry: item.entry,
                            topSafeArea: topSafeArea,
                            verdictSymbol: verdictSymbol(item.entry),
                            verdictColor: verdictColor(item.entry),
                            verdictTitle: verdictTitle(item.entry),
                            onStart: { onStartGameCheck(item.game) },
                            onOpenCheck: { onOpenEntry(item.entry) }
                        )
                        .frame(width: containerWidth, height: heroHeight)
                        .clipped()
                        .tag(index)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                .frame(width: containerWidth, height: heroHeight)
                .task(id: "\(recentGameChecks.count)-\(currentPage)") {
                    guard recentGameChecks.count > 1 else { return }
                    try? await Task.sleep(for: .seconds(5))
                    guard !Task.isCancelled else { return }
                    withAnimation(.easeInOut(duration: 0.35)) {
                        currentPage = (currentPage + 1) % recentGameChecks.count
                    }
                }

                if recentGameChecks.count > 1 {
                    HStack(spacing: 6) {
                        ForEach(0..<recentGameChecks.count, id: \.self) { index in
                            let isActive = (index == currentPage)
                            Capsule()
                                .fill(isActive ? NLColor.accentPrimary : NLColor.textTertiary)
                                .frame(width: isActive ? 18 : 6, height: 6)
                                .animation(.easeInOut(duration: 0.2), value: currentPage)
                        }
                    }
                }
            }
        }
    }
}

private struct HomeHeroSlideCard<Background: View>: View {
    let gameTitle: String?
    let latestEntry: MeasurementHistoryEntry?
    let topSafeArea: CGFloat
    let verdictSymbol: String
    let verdictColor: Color
    let verdictTitle: String?
    let onStart: () -> Void
    let onOpenCheck: () -> Void
    @ViewBuilder let background: () -> Background

    var body: some View {
        ZStack(alignment: .leading) {
            Color.clear
                .overlay {
                    background()
                }
                .clipped()

            LinearGradient(
                stops: [
                    .init(color: NLColor.backgroundBase.opacity(0.45), location: 0.0),
                    .init(color: NLColor.backgroundBase.opacity(0.10), location: 0.26),
                    .init(color: NLColor.backgroundBase.opacity(0.65), location: 0.56),
                    .init(color: NLColor.backgroundBase.opacity(0.96), location: 0.86),
                    .init(color: NLColor.backgroundBase, location: 1.0)
                ],
                startPoint: .top,
                endPoint: .bottom
            )

            LinearGradient(
                stops: [
                    .init(color: NLColor.backgroundBase.opacity(0.35), location: 0.0),
                    .init(color: .clear, location: 0.70)
                ],
                startPoint: .leading,
                endPoint: .trailing
            )

            VStack(alignment: .leading, spacing: 0) {
                HeroLastCheckPill(
                    latestHistoryEntry: latestEntry,
                    verdictSymbol: verdictSymbol,
                    verdictColor: verdictColor,
                    verdictTitle: verdictTitle,
                    onTap: onOpenCheck
                )

                Spacer(minLength: 0)

                VStack(alignment: .leading, spacing: NLSpacing.sm) {
                    if let gameTitle {
                        Text(verbatim: gameTitle)
                            .font(NLTypography.competitiveHero)
                            .tracking(NLTypography.heroTracking)
                            .foregroundStyle(NLColor.textPrimary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                    } else {
                        Text(LocalizedStringKey("home.hero.ready_for_ranked"))
                            .font(NLTypography.competitiveHero)
                            .tracking(NLTypography.heroTracking)
                            .foregroundStyle(NLColor.textPrimary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                    }

                    PrimaryButton(
                        title: LocalizedStringKey("home.gauge.test_now"),
                        minHeight: 46,
                        accessibilityIdentifier: "home-cta-start-lagcheck",
                        action: onStart
                    )
                }
            }
            .padding(.top, topSafeArea + NLSpacing.sm)
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)
            .padding(.bottom, NLSpacing.md)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        }
        .background(NLColor.backgroundBase)
    }
}

/// Hero com jogo testado recentemente: capa inteira 3:4 à direita do nome em Barlow Semi Condensed 800,
/// pílula de status acima do nome (nunca sobrepõe o rosto/arte), sobre gradiente grafite (#1E232B → #15181E → #0B0D10).
private struct HomeHeroGameSlideCard: View {
    let game: CatalogMeasurementJourney.Game
    let latestEntry: MeasurementHistoryEntry
    let topSafeArea: CGFloat
    let verdictSymbol: String
    let verdictColor: Color
    let verdictTitle: String
    let onStart: () -> Void
    let onOpenCheck: () -> Void

    var body: some View {
        ZStack(alignment: .leading) {
            LinearGradient(
                stops: [
                    .init(color: NLColor.panel, location: 0.0),
                    .init(color: NLColor.surface, location: 0.48),
                    .init(color: NLColor.backgroundBase, location: 1.0)
                ],
                startPoint: .top,
                endPoint: .bottom
            )

            VStack(alignment: .leading, spacing: NLSpacing.md) {
                Spacer(minLength: 0)

                HStack(alignment: .bottom, spacing: NLSpacing.md) {
                    VStack(alignment: .leading, spacing: NLSpacing.sm) {
                        HeroLastCheckPill(
                            latestHistoryEntry: latestEntry,
                            verdictSymbol: verdictSymbol,
                            verdictColor: verdictColor,
                            verdictTitle: verdictTitle,
                            onTap: onOpenCheck
                        )

                        Text(verbatim: game.name.uppercased())
                            .font(NLTypography.competitiveHero)
                            .tracking(NLTypography.heroTracking)
                            .foregroundStyle(NLColor.textPrimary)
                            .lineLimit(2)
                            .minimumScaleFactor(0.75)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    heroCover3x4
                        .frame(width: 108, height: 144)
                        .clipShape(RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
                        .shadow(color: NLShadow.cardColor, radius: 10, x: 0, y: 6)
                }

                PrimaryButton(
                    title: LocalizedStringKey("home.gauge.test_now"),
                    minHeight: 46,
                    accessibilityIdentifier: "home-cta-start-lagcheck",
                    action: onStart
                )
            }
            .padding(.top, topSafeArea + NLSpacing.sm)
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)
            .padding(.bottom, NLSpacing.md)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        }
        .background(NLColor.backgroundBase)
    }

    @ViewBuilder
    private var heroCover3x4: some View {
        if game.igdbArtworkCandidates.isEmpty {
            VerifiedGameArtwork(game: game, aspectRatio: 0.75)
        } else {
            CascadingCatalogArtworkView(candidates: game.igdbArtworkCandidates) {
                VerifiedGameArtwork(game: game, aspectRatio: 0.75)
            }
        }
    }
}

private struct HeroLastCheckPill: View {
    let latestHistoryEntry: MeasurementHistoryEntry?
    let verdictSymbol: String
    let verdictColor: Color
    let verdictTitle: String?
    let onTap: () -> Void

    private func cleanTitle(_ raw: String) -> String {
        var value = raw
        for prefix in ["— ", "● ", "▲ "] {
            if value.hasPrefix(prefix) {
                value = String(value.dropFirst(prefix.count))
            }
        }
        return value.uppercased()
    }

    var body: some View {
        if latestHistoryEntry != nil, let verdictTitle {
            Button(action: onTap) {
                HStack(spacing: 6) {
                    Text(verbatim: verdictSymbol)
                        .font(NLTypography.statusLine)
                        .foregroundStyle(verdictColor)

                    Text(verbatim: cleanTitle(verdictTitle))
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textPrimary)
                        .lineLimit(1)

                    Image(systemName: "chevron.right")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(NLColor.textTertiary)
                }
                .padding(.horizontal, NLSpacing.sm)
                .padding(.vertical, 6)
                .background(NLColor.backgroundBase.opacity(0.72), in: Capsule())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("home-last-result")
        } else {
            HStack(spacing: 6) {
                Text(verbatim: "—")
                    .font(NLTypography.statusLine)
                    .foregroundStyle(NLColor.textTertiary)
                Text(LocalizedStringKey("home.last_check.empty"))
                    .font(NLTypography.statusLine)
                    .foregroundStyle(NLColor.textTertiary)
                    .lineLimit(1)
            }
            .padding(.horizontal, NLSpacing.sm)
            .padding(.vertical, 6)
            .background(NLColor.backgroundBase.opacity(0.72), in: Capsule())
        }
    }
}
