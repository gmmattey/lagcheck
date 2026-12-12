import Foundation

/// Estratégia que qualifica a proximidade entre o alvo de probe e o jogo.
/// `genericRegion` não autoriza tratar o RTT como ping oficial do jogo.
public enum MeasurementStrategy: String, Codable, CaseIterable, Hashable, Sendable {
    case genericRegion
    case dedicatedServer
}

public enum MeasurementConfidence: String, Codable, CaseIterable, Hashable, Sendable {
    case medium
    case high
}

/// Protocolo declarado pelo catálogo para a rota que será efetivamente medida.
///
/// A porta não identifica o protocolo: destinos futuros podem usar portas não
/// canônicas e uma porta conhecida não transforma um host desconhecido em um
/// beacon válido. A sessão deve receber este valor do contexto assinado.
public enum ProbeProtocolKind: String, Codable, CaseIterable, Hashable, Sendable {
    case gameLiftPing
    case playFabQoS
    case steamA2S
}

public enum QualityProfileID: String, Codable, CaseIterable, Hashable, Sendable {
    case battleRoyaleCompetitive = "BATTLE_ROYALE_COMPETITIVE"
    case mobileRealtime = "MOBILE_REALTIME"
    case casualRealtime = "CASUAL_REALTIME"
}

public struct ProbeDestination: Codable, Hashable, Sendable {
    public let host: String
    public let port: UInt16
    public let protocolKind: ProbeProtocolKind

    public init(
        host: String,
        port: UInt16,
        protocolKind: ProbeProtocolKind = .gameLiftPing
    ) throws {
        guard Self.isValidHost(host) else {
            throw CatalogValidationError.invalidProbeHost
        }
        guard port > 0 else {
            throw CatalogValidationError.invalidProbePort
        }
        self.host = host
        self.port = port
        self.protocolKind = protocolKind
    }

    private enum CodingKeys: String, CodingKey {
        case host
        case port
        case protocolKind
    }

    /// Catálogos já assinados antes do campo existir representam somente os
    /// beacons GameLift homologados. A compatibilidade se limita a esses
    /// envelopes; novos destinos precisam declarar o protocolo explicitamente.
    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        try self.init(
            host: container.decode(String.self, forKey: .host),
            port: container.decode(UInt16.self, forKey: .port),
            protocolKind: try container.decodeIfPresent(ProbeProtocolKind.self, forKey: .protocolKind) ?? .gameLiftPing
        )
    }

    private static func isValidHost(_ host: String) -> Bool {
        guard !host.isEmpty, host.count <= 253, host == host.lowercased() else { return false }
        return host.split(separator: ".", omittingEmptySubsequences: false).allSatisfy { label in
            guard !label.isEmpty, label.count <= 63,
                  label.first != "-", label.last != "-" else { return false }
            return label.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-") }
        }
    }
}

public struct CatalogRegion: Codable, Hashable, Sendable {
    public let id: String
    public let destination: ProbeDestination

    public init(id: String, destination: ProbeDestination) throws {
        guard Self.isValidIdentifier(id) else {
            throw CatalogValidationError.invalidRegionID
        }
        self.id = id
        self.destination = destination
    }

    private static func isValidIdentifier(_ identifier: String) -> Bool {
        guard !identifier.isEmpty else { return false }
        return identifier.allSatisfy { $0.isASCII && ($0.isLowercase || $0.isNumber || $0 == "-") }
    }
}

public struct PilotCatalog: Sendable, Equatable {
    public let version: String
    public let regions: [CatalogRegion]
    public let games: [CatalogGame]

    public init(version: String, regions: [CatalogRegion], games: [CatalogGame]) throws {
        guard !version.isEmpty else { throw CatalogValidationError.invalidCatalogVersion }
        guard !regions.isEmpty else { throw CatalogValidationError.missingRegion }
        guard Set(regions.map(\.id)).count == regions.count else { throw CatalogValidationError.duplicateRegionID }
        guard Set(games.map(\.id)).count == games.count else { throw CatalogValidationError.duplicateGameID }
        guard games.allSatisfy({ game in regions.contains(where: { $0.id == game.primaryRegionID }) }) else {
            throw CatalogValidationError.unknownPrimaryRegion
        }
        self.version = version
        self.regions = regions
        self.games = games
    }

