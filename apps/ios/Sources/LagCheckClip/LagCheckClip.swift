import SwiftUI
import StoreKit
import NolaggyDomain
import NolaggyDesign
import NolaggyApplication
import NolaggyInfrastructure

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

    private var langCode: String {
        let id = Locale.current.identifier.lowercased()
        if id.hasPrefix("pt") { return "pt-BR" }
        if id.hasPrefix("es") { return "es" }
        return "en"
    }

    private func localized(_ pt: String, en: String, es: String) -> String {
        switch langCode {
        case "pt-BR": return pt
        case "es": return es
        default: return en
        }
    }

    private var effectiveRegionName: String {
        regionFriendlyName.isEmpty
            ? localized("região de referência", en: "reference region", es: "región de referencia")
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
                        .accessibilityLabel("LagCheck")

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
                    Text(gameDisplayName.uppercased())
                        .font(NLTypography.metricsLabel)
                        .foregroundStyle(NLColor.textTertiary)
                        .tracking(1.2)

                    if let verdict = verdict {
                        if verdict == .inconclusive {
                            Text(localized("— INCONCLUSIVO", en: "— INCONCLUSIVE", es: "— INCONCLUSO"))
                                .font(NLTypography.verdictHeadline)
                                .foregroundStyle(NLColor.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)

                            Text(
                                String(
                                    format: localized(
                                        "A rota até %@ quase não respondeu. Sem nota desta vez.",
                                        en: "The route to %@ barely responded. No verdict this time.",
                                        es: "La ruta hasta %@ casi no respondió. Sin nota esta vez."
                                    ),
                                    effectiveRegionName
                                )
                            )
                            .font(NLTypography.body)
                            .foregroundStyle(NLColor.textPrimary)
                            .fixedSize(horizontal: false, vertical: true)

                            // Métricas sem dado mostram "—", nunca 0
                            HStack(spacing: NLSpacing.lg) {
                                metricColumn(label: "PING", value: "—", unit: nil)
                                metricColumn(label: "JITTER", value: "—", unit: nil)
                                metricColumn(label: localized("PERDA", en: "LOSS", es: "PÉRDIDA"), value: "—", unit: nil)
                            }
                            .padding(.top, NLSpacing.xs)

                            Text(
                                String(
                                    format: localized(
                                        "%d de %d respostas",
                                        en: "%d of %d replies",
                                        es: "%d de %d respuestas"
                                    ),
                                    validResponseCount,
                                    totalResponseCount
                                )
                            )
                            .font(NLTypography.statusLine)
                            .foregroundStyle(NLColor.textSecondary)

                            Text(
                                localized(
                                    "Isso não diz nada sobre o servidor do jogo.",
                                    en: "This says nothing about the game server.",
                                    es: "Esto no dice nada sobre el servidor del juego."
                                )
                            )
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
                                    label: localized("PERDA", en: "LOSS", es: "PÉRDIDA"),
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

                            Text(localized("Testando a rota…", en: "Testing route…", es: "Probando la ruta…"))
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

                            Text(localized("PRONTO PRA RANKED?", en: "READY FOR RANKED?", es: "¿LISTO PARA RANKED?"))
                                .font(NLTypography.headline)
                                .foregroundStyle(NLColor.textPrimary)

                            Text(localized("Testa antes de entrar na fila.", en: "Test before you queue.", es: "Prueba antes de entrar en cola."))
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

                Spacer()

                // Ação Primária: TESTAR DE NOVO; segunda ação: Baixar app completo
                VStack(spacing: NLSpacing.sm) {
                    if verdict != nil {
                        Button(action: {
                            triggerMeasurement()
                        }) {
                            Text(localized("TESTAR DE NOVO", en: "TEST AGAIN", es: "PROBAR DE NUEVO"))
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
                                Text(localized("Baixar app completo", en: "Download full app", es: "Descargar app completa"))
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
                            Text(localized("TESTAR AGORA", en: "TEST NOW", es: "PROBAR AHORA"))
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
        .appStoreOverlay(isPresented: $showAppStoreOverlay) {
            SKOverlay.AppClipConfiguration(position: .bottom)
        }
        .task(id: targetGameID) {
            triggerMeasurement()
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
            return localized("Rota de referência", en: "Reference route", es: "Ruta de referencia")
        }
        if let basePayload = bundledCatalog,
           let game = basePayload.games.first(where: { $0.id == id }) {
            return game.name
        }
        return id.replacingOccurrences(of: "-", with: " ").capitalized
    }

    private var bundledCatalog: RemoteCatalogPayload? {
        guard let data = DebugCatalogBase.envelopeData() else { return nil }
        return try? RemoteCatalogVerifier.decodeBundled(data)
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

    private func formatMsInt(_ value: Double?) -> String {
        guard let value else { return "—" }
        return "\(Int(value.rounded()))"
    }

    private func formatLossLocale(_ value: Double?) -> String {
        guard let value else { return "—" }
        if value <= 0.05 { return "0" }
        let formatter = NumberFormatter()
        formatter.locale = Locale.current
        formatter.minimumFractionDigits = 1
        formatter.maximumFractionDigits = 1
        return formatter.string(from: NSNumber(value: value)) ?? String(format: "%.1f", value)
    }

    private func verdictHeadline(for verdict: GameReadinessVerdict) -> String {
        switch verdict {
        case .ready:
            return localized("PRONTO PARA RANKED", en: "READY FOR RANKED", es: "LISTO PARA RANKED")
        case .caution:
            return localized("CONDIÇÕES INSTÁVEIS", en: "UNSTABLE CONDITIONS", es: "CONDICIONES INESTABLES")
        case .notReady:
            return localized("EU EVITARIA RANKED AGORA", en: "I'D AVOID RANKED RIGHT NOW", es: "EVITARÍA RANKED AHORA")
        case .inconclusive:
            return localized("— INCONCLUSIVO", en: "— INCONCLUSIVE", es: "— INCONCLUSO")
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

        let catalog = bundledCatalog
        var destination: ProbeDestination? = nil
        var profile: QualityProfileID = .battleRoyaleCompetitive
        var resolvedRegionID: String? = nil
        let sessionContext: GameContext

        if let gameID = targetGameID {
            let rawContext = GameContext(gameID: gameID, market: "BR", platform: .iphone)
            sessionContext = rawContext

            if let catalog = catalog {
                let resolution = try? RemoteCatalogVerifier.resolve(rawContext, in: catalog)
                if case let .available(resolved) = resolution {
                    destination = resolved.destination
                    profile = resolved.profileID
                    resolvedRegionID = resolved.regionID
                } else if let catalogGame = catalog.games.first(where: { $0.id == gameID }),
                          let firstContext = catalogGame.contexts.first(where: { $0.availability == .available }),
                          let fallbackPlatform = firstContext.platforms.first {
                    let platformContext = GameContext(gameID: gameID, market: firstContext.market, platform: fallbackPlatform)
                    if case let .available(resolved) = try? RemoteCatalogVerifier.resolve(platformContext, in: catalog) {
                        destination = resolved.destination
                        profile = resolved.profileID
                        resolvedRegionID = resolved.regionID
                    }
                }
            }

            if destination == nil {
                guard !Task.isCancelled, activeSessionToken == sessionToken else { return }
                withAnimation {
                    self.regionFriendlyName = resolvedRegionID.map { GlobalProbeRegistry.friendlyLabel(for: $0, languageCode: langCode) } ?? ""
                    self.validResponseCount = 0
                    self.totalResponseCount = ProbeAcceptancePolicy.plannedProbeCount
                    self.verdict = .inconclusive
                    self.isMeasuring = false
                }
                return
            }
        } else {
            let genericContext = GameContext.genericGaming(market: "BR", platform: .iphone)
            sessionContext = genericContext
            if let catalog = catalog,
               case let .available(resolved) = try? RemoteCatalogVerifier.resolve(genericContext, in: catalog) {
                destination = resolved.destination
                profile = resolved.profileID
                resolvedRegionID = resolved.regionID
            }
        }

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
