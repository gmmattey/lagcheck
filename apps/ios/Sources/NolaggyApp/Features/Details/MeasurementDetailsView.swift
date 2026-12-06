import SwiftUI
import NolaggyDesign
import NolaggyDomain

struct MeasurementDetailsView: View {
    @Environment(\.dismiss) private var dismiss
    let entry: MeasurementHistoryEntry
    /// Só existe para a medição recém-concluída; o histórico não persiste série bruta.
    let samples: [ProbeSample]
    var onRetry: (() -> Void)? = nil

    private var regionName: String {
        let language = AppLocalization.locale.identifier.lowercased()
        let code = language.hasPrefix("pt") ? "pt-BR" : (language.hasPrefix("es") ? "es" : "en")
        return GlobalProbeRegistry.friendlyLabel(for: entry.resolvedContext.regionID, languageCode: code)
    }

    private var referenceRegionLabel: String {
        String(format: AppLocalization.string("quick_check.measuring.region_format %@", comment: ""), regionName)
    }

    /// `nil` quando a medição não guardou a contagem: nunca vira 0 na tela.
    private var validResponseCount: Int? {
        entry.metrics?.validResponseCount
    }

    private var totalResponseCount: Int {
        if let m = entry.metrics {
            let sum = m.validResponseCount + m.timeoutCount + m.invalidResponseCount
            if sum > 0 { return sum }
        }
        return ProbeAcceptancePolicy.plannedProbeCount
    }

