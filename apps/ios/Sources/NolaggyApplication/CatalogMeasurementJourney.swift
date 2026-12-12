import Foundation
import NolaggyDomain

/// A única porta da aplicação entre um catálogo já validado e uma medição.
/// Descoberta e seleção nunca expõem JSON, host ou porta para a interface.
public enum CatalogMeasurementJourney {
    public struct Game: Hashable, Sendable, Identifiable {
        public let id: String
        public let name: String
        public let context: GameContext
        public let profileID: QualityProfileID
        /// Referência já validada no payload assinado. A UI não a transforma
        /// diretamente em URL nem renderiza bytes antes da conferência do hash.
        public let artwork: RemoteCatalogArtwork?
        public let assetBaseURL: String?
        /// Decisão 159 (só Android e iOS): capa oficial em cascata (IGDB → Steam →
        /// Apple), sem verificação de hash — exclusiva de jogos achados via busca
        /// IGDB ao vivo (Decisão 160). Vazio para jogos do catálogo curado.
        public let igdbArtworkCandidates: [RemoteCatalogArtworkCandidate]
        /// Arte horizontal do catálogo, para os espaços largos.
        public let wideArtworkCandidates: [RemoteCatalogArtworkCandidate]

        public init(
            id: String,
            name: String,
            context: GameContext,
            profileID: QualityProfileID,
            artwork: RemoteCatalogArtwork? = nil,
            assetBaseURL: String? = nil,
            igdbArtworkCandidates: [RemoteCatalogArtworkCandidate] = [],
            wideArtworkCandidates: [RemoteCatalogArtworkCandidate] = []
        ) {
            self.id = id
            self.name = name
            self.context = context
            self.profileID = profileID
            self.artwork = artwork
            self.assetBaseURL = assetBaseURL
            self.igdbArtworkCandidates = igdbArtworkCandidates
            self.wideArtworkCandidates = wideArtworkCandidates
        }
    }

    public static func genericGamingGame(
        market: String,
        platform: Platform = .iphone,
        declaredExternalLink: ExternalEquipmentLink? = nil,
        localizedName: String = "Conexão Geral"
    ) -> Game {
        let context = GameContext.genericGaming(
            market: market,
            platform: platform,
            declaredExternalLink: declaredExternalLink
        )
        return Game(
            id: GameContext.genericGamingID,
            name: localizedName,
            context: context,
            profileID: .battleRoyaleCompetitive,
            artwork: nil,
            assetBaseURL: nil
        )
    }

    public enum Error: Swift.Error, Equatable, Sendable {
        case unavailableContext
    }

    public static func resolvedMarket(
        in payload: RemoteCatalogPayload,
        preferred: String? = nil
    ) -> String {
        let systemRegion = preferred ?? Locale.current.region?.identifier ?? "US"
        let upper = systemRegion.uppercased()
        let availableMarkets = Set(payload.games.flatMap { $0.contexts.map { $0.market.uppercased() } })
        if availableMarkets.contains(upper) {
            return upper
        }
        if availableMarkets.contains("US") {
            return "US"
        }
        if availableMarkets.contains("BR") {
            return "BR"
        }
        return availableMarkets.first ?? "BR"
    }

    public static func availableGames(
        in payload: RemoteCatalogPayload,
        market: String,
        platform: Platform
    ) -> [Game] {
        payload.games.compactMap { game in
            let context = GameContext(gameID: game.id, market: market, platform: platform)
            guard case let .available(resolved) = try? RemoteCatalogVerifier.resolve(context, in: payload) else { return nil }
            return Game(
                id: game.id,
                name: game.name,
                context: context,
                profileID: resolved.profileID,
                artwork: game.artwork,
                assetBaseURL: payload.assetBaseURL
            )
        }
    }

    /// Candidatos da pré-leitura: só as regiões que a regra `game-region-scope-3` devolveu (Decisão 177).
    public static func regionalSnapshot(
        for context: GameContext,
        in payload: RemoteCatalogPayload,
        regionIDs: [String],
        candidateProfileIds: Set<QualityProfileID>? = nil,
        regionScopeVersion: String? = nil
    ) throws -> RegionalSelectionSnapshot {
        guard case let .available(base) = try RemoteCatalogVerifier.resolve(context, in: payload) else {
            throw Error.unavailableContext
        }
        let candidates = try payload.regions.filter { regionIDs.contains($0.id) }.map { region in
            try RegionalSelectionCandidate(resolvedContext: ResolvedMeasurementContext(
                context: context,
                catalogVersion: payload.catalogVersion,
                profileID: base.profileID,
                candidateProfileIds: candidateProfileIds,
                profileRuleVersion: base.profileRuleVersion,
                regionID: region.id,
                destination: region.probe,
                strategy: .genericRegion,
                confidence: .medium,
                precisionKey: "regionalReference",
                regionScopeVersion: regionScopeVersion
            ), priority: 0)
        }
        return try RegionalSelectionSnapshot(
            catalogVersion: payload.catalogVersion,
            context: context,
            candidates: candidates
        )
    }

    public static func viewSnapshot(
        from snapshot: RegionalSelectionSnapshot,
        in payload: RemoteCatalogPayload,
        localeIdentifier: String = Locale.current.identifier
    ) -> RegionalSelectionViewSnapshot {
        let lower = localeIdentifier.lowercased()
        let language: String
        if lower.hasPrefix("pt") {
            language = "pt-BR"
        } else if lower.hasPrefix("es") {
            language = "es"
        } else {
            language = "en"
        }
        return RegionalSelectionViewSnapshot(
            catalogVersion: snapshot.catalogVersion,
            candidates: snapshot.candidates.map { candidate in
                let label = payload.regions.first(where: { $0.id == candidate.regionID })?.label[language]
                    ?? GlobalProbeRegistry.friendlyLabel(for: candidate.regionID, languageCode: language)
                return .init(
                    regionID: candidate.regionID,
                    label: label,
                    priority: candidate.priority,
                    resolvedContext: candidate.resolvedContext
                )
            }
        )
    }
}

/// Porta para a pré-validação de uma rota própria. A implementação de rede só
/// recebe um candidato que já veio do catálogo assinado; ela não descobre nem
/// percorre outros hosts.
public protocol GameRoutePreflighting: Sendable {
    func validates(candidate: ResolvedMeasurementContext, identity: RemoteCatalogRouteIdentity) async -> Bool
}

/// Resolve a rota de uma medição sem expor servidores na UI. Para catálogo v3
/// tenta apenas candidatos Steam A2S que o app tem driver para validar; todo
/// timeout, identidade divergente e protocolo sem driver volta ao fallback AWS
/// já assinado. O score continua sendo calculado pela sessão normal.
public enum AutomaticGameRouteResolver {
    public static func resolve(
        _ context: GameContext,
        in payload: RemoteCatalogPayload,
        preflighting preflight: any GameRoutePreflighting,
        now: Date = Date()
    ) async throws -> ResolvedMeasurementContext? {
        guard let plan = try RemoteCatalogVerifier.automaticRoutePlan(context, in: payload, now: now) else {
            guard case let .available(resolved) = try RemoteCatalogVerifier.resolve(context, in: payload) else {
                return nil
            }
            return resolved
        }
        for candidate in plan.ownedCandidates where candidate.context.destination.protocolKind == .steamA2S {
            if await preflight.validates(candidate: candidate.context, identity: candidate.identity) {
                return candidate.context
            }
        }
        return plan.fallback
    }
}
