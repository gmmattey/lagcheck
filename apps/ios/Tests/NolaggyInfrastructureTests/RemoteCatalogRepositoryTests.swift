import XCTest
@testable import NolaggyInfrastructure
@testable import NolaggyDomain

final class RemoteCatalogRepositoryTests: XCTestCase {
    func testBundledCatalogIsAvailableToTheInfrastructureBundle() throws {
        let data = try XCTUnwrap(DebugCatalogBase.envelopeData())
        let payload = try BundledCatalogRepository(envelopeData: data).load()

        XCTAssertEqual(payload.schemaVersion, 3)
        XCTAssertFalse(payload.catalogVersion.isEmpty)
        XCTAssertGreaterThanOrEqual(payload.games.count, 56)
        XCTAssertFalse(payload.regions.isEmpty)
    }

    func testEveryBundledGameContextKeepsAnActiveAWSGameLiftReference() throws {
        let data = try XCTUnwrap(DebugCatalogBase.envelopeData())
        let payload = try BundledCatalogRepository(envelopeData: data).load()

        for game in payload.games {
            XCTAssertFalse(game.contexts.isEmpty, "\\(game.id) must retain a measurement reference")
            for context in game.contexts {
                XCTAssertTrue(
                    context.routes?.contains(where: {
                        $0.kind == .awsFallback && $0.status == .active
                    }) == true,
                    "\\(game.id) must retain its active AWS GameLift reference"
                )
            }
        }
    }

    /// Decisão 106: o catálogo acompanha o build e não expira. Uma data futura
    /// nunca pode deixar o app sem jogos.
    func testBundledCatalogHasNoSignatureOrExpiry() throws {
        let data = try XCTUnwrap(DebugCatalogBase.envelopeData())
        XCTAssertNoThrow(try BundledCatalogRepository(envelopeData: data).load())
        let text = try XCTUnwrap(String(data: data, encoding: .utf8))
        XCTAssertFalse(text.contains("signatureBase64"), "o catálogo embutido não carrega assinatura")
        XCTAssertFalse(text.contains("expiresAt"), "o catálogo embutido não carrega validade")
    }

    func testBundledCatalogRejectsMalformedAndOversizedData() {
        XCTAssertThrowsError(try BundledCatalogRepository(envelopeData: Data("{}".utf8)).load())
        XCTAssertThrowsError(try BundledCatalogRepository(envelopeData: Data(count: 200 * 1024)).load())
    }

    func testRemoteSyncedCatalogUpdatesFromRemoteAndRejectsDegradedPayload() async throws {
        let baseData = try XCTUnwrap(DebugCatalogBase.envelopeData())
        let bundled = BundledCatalogRepository(envelopeData: baseData)
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let cacheURL = dir.appendingPathComponent("catalog-v3.json")
        let suiteName = "RemoteSyncedCatalogTests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let updatedData = try makeEnvelope(from: baseData, version: "v1-remote-test", regionCount: nil)
        let transport = MockCatalogHTTPTransport(responses: [
            (200, updatedData, "\"etag-1\""),
            (304, Data(), nil),
            (200, try makeEnvelope(from: baseData, version: "v1-shrunk", regionCount: 1), "\"etag-2\"")
        ])

        let repo = RemoteSyncedCatalogRepository(
            bundled: bundled,
            cacheURL: cacheURL,
            transport: transport,
            defaultsSuiteName: suiteName,
            refreshInterval: 0
        )

        let initial = try await repo.loadLocal()
        XCTAssertFalse(initial.catalogVersion.isEmpty)
        XCTAssertNotEqual(initial.catalogVersion, "v1-remote-test")

        let synced = await repo.syncIfNeeded(force: true)
        XCTAssertEqual(synced?.catalogVersion, "v1-remote-test")
        let afterSync = try await repo.loadLocal()
        XCTAssertEqual(afterSync.catalogVersion, "v1-remote-test")

        let notModified = await repo.syncIfNeeded(force: true)
        XCTAssertNil(notModified)

        let rejected = await repo.syncIfNeeded(force: true)
        XCTAssertNil(rejected)
        let afterReject = try await repo.loadLocal()
        XCTAssertEqual(afterReject.catalogVersion, "v1-remote-test")
    }

    /// Decisão 159 (só Android e iOS): o catálogo vivo nunca pode disparar uma
    /// requisição a cada abertura do app — só fora da janela de TTL.
    func testSyncIfNeededRespectsTtlAndNeverCallsTransportWithinWindow() async throws {
        let baseData = try XCTUnwrap(DebugCatalogBase.envelopeData())
        let bundled = BundledCatalogRepository(envelopeData: baseData)
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let suiteName = "RemoteSyncedCatalogTtlTests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let transport = CountingCatalogHTTPTransport()
        let repo = RemoteSyncedCatalogRepository(
            bundled: bundled,
            cacheURL: dir.appendingPathComponent("catalog-v3.json"),
            transport: transport,
            defaultsSuiteName: suiteName,
            refreshInterval: 6 * 60 * 60
        )

        let firstCheckAt = Date(timeIntervalSince1970: 1_000_000)
        _ = await repo.syncIfNeeded(now: firstCheckAt)
        let countAfterFirstCheck = await transport.callCount
        XCTAssertEqual(countAfterFirstCheck, 1)

        // Dentro da janela de TTL (poucos segundos depois): nenhuma nova chamada de rede.
        _ = await repo.syncIfNeeded(now: firstCheckAt.addingTimeInterval(5))
        let countWithinTtlWindow = await transport.callCount
        XCTAssertEqual(countWithinTtlWindow, 1)

        // Fora da janela de TTL: volta a sincronizar.
        _ = await repo.syncIfNeeded(now: firstCheckAt.addingTimeInterval(7 * 60 * 60))
        let countAfterTtlExpired = await transport.callCount
        XCTAssertEqual(countAfterTtlExpired, 2)
    }

