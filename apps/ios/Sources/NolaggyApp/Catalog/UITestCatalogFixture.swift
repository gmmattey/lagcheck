#if DEBUG
import Foundation
import NolaggyDomain
import NolaggyInfrastructure

/// Só para os testes de interface: poucos jogos com região confirmada, sem rede e sem cache do aparelho.
/// Não existe no build de Release (Decisão 177: o app não leva catálogo).
@MainActor
enum UITestCatalogFixture {
    private struct Offline: LagcheckCatalogHTTPTransport {
        func fetch(url: URL, etag: String?) async throws -> LagcheckCatalogHTTPResponse {
            throw URLError(.notConnectedToInternet)
        }
    }

    static func store() -> LagcheckCatalogStore {
        let directory = FileManager.default.temporaryDirectory
            .appendingPathComponent("ui-fixture-catalog-\(UUID().uuidString)", isDirectory: true)
        let store = LagcheckCatalogStore(repository: LagcheckCatalogRepository(transport: Offline(), cacheDirectory: directory))
        store.apply(snapshot())
        return store
    }

    /// (id, nome, plataformas)
    private static let games: [(String, String, [String])] = [
        ("fortnite", "Fortnite", ["iphone", "pc"]), ("valorant", "VALORANT", ["iphone", "pc"]),
        ("cs2", "Counter-Strike 2", ["pc"]), ("roblox", "Roblox", ["iphone", "pc"]),
        ("free-fire", "Free Fire", ["iphone"]), ("minecraft", "Minecraft", ["iphone", "pc"]),
        ("igdb-72", "Portal 2", ["pc"])
    ]

    private static func snapshot() -> LagcheckCatalogSnapshot {
        LagcheckCatalogSnapshot(
            fetchedAt: Date(),
            etag: nil,
            revision: 1,
            beacons: GlobalProbeRegistry.allRegions.map { region in
                RemoteCatalogRegion(
                    id: region.id,
                    label: ["pt-BR": region.labelPtBR, "en": region.labelEN, "es": region.labelES],
                    probe: region.probeDestination
                )
            },
            profiles: [RemoteCatalogProfile(id: "BATTLE_ROYALE_COMPETITIVE", ruleVersion: "pilot-2026.09.08.1")],
            games: games.enumerated().map { index, game in
                LagcheckCatalogGame(
                    id: game.0, igdbId: Int64(index + 1), name: game.1, category: "battle-royale",
                    platformKeys: game.2, profileIds: ["BATTLE_ROYALE_COMPETITIVE"],
                    coverUrl: nil, wideUrl: nil, confirmedRegions: ["sa-east-1"], suggestedRegions: []
                )
            },
            nextCursor: nil
        )
    }
}
#endif
