import SwiftUI
import NolaggyApplication
import NolaggyDesign
import NolaggyDomain
import NolaggyInfrastructure

/// Ciclo de vida e navegação da sessão. Mantido fora da casca de tabs para que
/// `QuickCheckFeatureView` fique responsável somente por compor a jornada.
extension QuickCheckFeatureView {
    func startQuickCheck(resolvedContext: ResolvedMeasurementContext) {
        Task { @MainActor in
            selectedRegionalContext = resolvedContext
            requestedMeasurementContext = nil
            deepCheckDestination = nil
            do {
                _ = try await coordinator.startQuickCheck(resolvedContext: resolvedContext, plan: MeasurementTransportFactory.quickCheckPlan(for: resolvedContext))
                presentation = .measuring
                await awaitTerminalState()
            } catch { return }
        }
    }

    func restart() {
        completedEntry = nil
        partialSamples = []
        selectedRegionalContext = nil
        presentation = .context
    }

    func openDeepCheck(
        resolvedContext: ResolvedMeasurementContext? = nil,
        selectedGameName: String? = nil,
        platform: Platform? = nil,
        incomingDuel: HostDuelPayload? = nil,
        routeMap: RouteMapController? = nil,
        runsRegionalPreRead: Bool = true,
        mode: CheckMode? = nil,
        entryOrigin: EntryOrigin? = nil
    ) {
        guard let baseContext = resolvedContext ?? selectedRegionalContext ?? completedEntry?.resolvedContext else {
            return
        }
        let context: ResolvedMeasurementContext
        if let platform, platform != baseContext.context.platform {
            if baseContext.context.gameID == GameContext.genericGamingID {
                let market = remoteCatalog.map { CatalogMeasurementJourney.resolvedMarket(in: $0) } ?? "BR"
                let genericGame = CatalogMeasurementJourney.genericGamingGame(
                    market: market,
                    platform: platform,
                    declaredExternalLink: baseContext.context.declaredExternalLink,
                    localizedName: AppLocalization.string("generic_gaming.name", comment: "")
                )
                guard let resolved = resolveGameContext(genericGame, platform: platform, declaredExternalLink: baseContext.context.declaredExternalLink) else {
                    return
                }
                context = resolved
            } else {
                guard let game = availableGames.first(where: { $0.id == baseContext.context.gameID }),
                      let resolved = resolveGameContext(game, platform: platform) else {
                    return
                }
                context = resolved
            }
        } else {
            context = baseContext
        }
        selectedRegionalContext = context
        let matchedGame = availableGames.first(where: { $0.id == context.context.gameID })
        deepCheckDestination = DeepCheckDestination(
            resolvedContext: context,
            gameName: selectedGameName ?? gameName(forGameID: context.context.gameID),
            igdbArtworkCandidates: matchedGame?.igdbArtworkCandidates ?? [],
            incomingDuel: incomingDuel,
            // A varredura só continua no Check quando a região é a mesma escolhida nela.
            routeMap: routeMap?.selectedId == context.regionID ? routeMap : nil,
            regionalGate: runsRegionalPreRead ? regionalGate(for: context.context) : nil,
            mode: incomingDuel == nil ? (mode ?? preferredMode) : .complete,
            entryOrigin: incomingDuel == nil ? consumeEntryOrigin(entryOrigin, gameID: context.context.gameID) : .duel
        )
    }

    /// Todo Check passa pela pré-leitura regional (Decisão 90), só nas regiões que a regra da Decisão 177 decidir.
    /// Sem rede real (testes de interface no simulador), mede direto a rota resolvida, como antes.
    func regionalGate(for gameContext: GameContext) -> RegionalGate? {
        guard MeasurementTransportFactory.usesRealNetwork,
              !UITestFixtures.isEnabled("-ui-fixture-confirmed-region") else { return nil }
        // Sem catálogo não há como saber a região: o teste não sai, em vez de repetir a anterior.
        guard catalog.payload != nil else {
            return RegionalGate(choices: [], remember: { _ in }, plan: { _ in .unavailable })
        }
        let preferences = regionalPreferenceRepository
        let store = catalog
        let gameID = gameContext.gameID
        return RegionalGate(
            choices: store.regionChoices(gameID: gameID, language: regionLanguage),
            remember: { store.remember($0, for: gameID) },
            plan: { testChoice in
                let settingsRegion = await preferences.manualRegionID()
                guard var decision = store.regionDecision(
                    gameID: gameID, testChoice: testChoice, settingsRegion: settingsRegion
                ) else { return .unavailable }
                // Só consulta onde a pessoa está quando isso muda o resultado.
                if decision.ask, !decision.regionIds.isEmpty,
                   let position = await ApproxLocationClient.shared.playerPosition(),
                   let nearby = store.regionDecision(
                    gameID: gameID, testChoice: testChoice, settingsRegion: settingsRegion, position: position
                   ) {
                    decision = nearby
                }
                if decision.ask { return .ask }
                guard let payload = store.payload,
                      let snapshot = try? CatalogMeasurementJourney.regionalSnapshot(
                        for: gameContext,
                        in: payload,
                        regionIDs: decision.regionIds,
                        candidateProfileIds: store.candidateProfileIDs(gameID),
                        regionScopeVersion: decision.source == "confirmed" ? LagcheckCatalogStore.regionScopeVersion : nil
                      ) else { return .unavailable }
                return .measure(RegionalSnapshotRequest(
                    selection: store.regionSelection(
                        gameID: gameID, source: decision.source, testChoice: testChoice, settingsRegion: settingsRegion
                    ),
                    snapshot: snapshot, manualRegionID: nil
                ))
            }
        )
    }

