import SwiftUI
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain

/// A lista mantém os registros antigos. A janela e o contexto limitam apenas a curva.
struct HistoryView: View {
    private struct HistoryFilterOption: Identifiable, Equatable {
        let key: String?
        let label: String

        var id: String { key ?? "__all__" }
    }

    let entries: [MeasurementHistoryEntry]
    let gameName: (MeasurementHistoryEntry) -> String
    var catalogGame: (MeasurementHistoryEntry) -> CatalogMeasurementJourney.Game? = { _ in nil }
    let retry: (MeasurementHistoryEntry) -> Void
    let returnToHome: () -> Void
    let chooseGame: () -> Void
    var showsBackHeader: Bool = true
    var deleteHistory: (() async throws -> Void)? = nil
    var analyticsTracker: any AnalyticsTracker = NoopAnalyticsTracker()

    @State private var showingClearConfirmation: Bool = false
    @State private var selectedEntryForDetails: MeasurementHistoryEntry? = nil
    @State private var selectedWindowDays: Int = 14
    @State private var selectedGameID: String? = nil
    @State private var selectedNetworkFilter: String? = nil
    @State private var showsAllEntries = false

    private var scopeOptions: [HistoryFilterOption] {
        var seen = Set<String>()
        let games = entries.sorted { $0.completedAt > $1.completedAt }.compactMap { entry -> HistoryFilterOption? in
            let id = entry.resolvedContext.context.gameID
            guard seen.insert(id).inserted else { return nil }
            return HistoryFilterOption(key: id, label: gameName(entry))
        }
        return [HistoryFilterOption(key: nil, label: AppLocalization.string("history.filter.all"))] + games
    }

    private var windowOptions: [HistoryFilterOption] {
        [
            HistoryFilterOption(key: "7", label: AppLocalization.string("history.ritual.window_7", comment: "")),
            HistoryFilterOption(key: "14", label: AppLocalization.string("history.ritual.window_14", comment: "")),
            HistoryFilterOption(key: "30", label: AppLocalization.string("history.ritual.window_30", comment: ""))
        ]
    }

