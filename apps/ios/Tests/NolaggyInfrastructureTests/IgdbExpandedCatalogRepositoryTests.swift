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
