import XCTest
@testable import NolaggyApplication
@testable import NolaggyDomain

@MainActor
final class DiagnosticsStoreTests: XCTestCase {
    private var tempDir: URL!
    private var storeURL: URL!

    override func setUp() {
        super.setUp()
        tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("DiagnosticsStoreTests-\(UUID().uuidString)", isDirectory: true)
        storeURL = tempDir.appendingPathComponent("diagnostics-store-v1.json")
    }

    override func tearDown() {
        if let tempDir {
            try? FileManager.default.removeItem(at: tempDir)
        }
        super.tearDown()
    }

    func testSaveRemoveTargetAndPersistenceAcrossReload() {
        let store = DiagnosticsStore(storageURL: storeURL)
        let target = SavedDiagnosticsTarget(
            targetKey: SavedDiagnosticsTarget.makeTargetKey(host: "play.example.com", port: 27015),
            label: "play.example.com:27015",
            host: "play.example.com",
            port: 27015,
            hostKind: .hostname,
            lastProtocol: .udpSteamA2S
        )

        store.saveTarget(target)
        XCTAssertTrue(store.isSaved(targetKey: target.targetKey))
        XCTAssertEqual(store.savedTargets.count, 1)

        // Upsert updates without duplicating
        let updated = SavedDiagnosticsTarget(
            targetKey: target.targetKey,
            label: target.label,
            host: target.host,
            port: target.port,
            hostKind: target.hostKind,
            lastProtocol: .tcpConnect
        )
        store.saveTarget(updated)
        XCTAssertEqual(store.savedTargets.count, 1)
        XCTAssertEqual(store.savedTargets.first?.lastProtocol, .tcpConnect)

        // Reload from disk verifies isolation and persistence
        let reloaded = DiagnosticsStore(storageURL: storeURL)
        XCTAssertEqual(reloaded.savedTargets.count, 1)
        XCTAssertEqual(reloaded.savedTargets.first?.targetKey, target.targetKey)

        reloaded.removeTarget(targetKey: target.targetKey)
        XCTAssertFalse(reloaded.isSaved(targetKey: target.targetKey))
        XCTAssertTrue(reloaded.savedTargets.isEmpty)
    }

    func testRetentionEnforces90DaysAnd100PerTargetCap() {
        let now = Date(timeIntervalSince1970: 1_800_000_000)
        let store = DiagnosticsStore(storageURL: storeURL)

        let expiredEntry = makeHistoryEntry(targetKey: "server:1.1.1.1:443", measuredAt: now.addingTimeInterval(-91 * 86_400))
        store.recordEntry(expiredEntry, now: now)
        XCTAssertTrue(store.history.isEmpty)

        // 105 entries for target A -> capped at 100
        for i in 0..<105 {
            let entry = makeHistoryEntry(
                targetKey: "server:1.1.1.1:443",
                measuredAt: now.addingTimeInterval(-Double(i) * 60)
            )
            store.recordEntry(entry, now: now)
        }
        // 3 entries for target B -> preserved independently
        for i in 0..<3 {
            let entry = makeHistoryEntry(
                targetKey: "internet:sa-east-1",
                targetKind: .internet,
                measuredAt: now.addingTimeInterval(-Double(i) * 60)
            )
            store.recordEntry(entry, now: now)
        }

        XCTAssertEqual(store.history(for: "server:1.1.1.1:443").count, 100)
        XCTAssertEqual(store.history(for: "internet:sa-east-1").count, 3)

        store.clearHistory()
        XCTAssertTrue(store.history.isEmpty)

        let reloaded = DiagnosticsStore(storageURL: storeURL)
        XCTAssertTrue(reloaded.history.isEmpty)
    }

    private func makeHistoryEntry(
        targetKey: String,
        targetKind: DiagnosticsTargetKind = .customServer,
        measuredAt: Date
    ) -> DiagnosticsHistoryEntry {
        DiagnosticsHistoryEntry(
            targetKey: targetKey,
            targetKind: targetKind,
            targetLabel: targetKey,
            measuredAt: measuredAt,
            networkType: "wifi",
            reading: DiagnosticsReadingResult(
                protocolKind: .tcpConnect,
                status: .completed,
                plannedCount: 20,
                validCount: 20,
                failureCount: 0,
                timeoutCount: 0,
                transportErrorCount: 0,
                invalidResponseCount: 0,
                p50Ms: 18,
                p95Ms: 22,
                minMs: 16,
                maxMs: 24,
                jitterMs: 1.5,
                packetLossPercentage: 0
            )
        )
    }
}