    var body: some View {
        NolaggyCollapsibleScreen(
            title: LocalizedStringKey("history.title"),
            leadingAction: showsBackHeader ? returnToHome : nil,
            leadingAccessibilityIdentifier: "history-back",
            hasTrailingAction: !entries.isEmpty,
            trailing: {
                if !entries.isEmpty {
                    Menu {
                        Button(role: .destructive, action: { showingClearConfirmation = true }) {
                            Text(LocalizedStringKey("history.clear_all"))
                        }
                    } label: {
                        Image(systemName: "ellipsis")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(NLColor.textSecondary)
                            .frame(width: 44, height: 44)
                    }
                    .accessibilityIdentifier("history-clear-all")
                }
            }
        ) {
            VStack(alignment: .leading, spacing: 16) {
                if entries.isEmpty {
                    emptyStateView
                        .padding(.horizontal, NLSpacing.md)
                        .padding(.top, 40)
                } else {
                    historyContent
                    NativeAdSlot(placement: .history)
                        .padding(.horizontal, NLSpacing.md)

                    Text(LocalizedStringKey("history.device_storage_note"))
                        .font(.system(size: 10))
                        .foregroundStyle(NLColor.textSecondary)
                        .multilineTextAlignment(.center)
                        .frame(maxWidth: .infinity)
                        .padding(.horizontal, NLSpacing.md)
                        .padding(.top, 8)
                }

                Spacer(minLength: NLSpacing.xl)
            }
            .padding(.top, NLSpacing.md)
        }
        .background(NLColor.deep.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbarBackground(.hidden, for: .navigationBar)
        .preferredColorScheme(.dark)
        .sheet(isPresented: $showingClearConfirmation) {
            deleteConfirmationSheet
        }
        .sheet(item: $selectedEntryForDetails) { entry in
            NavigationStack {
                MeasurementDetailsView(entry: entry, samples: entry.deepCheck == nil ? (entry.result?.samples ?? []) : [], onRetry: { retry(entry) })
            }
        }
    }

    private var historyContent: some View {
        let scopedGame = entries.contains { $0.resolvedContext.context.gameID == selectedGameID } ? selectedGameID : nil
        let games = entries.filter { scopedGame == nil || $0.resolvedContext.context.gameID == scopedGame }
            .sorted { $0.completedAt > $1.completedAt }
        let networks = Set(games.compactMap { $0.resolvedContext.observedPhoneNetwork?.rawValue.uppercased() }).sorted()
        let network = selectedNetworkFilter.flatMap { networks.contains($0) ? $0 : nil }
        let visible = games.filter { network == nil || $0.resolvedContext.observedPhoneNetwork?.rawValue.uppercased() == network }
        let focus = visible.first?.resolvedContext.context.gameID
        let matching = visible.filter { $0.resolvedContext.context.gameID == focus }
        let summary = StabilityHistoryAdapter.evaluate(entries: matching, windowDays: selectedWindowDays,
            gameIdFilter: focus == GameContext.genericGamingID ? "__general__" : focus, networkFilter: network, now: Date(), maxPoints: 30, gameName: gameName)
        let highlight = summary.canDrawCurve ? nil : visible.first
        let remaining = highlight == nil ? visible : Array(visible.dropFirst())
        let latestPointEntry = summary.latest.flatMap { point in matching.first { $0.matchesHistoryPoint(point) } }
        let context = (highlight ?? latestPointEntry)?.resolvedContext
        let options = scopeOptions
        return VStack(alignment: .leading, spacing: NLSpacing.space3) {
            if let context {
                Text([context.observedPhoneNetwork.map { localizedNetworkLabel($0.rawValue) },
                      AppLocalization.regionName(context.regionID), context.context.platform.displayName]
                    .compactMap { $0 }.joined(separator: " · "))
                    .font(NLTypography.footnote).foregroundStyle(NLColor.textSecondary)
            }
            if let highlight {
                SessionPingCard(entry: highlight, gameName: gameName(highlight)) { openDetails(highlight) }
            }
            ViewThatFits(in: .horizontal) {
                HStack { evolutionTitle; Spacer(); periodControl }
                VStack(alignment: .leading) { evolutionTitle; periodControl }
            }
            StabilityEvolutionBlock(summary: summary, isOverview: false,
                                    latestPeak: latestPointEntry?.metrics?.worstSpikeMilliseconds) { point in
                if let entry = matching.first(where: { $0.matchesHistoryPoint(point) }) { openDetails(entry) }
            }
            if options.count > 2 || networks.count > 1 {
                VStack(alignment: .leading, spacing: NLSpacing.space1) {
                    if options.count > 2 {
                        historyFilterMenu(options: options, selectedKey: scopedGame, accessibilityIdentifier: "history-game-filter") { id in
                            selectedGameID = id
                            selectedNetworkFilter = nil
                            showsAllEntries = false
                            analyticsTracker.track(.historyFilterChanged(filterType: "scope", filterValue: id ?? "all_games"))
                        }
                    }
                    if networks.count > 1 {
                        let options = [HistoryFilterOption(key: nil, label: AppLocalization.string("history.network.all"))]
                            + networks.map { HistoryFilterOption(key: $0, label: localizedNetworkLabel($0)) }
                        historyFilterMenu(options: options, selectedKey: network, accessibilityIdentifier: "history-network-filter") { key in
                            selectedNetworkFilter = key
                            showsAllEntries = false
                            analyticsTracker.track(.historyFilterChanged(filterType: "network", filterValue: key ?? "all_networks"))
                        }
                    }
                }
            }
            if !remaining.isEmpty { chronologicalTestsSection(entries: remaining) }
        }
        .padding(.horizontal, NLSpacing.md)
    }

    private var evolutionTitle: some View {
        Text("history.evolution.title").font(NLTypography.sectionHeader)
            .foregroundStyle(NLColor.textPrimary).fixedSize(horizontal: false, vertical: true)
    }

    @ViewBuilder private var periodControl: some View {
        if entries.count >= 3 || selectedWindowDays != 14 {
            historyFilterMenu(options: windowOptions, selectedKey: String(selectedWindowDays), accessibilityIdentifier: "history-period") { key in
                guard let key, let days = Int(key) else { return }
                selectedWindowDays = days
                analyticsTracker.track(.historyFilterChanged(filterType: "period_days", filterValue: key))
            }
        }
    }

    private func historyFilterMenu(
        options: [HistoryFilterOption],
        selectedKey: String?,
        accessibilityIdentifier: String,
        onSelected: @escaping (String?) -> Void
    ) -> some View {
        let selectedLabel = options.first(where: { $0.key == selectedKey })?.label ?? options[0].label

        return Menu {
            ForEach(options) { option in
                let isSelected = option.key == selectedKey
                Button {
                    onSelected(option.key)
                } label: {
                    HStack {
                        Text(option.label)
                            .foregroundStyle(isSelected ? NLColor.textPrimary : NLColor.textSecondary)

                        if isSelected {
                            Image(systemName: "checkmark")
                                .foregroundStyle(NLColor.accentPrimary)
                        }
                    }
                }
            }
        } label: {
            HStack(spacing: NLSpacing.space1) {
                Text(selectedLabel)
                    .fixedSize(horizontal: false, vertical: true)

                Image(systemName: "chevron.down")
                    .font(.system(size: 10, weight: .semibold))
            }
            .font(NLTypography.captionStrong)
            .foregroundStyle(NLColor.textPrimary)
            .padding(.horizontal, NLSpacing.space3)
            .frame(minHeight: 44)
            .background(
                RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous)
                    .fill(NLColor.surface)
            )
        }
        .accessibilityLabel(selectedLabel)
        .accessibilityIdentifier(accessibilityIdentifier)
    }

