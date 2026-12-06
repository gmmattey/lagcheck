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
}


/// Linha do tempo dos Widgets LagCheck.
/// Segue a diretriz "Zero Mock / Nunca uma Nota Inventada" (Decisão 75).
/// Lê dados reais via App Group; se não houver dados válidos e frescos (< 4h), apresenta estado semântico neutro.
struct LagCheckTimelineProvider: TimelineProvider {
    func placeholder(in context: Context) -> LagCheckWidgetEntry {
        LagCheckWidgetEntry(date: Date(), snapshot: nil, artworkData: nil)
    }

    func getSnapshot(in context: Context, completion: @escaping (LagCheckWidgetEntry) -> Void) {
        let store = SharedAppGroupStore.shared
        let snapshot = store.loadLatestSnapshot()
        let entry = LagCheckWidgetEntry(date: Date(), snapshot: snapshot, artworkData: store.loadLatestArtwork())
        completion(entry)
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<LagCheckWidgetEntry>) -> Void) {
        let store = SharedAppGroupStore.shared
        let snapshot = store.loadLatestSnapshot()
        let entry = LagCheckWidgetEntry(date: Date(), snapshot: snapshot, artworkData: store.loadLatestArtwork())

        // Atualiza a cada 30 minutos ou sob demanda via reloadTimelines
        let nextUpdate = Calendar.current.date(byAdding: .minute, value: 30, to: Date()) ?? Date()
        let timeline = Timeline(entries: [entry], policy: .after(nextUpdate))
        completion(timeline)
    }
}

/// Entrada de dados da timeline contendo snapshot real opcional.
struct LagCheckWidgetEntry: TimelineEntry {
    let date: Date
    let snapshot: WidgetTelemetrySnapshot?
    let artworkData: Data?

    var isValidAndFresh: Bool {
        guard let snapshot = snapshot, let artworkData, UIImage(data: artworkData) != nil else { return false }
        return snapshot.isFresh(referenceDate: date)
    }
}

/// Visualização principal do widget adaptável aos tamanhos de Lock Screen e Home.
struct LagCheckWidgetEntryView: View {
    @Environment(\.widgetFamily) var family
    var entry: LagCheckWidgetEntry

    var body: some View {
        Group {
            if entry.isValidAndFresh, let snapshot = entry.snapshot, let artworkData = entry.artworkData, let artwork = UIImage(data: artworkData) {
                validSnapshotView(snapshot: snapshot, artwork: artwork)
            } else {
                neutralEmptyView
            }
        }
        .environment(\.locale, WidgetLocalization.locale)
        .widgetURL(destinationURL)
        .containerBackground(NLColor.deep, for: .widget)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(entryAccessibilityLabel)
    }


    // MARK: - Estado Válido e Real

    @ViewBuilder
    private func validSnapshotView(snapshot: WidgetTelemetrySnapshot, artwork: UIImage) -> some View {
        switch family {
        case .accessoryCircular:
            VStack(spacing: 1) {
                VerdictIndicatorBadge(verdict: snapshot.verdict, size: 8)
                Text(verbatim: "\(Int(snapshot.rttMedianMs))")
                    .font(.system(size: 15, weight: .black, design: .monospaced))
                    .foregroundStyle(NLColor.textPrimary)
                Text(WidgetLocalization.string("widget.unit.ms"))
                    .font(.system(size: 8, weight: .bold))
                    .foregroundStyle(NLColor.textTertiary)
            }

        case .accessoryRectangular:
            HStack(spacing: 6) {
                Image(uiImage: artwork)
                    .resizable()
                    .scaledToFill()
                    .frame(width: 28, height: 28)
                    .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 4) {
                        VerdictIndicatorBadge(verdict: snapshot.verdict, size: 8)
                        Text(snapshot.gameName.uppercased(with: WidgetLocalization.locale))
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(NLColor.textPrimary)
                            .lineLimit(1)
                    }
                    Text(verbatim: "\(Int(snapshot.rttMedianMs)) ms · \(snapshot.regionLabel)")
                        .font(.system(size: 10, design: .monospaced))
                        .foregroundStyle(NLColor.textSecondary)
                    Text(snapshot.verdict.widgetHeadline)
                        .font(.system(size: 9, weight: .semibold))
                        .foregroundStyle(colorForVerdict(snapshot.verdict))
                }
            }

        case .accessoryInline:
            Text(verbatim: WidgetLocalization.format("widget.inline.result", snapshot.gameName, Int(snapshot.rttMedianMs), snapshot.verdict.widgetHeadline))

