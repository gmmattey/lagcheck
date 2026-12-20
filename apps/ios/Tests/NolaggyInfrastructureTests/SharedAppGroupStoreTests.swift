import XCTest
import NolaggyDomain
@testable import NolaggyInfrastructure

final class SharedAppGroupStoreTests: XCTestCase {
    func testSavesAndLoadsSnapshotWithoutArtwork() {
        let suite = "SharedAppGroupStoreTests.\(UUID().uuidString)"
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            UserDefaults().removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: dir)
        }
        let store = SharedAppGroupStore(suiteName: suite, containerURL: dir)
        let snapshot = WidgetTelemetrySnapshot(
            gameID: "remote-new-game",
            gameName: "Remote New Game",
            regionLabel: "São Paulo",
            verdict: .ready,
            rttMedianMs: 24,
            jitterMs: 2,
            packetLossPercentage: 0,
            platform: .pc,
            declaredExternalLink: .ethernet
        )

        store.saveLatestSnapshot(snapshot)
        XCTAssertFalse(store.saveLatestArtwork(nil))
        XCTAssertEqual(store.loadLatestSnapshot(), snapshot)
        XCTAssertNil(store.loadLatestArtwork())
    }

    func testStoresArtworkInContainerFileWith200KBCapAndClearsLegacyDefaults() {
        let suite = "SharedAppGroupStoreTests.\(UUID().uuidString)"
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            UserDefaults().removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: dir)
        }
        let defaults = UserDefaults(suiteName: suite)!
        let legacyBytes = Data(repeating: 0xAA, count: 500_000)
        defaults.set(legacyBytes, forKey: SharedAppGroupStore.artworkKey)

        let store = SharedAppGroupStore(suiteName: suite, containerURL: dir)
        // Fallback lê blob legado enquanto arquivo não existe
        XCTAssertEqual(store.loadLatestArtwork(), legacyBytes)

        // Acima de 200 KB é rejeitado e limpa o blob legado
        XCTAssertFalse(store.saveLatestArtwork(Data(repeating: 0xBB, count: 200_001)))
        XCTAssertNil(defaults.data(forKey: SharedAppGroupStore.artworkKey))
        XCTAssertNil(store.loadLatestArtwork())

        // Dentro de 200 KB grava no arquivo do container e não no UserDefaults
        let validBytes = Data(repeating: 0xCC, count: 150_000)
        XCTAssertTrue(store.saveLatestArtwork(validBytes))
        XCTAssertNil(defaults.data(forKey: SharedAppGroupStore.artworkKey))
        XCTAssertEqual(store.loadLatestArtwork(), validBytes)
        XCTAssertTrue(FileManager.default.fileExists(atPath: dir.appendingPathComponent(SharedAppGroupStore.artworkFilename).path))

        store.clearSnapshot()
        XCTAssertNil(store.loadLatestSnapshot())
        XCTAssertNil(store.loadLatestArtwork())
    }
}