    /// Decisão 159 (só Android e iOS): falha total de rede nunca deixa o app sem
    /// catálogo — `loadLocal()` sempre tem o envelope embutido no build como piso garantido.
    func testLoadLocalFallsBackToBundledEnvelopeWhenNetworkAlwaysFails() async throws {
        let baseData = try XCTUnwrap(DebugCatalogBase.envelopeData())
        let bundled = BundledCatalogRepository(envelopeData: baseData)
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let suiteName = "RemoteSyncedCatalogOfflineTests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let repo = RemoteSyncedCatalogRepository(
            bundled: bundled,
            cacheURL: dir.appendingPathComponent("catalog-v3.json"),
            transport: ThrowingCatalogHTTPTransport(),
            defaultsSuiteName: suiteName,
            refreshInterval: 0
        )

        let synced = await repo.syncIfNeeded(force: true)
        XCTAssertNil(synced)
        let fallback = try await repo.loadLocal()
        XCTAssertFalse(fallback.games.isEmpty, "catálogo embutido no build deve continuar utilizável")
    }

    func testRemoteCatalogNeverReplacesBundledGameCoverageWithASubset() async throws {
        let baseData = try XCTUnwrap(DebugCatalogBase.envelopeData())
        let bundled = BundledCatalogRepository(envelopeData: baseData)
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let suiteName = "RemoteSyncedCatalogCoverageTests.\(UUID().uuidString)"
        defer { UserDefaults.standard.removePersistentDomain(forName: suiteName) }
        let subset = try makeEnvelopeDroppingFirstGame(from: baseData)
        let repo = RemoteSyncedCatalogRepository(
            bundled: bundled,
            cacheURL: dir.appendingPathComponent("catalog-v3.json"),
            transport: MockCatalogHTTPTransport(responses: [(200, subset, nil)]),
            defaultsSuiteName: suiteName,
            refreshInterval: 0
        )

        let rejected = await repo.syncIfNeeded(force: true)
        XCTAssertNil(rejected)
        let loaded = try await repo.loadLocal()
        XCTAssertEqual(Set(loaded.games.map(\.id)), Set((try bundled.load()).games.map(\.id)))
    }

    private func makeEnvelope(from baseData: Data, version: String, regionCount: Int?) throws -> Data {
        let envelope = try XCTUnwrap(JSONSerialization.jsonObject(with: baseData) as? [String: Any])
        var payload: [String: Any]
        if let b64 = envelope["payloadBase64"] as? String, let raw = Data(base64Encoded: b64) {
            payload = try XCTUnwrap(JSONSerialization.jsonObject(with: raw) as? [String: Any])
        } else {
            payload = envelope
        }
        payload["catalogVersion"] = version
        if let regionCount, let regions = payload["regions"] as? [Any] {
            payload["regions"] = Array(regions.prefix(regionCount))
        }
        return try JSONSerialization.data(withJSONObject: payload)
    }

    private func makeEnvelopeDroppingFirstGame(from baseData: Data) throws -> Data {
        var payload = try XCTUnwrap(JSONSerialization.jsonObject(with: baseData) as? [String: Any])
        var games = try XCTUnwrap(payload["games"] as? [[String: Any]])
        games.removeFirst()
        payload["games"] = games
        payload["catalogVersion"] = "v1-missing-bundled-game"
        return try JSONSerialization.data(withJSONObject: payload)
    }
}

private actor MockCatalogHTTPTransport: CatalogHTTPTransport {
    private var responses: [(Int, Data, String?)]
    private var index = 0

    init(responses: [(Int, Data, String?)]) {
        self.responses = responses
    }

    func fetch(url: URL, etag: String?) async throws -> (statusCode: Int, data: Data, etag: String?) {
        let current = responses[min(index, responses.count - 1)]
        index += 1
        return current
    }
}

/// Conta chamadas sem bater rede de fato — usada para provar a janela de TTL.
private actor CountingCatalogHTTPTransport: CatalogHTTPTransport {
    private(set) var callCount = 0

    func fetch(url: URL, etag: String?) async throws -> (statusCode: Int, data: Data, etag: String?) {
        callCount += 1
        return (304, Data(), nil)
    }
}

/// Simula falha total de rede (sem conectividade) para provar o fallback offline.
private actor ThrowingCatalogHTTPTransport: CatalogHTTPTransport {
    func fetch(url: URL, etag: String?) async throws -> (statusCode: Int, data: Data, etag: String?) {
        throw URLError(.notConnectedToInternet)
    }
}
