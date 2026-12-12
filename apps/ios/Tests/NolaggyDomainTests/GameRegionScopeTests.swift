import XCTest
@testable import NolaggyDomain

/// Vetores da Decisão 177 (`game-region-scope-2`). Os mesmos casos existem no Kotlin (`GameRegionScopeTest`) e no
/// site (`game-region-scope.test.ts`). A tabela é a fonte única `shared/catalog/game-server-regions.json`.
final class GameRegionScopeTests: XCTestCase {
    private var table: GameRegionTable!
    private var homologated: [String] { table.regions }

    override func setUp() {
        super.setUp()
        table = GameRegionTableTestSupport.install()
    }

    func testVersionIsTwo() {
        XCTAssertEqual(GameRegionScope.version, "game-region-scope-2")
        XCTAssertEqual(table.ruleVersion, "game-region-scope-2")
    }

    func testGameOnlyInNorthAmericaMeasuresOnlyNorthAmericaAndNeverSaoPaulo() throws {
        let r = try XCTUnwrap(GameRegionScope.restrict(gameID: "apex-legends", items: homologated, regionID: { $0 }))
        XCTAssertEqual(r.items, ["us-east-1", "us-east-2", "us-west-1", "us-west-2", "ca-central-1"])
        XCTAssertFalse(r.items.contains("sa-east-1"))
        XCTAssertEqual(r.resolution.basis, .publisherGroup)
        XCTAssertTrue(r.resolution.listed)
    }

    // CS2 e Dota 2 publicam os POPs na API da Valve (GetSDRConfig): há POP em São Paulo.
    func testValveSdrGamesAreOfficialAndKeepSaoPaulo() throws {
        for id in ["cs2", "dota2"] {
            let r = try XCTUnwrap(GameRegionScope.restrict(gameID: id, items: homologated, regionID: { $0 }))
            XCTAssertEqual(r.resolution.basis, .official, id)
            XCTAssertTrue(r.items.contains("sa-east-1"), id)
        }
    }

    func testGameWithBrazilServerKeepsSaoPauloAmongItsRegions() throws {
        let r = try XCTUnwrap(GameRegionScope.restrict(gameID: "fortnite", items: homologated, regionID: { $0 }))
        XCTAssertTrue(r.items.contains("sa-east-1"))
        XCTAssertEqual(r.resolution.basis, .official)
        XCTAssertFalse(r.items.contains("ap-southeast-1"))
    }

    func testExactRegionPublishedByTheGameMeasuresOnlyThatRegion() throws {
        let r = try XCTUnwrap(GameRegionScope.restrict(gameID: "path-of-exile", items: homologated, regionID: { $0 }))
        XCTAssertEqual(r.items, ["sa-east-1"])
        XCTAssertTrue(r.resolution.exact)
    }

    func testGameWithoutBrazilServerNeverKeepsSaoPaulo() throws {
        let r = try XCTUnwrap(GameRegionScope.restrict(gameID: "genshin-impact", items: homologated, regionID: { $0 }))
        XCTAssertFalse(r.items.contains("sa-east-1"))
        XCTAssertFalse(r.items.isEmpty)
    }

    func testGameOutsideTheTableUsesThePublisherGroupFallbackNotEveryRegion() throws {
        let r = try XCTUnwrap(GameRegionScope.restrict(gameID: "igdb-999999999", items: homologated, regionID: { $0 }))
        XCTAssertFalse(r.resolution.listed)
        XCTAssertEqual(r.resolution.basis, .publisherGroup)
        XCTAssertEqual(r.items, table.fallbackRegionIds)
        XCTAssertLessThan(r.items.count, homologated.count)
        XCTAssertFalse(r.items.contains("sa-east-1"))
    }

    func testScopeThatDoesNotIntersectTheCandidatesIsEmptyNeverTheWholeList() throws {
        let r = try XCTUnwrap(GameRegionScope.restrict(gameID: "genshin-impact", items: ["sa-east-1"], regionID: { $0 }))
        XCTAssertTrue(r.items.isEmpty)
    }

    func testAliasesResolveSiteSlugs() {
        XCTAssertEqual(GameRegionScope.resolve("rainbow-six")?.regionIDs, GameRegionScope.resolve("rainbow-six-siege")?.regionIDs)
        XCTAssertNotNil(table.entry(for: "counter-strike-2"))
    }

    // ----- Testes de dados -----

    func testEveryRegionIdIsOneOfTheHomologatedBeacons() {
        XCTAssertEqual(table.regions.count, 21)
        for g in table.games {
            XCTAssertFalse(g.regionIds.isEmpty, "\(g.gameId) sem regiões")
            for r in g.regionIds { XCTAssertTrue(table.regions.contains(r), "\(g.gameId): \(r) não homologada") }
        }
    }

    func testOfficialEntriesNeedSourceAndDateAndGroupEntriesNeedALabel() {
        for g in table.games {
            switch g.basis {
            case .official:
                XCTAssertTrue((g.sourceUrl ?? "").hasPrefix("http"), "\(g.gameId) official sem fonte")
                XCTAssertNotNil(g.checkedOn.range(of: #"^\d{4}-\d{2}-\d{2}$"#, options: .regularExpression), "\(g.gameId) sem data")
            case .publisherGroup:
                XCTAssertFalse((g.groupLabel ?? "").isEmpty, "\(g.gameId) sem rótulo de grupo")
            }
        }
    }

    func testGameIdsAreUniqueAndAliasesPointToExistingGames() {
        XCTAssertEqual(Set(table.games.map(\.gameId)).count, table.games.count)
        for (alias, target) in table.aliases {
            XCTAssertTrue(table.games.contains { $0.gameId == target }, "alias \(alias)")
        }
        XCTAssertFalse(table.fallbackRegionIds.isEmpty)
    }
}
