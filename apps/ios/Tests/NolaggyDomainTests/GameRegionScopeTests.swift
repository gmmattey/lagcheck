import XCTest
@testable import NolaggyDomain

/// Vetores da Decisão 175. Os mesmos casos existem no Kotlin (`GameRegionScopeTest`) e no site (`game-region-scope.test.ts`).
final class GameRegionScopeTests: XCTestCase {
    private let all = ["sa-east-1", "us-east-1", "us-east-2", "us-west-1", "us-west-2", "eu-west-1"]

    func testGameWithBrazilServerKeepsOnlySaoPaulo() {
        let r = GameRegionScope.restrict(gameID: "fortnite", market: "BR", items: all, regionID: { $0 })
        XCTAssertTrue(r.scoped)
        XCTAssertEqual(r.items, ["sa-east-1"])
    }

    func testGameWithoutBrazilServerNeverKeepsSaoPaulo() {
        let r = GameRegionScope.restrict(gameID: "genshin-impact", market: "BR", items: all, regionID: { $0 })
        XCTAssertTrue(r.scoped)
        XCTAssertEqual(r.items, ["us-east-1", "us-east-2", "us-west-1", "us-west-2"])
        XCTAssertFalse(r.items.contains("sa-east-1"))
    }

    func testGameWithoutScopeKeepsEveryRegionAndIsNotMarked() {
        let r = GameRegionScope.restrict(gameID: "jogo-do-igdb-123", market: "BR", items: all, regionID: { $0 })
        XCTAssertFalse(r.scoped)
        XCTAssertEqual(r.items, all)
    }

    func testScopeThatDoesNotIntersectIsIgnored() {
        let r = GameRegionScope.restrict(gameID: "genshin-impact", market: "BR", items: ["sa-east-1", "eu-west-1"], regionID: { $0 })
        XCTAssertFalse(r.scoped)
        XCTAssertEqual(r.items, ["sa-east-1", "eu-west-1"])
    }

    func testOtherMarketsNeverInheritTheScope() {
        let r = GameRegionScope.restrict(gameID: "fortnite", market: "US", items: all, regionID: { $0 })
        XCTAssertFalse(r.scoped)
        XCTAssertEqual(r.items, all)
    }

    func testEveryEntryHasOfficialSourceAndDate() {
        for e in GameRegionScope.entries {
            XCTAssertTrue(e.sourceURL.hasPrefix("https://"), e.gameID)
            XCTAssertNotNil(e.checkedOn.range(of: #"^\d{4}-\d{2}-\d{2}$"#, options: .regularExpression), e.gameID)
            XCTAssertFalse(e.regionIDs.isEmpty, e.gameID)
        }
        XCTAssertEqual(Set(GameRegionScope.entries.map(\.gameID)).count, GameRegionScope.entries.count)
        XCTAssertNil(GameRegionScope.entry(for: "nao-existe"))
    }

    func testSnapshotIsRestrictedAndMarked() throws {
        let probe = try ProbeDestination(host: "gamelift-ping.sa-east-1.api.aws", port: 7770)
        func candidate(_ region: String, _ ctx: GameContext) throws -> RegionalSelectionCandidate {
            try RegionalSelectionCandidate(
                resolvedContext: ResolvedMeasurementContext(
                    context: ctx, catalogVersion: "v1", profileID: .battleRoyaleCompetitive,
                    regionID: region, destination: probe, strategy: .genericRegion, confidence: .medium
                ),
                priority: 0
            )
        }
        let context = GameContext(gameID: "genshin-impact", market: "BR", platform: .iphone)
        let snapshot = try RegionalSelectionSnapshot(
            catalogVersion: "v1", context: context,
            candidates: try all.map { try candidate($0, context) }
        )
        let scoped = snapshot.applyingGameRegionScope()
        XCTAssertEqual(scoped.candidates.map(\.regionID), ["us-east-1", "us-east-2", "us-west-1", "us-west-2"])
        XCTAssertTrue(scoped.candidates.allSatisfy { $0.resolvedContext.regionScopeVersion == GameRegionScope.version })

        let other = GameContext(gameID: "jogo-qualquer", market: "BR", platform: .iphone)
        let plain = try RegionalSelectionSnapshot(
            catalogVersion: "v1", context: other,
            candidates: try all.map { try candidate($0, other) }
        )
        XCTAssertEqual(plain.applyingGameRegionScope(), plain)
        XCTAssertTrue(plain.candidates.allSatisfy { $0.resolvedContext.regionScopeVersion == nil })
    }
}