    private func chronologicalTestsSection(entries chronological: [MeasurementHistoryEntry]) -> some View {
        let visible = showsAllEntries ? chronological : Array(chronological.prefix(3))
        return VStack(alignment: .leading, spacing: NLSpacing.sm) {
            Text(LocalizedStringKey("history.latest_tests"))
                .font(NLTypography.sectionHeader)
                .foregroundStyle(NLColor.textSecondary)
                .textCase(.uppercase)

            VStack(spacing: 0) {
                ForEach(Array(visible.enumerated()), id: \.element.id) { index, entry in
                    latestTestRow(entry: entry, hasSeparator: index < visible.count - 1)
                }
            }
            .padding(.horizontal, NLSpacing.md)
            .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
            .shadow(color: NLShadow.cardColor, radius: 8, x: 0, y: 4)

            if chronological.count > visible.count {
                Button {
                    showsAllEntries = true
                } label: {
                    Text(LocalizedStringKey("history.show_all"))
                        .font(NLTypography.captionStrong)
                        .foregroundStyle(NLColor.textPrimary)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("history-show-all")
            }
        }
    }

    private func latestTestRow(entry: MeasurementHistoryEntry, hasSeparator: Bool) -> some View {
        Button {
            openDetails(entry)
        } label: {
            HStack(spacing: NLSpacing.sm) {
                catalogCoverView(for: entry)
                    .frame(width: 42, height: 56)
                    .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))

                VStack(alignment: .leading, spacing: NLSpacing.xxs) {
                    Text(gameName(entry))
                        .font(NLTypography.bodyEmphasis)
                        .foregroundStyle(NLColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                    Text(recentTimestamp(for: entry.completedAt)).font(NLTypography.caption).foregroundStyle(NLColor.textSecondary)
                    HStack(spacing: NLSpacing.xs) {
                        Text(symbolForEntry(entry))
                            .font(NLTypography.captionStrong)
                            .foregroundStyle(colorForEntry(entry))
                        Text(verdictTitleForEntry(entry))
                            .font(NLTypography.captionStrong)
                            .foregroundStyle(colorForEntry(entry))
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    if !entry.isInconclusive {
                        evidenceText(entry)
                            .font(NLTypography.caption)
                            .foregroundStyle(NLColor.textSecondary)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }

                Spacer(minLength: NLSpacing.sm)
                Image(systemName: "chevron.right").foregroundStyle(NLColor.textSecondary)
            }
            .padding(.vertical, NLSpacing.sm)
            .contentShape(Rectangle())
            .overlay(hasSeparator ? Rectangle().fill(NLColor.borderStrong).frame(height: 1) : nil, alignment: .bottom)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("history-latest-\(entry.id)")
        .accessibilityLabel("\(gameName(entry)), \(verdictTitleForEntry(entry)), \(recentTimestamp(for: entry.completedAt))")
    }

    private func openDetails(_ entry: MeasurementHistoryEntry) {
        selectedEntryForDetails = entry
        analyticsTracker.track(.historyCheckOpened(
            gameID: entry.resolvedContext.context.gameID,
            platform: entry.resolvedContext.context.platform.rawValue,
            resultClass: analyticsResultClass(for: entry)
        ))
        analyticsTracker.track(.screenViewed(screenName: "history_details"))
    }

    private func evidenceText(_ entry: MeasurementHistoryEntry) -> Text {
        let loss = AppLocalization.string("game_readiness.telemetry.loss", comment: "").lowercased()
        return Text(verbatim: "\(formatPing(entry)) ms · \(formatJitter(entry)) ms jitter · \(formatLoss(entry))% \(loss)")
    }

    private func recentTimestamp(for date: Date) -> String {
        date.formatted(Date.FormatStyle(date: Calendar.current.isDateInToday(date) ? .omitted : .abbreviated,
                                        time: .shortened).locale(AppLocalization.locale))
    }

    private var emptyStateView: some View {
        VStack(spacing: 0) {
            ZStack {
                Circle()
                    .fill(NLColor.surface)
                    .frame(width: 55, height: 55)
                    .shadow(color: NLShadow.cardColor, radius: 6, x: 0, y: 3)

                Text(verbatim: "—")
                    .font(.system(size: 22, weight: .regular))
                    .foregroundStyle(NLColor.textSecondary)
            }
            .padding(.bottom, 12)

            Text(LocalizedStringKey("history.empty.title"))
                .font(.system(size: 25, weight: .bold))
                .foregroundStyle(NLColor.textPrimary)

            Text(LocalizedStringKey("history.empty.subtitle"))
                .font(.system(size: 14))
                .foregroundStyle(NLColor.textSecondary)
                .multilineTextAlignment(.center)
                .padding(.top, 8)
                .padding(.bottom, 20)

            Button(action: chooseGame) {
                Text(LocalizedStringKey("history.empty.choose_game"))
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(NLColor.textPrimary)
                    .padding(.horizontal, 20)
                    .frame(height: 44)
                    .background(
                        RoundedRectangle(cornerRadius: NLRadius.lg, style: .continuous)
                            .fill(NLColor.surface)
                    )
                    .shadow(color: NLShadow.cardColor, radius: 6, x: 0, y: 3)
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("history-empty-choose-game")
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 40)
    }

    // MARK: - Bottom Sheet de Limpeza
    private var deleteConfirmationSheet: some View {
        VStack(spacing: 0) {
            Text(LocalizedStringKey("history.sheet.delete_title"))
                .font(.system(size: 20, weight: .bold))
                .foregroundStyle(NLColor.textPrimary)
                .padding(.top, NLSpacing.md)
                .padding(.bottom, 8)

            Text(LocalizedStringKey("history.sheet.delete_message"))
                .font(.system(size: 14))
                .foregroundStyle(NLColor.textSecondary)
                .padding(.bottom, 24)

            HStack(spacing: 12) {
                Button(action: { showingClearConfirmation = false }) {
                    Text(LocalizedStringKey("common.cancel"))
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(NLColor.textPrimary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                        .background(
                            RoundedRectangle(cornerRadius: NLRadius.lg, style: .continuous)
                                .fill(NLColor.panel)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("history-delete-cancel")

                Button(action: {
                    showingClearConfirmation = false
                    Task {
                        guard let deleteHistory else { return }
                        do {
                            try await deleteHistory()
                            analyticsTracker.track(.historyCleared(entryCount: entries.count))
                        } catch {
                            return
                        }
                    }
                }) {
                    Text(LocalizedStringKey("history.sheet.delete_confirm"))
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(Color.black)
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                        .background(NLColor.coralSolar, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("history-delete-confirm")
            }
            .padding(.horizontal, NLSpacing.md)
            .padding(.bottom, NLSpacing.lg)
        }
        .presentationDetents([.fraction(0.35)])
        .presentationDragIndicator(.visible)
        .background(NLColor.backgroundRaised.ignoresSafeArea())
        .preferredColorScheme(.dark)
    }

    // MARK: - Helpers
    private func symbolForEntry(_ entry: MeasurementHistoryEntry) -> String {
        if entry.isInconclusive { return "—" }
        switch entry.readinessVerdict {
        case .ready: return "●"
        case .caution, .notReady: return "▲"
        case .inconclusive, .none: return "—"
        }
    }

    private func colorForEntry(_ entry: MeasurementHistoryEntry) -> Color {
        if entry.isInconclusive { return NLColor.textSecondary }
        switch entry.readinessVerdict {
        case .ready: return NLColor.semanticReady
        case .caution: return NLColor.semanticCaution
        case .notReady: return NLColor.semanticNotReady
        case .inconclusive, .none: return NLColor.textSecondary
        }
    }

    private func verdictTitleForEntry(_ entry: MeasurementHistoryEntry) -> String {
        let headline = verdictHeadline(entry)
        return String(headline.drop(while: { "●▲— ".contains($0) }))
    }

    private func verdictHeadline(_ entry: MeasurementHistoryEntry) -> String {
        if entry.isInconclusive {
            return AppLocalization.string("game_readiness.verdict.inconclusive.headline", comment: "")
        }
        if let verdict = entry.readinessVerdict {
            switch verdict {
            case .ready:
                return AppLocalization.string("game_readiness.verdict.ready.headline", comment: "")
            case .caution:
                return AppLocalization.string("game_readiness.verdict.caution.headline", comment: "")
            case .notReady:
                return AppLocalization.string("game_readiness.verdict.not_ready.headline", comment: "")
            case .inconclusive:
                return AppLocalization.string("game_readiness.verdict.inconclusive.headline", comment: "")
            }
        }
        return AppLocalization.string("game_readiness.verdict.inconclusive.headline", comment: "")
    }

    private func formatPing(_ entry: MeasurementHistoryEntry) -> String {
        guard let p50 = entry.metrics?.p50Milliseconds else { return "—" }
        return "\(Int(p50.rounded()))"
    }

    private func analyticsResultClass(for entry: MeasurementHistoryEntry) -> String {
        entry.result?.resultClass.rawValue ?? "inconclusive"
    }

    private func formatJitter(_ entry: MeasurementHistoryEntry) -> String {
        guard let jitter = entry.metrics?.jitterMilliseconds else { return "—" }
        return "\(Int(jitter.rounded()))"
    }

    private func formatLoss(_ entry: MeasurementHistoryEntry) -> String {
        guard let loss = entry.metrics?.packetLossPercentage else { return "—" }
        if loss <= 0.05 { return "0" }
        let formatter = NumberFormatter()
        formatter.locale = AppLocalization.locale
        formatter.minimumFractionDigits = 1
        formatter.maximumFractionDigits = 1
        return formatter.string(from: NSNumber(value: loss)) ?? String(format: "%.1f", loss)
    }

    private func catalogCoverView(for entry: MeasurementHistoryEntry) -> some View {
        let game = catalogGame(entry) ?? CatalogMeasurementJourney.Game(
            id: entry.resolvedContext.context.gameID,
            name: gameName(entry),
            context: entry.resolvedContext.context,
            profileID: .battleRoyaleCompetitive
        )
        return VerifiedGameArtwork(game: game, aspectRatio: 38 / 46)
    }
}


private extension MeasurementHistoryEntry {
    func matchesHistoryPoint(_ point: StabilityPointDTO) -> Bool {
        Int64((completedAt.timeIntervalSince1970 * 1000).rounded()) == point.capturedAtEpochMs
            && (point.gameId == nil || resolvedContext.context.gameID == point.gameId) && !isInconclusive
    }
}
