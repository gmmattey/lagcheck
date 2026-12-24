import SwiftUI
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

/// Tela de Resultado Canônica HIG Dark Competitive do LagCheck para iPhone (iOS 17+).
/// Revisão visual Premium Gaming (5/12/2026):
/// - Veredito protagonista sem kicker redundante
/// - Linha observada com a região real de referência
/// - 3 métricas grandes lado a lado (PING, JITTER, PERDA) em Chakra Petch 40pt
/// - Até 2 achados curtos com ponto de cor (carga e perda)
/// - Bloco curto do limite da medição
/// - Ações: TESTAR DE NOVO, Mandar pro squad (sheet com card + redes), Ver detalhes
/// - Mapa da rota abaixo das ações e anúncio nativo no final (somente resultado válido)
public struct CheckCompletoResultView: View {
    public let result: DeepCheckResult?
    public let profileID: QualityProfileID
    public let candidateProfileIds: Set<QualityProfileID>?
    public let gameID: String?
    public let gameName: String
    public let platform: Platform
    public let regionFriendlyName: String
    /// Região medida (id do catálogo). Sem ela, o resultado não desenha mapa.
    public let regionID: String?
    public let destinationKind: RouteDestinationKind
    public let isWiFi: Bool
    public let igdbArtworkCandidates: [RemoteCatalogArtworkCandidate]
    public let validResponseCount: Int?
    public let totalResponseCount: Int?
    public let showDetails: () -> Void
    public let retry: () -> Void
    public let exit: () -> Void
    public let onShare: (ShareSignal) -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var resultMap = RouteMapController()

    private enum ShareDestination: Identifiable {
        case discord(items: [Any])
        case whatsApp(items: [Any])
        case link(items: [Any], share: ShareAttempt)
        case pdf(items: [Any], share: ShareAttempt)

        var id: String {
            switch self {
            case .discord: return "discord"
            case .whatsApp: return "whatsApp"
            case .link: return "link"
            case .pdf: return "pdf"
            }
        }

        var items: [Any] {
            switch self {
            case .discord(let items), .whatsApp(let items), .link(let items, _), .pdf(let items, _):
                return items
            }
        }

        var share: ShareAttempt? {
            switch self {
            case .link(_, let share), .pdf(_, let share): return share
            case .discord, .whatsApp: return nil
            }
        }
    }

    @State private var activeShareDestination: ShareDestination? = nil
    @State private var showingShareSheet = false
    @State private var preparedShareCardURL: URL? = nil
    @State private var shareCardPreparationFailed = false
    @State private var shareCardPreparationAttempt = 0
    @State private var preparedCoverData: Data?
    @State private var preparedSharePreview: UIImage? = nil
    @AppStorage("lagcheck_gamer_nick") private var savedNick: String = ""
    @State private var showingNickSheet = false
    @State private var evaluationCache = EvaluationCache()
    @State private var showingVersusScreen = false
    public let incomingDuel: HostDuelPayload?

    private let localResponse: String?

    public init(
        result: DeepCheckResult?,
        profileID: QualityProfileID = .battleRoyaleCompetitive,
        candidateProfileIds: Set<QualityProfileID>? = nil,
        gameID: String? = nil,
        gameName: String,
        platform: Platform = .iphone,
        regionFriendlyName: String,
        regionID: String? = nil,
        destinationKind: RouteDestinationKind = .regionalReference,
        isWiFi: Bool = true,
        localResponse: String? = nil,
        igdbArtworkCandidates: [RemoteCatalogArtworkCandidate] = [],
        validResponseCount: Int? = nil,
        totalResponseCount: Int? = nil,
        showDetails: @escaping () -> Void = {},
        retry: @escaping () -> Void,
        exit: @escaping () -> Void = {},
        incomingDuel: HostDuelPayload? = nil,
        onShare: @escaping (ShareSignal) -> Void = { _ in }
    ) {
        self.localResponse = localResponse
        self.result = result
        self.profileID = profileID
        self.candidateProfileIds = candidateProfileIds
        self.gameID = gameID
        self.gameName = gameName
        self.platform = platform
        self.regionFriendlyName = regionFriendlyName
        self.regionID = regionID
        self.destinationKind = destinationKind
        self.isWiFi = isWiFi
        self.igdbArtworkCandidates = igdbArtworkCandidates
        self.validResponseCount = validResponseCount
        self.totalResponseCount = totalResponseCount
        self.showDetails = showDetails
        self.retry = retry
        self.exit = exit
        self.incomingDuel = incomingDuel
        self.onShare = onShare
    }

