import Foundation
import NolaggyApplication
import NolaggyDomain
import NolaggyInfrastructure

/// Opção do seletor de região (antes e durante o teste).
struct RegionChoice: Identifiable, Equatable {
    let id: String
    let label: String
    /// Continente; nil = destaque no topo.
    var group: String?
}

/// Decisão 177: o único catálogo é o remoto, com cache persistido de 24 h. O app não leva lista de jogos.
@MainActor
final class LagcheckCatalogStore: ObservableObject {
    static let suggestedChoiceID = "suggested"
    static let regionScopeVersion = "game-region-scope-3"

    @Published private(set) var payload: RemoteCatalogPayload?
    @Published private(set) var games: [CatalogMeasurementJourney.Game] = []
    /// Sem cache e sem resposta: a tela de Jogos mostra o erro com "tentar de novo".
    @Published private(set) var failed = false

    private let repository: LagcheckCatalogRepository
    private var mapping: LagcheckCatalogMapping?
    private var searchTask: Task<Void, Never>?
    private var loadingMore = false

    init(repository: LagcheckCatalogRepository = LagcheckCatalogStore.defaultRepository()) {
        self.repository = repository
    }

    nonisolated static func defaultRepository() -> LagcheckCatalogRepository {
        #if DEBUG
        // Só no Debug: apontar para um catálogo local de teste.
        if let text = ProcessInfo.processInfo.environment["LAGCHECK_CATALOG_BASE_URL"], let url = URL(string: text) {
            return LagcheckCatalogRepository(baseURL: url)
        }
        #endif
        return LagcheckCatalogRepository()
    }

    /// Cache primeiro (mesmo vencido), depois a rota remota quando passaram 24 h.
    func load(pinnedIDs: [String], force: Bool = false) async {
        if let cached = await repository.snapshot() { apply(cached) }
        if let fresh = await repository.refresh(pinnedIDs: pinnedIDs, force: force) {
            apply(fresh)
        } else {
            failed = payload == nil
        }
    }

    func retry(pinnedIDs: [String]) {
        failed = false
        Task { await load(pinnedIDs: pinnedIDs, force: true) }
    }

    /// Busca no servidor: o que for achado entra na lista e a tela filtra como sempre.
    func search(_ query: String) {
        searchTask?.cancel()
        guard query.trimmingCharacters(in: .whitespacesAndNewlines).count >= 2 else { return }
        searchTask = Task {
            try? await Task.sleep(for: .milliseconds(350))
            guard !Task.isCancelled, let found = await repository.search(query) else { return }
            apply(found)
        }
    }

    func loadMore() {
        guard !loadingMore else { return }
        loadingMore = true
        Task {
            if let more = await repository.loadMore() { apply(more) }
            loadingMore = false
        }
    }

    func apply(_ snapshot: LagcheckCatalogSnapshot) {
        let mapping = LagcheckCatalogMapping(snapshot: snapshot)
        self.mapping = mapping
        let payload = mapping.makeRemoteCatalogPayload()
        let platforms = Dictionary(
            payload.games.map { ($0.id, $0.contexts.first?.platforms ?? []) },
            uniquingKeysWith: { first, _ in first }
        )
        games = snapshot.games.compactMap { game in
            guard let available = platforms[game.id],
                  let platform = [Platform.iphone, .playstation, .xbox, .nintendo, .pc].first(where: available.contains),
                  let profile = game.profileIds.first.flatMap(QualityProfileID.init(rawValue:)) else { return nil }
            return CatalogMeasurementJourney.Game(
                id: game.id,
                name: game.name,
                context: GameContext(gameID: game.id, market: LagcheckCatalogMapping.defaultMarket, platform: platform),
                profileID: profile,
                igdbArtworkCandidates: game.coverUrl.map { [RemoteCatalogArtworkCandidate(source: "igdb", url: $0)] } ?? [],
                wideArtworkCandidates: game.wideUrl.map { [RemoteCatalogArtworkCandidate(source: "igdb", url: $0)] } ?? []
            )
        }
        self.payload = payload
        failed = false
    }

    // MARK: - Região

    func candidateProfileIDs(_ gameID: String) -> Set<QualityProfileID>? { mapping?.candidateProfileIDs(gameID) }

    func rememberedRegion(_ gameID: String) -> String? {
        UserDefaults.standard.string(forKey: "lagcheck.region.\(gameID)")
    }

    func remember(_ choiceID: String, for gameID: String) {
        guard gameID != GameContext.genericGamingID else { return }
        UserDefaults.standard.set(choiceID, forKey: "lagcheck.region.\(gameID)")
    }

    func regionDecision(
        gameID: String, testChoice: String?, settingsRegion: String?, position: (lat: Double, lon: Double)? = nil
    ) -> LagcheckRegionDecision? {
        mapping?.regionDecision(
            gameID: gameID, testChoice: testChoice, settingsRegion: settingsRegion,
            remembered: rememberedRegion(gameID), position: position
        )
    }

    /// `region_selection` da decisão tomada por `regionDecision` (só analytics).
    func regionSelection(gameID: String, source: String, testChoice: String?, settingsRegion: String?) -> String {
        RegionSelectionOrigin.classify(
            source: source, testChoice: testChoice, settingsRegion: settingsRegion,
            remembered: rememberedRegion(gameID),
            available: payload?.regions.map(\.id) ?? [],
            suggested: mapping?.suggestedRegions(gameID) ?? []
        )
    }

    /// Sugerida (quando há estimativa que pode ser sugerida) e depois as regiões por continente.
    func regionChoices(gameID: String, language: String) -> [RegionChoice] {
        guard let payload else { return [] }
        let suggest = !(mapping?.suggestedRegions(gameID) ?? []).isEmpty && mapping?.manualRegion(gameID) != true
        let head = suggest ? [
            RegionChoice(id: Self.suggestedChoiceID, label: AppLocalization.string("region.choose.suggested", comment: ""))
        ] : []
        let labels = Dictionary(payload.regions.map { ($0.id, $0.label[language] ?? $0.id) }, uniquingKeysWith: { first, _ in first })
        return head + LagcheckRegionGroup.group(payload.regions.map(\.id), language: language).flatMap { group in
            group.regionIds.map { RegionChoice(id: $0, label: labels[$0] ?? $0, group: group.name) }
        }
    }
}
