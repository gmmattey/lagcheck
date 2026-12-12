import SwiftUI
import StoreKit
import NolaggyDomain
import NolaggyDesign
import NolaggyApplication
import NolaggyInfrastructure

private enum ClipLocalization {
    static var locale: Locale { .autoupdatingCurrent }

    static func string(_ key: String) -> String {
        Bundle.main.localizedString(forKey: key, value: key, table: nil)
    }

    static func format(_ key: String, _ arguments: CVarArg...) -> String {
        String(format: string(key), locale: locale, arguments: arguments)
    }
}

/// Ponto de entrada do App Clip instantâneo do LagCheck (Decisão 76).
/// Abre em menos de 2s a partir de links no Discord/Safari para medição direta de rota real.
@main
struct LagCheckClipApp: App {
    @State private var targetGameID: String? = nil

    var body: some Scene {
        WindowGroup {
            LagCheckClipView(targetGameID: targetGameID)
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    guard let webpageURL = activity.webpageURL else { return }
                    if let deepLink = DeepLinkParser.parse(url: webpageURL),
                       case let .quickCheck(gameID, _, _) = deepLink {
                        targetGameID = gameID
                    }
                }
                .onOpenURL { url in
                    if let deepLink = DeepLinkParser.parse(url: url),
                       case let .quickCheck(gameID, _, _) = deepLink {
                        targetGameID = gameID
                    }
                }
        }
    }
}

/// Interface esportiva Dark Competitive UI para a tela única do App Clip.
struct LagCheckClipView: View {
    let targetGameID: String?

    @State private var isMeasuring = false
    @State private var verdict: GameReadinessVerdict? = nil
    @State private var rttMedian: Double? = nil
    @State private var jitter: Double? = nil
    @State private var loss: Double? = nil
    @State private var validResponseCount: Int = 0
    @State private var totalResponseCount: Int = ProbeAcceptancePolicy.plannedProbeCount
    @State private var regionFriendlyName: String = ""
    @State private var showAppStoreOverlay = false
    @State private var currentMeasurementTask: Task<Void, Never>? = nil
    @State private var activeSessionToken: UUID = UUID()
    /// Decisão 177: o Clip usa o mesmo catálogo remoto, com o próprio cache.
    @State private var catalogRepository = LagcheckCatalogRepository()
    @State private var catalogSnapshot: LagcheckCatalogSnapshot?
    @State private var chosenRegion: String?
    @State private var showingRegionSheet = false
    @State private var regionMap = RouteMapController()

    private var langCode: String {
        switch ClipLocalization.locale.language.languageCode?.identifier {
        case "pt": return "pt-BR"
        case "es": return "es"
        default: return "en"
        }
    }

    private var effectiveRegionName: String {
        regionFriendlyName.isEmpty
            ? ClipLocalization.string("clip.region.reference")
            : regionFriendlyName
    }