    /// A reavaliação serializa a série inteira e roda o motor: faz uma vez por resultado, não a cada desenho.
    private final class EvaluationCache {
        var entry: (result: DeepCheckResult?, profile: QualityProfileID, candidates: Set<QualityProfileID>?, value: GameReadinessEvaluation)?
    }

    private var evaluation: GameReadinessEvaluation {
        if let entry = evaluationCache.entry, entry.result == result, entry.profile == profileID, entry.candidates == candidateProfileIds {
            return entry.value
        }
        let value = computeEvaluation()
        evaluationCache.entry = (result, profileID, candidateProfileIds, value)
        return value
    }

    private func computeEvaluation() -> GameReadinessEvaluation {
        if let candidateProfileIds {
            return GameReadinessEvaluator.evaluateConservative(
                deepCheckResult: result,
                candidateProfiles: candidateProfileIds
            )
        }
        return GameReadinessEvaluator.evaluate(deepCheckResult: result, profile: profileID)
    }

    private var effectiveRegionName: String {
        regionFriendlyName.isEmpty
            ? AppLocalization.string("quick_check.region.reference", comment: "")
            : regionFriendlyName
    }

    private func shareCoverCandidates() async -> [RemoteCatalogArtworkCandidate] {
        guard let gameID, gameID != GameContext.genericGamingID else { return [] }
        return igdbArtworkCandidates
    }

    /// `nil` quando nenhuma fonte trouxe a contagem: nunca vira 0 na tela.
    private var resolvedValidResponses: Int? {
        validResponseCount ?? result?.restResult.metrics.validResponseCount
    }

