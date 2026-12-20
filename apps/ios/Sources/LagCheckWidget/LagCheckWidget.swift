import WidgetKit
import SwiftUI
import UIKit
import NolaggyDomain
import NolaggyDesign
import NolaggyInfrastructure

private enum WidgetLocalization {
    private static let selectedLanguageKey = "app_selected_language"

    static var languageID: String {
        UserDefaults(suiteName: SharedAppGroupStore.appGroupIdentifier)?
            .string(forKey: selectedLanguageKey) ?? "system"
    }

    static var locale: Locale {
        switch languageID {
        case "pt-BR": return Locale(identifier: "pt-BR")
        case "es": return Locale(identifier: "es")
        case "en": return Locale(identifier: "en")
        default: return .autoupdatingCurrent
        }
    }

    static var languageCode: String {
        switch languageID {
        case "pt-BR": return "pt"
        case "es": return "es"
        case "en": return "en"
        default:
            let code = Locale.autoupdatingCurrent.language.languageCode?.identifier ?? "en"
            return (code == "pt" || code == "es") ? code : "en"
        }
    }

    private static var bundle: Bundle {
        guard languageID != "system",
              let path = Bundle.main.path(forResource: languageID, ofType: "lproj"),
              let bundle = Bundle(path: path) else {
            return .main
        }
        return bundle
    }

    static func string(_ key: String) -> String {
        bundle.localizedString(forKey: key, value: key, table: nil)
    }

    static func format(_ key: String, _ arguments: CVarArg...) -> String {
        String(format: string(key), locale: locale, arguments: arguments)
    }
}

private extension GameReadinessVerdict {
    var widgetHeadline: String {
        switch self {
        case .ready: return WidgetLocalization.string("widget.verdict.ready")
        case .caution: return WidgetLocalization.string("widget.verdict.caution")
        case .notReady: return WidgetLocalization.string("widget.verdict.not_ready")
        case .inconclusive: return WidgetLocalization.string("widget.verdict.inconclusive")
        }
    }

    var widgetInlineHeadline: String {
        switch self {
        case .ready: return WidgetLocalization.string("widget.verdict.inline.ready")
        case .caution: return WidgetLocalization.string("widget.verdict.inline.caution")
        case .notReady: return WidgetLocalization.string("widget.verdict.inline.not_ready")
        case .inconclusive: return WidgetLocalization.string("widget.verdict.inline.inconclusive")
        }
    }

    var widgetSummary: String {
        switch self {
        case .ready: return WidgetLocalization.string("widget.summary.ready")
        case .caution: return WidgetLocalization.string("widget.summary.caution")
        case .notReady: return WidgetLocalization.string("widget.summary.not_ready")
        case .inconclusive: return ""
        }
    }

    var inlineSymbolName: String {
        switch self {
        case .ready: return "checkmark.circle.fill"
        case .caution: return "exclamationmark.triangle.fill"
        case .notReady: return "xmark.octagon.fill"
        case .inconclusive: return "minus.circle"
        }
    }
}

/// Linha do tempo dos Widgets Lagcheck.
/// Segue a diretriz "Zero Mock / Nunca uma Nota Inventada" (Decisão 75 / 189).
struct LagCheckTimelineProvider: TimelineProvider {
    func placeholder(in context: Context) -> LagCheckWidgetEntry {
        LagCheckWidgetEntry(date: Date(), snapshot: nil, artworkData: nil)
    }

    func getSnapshot(in context: Context, completion: @escaping (LagCheckWidgetEntry) -> Void) {
        let store = SharedAppGroupStore.shared
        let snapshot = store.loadLatestSnapshot()
        let entry = LagCheckWidgetEntry(model: WidgetTimelineEntryModel(
            date: Date(),
            snapshot: snapshot,
            artworkData: store.loadLatestArtwork()
        ))
        completion(entry)
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<LagCheckWidgetEntry>) -> Void) {
        let store = SharedAppGroupStore.shared
        let snapshot = store.loadLatestSnapshot()
        let artworkData = store.loadLatestArtwork()
        let entries = WidgetTimelineEntryModel
            .timelineEntries(snapshot: snapshot, artworkData: artworkData, now: Date())
            .map(LagCheckWidgetEntry.init(model:))
        completion(Timeline(entries: entries, policy: .never))
    }
}

struct LagCheckWidgetEntry: TimelineEntry {
    let model: WidgetTimelineEntryModel

    init(model: WidgetTimelineEntryModel) {
        self.model = model
    }