    private var hasValidData: Bool {
        !entry.isInconclusive && (validResponseCount ?? 0) > 0
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: NLSpacing.lg) {
                if entry.isInconclusive {
                    inconclusiveHeaderSection
                }

                VStack(alignment: .leading, spacing: NLSpacing.sm) {
                    VStack(alignment: .leading, spacing: NLSpacing.xxs) {
                        Text("details.reference_region")
                            .font(NLTypography.footnote)
                            .foregroundStyle(NLColor.textTertiary)
                        Text(referenceRegionLabel)
                            .font(NLTypography.callout)
                            .foregroundStyle(NLColor.textSecondary)
                    }
                    VStack(alignment: .leading, spacing: NLSpacing.xxs) {
                        Text("details.measured_target")
                            .font(NLTypography.footnote)
                            .foregroundStyle(NLColor.textTertiary)
                        Text(strategyLabel)
                            .font(NLTypography.callout)
                            .foregroundStyle(NLColor.textSecondary)
                    }
                }

                if samples.count >= 2 {
                    LatencyGraph(
                        values: samples.sorted { $0.sequence < $1.sequence }.compactMap(\.roundTripMilliseconds),
                        awaitingLabel: "details.history_graph_unavailable",
                        accessibilityLabel: graphAccessibilitySummary,
                        isScanning: false
                    )
                    .frame(height: NLSizing.detailsGraphHeight)
                } else if hasValidData, let deepCheck = entry.deepCheck, let p50Rest = deepCheck.metrics.rest.p50Milliseconds {
                    let p95Rest = deepCheck.metrics.rest.p95Milliseconds ?? p50Rest
                    let p50Load = deepCheck.metrics.load?.p50Milliseconds ?? p50Rest
                    let p95Load = deepCheck.metrics.load?.p95Milliseconds ?? p95Rest
                    let p99Load = deepCheck.metrics.load?.p99Milliseconds ?? p95Load
                    let hasSpike = (deepCheck.metrics.rest.spikeCount > 0) || ((deepCheck.metrics.load?.spikeCount ?? 0) > 0)

                    VStack(alignment: .leading, spacing: NLSpacing.xs) {
                        PercentileChartView(
                            p50Rest: p50Rest,
                            p95Rest: p95Rest,
                            p50Load: p50Load,
                            p95Load: p95Load,
                            p99Load: p99Load,
                            hasSpike: hasSpike
                        )
                        .frame(height: 118)
                        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))
                        .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))

                        HStack {
                            Text(LocalizedStringKey("deep_check.graph.rest"))
                                .font(NLTypography.monospaceMetrics)
                                .foregroundStyle(NLColor.textTertiary)

                            Spacer()

                            Text(LocalizedStringKey("deep_check.graph.load"))
                                .font(NLTypography.monospaceMetrics)
                                .foregroundStyle(NLColor.textTertiary)
                        }
                    }
                }

                if hasValidData, let deepCheck = entry.deepCheck {
                    deepComparison(deepCheck)
                }

                metricList
            }
            .padding(.horizontal, NLSpacing.screenMarginHorizontal)
            .padding(.vertical, NLSpacing.lg)
        }
        .background(NolaggyScreenBackground())
        .navigationTitle(Text("details.title"))
        .navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden(true)
        .toolbarColorScheme(.dark, for: .navigationBar)
        .toolbarBackground(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                NolaggyBackButton(action: { dismiss() }, accessibilityIdentifier: "measurement-details-back")
            }
        }
        .preferredColorScheme(.dark)
    }

    private var inconclusiveHeaderSection: some View {
        VStack(alignment: .leading, spacing: NLSpacing.sm) {
            Text(LocalizedStringKey("result.inconclusive.headline"))
                .font(NLTypography.verdictHeroHeadline)
                .tracking(NLTypography.verdictTracking)
                .foregroundStyle(NLColor.textSecondary)
                .textCase(.uppercase)
                .fixedSize(horizontal: false, vertical: true)

            Text(verbatim: AppLocalization.format("result.inconclusive.observed %@", regionName))
                .font(NLTypography.bodyEmphasis)
                .foregroundStyle(NLColor.textPrimary)
                .fixedSize(horizontal: false, vertical: true)

            if let validResponseCount {
                Text(verbatim: AppLocalization.format("result.inconclusive.replies %d %d", validResponseCount, totalResponseCount))
                    .font(NLTypography.statusLine)
                    .foregroundStyle(NLColor.textSecondary)
            }

            Text(LocalizedStringKey("result.inconclusive.limit"))
                .font(NLTypography.footnote)
                .foregroundStyle(NLColor.textSecondary)
                .fixedSize(horizontal: false, vertical: true)

            if let onRetry {
                PrimaryButton(
                    title: LocalizedStringKey("result.retest_button"),
                    action: {
                        dismiss()
                        onRetry()
                    }
                )
                .padding(.top, NLSpacing.xs)
            }
        }
        .padding(NLSpacing.md)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
    }

    private var metricList: some View {
        let metrics = entry.metrics
        let valid = hasValidData
        return VStack(spacing: 1) {
            detailRow("details.p50", valid ? milliseconds(metrics?.p50Milliseconds) : "—")
            detailRow("details.p95", valid ? milliseconds(metrics?.p95Milliseconds) : "—")
            detailRow("details.p99", valid ? milliseconds(metrics?.p99Milliseconds) : "—")
            detailRow("quick_check.result.jitter", valid ? milliseconds(metrics?.jitterMilliseconds) : "—")
            detailRow("quick_check.result.loss", valid ? percentage(metrics?.packetLossPercentage) : "—")
            detailRow("quick_check.result.spikes", valid ? (metrics.map { String($0.spikeCount) } ?? "—") : "—")
            detailRow("details.worst_spike", valid ? milliseconds(metrics?.worstSpikeMilliseconds) : "—")
            detailRow("details.spike_rate", valid ? percentage(metrics?.spikeRatePercentage) : "—")
            // Sem respostas válidas não há estimativa: confiança vira "—". O perfil interno não aparece pra pessoa.
            detailRow("details.confidence", valid ? confidenceLabel : "—")
            detailRow("details.rule_version", entry.profileRuleVersion)
        }
        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
    }

    private func deepComparison(_ deepCheck: DeepCheckResult) -> some View {
        VStack(alignment: .leading, spacing: NLSpacing.sm) {
            Label(
                deepCheck.metrics.loadImpact?.classification == .material ? "deep_check.result.impact_material" : "deep_check.result.impact",
                systemImage: deepCheck.metrics.loadImpact?.classification == .material ? "exclamationmark.triangle" : "arrow.left.arrow.right"
            )
            .font(NLTypography.bodyEmphasis)
            .foregroundStyle(deepCheck.metrics.loadImpact?.classification == .material ? NLColor.scoreLagRisk : NLColor.textPrimary)
            if let impact = deepCheck.metrics.loadImpact {
                Text(impact.classification == .material ? "deep_check.result.impact_material_explanation" : "deep_check.result.impact_explanation")
                    .font(NLTypography.footnote)
                    .foregroundStyle(NLColor.textSecondary)
                MetricRow(
                    label: "quick_check.result.ping",
                    value: milliseconds(deepCheck.metrics.rest.p50Milliseconds),
                    unit: "ms",
                    style: .loadComparison,
                    loadValue: milliseconds(deepCheck.metrics.load?.p50Milliseconds)
                )
                MetricRow(
                    label: "deep_check.result.impact",
                    value: String(format: AppLocalization.string("deep_check.result.impact_value", comment: ""), Int(impact.increaseMilliseconds.rounded())),
                    style: .detailed
                )
            } else {
                Text("deep_check.result.load_unavailable")
                    .font(NLTypography.footnote)
                    .foregroundStyle(NLColor.textSecondary)
            }
        }
        .padding(NLSpacing.cardPadding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
    }

    private func detailRow(_ label: LocalizedStringKey, _ value: String) -> some View {
        VStack(spacing: 1) {
            MetricRow(label: label, value: value, style: .detailed)
            Divider().overlay(NLColor.borderHairline)
        }
    }

    private var strategyKey: String { "details.target.generic_region" }
    private var confidenceKey: String { "details.confidence.medium" }
    private var strategyLabel: String { AppLocalization.string(strategyKey, comment: "") }
    private var confidenceLabel: String { AppLocalization.string(confidenceKey, comment: "") }
    private var graphAccessibilitySummary: String {
        guard let metrics = entry.metrics else {
            return AppLocalization.string("details.history_graph_unavailable", comment: "")
        }
        return String(
            format: AppLocalization.string("details.graph_accessibility", comment: ""),
            Int((metrics.p50Milliseconds ?? 0).rounded()),
            Int((metrics.worstSpikeMilliseconds ?? 0).rounded()),
            metrics.spikeCount
        )
    }

    private func milliseconds(_ value: Double?) -> String {
        value.map { "\(Int($0.rounded())) ms" } ?? "—"
    }

    private func percentage(_ value: Double?) -> String {
        guard let value else { return "—" }
        if value <= 0.05 { return "0%" }
        let formatter = NumberFormatter()
        formatter.locale = AppLocalization.locale
        formatter.minimumFractionDigits = 1
        formatter.maximumFractionDigits = 1
        let text = formatter.string(from: NSNumber(value: value)) ?? String(format: "%.1f", value)
        return "\(text)%"
    }
}