    /// O único catálogo liberado para o piloto. O endpoint é uma referência regional AWS,
    /// não um servidor oficial do Fortnite.
    public static let pilotBase: PilotCatalog = {
        let destination = try! ProbeDestination(host: "gamelift-ping.sa-east-1.api.aws", port: 7770)
        let region = try! CatalogRegion(id: "sa-east-1", destination: destination)
        let game = try! CatalogGame(
            id: "fortnite",
            market: "BR",
            supportedPlatforms: [.iphone],
            profileID: .battleRoyaleCompetitive,
            primaryRegionID: region.id,
            strategy: .genericRegion,
            confidence: .medium
        )
        return try! PilotCatalog(version: "pilot-2026.09.08.1", regions: [region], games: [game])
    }()

    public func resolve(_ context: GameContext) throws -> ResolvedMeasurementContext {
        try context.validateStructure()
        guard let game = games.first(where: { $0.id == context.gameID }) else {
            throw CatalogValidationError.unsupportedGame
        }
        guard game.market == context.market else {
            throw CatalogValidationError.unsupportedMarket
        }
        guard game.supportedPlatforms.contains(context.platform) else {
            throw CatalogValidationError.unsupportedPlatform
        }
        guard let region = regions.first(where: { $0.id == game.primaryRegionID }) else {
            throw CatalogValidationError.unknownPrimaryRegion
        }

        return ResolvedMeasurementContext(
            context: context,
            catalogVersion: version,
            profileID: game.profileID,
            regionID: region.id,
            destination: region.destination,
            strategy: game.strategy,
            confidence: game.confidence
        )
    }
}

public struct CatalogGame: Codable, Hashable, Sendable {
    public let id: String
    public let market: String
    public let supportedPlatforms: Set<Platform>
    public let profileID: QualityProfileID
    public let primaryRegionID: String
    public let strategy: MeasurementStrategy
    public let confidence: MeasurementConfidence

    public init(
        id: String,
        market: String,
        supportedPlatforms: Set<Platform>,
        profileID: QualityProfileID,
        primaryRegionID: String,
        strategy: MeasurementStrategy,
        confidence: MeasurementConfidence
    ) throws {
        guard !id.isEmpty, id == id.lowercased() else { throw CatalogValidationError.invalidGameID }
        guard market.count == 2, market == market.uppercased(), market.allSatisfy(\.isLetter) else {
            throw CatalogValidationError.invalidMarket
        }
        guard !supportedPlatforms.isEmpty else { throw CatalogValidationError.missingSupportedPlatform }
        self.id = id
        self.market = market
        self.supportedPlatforms = supportedPlatforms
        self.profileID = profileID
        self.primaryRegionID = primaryRegionID
        self.strategy = strategy
        self.confidence = confidence
    }
}

public struct ResolvedMeasurementContext: Codable, Hashable, Sendable {
    public let context: GameContext
    public let catalogVersion: String
    public let profileID: QualityProfileID
    /// Perfis concorrentes devolvidos pela classificação automática. Quando
    /// existe, o veredito precisa usar o pior resultado entre eles.
    public let candidateProfileIds: Set<QualityProfileID>?
    public let profileRuleVersion: String
    public let regionID: String
    public let destination: ProbeDestination
    public let strategy: MeasurementStrategy
    public let confidence: MeasurementConfidence
    public let precisionKey: String
    /// Identifica a rota exata assinada que gerou esta medição. Nil é legado.
    public let routeID: String?
    public let routeKind: MeasurementRouteKind?
    /// Candidato próprio efetivamente escolhido pela pré-validação automática.
    /// Nil preserva snapshots legados e medições AWS sem candidato dedicado.
    public let candidateID: String?
    /// Interface efetivamente observada no iPhone durante a medição.
    /// Nil em um snapshot novo significa que a medição ainda não a registrou;
    /// nil com `connectionFactsVersion == nil` identifica um snapshot legado.
    public let observedPhoneNetwork: NetworkKind?
    /// Presente somente após a separação entre a declaração do equipamento e
    /// a interface observada no iPhone. Snapshots anteriores não têm esse fato.
    public let connectionFactsVersion: Int?
    /// Decisão 175: versão do escopo regional (`GameRegionScope.version`) quando a região veio da lista de servidores
    /// do jogo com fonte oficial. Nil = região é só referência de rota, nunca "servidor do jogo" (e snapshots legados).
    public let regionScopeVersion: String?