    init(date: Date, snapshot: WidgetTelemetrySnapshot?, artworkData: Data?, isExplicitlyExpired: Bool = false) {
        self.model = WidgetTimelineEntryModel(
            date: date,
            snapshot: snapshot,
            artworkData: artworkData,
            isExplicitlyExpired: isExplicitlyExpired
        )
    }

    var date: Date { model.date }
    var snapshot: WidgetTelemetrySnapshot? { model.snapshot }
    var artworkData: Data? { model.artworkData }
    var isValidAndFresh: Bool { model.isValidAndFresh }
    var isExpired: Bool { model.isExpired }
    var clampedCapturedAt: Date? { model.clampedCapturedAt }
    var destinationURL: URL? { model.destinationURL }
}

private struct LockScreenVerdictGlyph: View {
    let verdict: GameReadinessVerdict
    let size: CGFloat

    var body: some View {
        switch verdict {
        case .ready:
            ZStack {
                Circle()
                    .fill(.primary.opacity(0.20))
                    .frame(width: size + 6, height: size + 6)
                Circle()
                    .strokeBorder(.primary.opacity(0.55), lineWidth: 1.4)
                    .frame(width: size + 3, height: size + 3)
                Circle()
                    .fill(.primary)
                    .frame(width: size - 1, height: size - 1)
            }
        case .caution:
            ZStack {
                RoundedRectangle(cornerRadius: 3.5, style: .continuous)
                    .fill(.primary.opacity(0.18))
                    .frame(width: size + 5, height: size + 5)
                RoundedRectangle(cornerRadius: 3.5, style: .continuous)
                    .strokeBorder(.primary, lineWidth: 1.4)
                    .frame(width: size + 5, height: size + 5)
                Image(systemName: "exclamationmark")
                    .font(.system(size: size * 0.62, weight: .black))
            }
        case .notReady:
            ZStack {
                RoundedRectangle(cornerRadius: 3.5, style: .continuous)
                    .fill(.primary.opacity(0.20))
                    .frame(width: size + 5, height: size + 5)
                RoundedRectangle(cornerRadius: 3.5, style: .continuous)
                    .strokeBorder(.primary, lineWidth: 1.4)
                    .frame(width: size + 5, height: size + 5)
                Image(systemName: "xmark")
                    .font(.system(size: size * 0.58, weight: .black))
            }
        case .inconclusive:
            Circle()
                .strokeBorder(.primary, style: StrokeStyle(lineWidth: 1.4, dash: [3, 2]))
                .frame(width: size + 3, height: size + 3)
        }
    }
}

struct LagCheckWidgetEntryView: View {
    @Environment(\.widgetFamily) private var family
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    var entry: LagCheckWidgetEntry

    private var isA11yLarge: Bool {
        dynamicTypeSize >= .accessibility1
    }

    private var langCode: String {
        WidgetLocalization.languageCode
    }

    var body: some View {
        Group {
            if entry.isValidAndFresh, let snapshot = entry.snapshot {
                let artwork = entry.artworkData.flatMap(UIImage.init(data:))
                validSnapshotView(snapshot: snapshot, artwork: artwork)
            } else {
                neutralEmptyView
            }
        }
        .environment(\.locale, WidgetLocalization.locale)
        .widgetURL(entry.destinationURL)
        .containerBackground(NLColor.deep, for: .widget)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(entryAccessibilityLabel)
    }

    // MARK: - Helpers de apresentação

    private func displayTitle(for snapshot: WidgetTelemetrySnapshot) -> String {
        WidgetPresentationFormatter.displayGameTitle(
            gameID: snapshot.gameID,
            gameName: snapshot.gameName,
            languageCode: langCode
        ).uppercased(with: WidgetLocalization.locale)
    }

    private func clockTimeString(for snapshot: WidgetTelemetrySnapshot) -> String {
        let targetDate = entry.clampedCapturedAt ?? snapshot.capturedAt
        return WidgetPresentationFormatter.formattedClockTime(targetDate, locale: WidgetLocalization.locale)
    }

    private func metaPrefixOnly(for snapshot: WidgetTelemetrySnapshot, long: Bool) -> String {
        if long {
            let platformLabel = WidgetPresentationFormatter.estimatedPlatformLongLabel(
                for: snapshot.platform,
                languageCode: langCode
            )
            if snapshot.platform == nil || snapshot.platform == .iphone {
                return "\(snapshot.regionLabel) · \(platformLabel)"
            }
            return "\(platformLabel) · \(snapshot.regionLabel)"
        }
        return WidgetPresentationFormatter.estimatedPlatformShortLabel(
            for: snapshot.platform,
            languageCode: langCode
        ) ?? snapshot.regionLabel
    }