/// Gráfico estático de percentis usado pelo histórico quando a série bruta já
/// não existe. Os pontos representam somente percentis observados, sem
/// interpolar uma nova medição.
private struct PercentileChartView: View {
    let p50Rest: Double
    let p95Rest: Double
    let p50Load: Double
    let p95Load: Double
    let p99Load: Double
    let hasSpike: Bool

    var body: some View {
        GeometryReader { proxy in
            let width = proxy.size.width
            let height = proxy.size.height
            let maximum = max(100.0, max(p99Load, p95Rest) * 1.25)
            let y: (Double) -> CGFloat = { value in
                height * (1.0 - CGFloat(min(1.0, max(0.05, value / maximum))))
            }

            ZStack(alignment: .leading) {
                Rectangle()
                    .fill(NLColor.panel.opacity(0.45))
                    .frame(width: width * 0.5)
                    .offset(x: width * 0.5)

                Path { path in
                    for fraction in [0.25, 0.5, 0.75] {
                        path.move(to: CGPoint(x: 0, y: height * fraction))
                        path.addLine(to: CGPoint(x: width, y: height * fraction))
                    }
                }
                .stroke(NLColor.borderHairline, lineWidth: 1)

                Path { path in
                    path.move(to: CGPoint(x: 0, y: y(p50Rest)))
                    path.addLine(to: CGPoint(x: width * 0.25, y: y(p50Rest)))
                    path.addLine(to: CGPoint(x: width * 0.45, y: y(p95Rest)))
                    path.addLine(to: CGPoint(x: width * 0.55, y: y(p50Load)))
                    path.addLine(to: CGPoint(x: width * 0.75, y: y(p99Load)))
                    path.addLine(to: CGPoint(x: width * 0.88, y: y(p95Load)))
                    path.addLine(to: CGPoint(x: width, y: y(p50Load)))
                }
                .stroke(NLColor.semanticReady, lineWidth: 2)

                if hasSpike {
                    Circle()
                        .fill(NLColor.coralSolar)
                        .frame(width: 7, height: 7)
                        .position(x: width * 0.75, y: y(p99Load))
                }
            }
        }
    }
}
