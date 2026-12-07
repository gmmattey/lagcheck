import XCTest
@testable import NolaggyDomain

/// Decisão 159 (só Android e iOS): o catálogo pode ganhar um campo opcional
/// `igdb` por jogo. Estes testes garantem retrocompatibilidade total: um
/// catálogo legado (sem a chave) decodifica exatamente como antes, e um
/// catálogo malformado nesse campo nunca invalida o jogo.
final class RemoteCatalogIgdbMetadataTests: XCTestCase {
    func testLegacyGameWithoutIgdbKeyDecodesWithNilMetadata() throws {
        let json = """
        {"id":"g","name":"G","contexts":[]}
        """
        let game = try JSONDecoder().decode(RemoteCatalogGame.self, from: Data(json.utf8))
        XCTAssertNil(game.igdb)
    }

    func testEnrichedGameDecodesCategoryFlagsAndOrderedArtworkCandidates() throws {
        let json = """
        {
            "id": "g", "name": "G", "contexts": [],
            "igdb": {
                "igdbId": 1234,
                "slug": "arena-clash",
                "category": "Battle Royale",
                "isBaseGame": true,
                "networkMultiplayer": true,
                "artworkCandidates": [
                    {"source": "igdb", "url": "https://images.igdb.com/igdb/image/upload/t_cover_big/abc.jpg"},
                    {"source": "steam", "url": "https://cdn.akamai.steamstatic.com/steam/apps/730/library_600x900.jpg"}
                ]
            }
        }
        """
        let game = try JSONDecoder().decode(RemoteCatalogGame.self, from: Data(json.utf8))
        let igdb = try XCTUnwrap(game.igdb)
        XCTAssertEqual(igdb.igdbId, 1234)
        XCTAssertEqual(igdb.slug, "arena-clash")
        XCTAssertEqual(igdb.category, "Battle Royale")
        XCTAssertEqual(igdb.isBaseGame, true)
        XCTAssertEqual(igdb.networkMultiplayer, true)
        XCTAssertEqual(igdb.artworkCandidates.map(\.source), ["igdb", "steam"])
    }

    func testMalformedIgdbKeyNeverInvalidatesTheGame() throws {
        let json = """
        {"id":"g","name":"G","contexts":[],"igdb":{"igdbId":"nao-e-numero"}}
        """
        let game = try JSONDecoder().decode(RemoteCatalogGame.self, from: Data(json.utf8))
        XCTAssertNil(game.igdb)
    }
}