    private var resolvedTotalResponses: Int {
        if let totalResponseCount, totalResponseCount > 0 {
            return totalResponseCount
        }
        if let m = result?.restResult.metrics {
            let sum = m.validResponseCount + m.timeoutCount + m.invalidResponseCount
            if sum > 0 { return sum }
        }
        return ProbeAcceptancePolicy.plannedProbeCount
    }

    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                // Top bar: Fechar e Contexto
                HStack {
                    Button(action: exit) {
                        Image(systemName: "chevron.backward")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(NLColor.textPrimary)
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .accessibilityIdentifier("check-completo-back")
                    .accessibilityLabel(Text("quick_check.back"))

                    Spacer()

                    Text(verbatim: regionFriendlyName.isEmpty ? "\(gameName) · \(Platform.iphone.displayName)" : "\(gameName) · \(Platform.iphone.displayName) · \(regionFriendlyName)")
                        .font(NLTypography.statusLine)
                        .foregroundStyle(NLColor.textTertiary)
                        .lineLimit(1)
                        .truncationMode(.tail)
                        .accessibilityIdentifier("check-completo-context")
                }
                .frame(height: 52)

                if evaluation.verdict == .inconclusive {
                    inconclusiveBody
                } else {
                    validResultBody(evaluation: evaluation)
                }
            }
            .padding(.horizontal, NLSpacing.md)
            .padding(.bottom, NLSpacing.xl)
        }
        .background(NLColor.deep.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbarBackground(.hidden, for: .navigationBar)
        .sheet(isPresented: $showingShareSheet) {
            squadShareSheet(evaluation: evaluation)
        }
        .sheet(item: $activeShareDestination) { destination in
            ShareSheet(items: destination.items) { status, group in
                if let share = destination.share { onShare(.finished(share, status, group)) }
            }
        }
        .sheet(isPresented: $showingNickSheet) {
            HostDuelNickSheet { nick in
                shareDuel(evaluation: evaluation, nick: nick)
            }
        }
        .fullScreenCover(isPresented: $showingVersusScreen) {
            if let incoming = incomingDuel {
                let myPayload = HostDuelPayload(
                    gameID: gameID ?? gameName.lowercased(),
                    regionID: regionFriendlyName.lowercased(),
                    p50Ms: evaluation.pingMs ?? 0.0,
                    packetLossPercent: evaluation.packetLossPercentage ?? 0.0,
                    jitterMs: evaluation.jitterMs ?? 0.0,
                    verdict: evaluation.verdict,
                    challengerNick: savedNick
                )
                HostDuelVersusView(
                    challenger: incoming,
                    opponent: myPayload,
                    gameTitle: gameName,
                    onDismiss: { showingVersusScreen = false },
                    onShare: onShare
                )
            }
        }
        .onAppear {
            if incomingDuel != nil {
                showingVersusScreen = true
            }
        }
        .task(id: "\(shareCardSnapshot(evaluation: evaluation)?.cacheKey ?? "inconclusive"):\(shareCardPreparationAttempt)") {
            preparedShareCardURL = nil
            preparedSharePreview = nil
            preparedCoverData = nil
            shareCardPreparationFailed = false
            guard let snapshot = shareCardSnapshot(evaluation: evaluation) else { return }
            // Deixa a manchete do veredito chegar à tela antes de ocupar CPU com o renderer.
            await Task.yield()
            guard !Task.isCancelled else { return }

            let candidates = await shareCoverCandidates()
            guard !Task.isCancelled else { return }
            let remoteArtData = await CascadingCatalogArtworkLoader.shared.loadFirstValidImage(candidates: candidates)
            guard !Task.isCancelled else { return }
            let artworkCacheKey = candidates.map { "\($0.source)|\($0.url)" }.joined(separator: "||")

            let cardURL = await Task.detached(priority: .userInitiated) {
                PreparedShareCard.prepare(
                    snapshot: snapshot,
                    remoteArtData: remoteArtData,
                    artworkCacheKey: artworkCacheKey
                )
            }.value
            guard !Task.isCancelled else { return }
            preparedCoverData = remoteArtData
            preparedShareCardURL = cardURL
            shareCardPreparationFailed = cardURL == nil
            preparedSharePreview = cardURL.flatMap { UIImage(contentsOfFile: $0.path) }
        }
    }

    // MARK: - Resultado Válido (Nova Ordem)

    @ViewBuilder
    private func validResultBody(evaluation: GameReadinessEvaluation) -> some View {
        // 1. Veredito protagonista (sem kicker "Resultado do Check")
        VStack(alignment: .leading, spacing: 0) {
            VerdictIndicatorBadge(verdict: evaluation.verdict, size: 18)
                .padding(.top, 24)

            Text(LocalizedStringKey(evaluation.headlineKey))
                .font(NLTypography.verdictHeroHeadline)
                .tracking(NLTypography.verdictTracking)
                .foregroundStyle(colorForVerdict(evaluation.verdict))
                .textCase(.uppercase)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("check-completo-verdict")
                .padding(.top, 8)

            // 3. Linha observada curta com a região real
            Text(verbatim: observedLine(for: evaluation))
                .font(NLTypography.bodyEmphasis)
                .foregroundStyle(NLColor.textPrimary)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 12)

            if let nextStep = loadNextStep(for: evaluation) {
                Text(verbatim: nextStep)
                    .font(NLTypography.body)
                    .foregroundStyle(NLColor.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.top, 8)
                    .accessibilityIdentifier("check-completo-next-step")
            }
        }

        // 4. Três métricas grandes lado a lado: PING, JITTER, PERDA (~40pt Chakra Petch)
        heroMetricsRow(
            pingValue: formattedMs(evaluation.pingMs),
            jitterValue: formattedMs(evaluation.jitterMs),
            lossValue: formattedLoss(evaluation.packetLossPercentage)
        )
        .padding(.top, 28)

        if let localResponse {
            Text(verbatim: localResponse)
                .font(NLTypography.statusLine)
                .foregroundStyle(NLColor.textSecondary)
                .padding(.top, NLSpacing.md)
                .accessibilityIdentifier("result-wifi")
        }

        // 5. Até dois achados curtos com ponto de cor
        let findings = shortFindings(for: evaluation)
        if !findings.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                ForEach(Array(findings.enumerated()), id: \.offset) { _, finding in
                    HStack(spacing: 10) {
                        Circle()
                            .fill(finding.color)
                            .frame(width: 8, height: 8)
                        Text(verbatim: finding.text)
                            .font(NLTypography.body)
                            .foregroundStyle(NLColor.textPrimary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
            }
            .padding(.top, 24)
        }

        // 6. Bloco curto do limite da medição
        VStack(alignment: .leading, spacing: 4) {
            Text(verbatim: AppLocalization.format(ResultRouteLimit.formatKey(gameID: gameID), effectiveRegionName))
                .font(NLTypography.captionStrong)
                .foregroundStyle(NLColor.textPrimary)

            Text(LocalizedStringKey("result.limit.body"))
                .font(NLTypography.footnote)
                .foregroundStyle(NLColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .resultLimitCard()
        .padding(.top, 24)

        // 7 & 8 & 9. Ações (TESTAR DE NOVO -> Mandar pro squad -> Ver detalhes)
        validActionsSection(evaluation: evaluation)
            .padding(.top, 24)

        // 9b. Mapa da rota medida abaixo das ações
        if let regionID, RouteMapPresentation.canDraw(regionID: regionID) {
            RouteMapPresentation.mapView(resultMap)
                .aspectRatio(16 / 10, contentMode: .fit)
                .frame(maxWidth: .infinity)
                .padding(.top, 20)
                .accessibilityIdentifier("check-completo-route-map")
                .onAppear {
                    RouteMapPresentation.ensureUser(resultMap)
                    resultMap.selectRegion(regionID, ms: evaluation.pingMs)
                }
        }

        // 10. Anúncio nativo (somente resultado válido, depois das ações)
        NativeAdSlot(placement: .result)
            .padding(.top, 24)
    }

    // MARK: - Resultado Inconclusivo Honesto

    @ViewBuilder
    private var inconclusiveBody: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(LocalizedStringKey("result.inconclusive.headline"))
                .font(NLTypography.verdictHeroHeadline)
                .tracking(NLTypography.verdictTracking)
                .foregroundStyle(NLColor.textSecondary)
                .textCase(.uppercase)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("check-completo-verdict")
                .padding(.top, 28)

            Text(verbatim: inconclusiveObservedLine)
                .font(NLTypography.bodyEmphasis)
                .foregroundStyle(NLColor.textPrimary)
                .lineSpacing(3)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 14)

            // Métricas sem dado mostram "—", nunca 0
            heroMetricsRow(pingValue: "—", jitterValue: "—", lossValue: "—")
                .padding(.top, 28)

            // Contagem real de respostas
            if let resolvedValidResponses {
                Text(verbatim: AppLocalization.format("result.inconclusive.replies %d %d", resolvedValidResponses, resolvedTotalResponses))
                    .font(NLTypography.statusLine)
                    .foregroundStyle(NLColor.textSecondary)
                    .padding(.top, 16)
            }

            // Frase de limite
            Text(LocalizedStringKey("result.inconclusive.limit"))
                .font(NLTypography.footnote)
                .foregroundStyle(NLColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
                .resultLimitCard()
                .padding(.top, 20)

            // CTA único: TESTAR DE NOVO
            PrimaryButton(
                title: LocalizedStringKey("result.retest_button"),
                action: retry
            )
            .accessibilityIdentifier("check-completo-primary-action")
            .padding(.top, 24)
        }
    }

    // MARK: - 3 Métricas Grandes Lado a Lado

    private func heroMetricsRow(pingValue: String, jitterValue: String, lossValue: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            ResultMetricColumn(
                value: pingValue,
                unit: "ms",
                label: LocalizedStringKey("game_readiness.telemetry.ping")
            )
            ResultMetricColumn(
                value: jitterValue,
                unit: "ms",
                label: LocalizedStringKey("game_readiness.telemetry.jitter")
            )
            ResultMetricColumn(
                value: lossValue,
                unit: "%",
                label: LocalizedStringKey("game_readiness.telemetry.loss")
            )
        }
        .frame(maxWidth: .infinity)
    }

    // MARK: - Ações do Resultado Válido

    private func validActionsSection(evaluation: GameReadinessEvaluation) -> some View {
        VStack(spacing: 12) {
            // 7. CTA primário roxo: TESTAR DE NOVO
            PrimaryButton(
                title: LocalizedStringKey("result.retest_button"),
                action: retry
            )
            .accessibilityIdentifier("check-completo-primary-action")

            if incomingDuel != nil {
                Button(action: { showingVersusScreen = true }) {
                    HStack(spacing: 8) {
                        Image(systemName: "trophy.fill")
                            .font(.system(size: 14, weight: .bold))
                        Text(LocalizedStringKey("result.duel_scoreboard"))
                            .font(NLTypography.ctaButton)
                    }
                    .resultSecondaryButtonLabel()
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("check-completo-versus-replay")
            }

            // 9. Ver detalhes
            Button(action: showDetails) {
                Text(LocalizedStringKey("result.details_button"))
                    .font(NLTypography.ctaButton)
                    .resultSecondaryButtonLabel()
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("check-completo-details")

            // Compartilhar fica após o detalhe. Em resultado de cautela, a
            // pessoa entende a evidência antes de transformar isso em post.
            Button(action: { showingShareSheet = true }) {
                HStack(spacing: 8) {
                    Image(systemName: "square.and.arrow.up")
                        .font(.system(size: 14, weight: .semibold))
                    Text(LocalizedStringKey("result.send_to_squad"))
                        .font(NLTypography.ctaButton)
                }
                .resultSecondaryButtonLabel()
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("check-completo-send-squad")
        }
    }

    // MARK: - Sheet "Mandar pro squad" (Card + Redes + PDF)

    private func squadShareSheet(evaluation: GameReadinessEvaluation) -> some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    sharePreview(evaluation: evaluation)

                    if let scene = currentShareScene(evaluation: evaluation) {
                        ShareNetworkBar(
                            scene: scene,
                            linkCardURL: preparedShareCardURL,
                            coverData: preparedCoverData,
                            onDeliver: { items, share in
                                showingShareSheet = false
                                DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                                    activeShareDestination = .link(items: items, share: share)
                                }
                            },
                            onShare: { onShare(.opened($0)) },
                            onFinish: { onShare(.finished($0, $1)) }
                        )
                        .frame(maxWidth: 360)
                    }

                    Button {
                        showingShareSheet = false
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                            exportResultPDF(evaluation: evaluation)
                        }
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "doc.text.fill")
                                .font(.system(size: 15, weight: .medium))
                            Text(LocalizedStringKey("common.export_pdf"))
                                .font(NLTypography.ctaButton)
                        }
                        .foregroundStyle(NLColor.textSecondary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("check-completo-export-pdf")
                }
                .padding(.horizontal, NLSpacing.md)
                .padding(.vertical, NLSpacing.lg)
            }
            .background(NLColor.deep.ignoresSafeArea())
            .navigationTitle(Text(LocalizedStringKey("result.send_to_squad")))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(action: { showingShareSheet = false }) {
                        Text(LocalizedStringKey("common.close"))
                            .font(NLTypography.bodyEmphasis)
                            .foregroundStyle(NLColor.textSecondary)
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .preferredColorScheme(.dark)
    }

    private func sharePreview(evaluation: GameReadinessEvaluation) -> some View {
        let a11yLabel: String
        if shareCardPreparationFailed {
            a11yLabel = AppLocalization.string("share.card.failed", comment: "")
        } else if preparedSharePreview != nil {
            a11yLabel = "\(AppLocalization.string("share.card.ready", comment: "")): \(AppLocalization.string(evaluation.headlineKey, comment: "")), \(gameName), \(effectiveRegionName)"
        } else {
            a11yLabel = AppLocalization.string("share.card.preparing", comment: "")
        }

        return Group {
            if shareCardPreparationFailed {
                Button {
                    preparedShareCardURL = nil
                    preparedSharePreview = nil
                    shareCardPreparationFailed = false
                    shareCardPreparationAttempt += 1
                } label: {
                    VStack(spacing: 8) {
                        Text(AppLocalization.string("share.card.failed", comment: ""))
                            .font(NLTypography.body)
                        Text(AppLocalization.string("share.card.retry", comment: ""))
                            .font(NLTypography.captionStrong)
                    }
                    .foregroundStyle(NLColor.textSecondary)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("check-completo-share-preview")
                .accessibilityHint(AppLocalization.string("share.card.retry", comment: ""))
            } else {
                Button {
                    if let preparedSharePreview {
                        showingShareSheet = false
                        let share = ShareAttempt(origin: .cardPreview)
                        onShare(.opened(share))
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                            activeShareDestination = .link(items: [preparedSharePreview, ShareCaption.card(gameName: gameName)], share: share)
                        }
                    }
                } label: {
                    Group {
                        if let preparedSharePreview {
                            Image(uiImage: preparedSharePreview).resizable().scaledToFit()
                        } else {
                            RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous).fill(NLColor.surface)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("check-completo-share-preview")
                .accessibilityHint(AppLocalization.string("share.card.open_hint", comment: ""))
            }
        }
        .frame(maxWidth: 360)
        .aspectRatio(1200.0 / 630.0, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))
        .shadow(color: NLShadow.cardColor, radius: 8, x: 0, y: 4)
        .accessibilityLabel(a11yLabel)
        .frame(maxWidth: .infinity, alignment: .center)
    }

    // MARK: - Achados Curtos & Linha Observada

    private struct ShortFinding {
        let text: String
        let color: Color
    }

    private func observedLine(for evaluation: GameReadinessEvaluation) -> String {
        switch evaluation.verdict {
        case .ready:
            return AppLocalization.format("result.observed.ready %@", effectiveRegionName)
        case .caution:
            if evaluation.isUnderLoadAffected {
                return AppLocalization.format("result.observed.caution.load %@", effectiveRegionName)
            }
            if evaluation.findings.contains(where: { $0.kind == .latencySpikes && $0.severity == .warning }),
               let typical = evaluation.pingMs, let peak = evaluation.worstSpikeMs,
               typical.isFinite, peak.isFinite, peak.rounded() > typical.rounded() {
                return AppLocalization.format("result.observed.caution.peak", Int(typical.rounded()), Int(peak.rounded()))
            }
            return AppLocalization.format("result.observed.caution.general %@", effectiveRegionName)
        case .notReady:
            if let loss = evaluation.packetLossPercentage, loss > 0.05 {
                return AppLocalization.format("result.observed.not_ready.loss %@", effectiveRegionName)
            }
            return AppLocalization.format("result.observed.not_ready.general %@", effectiveRegionName)
        case .inconclusive:
            return AppLocalization.format("result.inconclusive.observed %@", effectiveRegionName)
        }
    }

    private var inconclusiveObservedLine: String {
        if resolvedValidResponses == 0 {
            return AppLocalization.format("result.inconclusive.zero %@", effectiveRegionName)
        }
        return AppLocalization.format("result.inconclusive.observed %@", effectiveRegionName)
    }

    private func shortFindings(for evaluation: GameReadinessEvaluation) -> [ShortFinding] {
        var items: [ShortFinding] = []

        if let loadImpact = evaluation.metrics?.loadImpact,
           loadNextStep(for: evaluation) == nil {
            // Queda de latência sob carga é ruído de medição: mostra +0, nunca valor negativo.
            let delta = max(0, Int(loadImpact.increaseMilliseconds.rounded()))
            let signed = "+\(delta)"
            let grade = loadImpact.bufferbloatGrade
            let dotColor: Color
            if grade == .aPlus || grade == .a || grade == .b {
                dotColor = NLColor.readyGreen
            } else if grade == .c {
                dotColor = NLColor.cautionYellow
            } else {
                dotColor = NLColor.notReadyRed
            }
            items.append(ShortFinding(
                text: AppLocalization.format("result.finding.busy_network %@", signed),
                color: dotColor
            ))
        }

        if let loss = evaluation.packetLossPercentage {
            if loss <= 0.05 {
                items.append(ShortFinding(
                    text: AppLocalization.string("result.finding.no_packet_loss", comment: ""),
                    color: NLColor.readyGreen
                ))
            } else {
                let dotColor = (evaluation.verdict == .notReady || loss >= 2.0) ? NLColor.notReadyRed : NLColor.cautionYellow
                items.append(ShortFinding(
                    text: AppLocalization.format("result.finding.packet_loss %@", formattedLoss(loss)),
                    color: dotColor
                ))
            }
        }

        if items.count < 2 {
            for finding in evaluation.findings where finding.kind != .loadDegradation && finding.kind != .packetLoss {
                items.append(ShortFinding(
                    text: AppLocalization.string(finding.labelKey, comment: ""),
                    color: colorForFindingSeverity(finding.severity)
                ))
                if items.count >= 2 { break }
            }
        }

        return Array(items.prefix(2))
    }

    /// Só recomenda reduzir o uso da rede quando o resultado mediu uma
    /// degradação sob carga. Outros vereditos mantêm sua causa observada.
    private func loadNextStep(for evaluation: GameReadinessEvaluation) -> String? {
        guard evaluation.isUnderLoadAffected,
              let impact = evaluation.metrics?.loadImpact else { return nil }
        let delta = max(0, Int(impact.increaseMilliseconds.rounded()))
        guard delta > 0 else { return nil }
        return AppLocalization.format("result.recommendation.load %@", "\(delta)")
    }

    // MARK: - Exportação PDF & Duelo

    private func exportResultPDF(evaluation: GameReadinessEvaluation) {
        let share = ShareAttempt(origin: .resultPDF, channel: "pdf")
        onShare(.opened(share))
        let topOpt = HighImpactOptimizationEvaluator.evaluateSingleTopOptimization(
            targetPlatform: .iphone,
            evaluation: evaluation,
            isWiFi: isWiFi
        )
        let uiColor: UIColor
        switch evaluation.verdict {
        case .ready: uiColor = UIColor(NLColor.semanticReady)
        case .caution: uiColor = UIColor(NLColor.semanticCaution)
        case .notReady: uiColor = UIColor(NLColor.semanticNotReady)
        case .inconclusive: uiColor = .lightGray
        }

        let scoreStr = result.map { "\($0.restResult.finalScore)" } ?? "—"
        let bufferbloatGrade = evaluation.findings.contains(where: { $0.kind == .loadDegradation }) ? "Degradado" : "Estável"

        if let pdfURL = LagCheckPDFExporter.generateMeasurementResultPDF(
            gameName: gameName,
            platformName: Platform.iphone.displayName,
            regionName: effectiveRegionName,
            verdictHeadline: AppLocalization.string(evaluation.headlineKey, comment: ""),
            verdictColor: uiColor,
            verdictSubtitle: observedLine(for: evaluation),
            scoreText: scoreStr,
            pingMs: evaluation.pingMs,
            jitterMs: evaluation.jitterMs,
            lossPercentage: evaluation.packetLossPercentage,
            bufferbloatGrade: bufferbloatGrade,
            topOptimization: topOpt.instruction,
            optimizationSeverity: topOpt.impactBadge
        ) {
            self.activeShareDestination = .pdf(items: [pdfURL], share: share)
        } else {
            onShare(.finished(share, .failed))
        }
    }

    private func shareDuel(evaluation: GameReadinessEvaluation, nick: String) {
        let payload = HostDuelPayload(
            gameID: gameID ?? gameName.lowercased(),
            regionID: regionFriendlyName.lowercased(),
            p50Ms: evaluation.pingMs ?? 0.0,
            packetLossPercent: evaluation.packetLossPercentage ?? 0.0,
            jitterMs: evaluation.jitterMs ?? 0.0,
            verdict: evaluation.verdict,
            challengerNick: nick
        )
        let challengerName = nick.isEmpty ? AppLocalization.string("host_duel.name.challenger", comment: "") : nick
        let shareText = AppLocalization.format(
            "host_duel.invitation.discord %@ %@ %d %d %@",
            gameName,
            challengerName,
            Int(payload.p50Ms.rounded()),
            Int(payload.packetLossPercent.rounded()),
            payload.toWebURL()?.absoluteString ?? "https://lagcheck.signallq.com/vs"
        )
        let share = ShareAttempt(origin: .duelInvite)
        onShare(.opened(share))
        activeShareDestination = .link(items: [shareText], share: share)
    }

    // MARK: - Helpers & Formatação

    private func formattedMs(_ value: Double?) -> String {
        guard let value else { return "—" }
        return "\(Int(value.rounded()))"
    }

    private func formattedLoss(_ loss: Double?) -> String {
        guard let loss else { return "—" }
        if loss <= 0.05 {
            return "0"
        }
        let formatter = NumberFormatter()
        formatter.locale = AppLocalization.locale
        formatter.minimumFractionDigits = 1
        formatter.maximumFractionDigits = 1
        return formatter.string(from: NSNumber(value: loss)) ?? String(format: "%.1f", loss)
    }

    private func currentShareScene(evaluation: GameReadinessEvaluation) -> ShareMediaScene? {
        let isGeneric = gameID == GameContext.genericGamingID
        let assetName = isGeneric ? "" : (
            gameID.flatMap(GameArtworkAssetResolver.assetName(for:))
                ?? GameArtworkAssetResolver.assetName(for: gameName)
                ?? ""
        )
        return ShareMediaScene.from(
            gameName: gameName,
            artAssetName: assetName,
            verdict: evaluation.verdict,
            headline: AppLocalization.string(evaluation.headlineKey, comment: ""),
            regionName: effectiveRegionName,
            pingMs: evaluation.pingMs,
            jitterMs: evaluation.jitterMs,
            lossPercentage: evaluation.packetLossPercentage
        )
    }

    private func shareCardSnapshot(evaluation: GameReadinessEvaluation) -> PreparedShareCardSnapshot? {
        guard let scene = currentShareScene(evaluation: evaluation) else { return nil }
        let ident = result.map(measurementIdentity(for:)) ?? "\(gameName)_\(regionFriendlyName)"
        return PreparedShareCardSnapshot.from(
            scene: scene,
            localeTag: AppLocalization.locale.identifier,
            measurementIdentity: ident
        )
    }

    private func measurementIdentity(for result: DeepCheckResult) -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        let data = (try? encoder.encode(result)) ?? Data()
        var hash: UInt64 = 1_469_598_103_934_665_603
        for byte in data { hash ^= UInt64(byte); hash &*= 1_099_511_628_211 }
        return String(hash, radix: 16)
    }

    private func colorForVerdict(_ verdict: GameReadinessVerdict) -> Color {
        switch verdict {
        case .ready: return NLColor.readyGreen
        case .caution: return NLColor.cautionYellow
        case .notReady: return NLColor.notReadyRed
        case .inconclusive: return NLColor.textSecondary
        }
    }

    private func colorForFindingSeverity(_ severity: NetworkFinding.Severity) -> Color {
        switch severity {
        case .positive: return NLColor.readyGreen
        case .warning: return NLColor.cautionYellow
        case .negative: return NLColor.notReadyRed
        case .neutral: return NLColor.textTertiary
        }
    }
}

