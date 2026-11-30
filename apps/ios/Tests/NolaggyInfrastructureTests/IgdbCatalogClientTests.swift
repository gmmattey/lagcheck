import XCTest
@testable import NolaggyInfrastructure

/// Decisão 159 (só Android e iOS): cliente da rota `/v1/catalog/igdb` do
/// Worker `lagcheck-site`. Cobre o shape real observado no teste de fumaça em
/// produção (busca "fortnite"), além de falhas de rede/servidor silenciosas.
final class IgdbCatalogClientTests: XCTestCase {
    private let realSearchResponseBody = Data("""
    {
        "ok": true,
        "query": "fortnite",
        "count": 1,
        "results": [
            {
                "igdbId": 1905,
                "slug": "fortnite",
                "name": "Fortnite",
                "category": "Battle Royale",
                "isBaseGame": true,
                "networkMultiplayer": true,
                "allowlisted": true,
                "platforms": ["Xbox Series X|S", "PlayStation 5", "PC (Microsoft Windows)"],
                "artworkCandidates": [
                    {"source": "igdb", "url": "https://images.igdb.com/igdb/image/upload/t_cover_big/coda0c.jpg"}
                ],
                "source": "igdb"
            }
        ]
    }
    """.utf8)

    func testSearchDecodesTheRealShapeReturnedByTheWorkerInProduction() async {
        let transport = FakeIgdbTransport(responses: [
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=fortnite": (200, realSearchResponseBody)
        ])
        let client = IgdbCatalogClient(transport: transport)

        let results = await client.search(query: "fortnite")

        XCTAssertEqual(results.count, 1)
        let entry = results[0]
        XCTAssertEqual(entry.igdbId, 1905)
        XCTAssertEqual(entry.slug, "fortnite")
        XCTAssertEqual(entry.category, "Battle Royale")
        XCTAssertTrue(entry.isBaseGame)
        XCTAssertTrue(entry.networkMultiplayer)
        XCTAssertTrue(entry.allowlisted)
        XCTAssertTrue(entry.platforms.contains("PlayStation 5"))
        XCTAssertEqual(entry.artworkCandidates.first?.source, "igdb")
    }

    func testGetGameDecodesTheDetailResponse() async {
        let gameBody = Data("""
        {"ok": true, "game": {"igdbId": 1905, "name": "Fortnite", "category": "Battle Royale", "isBaseGame": true, "networkMultiplayer": true, "allowlisted": true, "platforms": [], "artworkCandidates": []}}
        """.utf8)
        let transport = FakeIgdbTransport(responses: [
            "https://lagcheck.signallq.com/v1/catalog/igdb/game/1905": (200, gameBody)
        ])
        let client = IgdbCatalogClient(transport: transport)

        let entry = await client.getGame(igdbId: 1905)

        XCTAssertEqual(entry?.name, "Fortnite")
    }

    // Decisão 160: o Worker nunca classifica, só repassa os sinais; o cliente chama o
    // AutomaticProfileClassifier v1 via a ponte JSON do motor KMP.
    func testSearchClassifiesLocallyFromTheWorkersClassificationBlock() async {
        let bodyWithClassification = Data("""
        {
            "ok": true,
            "results": [
                {
                    "igdbId": 242408,
                    "slug": "counter-strike-2",
                    "name": "Counter-Strike 2",
                    "category": "Shooter",
                    "isBaseGame": true,
                    "networkMultiplayer": true,
                    "allowlisted": true,
                    "platforms": ["PC (Microsoft Windows)"],
                    "artworkCandidates": [],
                    "classification": {
                        "genres": ["Shooter", "Tactical"],
                        "themes": ["Action", "Warfare"],
                        "keywords": ["competitive"],
                        "gameModes": ["Multiplayer"],
                        "playerPerspectives": ["First person"],
                        "franchises": [],
                        "onlineMax": 10,
                        "onlineCoop": true
                    },
                    "source": "igdb"
                }
            ]
        }
        """.utf8)
        let transport = FakeIgdbTransport(responses: [
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=cs2": (200, bodyWithClassification)
        ])
        let client = IgdbCatalogClient(transport: transport)

        let entry = await client.search(query: "cs2").first

        let classification = entry?.profileClassification
        XCTAssertEqual(classification?.eligible, true)
        XCTAssertTrue(classification?.candidateProfiles.contains("BATTLE_ROYALE_COMPETITIVE") ?? false)
    }

    func testMissingClassificationBlockNeverCrashesParsingJustStaysIneligible() async {
        let bodyWithoutClassification = Data("""
        {"ok": true, "results": [{"igdbId": 1, "name": "Jogo Antigo", "category": "Shooter", "isBaseGame": true, "networkMultiplayer": true, "allowlisted": false, "platforms": [], "artworkCandidates": []}]}
        """.utf8)
        let transport = FakeIgdbTransport(responses: [
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=antigo": (200, bodyWithoutClassification)
        ])
        let client = IgdbCatalogClient(transport: transport)

        let entry = await client.search(query: "antigo").first

        XCTAssertNil(entry?.classification)
        XCTAssertEqual(entry?.profileClassification.eligible, false)
    }

    func testNetworkFailure503And429AndMalformedPayloadNeverThrowOnlyReturnEmpty() async {
        let networkDown = IgdbCatalogClient(transport: FakeIgdbTransport(responses: [:]))
        let downSearch = await networkDown.search(query: "fortnite")
        XCTAssertEqual(downSearch, [])
        let downGame = await networkDown.getGame(igdbId: 1)
        XCTAssertNil(downGame)

        let serviceUnconfigured = IgdbCatalogClient(transport: FakeIgdbTransport(responses: [
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=x": (503, Data("{\"ok\":false}".utf8))
        ]))
        let a = await serviceUnconfigured.search(query: "x")
        XCTAssertEqual(a, [])

        let rateLimited = IgdbCatalogClient(transport: FakeIgdbTransport(responses: [
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=x": (429, Data("{\"ok\":false}".utf8))
        ]))
        let b = await rateLimited.search(query: "x")
        XCTAssertEqual(b, [])

        let malformed = IgdbCatalogClient(transport: FakeIgdbTransport(responses: [
            "https://lagcheck.signallq.com/v1/catalog/igdb/search?q=x": (200, Data("isso nao e json".utf8))
        ]))
        let c = await malformed.search(query: "x")
        XCTAssertEqual(c, [])
    }
}

private actor FakeIgdbTransport: IgdbCatalogHTTPTransport {
    private let responses: [String: (Int, Data)]

    init(responses: [String: (Int, Data)]) {
        self.responses = responses
    }

    func fetch(url: URL) async -> (statusCode: Int, data: Data)? {
        responses[url.absoluteString]
    }
}