    /// Protocolo que a sessão deve usar. Ele é carregado do destino assinado e
    /// nunca deduzido a partir da porta.
    public var probeProtocol: ProbeProtocolKind { destination.protocolKind }

    public init(
        context: GameContext,
        catalogVersion: String,
        profileID: QualityProfileID,
        candidateProfileIds: Set<QualityProfileID>? = nil,
        profileRuleVersion: String? = nil,
        regionID: String,
        destination: ProbeDestination,
        strategy: MeasurementStrategy,
        confidence: MeasurementConfidence,
        precisionKey: String = "regionalReference",
        routeID: String? = nil,
        routeKind: MeasurementRouteKind? = nil,
        candidateID: String? = nil,
        observedPhoneNetwork: NetworkKind? = nil,
        connectionFactsVersion: Int? = 1,
        regionScopeVersion: String? = nil
    ) {
        self.context = context
        self.catalogVersion = catalogVersion
        self.profileID = profileID
        self.candidateProfileIds = candidateProfileIds
        self.profileRuleVersion = profileRuleVersion ?? catalogVersion
        self.regionID = regionID
        self.destination = destination
        self.strategy = strategy
        self.confidence = confidence
        self.precisionKey = precisionKey
        self.routeID = routeID
        self.routeKind = routeKind
        self.candidateID = candidateID
        self.observedPhoneNetwork = observedPhoneNetwork
        self.connectionFactsVersion = connectionFactsVersion
        self.regionScopeVersion = regionScopeVersion
    }

    /// Marca este contexto como região do escopo oficial do jogo (Decisão 175).
    public func withRegionScope(_ version: String) -> ResolvedMeasurementContext {
        ResolvedMeasurementContext(
            context: context,
            catalogVersion: catalogVersion,
            profileID: profileID,
            candidateProfileIds: candidateProfileIds,
            profileRuleVersion: profileRuleVersion,
            regionID: regionID,
            destination: destination,
            strategy: strategy,
            confidence: confidence,
            precisionKey: precisionKey,
            routeID: routeID,
            routeKind: routeKind,
            candidateID: candidateID,
            observedPhoneNetwork: observedPhoneNetwork,
            connectionFactsVersion: connectionFactsVersion,
            regionScopeVersion: version
        )
    }

    /// Anexa o fato medido do iPhone sem alterar a declaração do equipamento externo.
    public func withObservedPhoneNetwork(_ network: NetworkKind) -> ResolvedMeasurementContext {
        return ResolvedMeasurementContext(
            context: context,
            catalogVersion: catalogVersion,
            profileID: profileID,
            candidateProfileIds: candidateProfileIds,
            profileRuleVersion: profileRuleVersion,
            regionID: regionID,
            destination: destination,
            strategy: strategy,
            confidence: confidence,
            precisionKey: precisionKey,
            routeID: routeID,
            routeKind: routeKind,
            candidateID: candidateID,
            observedPhoneNetwork: network,
            connectionFactsVersion: connectionFactsVersion ?? 1,
            regionScopeVersion: regionScopeVersion
        )
    }

    /// Um snapshot só permite comparação de conexão quando nasceu depois da
    /// separação e contém a interface realmente medida no iPhone.
    public var hasCompleteConnectionFacts: Bool {
        connectionFactsVersion != nil && observedPhoneNetwork != nil
    }
}

public enum CatalogValidationError: Error, Equatable, Sendable {
    case invalidCatalogVersion
    case invalidGameID
    case invalidMarket
    case invalidRegionID
    case invalidProbeHost
    case invalidProbePort
    case missingRegion
    case missingSupportedPlatform
    case duplicateRegionID
    case duplicateGameID
    case unknownPrimaryRegion
    case externalEquipmentLinkNotApplicable
    case unsupportedGame
    case unsupportedMarket
    case unsupportedPlatform
}
