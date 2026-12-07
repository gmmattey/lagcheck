import SwiftUI
import NolaggyDesign
import NolaggyDomain

private func historyDate(_ date: Date, time: Bool = true) -> String {
    let format = Date.FormatStyle(date: .abbreviated, time: time ? .shortened : .omitted)
        .locale(AppLocalization.locale)
    return date.formatted(format)
}

private extension StabilityPointDTO {
    var date: Date { Date(timeIntervalSince1970: Double(capturedAtEpochMs) / 1_000) }
    var ping: Int { Int(pingMs.rounded()) }
}

private func verdict(_ value: GameReadinessVerdict) -> (title: String, color: Color) {
    let key: String
    let color: Color
    switch value {
    case .ready: (key, color) = ("game_readiness.verdict.ready.headline", NLColor.semanticReady)
    case .caution: (key, color) = ("game_readiness.verdict.caution.headline", NLColor.semanticCaution)
    case .notReady: (key, color) = ("game_readiness.verdict.not_ready.headline", NLColor.semanticNotReady)
    case .inconclusive: (key, color) = ("game_readiness.verdict.inconclusive.headline", NLColor.textSecondary)
    }
    return (AppLocalization.string(key), color)
}

/// A curva de sessão usa as respostas em repouso. Ausência de resposta interrompe o traço.
struct SessionPingCard: View {
    let entry: MeasurementHistoryEntry
    let gameName: String
    let onOpenDetails: () -> Void

    private var samples: [Double?] {
        guard !entry.isInconclusive else { return [] }
        return (entry.deepCheck?.restResult.samples ?? entry.result?.samples ?? [])
            .sorted { $0.sequence < $1.sequence }
            .map { sample in
                guard sample.isValidResponse, let ms = sample.roundTripMilliseconds,
                      ms.isFinite, ms >= 0 else { return nil }
                return ms
            }
    }

    var body: some View {
        let status = entry.isInconclusive ? GameReadinessVerdict.inconclusive : entry.readinessVerdict ?? .inconclusive
        let style = verdict(status)
        let trace = samples
        let values = trace.compactMap { $0 }
        VStack(alignment: .leading, spacing: NLSpacing.space3) {
            Text(AppLocalization.string("history.session.kicker") + " · " + historyDate(entry.completedAt))
                .font(NLTypography.sectionHeader).foregroundStyle(NLColor.textSecondary)
            VStack(alignment: .leading, spacing: NLSpacing.space3) {
                Text(gameName).font(NLTypography.bodyEmphasis)
                Text(style.title).font(NLTypography.displayTitle).foregroundStyle(style.color)
                if status == .inconclusive {
                    Text("history.session.no_samples").font(NLTypography.body)
                } else {
                    if let typical = entry.metrics?.p50Milliseconds, let peak = values.max() ?? entry.metrics?.worstSpikeMilliseconds {
                        let key = status == .caution && (entry.metrics?.spikeCount ?? 0) > 0
                            ? "result.observed.caution.peak" : "history.session.summary"
                        Text(AppLocalization.format(key, Int(typical.rounded()), Int(peak.rounded())))
                            .font(NLTypography.body)
                    }
                    if values.count > 1, let low = values.min(), let high = values.max() {
                        Text("history.session.ping").font(NLTypography.sectionHeader).foregroundStyle(NLColor.textSecondary)
                        PingTrace(values: trace, tint: style.color, session: true)
                            .accessibilityElement(children: .ignore)
                            .accessibilityLabel(AppLocalization.format("history.session.a11y", Int(low.rounded()), Int(high.rounded())))
                        HStack {
                            Text("history.session.start")
                            Spacer()
                            Text("history.session.end")
                        }.font(NLTypography.captionStrong).foregroundStyle(NLColor.textSecondary)
                    } else {
                        Text("history.session.no_trace").font(NLTypography.footnote).foregroundStyle(NLColor.textSecondary)
                    }
                }
                Button(action: onOpenDetails) {
                    HistoryLink(title: "history.session.details")
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("history-latest-\(entry.id)")
            }
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(NLSpacing.md)
            .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md))
        }
        .foregroundStyle(NLColor.textPrimary)
    }
}

private struct HistoryLink: View {
    let title: LocalizedStringKey
    var body: some View {
        HStack {
            Text(title).font(NLTypography.bodyEmphasis).foregroundStyle(NLColor.gamerPurpleLight)
            Spacer()
            Image(systemName: "chevron.right").foregroundStyle(NLColor.textSecondary)
        }.frame(minHeight: 44).contentShape(Rectangle())
    }
}

