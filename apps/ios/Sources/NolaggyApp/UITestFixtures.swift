import Foundation
import NolaggyApplication
import NolaggyDomain

/// Dados exclusivos de revisão visual no simulador. Não são rota, transporte ou fallback de rede.
enum UITestFixtures {
    static let launchArgument = "-ui-fixture-valid-result"
    static let resetLanguageArgument = "-ui-fixture-reset-language"

    static func isEnabled(_ argument: String) -> Bool {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains(argument)
        #else
        false
        #endif
    }

    /// Resultado do Rápido para revisão visual, com ou sem dado. `nil` fora dessas fixtures.
    static var quickResultFixture: CheckReadingFixture? {
        if isEnabled("-ui-fixture-quick-result") {
            return CheckReadingFixture(reading: CheckReading.evaluate((0..<4).flatMap { _ in [14, 15, 15, 16, 15, 14, 21, 15, 16, 15] }))
        }
        if isEnabled("-ui-fixture-quick-no-data") { return CheckReadingFixture(reading: nil) }
        return nil
    }

    struct CheckReadingFixture { let reading: CheckReadingResult? }

    static let gatewaySamples: [Double] = [66, 80, 95, 101, 120]

    static var validEntry: MeasurementHistoryEntry {
        let context = try! PilotCatalog.pilotBase.resolve(GameContext(gameID: "fortnite", market: "BR", platform: .iphone))
        let metrics = QualityMetrics(
            validResponseCount: 30, timeoutCount: 0, invalidResponseCount: 0,
            p50Milliseconds: 24, p95Milliseconds: 41, p99Milliseconds: 58, jitterMilliseconds: 3,
            packetLossPercentage: 0, spikeCount: 2, severeSpikeCount: 0, spikeRatePercentage: 6.67,
            p95ToP50Ratio: 1.71, worstSpikeMilliseconds: 72,
            components: QualityComponents(latency: 100, loss: 100, jitter: 100, tail: 62, spikes: 76, consistency: 80, stability: 76)
        )
        let restSamples = (0..<60).map { seq in
            ProbeSample(sequence: seq, roundTripMilliseconds: seq % 10 == 0 ? 41 : 24, outcome: .received)
        }
        return MeasurementHistoryEntry(
            completedAt: Date(), resolvedContext: context, profileRuleVersion: context.catalogVersion,
            result: QualityResult(metrics: metrics, rawScore: 92, finalScore: 92, resultClass: .excellent, appliedGuardrails: [], samples: restSamples),
            primaryCause: .stableConnection
        )
    }

    static var inconclusiveEntry: MeasurementHistoryEntry {
        let context = try! PilotCatalog.pilotBase.resolve(GameContext(gameID: "fortnite", market: "BR", platform: .iphone))
        let metrics = QualityMetrics(
            validResponseCount: 0, timeoutCount: 30, invalidResponseCount: 0,
            p50Milliseconds: nil, p95Milliseconds: nil, p99Milliseconds: nil, jitterMilliseconds: nil,
            packetLossPercentage: 100, spikeCount: 0, severeSpikeCount: 0, spikeRatePercentage: 0,
            p95ToP50Ratio: nil, worstSpikeMilliseconds: nil, components: nil
        )
        return MeasurementHistoryEntry.completedInconclusive(
            resolvedContext: context,
            diagnostics: metrics
        )
    }

    static let validSamples: [ProbeSample] = [24, 26, 23, 29, 25, 72, 24, 27, 22, 28, 25, 24, 41, 26, 23, 25].enumerated().map {
        ProbeSample(sequence: $0.offset, roundTripMilliseconds: Double($0.element), outcome: .received)
    }

    static var validDeepResult: DeepCheckResult {
        let rest = validEntry.result!
        let load = QualityMetrics(
            validResponseCount: 30, timeoutCount: 0, invalidResponseCount: 0,
            p50Milliseconds: 91, p95Milliseconds: 116, p99Milliseconds: 128, jitterMilliseconds: 19,
            packetLossPercentage: 0, spikeCount: 4, severeSpikeCount: 0, spikeRatePercentage: 13.33,
            p95ToP50Ratio: 1.27, worstSpikeMilliseconds: 132,
            components: QualityComponents(latency: 65, loss: 100, jitter: 44, tail: 50, spikes: 55, consistency: 50, stability: 50)
        )
        let loadSamples = (0..<60).map { seq in
            ProbeSample(sequence: seq, roundTripMilliseconds: seq % 12 == 0 ? 116 : 91, outcome: .received)
        }
        return DeepCheckResult(
            restResult: rest,
            metrics: DeepCheckMetrics(
                rest: rest.metrics,
                load: load,
                loadImpact: DeepCheckLoadImpact(restP50Milliseconds: 24, loadP50Milliseconds: 91),
                loadSamples: loadSamples
            )
        )
    }
}

#if DEBUG
/// Somente para XCUITest. Os testes de navegação e limpeza nunca tocam o histórico do aparelho.
actor HistoryPreviewRepository: MeasurementHistoryRepository {
    private var entries: [MeasurementHistoryEntry]

    init(count: Int) {
        let base = UITestFixtures.validEntry.resolvedContext
        let region = ProcessInfo.processInfo.arguments.contains("-ui-history-ireland") ? "eu-west-1" : base.regionID
        let context = ResolvedMeasurementContext(
            context: base.context, catalogVersion: base.catalogVersion, profileID: base.profileID,
            regionID: region, destination: GlobalProbeRegistry.definition(for: region)?.probeDestination ?? base.destination,
            strategy: base.strategy, confidence: base.confidence, observedPhoneNetwork: .wifi
        )
        let now = Date()
        entries = [16, 25, 23, 30, 27, 38, 31, 34].prefix(count).enumerated().compactMap { index, ping in
            let samples = (0..<60).map { sequence in
                let spike = index == 0 && (48...51).contains(sequence)
                return ProbeSample(
                    sequence: sequence, roundTripMilliseconds: spike ? 82 : Double(ping),
                    outcome: .received
                )
            }
            guard case let .completed(result) = QualityEvaluator.evaluate(samples: samples, profile: context.profileID)
            else { return nil }
            return .completedQuickCheck(
                resolvedContext: context, result: result,
                completedAt: now.addingTimeInterval(-Double(index) * 36 * 3600)
            )
        }
    }

    func save(_ entry: MeasurementHistoryEntry) { entries.insert(entry, at: 0) }
    func loadHistory() -> [MeasurementHistoryEntry] { entries }
    func deleteAll() { entries.removeAll() }
}
#endif
