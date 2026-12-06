import SwiftUI
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain

/// Histórico local do LagCheck (Mockup 06 · Dark Competitive UI).
/// Agrupado por jogo, com veredito semântico, métricas monoespaçadas,
/// confirmação de exclusão em bottom sheet e estados de carregamento/vazio.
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
    var showsBackHeader: Bool = true
    var deleteHistory: (() async throws -> Void)? = nil
    var analyticsTracker: any AnalyticsTracker = NoopAnalyticsTracker()

    @State private var showingClearConfirmation: Bool = false
    @State private var selectedEntryForDetails: MeasurementHistoryEntry? = nil
    @State private var selectedWindowDays: Int = 14
    @State private var selectedGameID: String? = nil
    @State private var selectedNetworkFilter: String? = nil
    @State private var expandedGameIDs: Set<String> = []

    private var allGroupedGames: [(gameID: String, name: String, latest: MeasurementHistoryEntry, entries: [MeasurementHistoryEntry])] {
        groupedGames(from: entries)
    }

    private func groupedGames(from historyEntries: [MeasurementHistoryEntry]) -> [(gameID: String, name: String, latest: MeasurementHistoryEntry, entries: [MeasurementHistoryEntry])] {
        let grouped = Dictionary(grouping: historyEntries, by: { $0.resolvedContext.context.gameID })
        return grouped.compactMap { gameID, items in
            guard let latest = items.max(by: { $0.completedAt < $1.completedAt }) else { return nil }
            let sortedItems = items.sorted(by: { $0.completedAt > $1.completedAt })
            return (gameID: gameID, name: gameName(latest), latest: latest, entries: sortedItems)
        }
        .sorted(by: { $0.latest.completedAt > $1.latest.completedAt })
    }

    private var effectiveGameID: String? {
        guard let selectedGameID,
              allGroupedGames.contains(where: { $0.gameID == selectedGameID }) else {
            return nil
        }
        return selectedGameID
    }

    private func stabilitySummary(asOf now: Date) -> StabilitySummaryResponseDTO {
        StabilityHistoryAdapter.evaluate(
            entries: entries,
            windowDays: selectedWindowDays,
            gameIdFilter: effectiveGameID,
            networkFilter: selectedNetworkFilter,
            now: now,
            maxPoints: 30,
            gameName: gameName
        )
    }

    private var scopeOptions: [HistoryFilterOption] {
        [HistoryFilterOption(key: nil, label: AppLocalization.string("history.scope.overview", comment: ""))]
            + allGroupedGames.map { HistoryFilterOption(key: $0.gameID, label: $0.name) }
    }

    private var windowOptions: [HistoryFilterOption] {
        [
            HistoryFilterOption(key: "7", label: AppLocalization.string("history.ritual.window_7", comment: "")),
            HistoryFilterOption(key: "14", label: AppLocalization.string("history.ritual.window_14", comment: "")),
            HistoryFilterOption(key: "30", label: AppLocalization.string("history.ritual.window_30", comment: ""))
        ]
    }

    private func filteredEntries(asOf now: Date) -> [MeasurementHistoryEntry] {
        let cutoff = now.addingTimeInterval(-Double(selectedWindowDays) * 86_400)
        return entries.filter { entry in
            guard entry.completedAt >= cutoff, entry.completedAt <= now else { return false }
            guard effectiveGameID == nil || entry.resolvedContext.context.gameID == effectiveGameID else { return false }
            guard let selectedNetworkFilter else { return true }
            return entry.resolvedContext.observedPhoneNetwork?.rawValue.uppercased() == selectedNetworkFilter
        }
    }

    var body: some View {
        NolaggyCollapsibleScreen(
            title: LocalizedStringKey("history.title"),
            leadingAction: showsBackHeader ? returnToHome : nil,
            leadingAccessibilityIdentifier: "history-back",
            hasTrailingAction: !entries.isEmpty,
            trailing: {
                if !entries.isEmpty {
                    Button(action: { showingClearConfirmation = true }) {
                        Text(LocalizedStringKey("history.clear_all"))
                            .font(.system(size: 13, weight: .regular))
                            .foregroundStyle(NLColor.textSecondary)
                            .frame(height: 44)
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
                    NativeAdSlot(placement: .history)
                        .padding(.horizontal, NLSpacing.md)
                } else {
                    let now = Date()
                    let summary = stabilitySummary(asOf: now)
                    let visibleGroups = groupedGames(from: filteredEntries(asOf: now))
                    let networkOptions = summary.availableNetworks

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: NLSpacing.space2) {
                            if scopeOptions.count > 1 {
                                historyFilterMenu(
                                    options: scopeOptions,
                                    selectedKey: effectiveGameID,
                                    onSelected: { newGameID in
                                        selectedGameID = newGameID
                                        selectedNetworkFilter = nil
                                        analyticsTracker.track(.historyFilterChanged(
                                            filterType: "scope",
                                            filterValue: newGameID ?? "all_games"
                                        ))
                                    }
                                )
                            }

                            historyFilterMenu(
                                options: windowOptions,
                                selectedKey: String(selectedWindowDays),
                                onSelected: { key in
                                    if let key, let days = Int(key) {
                                        selectedWindowDays = days
                                        analyticsTracker.track(.historyFilterChanged(
                                            filterType: "period_days",
                                            filterValue: key
                                        ))
                                    }
                                }
                            )

                            if networkOptions.count > 1 {
                                let options = [
                                    HistoryFilterOption(key: nil, label: AppLocalization.string("history.network.all", comment: ""))
                                ] + networkOptions.map { net in
                                    HistoryFilterOption(key: net, label: localizedNetworkLabel(net))
                                }
                                historyFilterMenu(
                                    options: options,
                                    selectedKey: selectedNetworkFilter,
                                    onSelected: {
                                        selectedNetworkFilter = $0
                                        analyticsTracker.track(.historyFilterChanged(
                                            filterType: "network",
                                            filterValue: $0 ?? "all_networks"
                                        ))
                                    }
                                )
                            }
                        }
                    }
                    .padding(.horizontal, NLSpacing.md)

                    StabilityEvolutionBlock(
                        summary: summary,
                        isOverview: effectiveGameID == nil
                    )
                    .padding(.horizontal, NLSpacing.md)

                    // Grupos por jogo
                    VStack(spacing: 24) {
                        ForEach(visibleGroups, id: \.gameID) { group in
                            gameGroupSection(group: group)
                            if group.gameID == visibleGroups.first?.gameID {
                                NativeAdSlot(placement: .history)
                            }
                        }

                        Text(LocalizedStringKey("history.device_storage_note"))
                            .font(.system(size: 10))
                            .foregroundStyle(NLColor.textTertiary)
                            .multilineTextAlignment(.center)
                            .frame(maxWidth: .infinity)
                            .padding(.top, 8)
                    }
                    .padding(.horizontal, NLSpacing.md)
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
                MeasurementDetailsView(entry: entry, samples: [], onRetry: { retry(entry) })
            }
        }
    }

    private func historyFilterMenu(
        options: [HistoryFilterOption],
        selectedKey: String?,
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
                    .lineLimit(1)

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
    }

    // MARK: - Grupo por Jogo
    private func gameGroupSection(group: (gameID: String, name: String, latest: MeasurementHistoryEntry, entries: [MeasurementHistoryEntry])) -> some View {
        let isExpanded = expandedGameIDs.contains(group.gameID)

        return VStack(alignment: .leading, spacing: 0) {
            // Cabeçalho do Jogo
            HStack(spacing: 10) {
                catalogCoverView(for: group.latest)
                    .frame(width: 42, height: 42)
                    .clipShape(RoundedRectangle(cornerRadius: NLRadius.sm, style: .continuous))

                VStack(alignment: .leading, spacing: 3) {
                    Text(group.name)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(NLColor.textPrimary)
                        .lineLimit(1)

                    HStack(spacing: 5) {
                        Image(systemName: networkSymbol(for: group.latest))
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(NLColor.textSecondary)

                        Text(verbatim: "·")
                            .font(.system(size: 10))
                            .foregroundStyle(NLColor.textTertiary)

                        Text(verbatim: checkCountLabel(group.entries.count))
                            .font(.system(size: 10))
                            .foregroundStyle(NLColor.textTertiary)
                    }
                    .lineLimit(1)
                }

                Spacer()

                HStack(spacing: NLSpacing.space2) {
                    verdictIndicator(entry: group.latest)
                        .lineLimit(1)

                    Image(systemName: "chevron.right")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(NLColor.textTertiary)
                        .rotationEffect(.degrees(isExpanded ? 90 : 0))
                }
            }
            .padding(.top, 12)
            .padding(.bottom, 10)
            .contentShape(Rectangle())
            .onTapGesture {
                if isExpanded {
                    expandedGameIDs.remove(group.gameID)
                } else {
                    expandedGameIDs.insert(group.gameID)
                }
                analyticsTracker.track(.historyGroupToggled(
                    gameID: group.gameID,
                    isExpanded: !isExpanded
                ))
            }

            // Lista de Medições do Jogo
            if isExpanded {
                VStack(spacing: 0) {
                    ForEach(Array(group.entries.enumerated()), id: \.element.id) { index, entry in
                        historyItemRow(entry: entry, hasSeparator: index < group.entries.count - 1)
                    }
                }
            }
        }
        .padding(.horizontal, 18)
        .padding(.top, 6)
        .padding(.bottom, 4)
        .background(NLColor.surface, in: RoundedRectangle(cornerRadius: NLRadius.md, style: .continuous))
        .shadow(color: NLShadow.cardColor, radius: 8, x: 0, y: 4)
    }

    private func historyItemRow(entry: MeasurementHistoryEntry, hasSeparator: Bool) -> some View {
        Button(action: {
            selectedEntryForDetails = entry
            analyticsTracker.track(.historyCheckOpened(
                gameID: entry.resolvedContext.context.gameID,
                platform: entry.resolvedContext.context.platform.rawValue,
                resultClass: analyticsResultClass(for: entry)
            ))
            analyticsTracker.track(.screenViewed(screenName: "history_details"))
        }) {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    verdictIndicator(entry: entry)

                    Spacer()

                    Text(entry.completedAt.formatted(date: .abbreviated, time: .shortened))
                        .font(.system(size: 12))
                        .foregroundStyle(NLColor.textTertiary)
                }

                if entry.isInconclusive {
                    Text(verbatim: "—")
                        .font(NLTypography.technicalEvidence)
                        .foregroundStyle(NLColor.textTertiary)
                } else {
                    Text(verbatim: "\(formatPing(entry)) ms · \(formatJitter(entry)) ms jitter · \(formatLoss(entry))% \(AppLocalization.string("game_readiness.telemetry.loss", comment: "").lowercased())")
                        .font(NLTypography.technicalEvidence)
                        .foregroundStyle(NLColor.textTertiary)
                }
            }
            .padding(.vertical, 12)
            .contentShape(Rectangle())
            .overlay(hasSeparator ? Rectangle().fill(NLColor.borderStrong).frame(height: 1) : nil, alignment: .bottom)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(verdictTitleForEntry(entry)), \(entry.completedAt.formatted(date: .abbreviated, time: .shortened))")
    }

    private func verdictIndicator(entry: MeasurementHistoryEntry) -> some View {
        HStack(spacing: NLSpacing.space2) {
            Circle()
                .fill(colorForEntry(entry))
                .frame(width: 7, height: 7)

            Text(verdictTitleForEntry(entry))
                .font(.system(size: 12, weight: .semibold))
        }
        .foregroundStyle(colorForEntry(entry))
    }

    private func checkCountLabel(_ count: Int) -> String {
        let key = count == 1 ? "history.check.singular" : "history.check.plural"
        return String(format: AppLocalization.string(key, comment: ""), count)
    }

    // MARK: - Estado Vazio (Mockup 06)
    private var emptyStateView: some View {
        VStack(spacing: 0) {
            ZStack {
                Circle()
                    .fill(NLColor.surface)
                    .frame(width: 55, height: 55)
                    .shadow(color: NLShadow.cardColor, radius: 6, x: 0, y: 3)

                Text(verbatim: "—")
                    .font(.system(size: 22, weight: .regular))
                    .foregroundStyle(NLColor.textTertiary)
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

            Button(action: returnToHome) {
                Text(LocalizedStringKey("history.empty.go_home"))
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
            .accessibilityIdentifier("history-empty-home")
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
    private func networkSymbol(for entry: MeasurementHistoryEntry) -> String {
        switch entry.resolvedContext.observedPhoneNetwork {
        case .wifi: return "wifi"
        case .cellular: return "antenna.radiowaves.left.and.right"
        case .other, .none: return "network"
        }
    }

    private func symbolForEntry(_ entry: MeasurementHistoryEntry) -> String {
        if entry.isInconclusive { return "—" }
        switch entry.readinessVerdict {
        case .ready: return "●"
        case .caution, .notReady: return "▲"
        case .inconclusive, .none: return "—"
        }
    }

    private func colorForEntry(_ entry: MeasurementHistoryEntry) -> Color {
        if entry.isInconclusive { return NLColor.textTertiary }
        switch entry.readinessVerdict {
        case .ready: return NLColor.semanticReady
        case .caution: return NLColor.semanticCaution
        case .notReady: return NLColor.semanticNotReady
        case .inconclusive, .none: return NLColor.textTertiary
        }
    }

    private func verdictTitleForEntry(_ entry: MeasurementHistoryEntry) -> String {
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
        return AppLocalization.string("game_readiness.verdict.ready.headline", comment: "")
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
