import SwiftUI
import StoreKit
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

/// Snapshot assinado dos servidores candidatos para a pré-leitura regional
/// (Decisão 90), com a preferência manual salva em Ajustes.
struct RegionalSnapshotRequest {
    /// `region_selection` da regra que escolheu as regiões (analytics).
    var selection: String? = nil
    let snapshot: RegionalSelectionSnapshot
    let manualRegionID: String?
}

/// O que a regra `game-region-scope-3` manda fazer antes de medir.
enum RegionalPlan {
    /// Sem região confirmada nem escolha guardada: pergunta antes do teste.
    case ask
    case measure(RegionalSnapshotRequest)
    /// Sem região válida: o teste não sai (nunca cai em outra região em silêncio).
    case unavailable
}

/// Região do teste (Decisão 177): plano, opções do seletor e memória por jogo.
struct RegionalGate {
    let choices: [RegionChoice]
    let remember: @MainActor (String) -> Void
    let plan: @MainActor (_ testChoice: String?) async -> RegionalPlan
}

struct DeepCheckFeatureView: View {
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dismiss) private var dismiss
    @Environment(\.requestReview) private var requestReview
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var presentation: Presentation = .intro
    @State private var navigationPath: [NavigationScreen] = []
    @State private var samples: [ProbeSample] = []
    @State private var restSamples: [ProbeSample] = []
    @State private var coordinator: DeepCheckSessionCoordinator
    @State private var quickReadingCoordinator: QuickReadingSessionCoordinator
    @State private var quickReadingSamples: [ProbeSample] = []
    @State private var showingDetails = false
    @State private var hasCellularConsent = false
    @State private var consentForLimitedWiFi = false
    @State private var hasTrackedCellularConsentShown = false
    @State private var measurementStartTime: Date?
    @State private var hasTrackedTerminalEvent = false
    @State private var hasTrackedStart = false
    @State private var cancellationReason: MeasurementCancellationReason?
    @State private var entryOrigin: EntryOrigin
    @State private var regionSelection: String?
    /// Tentativa do resultado exibido, só em memória (Decisão 182).
    @State private var attemptRef: AnalyticsJourney.AttemptRef?
    @State private var reviewPromptTask: Task<Void, Never>?
    @State private var displayProgress: Double = 0.04
    @State private var loadFraction: Double = 0
    /// Mapa de medição (comportamento do site): recebe a região escolhida e uma
    /// sonda por resposta UDP real lida do coordenador.
    @State private var routeMap: RouteMapController
    @State private var quickResultMap = RouteMapController()
    /// Pré-leitura regional antes do Check (Decisão 90, paridade com o Android).
    private let regionalGate: RegionalGate?
    @State private var testRegionChoice: String?
    @State private var showingRegionSheet = false
    /// O seletor está aberto antes do teste: fechar sem escolher cancela.
    @State private var awaitingRegionChoice = false
    @State private var hasSelectedRegion = false
    @State private var preReadTask: Task<Void, Never>?
    @State private var preReadCoordinator: RegionalPreReadCoordinator?
    @State private var quickDeadline: ContinuousClock.Instant?
    @State private var preparationTimeout: Task<Void, Never>?
    @State private var sessionTask: Task<Void, Never>?
    @State private var onWiFi = false
    @State private var onCellular = false
    @State private var gatewayProbeTask: Task<Void, Never>?
    @State private var gatewayProbeSamples: [Double] = []
    @State private var hasCompletedGatewayProbe = false

    @State private var activeContext: ResolvedMeasurementContext
    /// Nome localizado do jogo, resolvido pelo catálogo em quem inicia esta
    /// tela — o Deep Check nunca deve hardcodar ou inferir o jogo sozinho.
    private let gameName: String
    private let igdbArtworkCandidates: [RemoteCatalogArtworkCandidate]
    private let historyRepository: any MeasurementHistoryRepository
    private let analyticsTracker: any AnalyticsTracker
    private let reviewPromptCoordinator: ReviewPromptCoordinator
    private let usesFixture: Bool
    private let autoStart: Bool
    @State private var mode: CheckMode
    private let onMeasurementCompleted: (([ProbeSample], MeasurementHistoryEntry?) -> Void)?
    private let incomingDuel: HostDuelPayload?

    init(
        resolvedContext: ResolvedMeasurementContext,
        gameName: String,
        igdbArtworkCandidates: [RemoteCatalogArtworkCandidate] = [],
        historyRepository: any MeasurementHistoryRepository = NoopMeasurementHistoryRepository(),
        analyticsTracker: any AnalyticsTracker = NoopAnalyticsTracker(),
        reviewPromptCoordinator: ReviewPromptCoordinator = ReviewPromptCoordinator(),
        autoStart: Bool = true,
        incomingDuel: HostDuelPayload? = nil,
        routeMap: RouteMapController? = nil,
        regionalGate: RegionalGate? = nil,
        onMeasurementCompleted: (([ProbeSample], MeasurementHistoryEntry?) -> Void)? = nil,
        mode: CheckMode = .complete,
        entryOrigin: EntryOrigin = .home
    ) {
        _entryOrigin = State(initialValue: entryOrigin)
        self.regionalGate = regionalGate
        _activeContext = State(initialValue: resolvedContext)
        _routeMap = State(initialValue: routeMap ?? RouteMapController())
        self.gameName = gameName
        self.igdbArtworkCandidates = igdbArtworkCandidates
        self.historyRepository = historyRepository
        self.analyticsTracker = analyticsTracker
        self.reviewPromptCoordinator = reviewPromptCoordinator
        self.autoStart = autoStart
        self.incomingDuel = incomingDuel
        self.onMeasurementCompleted = onMeasurementCompleted
        let quickFixture = UITestFixtures.quickResultFixture
        _mode = State(initialValue: quickFixture == nil ? mode : .quick)
        if quickFixture != nil {
            _onWiFi = State(initialValue: true)
            _gatewayProbeSamples = State(initialValue: UITestFixtures.gatewaySamples)
            _hasCompletedGatewayProbe = State(initialValue: true)
        }
        usesFixture = quickFixture != nil || UITestFixtures.isEnabled("-ui-fixture-deep-result") || UITestFixtures.isEnabled("-ui-fixture-deep-inconclusive")
        _coordinator = State(initialValue: MeasurementTransportFactory.deepCheckCoordinator(historyRepository: historyRepository))
        _quickReadingCoordinator = State(initialValue: MeasurementTransportFactory.quickReadingCoordinator())
        let initialPresentation: Presentation
        if let quickFixture {
            initialPresentation = .quickResult(quickFixture.reading)
        } else if UITestFixtures.isEnabled("-ui-fixture-deep-inconclusive") {
            initialPresentation = .inconclusive
        } else if usesFixture {
            initialPresentation = .result(UITestFixtures.validDeepResult, .measured)
        } else if mode == .quick && autoStart {
            initialPresentation = .quickMeasuring
        } else if autoStart && regionalGate != nil {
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
        // Tela acesa só enquanto mede: apagar leva o app a segundo plano e descarta o teste.
        .onChange(of: keepsScreenAwake, initial: true) { _, keepAwake in
            UIApplication.shared.isIdleTimerDisabled = keepAwake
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
            guard navigationScreen == .measurement else { return }
            trackCancelledIfActive(reason: "background")
            sessionTask?.cancel()
            cancelGatewayMeasurement()
            awaitingRegionChoice = false
            showingRegionSheet = false
            if mode == .quick {
                stopQuickReading()
                cancelRegionalSelection()
                cancellationReason = .appEnteredBackground
                presentation = .cancelled
                return
            }
            if case .selectingRegion = presentation {
                cancelRegionalSelection()
                cancellationReason = .appEnteredBackground
                presentation = .cancelled
                return
            }
            Task { @MainActor in
                await coordinator.appDidEnterBackground()
                await refreshState()
            }
        }
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
            trackCancelledIfActive(reason: "interrupted")
            reviewPromptTask?.cancel()
            reviewPromptTask = nil
            cancelGatewayMeasurement()
            sessionTask?.cancel()
            stopQuickReading()
            cancelRegionalSelection()
            let activeCoordinator = coordinator
            let activeQuick = quickReadingCoordinator
            Task { @MainActor in
                if let session = await activeCoordinator.currentSession() {
                    await activeCoordinator.cancel(id: session.id)
                }
                if let session = await activeQuick.currentSession() {
                    await activeQuick.cancel(id: session.id)
                }
            }
        }
        .sheet(isPresented: $showingRegionSheet, onDismiss: {
            guard awaitingRegionChoice else { return }
            awaitingRegionChoice = false
            cancelOrDismiss()
        }) {
            RegionChoiceSheet(
                choices: regionalGate?.choices ?? [],
                selectedID: selectedRegionChoiceID,
                select: chooseRegion
            )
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
                    localResponse: localResponse,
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
            case .measuring, .quickMeasuring, .quickResult, .selectingRegion, .result, .inconclusive, .noViableRegion, .cancelled:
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
            case let .measuring(phase):
                serverMeasurementView(phase)
                    .id("deep-check-measuring-view-\(phase)")
                    .transition(measurementSceneTransition)
            case .quickMeasuring:
                quickReadingMeasurementView
            case let .quickResult(reading):
                quickReadingResultView(reading: reading)
                    .onAppear { trackQuickResultViewed(hasReading: reading != nil) }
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
            limitedWiFi: consentForLimitedWiFi,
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

    private var currentCancellationStage: String {
        switch presentation {
        case .cellularConsent: return "consent"
        case .selectingRegion: return "preread"
        case .measuring(.rest): return "rest"
        case .measuring(.load): return "load"
        default: return "unknown"
        }
    }

    private var friendlyRegion: String {
        AppLocalization.regionName(activeContext.regionID)
    }

    private var localResponse: String? {
        guard onWiFi else { return nil }
        guard let local = CheckReading.evaluate(gatewayProbeSamples, local: true) else {
            return AppLocalization.string(hasCompletedGatewayProbe || navigationScreen != .measurement
                ? "check_mode.quick.wifi_unavailable" : "check_mode.wifi.measuring")
        }
        return AppLocalization.format("check_mode.wifi.range", Int(local.minimum.rounded()), Int(local.peak.rounded()))
    }

    private func serverMeasurementView(_ phase: DeepCheckPhase) -> some View {
        measurementLayout(underLoad: phase == .load)
    }

    private var quickReadingMeasurementView: some View {
        measurementLayout(underLoad: false)
            .accessibilityIdentifier("quick-reading-screen")
    }

    private var selectingRegionView: some View {
        measurementLayout(underLoad: false, locating: true)
    }

    private func measurementLayout(underLoad: Bool, locating: Bool = false) -> some View {
        let quick = mode == .quick
        let live = quick ? quickReadingSamples : samples
        let values = (underLoad ? restSamples : live).filter(\.isValidResponse).compactMap(\.roundTripMilliseconds)
        let ping = underLoad ? RouteMapPresentation.median(values) : values.last
        let title = locating ? "deep_check.server.locating" : (quick ? "measure.ping" : (underLoad ? "check_mode.load" : "check_mode.rest"))
        let network = onWiFi ? "Wi-Fi" : (onCellular ? AppLocalization.string("measure.mobile") : "")
        let context = [gameName, network, locating ? "" : friendlyRegion].filter { !$0.isEmpty }.joined(separator: " · ")
        return ScrollView {
            VStack(alignment: .leading, spacing: NLSpacing.md) {
                HStack {
                    Text(mode.label.uppercased()).font(NLTypography.captionMonoUppercase)
                        .foregroundStyle(NLColor.gamerPurpleLight)
                    Spacer()
                    Text(quick ? "check_mode.quick.time" : "measure.complete_time")
                        .font(NLTypography.footnote).foregroundStyle(NLColor.textSecondary)
                }
                Text(AppLocalization.string(title).uppercased())
                    .font(NLTypography.screenTitle)
                    .accessibilityIdentifier(locating ? "regional-selection-confirming" : (quick ? "quick-reading-measuring" : "phase"))
                Text(verbatim: context).font(NLTypography.callout)
                    .foregroundStyle(NLColor.textSecondary)
                RouteMapPresentation.mapView(routeMap, framed: false)
                    .aspectRatio(1.95, contentMode: .fit)
                    .frame(maxWidth: .infinity)
                    .accessibilityIdentifier(quick && !locating ? "quick-reading-map" : "measurement-route-map")

                VStack(alignment: .leading, spacing: NLSpacing.sm) {
                    Text(AppLocalization.string(underLoad ? "measure.rest_ping" : "measure.current").uppercased())
                        .font(NLTypography.metricsLabel).foregroundStyle(NLColor.textSecondary)
                    HStack(alignment: .firstTextBaseline, spacing: NLSpacing.sm) {
                        Text(ping.map { String(Int($0.rounded())) } ?? "—")
                            .font(NLTypography.metricsNumberHero).monospacedDigit()
                        if ping != nil { Text(verbatim: "ms").font(NLTypography.bodyEmphasis).foregroundStyle(NLColor.textSecondary) }
                    }
                    ProgressView(value: locating ? nil : min(1, max(0, displayProgress)))
                        .progressViewStyle(.linear)
                        .tint(NLColor.gamerPurpleLight)
                    Text(locating ? "measure.comparing" : (underLoad ? "measure.busy" : "measure.wait"))
                        .font(NLTypography.callout).foregroundStyle(NLColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.vertical, NLSpacing.md)
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier(underLoad ? "measurement-rest-baseline" : "server-measurement-status")

                if onWiFi {
                    let local = CheckReading.evaluate(gatewayProbeSamples, local: true)
                    let note = local.map { AppLocalization.format("measure.local", Int($0.minimum.rounded()), Int($0.peak.rounded())) }
                        ?? AppLocalization.string(hasCompletedGatewayProbe ? "measure.unavailable" : "measure.local_pending")
                    measurementStep("Wi-Fi", done: local != nil, active: !hasCompletedGatewayProbe, note: note,
                                    unavailable: local == nil && hasCompletedGatewayProbe)
                        .accessibilityIdentifier("measurement-wifi")
                }
                measurementStep(locating ? AppLocalization.string("measure.region") :
                                    AppLocalization.format("measure.route", friendlyRegion),
                                done: !locating, active: locating)
                measurementStep(AppLocalization.string("measure.rest"), done: underLoad, active: !underLoad && !locating)
                if !quick { measurementStep(AppLocalization.string("measure.load"), done: false, active: underLoad) }
            }
            .foregroundStyle(NLColor.textPrimary)
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)
            .padding(.vertical, NLSpacing.md)
        }
        .safeAreaInset(edge: .bottom) {
            VStack(spacing: 0) {
                if regionalGate?.choices.isEmpty == false {
                    Button { showingRegionSheet = true } label: {
                        Text("region.change").font(NLTypography.bodyEmphasis)
                            .foregroundStyle(NLColor.textSecondary)
                            .frame(maxWidth: .infinity, minHeight: 48)
                    }
                    .accessibilityIdentifier("deep-check-change-region")
                }
                Button(action: cancelOrDismiss) {
                    Text("check.cancel").font(NLTypography.bodyEmphasis)
                        .foregroundStyle(NLColor.gamerPurpleLight)
                        .frame(maxWidth: .infinity, minHeight: 48)
                }
                .accessibilityIdentifier("deep-check-back")
            }
            .background(NLColor.deep)
        }
    }

    private func measurementStep(_ label: String, done: Bool, active: Bool,
                                 note: String? = nil, unavailable: Bool = false) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: NLSpacing.md) {
            Image(systemName: done ? "checkmark" : unavailable ? "minus" : active ? "record.circle" : "circle")
                .foregroundStyle(done ? NLColor.readyGreen : active ? NLColor.gamerPurpleLight : NLColor.textSecondary)
                .frame(width: NLSpacing.lg).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: NLSpacing.xs) {
                Text(verbatim: label).font(NLTypography.bodyEmphasis)
                if let note { Text(verbatim: note).font(NLTypography.callout).foregroundStyle(NLColor.textSecondary) }
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityValue(unavailable ? "" : AppLocalization.string(done ? "measure.done" : active ? "measure.active" : "measure.pending"))
    }

    private func trackQuickResultViewed(hasReading: Bool) {
        analyticsTracker.track(.resultViewed(
            gameID: activeContext.context.gameID,
            platform: activeContext.context.platform.rawValue,
            resultClass: hasReading ? "quick_reading" : "inconclusive"
        ))
    }

    /// Mesma estrutura do resultado do Completo, só com o que o Rápido mede (Decisão 168):
    /// sem veredito, nota, cor de status, anúncio ou Histórico.
    private func quickReadingResultView(reading: CheckReadingResult?) -> some View {
        let region = friendlyRegion.isEmpty
            ? AppLocalization.string("quick_check.region.reference") : friendlyRegion
        let context = [gameName, friendlyRegion]
            .filter { !$0.isEmpty }.joined(separator: " · ")
        return ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack {
                    Button { dismiss() } label: {
                        Image(systemName: "chevron.backward")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(NLColor.textPrimary)
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("quick-reading-close")
                    .accessibilityLabel(Text("quick_check.back"))

                    Spacer()

                    Text(verbatim: context)
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textTertiary)
                        .lineLimit(1)
                        .truncationMode(.tail)
                }
                .frame(height: 52)

                Text(reading == nil ? "check_mode.quick.no_data_headline" : "check_mode.quick.title")
                    .font(NLTypography.verdictHeroHeadline)
                    .tracking(NLTypography.verdictTracking)
                    .foregroundStyle(reading == nil ? NLColor.textSecondary : NLColor.textPrimary)
                    .textCase(.uppercase)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityAddTraits(.isHeader)
                    .padding(.top, 28)

                Text(verbatim: reading == nil
                     ? AppLocalization.string("check_mode.quick.no_data")
                     : AppLocalization.format("check_mode.quick.observed %@", region))
                    .font(NLTypography.bodyEmphasis)
                    .foregroundStyle(NLColor.textPrimary)
                    .lineSpacing(3)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, reading == nil ? 14 : 12)

                quickMetrics(reading)
                    .padding(.top, 28)

                if let localResponse {
                    Text(verbatim: localResponse)
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.top, NLSpacing.md)
                        .accessibilityIdentifier("measurement-wifi")
                }

                if reading != nil {
                    HStack(spacing: 10) {
                        Circle()
                            .fill(NLColor.textTertiary)
                            .frame(width: 8, height: 8)
                            .accessibilityHidden(true)
                        Text("check_mode.quick.limit")
                            .font(NLTypography.body)
                            .foregroundStyle(NLColor.textPrimary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(.top, 24)

                    VStack(alignment: .leading, spacing: 4) {
                        Text(verbatim: AppLocalization.format(
                            ResultRouteLimit.formatKey(gameID: activeContext.context.gameID), region))
                            .font(NLTypography.captionStrong)
                            .foregroundStyle(NLColor.textPrimary)
                            .fixedSize(horizontal: false, vertical: true)
                        Text("result.limit.body")
                            .font(NLTypography.footnote)
                            .foregroundStyle(NLColor.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .resultLimitCard()
                    .padding(.top, 24)
                } else {
                    Text("result.inconclusive.limit")
                        .font(NLTypography.footnote)
                        .foregroundStyle(NLColor.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                        .resultLimitCard()
                        .padding(.top, 20)
                }

                VStack(spacing: 12) {
                    PrimaryButton(title: "check_mode.quick.complete", accessibilityIdentifier: "quick-reading-complete") {
                        mode = .complete
                        restart()
                    }
                    Button(action: restart) {
                        Text("check_mode.quick.retry")
                            .font(NLTypography.ctaButton)
                            .resultSecondaryButtonLabel()
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("quick-reading-retry")
                }
                .padding(.top, 24)

                if let reading, RouteMapPresentation.canDraw(regionID: activeContext.regionID) {
                    RouteMapPresentation.mapView(quickResultMap)
                        .aspectRatio(16 / 10, contentMode: .fit)
                        .frame(maxWidth: .infinity)
                        .padding(.top, 20)
                        .accessibilityIdentifier("quick-reading-map")
                        .onAppear {
                            RouteMapPresentation.ensureUser(quickResultMap)
                            quickResultMap.selectRegion(activeContext.regionID, ms: reading.typical)
                        }
                }
            }
            .padding(.horizontal, NLSpacing.md)
            .padding(.bottom, NLSpacing.xl)
        }
        .background(NLColor.deep.ignoresSafeArea())
        .accessibilityIdentifier("quick-reading-result")
    }

    /// Só ping típico e maior ping: o Rápido não mede jitter nem perda.
    private func quickMetrics(_ reading: CheckReadingResult?) -> some View {
        let layout = dynamicTypeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 12))
            : AnyLayout(HStackLayout(alignment: .top, spacing: 12))
        return layout {
            quickMetric(reading?.typical, label: "check_mode.quick.metric.typical")
                .accessibilityIdentifier(reading == nil ? "quick-reading-no-ping" : "quick-reading-ping")
            quickMetric(reading?.peak, label: "check_mode.quick.metric.peak")
                .accessibilityIdentifier("quick-reading-peak")
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func quickMetric(_ milliseconds: Double?, label: String) -> some View {
        let value = milliseconds.map { String(Int($0.rounded())) }
        let spoken = value.map { "\($0) ms" } ?? AppLocalization.string("check_mode.quick.no_value")
        return ResultMetricColumn(value: value ?? "—", unit: "ms", label: LocalizedStringKey(label))
            .accessibilityElement(children: .combine)
            .accessibilityLabel(Text(verbatim: "\(AppLocalization.string(label)), \(spoken)"))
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
            localResponse: localResponse,
            igdbArtworkCandidates: igdbArtworkCandidates,
            validResponseCount: restMetrics.validResponseCount,
            totalResponseCount: restTotal > 0 ? restTotal : ProbeAcceptancePolicy.plannedProbeCount,
            showDetails: {
                let evaluation = readinessEvaluation(for: result)
                trackForResult(.detailsViewed(
                    gameID: activeContext.context.gameID,
                    platform: activeContext.context.platform.rawValue
                ))
                if !evaluation.findings.isEmpty {
                    trackForResult(.recommendationsViewed(
                        gameID: activeContext.context.gameID,
                        platform: activeContext.context.platform.rawValue,
                        count: evaluation.findings.count
                    ))
                }
                showingDetails = true
            },
            retry: restart,
            exit: cancelOrDismiss,
            incomingDuel: incomingDuel,
            onShare: { signal in
                signal.events(
                    gameID: activeContext.context.gameID,
                    platform: activeContext.context.platform.rawValue
                ).forEach(trackForResult)
            }
        )
        .onAppear {
            let evaluation = readinessEvaluation(for: result)
            trackForResult(.resultViewed(
                gameID: activeContext.context.gameID,
                platform: activeContext.context.platform.rawValue,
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
            igdbArtworkCandidates: igdbArtworkCandidates,
            validResponseCount: validCount,
            totalResponseCount: totalCount,
            retry: restart,
            exit: cancelOrDismiss
        )
        .onAppear {
            analyticsTracker.track(.resultViewed(
                gameID: activeContext.context.gameID,
                platform: activeContext.context.platform.rawValue,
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
                Text(LocalizedStringKey(cancellationTitleKey))
                    .font(.system(size: 28, weight: .bold, design: .rounded))
                    .foregroundStyle(NLColor.textPrimary)
                    .multilineTextAlignment(.center)

                Text(LocalizedStringKey(cancellationMessageKey))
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

    private var cancellationTitleKey: String {
        cancellationReason == .networkPathChanged
            ? "check.alert.network_changed.title"
            : "deep_check.cancelled.title"
    }

    private var cancellationMessageKey: String {
        switch cancellationReason {
        case .networkPathChanged:
            "quick_check.cancelled.network_changed"
        case .appEnteredBackground:
            "quick_check.cancelled.background"
        default:
            "quick_check.cancelled.user"
        }
    }

    private var isResultPresentation: Bool {
        switch presentation {
        case .result, .inconclusive, .quickResult:
            true
        default:
            false
        }
    }

    /// Inclui a escolha automática do servidor, que já sonda a rede; o seletor aberto não.
    private var keepsScreenAwake: Bool {
        if case .selectingRegion = presentation { return !awaitingRegionChoice }
        return isMeasurementHapticsActive
    }

    private var isMeasurementHapticsActive: Bool {
        if case .measuring = presentation { return true }
        if case .quickMeasuring = presentation {
            return true
        }
        return false
    }

    private var navigationScreen: NavigationScreen? {
        switch presentation {
        case .measuring, .quickMeasuring, .selectingRegion:
            .measurement
        case .result, .quickResult, .inconclusive, .noViableRegion, .cancelled:
            .terminal
        case .intro, .requiresWiFi, .cellularConsent:
            nil
        }
    }

    private static func navigationPath(for presentation: Presentation) -> [NavigationScreen] {
        switch presentation {
        case .measuring, .quickMeasuring, .selectingRegion:
            [.measurement]
        case .result, .quickResult, .inconclusive, .noViableRegion, .cancelled:
            [.terminal]
        case .intro, .requiresWiFi, .cellularConsent:
            []
        }
    }

    private func start(withConsent: Bool = false) {
        if mode == .quick && quickDeadline == nil {
            let deadline = ContinuousClock.now.advanced(by: .seconds(CheckReading.durationSeconds))
            quickDeadline = deadline
            preparationTimeout = Task { @MainActor in
                do { try await Task.sleep(until: deadline, clock: .continuous) } catch { return }
                guard !Task.isCancelled, quickDeadline == deadline, navigationScreen == .measurement else { return }
                sessionTask?.cancel()
                cancelRegionalSelection()
                cancelGatewayMeasurement()
                trackQuickEnd(hasReading: false, failure: "timeout")
                presentation = .quickResult(nil)
            }
        }
        sessionTask = Task { @MainActor in
            let interface = await NWPathWiFiAvailability().currentInterface()
            guard !Task.isCancelled else { return }
            if mode == .complete && interface == .cellular && !withConsent && !hasCellularConsent {
                presentCellularConsent()
                return
            }
            onWiFi = interface == .wifi
            onCellular = interface == .cellular
            if onWiFi && gatewayProbeTask == nil {
                startGatewayMeasurement()
            }
            if let regionalGate, !hasSelectedRegion {
                beginRegionalSelection(regionalGate, withConsent: withConsent)
                return
            }

            RouteMapPresentation.ensureUser(routeMap)
            routeMap.selectRegion(activeContext.regionID)
            // A seleção regional anterior apenas definiu o destino. Não
            // apresentamos esse RTT como se fosse uma leitura do Check.
            routeMap.setSelectedMs(nil)
            if mode == .quick, let deadline = quickDeadline {
                await startQuickReading(deadline: deadline)
                return
            }
            let probePlan = QuickCheckPlan(endpoint: MeasurementEndpoint(
                host: activeContext.destination.host,
                port: activeContext.destination.port,
                protocolKind: activeContext.destination.protocolKind
            ))
            let plan = DeepCheckPlan(restProbePlan: probePlan, loadProbePlan: probePlan, loadRequest: LoadRequest(url: DeepCheckLoadEndpoint.pilot))
            let current = coordinator
            do {
                let session = try await current.start(
                    resolvedContext: activeContext,
                    plan: plan,
                    hasCellularConsent: withConsent || hasCellularConsent
                )
                // Troca de região durante a abertura: a sessão antiga não pode ficar viva.
                guard !Task.isCancelled else {
                    await current.cancel(id: session.id)
                    return
                }
                activeContext = session.resolvedContext
                RouteMapPresentation.ensureUser(routeMap)
                routeMap.selectRegion(activeContext.regionID)
                routeMap.setSelectedMs(nil)
                measurementStartTime = Date()
                hasTrackedTerminalEvent = false
                hasTrackedStart = true
                let networkType = activeContext.observedPhoneNetwork?.rawValue ?? "unknown"
                analyticsTracker.track(.lagcheckStarted(
                    gameID: activeContext.context.gameID,
                    platform: activeContext.context.platform.rawValue,
                    networkType: networkType,
                    regionID: activeContext.regionID,
                    regionSelection: regionSelection,
                    entryOrigin: entryOrigin.rawValue
                ))
                attemptRef = AnalyticsJourney.shared.currentCheck()
                await refreshState()
                await waitForTerminalState()
            } catch DeepCheckSessionError.requiresCellularConsent {
                presentCellularConsent()
            } catch DeepCheckSessionError.requiresWiFi {
                presentRequiresWiFi()
            } catch {
                guard !Task.isCancelled else { return }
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

    /// Janela monotônica de 20 s: apenas UDP em repouso. Não há carga, score,
    /// histórico, anúncio ou telemetria de resultado neste caminho.
    private func stopQuickReading() {
        preparationTimeout?.cancel()
        quickDeadline = nil
        let current = quickReadingCoordinator
        Task { await current.appDidEnterBackground() }
    }

    private func startQuickReading(deadline: ContinuousClock.Instant) async {
        let remaining = ContinuousClock.now.duration(to: deadline).components
        let seconds = Double(remaining.seconds) + Double(remaining.attoseconds) / 1e18
        guard seconds > 0 else { return }
        transitionToMeasurementScene(.quickMeasuring)
        let plan = QuickCheckPlan(endpoint: MeasurementEndpoint(
            host: activeContext.destination.host, port: activeContext.destination.port,
            protocolKind: activeContext.destination.protocolKind
        ), probeCount: 40, sendWindowSeconds: seconds, closureSeconds: seconds, closesWhenAllResolved: false)
        trackQuickStart()
        do {
            let session = try await quickReadingCoordinator.start(resolvedContext: activeContext, plan: plan, deadline: deadline)
            preparationTimeout?.cancel()
            guard !Task.isCancelled else { await quickReadingCoordinator.cancel(id: session.id); return }
            while !Task.isCancelled {
                let progress = await quickReadingCoordinator.progressSamples()
                let state = await quickReadingCoordinator.sessionState()
                guard !Task.isCancelled, quickDeadline == deadline else { return }
                switch state {
                case .idle, .measuring:
                    quickReadingSamples = progress
                    let times = progress.map(\.roundTripMilliseconds)
                    routeMap.ingestProbeResponses(times, phase: "quick")
                    routeMap.setSelectedMs(RouteMapPresentation.median(times.compactMap { $0 }))
                    let left = ContinuousClock.now.duration(to: deadline).components
                    displayProgress = min(1, 1 - (Double(left.seconds) + Double(left.attoseconds) / 1e18) / CheckReading.durationSeconds)
                    try await Task.sleep(for: .milliseconds(100))
                case let .cancelled(_, reason):
                    trackCancelledIfActive(reason: Self.analyticsReason(reason))
                    cancellationReason = reason
                    cancelGatewayMeasurement()
                    presentation = .cancelled
                    return
                case let .completed(_, final):
                    let reading = CheckReading.evaluate(final.filter(\.isValidResponse).compactMap(\.roundTripMilliseconds))
                    trackQuickEnd(hasReading: reading != nil)
                    presentation = .quickResult(reading)
                    return
                }
            }
        } catch {
            guard !Task.isCancelled else { return }
            preparationTimeout?.cancel()
            trackQuickEnd(hasReading: false, failure: "measurement_error")
            presentation = .quickResult(nil)
        }
    }

    /// Pré-leitura regional (Decisão 90): mede os servidores candidatos e escolhe
    /// pela menor latência UDP. Cada sonda real aparece na varredura do mapa.
    private func beginRegionalSelection(_ gate: RegionalGate, withConsent: Bool) {
        transitionToMeasurementScene(.selectingRegion)
        analyticsTracker.track(.screenViewed(screenName: "regional_selection"))
        RouteMapPresentation.beginSession(routeMap)
        preReadTask?.cancel()
        preReadTask = Task { @MainActor in
            let plan = await gate.plan(testRegionChoice)
            guard !Task.isCancelled else { return }
            let request: RegionalSnapshotRequest
            switch plan {
            case .ask:
                // O tempo de escolher não conta nos 20 s do teste rápido.
                preparationTimeout?.cancel()
                quickDeadline = nil
                awaitingRegionChoice = true
                showingRegionSheet = true
                return
            case .unavailable:
                preparationTimeout?.cancel()
                if mode == .quick {
                    trackQuickSetupInconclusive()
                    presentation = .quickResult(nil)
                    return
                }
                presentSetupInconclusive(reason: "regional_selection_inconclusive")
                presentation = .noViableRegion
                return
            case let .measure(value):
                request = value
            }
            regionSelection = request.selection
            let outcome = await runRegionalPreRead(request)
            guard !Task.isCancelled, case .selectingRegion = presentation else { return }
            switch outcome {
            case let .selected(resolved):
                activeContext = resolved
                hasSelectedRegion = true
                routeMap.selectRegion(resolved.regionID)
                // A pré-leitura escolhe a rota, mas não substitui a medição.
                routeMap.setSelectedMs(nil)
                transitionToMeasurementScene(mode == .quick ? .quickMeasuring : .measuring(.rest))
                start(withConsent: withConsent)
            case .noViable:
                if mode == .quick {
                    trackQuickSetupInconclusive()
                    preparationTimeout?.cancel()
                    presentation = .quickResult(nil)
                    return
                }
                presentSetupInconclusive(reason: "regional_selection_inconclusive")
                presentation = .noViableRegion
            case .interrupted:
                cancellationReason = .networkPathChanged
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
            regionSelection = "fallback"
            return await runRegionalPreRead(RegionalSnapshotRequest(snapshot: request.snapshot, manualRegionID: nil))
        } catch {
            return interruption.isMarked || Task.isCancelled ? .interrupted : .noViable
        }
    }

    private var selectedRegionChoiceID: String? {
        if let testRegionChoice { return testRegionChoice }
        if hasSelectedRegion { return activeContext.regionID }
        return regionalGate?.choices.first(where: { $0.id == LagcheckCatalogStore.suggestedChoiceID })?.id
    }

    /// Escolha no seletor. Durante o teste, a sessão atual é cancelada e outra começa na região nova.
    private func chooseRegion(_ choice: String) {
        // A tentativa em andamento termina aqui; a seguinte nasce com outro id.
        trackCancelledIfActive(reason: "region_changed")
        hasTrackedStart = false
        regionSelection = nil
        regionalGate?.remember(choice)
        testRegionChoice = choice
        awaitingRegionChoice = false
        showingRegionSheet = false
        sessionTask?.cancel()
        preparationTimeout?.cancel()
        quickDeadline = nil
        cancelRegionalSelection()
        let previous = coordinator
        let previousQuick = quickReadingCoordinator
        coordinator = MeasurementTransportFactory.deepCheckCoordinator(historyRepository: historyRepository)
        quickReadingCoordinator = MeasurementTransportFactory.quickReadingCoordinator()
        samples = []
        restSamples = []
        quickReadingSamples = []
        displayProgress = 0.04
        hasSelectedRegion = false
        transitionToMeasurementScene(.selectingRegion)
        Task { @MainActor in
            if let session = await previous.currentSession() { await previous.cancel(id: session.id) }
            if let session = await previousQuick.currentSession() { await previousQuick.cancel(id: session.id) }
            start(withConsent: hasCellularConsent)
        }
    }

    private func cancelRegionalSelection() {
        preReadTask?.cancel()
        preReadTask = nil
        let coordinator = preReadCoordinator
        Task { await coordinator?.cancel() }
    }

    // Observação independente do primeiro salto, em paralelo com o mapa.
    private func startGatewayMeasurement() {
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
        }
    }

    private func cancelGatewayMeasurement() {
        gatewayProbeTask?.cancel()
        gatewayProbeTask = nil
    }

    private func waitForTerminalState() async {
        while !Task.isCancelled {
            if let progress = await coordinator.measurementProgress() {
                guard !Task.isCancelled else { return }
                samples = progress.receivedSamples
                restSamples = progress.restSamples
                loadFraction = progress.loadFraction
                routeMap.ingestProbeResponses(
                    progress.receivedSamples.map(\.roundTripMilliseconds),
                    phase: String(describing: progress.phase)
                )
                // Rótulo "Região · N ms": mediana do repouso, como o restMs do site.
                let rest = progress.phase == .rest ? progress.receivedSamples : progress.restSamples
                routeMap.setSelectedMs(RouteMapPresentation.median(rest.compactMap(\.roundTripMilliseconds)))
            }
            guard !Task.isCancelled else { return }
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
            // Segue o download (tempo ou volume): a contagem de envios não diz quanto falta.
            target = 0.50 + min(1, max(0, loadFraction)) * 0.48
            cap = target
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

            // Decisão 75 / 189: Gravação do snapshot real para Widgets iOS 17+
            // Grava qualquer resultado conclusivo (mesmo sem capa em cache) com contexto real de plataforma/vínculo.
            if let verdict = entry.readinessVerdict, verdict != .inconclusive,
               let p50 = result.restResult.metrics.p50Milliseconds, p50 > 0 {
                let widgetSnapshot = WidgetTelemetrySnapshot(
                    gameID: activeContext.context.gameID,
                    gameName: gameName,
                    regionLabel: friendlyRegion,
                    verdict: verdict,
                    rttMedianMs: p50,
                    jitterMs: result.restResult.metrics.jitterMilliseconds,
                    packetLossPercentage: result.restResult.metrics.packetLossPercentage,
                    bufferbloatGrade: result.metrics.loadImpact?.bufferbloatGrade.rawValue,
                    platform: activeContext.context.platform,
                    declaredExternalLink: activeContext.context.declaredExternalLink,
                    capturedAt: Date()
                )
                await WidgetArtworkSnapshotWriter.saveArtwork(
                    forGameID: activeContext.context.gameID,
                    candidates: igdbArtworkCandidates
                )
                SharedAppGroupStore.shared.saveLatestSnapshot(widgetSnapshot)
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
            SharedAppGroupStore.shared.clearSnapshot()
            WidgetArtworkSnapshotWriter.refreshWidget()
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
                SharedAppGroupStore.shared.clearSnapshot()
                WidgetArtworkSnapshotWriter.refreshWidget()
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
                cancellationReason = reason
                presentation = .cancelled
                if !hasTrackedTerminalEvent {
                    hasTrackedTerminalEvent = true
                    analyticsTracker.track(.lagcheckCancelled(
                        gameID: activeContext.context.gameID,
                        platform: activeContext.context.platform.rawValue,
                        networkType: activeContext.observedPhoneNetwork?.rawValue ?? "unknown",
                        regionID: activeContext.regionID,
                        reason: Self.analyticsReason(reason),
                        stage: currentCancellationStage
                    ))
                }
            }
        }
    }

    private static func analyticsReason(_ reason: MeasurementCancellationReason) -> String {
        switch reason {
        case .userInitiated: "user_cancelled"
        case .appEnteredBackground: "background"
        case .networkPathChanged: "network_changed"
        case .poorSampleQuality: "cancelled"
        }
    }

    /// Detalhes, compartilhamento e reteste apontam para a tentativa deste resultado.
    private func trackForResult(_ event: AnalyticsEvent) {
        AnalyticsJourney.shared.resume(attemptRef)
        analyticsTracker.track(event)
    }

    private func trackQuickSetupInconclusive() {
        attemptRef = nil
        analyticsTracker.track(.checkSetupInconclusive(
            gameID: activeContext.context.gameID,
            platform: activeContext.context.platform.rawValue,
            reason: "regional_selection_inconclusive",
            entryOrigin: entryOrigin.rawValue
        ))
    }

    private var quickNetworkType: String {
        onWiFi ? "wifi" : onCellular ? "cellular" : "unknown"
    }

    private func trackQuickStart() {
        hasTrackedTerminalEvent = false
        hasTrackedStart = true
        measurementStartTime = Date()
        analyticsTracker.track(.lagcheckStarted(
            gameID: activeContext.context.gameID,
            platform: activeContext.context.platform.rawValue,
            networkType: quickNetworkType,
            regionID: activeContext.regionID,
            mode: "quick",
            regionSelection: regionSelection,
            entryOrigin: entryOrigin.rawValue
        ))
        attemptRef = AnalyticsJourney.shared.currentCheck()
    }

    private func trackQuickEnd(hasReading: Bool, failure: String = "no_samples") {
        guard hasTrackedStart, !hasTrackedTerminalEvent else { return }
        hasTrackedTerminalEvent = true
        let gameID = activeContext.context.gameID
        let platform = activeContext.context.platform.rawValue
        let networkType = quickNetworkType
        if hasReading {
            analyticsTracker.track(.lagcheckCompleted(
                gameID: gameID, platform: platform, networkType: networkType, regionID: activeContext.regionID,
                resultClass: "quick_reading",
                durationSeconds: measurementStartTime.map { Date().timeIntervalSince($0) } ?? 0
            ))
        } else {
            analyticsTracker.track(.lagcheckInconclusive(
                gameID: gameID, platform: platform, networkType: networkType, regionID: activeContext.regionID,
                reason: failure
            ))
        }
    }

    /// Quem sai no meio do teste também fecha a tentativa no funil.
    private func trackCancelledIfActive(reason: String) {
        guard hasTrackedStart, !hasTrackedTerminalEvent else { return }
        hasTrackedTerminalEvent = true
        analyticsTracker.track(.lagcheckCancelled(
            gameID: activeContext.context.gameID,
            platform: activeContext.context.platform.rawValue,
            networkType: activeContext.observedPhoneNetwork?.rawValue ?? "unknown",
            regionID: activeContext.regionID,
            reason: reason,
            stage: currentCancellationStage
        ))
    }

    private func restart() {
        stopQuickReading()
        quickReadingCoordinator = MeasurementTransportFactory.quickReadingCoordinator()
        quickReadingSamples = []
        displayProgress = 0.04

        trackForResult(.retestStarted(
            gameID: activeContext.context.gameID,
            platform: activeContext.context.platform.rawValue
        ))
        attemptRef = nil
        entryOrigin = .retest
        regionSelection = nil
        samples = []
        restSamples = []
        hasTrackedTerminalEvent = false
        hasTrackedStart = false
        cancellationReason = nil
        hasTrackedCellularConsentShown = false
        hasCellularConsent = false
        cancelGatewayMeasurement()
        gatewayProbeSamples = []
        hasCompletedGatewayProbe = false
        // Como no Android: tentar de novo refaz a escolha do servidor.
        hasSelectedRegion = false
        cancelRegionalSelection()
        if autoStart {
            presentation = mode == .quick ? .quickMeasuring : .measuring(.rest)
            start(withConsent: hasCellularConsent)
        } else {
            presentation = .intro
        }
    }

    private func cancelOrDismiss() {
        trackCancelledIfActive(reason: "user_cancelled")
        sessionTask?.cancel()
        preparationTimeout?.cancel()

        cancelGatewayMeasurement()
        cancelRegionalSelection()
        Task { @MainActor in
            if let session = await coordinator.currentSession() { await coordinator.cancel(id: session.id) }
            if let session = await quickReadingCoordinator.currentSession() {
                await quickReadingCoordinator.cancel(id: session.id)
            }
            dismiss()
        }
    }

    private func presentCellularConsent() {
        Task { @MainActor in consentForLimitedWiFi = await NWPathWiFiAvailability().isLimitedWiFi() }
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
        attemptRef = nil
        analyticsTracker.track(.checkSetupInconclusive(
            gameID: activeContext.context.gameID,
            platform: activeContext.context.platform.rawValue,
            reason: reason,
            entryOrigin: entryOrigin.rawValue
        ))
    }

    private func trackNavigationScreen(_ screen: NavigationScreen?) {
        guard mode == .complete else { return }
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
        case .result, .inconclusive, .quickResult:
            "verdict"
        case .noViableRegion:
            "check_setup_inconclusive"
        case .cancelled:
            "check_cancelled"
        case .intro, .requiresWiFi, .cellularConsent, .selectingRegion, .measuring, .quickMeasuring:
            "verdict"
        }
    }

    private var presentationTransitionID: String {
        switch presentation {
        case .selectingRegion: "locating-server"
        case .measuring(.rest): "measuring-server-rest"
        case .measuring(.load): "measuring-server-load"
        case .quickMeasuring: "quick-reading-measuring"
        case .quickResult: "quick-reading-result"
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
        case selectingRegion
        case measuring(DeepCheckPhase)
        case quickMeasuring
        case quickResult(CheckReadingResult?)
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

/// Marca, de forma segura entre tarefas, que a rede mudou durante a pré-leitura.
private final class PreReadInterruption: @unchecked Sendable {
    private let lock = NSLock()
    private var marked = false
    func mark() { lock.withLock { marked = true } }
    var isMarked: Bool { lock.withLock { marked } }
}
