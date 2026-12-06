import XCTest
@testable import NolaggyInfrastructure

final class IgdbExpandedCatalogRepositoryTests: XCTestCase {
    func testBundledExpandedCatalogDecodesAndKeepsCanonicalIDs() throws {
        let data = IgdbExpandedCatalogRepository.bundledData()
        let payload = try IgdbExpandedCatalogRepository.decodeAndValidate(data)

        XCTAssertEqual(payload.schemaVersion, 1)
        XCTAssertGreaterThan(payload.results.count, 0)
        XCTAssertEqual(Set(payload.results.map(\.igdbId)).count, payload.results.count)
        XCTAssertTrue(payload.results.allSatisfy { $0.profileClassification.eligible })
    }

    @MainActor
    func testNewGamesSurviveOfflineRelaunchWithoutChangingBundle() async throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let key = "lagcheck.igdb-expanded-v1.last-sync"
        let defaults = UserDefaults.standard
        let original = defaults.object(forKey: key)
        defer {
            defaults.set(original, forKey: key)
            try? FileManager.default.removeItem(at: directory)
        }
        let remote = IgdbExpandedCatalogRepository.bundledData()
        var old = try jsonObject(from: remote)
        let all = try XCTUnwrap(old["results"] as? [[String: Any]])
        let revision = try XCTUnwrap(old["revision"] as? Int)
        old["revision"] = revision - 1
        let priorIDs: Set<Int> = [
            72, 124, 333, 527, 1369, 1381, 1879, 1881, 1907, 2165,
            2903, 3019, 3042, 3225, 3278, 5551, 5574, 5587, 5973, 6292,
            7046, 7291, 7504, 7878, 8255, 8372, 9527, 9667, 11064, 11247,
            13205, 14758, 17000, 18158, 18853, 19554, 21623, 23975, 25076, 27082,
            27789, 28512, 28552, 55044, 55189, 65503, 65832, 90099, 101006, 103020,
            103301, 103341, 103380, 104967, 105049, 107215, 107262, 110474, 110846, 113108,
            113598, 117199, 125166, 127346, 127918, 130475, 133307, 133604, 133748, 134584,
            136993, 138590, 138592, 141547, 143613, 144465, 152061, 174897, 185258, 200165,
            202956, 228535, 248643, 294041, 317407, 325591, 338067, 348330, 349524
        ]
        old["results"] = all.filter { priorIDs.contains($0["igdbId"] as? Int ?? -1) }
        XCTAssertGreaterThan(all.count, 89)
        let bundled = jsonData(old)
        func repository(_ data: Data) -> IgdbExpandedCatalogRepository {
            IgdbExpandedCatalogRepository(bundledData: bundled, transport: CatalogResponse(data: data), cacheDirectory: directory)
        }
        defaults.removeObject(forKey: key)
        let first = repository(remote)
        let local = await first.loadLocal()
        XCTAssertEqual(local.results.count, 89)
        let update = await first.syncIfNewer(than: local)
        let accepted = try XCTUnwrap(update)
        XCTAssertEqual(accepted.results.count, all.count)
        XCTAssertTrue(Set(local.results.map(\.igdbId)).isSubset(of: Set(accepted.results.map(\.igdbId))))
        for response in [Data(), Data("{}".utf8), bundled] {
            defaults.removeObject(forKey: key)
            let reopened = repository(response)
            let cached = await reopened.loadLocal()
            XCTAssertEqual(cached, accepted)
            let rejected = await reopened.syncIfNewer(than: cached)
            XCTAssertNil(rejected)
            let retained = await reopened.loadLocal()
            XCTAssertEqual(retained, accepted)
        }
    }

    func testRejectsUnknownPlatformAndUnsafeArtwork() throws {
        var object = try jsonObject(from: IgdbExpandedCatalogRepository.bundledData())
        var results = object["results"] as! [[String: Any]]
        results[0]["platforms"] = ["smart fridge"]
        object["results"] = results
        XCTAssertThrowsError(try IgdbExpandedCatalogRepository.decodeAndValidate(jsonData(object)))

        results = object["results"] as! [[String: Any]]
        results[0]["platforms"] = ["pc (microsoft windows)"]
        results[0]["artworkCandidates"] = [["source": "igdb", "url": "http://images.igdb.com/bad.jpg"]]
        object["results"] = results
        XCTAssertThrowsError(try IgdbExpandedCatalogRepository.decodeAndValidate(jsonData(object)))
    }

    func testAndroidIsValidSignalButDoesNotInventAnIPhoneContext() throws {
        var object = try jsonObject(from: IgdbExpandedCatalogRepository.bundledData())
        var results = object["results"] as! [[String: Any]]
        results[0]["platforms"] = ["android"]
        object["results"] = results
        let payload = try IgdbExpandedCatalogRepository.decodeAndValidate(jsonData(object))

        XCTAssertNil(IgdbExpandedCatalogRepository.preferredPlatform(for: payload.results[0]))
    }

    private func jsonObject(from data: Data) throws -> [String: Any] {
        try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private func jsonData(_ object: [String: Any]) -> Data {
        try! JSONSerialization.data(withJSONObject: object)
    }
}

private struct CatalogResponse: IgdbCatalogHTTPTransport {
    let data: Data
    func fetch(url: URL) async -> (statusCode: Int, data: Data)? {
        data.isEmpty ? nil : (200, data)
    }
}