    /// Origem do teste (analytics): a explícita; senão o lembrete pendente do mesmo jogo; senão a aba atual.
    func consumeEntryOrigin(_ explicit: EntryOrigin?, gameID: String) -> EntryOrigin {
        let reminded = reminderEntryGameID
        reminderEntryGameID = nil
        if let explicit { return explicit }
        if reminded == gameID { return .reminder }
        return selectedTab == .games ? .game : .home
    }

    func back() {
        Task { @MainActor in
            if let session = await coordinator.currentSession() {
                await coordinator.cancel(id: session.id)
                presentation = .cancelled(.userInitiated)
            } else { presentation = .context }
        }
    }

    func awaitTerminalState() async {
        while true {
            if let progress = await coordinator.measurementProgress() { partialSamples = progress.receivedSamples }
            let state = await coordinator.sessionState()
            let next = QuickCheckPresentationMapper.map(state)
            if next != .measuring {
                if case let .completed(_, _, entry?) = state {
                    completedEntry = entry
                    partialSamples = await coordinator.completedProbeSamples()
                    await loadHistory()

                    // Decisão 75 (Fase 2 / Item 6): Gravação do snapshot real para Widgets iOS 17
                    if let verdict = entry.readinessVerdict, verdict != .inconclusive,
                       let metrics = entry.result?.metrics,
                       let p50 = metrics.p50Milliseconds, p50 > 0 {
                        let name = gameName(for: entry)
                        let isPt = AppLocalization.locale.identifier.lowercased().hasPrefix("pt")
                        let region = GlobalProbeRegistry.friendlyLabel(for: entry.resolvedContext.regionID, isPortuguese: isPt)
                        let widgetSnapshot = WidgetTelemetrySnapshot(
                            gameID: entry.resolvedContext.context.gameID,
                            gameName: name,
                            regionLabel: region,
                            verdict: verdict,
                            rttMedianMs: p50,
                            jitterMs: metrics.jitterMilliseconds,
                            packetLossPercentage: metrics.packetLossPercentage,
                            bufferbloatGrade: entry.deepCheck?.metrics.loadImpact?.bufferbloatGrade.rawValue,
                            platform: entry.resolvedContext.context.platform,
                            declaredExternalLink: entry.resolvedContext.context.declaredExternalLink,
                            capturedAt: Date()
                        )
                        let candidates = availableGames.first(where: { $0.id == entry.resolvedContext.context.gameID })?.igdbArtworkCandidates ?? []
                        await WidgetArtworkSnapshotWriter.saveArtwork(
                            forGameID: entry.resolvedContext.context.gameID,
                            candidates: candidates
                        )
                        SharedAppGroupStore.shared.saveLatestSnapshot(widgetSnapshot)
                        WidgetArtworkSnapshotWriter.refreshWidget()
                    } else {
                        // Um novo resultado inconclusivo nunca reutiliza telemetria anterior como se fosse atual.
                        SharedAppGroupStore.shared.clearSnapshot()
                        WidgetArtworkSnapshotWriter.refreshWidget()
                    }


                }
                presentation = next
                return
            }
            try? await Task.sleep(for: .milliseconds(100))

        }
    }

    func loadHistory() async {
        guard !usesUIFixture else { return }
        history = (try? await historyRepository.loadHistory()) ?? []
    }

    func retryFromHistory(_ entry: MeasurementHistoryEntry) {
        selectedTab = .home
        if entry.resolvedContext.context.gameID == GameContext.genericGamingID {
            selectedGameID = nil
            startGeneralGamingCheckDirectly(entryOrigin: .history)
            return
        }
        selectedGameID = entry.resolvedContext.context.gameID
        if let game = availableGames.first(where: { $0.id == entry.resolvedContext.context.gameID }) {
            startCheckDirectly(for: game, entryOrigin: .history)
        } else {
            startGeneralGamingCheckDirectly(entryOrigin: .history)
        }
    }

    func gameName(for entry: MeasurementHistoryEntry) -> String { gameName(forGameID: entry.resolvedContext.context.gameID) }
    func gameName(forGameID gameID: String) -> String {
        if gameID == GameContext.genericGamingID {
            return AppLocalization.string("generic_gaming.name", comment: "")
        }
        return availableGames.first(where: { $0.id == gameID })?.name ?? AppLocalization.string("game.unknown", comment: "")
    }

    func deleteHistory() async throws {
        try await historyRepository.deleteAll()
        await loadHistory()
    }

    func loadRegionalPreference() async { manualRegionID = await regionalPreferenceRepository.manualRegionID() }
    func selectRegionPreference(_ candidate: RegionalReferenceCandidate) {
        let newValue = candidate.id == RegionalPreferenceIdentifiers.automatic ? nil : candidate.id
        manualRegionID = newValue
        Task { await regionalPreferenceRepository.setManualRegionID(newValue) }
    }
}