/// Índice horizontal por teste, sem interpolação entre contextos diferentes.
private struct PingTrace: View {
    let values: [Double?]
    let tint: Color
    let session: Bool
    var breakBefore: Set<Int> = []
    var onTap: ((Int) -> Void)? = nil

    var body: some View {
        Canvas { context, size in
            let valid = values.compactMap { $0 }
            guard let highest = valid.max(), let lowest = valid.min(), values.count > 1 else { return }
            let floor = session ? 0 : max(0, lowest - 5)
            let scale = max(10, highest - floor)
            let step = (size.width - 44) / CGFloat(values.count - 1)
            for level in [0.25, 0.55, 0.85] {
                let y = size.height * level
                var guide = Path()
                guide.move(to: CGPoint(x: 0, y: y))
                guide.addLine(to: CGPoint(x: size.width, y: y))
                context.stroke(guide, with: .color(NLColor.textSecondary.opacity(0.23)), style: StrokeStyle(lineWidth: 1, dash: [3, 4]))
            }
            var previous: CGPoint?
            let maxIndex = values.firstIndex(of: highest)
            let labelStride = max(1, Int(ceil(50 / max(1, step))))
            for (i, value) in values.enumerated() {
                guard let value else { previous = nil; continue }
                let pt = CGPoint(x: 22 + step * CGFloat(i), y: size.height - 6 - (size.height - 32) * (value - floor) / scale)
                if let previous, !breakBefore.contains(i) {
                    var line = Path()
                    line.move(to: previous)
                    line.addLine(to: pt)
                    context.stroke(line, with: .color(tint), style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
                    line.addLine(to: CGPoint(x: pt.x, y: size.height))
                    line.addLine(to: CGPoint(x: previous.x, y: size.height))
                    line.closeSubpath()
                    context.fill(line, with: .linearGradient(Gradient(colors: [tint.opacity(0.25), tint.opacity(0)]), startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
                }
                previous = pt
                if !session || i == maxIndex {
                    context.fill(Path(ellipseIn: CGRect(x: pt.x - 4, y: pt.y - 4, width: 8, height: 8)), with: .color(tint))
                }
                let last = values.count - 1
                if session ? i == maxIndex : (i == last || (i % labelStride == 0 && last - i >= labelStride)) {
                    let label = String(Int(value.rounded())) + (session ? " ms" : "")
                    context.draw(Text(label).font(NLTypography.captionStrong).foregroundColor(session ? tint : NLColor.textPrimary),
                                 at: CGPoint(x: pt.x, y: pt.y - 14))
                }
            }
        }
        .frame(height: 115)
        .contentShape(Rectangle())
        .overlay {
            if let onTap {
                GeometryReader { geo in
                    Color.clear.contentShape(Rectangle()).onTapGesture { location in
                        let fraction = min(1, max(0, (location.x - 22) / max(1, geo.size.width - 44)))
                        onTap(Int((fraction * CGFloat(max(0, values.count - 1))).rounded()))
                    }
                }
            }
        }
    }
}

struct StabilityEvolutionBlock: View {
    let summary: StabilitySummaryResponseDTO
    let isOverview: Bool
    let latestPeak: Double?
    let onSelect: (StabilityPointDTO) -> Void
    @State private var comparing = false
    @State private var pendingPoint: StabilityPointDTO?

    var body: some View {
        VStack(alignment: .leading, spacing: NLSpacing.space3) {
            if summary.canDrawCurve, let first = summary.points.first, let last = summary.points.last {
                Text([isOverview ? nil : last.gameTitle, AppLocalization.string("history.trend.label")]
                    .compactMap { $0 }.joined(separator: " · "))
                    .font(NLTypography.sectionHeader).foregroundStyle(NLColor.textSecondary)
                Text(AppLocalization.format("history.trend.count", summary.readyCount, summary.totalComparableCount))
                    .font(NLTypography.displayTitle).foregroundStyle(NLColor.textPrimary)
                    .accessibilityIdentifier("history-trend-count")
                Text(observation(first, last)).font(NLTypography.body).foregroundStyle(NLColor.textPrimary)
                if summary.points.count < summary.totalComparableCount {
                    Text(AppLocalization.format("history.trend.shown", summary.points.count))
                        .font(NLTypography.footnote).foregroundStyle(NLColor.textSecondary)
                }
                PingTrace(values: summary.points.map { $0.pingMs }, tint: NLColor.gamerPurpleLight, session: false,
                          breakBefore: Set(summary.points.indices.filter { !summary.points[$0].connectToPrevious })) { index in
                    guard summary.points.indices.contains(index) else { return }
                    onSelect(summary.points[index])
                }
                .accessibilityRepresentation {
                    ForEach(summary.points.indices, id: \.self) { index in
                        let point = summary.points[index]
                        Button("\(historyDate(point.date)), \(point.ping) ms") { onSelect(point) }
                    }
                }
                HStack {
                    Text(historyDate(first.date, time: false))
                    Spacer()
                    Text(historyDate(last.date, time: false))
                }.font(NLTypography.captionStrong).foregroundStyle(NLColor.textSecondary)
                Button { comparing = true } label: { HistoryLink(title: "history.compare") }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("history-compare")
            } else {
                let remaining = max(0, 3 - summary.totalComparableCount)
                HStack(spacing: NLSpacing.space2) {
                    ForEach(0..<3, id: \.self) { i in
                        Capsule().fill(i < summary.totalComparableCount ? NLColor.gamerPurpleLight : NLColor.borderStrong)
                            .frame(height: 5)
                    }
                }.accessibilityHidden(true)
                Text(remaining == 1 ? AppLocalization.string("history.trend.one_more")
                     : AppLocalization.format("history.trend.more", remaining))
                    .font(NLTypography.body).foregroundStyle(NLColor.textSecondary)
                    .accessibilityIdentifier("history-trend-progress")
            }
            if summary.inconclusiveCount > 0 && summary.canDrawCurve {
                Text(AppLocalization.format("history.trend.inconclusive", summary.inconclusiveCount))
                    .font(NLTypography.footnote).foregroundStyle(NLColor.textSecondary)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(NLSpacing.md)
        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md))
        .sheet(isPresented: $comparing, onDismiss: {
            if let point = pendingPoint { pendingPoint = nil; onSelect(point) }
        }) {
            comparison.presentationDetents([.medium, .large]).presentationDragIndicator(.visible)
        }
    }

    private func observation(_ first: StabilityPointDTO, _ last: StabilityPointDTO) -> String {
        var result = first.ping == last.ping ? AppLocalization.format("history.trend.equal", first.ping)
            : AppLocalization.format("history.trend.range", first.ping, last.ping)
        if last.verdict == "CAUTION", let latestPeak, latestPeak.isFinite, latestPeak.rounded() > Double(last.ping) {
            result += " " + AppLocalization.format("history.trend.peak", Int(latestPeak.rounded()))
        }
        return result
    }

    private var comparison: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: NLSpacing.md) {
                HStack {
                    Text("history.compare").font(NLTypography.heroGameTitle)
                    Spacer()
                    Button { comparing = false } label: {
                        Image(systemName: "xmark").frame(width: 44, height: 44)
                    }.accessibilityLabel(Text("common.close"))
                }
                if let newest = summary.points.last, let previous = summary.points.dropLast().last {
                    let delta = newest.ping - previous.ping
                    Text(delta == 0 ? AppLocalization.string("history.trend.unchanged") :
                            AppLocalization.format(delta < 0 ? "history.trend.lower" : "history.trend.higher", abs(delta)))
                        .font(NLTypography.bodyEmphasis)
                        .accessibilityIdentifier("history-compare-delta")
                }
                ForEach(summary.points.indices.reversed(), id: \.self) { index in
                    let point = summary.points[index]
                    Button {
                        pendingPoint = point
                        comparing = false
                    } label: {
                        HStack(spacing: NLSpacing.space2) {
                            VStack(alignment: .leading, spacing: NLSpacing.space1) {
                                Text(historyDate(point.date)).font(NLTypography.body)
                                let status = verdict(point.verdict == "READY" ? .ready : point.verdict == "CAUTION" ? .caution : .notReady)
                                Text(status.title).font(NLTypography.captionStrong).foregroundStyle(status.color)
                            }
                            Spacer()
                            Text("\(point.ping) ms").font(NLTypography.monospaceMetrics)
                            Image(systemName: "chevron.right").foregroundStyle(NLColor.textSecondary)
                        }.frame(minHeight: 48).contentShape(Rectangle())
                    }.buttonStyle(.plain)
                }
            }.padding(NLSpacing.lg)
        }
        .foregroundStyle(NLColor.textPrimary)
        .background(NLColor.deep.ignoresSafeArea())
    }
}

func localizedNetworkLabel(_ network: String) -> String {
    switch network.uppercased() {
    case "WIFI": return AppLocalization.string("history.filter.wifi", comment: "")
    case "CELLULAR": return AppLocalization.string("history.filter.cellular", comment: "")
    case "ETHERNET": return "Ethernet"
    default: return AppLocalization.string("history.network.other", comment: "")
    }
}
