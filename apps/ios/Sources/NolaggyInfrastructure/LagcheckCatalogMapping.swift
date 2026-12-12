import Foundation
import LagCheckEngine
import NolaggyDomain

/// Continente do seletor, com as regiões dele.
public struct LagcheckRegionGroup: Decodable, Equatable, Sendable {
    public let area: String
    public let name: String
    public let regionIds: [String]

    public static func group(_ regionIDs: [String], language: String) -> [LagcheckRegionGroup] {
        guard let data = try? JSONEncoder().encode(regionIDs), let text = String(data: data, encoding: .utf8) else { return [] }
        let response = LagCheckEngine.shared.regionGroups(regionIdsJson: text, language: language)
        return (try? JSONDecoder().decode([LagcheckRegionGroup].self, from: Data(response.utf8))) ?? []
    }
}

/// Decisão da regra compartilhada `game-region-scope-4`.
public struct LagcheckRegionDecision: Decodable, Equatable, Sendable {
    public let ask: Bool
    public let regionIds: [String]
    public let source: String
}

/// Converte um `LagcheckCatalogSnapshot` em `RemoteCatalogPayload` (schema v3) e expõe
/// metadados auxiliares do catálogo remoto v2 sem alterar os tipos de medição existentes.
public struct LagcheckCatalogMapping: Sendable {
    public static let defaultMarket = "BR"
    public static let defaultFallbackRegionID = "sa-east-1"
    public static let defaultPrecisionKey = "regionalReference"

    public let snapshot: LagcheckCatalogSnapshot
    private let gamesByID: [String: LagcheckCatalogGame]

    public init(snapshot: LagcheckCatalogSnapshot) {
        self.snapshot = snapshot
        self.gamesByID = Dictionary(
            snapshot.games.map { ($0.id, $0) },
            uniquingKeysWith: { first, _ in first }
        )
    }

    /// Converte o snapshot para o `RemoteCatalogPayload` de schema v3 aceito por `RemoteCatalogVerifier`.
    public func makeRemoteCatalogPayload() -> RemoteCatalogPayload {
        var seenGameIDs = Set<String>()
        let mappedGames: [RemoteCatalogGame] = snapshot.games.compactMap { game in
            guard seenGameIDs.insert(game.id).inserted,
                  let primaryProfileID = game.profileIds.first else {
                return nil
            }
            let platforms = Set(game.platformKeys.compactMap(Platform.init(rawValue:)))
            guard !platforms.isEmpty else {
                return nil
            }

            let route = RemoteCatalogRoute(
                id: "\(game.id)-aws",
                kind: .awsFallback,
                status: .active,
                regionID: Self.defaultFallbackRegionID,
                destination: nil,
                strategy: .genericRegion,
                confidence: .medium,
                precisionKey: Self.defaultPrecisionKey,
                validUntil: nil,
                selection: nil
            )

            let context = RemoteCatalogGameContext(
                market: Self.defaultMarket,
                platforms: platforms,
                profileID: primaryProfileID,
                availability: .available,
                measurement: nil,
                routes: [route]
            )

            return RemoteCatalogGame(
                id: game.id,
                name: game.name,
                contexts: [context],
                artwork: nil,
                rating: nil,
                igdb: nil
            )
        }

        return RemoteCatalogPayload(
            schemaVersion: RemoteCatalogVerifier.routedCatalogSchemaVersion,
            catalogVersion: "remote-\(snapshot.revision)",
            profiles: snapshot.profiles,
            regions: snapshot.beacons,
            games: mappedGames,
            assetBaseURL: nil
        )
    }

    /// Perfis candidatos do jogo quando houver mais de um perfil (Decisão 160).
    /// Retorna `nil` quando o jogo não existe ou tem apenas um perfil válido.
    public func candidateProfileIDs(_ gameID: String) -> Set<QualityProfileID>? {
        guard let game = gamesByID[gameID] else {
            return nil
        }
        let candidates = Set(game.profileIds.compactMap(QualityProfileID.init(rawValue:)))
        return candidates.count > 1 ? candidates : nil
    }

    public func coverURL(_ gameID: String) -> URL? {
        gamesByID[gameID]?.coverUrl.flatMap { URL(string: $0) }
    }

    public func wideURL(_ gameID: String) -> URL? {
        gamesByID[gameID]?.wideUrl.flatMap { URL(string: $0) }
    }

    public func category(_ gameID: String) -> String? {
        gamesByID[gameID]?.category
    }

    public func confirmedRegions(_ gameID: String) -> [String] {
        gamesByID[gameID]?.confirmedRegions ?? []
    }

    public func suggestedRegions(_ gameID: String) -> [String] {
        gamesByID[gameID]?.suggestedRegions ?? []
    }

    public func manualRegion(_ gameID: String) -> Bool {
        gamesByID[gameID]?.manualRegion ?? false
    }

    /// Escolha do teste > Ajustes > região confirmada > lembrada por jogo > servidor conhecido no continente
    /// da pessoa (`position`) > perguntar.
    /// A conexão geral não é um jogo: sem escolha, mede todos os pontos de referência.
    public func regionDecision(
        gameID: String,
        testChoice: String?,
        settingsRegion: String?,
        remembered: String?,
        position: (lat: Double, lon: Double)? = nil
    ) -> LagcheckRegionDecision? {
        let available = snapshot.beacons.map(\.id)
        let generic = gameID == GameContext.genericGamingID
        guard generic || gamesByID[gameID] != nil else { return nil }
        let request: [String: Any] = [
            "testChoice": testChoice ?? NSNull(),
            "settingsRegion": settingsRegion ?? NSNull(),
            "confirmed": confirmedRegions(gameID),
            "suggested": suggestedRegions(gameID),
            "remembered": remembered ?? NSNull(),
            "available": available,
            "lat": position.map { $0.lat as Any } ?? NSNull(),
            "lon": position.map { $0.lon as Any } ?? NSNull()
        ]
        guard let data = try? JSONSerialization.data(withJSONObject: request),
              let text = String(data: data, encoding: .utf8),
              let decoded = try? JSONDecoder().decode(
                LagcheckRegionDecision.self,
                from: Data(LagCheckEngine.shared.decideRegion(requestJson: text).utf8)
              ) else { return nil }
        if generic && decoded.ask {
            return LagcheckRegionDecision(ask: false, regionIds: available, source: decoded.source)
        }
        return decoded
    }
}

public extension LagcheckCatalogSnapshot {
    func toRemoteCatalogPayload() -> RemoteCatalogPayload {
        LagcheckCatalogMapping(snapshot: self).makeRemoteCatalogPayload()
    }

    func candidateProfileIDs(_ gameID: String) -> Set<QualityProfileID>? {
        LagcheckCatalogMapping(snapshot: self).candidateProfileIDs(gameID)
    }

    func coverURL(_ gameID: String) -> URL? {
        LagcheckCatalogMapping(snapshot: self).coverURL(gameID)
    }

    func wideURL(_ gameID: String) -> URL? {
        LagcheckCatalogMapping(snapshot: self).wideURL(gameID)
    }

    func category(_ gameID: String) -> String? {
        LagcheckCatalogMapping(snapshot: self).category(gameID)
    }

    func confirmedRegions(_ gameID: String) -> [String] {
        LagcheckCatalogMapping(snapshot: self).confirmedRegions(gameID)
    }

    func suggestedRegions(_ gameID: String) -> [String] {
        LagcheckCatalogMapping(snapshot: self).suggestedRegions(gameID)
    }
}