// MARK: - Peças compartilhadas entre os resultados do Completo e do Rápido

/// Métrica grande do resultado. Sem dado ("—") não mostra unidade.
struct ResultMetricColumn: View {
    let value: String
    let unit: String
    let label: LocalizedStringKey

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline, spacing: 3) {
                Text(verbatim: value)
                    .font(NLTypography.metricsNumberHero)
                    .foregroundStyle(value == "—" ? NLColor.textTertiary : NLColor.textPrimary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)

                if value != "—" {
                    Text(verbatim: unit)
                        .font(.custom("ChakraPetch-SemiBold", size: 15, relativeTo: .subheadline))
                        .foregroundStyle(NLColor.textSecondary)
                        .lineLimit(1)
                }
            }

            Text(label)
                .font(NLTypography.metricsLabel)
                .tracking(NLTypography.metricsLabelTracking)
                .foregroundStyle(NLColor.textTertiary)
                .textCase(.uppercase)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Decisão 177: o resultado de um jogo mostra a região do jogo (estimativa); só o Check Geral, sem jogo, segue como
/// rota de referência. Nunca "o servidor da partida".
enum ResultRouteLimit {
    static func formatKey(gameID: String?) -> String {
        guard let gameID, gameID != GameContext.genericGamingID else { return "result.limit.route_format %@" }
        return "result.limit.game_region_format %@"
    }
}

extension View {
    /// Card do limite da medição.
    func resultLimitCard() -> some View {
        padding(.horizontal, 16)
            .padding(.vertical, 14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
    }

    /// Rótulo de botão secundário do resultado.
    func resultSecondaryButtonLabel() -> some View {
        foregroundStyle(NLColor.textPrimary)
            .frame(maxWidth: .infinity)
            .frame(height: 54)
            .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
    }
}