        case .systemSmall:
            ZStack {
                Image(uiImage: artwork)
                    .resizable()
                    .scaledToFill()
                    .overlay {
                        LinearGradient(
                            colors: [NLColor.deep.opacity(0.18), NLColor.deep.opacity(0.94)],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    }
                    .clipped()
                VStack(alignment: .leading, spacing: NLSpacing.xs) {
                    HStack {
                        VStack(alignment: .leading, spacing: 1) {
                            Text(snapshot.gameName.uppercased(with: WidgetLocalization.locale))
                                .font(.system(size: 12, weight: .black))
                                .foregroundStyle(NLColor.textPrimary)
                                .lineLimit(1)
                            Text(snapshot.regionLabel)
                                .font(.system(size: 9, design: .monospaced))
                                .foregroundStyle(NLColor.textTertiary)
                        }
                        Spacer()
                        VerdictIndicatorBadge(verdict: snapshot.verdict, size: 10)
                    }
                    Spacer()
                    HStack(alignment: .firstTextBaseline, spacing: 2) {
                        Text(verbatim: "\(Int(snapshot.rttMedianMs))")
                            .font(.system(size: 32, weight: .black, design: .monospaced))
                            .foregroundStyle(NLColor.textPrimary)
                        Text("ms")
                            .font(.system(size: 12, weight: .bold, design: .monospaced))
                            .foregroundStyle(NLColor.textTertiary)
                    }
                    Text(snapshot.verdict.widgetHeadline)
                        .font(.system(size: 10, weight: .heavy))
                        .foregroundStyle(colorForVerdict(snapshot.verdict))
                        .lineLimit(1)
                }
                .padding(NLSpacing.sm)
            }

        default:
            VStack(alignment: .leading, spacing: 4) {
                Text(snapshot.gameName)
                    .font(NLTypography.caption)
                Text(verbatim: "\(Int(snapshot.rttMedianMs)) ms")
                    .font(.system(size: 24, weight: .bold, design: .monospaced))
            }
            .padding()
        }
    }

    // MARK: - Estado Neutro / Sem Mock ("Nunca uma Nota Inventada")

    @ViewBuilder
    private var neutralEmptyView: some View {
        switch family {
        case .accessoryCircular:
            VStack(spacing: 2) {
                Image(systemName: "bolt.horizontal.circle")
                    .font(.system(size: 14))
                    .foregroundStyle(NLColor.textSecondary)
                Text(WidgetLocalization.string("widget.empty.check"))
                    .font(.system(size: 8, weight: .bold))
                    .foregroundStyle(NLColor.textTertiary)
            }

        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 2) {
                Text("Lagcheck")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(NLColor.textSecondary)
                Text(WidgetLocalization.string("widget.empty.title"))
                    .font(.system(size: 9, weight: .bold))
                    .foregroundStyle(NLColor.textPrimary)
                Text(WidgetLocalization.string("widget.empty.action"))
                    .font(.system(size: 9))
                    .foregroundStyle(NLColor.textTertiary)
            }

        case .accessoryInline:
            Text(WidgetLocalization.string("widget.empty.inline"))

        case .systemSmall:
            VStack(alignment: .leading, spacing: NLSpacing.xs) {
                HStack {
                    Text("Lagcheck")
                        .font(.system(size: 11, weight: .black))
                        .foregroundStyle(NLColor.textSecondary)
                    Spacer()
                    Circle()
                        .fill(NLColor.textTertiary)
                        .frame(width: 8, height: 8)
                }

                Spacer()

                Image(systemName: "antenna.radiowaves.left.and.right")
                    .font(.system(size: 24))
                    .foregroundStyle(NLColor.gamerPurpleLight)

                Text(WidgetLocalization.string("widget.empty.title"))
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(NLColor.textPrimary)

                Text(WidgetLocalization.string("widget.empty.action_connection"))
                    .font(.system(size: 10))
                    .foregroundStyle(NLColor.textTertiary)
                    .lineLimit(1)
            }
            .padding(NLSpacing.sm)

        default:
            VStack(alignment: .leading, spacing: 4) {
                Text("Lagcheck")
                    .font(NLTypography.caption)
                    .foregroundStyle(NLColor.textSecondary)
                Text(WidgetLocalization.string("widget.empty.open_app"))
                    .font(NLTypography.body)
                    .foregroundStyle(NLColor.textTertiary)
            }
            .padding()
        }
    }

    private func colorForVerdict(_ verdict: GameReadinessVerdict) -> Color {
        switch verdict {
        case .ready: return NLColor.semanticReady
        case .caution: return NLColor.semanticCaution
        case .notReady: return NLColor.coralSolar
        case .inconclusive: return NLColor.textSecondary
        }
    }

    private var entryAccessibilityLabel: String {
        guard entry.isValidAndFresh, let snapshot = entry.snapshot else {
            return WidgetLocalization.string("widget.a11y.empty")
        }
        return WidgetLocalization.format(
            "widget.a11y.result",
            snapshot.gameName,
            Int(snapshot.rttMedianMs),
            snapshot.regionLabel,
            snapshot.verdict.widgetHeadline
        )
    }

    private var destinationURL: URL? {
        guard entry.isValidAndFresh, let snapshot = entry.snapshot else {
            return URL(string: "lagcheck://quicktest")
        }
        var components = URLComponents()
        components.scheme = "lagcheck"
        components.host = "check"
        var items = [
            URLQueryItem(name: "game", value: snapshot.gameID)
        ]
        if let platform = snapshot.platform { items.append(URLQueryItem(name: "platform", value: platform.rawValue)) }
        if let externalLink = snapshot.declaredExternalLink { items.append(URLQueryItem(name: "external_link", value: externalLink.rawValue)) }
        components.queryItems = items
        return components.url
    }
}

/// Definição do Widget principal LagCheck.
@main
struct LagCheckWidget: Widget {
    let kind: String = "LagCheckWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: LagCheckTimelineProvider()) { entry in
            LagCheckWidgetEntryView(entry: entry)
        }
        .configurationDisplayName(WidgetLocalization.string("widget.configuration.name"))
        .description(WidgetLocalization.string("widget.configuration.description"))
        .supportedFamilies([
            .accessoryCircular,
            .accessoryRectangular,
            .accessoryInline,
            .systemSmall
        ])
    }
}
