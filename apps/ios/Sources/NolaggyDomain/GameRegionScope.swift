import Foundation

/// Decisão 177 (refina a 175), regra `game-region-scope-2`: em quais REGIÕES o jogo tem servidor.
///
/// Todo jogo online tem servidor. O mapa é por região (nunca servidor exato da partida nem IP) e vem da fonte única
/// `shared/catalog/game-server-regions.json`, copiada byte a byte para Android, iOS e site. O Check e o Rápido só
/// sondam as regiões do jogo e vale a mais próxima do jogador entre elas (`regional-selection-1`).
///
/// - `official`: o jogo/publisher publica as regiões (`sourceUrl` + `checkedOn`); `exact` quando nomeia cidade/país.
/// - `publisher-group`: sem fonte pública, vale o grupo da macrorregião da infra do publisher; a tela diz "estimativa".
///
/// A escolha manual de região em Ajustes continua sendo override (Decisão 22). Não altera score, veredito nem a
/// regra de seleção: só reduz as regiões candidatas. Espelho de `GameRegionScope.kt` e `game-region-scope.ts`.
public enum RegionBasis: String, Codable, Equatable, Sendable {
    case official
    case publisherGroup = "publisher-group"
}

public struct GameRegionEntry: Codable, Equatable, Sendable {
    public let gameId: String
    public let name: String?
    public let regionIds: [String]
    public let exact: Bool
    public let basis: RegionBasis
    public let groupLabel: String?
    public let publisher: String?
    public let sourceUrl: String?
    public let checkedOn: String
    public let evidence: String?
    public let note: String?
}

public struct GameRegionFallback: Codable, Equatable, Sendable {
    public let basis: RegionBasis
    public let groupLabel: String
    public let macros: [String]
}

public struct GameRegionTable: Codable, Equatable, Sendable {
    public let schemaVersion: Int
    public let ruleVersion: String
    public let checkedOn: String?
    public let regions: [String]
    public let macros: [String: [String]]
    public let fallbackForUnlistedGames: GameRegionFallback
    public let aliases: [String: String]
    public let games: [GameRegionEntry]

    public static func decode(_ data: Data) throws -> GameRegionTable {
        try JSONDecoder().decode(GameRegionTable.self, from: data)
    }

    public func entry(for gameID: String) -> GameRegionEntry? {
        let id = aliases[gameID] ?? gameID
        return games.first { $0.gameId == id }
    }

    /// Regiões do grupo de reserva, só para jogo fora da tabela (ex.: IGDB novo). Ordem = ordem de `regions`.
    public var fallbackRegionIds: [String] {
        let ids = Set(fallbackForUnlistedGames.macros.flatMap { macros[$0] ?? [] })
        return regions.filter { ids.contains($0) }
    }
}

/// Resultado da consulta. `listed == false` quando o jogo não está na tabela e vale o grupo de reserva.
public struct GameRegionResolution: Equatable, Sendable {
    public let gameID: String
    public let regionIDs: [String]
    public let basis: RegionBasis
    public let exact: Bool
    public let listed: Bool
}

public enum GameRegionScope {
    public static let version = "game-region-scope-2"

    private final class Storage: @unchecked Sendable {
        private let lock = NSLock()
        private var table: GameRegionTable?
        func get() -> GameRegionTable? { lock.lock(); defer { lock.unlock() }; return table }
        func set(_ value: GameRegionTable?) { lock.lock(); defer { lock.unlock() }; table = value }
    }

    private static let storage = Storage()

    /// O app instala a tabela embarcada antes de planejar qualquer medição.
    public static func install(_ table: GameRegionTable) { storage.set(table) }

    public static var table: GameRegionTable? { storage.get() }

    public static func resolve(_ gameID: String) -> GameRegionResolution? {
        guard let table = storage.get() else { return nil }
        if let entry = table.entry(for: gameID) {
            return GameRegionResolution(gameID: gameID, regionIDs: entry.regionIds, basis: entry.basis, exact: entry.exact, listed: true)
        }
        return GameRegionResolution(gameID: gameID, regionIDs: table.fallbackRegionIds, basis: .publisherGroup, exact: false, listed: false)
    }

    /// Mantém só os itens das regiões do jogo. Não há "jogo sem escopo": sem cruzamento a lista fica vazia (o plano não
    /// sai e o Check fica inconclusivo), nunca a lista inteira. Sem tabela instalada devolve `nil`.
    public static func restrict<T>(
        gameID: String,
        items: [T],
        regionID: (T) -> String
    ) -> (items: [T], resolution: GameRegionResolution)? {
        guard let resolution = resolve(gameID) else { return nil }
        return (items.filter { resolution.regionIDs.contains(regionID($0)) }, resolution)
    }
}