    @ViewBuilder
    private func metaLineView(
        for snapshot: WidgetTelemetrySnapshot,
        long: Bool,
        suffix: String = "",
        overCover: Bool = false
    ) -> some View {
        HStack(spacing: 3) {
            Text(verbatim: metaPrefixOnly(for: snapshot, long: long))
                .lineLimit(1)
                .truncationMode(.tail)
                .layoutPriority(0)
            Text(verbatim: "·")
                .layoutPriority(2)
            Text(verbatim: clockTimeString(for: snapshot))
                .lineLimit(1)
                .layoutPriority(2)
            if !suffix.isEmpty {
                Text(verbatim: suffix)
                    .lineLimit(1)
                    .layoutPriority(2)
            }
        }
        .font(NLTypography.widgetTelemetry(size: 10, relativeTo: .caption2))
        .foregroundStyle(overCover ? NLColor.textPrimary.opacity(0.78) : NLColor.textSecondary)
    }

    private func colorForVerdict(_ verdict: GameReadinessVerdict) -> Color {
        switch verdict {
        case .ready: return NLColor.semanticReady
        case .caution: return NLColor.semanticCaution
        case .notReady: return NLColor.coralSolar
        case .inconclusive: return NLColor.textSecondary
        }
    }

    @ViewBuilder
    private func fullBleedBackdrop(artwork: UIImage?, markWidth: CGFloat) -> some View {
        if let artwork {
            Color.clear
                .overlay(alignment: .top) {
                    Image(uiImage: artwork)
                        .resizable()
                        .scaledToFill()
                }
                .overlay {
                    LinearGradient(
                        stops: [
                            .init(color: NLColor.deep.opacity(0.56), location: 0.0),
                            .init(color: NLColor.deep.opacity(0.76), location: 0.48),
                            .init(color: NLColor.deep, location: 0.88)
                        ],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                }
                .clipped()
        } else {
            LinearGradient(
                colors: [NLColor.surface, NLColor.deep],
                startPoint: .top,
                endPoint: .bottom
            )
            .overlay(alignment: .topTrailing) {
                Image("LagCheckMarkColor")
                    .resizable()
                    .aspectRatio(520.0 / 360.0, contentMode: .fit)
                    .frame(width: markWidth)
                    .opacity(0.15)
                    .padding(.top, 12)
                    .padding(.trailing, 12)
            }
        }
    }

    @ViewBuilder
    private func thumbnailCard(
        artwork: UIImage?,
        width: CGFloat,
        height: CGFloat,
        markWidth: CGFloat
    ) -> some View {
        if let artwork {
            Color.clear
                .frame(width: width, height: height)
                .overlay(alignment: .top) {
                    Image(uiImage: artwork)
                        .resizable()
                        .scaledToFill()
                }
                .overlay {
                    LinearGradient(
                        colors: [.clear, NLColor.deep.opacity(0.62)],
                        startPoint: .center,
                        endPoint: .bottom
                    )
                }
                .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))
        } else {
            RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
                .fill(NLColor.surface)
                .frame(width: width, height: height)
                .overlay {
                    Image("LagCheckMarkColor")
                        .resizable()
                        .aspectRatio(520.0 / 360.0, contentMode: .fit)
                        .frame(width: markWidth)
                }
        }
    }

    // MARK: - Estado Válido e Real

    @ViewBuilder
    private func validSnapshotView(snapshot: WidgetTelemetrySnapshot, artwork: UIImage?) -> some View {
        let title = displayTitle(for: snapshot)
        let pingInt = Int(snapshot.rttMedianMs.rounded())
        let jitterString = WidgetPresentationFormatter.formattedJitter(snapshot.jitterMs)
        let lossString = WidgetPresentationFormatter.formattedPacketLoss(snapshot.packetLossPercentage)

        switch family {
        case .accessoryCircular:
            VStack(spacing: 1.5) {
                LockScreenVerdictGlyph(verdict: snapshot.verdict, size: 7)
                    .widgetAccentable()
                Text(verbatim: "\(pingInt)")
                    .font(NLTypography.widgetTelemetry(size: 15, relativeTo: .headline))
                    .minimumScaleFactor(0.75)
                    .lineLimit(1)
                Text(WidgetLocalization.string("widget.unit.ms"))
                    .font(NLTypography.widgetTelemetry(size: 8, relativeTo: .caption2))
                    .opacity(0.75)
            }
            .padding(4)

        case .accessoryRectangular:
            HStack(spacing: 8) {
                if let artwork {
                    Color.clear
                        .frame(width: 28, height: 40)
                        .overlay(alignment: .top) {
                            Image(uiImage: artwork)
                                .resizable()
                                .scaledToFill()
                                .saturation(0)
                                .contrast(1.2)
                        }
                        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                } else {
                    Image("LagCheckMarkTemplate")
                        .resizable()
                        .aspectRatio(520.0 / 360.0, contentMode: .fit)
                        .frame(width: 22)
                        .opacity(0.85)
                }
                VStack(alignment: .leading, spacing: 1.5) {
                    HStack(spacing: 4) {
                        LockScreenVerdictGlyph(verdict: snapshot.verdict, size: 7)
                            .widgetAccentable()
                        Text(verbatim: title)
                            .font(NLTypography.widgetDisplay(size: 11, extraBold: true, relativeTo: .caption))
                            .lineLimit(1)
                    }
                    Text(verbatim: "\(pingInt) ms · \(clockTimeString(for: snapshot))")
                        .font(NLTypography.widgetTelemetry(size: 10, relativeTo: .caption2))
                        .opacity(0.75)
                        .lineLimit(1)
                    Text(snapshot.verdict.widgetHeadline)
                        .font(NLTypography.widgetDisplay(size: 10, extraBold: false, relativeTo: .caption2))
                        .lineLimit(2)
                        .fixedSize(horizontal: false, vertical: true)
                        .minimumScaleFactor(0.85)
                }
                Spacer(minLength: 0)
            }

        case .accessoryInline:
            Label {
                Text(verbatim: WidgetLocalization.format(
                    "widget.inline.result",
                    title,
                    pingInt,
                    snapshot.verdict.widgetInlineHeadline
                ))
            } icon: {
                Image(systemName: snapshot.verdict.inlineSymbolName)
            }

        case .systemSmall:
            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .top, spacing: 6) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: title)
                            .font(NLTypography.widgetDisplay(size: 13, extraBold: true, relativeTo: .subheadline))
                            .foregroundStyle(NLColor.textPrimary)
                            .lineLimit(1)
                        if !isA11yLarge {
                            metaLineView(for: snapshot, long: false, overCover: artwork != nil)
                        }
                    }
                    Spacer(minLength: 4)
                    VerdictIndicatorBadge(verdict: snapshot.verdict, size: 11)
                }

                Spacer(minLength: 4)

                VStack(alignment: .leading, spacing: 4) {
                    HStack(alignment: .center, spacing: 6) {
                        HStack(alignment: .firstTextBaseline, spacing: 2) {
                            Text(verbatim: "\(pingInt)")
                                .font(NLTypography.widgetTelemetry(size: 28, relativeTo: .title))
                                .foregroundStyle(NLColor.textPrimary)
                                .lineLimit(1)
                                .minimumScaleFactor(0.7)
                            Text(WidgetLocalization.string("widget.unit.ms"))
                                .font(NLTypography.widgetTelemetry(size: 11, relativeTo: .caption2))
                                .foregroundStyle(NLColor.textSecondary)
                        }
                        Spacer(minLength: 2)
                        if isA11yLarge {
                            Text(verbatim: "↻")
                                .font(NLTypography.widgetBody(size: 11, semiBold: true, relativeTo: .caption2))
                                .foregroundStyle(NLColor.textPrimary)
                                .frame(width: 24, height: 24)
                                .background(NLColor.panel, in: Circle())
                        } else {
                            HStack(spacing: 3) {
                                Text(verbatim: "↻")
                                Text(WidgetLocalization.string("widget.cta.test_pill"))
                            }
                            .font(NLTypography.widgetBody(size: 10.5, semiBold: true, relativeTo: .caption2))
                            .foregroundStyle(NLColor.textPrimary)
                            .padding(.horizontal, 8)
                            .frame(height: 26)
                            .background(NLColor.panel, in: Capsule())
                        }
                    }

                    Text(snapshot.verdict.widgetHeadline)
                        .font(NLTypography.widgetDisplay(size: 11, extraBold: true, relativeTo: .caption))
                        .tracking(-0.2)
                        .foregroundStyle(colorForVerdict(snapshot.verdict))
                        .lineLimit(2)
                        .fixedSize(horizontal: false, vertical: true)
                        .minimumScaleFactor(0.85)
                }
            }
            .padding(12)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .background {
                fullBleedBackdrop(artwork: artwork, markWidth: 42)
            }

        case .systemMedium:
            HStack(spacing: 12) {
                if !isA11yLarge {
                    thumbnailCard(
                        artwork: artwork,
                        width: 90,
                        height: 122,
                        markWidth: 38
                    )
                }
                VStack(alignment: .leading, spacing: 0) {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(alignment: .top, spacing: 6) {
                            Text(verbatim: title)
                                .font(NLTypography.widgetDisplay(size: 15, extraBold: true, relativeTo: .headline))
                                .foregroundStyle(NLColor.textPrimary)
                                .lineLimit(1)
                            Spacer(minLength: 4)
                            VerdictIndicatorBadge(verdict: snapshot.verdict, size: 12)
                        }
                        metaLineView(for: snapshot, long: true, suffix: "· ↻")
                    }

                    Spacer(minLength: 4)

                    Text(snapshot.verdict.widgetHeadline)
                        .font(NLTypography.widgetDisplay(size: 13, extraBold: true, relativeTo: .subheadline))
                        .tracking(-0.25)
                        .foregroundStyle(colorForVerdict(snapshot.verdict))
                        .lineLimit(2)
                        .fixedSize(horizontal: false, vertical: true)
                        .minimumScaleFactor(0.85)

                    Spacer(minLength: 4)

                    HStack(alignment: .bottom, spacing: 8) {
                        HStack(alignment: .firstTextBaseline, spacing: 3) {
                            Text(verbatim: "\(pingInt)")
                                .font(NLTypography.widgetTelemetry(size: 26, relativeTo: .title2))
                                .foregroundStyle(NLColor.textPrimary)
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)
                            Text(WidgetLocalization.string("widget.unit.ms"))
                                .font(NLTypography.widgetTelemetry(size: 11, relativeTo: .caption2))
                                .foregroundStyle(NLColor.textSecondary)
                        }

                        HStack(spacing: 8) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(WidgetLocalization.string("widget.label.jitter"))
                                    .font(NLTypography.widgetTelemetry(size: 8.5, relativeTo: .caption2))
                                    .foregroundStyle(NLColor.textSecondary)
                                Text(verbatim: jitterString)
                                    .font(NLTypography.widgetTelemetry(size: 12, relativeTo: .caption))
                                    .foregroundStyle(NLColor.textPrimary)
                                    .lineLimit(1)
                            }
                            Spacer(minLength: 4)
                            VStack(alignment: .trailing, spacing: 2) {
                                Text(WidgetLocalization.string("widget.label.loss"))
                                    .font(NLTypography.widgetTelemetry(size: 8.5, relativeTo: .caption2))
                                    .foregroundStyle(NLColor.textSecondary)
                                Text(verbatim: lossString)
                                    .font(NLTypography.widgetTelemetry(size: 12, relativeTo: .caption))
                                    .foregroundStyle(NLColor.textPrimary)
                                    .lineLimit(1)
                            }
                        }
                        .padding(.horizontal, 10)
                        .padding(.vertical, 6)
                        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))
                    }
                }
                .padding(.vertical, 2)
            }
            .padding(14)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(NLColor.deep)

        case .systemLarge:
            VStack(spacing: 0) {
                // Zona 1: Hero full-bleed
                HStack(alignment: .bottom, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: title)
                            .font(NLTypography.widgetDisplay(size: 19, extraBold: true, relativeTo: .title3))
                            .foregroundStyle(NLColor.textPrimary)
                            .lineLimit(1)
                        metaLineView(for: snapshot, long: true)
                            .font(NLTypography.widgetTelemetry(size: 11, relativeTo: .caption2))
                    }
                    Spacer(minLength: 6)
                    VerdictIndicatorBadge(verdict: snapshot.verdict, size: 15)
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 10)
                .frame(maxWidth: .infinity, alignment: .bottomLeading)
                .frame(height: isA11yLarge ? 96 : 152, alignment: .bottomLeading)
                .background {
                    if let artwork {
                        Color.clear
                            .overlay(alignment: .top) {
                                Image(uiImage: artwork)
                                    .resizable()
                                    .scaledToFill()
                            }
                            .overlay {
                                LinearGradient(
                                    stops: [
                                        .init(color: NLColor.deep.opacity(0.22), location: 0.0),
                                        .init(color: NLColor.deep.opacity(0.72), location: 0.55),
                                        .init(color: NLColor.deep, location: 1.0)
                                    ],
                                    startPoint: .top,
                                    endPoint: .bottom
                                )
                            }
                            .clipped()
                    } else {
                        LinearGradient(
                            colors: [NLColor.surface, NLColor.deep],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .overlay(alignment: .topTrailing) {
                            Image("LagCheckMarkColor")
                                .resizable()
                                .aspectRatio(520.0 / 360.0, contentMode: .fit)
                                .frame(width: 56)
                                .opacity(0.15)
                                .padding(.top, 12)
                                .padding(.trailing, 16)
                        }
                    }
                }

                // Zona 2: Veredito + 3 células de métrica
                VStack(alignment: .leading, spacing: 10) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(snapshot.verdict.widgetHeadline)
                            .font(NLTypography.widgetDisplay(size: 18, extraBold: true, relativeTo: .title3))
                            .tracking(-0.3)
                            .foregroundStyle(colorForVerdict(snapshot.verdict))
                            .lineLimit(2)
                            .fixedSize(horizontal: false, vertical: true)
                            .minimumScaleFactor(0.85)
                        if !isA11yLarge {
                            Text(snapshot.verdict.widgetSummary)
                                .font(NLTypography.widgetBody(size: 12, semiBold: false, relativeTo: .caption))
                                .foregroundStyle(NLColor.textSecondary)
                                .lineLimit(2)
                        }
                    }

                    HStack(spacing: 8) {
                        metricCell(
                            label: WidgetLocalization.string("widget.label.ping_p50"),
                            value: "\(pingInt)",
                            unit: WidgetLocalization.string("widget.unit.ms")
                        )
                        metricCell(
                            label: WidgetLocalization.string("widget.label.jitter"),
                            value: jitterString,
                            unit: nil
                        )
                        metricCell(
                            label: WidgetLocalization.string("widget.label.loss"),
                            value: lossString,
                            unit: nil
                        )
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
                .padding(.horizontal, 16)

                // Zona 3: Faixa CTA discreta
                HStack {
                    HStack(spacing: 6) {
                        Text(verbatim: "↻")
                            .foregroundStyle(NLColor.textSecondary)
                        Text(WidgetLocalization.string("widget.cta.tap_to_retest"))
                            .foregroundStyle(NLColor.textPrimary)
                            .lineLimit(1)
                    }
                    Spacer()
                    Text(verbatim: "›")
                        .foregroundStyle(NLColor.textTertiary)
                }
                .font(NLTypography.widgetBody(size: 12, semiBold: true, relativeTo: .caption))
                .padding(.horizontal, 14)
                .frame(height: 40)
                .background(NLColor.panel, in: RoundedRectangle(cornerRadius: NLRadius.lg, style: .continuous))
                .padding(.horizontal, 16)
                .padding(.bottom, 14)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(NLColor.deep)

        default:
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: title)
                    .font(NLTypography.widgetDisplay(size: 14, extraBold: true, relativeTo: .headline))
                    .foregroundStyle(NLColor.textPrimary)
                Text(verbatim: "\(pingInt) ms")
                    .font(NLTypography.widgetTelemetry(size: 24, relativeTo: .title2))
                    .foregroundStyle(NLColor.textPrimary)
            }
            .padding()
        }
    }

    @ViewBuilder
    private func metricCell(label: String, value: String, unit: String?) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .font(NLTypography.widgetTelemetry(size: 9.5, relativeTo: .caption2))
                .foregroundStyle(NLColor.textSecondary)
                .lineLimit(1)
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                Text(verbatim: value)
                    .font(NLTypography.widgetTelemetry(size: 18, relativeTo: .headline))
                    .foregroundStyle(NLColor.textPrimary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                if let unit {
                    Text(unit)
                        .font(NLTypography.widgetTelemetry(size: 11, relativeTo: .caption2))
                        .foregroundStyle(NLColor.textSecondary)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))
    }

    // MARK: - Estado Neutro / Expirado ("Nunca uma Nota Inventada")

    @ViewBuilder
    private var neutralEmptyView: some View {
        let titleKey = entry.isExpired ? "widget.expired.title" : "widget.empty.title"
        let shortSubKey = entry.isExpired ? "widget.expired.subtitle_short" : "widget.empty.subtitle_short"
        let longSubKey = entry.isExpired ? "widget.expired.subtitle_long" : "widget.empty.subtitle_long"
        let inlineKey = entry.isExpired ? "widget.expired.inline" : "widget.empty.inline"

        switch family {
        case .accessoryCircular:
            VStack(spacing: 3) {
                Image("LagCheckMarkTemplate")
                    .resizable()
                    .aspectRatio(520.0 / 360.0, contentMode: .fit)
                    .frame(width: 20)
                Text(WidgetLocalization.string("widget.empty.check"))
                    .font(NLTypography.widgetDisplay(size: 8.5, extraBold: false, relativeTo: .caption2))
                    .lineLimit(1)
            }

        case .accessoryRectangular:
            HStack(spacing: 8) {
                Image("LagCheckMarkTemplate")
                    .resizable()
                    .aspectRatio(520.0 / 360.0, contentMode: .fit)
                    .frame(width: 24)
                    .opacity(0.9)
                VStack(alignment: .leading, spacing: 1.5) {
                    Text(verbatim: "LAGCHECK")
                        .font(NLTypography.widgetTelemetry(size: 9, relativeTo: .caption2))
                        .opacity(0.75)
                    Text(WidgetLocalization.string(titleKey))
                        .font(NLTypography.widgetDisplay(size: 11, extraBold: true, relativeTo: .caption))
                        .lineLimit(1)
                    Text(WidgetLocalization.string(shortSubKey))
                        .font(NLTypography.widgetBody(size: 9.5, semiBold: false, relativeTo: .caption2))
                        .opacity(0.75)
                        .lineLimit(1)
                }
                Spacer(minLength: 0)
            }

        case .accessoryInline:
            Label {
                Text(WidgetLocalization.string(inlineKey))
            } icon: {
                Image("LagCheckMarkTemplate")
            }

        case .systemSmall:
            VStack(alignment: .leading, spacing: 0) {
                Text(verbatim: "LAGCHECK")
                    .font(NLTypography.widgetTelemetry(size: 10, relativeTo: .caption2))
                    .tracking(0.8)
                    .foregroundStyle(NLColor.textSecondary)

                Spacer(minLength: 4)

                HStack {
                    Spacer()
                    Image("LagCheckMarkColor")
                        .resizable()
                        .aspectRatio(520.0 / 360.0, contentMode: .fit)
                        .frame(width: 40)
                    Spacer()
                }

                Spacer(minLength: 4)

                VStack(alignment: .leading, spacing: 2) {
                    Text(WidgetLocalization.string(titleKey))
                        .font(NLTypography.widgetDisplay(size: 12, extraBold: true, relativeTo: .caption))
                        .foregroundStyle(NLColor.textPrimary)
                        .lineLimit(2)
                    Text(WidgetLocalization.string(shortSubKey))
                        .font(NLTypography.widgetBody(size: 10, semiBold: false, relativeTo: .caption2))
                        .foregroundStyle(NLColor.textSecondary)
                        .lineLimit(1)
                }
            }
            .padding(12)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .background {
                LinearGradient(
                    colors: [NLColor.surface, NLColor.deep],
                    startPoint: .top,
                    endPoint: .bottom
                )
            }

        case .systemMedium:
            HStack(spacing: 12) {
                if !isA11yLarge {
                    RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
                        .fill(NLColor.surface)
                        .frame(width: 90, height: 122)
                        .overlay {
                            Image("LagCheckMarkColor")
                                .resizable()
                                .aspectRatio(520.0 / 360.0, contentMode: .fit)
                                .frame(width: 38)
                        }
                }
                VStack(alignment: .leading, spacing: 0) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: "LAGCHECK")
                            .font(NLTypography.widgetTelemetry(size: 10, relativeTo: .caption2))
                            .tracking(0.8)
                            .foregroundStyle(NLColor.textSecondary)
                        Text(WidgetLocalization.string(titleKey))
                            .font(NLTypography.widgetDisplay(size: 16, extraBold: true, relativeTo: .headline))
                            .foregroundStyle(NLColor.textPrimary)
                            .lineLimit(1)
                        Text(WidgetLocalization.string(longSubKey))
                            .font(NLTypography.widgetBody(size: 11, semiBold: false, relativeTo: .caption))
                            .foregroundStyle(NLColor.textSecondary)
                            .lineLimit(2)
                    }
                    Spacer(minLength: 6)
                    HStack {
                        Text(WidgetLocalization.string("widget.cta.run_test"))
                            .foregroundStyle(NLColor.textPrimary)
                        Spacer()
                        Text(verbatim: "›")
                            .foregroundStyle(NLColor.textTertiary)
                    }
                    .font(NLTypography.widgetBody(size: 11, semiBold: true, relativeTo: .caption))
                    .padding(.horizontal, 12)
                    .frame(height: 32)
                    .background(NLColor.panel, in: RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))
                }
                .padding(.vertical, 2)
            }
            .padding(14)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(NLColor.deep)

        case .systemLarge:
            VStack(spacing: 0) {
                VStack(spacing: 8) {
                    Image("LagCheckMarkColor")
                        .resizable()
                        .aspectRatio(520.0 / 360.0, contentMode: .fit)
                        .frame(width: 56)
                    Text(verbatim: "LAGCHECK")
                        .font(NLTypography.widgetTelemetry(size: 10, relativeTo: .caption2))
                        .tracking(0.8)
                        .foregroundStyle(NLColor.textSecondary)
                        .padding(.top, 4)
                    Text(WidgetLocalization.string(titleKey))
                        .font(NLTypography.widgetDisplay(size: 20, extraBold: true, relativeTo: .title3))
                        .foregroundStyle(NLColor.textPrimary)
                        .multilineTextAlignment(.center)
                    Text(WidgetLocalization.string(longSubKey))
                        .font(NLTypography.widgetBody(size: 13, semiBold: false, relativeTo: .callout))
                        .foregroundStyle(NLColor.textSecondary)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: 240)
                }
                .padding(.horizontal, 20)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background {
                    LinearGradient(
                        colors: [NLColor.surface, NLColor.deep],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                }

                HStack {
                    Text(WidgetLocalization.string("widget.cta.run_test_now"))
                        .foregroundStyle(NLColor.textPrimary)
                    Spacer()
                    Text(verbatim: "›")
                        .foregroundStyle(NLColor.textTertiary)
                }
                .font(NLTypography.widgetBody(size: 13, semiBold: true, relativeTo: .subheadline))
                .padding(.horizontal, 14)
                .frame(height: 44)
                .background(NLColor.panel, in: RoundedRectangle(cornerRadius: NLRadius.lg, style: .continuous))
                .padding(14)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(NLColor.deep)

        default:
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: "LAGCHECK")
                    .font(NLTypography.widgetTelemetry(size: 10, relativeTo: .caption2))
                    .foregroundStyle(NLColor.textSecondary)
                Text(WidgetLocalization.string(titleKey))
                    .font(NLTypography.widgetDisplay(size: 16, extraBold: true, relativeTo: .headline))
                    .foregroundStyle(NLColor.textPrimary)
            }
            .padding()
        }
    }

    // MARK: - Acessibilidade combinada (VoiceOver)

    private var entryAccessibilityLabel: String {
        guard entry.isValidAndFresh, let snapshot = entry.snapshot else {
            return WidgetLocalization.string(entry.isExpired ? "widget.a11y.expired" : "widget.a11y.empty")
        }
        let title = WidgetPresentationFormatter.displayGameTitle(
            gameID: snapshot.gameID,
            gameName: snapshot.gameName,
            languageCode: langCode
        )
        let platformEstimate: String
        if let platform = snapshot.platform, platform != .iphone {
            let platformName = WidgetPresentationFormatter.estimatedPlatformLongLabel(
                for: platform,
                languageCode: langCode
            )
            platformEstimate = WidgetLocalization.format("widget.a11y.estimated_for", platformName)
        } else {
            platformEstimate = ""
        }
        let jitterReadable = snapshot.jitterMs.flatMap { val -> String? in
            guard val.isFinite, val >= 0 else { return nil }
            return "\(Int(val.rounded())) ms"
        } ?? WidgetLocalization.string("widget.a11y.unavailable")
        let lossReadable = snapshot.packetLossPercentage.isFinite && snapshot.packetLossPercentage >= 0
            ? WidgetPresentationFormatter.formattedPacketLoss(snapshot.packetLossPercentage)
            : WidgetLocalization.string("widget.a11y.unavailable")
        let timeReadable = clockTimeString(for: snapshot)
        return WidgetLocalization.format(
            "widget.a11y.result_full",
            title,
            platformEstimate,
            snapshot.regionLabel,
            snapshot.verdict.widgetHeadline,
            Int(snapshot.rttMedianMs.rounded()),
            jitterReadable,
            lossReadable,
            timeReadable
        )
    }
}

@main
struct LagCheckWidget: Widget {
    let kind: String = "LagCheckWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: LagCheckTimelineProvider()) { entry in
            LagCheckWidgetEntryView(entry: entry)
        }
        .configurationDisplayName(WidgetLocalization.string("widget.configuration.name"))
        .description(WidgetLocalization.string("widget.configuration.description"))
        .contentMarginsDisabled()
        .supportedFamilies([
            .accessoryCircular,
            .accessoryRectangular,
            .accessoryInline,
            .systemSmall,
            .systemMedium,
            .systemLarge
        ])
    }
}