    var body: some View {
        ZStack {
            NLColor.deep.ignoresSafeArea()

            VStack(spacing: NLSpacing.lg) {
                HStack {
                    Image("WordmarkPrimary")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 110, height: 30)
                        .accessibilityLabel("Lagcheck")

                    Spacer()

                    Text("APP CLIP")
                        .font(NLTypography.captionStrong)
                        .foregroundStyle(NLColor.accentPrimary)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(NLColor.accentPrimary.opacity(0.12))
                        .clipShape(Capsule())
                }
                .padding(.horizontal, NLSpacing.md)
                .padding(.top, NLSpacing.md)

                Spacer()

                // Card de Telemetria e Veredito (sem borda — profundidade por superfície)
                VStack(alignment: .leading, spacing: NLSpacing.md) {
                    Text(gameDisplayName.uppercased(with: ClipLocalization.locale))
                        .font(NLTypography.metricsLabel)
                        .foregroundStyle(NLColor.textTertiary)
                        .tracking(1.2)

                    if let verdict = verdict {
                        if verdict == .inconclusive {
                            Text(ClipLocalization.string("clip.verdict.inconclusive"))
                                .font(NLTypography.verdictHeadline)
                                .foregroundStyle(NLColor.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)

                            Text(ClipLocalization.format("clip.inconclusive.observed", effectiveRegionName))
                            .font(NLTypography.body)
                            .foregroundStyle(NLColor.textPrimary)
                            .fixedSize(horizontal: false, vertical: true)

                            // Métricas sem dado mostram "—", nunca 0
                            HStack(spacing: NLSpacing.lg) {
                                metricColumn(label: "PING", value: "—", unit: nil)
                                metricColumn(label: "JITTER", value: "—", unit: nil)
                                metricColumn(label: ClipLocalization.string("clip.metric.loss"), value: "—", unit: nil)
                            }
                            .padding(.top, NLSpacing.xs)

                            Text(ClipLocalization.format("clip.inconclusive.replies", validResponseCount, totalResponseCount))
                            .font(NLTypography.statusLine)
                            .foregroundStyle(NLColor.textSecondary)

                            Text(ClipLocalization.string("clip.inconclusive.limit"))
                            .font(NLTypography.footnote)
                            .foregroundStyle(NLColor.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                        } else {
                            VerdictIndicatorBadge(verdict: verdict, size: 18)

                            Text(verdictHeadline(for: verdict))
                                .font(NLTypography.verdictHeadline)
                                .foregroundStyle(colorForVerdict(verdict))
                                .fixedSize(horizontal: false, vertical: true)

                            HStack(spacing: NLSpacing.lg) {
                                metricColumn(label: "PING", value: formatMsInt(rttMedian), unit: rttMedian != nil ? "ms" : nil)
                                metricColumn(label: "JITTER", value: formatMsInt(jitter), unit: jitter != nil ? "ms" : nil)
                                metricColumn(
                                    label: ClipLocalization.string("clip.metric.loss"),
                                    value: formatLossLocale(loss),
                                    unit: loss != nil ? "%" : nil
                                )
                            }
                            .padding(.top, NLSpacing.xs)
                        }
                    } else if isMeasuring {
                        VStack(spacing: NLSpacing.sm) {
                            ProgressView()
                                .tint(NLColor.accentPrimary)
                                .scaleEffect(1.2)

                            Text(ClipLocalization.string("clip.measuring"))
                                .font(NLTypography.bodyEmphasis)
                                .foregroundStyle(NLColor.textSecondary)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, NLSpacing.md)
                    } else {
                        VStack(spacing: NLSpacing.sm) {
                            Image(systemName: "bolt.horizontal.circle.fill")
                                .font(.system(size: 44))
                                .foregroundStyle(NLColor.accentPrimary)

                            Text(ClipLocalization.string("clip.empty.headline"))
                                .font(NLTypography.headline)
                                .foregroundStyle(NLColor.textPrimary)

                            Text(ClipLocalization.string("clip.empty.detail"))
                                .font(NLTypography.footnote)
                                .foregroundStyle(NLColor.textSecondary)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, NLSpacing.md)
                    }
                }
                .padding(NLSpacing.lg)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(NLColor.surface)
                .clipShape(RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
                .padding(.horizontal, NLSpacing.md)
                .accessibilityElement(children: .combine)
                .accessibilityLabel(statusAccessibilityLabel)

                Spacer()

                // Ação Primária: TESTAR DE NOVO; segunda ação: Baixar app completo
                VStack(spacing: NLSpacing.sm) {
                    if verdict != nil {
                        Button(action: {
                            triggerMeasurement()
                        }) {
                            Text(ClipLocalization.string("clip.action.test_again"))
                                .font(NLTypography.ctaButton)
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 54)
                                .background(NLColor.gamerPurple)
                                .clipShape(RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
                        }

                        Button(action: {
                            showAppStoreOverlay = true
                        }) {
                            HStack(spacing: NLSpacing.xs) {
                                Image(systemName: "arrow.down.app.fill")
                                Text(ClipLocalization.string("clip.action.download"))
                            }
                            .font(NLTypography.ctaButton)
                            .foregroundStyle(NLColor.textPrimary)
                            .frame(maxWidth: .infinity)
                            .frame(height: 52)
                            .background(NLColor.surface)
                            .clipShape(RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
                        }
                    } else {
                        Button(action: {
                            triggerMeasurement()
                        }) {
                            Text(ClipLocalization.string("clip.action.test_now"))
                                .font(NLTypography.ctaButton)
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 56)
                                .background(NLColor.gamerPurple)
                                .clipShape(RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
                        }
                        .disabled(isMeasuring)
                    }
                }
                .padding(.horizontal, NLSpacing.md)
                .padding(.bottom, NLSpacing.lg)
            }
        }
        .preferredColorScheme(.dark)
        .environment(\.locale, ClipLocalization.locale)
        .appStoreOverlay(isPresented: $showAppStoreOverlay) {
            SKOverlay.AppClipConfiguration(position: .bottom)
        }
        .task(id: targetGameID) {
            chosenRegion = nil
            triggerMeasurement()
        }
        .sheet(isPresented: $showingRegionSheet, onDismiss: {
            // Fechou sem escolher: o teste não saiu, então não há resultado.
            if chosenRegion == nil { isMeasuring = false; verdict = .inconclusive }
        }) {
            regionSheet
        }
    }

    private func triggerMeasurement() {
        currentMeasurementTask?.cancel()
        let newSessionToken = UUID()
        activeSessionToken = newSessionToken

        currentMeasurementTask = Task { @MainActor in
            await runClipCheck(sessionToken: newSessionToken)
        }
    }

    private var gameDisplayName: String {
        guard let id = targetGameID else {
            return ClipLocalization.string("clip.route.reference")
        }
        if let game = catalogSnapshot?.games.first(where: { $0.id == id }) {
            return game.name
        }
        return id.replacingOccurrences(of: "-", with: " ").capitalized
    }

    private var regionSheet: some View {
        RegionPicker(
            title: ClipLocalization.string("clip.region.choose"),
            options: regionChoices,
            selectedID: nil,
            map: regionMap,
            mapView: RouteMeasurementMapView(
                controller: regionMap,
                userLabel: ClipLocalization.string("clip.map.you"),
                unavailableLabel: "",
                accessibilityText: ClipLocalization.string("clip.region.choose"),
                regionName: { id in regionChoices.first { $0.id == id }?.label ?? id }
            )
        ) { choice in
            chosenRegion = choice
            showingRegionSheet = false
            triggerMeasurement()
        }
        .presentationBackground(NLColor.surface)
        .presentationDetents([.large])
        .preferredColorScheme(.dark)
        .task {
            if let here = await ApproxLocationClient.shared.location() {
                regionMap.setUser(MapGeoPoint(lat: here.lat, lon: here.lon), city: here.city)
            }
        }
    }

    private var regionChoices: [RegionPickerOption] {
        guard let snapshot = catalogSnapshot, let id = targetGameID else { return [] }
        let mapping = LagcheckCatalogMapping(snapshot: snapshot)
        let suggest = !mapping.suggestedRegions(id).isEmpty && !mapping.manualRegion(id)
        let head = suggest ? [RegionPickerOption(id: "suggested", label: ClipLocalization.string("clip.region.suggested"))] : []
        let labels = Dictionary(snapshot.beacons.map { ($0.id, $0.label[langCode] ?? $0.id) }, uniquingKeysWith: { first, _ in first })
        return head + LagcheckRegionGroup.group(snapshot.beacons.map(\.id), language: langCode).flatMap { group in
            group.regionIds.map { RegionPickerOption(id: $0, label: labels[$0] ?? $0, group: group.name) }
        }
    }

    private func metricColumn(label: String, value: String, unit: String?) -> some View {
        VStack(alignment: .leading, spacing: NLSpacing.xxs) {
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                Text(verbatim: value)
                    .font(NLTypography.metricsNumber)
                    .foregroundStyle(value == "—" ? NLColor.textTertiary : NLColor.textPrimary)
                if let unit, value != "—" {
                    Text(verbatim: unit)
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textSecondary)
                }
            }
            Text(label)
                .font(NLTypography.metricsLabel)
                .tracking(NLTypography.metricsLabelTracking)
                .foregroundStyle(NLColor.textTertiary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var statusAccessibilityLabel: String {
        if isMeasuring {
            return ClipLocalization.string("clip.a11y.measuring")
        }
        guard let verdict else {
            return ClipLocalization.string("clip.a11y.empty")
        }
        if verdict == .inconclusive {
            return ClipLocalization.format(
                "clip.a11y.inconclusive",
                gameDisplayName,
                validResponseCount,
                totalResponseCount,
                effectiveRegionName
            )
        }
        return ClipLocalization.format(
            "clip.a11y.result",
            gameDisplayName,
            verdictHeadline(for: verdict),
            formatMsInt(rttMedian),
            formatMsInt(jitter),
            formatLossLocale(loss)
        )
    }

    private func formatMsInt(_ value: Double?) -> String {
        guard let value else { return "—" }
        return "\(Int(value.rounded()))"
    }

    private func formatLossLocale(_ value: Double?) -> String {
        guard let value else { return "—" }
        if value <= 0.05 { return "0" }
        let formatter = NumberFormatter()
        formatter.locale = ClipLocalization.locale
        formatter.minimumFractionDigits = 1
        formatter.maximumFractionDigits = 1
        return formatter.string(from: NSNumber(value: value)) ?? String(format: "%.1f", value)
    }

    private func verdictHeadline(for verdict: GameReadinessVerdict) -> String {
        switch verdict {
        case .ready:
            return ClipLocalization.string("clip.verdict.ready")
        case .caution:
            return ClipLocalization.string("clip.verdict.caution")
        case .notReady:
            return ClipLocalization.string("clip.verdict.not_ready")
        case .inconclusive:
            return ClipLocalization.string("clip.verdict.inconclusive")
        }
    }

    private func colorForVerdict(_ verdict: GameReadinessVerdict) -> Color {
        switch verdict {
        case .ready: return NLColor.semanticReady
        case .caution: return NLColor.semanticCaution
        case .notReady: return NLColor.semanticNotReady
        case .inconclusive: return NLColor.textSecondary
        }
    }

    /// Uma região só: mede nela. Várias: vale a de menor latência, como no app.
    private func nearestContext(_ regional: RegionalSelectionSnapshot) async -> ResolvedMeasurementContext? {
        if regional.candidates.count == 1 { return regional.candidates.first?.resolvedContext }
        #if targetEnvironment(simulator)
        return regional.candidates.first?.resolvedContext
        #else
        let coordinator = RegionalPreReadCoordinator(collector: NWRegionalPreReadCollector(onEvent: nil))
        guard case let .selected(selection) = try? await coordinator.select(snapshot: regional, manualRegionID: nil) else {
            return nil
        }
        return selection.selected.resolvedContext
        #endif
    }

    private func runClipCheck(sessionToken: UUID) async {
        guard !Task.isCancelled, activeSessionToken == sessionToken else { return }

        withAnimation {
            self.verdict = nil
            self.rttMedian = nil
            self.jitter = nil
            self.loss = nil
            self.validResponseCount = 0
            self.totalResponseCount = ProbeAcceptancePolicy.plannedProbeCount
        }
        isMeasuring = true

        var snapshot = await catalogRepository.snapshot()
        let pinned = targetGameID.map { [$0] } ?? []
        if let fresh = await catalogRepository.refresh(pinnedIDs: pinned) { snapshot = fresh }
        guard !Task.isCancelled, activeSessionToken == sessionToken else { return }
        catalogSnapshot = snapshot

        var destination: ProbeDestination? = nil
        var profile: QualityProfileID = .battleRoyaleCompetitive
        var resolvedRegionID: String? = nil
        let gameID = targetGameID ?? GameContext.genericGamingID
        let sessionContext: GameContext
        var platformContext = targetGameID.map { GameContext(gameID: $0, market: "BR", platform: .iphone) }
            ?? GameContext.genericGaming(market: "BR", platform: .iphone)

        if let snapshot {
            let mapping = LagcheckCatalogMapping(snapshot: snapshot)
            let payload = mapping.makeRemoteCatalogPayload()
            // Jogo sem versão de iPhone: mede pela plataforma publicada, como antes.
            if targetGameID != nil,
               let platforms = payload.games.first(where: { $0.id == gameID })?.contexts.first?.platforms,
               !platforms.contains(.iphone), let other = platforms.first {
                platformContext = GameContext(gameID: gameID, market: "BR", platform: other)
            }
            var decision = mapping.regionDecision(
                gameID: gameID, testChoice: chosenRegion, settingsRegion: nil, remembered: nil
            )
            if decision?.ask == true, decision?.regionIds.isEmpty == false,
               let position = await ApproxLocationClient.shared.playerPosition() {
                decision = mapping.regionDecision(
                    gameID: gameID, testChoice: chosenRegion, settingsRegion: nil, remembered: nil, position: position
                )
            }
            if decision?.ask == true {
                // Sem região confirmada: pergunta antes do teste.
                isMeasuring = false
                showingRegionSheet = true
                return
            }
            if let decision,
               let regional = try? CatalogMeasurementJourney.regionalSnapshot(
                for: platformContext, in: payload, regionIDs: decision.regionIds
               ) {
                let selected = await nearestContext(regional)
                guard !Task.isCancelled, activeSessionToken == sessionToken else { return }
                destination = selected?.destination
                profile = selected?.profileID ?? profile
                resolvedRegionID = selected?.regionID
            }
        }
        sessionContext = platformContext

        if let resolvedRegionID {
            self.regionFriendlyName = GlobalProbeRegistry.friendlyLabel(for: resolvedRegionID, languageCode: langCode)
        }

        guard let validDestination = destination else {
            guard !Task.isCancelled, activeSessionToken == sessionToken else { return }
            withAnimation {
                self.validResponseCount = 0
                self.totalResponseCount = ProbeAcceptancePolicy.plannedProbeCount
                self.verdict = .inconclusive
                self.isMeasuring = false
            }
            return
        }

        let endpoint = MeasurementEndpoint(
            host: validDestination.host,
            port: validDestination.port,
            protocolKind: validDestination.protocolKind
        )
        let plan = QuickCheckPlan(endpoint: endpoint)
        let session = MeasurementSession(
            id: UUID(),
            context: sessionContext
        )

        #if !targetEnvironment(simulator)
        let transport = NWConnectionMeasurementTransport()
        let samples = await transport.collect(session: session, plan: plan) { _ in }
        #else
        let samples: [ProbeSample] = (0..<ProbeAcceptancePolicy.plannedProbeCount).map {
            ProbeSample(sequence: $0, outcome: .transportError)
        }
        #endif

        guard !Task.isCancelled, activeSessionToken == sessionToken else { return }

        let validCount = samples.filter(\.isValidResponse).count
        let totalCount = samples.isEmpty ? ProbeAcceptancePolicy.plannedProbeCount : samples.count

        let evaluationResult = DeepCheckEvaluator.evaluate(
            restSamples: samples,
            loadSamples: nil,
            profile: profile
        )

        guard !Task.isCancelled, activeSessionToken == sessionToken else { return }

        switch evaluationResult {
        case let .completed(deepCheckResult):
            let evaluation = GameReadinessEvaluator.evaluate(
                deepCheckResult: deepCheckResult,
                profile: profile
            )
            guard !Task.isCancelled, activeSessionToken == sessionToken else { return }
            withAnimation(.easeInOut(duration: 0.3)) {
                self.validResponseCount = validCount
                self.totalResponseCount = totalCount
                if evaluation.verdict == .inconclusive {
                    self.rttMedian = nil
                    self.jitter = nil
                    self.loss = nil
                } else {
                    self.rttMedian = deepCheckResult.restResult.metrics.p50Milliseconds
                    self.jitter = deepCheckResult.restResult.metrics.jitterMilliseconds
                    self.loss = deepCheckResult.restResult.metrics.packetLossPercentage
                }
                self.verdict = evaluation.verdict
                self.isMeasuring = false
            }
        case .inconclusive:
            guard !Task.isCancelled, activeSessionToken == sessionToken else { return }
            withAnimation {
                self.validResponseCount = validCount
                self.totalResponseCount = totalCount
                self.rttMedian = nil
                self.jitter = nil
                self.loss = nil
                self.verdict = .inconclusive
                self.isMeasuring = false
            }
        }
    }
}
