import SwiftUI
import StoreKit
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

/// Snapshot assinado dos servidores candidatos para a pré-leitura regional
/// (Decisão 90), com a preferência manual salva em Ajustes.
struct RegionalSnapshotRequest {
    let snapshot: RegionalSelectionSnapshot
    let manualRegionID: String?
}

typealias RegionalSnapshotProvider = @MainActor () async -> RegionalSnapshotRequest?

struct DeepCheckFeatureView: View {
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dismiss) private var dismiss
    @Environment(\.locale) private var locale
    @Environment(\.requestReview) private var requestReview
    @State private var presentation: Presentation = .intro
    @State private var navigationPath: [NavigationScreen] = []
    @State private var samples: [ProbeSample] = []
    @State private var restSamples: [ProbeSample] = []
    @State private var coordinator: DeepCheckSessionCoordinator
    @State private var showingDetails = false
    @State private var hasCellularConsent = false
    @State private var hasTrackedCellularConsentShown = false
    @State private var measurementStartTime: Date?
    @State private var hasTrackedTerminalEvent = false
    @State private var reviewPromptTask: Task<Void, Never>?
    @State private var displayProgress: Double = 0.04
    /// Mapa de medição (comportamento do site): recebe a região escolhida e uma
    /// sonda por resposta UDP real lida do coordenador.
    @State private var routeMap: RouteMapController
    /// Pré-leitura regional antes do Check (Decisão 90, paridade com o Android).
    private let regionalSnapshotProvider: RegionalSnapshotProvider?
    @State private var hasSelectedRegion = false
    @State private var preReadTask: Task<Void, Never>?
    @State private var preReadCoordinator: RegionalPreReadCoordinator?
    /// A leitura do primeiro salto é uma cena exclusivamente visual do Check
    /// em Wi-Fi. Ela não altera as fases rest/load do coordenador nem seu
    /// contrato de telemetria.
    @State private var gatewayProbeTask: Task<Void, Never>?
    @State private var gatewayProbeSamples: [Double] = []
    @State private var hasCompletedGatewayProbe = false

    @State private var activeContext: ResolvedMeasurementContext
    /// Nome localizado do jogo, resolvido pelo catálogo em quem inicia esta
    /// tela — o Deep Check nunca deve hardcodar ou inferir o jogo sozinho.
    private let gameName: String
    private let catalogArtwork: RemoteCatalogArtwork?
    private let assetBaseURL: String?
    private let igdbArtworkCandidates: [RemoteCatalogArtworkCandidate]
    private let historyRepository: any MeasurementHistoryRepository
    private let analyticsTracker: any AnalyticsTracker
    private let reviewPromptCoordinator: ReviewPromptCoordinator
    private let usesFixture: Bool
    private let autoStart: Bool
    private let onMeasurementCompleted: (([ProbeSample], MeasurementHistoryEntry?) -> Void)?
    private let incomingDuel: HostDuelPayload?

    init(
        resolvedContext: ResolvedMeasurementContext,
        gameName: String,
        catalogArtwork: RemoteCatalogArtwork? = nil,
        assetBaseURL: String? = nil,
        igdbArtworkCandidates: [RemoteCatalogArtworkCandidate] = [],
        historyRepository: any MeasurementHistoryRepository = NoopMeasurementHistoryRepository(),
        analyticsTracker: any AnalyticsTracker = NoopAnalyticsTracker(),
        reviewPromptCoordinator: ReviewPromptCoordinator = ReviewPromptCoordinator(),
        autoStart: Bool = true,
        incomingDuel: HostDuelPayload? = nil,
        routeMap: RouteMapController? = nil,
        regionalSnapshotProvider: RegionalSnapshotProvider? = nil,
        onMeasurementCompleted: (([ProbeSample], MeasurementHistoryEntry?) -> Void)? = nil
    ) {
        self.regionalSnapshotProvider = regionalSnapshotProvider
        _activeContext = State(initialValue: resolvedContext)
        _routeMap = State(initialValue: routeMap ?? RouteMapController())
        self.gameName = gameName
        self.catalogArtwork = catalogArtwork
        self.assetBaseURL = assetBaseURL
        self.igdbArtworkCandidates = igdbArtworkCandidates
        self.historyRepository = historyRepository
        self.analyticsTracker = analyticsTracker
        self.reviewPromptCoordinator = reviewPromptCoordinator
        self.autoStart = autoStart
        self.incomingDuel = incomingDuel
        self.onMeasurementCompleted = onMeasurementCompleted
        usesFixture = UITestFixtures.isEnabled("-ui-fixture-deep-result") || UITestFixtures.isEnabled("-ui-fixture-deep-inconclusive")
        _coordinator = State(initialValue: MeasurementTransportFactory.deepCheckCoordinator(historyRepository: historyRepository))
        let initialPresentation: Presentation
        if UITestFixtures.isEnabled("-ui-fixture-deep-inconclusive") {
            initialPresentation = .inconclusive
        } else if usesFixture {
            initialPresentation = .result(UITestFixtures.validDeepResult, .measured)
        } else if autoStart && regionalSnapshotProvider != nil {
            initialPresentation = .selectingRegion
        } else if autoStart {
            initialPresentation = .measuring(.rest)
        } else {
            initialPresentation = .intro
        }
        _presentation = State(initialValue: initialPresentation)
        _navigationPath = State(initialValue: Self.navigationPath(for: initialPresentation))
    }

    var body: some View {
        NavigationStack(path: $navigationPath) {
            entryScreen
                .navigationDestination(for: NavigationScreen.self) { _ in
                    journeyScreen
                }
        }
        .preferredColorScheme(.dark)
        .onChange(of: navigationScreen, initial: false) { _, screen in
            switch screen {
            case .measurement:
                analyticsTracker.track(.screenViewed(screenName: "measurement"))
                navigationPath = [.measurement]
            case .terminal:
                analyticsTracker.track(.screenViewed(screenName: terminalScreenName))
                // Resultado é uma próxima tela real: o iOS faz o avanço
                // padrão a partir da medição em vez de trocar o conteúdo
                // dentro da mesma tela.
                if navigationPath.last == .measurement {
                    navigationPath.append(.terminal)
                } else {
                    navigationPath = [.terminal]
                }
            case nil:
                navigationPath = []
            }
        }
        .onChange(of: navigationPath, initial: false) { _, path in
            // Um gesto nativo de voltar a partir da jornada fecha a cobertura
            // inteira. Não mostramos a tela inicial por baixo de uma sessão
            // já terminada ou cancelada.
            guard let expected = navigationScreen else { return }
            if path.last != expected { cancelOrDismiss() }
        }
        .onAppear {
            trackNavigationScreen(navigationScreen)
            if autoStart && !usesFixture {
                start()
            }
        }
        .onChange(of: isMeasurementHapticsActive) { _, isActive in
            if !isActive {
                MeasurementHaptics.stop()
            }
        }
        .onChange(of: scenePhase, initial: false) { _, phase in
            if phase == .background {
                reviewPromptTask?.cancel()
                reviewPromptTask = nil
            }
            guard phase == .background else { return }
            if case .measuringGateway = presentation {
                cancelGatewayMeasurement()
                presentation = .cancelled
                return
            }
            if case .selectingRegion = presentation {
                cancelRegionalSelection()
                presentation = .cancelled
                return
            }
            Task { @MainActor in
                await coordinator.appDidEnterBackground()
                await refreshState()
            }
        }
        .onDisappear {
            reviewPromptTask?.cancel()
            reviewPromptTask = nil
            cancelGatewayMeasurement()
        }
        .sheet(isPresented: $showingDetails) {
            if case let .result(result, _) = presentation {
                let evaluation = readinessEvaluation(for: result)
                TechnicalDetailsView(
                    result: result,
                    evaluation: evaluation,
                    gameName: gameName,
                    regionName: friendlyRegion,
                    measuredAt: Date(),
                    confidence: activeContext.confidence,
                    onDismiss: { showingDetails = false }
                )
            }
        }
    }

    @ViewBuilder
    private var entryScreen: some View {
        Group {
            switch presentation {
            case .intro:
                intro
            case .requiresWiFi:
                requiresWiFi
            case .cellularConsent:
                cellularConsentView
            case .measuringGateway, .measuring, .selectingRegion, .result, .inconclusive, .noViableRegion, .cancelled:
                Color.clear
            }
        }
        .background(NolaggyScreenBackground())
        .navigationBarBackButtonHidden(true)
        .toolbarColorScheme(.dark, for: .navigationBar)
        .toolbarBackground(.hidden, for: .navigationBar)
    }

    @ViewBuilder
    private var journeyScreen: some View {
        ZStack {
            switch presentation {
            case .measuringGateway:
                gatewayMeasurementView
                    .transition(measurementSceneTransition)
            case let .measuring(phase):
                serverMeasurementView(phase)
                    .id("deep-check-measuring-view-\(phase)")
                    .transition(measurementSceneTransition)
            case .selectingRegion:
                selectingRegionView
                    .transition(measurementSceneTransition)
            case .noViableRegion:
                noViableRegionView
            case let .result(result, availability):
                resultView(result, availability: availability)
            case .inconclusive:
                inconclusiveResultView
            case .cancelled:
                terminal(kind: .cancelled)
            case .intro:
                intro
            case .requiresWiFi:
                requiresWiFi
            case .cellularConsent:
                cellularConsentView
            }
        }
        .background(NolaggyScreenBackground())
        .navigationBarBackButtonHidden(true)
        .toolbarColorScheme(.dark, for: .navigationBar)
        .toolbarBackground(.hidden, for: .navigationBar)
        .animation(.easeInOut(duration: 0.28), value: presentationTransitionID)
    }

    private var intro: some View {
        VStack(spacing: NLSpacing.xl) {
            titleHeader
            Spacer(minLength: NLSpacing.xs)
            VStack(spacing: NLSpacing.md) {
                Image(systemName: "arrow.left.arrow.right")
                    .font(.system(size: 32, weight: .medium))
                    .foregroundStyle(NLColor.accentPrimary)
                    .frame(width: 72, height: 72)
                    .background(NLColor.accentPrimarySubtle, in: Circle())
                    .accessibilityHidden(true)
                Text("deep_check.intro.title")
                    .font(NLTypography.headline)
                    .foregroundStyle(NLColor.textPrimary)
                Text("deep_check.intro.message")
                    .font(NLTypography.body)
                    .foregroundStyle(NLColor.textSecondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                Text("deep_check.intro.wifi")
                    .font(NLTypography.footnote)
                    .foregroundStyle(NLColor.textTertiary)
            }
            .padding(.horizontal, NLSpacing.xl)
            Spacer()
            VStack(spacing: NLSpacing.sm) {
                PrimaryButton(title: "deep_check.intro.start", action: { start() })
                    .accessibilityIdentifier("deep-check-start")
                PrimaryButton(title: "deep_check.intro.not_now", style: .secondaryOutline, action: { dismiss() })
            }
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
        .padding(.vertical, NLSpacing.lg)
    }

    private var requiresWiFi: some View {
        VStack(spacing: NLSpacing.xl) {
            titleHeader
            Spacer()
            VStack(spacing: NLSpacing.md) {
                Image(systemName: "wifi.slash")
                    .font(.system(size: 32, weight: .medium))
                    .foregroundStyle(NLColor.textSecondary)
                Text("deep_check.wifi.title").font(NLTypography.headline).foregroundStyle(NLColor.textPrimary)
                Text("deep_check.wifi.message")
                    .font(NLTypography.body).foregroundStyle(NLColor.textSecondary)
                    .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
                PrimaryButton(title: "deep_check.wifi.action", style: .secondaryOutline, action: { dismiss() })
            }
            Spacer()
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
    }

    private var cellularConsentView: some View {
        CellularDataConsentSheet(
            onConfirm: {
                analyticsTracker.track(.mobileDataConsentAction(
                    gameID: activeContext.context.gameID,
                    platform: activeContext.context.platform.rawValue,
                    action: "accepted"
                ))
                hasCellularConsent = true
                presentation = .measuring(.rest)
                start(withConsent: true)
            },
            onCancel: {
                analyticsTracker.track(.mobileDataConsentAction(
                    gameID: activeContext.context.gameID,
                    platform: activeContext.context.platform.rawValue,
                    action: "declined"
                ))
                dismiss()
            }
        )
    }

    private var restBaselineText: String? {
        let rtts = restSamples.compactMap(\.roundTripMilliseconds)
        guard rtts.count >= 2 else { return nil }
        let sorted = rtts.sorted()
        let mid = sorted.count / 2
        let p50 = sorted.count % 2 == 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2.0
        let diffs = zip(rtts, rtts.dropFirst()).map { abs($1 - $0) }
        let jitter = diffs.isEmpty ? 0.0 : diffs.reduce(0, +) / Double(diffs.count)
        let format = NSLocalizedString("deep_check.rest_baseline_format", comment: "")
        let resolvedFormat = format == "deep_check.rest_baseline_format"
            ? "Repouso observado: %d ms · %d ms jitter"
            : format
        return String(format: resolvedFormat, Int(p50.rounded()), Int(jitter.rounded()))
    }

    private var currentCancellationStage: String {
        switch presentation {
        case .cellularConsent: return "consent"
        // A leitura local ocorre antes da seleção regional; preservamos os
        // quatro buckets documentados pela telemetria.
        case .measuringGateway: return "preread"
        case .selectingRegion: return "preread"
        case .measuring(.rest): return "rest"
        case .measuring(.load): return "load"
        default: return "unknown"
        }
    }

    private var friendlyRegion: String {
        let ident = locale.identifier.lowercased()
        let lang = ident.hasPrefix("pt") ? "pt-BR" : (ident.hasPrefix("es") ? "es" : "en")
        return GlobalProbeRegistry.friendlyLabel(for: activeContext.regionID, languageCode: lang)
    }

    /// Cena 1 do Wi-Fi: primeiro salto local, sem mapa nem rota externa.
    private var gatewayMeasurementView: some View {
        return VStack(spacing: NLSpacing.lg) {
            titleHeader
            Spacer(minLength: NLSpacing.xs)

            GatewayMeasurementTrail(
                samples: gatewayProbeSamples,
                plannedSampleCount: 5,
                isComplete: hasCompletedGatewayProbe
            )
            .accessibilityIdentifier("gateway-measurement-trail")

            Spacer()
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
    }

    /// Cena 2: mapa e a rota de referência. A trilha local não reaparece aqui.
    private func serverMeasurementView(_ phase: DeepCheckPhase) -> some View {
        VStack(spacing: NLSpacing.lg) {
            titleHeader

            // Mesmo mapa do site: câmera se aproxima da região escolhida e
            // cada resposta real sai de "Você", chega e volta.
            RouteMapPresentation.mapView(routeMap)
                .aspectRatio(4 / 3, contentMode: .fit)
                .frame(maxWidth: .infinity)
                .layoutPriority(-1)
                .accessibilityIdentifier("measurement-route-map")

            Spacer(minLength: NLSpacing.xs)

            ServerMeasurementStatus(
                regionName: friendlyRegion,
                samples: samples,
                progress: displayProgress,
                isUnderLoad: phase == .load
            )

            if phase == .load, let restBaselineText {
                Text(restBaselineText)
                    .font(NLTypography.statusLine)
                    .foregroundStyle(NLColor.textSecondary)
                    .multilineTextAlignment(.center)
                    .accessibilityIdentifier("measurement-rest-baseline")
            }

            Spacer()
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
    }

    /// Escolha do servidor: a varredura do mapa recebe cada sonda real da pré-leitura.
    private var selectingRegionView: some View {
        VStack(spacing: NLSpacing.lg) {
            titleHeader
            RouteMapPresentation.mapView(routeMap)
                .aspectRatio(4 / 3, contentMode: .fit)
                .frame(maxWidth: .infinity)
                .layoutPriority(-1)
                .accessibilityIdentifier("measurement-route-map")
            Spacer(minLength: NLSpacing.xs)
            ServerLocatingStatus()
                .accessibilityIdentifier("regional-selection-confirming")
            Spacer()
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
    }

    private var noViableRegionView: some View {
        VStack(spacing: 0) {
            titleHeader
            Spacer()
            VStack(spacing: NLSpacing.md) {
                Text("regional_selection.no_viable.title")
                    .font(NLTypography.headline)
                    .foregroundStyle(NLColor.textPrimary)
                    .multilineTextAlignment(.center)
                Text("regional_selection.no_viable.message")
                    .font(NLTypography.body)
                    .foregroundStyle(NLColor.textSecondary)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                PrimaryButton(title: "quick_check.retry", action: restart)
                    .accessibilityIdentifier("regional-selection-retry")
                    .padding(.top, NLSpacing.sm)
            }
            Spacer()
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
    }

    private func resultView(_ result: DeepCheckResult, availability: DeepCheckLoadAvailability) -> some View {
        let restMetrics = result.restResult.metrics
        let restTotal = restMetrics.validResponseCount + restMetrics.timeoutCount + restMetrics.invalidResponseCount
        return CheckCompletoResultView(
            result: result,
            profileID: activeContext.profileID,
            candidateProfileIds: activeContext.candidateProfileIds,
            gameID: activeContext.context.gameID,
            gameName: gameName,
            platform: .iphone,
            regionFriendlyName: friendlyRegion,
            regionID: activeContext.regionID,
            destinationKind: destinationKind,
            isWiFi: activeContext.observedPhoneNetwork == .wifi,
            catalogArtwork: catalogArtwork,
            assetBaseURL: assetBaseURL,
            igdbArtworkCandidates: igdbArtworkCandidates,
            validResponseCount: restMetrics.validResponseCount,
            totalResponseCount: restTotal > 0 ? restTotal : ProbeAcceptancePolicy.plannedProbeCount,
            showDetails: {
                let evaluation = readinessEvaluation(for: result)
                analyticsTracker.track(.detailsViewed(
                    gameID: activeContext.context.gameID,
                    platform: Platform.iphone.rawValue
                ))
                if !evaluation.findings.isEmpty {
                    analyticsTracker.track(.recommendationsViewed(
                        gameID: activeContext.context.gameID,
                        platform: Platform.iphone.rawValue,
                        count: evaluation.findings.count
                    ))
                }
                showingDetails = true
            },
            retry: restart,
            exit: cancelOrDismiss,
            incomingDuel: incomingDuel,
            onShareChannel: { channel in
                analyticsTracker.track(.resultShared(
                    gameID: activeContext.context.gameID,
                    platform: Platform.iphone.rawValue,
                    channel: channel
                ))
            }
        )
        .onAppear {
            let evaluation = readinessEvaluation(for: result)
            analyticsTracker.track(.resultViewed(
                gameID: activeContext.context.gameID,
                platform: Platform.iphone.rawValue,
                resultClass: evaluation.verdict.rawValue
            ))
        }
    }

    private func readinessEvaluation(for result: DeepCheckResult?) -> GameReadinessEvaluation {
        if let candidateProfileIds = activeContext.candidateProfileIds {
            return GameReadinessEvaluator.evaluateConservative(
                deepCheckResult: result,
                candidateProfiles: candidateProfileIds,
                confidence: activeContext.confidence
            )
        }
        return GameReadinessEvaluator.evaluate(
            deepCheckResult: result,
            profile: activeContext.profileID,
            confidence: activeContext.confidence
        )
    }

    private var inconclusiveResultView: some View {
        let observed = restSamples.isEmpty ? samples : restSamples
        let validCount = observed.filter(\.isValidResponse).count
        let totalCount = observed.isEmpty ? ProbeAcceptancePolicy.plannedProbeCount : observed.count
        return CheckCompletoResultView(
            result: nil,
            profileID: activeContext.profileID,
            candidateProfileIds: activeContext.candidateProfileIds,
            gameID: activeContext.context.gameID,
            gameName: gameName,
            platform: .iphone,
            regionFriendlyName: friendlyRegion,
            destinationKind: destinationKind,
            isWiFi: activeContext.observedPhoneNetwork == .wifi,
            catalogArtwork: catalogArtwork,
            assetBaseURL: assetBaseURL,
            igdbArtworkCandidates: igdbArtworkCandidates,
            validResponseCount: validCount,
            totalResponseCount: totalCount,
            retry: restart,
            exit: cancelOrDismiss
        )
        .onAppear {
            analyticsTracker.track(.resultViewed(
                gameID: activeContext.context.gameID,
                platform: Platform.iphone.rawValue,
                resultClass: GameReadinessVerdict.inconclusive.rawValue
            ))
        }
    }

    private var destinationKind: RouteDestinationKind {
        activeContext.strategy == .dedicatedServer ? .dedicatedServer : .regionalReference
    }

    private func terminal(kind: StatusMessage.Kind) -> some View {
        VStack(spacing: 0) {
            titleHeader
            Spacer()
            VStack(spacing: 12) {
                Text(LocalizedStringKey("check.alert.network_changed.title"))
                    .font(.system(size: 28, weight: .bold, design: .rounded))
                    .foregroundStyle(NLColor.textPrimary)
                    .multilineTextAlignment(.center)

                Text(LocalizedStringKey("check.alert.network_changed.message"))
                    .font(.system(size: 14))
                    .foregroundStyle(NLColor.textSecondary)
                    .multilineTextAlignment(.center)
                    .padding(.bottom, 12)

                Button(action: restart) {
                    Text(LocalizedStringKey("check.alert.retry"))
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(NLColor.textPrimary)
                        .padding(.horizontal, 19)
                        .frame(height: 48)
                        .background(
                            RoundedRectangle(cornerRadius: 13, style: .continuous)
                                .stroke(NLColor.borderStrong, lineWidth: 1)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("retry-check")
            }
            Spacer()
        }
        .padding(.horizontal, NLSpacing.screenMarginHorizontal)
    }

    private var titleHeader: some View {
        HStack(spacing: NLSpacing.sm) {
            Text(gameName)
                .font(NLTypography.subheadline)
                .foregroundStyle(NLColor.textPrimary)
                .lineLimit(1)
                .truncationMode(.tail)

            Spacer(minLength: NLSpacing.sm)

            Button(action: cancelOrDismiss) {
                Text(LocalizedStringKey("check.cancel"))
                    .font(NLTypography.body)
                    .foregroundStyle(NLColor.textSecondary)
                    .frame(minHeight: 44)
            }
            .accessibilityIdentifier("deep-check-back")
        }
        .frame(height: 52)
    }

    private var isResultPresentation: Bool {
        switch presentation {
        case .result, .inconclusive:
            true
        default:
            false
        }
    }

    private var isMeasurementHapticsActive: Bool {
        if case .measuring = presentation {
            return true
        }
        return false
    }

    private var navigationScreen: NavigationScreen? {
        switch presentation {
        case .measuringGateway, .measuring, .selectingRegion:
            .measurement
        case .result, .inconclusive, .noViableRegion, .cancelled:
            .terminal
        case .intro, .requiresWiFi, .cellularConsent:
            nil
        }
    }

    private static func navigationPath(for presentation: Presentation) -> [NavigationScreen] {
        switch presentation {
        case .measuringGateway, .measuring, .selectingRegion:
            [.measurement]
        case .result, .inconclusive, .noViableRegion, .cancelled:
            [.terminal]
        case .intro, .requiresWiFi, .cellularConsent:
            []
        }
    }

    private func start(withConsent: Bool = false) {
        Task { @MainActor in
            // A sessão ainda não existe neste ponto, então o contexto não tem a
            // interface observada. A cena local decide pelo estado atual da
            // interface, da mesma forma que a Home, antes de iniciar o Check.
            let interface = await NWPathWiFiAvailability().currentInterface()
            guard !Task.isCancelled else { return }

            if interface == .wifi, !hasCompletedGatewayProbe {
                transitionToMeasurementScene(.measuringGateway)
                startGatewayMeasurement(withConsent: withConsent)
                return
            }
            if let regionalSnapshotProvider, !hasSelectedRegion {
                beginRegionalSelection(regionalSnapshotProvider, withConsent: withConsent)
                return
            }

            RouteMapPresentation.ensureUser(routeMap)
            routeMap.selectRegion(activeContext.regionID)
            let probePlan = QuickCheckPlan(endpoint: MeasurementEndpoint(
                host: activeContext.destination.host,
                port: activeContext.destination.port,
                protocolKind: activeContext.destination.protocolKind
            ))
            let plan = DeepCheckPlan(restProbePlan: probePlan, loadProbePlan: probePlan, loadRequest: LoadRequest(url: DeepCheckLoadEndpoint.pilot))
            do {
                let session = try await coordinator.start(
                    resolvedContext: activeContext,
                    plan: plan,
                    hasCellularConsent: withConsent || hasCellularConsent
                )
                activeContext = session.resolvedContext
                RouteMapPresentation.ensureUser(routeMap)
                routeMap.selectRegion(activeContext.regionID)
                measurementStartTime = Date()
                hasTrackedTerminalEvent = false
                let networkType = activeContext.observedPhoneNetwork?.rawValue ?? "unknown"
                analyticsTracker.track(.lagcheckStarted(
                    gameID: activeContext.context.gameID,
                    platform: activeContext.context.platform.rawValue,
                    networkType: networkType,
                    regionID: activeContext.regionID
                ))
                await refreshState()
                await waitForTerminalState()
            } catch DeepCheckSessionError.requiresCellularConsent {
                presentCellularConsent()
            } catch DeepCheckSessionError.requiresWiFi {
                presentRequiresWiFi()
            } catch {
                presentation = .cancelled
                if !hasTrackedTerminalEvent {
                    hasTrackedTerminalEvent = true
                    analyticsTracker.track(.lagcheckCancelled(
                        gameID: activeContext.context.gameID,
                        platform: activeContext.context.platform.rawValue,
                        networkType: activeContext.observedPhoneNetwork?.rawValue ?? "unknown",
                        regionID: activeContext.regionID,
                        reason: "error",
                        stage: currentCancellationStage
                    ))
                }
            }
        }
    }

    /// Pré-leitura regional (Decisão 90): mede os servidores candidatos e escolhe
    /// pela menor latência UDP. Cada sonda real aparece na varredura do mapa.
    private func beginRegionalSelection(_ provider: @escaping RegionalSnapshotProvider, withConsent: Bool) {
        transitionToMeasurementScene(.selectingRegion)
        analyticsTracker.track(.screenViewed(screenName: "regional_selection"))
        RouteMapPresentation.beginSession(routeMap)
        preReadTask?.cancel()
        preReadTask = Task { @MainActor in
            guard let request = await provider() else {
                // Sem snapshot de candidatos: mede a rota já resolvida pelo catálogo.
                guard !Task.isCancelled else { return }
                hasSelectedRegion = true
                start(withConsent: withConsent)
                return
            }
            let outcome = await runRegionalPreRead(request)
            guard !Task.isCancelled, case .selectingRegion = presentation else { return }
            switch outcome {
            case let .selected(resolved):
                activeContext = resolved
                hasSelectedRegion = true
                routeMap.selectRegion(resolved.regionID)
                transitionToMeasurementScene(.measuring(.rest))
                start(withConsent: withConsent)
            case .noViable:
                presentSetupInconclusive(reason: "regional_selection_inconclusive")
                presentation = .noViableRegion
            case .interrupted:
                presentation = .cancelled
            }
        }
    }

    private enum PreReadOutcome {
        case selected(ResolvedMeasurementContext)
        case noViable
        case interrupted
    }

    private func runRegionalPreRead(_ request: RegionalSnapshotRequest) async -> PreReadOutcome {
        let coordinator = RegionalPreReadCoordinator(collector: MeasurementTransportFactory.regionalPreReadCollector(
            onEvent: RouteMapPresentation.preReadEventHandler(for: routeMap)
        ))
        preReadCoordinator = coordinator
        defer { preReadCoordinator = nil }
        // Troca de rede descarta a pré-leitura, como no restante do Check.
        let interruption = PreReadInterruption()
        let pathChanges = MeasurementTransportFactory.pathObserver().pathChanges()
        let pathTask = Task {
            for await _ in pathChanges {
                interruption.mark()
                await coordinator.cancel()
                return
            }
        }
        defer { pathTask.cancel() }
        do {
            let decision = try await coordinator.select(snapshot: request.snapshot, manualRegionID: request.manualRegionID)
            if case let .selected(selection) = decision { return .selected(selection.selected.resolvedContext) }
            return .noViable
        } catch RegionalSelectionError.manualCandidateNotAllowed where request.manualRegionID != nil {
            return await runRegionalPreRead(RegionalSnapshotRequest(snapshot: request.snapshot, manualRegionID: nil))
        } catch {
            return interruption.isMarked || Task.isCancelled ? .interrupted : .noViable
        }
    }

    private func cancelRegionalSelection() {
        preReadTask?.cancel()
        preReadTask = nil
        let coordinator = preReadCoordinator
        Task { await coordinator?.cancel() }
    }

    /// Coleta cinco respostas reais do gateway, uma por vez, para que a cena
    /// local possa atualizar ping e jitter conforme a leitura chega. Falta de
    /// resposta fica explícita; nunca é convertida em zero ou em diagnóstico.
    private func startGatewayMeasurement(withConsent: Bool) {
        gatewayProbeTask?.cancel()
        gatewayProbeSamples = []
        hasCompletedGatewayProbe = false
        gatewayProbeTask = Task { @MainActor in
            let prober = BSDWiFiLocalGatewayProber()
            for _ in 0..<5 {
                guard !Task.isCancelled else { return }
                let telemetry = await prober.probeLocalGateway(
                    sampleCount: 1,
                    timeoutPerSampleSeconds: 0.5
                )
                guard !Task.isCancelled else { return }
                if let rtt = telemetry.gatewayRTTMedianMs {
                    gatewayProbeSamples.append(rtt)
                }
            }

            guard !Task.isCancelled else { return }
            hasCompletedGatewayProbe = true
            try? await Task.sleep(for: .milliseconds(650))
            guard !Task.isCancelled else { return }
            start(withConsent: withConsent)
        }
    }

    private func cancelGatewayMeasurement() {
        gatewayProbeTask?.cancel()
        gatewayProbeTask = nil
    }

    private func waitForTerminalState() async {
        while true {
            if let progress = await coordinator.measurementProgress() {
                samples = progress.receivedSamples
                restSamples = progress.restSamples
                routeMap.ingestProbeResponses(
                    progress.receivedSamples.map(\.roundTripMilliseconds),
                    phase: String(describing: progress.phase)
                )
                // Rótulo "Região · N ms": mediana do repouso, como o restMs do site.
                let rest = progress.phase == .rest ? progress.receivedSamples : progress.restSamples
                routeMap.setSelectedMs(RouteMapPresentation.median(rest.compactMap(\.roundTripMilliseconds)))
            }
            await refreshState()
            updateDisplayProgress()
            guard case .measuring = presentation else {
                displayProgress = 1.0
                return
            }
            try? await Task.sleep(for: .milliseconds(100))
        }
    }

    private func updateDisplayProgress() {
        let count = Double(samples.count)
        let maxPerPhase = Double(ProbeAcceptancePolicy.plannedProbeCount)
        let target: Double
        let cap: Double

        switch presentation {
        case .measuring(.rest):
            target = min(0.48, max(0.04, (count / maxPerPhase) * 0.48))
            cap = 0.49
        case .measuring(.load):
            target = min(0.97, max(0.50, 0.50 + (count / maxPerPhase) * 0.47))
            cap = 0.98
        case .result, .inconclusive:
            displayProgress = 1.0
            return
        default:
            return
        }

        if displayProgress < target {
            displayProgress = min(target, displayProgress + max(0.008, (target - displayProgress) * 0.35))
        } else if displayProgress < cap {
            displayProgress = min(cap, displayProgress + 0.0018)
        }
    }

    private func refreshState() async {
        switch await coordinator.sessionState() {
        case .idle: break
        case .requiresWiFi: presentRequiresWiFi()
        case .requiresCellularConsent: presentCellularConsent()
        case let .measuring(_, phase): transitionToMeasurementScene(.measuring(phase))
        case let .completed(_, .completed(result), availability):
            presentation = .result(result, availability)
            let entry = MeasurementHistoryEntry.completedDeepCheck(resolvedContext: activeContext, result: result)
            let completedSamples = samples.isEmpty ? restSamples : samples
            onMeasurementCompleted?(completedSamples, entry)

            // Decisão 75 (Fase 2 / Item 6): Gravação do snapshot real para Widgets iOS 17
            // Apenas grava quando o veredito for conclusivo e houver medição de latência válida
            if let verdict = entry.readinessVerdict, verdict != .inconclusive,
               let p50 = result.restResult.metrics.p50Milliseconds, p50 > 0 {
                let widgetSnapshot = WidgetTelemetrySnapshot(
                    gameID: activeContext.context.gameID,
                    gameName: gameName,
                    regionLabel: friendlyRegion,
                    verdict: verdict,
                    rttMedianMs: p50,
                    jitterMs: result.restResult.metrics.jitterMilliseconds ?? 0.0,
                    packetLossPercentage: result.restResult.metrics.packetLossPercentage,
                    bufferbloatGrade: result.metrics.loadImpact?.bufferbloatGrade.rawValue,
                    platform: .iphone,
                    declaredExternalLink: nil,
                    capturedAt: Date()
                )
                if WidgetArtworkSnapshotWriter.saveArtwork(forGameID: activeContext.context.gameID) {
                    SharedAppGroupStore.shared.saveLatestSnapshot(widgetSnapshot)
                } else {
                    SharedAppGroupStore.shared.clearSnapshot()
                }
                WidgetArtworkSnapshotWriter.refreshWidget()
            } else {
                SharedAppGroupStore.shared.clearSnapshot()
                WidgetArtworkSnapshotWriter.refreshWidget()
            }

            if !hasTrackedTerminalEvent {
                hasTrackedTerminalEvent = true

                // Decisão 77: Sistema Unificado de Avaliação In-App (Apple StoreKit)
                // Disparo de delight oportuno: executado estritamente 1 vez por sessão concluída (idempotência),
                // apenas em veredito .ready, 3 checks acumulados e cancelável se a tela for fechada ou entrar em background
                if let verdict = entry.readinessVerdict, verdict == .ready {
                    if reviewPromptCoordinator.recordMeasurementCompleted(verdict: verdict) {
                        analyticsTracker.track(.reviewPromptRequested)
                        reviewPromptTask = Task { @MainActor in
                            try? await Task.sleep(for: .milliseconds(1500))
                            guard !Task.isCancelled, scenePhase == .active else { return }
                            reviewPromptCoordinator.recordPromptPresented()
                            analyticsTracker.track(.reviewPromptLaunched)
                            requestReview()
                        }
                    }
                }

                let duration = measurementStartTime.map { Date().timeIntervalSince($0) } ?? 0.0
                analyticsTracker.track(.lagcheckCompleted(
                    gameID: activeContext.context.gameID,
                    platform: activeContext.context.platform.rawValue,
                    networkType: activeContext.observedPhoneNetwork?.rawValue ?? "unknown",
                    regionID: activeContext.regionID,
                    resultClass: result.restResult.resultClass.rawValue,
                    durationSeconds: duration
                ))
            }

        case .completed:
            presentation = .inconclusive
            if !hasTrackedTerminalEvent {
                hasTrackedTerminalEvent = true
                analyticsTracker.track(.lagcheckInconclusive(
                    gameID: activeContext.context.gameID,
                    platform: activeContext.context.platform.rawValue,
                    networkType: activeContext.observedPhoneNetwork?.rawValue ?? "unknown",
                    regionID: activeContext.regionID,
                    reason: "insufficient_samples"
                ))
            }
        case let .cancelled(_, reason):
            if reason == .poorSampleQuality {
                presentation = .inconclusive
                if !hasTrackedTerminalEvent {
                    hasTrackedTerminalEvent = true
                    analyticsTracker.track(.lagcheckInconclusive(
                        gameID: activeContext.context.gameID,
                        platform: activeContext.context.platform.rawValue,
                        networkType: activeContext.observedPhoneNetwork?.rawValue ?? "unknown",
                        regionID: activeContext.regionID,
                        reason: "poor_sample_quality"
                    ))
                }
            } else {
                presentation = .cancelled
                if !hasTrackedTerminalEvent {
                    hasTrackedTerminalEvent = true
                    analyticsTracker.track(.lagcheckCancelled(
                        gameID: activeContext.context.gameID,
                        platform: activeContext.context.platform.rawValue,
                        networkType: activeContext.observedPhoneNetwork?.rawValue ?? "unknown",
                        regionID: activeContext.regionID,
                        reason: "cancelled",
                        stage: currentCancellationStage
                    ))
                }
            }
        }
    }

    private func restart() {
        analyticsTracker.track(.retestStarted(
            gameID: activeContext.context.gameID,
            platform: activeContext.context.platform.rawValue
        ))
        samples = []
        restSamples = []
        hasTrackedTerminalEvent = false
        hasTrackedCellularConsentShown = false
        cancelGatewayMeasurement()
        gatewayProbeSamples = []
        hasCompletedGatewayProbe = false
        // Como no Android: tentar de novo refaz a escolha do servidor.
        hasSelectedRegion = false
        cancelRegionalSelection()
        if autoStart {
            presentation = .measuring(.rest)
            start(withConsent: hasCellularConsent)
        } else {
            presentation = .intro
        }
    }

    private func cancelOrDismiss() {
        cancelGatewayMeasurement()
        cancelRegionalSelection()
        Task { @MainActor in
            if let session = await coordinator.currentSession() { await coordinator.cancel(id: session.id) }
            dismiss()
        }
    }

    private func presentCellularConsent() {
        presentation = .cellularConsent
        guard !hasTrackedCellularConsentShown else { return }
        hasTrackedCellularConsentShown = true
        analyticsTracker.track(.screenViewed(screenName: "mobile_data_consent"))
        analyticsTracker.track(.mobileDataConsentShown(
            gameID: activeContext.context.gameID,
            platform: activeContext.context.platform.rawValue
        ))
    }

    private func presentRequiresWiFi() {
        presentation = .requiresWiFi
        analyticsTracker.track(.screenViewed(screenName: "connection_required"))
        presentSetupInconclusive(reason: "connection_required")
    }

    private func presentSetupInconclusive(reason: String) {
        analyticsTracker.track(.checkSetupInconclusive(
            gameID: activeContext.context.gameID,
            platform: activeContext.context.platform.rawValue,
            reason: reason
        ))
    }

    private func trackNavigationScreen(_ screen: NavigationScreen?) {
        switch screen {
        case .measurement:
            analyticsTracker.track(.screenViewed(screenName: "measurement"))
        case .terminal:
            analyticsTracker.track(.screenViewed(screenName: terminalScreenName))
        case nil:
            break
        }
    }

    private var terminalScreenName: String {
        switch presentation {
        case .result, .inconclusive:
            "verdict"
        case .noViableRegion:
            "check_setup_inconclusive"
        case .cancelled:
            "check_cancelled"
        case .intro, .requiresWiFi, .cellularConsent, .measuringGateway, .selectingRegion, .measuring:
            "verdict"
        }
    }

    private var presentationTransitionID: String {
        switch presentation {
        case .measuringGateway: "gateway"
        case .selectingRegion: "locating-server"
        case .measuring(.rest): "measuring-server-rest"
        case .measuring(.load): "measuring-server-load"
        case .intro: "intro"
        case .requiresWiFi: "requires-wifi"
        case .cellularConsent: "cellular-consent"
        case .result: "result"
        case .inconclusive: "inconclusive"
        case .noViableRegion: "no-viable-region"
        case .cancelled: "cancelled"
        }
    }

    private var measurementSceneTransition: AnyTransition {
        .asymmetric(
            insertion: .opacity.combined(with: .move(edge: .trailing)),
            removal: .opacity.combined(with: .move(edge: .leading))
        )
    }

    private func transitionToMeasurementScene(_ nextPresentation: Presentation) {
        withAnimation(.easeInOut(duration: 0.32)) {
            presentation = nextPresentation
        }
    }

    private enum Presentation {
        case intro
        case requiresWiFi
        case cellularConsent
        case measuringGateway
        case selectingRegion
        case measuring(DeepCheckPhase)
        case result(DeepCheckResult, DeepCheckLoadAvailability)
        case inconclusive
        case noViableRegion
        case cancelled
    }

    private enum NavigationScreen: Hashable {
        case measurement
        case terminal
    }
}

/// A primeira cena do Check em Wi-Fi. Representa somente o trecho entre o
/// iPhone e o roteador, sem concluir nada sobre a rede ou a rota externa.
private struct GatewayMeasurementTrail: View {
    let samples: [Double]
    let plannedSampleCount: Int
    let isComplete: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var startedAt = Date()

    private var currentPing: Double? { samples.last }

    private var jitter: Double? {
        guard samples.count >= 2 else { return nil }
        let deltas = zip(samples, samples.dropFirst()).map { abs($1 - $0) }
        return deltas.reduce(0, +) / Double(deltas.count)
    }

    private var progress: Double {
        min(1, Double(samples.count) / Double(plannedSampleCount))
    }

    var body: some View {
        VStack(spacing: NLSpacing.lg) {
            route

            if isComplete {
                if samples.isEmpty {
                    Text("deep_check.gateway.unavailable")
                        .font(NLTypography.statusCopy)
                        .foregroundStyle(NLColor.textPrimary)
                        .multilineTextAlignment(.center)
                } else {
                    Text("deep_check.gateway.complete")
                        .font(NLTypography.statusCopy)
                        .foregroundStyle(NLColor.textPrimary)
                        .multilineTextAlignment(.center)
                }
            } else {
                Text("deep_check.gateway.measuring")
                    .font(NLTypography.statusCopy)
                    .foregroundStyle(NLColor.textPrimary)
                    .multilineTextAlignment(.center)
            }

            HStack(spacing: NLSpacing.xl) {
                LiveMetric(title: "deep_check.metric.ping", value: formattedMilliseconds(currentPing))
                LiveMetric(title: "deep_check.metric.jitter", value: formattedMilliseconds(jitter))
            }
            .accessibilityIdentifier("gateway-measurement-values")

            progressLine

            if isComplete {
                Text("deep_check.gateway.complete_progress")
                    .font(NLTypography.monospaceMetrics)
                    .foregroundStyle(NLColor.textTertiary)
            } else {
                Text("deep_check.gateway.progress")
                    .font(NLTypography.monospaceMetrics)
                    .foregroundStyle(NLColor.textTertiary)
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var route: some View {
        TimelineView(.animation) { context in
            let cycle = context.date.timeIntervalSince(startedAt).truncatingRemainder(dividingBy: 1.25) / 1.25
            ZStack(alignment: .top) {
                GeometryReader { proxy in
                    let y: CGFloat = 25.5
                    let startX = proxy.size.width * 0.25
                    let endX = proxy.size.width * 0.75
                    Path { path in
                        path.move(to: CGPoint(x: startX, y: y))
                        path.addLine(to: CGPoint(x: endX, y: y))
                    }
                    .stroke(NLColor.borderStrong, lineWidth: 1.5)

                    if !reduceMotion, !isComplete {
                        Circle()
                            .fill(NLColor.gamerPurple)
                            .frame(width: 10, height: 10)
                            .shadow(color: NLColor.gamerPurple.opacity(0.6), radius: 5)
                            .position(x: startX + (endX - startX) * cycle, y: y)
                    }
                }
                .frame(height: 51)

                HStack(spacing: 0) {
                    node(icon: "iphone", title: "check.node.iphone", isCurrent: !isComplete)
                        .frame(maxWidth: .infinity)
                    node(icon: "wifi", title: "deep_check.gateway.router", isCurrent: true)
                        .frame(maxWidth: .infinity)
                }
            }
        }
        .frame(height: 98)
    }

    private func node(icon: String, title: LocalizedStringKey, isCurrent: Bool) -> some View {
        VStack(spacing: NLSpacing.sm) {
            Image(systemName: icon)
                .font(.system(size: 20, weight: .semibold))
                .foregroundStyle(isCurrent ? NLColor.gamerPurple : NLColor.textPrimary)
                .frame(width: 51, height: 51)
                .background(NLColor.surface, in: Circle())
                .overlay {
                    Circle().stroke(
                        isCurrent ? NLColor.gamerPurple : NLColor.borderStrong,
                        lineWidth: NLStroke.hairline
                    )
                }
            Text(title)
                .font(NLTypography.monospaceSubtitle)
                .foregroundStyle(NLColor.textTertiary)
        }
    }

    private var progressLine: some View {
        GeometryReader { proxy in
            ZStack(alignment: .leading) {
                Capsule().fill(NLColor.surface).frame(height: 4)
                Capsule()
                    .fill(NLColor.gamerPurple)
                    .frame(width: max(8, proxy.size.width * progress), height: 4)
                    .animation(.easeInOut(duration: 0.25), value: progress)
            }
        }
        .frame(height: 4)
        .padding(.horizontal, NLSpacing.md)
    }
}

/// A segunda cena substitui a trilha de três nós: o mapa permanece protagonista
/// e as métricas recebidas da rota de referência aparecem sem criar uma pilha.
private struct ServerMeasurementStatus: View {
    let regionName: String
    let samples: [ProbeSample]
    let progress: Double
    let isUnderLoad: Bool

    private var currentPing: Double? { samples.last?.roundTripMilliseconds }

    private var jitter: Double? {
        let rtts = samples.compactMap(\.roundTripMilliseconds)
        guard rtts.count >= 2 else { return nil }
        let deltas = zip(rtts, rtts.dropFirst()).map { abs($1 - $0) }
        return deltas.reduce(0, +) / Double(deltas.count)
    }

    var body: some View {
        VStack(spacing: NLSpacing.md) {
            Text(verbatim: AppLocalization.format("deep_check.server.measuring_region %@", regionName))
                .font(NLTypography.statusCopy)
                .foregroundStyle(NLColor.textPrimary)
                .multilineTextAlignment(.center)
                .accessibilityIdentifier("server-measurement-status")

            HStack(spacing: NLSpacing.xl) {
                LiveMetric(title: "deep_check.metric.ping", value: formattedMilliseconds(currentPing))
                LiveMetric(title: "deep_check.metric.jitter", value: formattedMilliseconds(jitter))
                if isUnderLoad {
                    LiveMetric(title: "deep_check.metric.load", value: String(localized: "deep_check.metric.active"))
                }
            }

            GeometryReader { proxy in
                ZStack(alignment: .leading) {
                    Capsule().fill(NLColor.surface).frame(height: 4)
                    Capsule()
                        .fill(NLColor.gamerPurple)
                        .frame(width: max(8, proxy.size.width * progress), height: 4)
                        .animation(.easeInOut(duration: 0.35), value: progress)
                }
            }
            .frame(height: 4)
            .padding(.horizontal, NLSpacing.md)

            Text(isUnderLoad ? LocalizedStringKey("check.phase.load") : LocalizedStringKey("check.phase.rest"))
                .font(NLTypography.monospaceMetrics)
                .foregroundStyle(NLColor.textTertiary)
                .accessibilityIdentifier("phase")
        }
        .accessibilityElement(children: .combine)
    }
}

private struct ServerLocatingStatus: View {
    var body: some View {
        HStack(spacing: NLSpacing.sm) {
            ProgressView()
                .tint(NLColor.accentPrimary)
                .accessibilityHidden(true)
            Text("deep_check.server.locating")
                .font(NLTypography.body)
                .foregroundStyle(NLColor.textPrimary)
        }
        .frame(maxWidth: .infinity, minHeight: NLSizing.statusMessageMinHeight, alignment: .leading)
        .padding(NLSpacing.cardPadding)
        .background(NLColor.backgroundRaised, in: RoundedRectangle(cornerRadius: NLRadius.card))
        .accessibilityElement(children: .combine)
    }
}

private struct LiveMetric: View {
    let title: LocalizedStringKey
    let value: String

    var body: some View {
        VStack(spacing: NLSpacing.xxs) {
            Text(value)
                .font(NLTypography.monospaceMetrics)
                .foregroundStyle(NLColor.textPrimary)
            Text(title)
                .font(NLTypography.monospaceSubtitle)
                .foregroundStyle(NLColor.textTertiary)
        }
    }
}

private func formattedMilliseconds(_ value: Double?) -> String {
    guard let value else { return "—" }
    return "\(Int(value.rounded())) ms"
}

/// Marca, de forma segura entre tarefas, que a rede mudou durante a pré-leitura.
private final class PreReadInterruption: @unchecked Sendable {
    private let lock = NSLock()
    private var marked = false
    func mark() { lock.withLock { marked = true } }
    var isMarked: Bool { lock.withLock { marked } }
}
