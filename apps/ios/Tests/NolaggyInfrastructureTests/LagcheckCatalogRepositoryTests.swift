import XCTest
@testable import NolaggyInfrastructure
@testable import NolaggyDomain

final class LagcheckCatalogRepositoryTests: XCTestCase {
    func testFreshCacheDoesNotCallNetworkUnlessForced() async throws {
        let dir = try makeTempDirectory()
        defer { try? FileManager.default.removeItem(at: dir) }

        let clock = MutableTestClock(now: Date(timeIntervalSince1970: 1_700_000_000))
        let page1 = try makeRawPageJSON(
            revision: 100,
            games: [makeRawGame(id: "fortnite", igdbId: 1905, name: "Fortnite")]
        )
        let transport = MockCatalogV2Transport(handler: { url, etag in
            if url.absoluteString == "https://lagcheck.signallq.com/v2/catalog/games?limit=50" {
                if etag == "\"rev-100\"" {
                    return LagcheckCatalogHTTPResponse(statusCode: 304, body: Data(), etag: "\"rev-100\"")
                }
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: page1, etag: "\"rev-100\"")
            }
            return LagcheckCatalogHTTPResponse(statusCode: 404, body: Data(), etag: nil)
        })

        let repo = LagcheckCatalogRepository(
            transport: transport,
            cacheDirectory: dir,
            clock: { clock.now }
        )

        let first = await repo.refresh(pinnedIDs: [], force: false)
        XCTAssertEqual(first?.revision, 100)
        XCTAssertEqual(first?.games.map(\.id), ["fortnite"])
        let callsAfterFirst = await transport.requests.count
        XCTAssertEqual(callsAfterFirst, 1)

        // Dentro da janela de 24 h: não consulta a rede.
        clock.advance(by: 23 * 60 * 60 + 59 * 60)
        let skipped = await repo.refresh(pinnedIDs: [], force: false)
        XCTAssertNil(skipped)
        let callsWhileFresh = await transport.requests.count
        XCTAssertEqual(callsWhileFresh, 1)

        // Com force == true: consulta a rede enviando o ETag salvo.
        let forced = await repo.refresh(pinnedIDs: [], force: true)
        XCTAssertEqual(forced?.revision, 100)
        let requests = await transport.requests
        XCTAssertEqual(requests.count, 2)
        XCTAssertEqual(requests.last?.etag, "\"rev-100\"")
    }

    func testExpiredCacheWithoutNetworkReturnsOldSnapshot() async throws {
        let dir = try makeTempDirectory()
        defer { try? FileManager.default.removeItem(at: dir) }

        let initialDate = Date(timeIntervalSince1970: 1_700_000_000)
        let clock = MutableTestClock(now: initialDate)
        let page1 = try makeRawPageJSON(
            revision: 201,
            games: [makeRawGame(id: "fortnite", igdbId: 1905, name: "Fortnite")]
        )

        let onlineTransport = MockCatalogV2Transport(handler: { _, _ in
            LagcheckCatalogHTTPResponse(statusCode: 200, body: page1, etag: "\"rev-201\"")
        })
        let onlineRepo = LagcheckCatalogRepository(
            transport: onlineTransport,
            cacheDirectory: dir,
            clock: { clock.now }
        )
        let saved = await onlineRepo.refresh(pinnedIDs: [], force: false)
        XCTAssertEqual(saved?.revision, 201)

        // Avança além de 24 h e simula abertura offline com novo repositório lendo do disco.
        clock.advance(by: 48 * 60 * 60)
        let offlineTransport = MockCatalogV2Transport(handler: { _, _ in
            throw URLError(.notConnectedToInternet)
        })
        let offlineRepo = LagcheckCatalogRepository(
            transport: offlineTransport,
            cacheDirectory: dir,
            clock: { clock.now }
        )

        let refreshResult = await offlineRepo.refresh(pinnedIDs: [], force: false)
        XCTAssertNil(refreshResult)

        let fallback = await offlineRepo.snapshot()
        XCTAssertEqual(fallback?.revision, 201)
        XCTAssertEqual(fallback?.fetchedAt, initialDate)
        XCTAssertEqual(fallback?.games.map(\.id), ["fortnite"])
    }

    func testNotModified304RenewsFetchedAtAndPreservesSnapshot() async throws {
        let dir = try makeTempDirectory()
        defer { try? FileManager.default.removeItem(at: dir) }

        let initialDate = Date(timeIntervalSince1970: 1_700_000_000)
        let clock = MutableTestClock(now: initialDate)
        let page1 = try makeRawPageJSON(
            revision: 300,
            games: [makeRawGame(id: "fortnite", igdbId: 1905, name: "Fortnite")],
            nextCursor: "cur-2"
        )
        let page2 = try makeRawPageJSON(
            revision: 300,
            games: [makeRawGame(id: "valorant", igdbId: 126459, name: "VALORANT")],
            nextCursor: nil
        )

        let transport = MockCatalogV2Transport(handler: { url, etag in
            if url.absoluteString.contains("cursor=cur-2") {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: page2, etag: nil)
            }
            if etag == "\"rev-300\"" {
                return LagcheckCatalogHTTPResponse(statusCode: 304, body: Data(), etag: "\"rev-300\"")
            }
            return LagcheckCatalogHTTPResponse(statusCode: 200, body: page1, etag: "\"rev-300\"")
        })

        let repo = LagcheckCatalogRepository(
            transport: transport,
            cacheDirectory: dir,
            clock: { clock.now }
        )

        let initial = await repo.refresh(pinnedIDs: [], force: false)
        XCTAssertEqual(initial?.games.map(\.id), ["fortnite", "valorant"])

        // Após 25 h, 304 renova apenas fetchedAt e persiste.
        clock.advance(by: 25 * 60 * 60)
        let renewedAt = clock.now
        let renewed = await repo.refresh(pinnedIDs: [], force: false)
        XCTAssertEqual(renewed?.fetchedAt, renewedAt)
        XCTAssertEqual(renewed?.revision, 300)
        XCTAssertEqual(renewed?.etag, "\"rev-300\"")
        XCTAssertEqual(renewed?.games.map(\.id), ["fortnite", "valorant"])

        let callsAfter304 = await transport.requests.count
        XCTAssertEqual(callsAfter304, 3)

        // 1 h depois do 304: cache continua fresco, sem nova requisição.
        clock.advance(by: 60 * 60)
        let skipped = await repo.refresh(pinnedIDs: [], force: false)
        XCTAssertNil(skipped)
        let callsAfterSkip = await transport.requests.count
        XCTAssertEqual(callsAfterSkip, 3)

        // Verifica que o novo fetchedAt foi persistido em disco.
        let reloadedRepo = LagcheckCatalogRepository(
            transport: transport,
            cacheDirectory: dir,
            clock: { clock.now }
        )
        let persisted = await reloadedRepo.snapshot()
        XCTAssertEqual(persisted?.fetchedAt, renewedAt)
    }

    func testInvalidPageDoesNotEraseExistingCache() async throws {
        let dir = try makeTempDirectory()
        defer { try? FileManager.default.removeItem(at: dir) }

        let clock = MutableTestClock(now: Date(timeIntervalSince1970: 1_700_000_000))
        let validPage = try makeRawPageJSON(
            revision: 400,
            games: [makeRawGame(id: "fortnite", igdbId: 1905, name: "Fortnite")]
        )
        let validPage1WithCursor = try makeRawPageJSON(
            revision: 401,
            games: [makeRawGame(id: "valorant", igdbId: 126459, name: "VALORANT")],
            nextCursor: "cur-broken"
        )
        let invalidSchemaPage = Data(#"{"schemaVersion":99,"revision":402,"beacons":[],"profiles":[],"games":[]}"#.utf8)

        let mode = MutableTestBox(value: 0)
        let transport = MockCatalogV2Transport(handler: { url, _ in
            switch mode.value {
            case 0:
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: validPage, etag: "\"rev-400\"")
            case 1:
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: invalidSchemaPage, etag: "\"rev-402\"")
            default:
                if url.absoluteString.contains("cursor=cur-broken") {
                    return LagcheckCatalogHTTPResponse(statusCode: 200, body: Data("not-json".utf8), etag: nil)
                }
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: validPage1WithCursor, etag: "\"rev-401\"")
            }
        })

        let repo = LagcheckCatalogRepository(
            transport: transport,
            cacheDirectory: dir,
            clock: { clock.now }
        )

        let seeded = await repo.refresh(pinnedIDs: [], force: false)
        XCTAssertEqual(seeded?.revision, 400)

        // Falha na página 1 (schema inválido -> normalizeCatalogV2 devolve string vazia).
        mode.value = 1
        clock.advance(by: 25 * 60 * 60)
        let rejectedFirstPage = await repo.refresh(pinnedIDs: [], force: false)
        XCTAssertNil(rejectedFirstPage)
        let afterFirstFailure = await repo.snapshot()
        XCTAssertEqual(afterFirstFailure?.revision, 400)
        XCTAssertEqual(afterFirstFailure?.games.map(\.id), ["fortnite"])

        // Falha na página 2 durante paginação -> nada é sobrescrito.
        mode.value = 2
        let rejectedSecondPage = await repo.refresh(pinnedIDs: [], force: true)
        XCTAssertNil(rejectedSecondPage)
        let afterSecondFailure = await repo.snapshot()
        XCTAssertEqual(afterSecondFailure?.revision, 400)
        XCTAssertEqual(afterSecondFailure?.games.map(\.id), ["fortnite"])
    }

    func testRefreshStopsAtFourPagesAndFetchesMissingPinnedIDs() async throws {
        let dir = try makeTempDirectory()
        defer { try? FileManager.default.removeItem(at: dir) }

        let clock = MutableTestClock(now: Date(timeIntervalSince1970: 1_700_000_000))
        let seedPage = try makeRawPageJSON(
            revision: 500,
            games: [
                makeRawGame(id: "g1", igdbId: 1, name: "Game 1"),
                makeRawGame(id: "pinned-kept", igdbId: 901, name: "Cached Pinned"),
                makeRawGame(id: "pinned-removed", igdbId: 902, name: "Removed Pinned")
            ]
        )
        let page1 = try makeRawPageJSON(revision: 501, games: [makeRawGame(id: "g1", igdbId: 1, name: "Game 1")], nextCursor: "c2")
        let page2 = try makeRawPageJSON(revision: 501, games: [makeRawGame(id: "g2", igdbId: 2, name: "Game 2")], nextCursor: "c3")
        let page3 = try makeRawPageJSON(revision: 501, games: [makeRawGame(id: "g3", igdbId: 3, name: "Game 3")], nextCursor: "c4")
        let page4 = try makeRawPageJSON(revision: 501, games: [makeRawGame(id: "g4", igdbId: 4, name: "Game 4")], nextCursor: "c5")
        let page5 = try makeRawPageJSON(revision: 501, games: [makeRawGame(id: "g5", igdbId: 5, name: "Game 5")], nextCursor: nil)
        let pinnedNewPage = try makeRawPageJSON(
            revision: 501,
            games: [makeRawGame(id: "pinned-new", igdbId: 900, name: "Pinned New")]
        )

        let phase = MutableTestBox(value: 0)
        let transport = MockCatalogV2Transport(handler: { url, _ in
            let absolute = url.absoluteString
            if phase.value == 0 {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: seedPage, etag: "\"rev-500\"")
            }
            if absolute.hasSuffix("/games?limit=50") {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: page1, etag: "\"rev-501\"")
            }
            if absolute.contains("cursor=c2") {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: page2, etag: nil)
            }
            if absolute.contains("cursor=c3") {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: page3, etag: nil)
            }
            if absolute.contains("cursor=c4") {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: page4, etag: nil)
            }
            if absolute.contains("cursor=c5") {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: page5, etag: nil)
            }
            if absolute.hasSuffix("/games/pinned-new") {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: pinnedNewPage, etag: nil)
            }
            if absolute.hasSuffix("/games/pinned-removed") {
                return LagcheckCatalogHTTPResponse(statusCode: 404, body: Data(), etag: nil)
            }
            if absolute.hasSuffix("/games/pinned-kept") {
                return LagcheckCatalogHTTPResponse(statusCode: 503, body: Data(), etag: nil)
            }
            return LagcheckCatalogHTTPResponse(statusCode: 404, body: Data(), etag: nil)
        })

        let repo = LagcheckCatalogRepository(
            transport: transport,
            cacheDirectory: dir,
            clock: { clock.now }
        )

        _ = await repo.refresh(pinnedIDs: [], force: false)

        phase.value = 1
        clock.advance(by: 25 * 60 * 60)
        let refreshed = await repo.refresh(
            pinnedIDs: ["g1", "pinned-new", "pinned-removed", "pinned-kept"],
            force: false
        )

        let ids = refreshed?.games.map(\.id) ?? []
        XCTAssertEqual(ids, ["g1", "g2", "g3", "g4", "pinned-new", "pinned-kept"])
        XCTAssertFalse(ids.contains("g5"), "refresh deve parar em 4 páginas no total")
        XCTAssertFalse(ids.contains("pinned-removed"), "404 deixa o pinned de fora")
        XCTAssertEqual(refreshed?.nextCursor, "c5")

        let urls = await transport.requests.map(\.url.absoluteString)
        XCTAssertFalse(urls.contains { $0.hasSuffix("/games/g1") }, "jogo que já veio nas páginas não deve ser rebuscado")
        XCTAssertFalse(urls.contains { $0.contains("cursor=c5") })
    }

    func testLoadMoreAndSearchDoNotDuplicateGamesAndKeepFetchedAt() async throws {
        let dir = try makeTempDirectory()
        defer { try? FileManager.default.removeItem(at: dir) }

        let initialDate = Date(timeIntervalSince1970: 1_700_000_000)
        let clock = MutableTestClock(now: initialDate)
        let page1 = try makeRawPageJSON(
            revision: 600,
            games: [
                makeRawGame(id: "fortnite", igdbId: 1905, name: "Fortnite"),
                makeRawGame(id: "valorant", igdbId: 126459, name: "Valorant")
            ],
            nextCursor: "c2"
        )
        let page2 = try makeRawPageJSON(
            revision: 600,
            games: [
                makeRawGame(id: "valorant", igdbId: 126459, name: "VALORANT"),
                makeRawGame(id: "cs2", igdbId: 242408, name: "Counter-Strike 2")
            ],
            nextCursor: nil
        )
        let searchPage = try makeRawPageJSON(
            revision: 600,
            games: [
                makeRawGame(id: "cs2", igdbId: 242408, name: "Counter-Strike 2 Updated"),
                makeRawGame(id: "dota2", igdbId: 2963, name: "Dota 2")
            ],
            nextCursor: nil
        )

        let transport = MockCatalogV2Transport(handler: { url, _ in
            let absolute = url.absoluteString
            if absolute.contains("/search?") {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: searchPage, etag: nil)
            }
            if absolute.contains("cursor=c2") {
                return LagcheckCatalogHTTPResponse(statusCode: 200, body: page2, etag: nil)
            }
            return LagcheckCatalogHTTPResponse(statusCode: 200, body: page1, etag: "\"rev-600\"")
        })

        let repo = LagcheckCatalogRepository(
            transport: transport,
            cacheDirectory: dir,
            clock: { clock.now }
        )

        // Semeia apenas 1 página com nextCursor no disco para testar loadMore isolado.
        let seedSnapshot = LagcheckCatalogSnapshot(
            fetchedAt: initialDate,
            etag: "\"rev-600\"",
            revision: 600,
            beacons: makeSampleRegions(),
            profiles: makeSampleProfiles(),
            games: [
                LagcheckCatalogGame(
                    id: "fortnite",
                    igdbId: 1905,
                    name: "Fortnite",
                    category: "Battle Royale",
                    platformKeys: ["iphone", "pc"],
                    profileIds: ["BATTLE_ROYALE_COMPETITIVE"]
                ),
                LagcheckCatalogGame(
                    id: "valorant",
                    igdbId: 126459,
                    name: "Valorant",
                    category: "FPS Tático",
                    platformKeys: ["pc"],
                    profileIds: ["BATTLE_ROYALE_COMPETITIVE"]
                )
            ],
            nextCursor: "c2"
        )
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .secondsSince1970
        try encoder.encode(seedSnapshot).write(to: dir.appendingPathComponent("catalog-v2.json"), options: .atomic)

        clock.advance(by: 3 * 60 * 60)
        let loaded = await repo.loadMore()
        XCTAssertEqual(loaded?.games.map(\.id), ["fortnite", "valorant", "cs2"])
        XCTAssertEqual(loaded?.games.first(where: { $0.id == "valorant" })?.name, "VALORANT")
        XCTAssertEqual(loaded?.fetchedAt, initialDate, "loadMore não deve alterar fetchedAt")
        XCTAssertNil(loaded?.nextCursor)

        // Sem cursor restante: loadMore não chama a rede.
        let countBeforeEmptyLoadMore = await transport.requests.count
        let noMore = await repo.loadMore()
        XCTAssertNil(noMore)
        let countAfterEmptyLoadMore = await transport.requests.count
        XCTAssertEqual(countAfterEmptyLoadMore, countBeforeEmptyLoadMore)

        // Busca fora dos limites (1 ou 61 caracteres): não chama a rede.
        let tooShort = await repo.search("a")
        XCTAssertNil(tooShort)
        let tooLong = await repo.search(String(repeating: "a", count: 61))
        XCTAssertNil(tooLong)
        let countAfterInvalidSearches = await transport.requests.count
        XCTAssertEqual(countAfterInvalidSearches, countBeforeEmptyLoadMore)

        // Busca válida: atualiza existente e acrescenta novo sem duplicar.
        let searched = await repo.search("dota")
        XCTAssertEqual(searched?.games.map(\.id), ["fortnite", "valorant", "cs2", "dota2"])
        XCTAssertEqual(searched?.games.first(where: { $0.id == "cs2" })?.name, "Counter-Strike 2 Updated")
        XCTAssertEqual(searched?.fetchedAt, initialDate)
    }

    func testMappingGeneratesPayloadAcceptedByExistingResolverAndExposesMetadata() async throws {
        let dir = try makeTempDirectory()
        defer { try? FileManager.default.removeItem(at: dir) }

        let coverURLString = "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/coda0c.jpg"
        let wideURLString = "https://images.igdb.com/igdb/image/upload/t_1080p/wide01.jpg"
        let page = try makeRawPageJSON(
            revision: 1797036606,
            games: [
                makeRawGame(
                    id: "fortnite",
                    igdbId: 1905,
                    name: "Fortnite",
                    platforms: ["iOS", "Android", "PC (Microsoft Windows)", "PlayStation 5"],
                    cover: coverURLString,
                    wide: wideURLString,
                    profiles: ["BATTLE_ROYALE_COMPETITIVE"],
                    confirmedRegions: ["sa-east-1"],
                    suggestedRegions: []
                ),
                makeRawGame(
                    id: "hybrid-game",
                    igdbId: 9999,
                    name: "Hybrid Game",
                    platforms: ["PC (Microsoft Windows)"],
                    profiles: ["BATTLE_ROYALE_COMPETITIVE", "CASUAL_REALTIME"],
                    confirmedRegions: [],
                    suggestedRegions: ["us-east-1", "eu-central-1"]
                ),
                makeRawGame(
                    id: "android-only",
                    igdbId: 8888,
                    name: "Android Exclusive",
                    platforms: ["Android"],
                    profiles: ["MOBILE_REALTIME"],
                    confirmedRegions: ["sa-east-1"],
                    suggestedRegions: []
                )
            ]
        )

        let transport = MockCatalogV2Transport(handler: { _, _ in
            LagcheckCatalogHTTPResponse(statusCode: 200, body: page, etag: "\"rev-1797036606\"")
        })
        let repo = LagcheckCatalogRepository(transport: transport, cacheDirectory: dir)
        let snapshotResult = await repo.refresh(pinnedIDs: [], force: false)
        let snapshot = try XCTUnwrap(snapshotResult)

        let mapping = LagcheckCatalogMapping(snapshot: snapshot)
        let payload = mapping.makeRemoteCatalogPayload()
        XCTAssertEqual(payload, snapshot.toRemoteCatalogPayload())

        XCTAssertEqual(payload.schemaVersion, RemoteCatalogVerifier.routedCatalogSchemaVersion)
        XCTAssertEqual(payload.catalogVersion, "remote-1797036606")
        XCTAssertEqual(payload.profiles, snapshot.profiles)
        XCTAssertEqual(payload.regions, snapshot.beacons)
        XCTAssertEqual(payload.games.map(\.id), ["fortnite", "hybrid-game"])

        let fortnite = try XCTUnwrap(payload.games.first(where: { $0.id == "fortnite" }))
        XCTAssertEqual(fortnite.contexts.count, 1)
        let fortniteContext = try XCTUnwrap(fortnite.contexts.first)
        XCTAssertEqual(fortniteContext.market, "BR")
        XCTAssertEqual(fortniteContext.platforms, [.iphone, .pc, .playstation])
        XCTAssertEqual(fortniteContext.profileID, "BATTLE_ROYALE_COMPETITIVE")
        XCTAssertEqual(fortniteContext.availability, .available)
        XCTAssertEqual(fortniteContext.routes?.count, 1)
        let route = try XCTUnwrap(fortniteContext.routes?.first)
        XCTAssertEqual(route.id, "fortnite-aws")
        XCTAssertEqual(route.kind, .awsFallback)
        XCTAssertEqual(route.status, .active)
        XCTAssertEqual(route.regionID, "sa-east-1")
        XCTAssertEqual(route.strategy, .genericRegion)
        XCTAssertEqual(route.confidence, .medium)
        XCTAssertEqual(route.precisionKey, "regionalReference")

        // Resolvedor existente aceita o payload sem mudar nenhum tipo do domínio.
        let requestContext = GameContext(gameID: "fortnite", market: "BR", platform: .iphone)
        let resolution = try RemoteCatalogVerifier.resolve(requestContext, in: payload)
        guard case .available(let resolved) = resolution else {
            XCTFail("esperava contexto resolvido como disponível")
            return
        }
        XCTAssertEqual(resolved.catalogVersion, "remote-1797036606")
        XCTAssertEqual(resolved.profileID, .battleRoyaleCompetitive)
        XCTAssertEqual(resolved.regionID, "sa-east-1")
        XCTAssertEqual(resolved.routeID, "fortnite-aws")
        XCTAssertEqual(resolved.routeKind, .awsFallback)
        XCTAssertEqual(resolved.strategy, .genericRegion)
        XCTAssertEqual(resolved.confidence, .medium)
        XCTAssertEqual(resolved.precisionKey, "regionalReference")

        let routePlan = try XCTUnwrap(RemoteCatalogVerifier.automaticRoutePlan(requestContext, in: payload))
        XCTAssertTrue(routePlan.ownedCandidates.isEmpty)
        XCTAssertEqual(routePlan.fallback.regionID, "sa-east-1")

        let regionalSnapshot = try RemoteCatalogVerifier.regionalSelectionSnapshot(requestContext, in: payload)
        XCTAssertEqual(regionalSnapshot.candidates.count, snapshot.beacons.count)

        // Funções auxiliares à parte.
        XCTAssertNil(mapping.candidateProfileIDs("fortnite"))
        XCTAssertEqual(
            mapping.candidateProfileIDs("hybrid-game"),
            Set([.battleRoyaleCompetitive, .casualRealtime])
        )
        XCTAssertEqual(mapping.coverURL("fortnite"), URL(string: coverURLString))
        XCTAssertEqual(mapping.wideURL("fortnite"), URL(string: wideURLString))
        XCTAssertEqual(mapping.category("fortnite"), "Battle Royale")
        XCTAssertEqual(mapping.confirmedRegions("fortnite"), ["sa-east-1"])
        XCTAssertEqual(mapping.suggestedRegions("fortnite"), [])
        XCTAssertEqual(mapping.confirmedRegions("hybrid-game"), [])
        XCTAssertEqual(mapping.suggestedRegions("hybrid-game"), ["us-east-1", "eu-central-1"])
        XCTAssertNil(mapping.coverURL("inexistente"))
        XCTAssertNil(mapping.category("inexistente"))
        XCTAssertEqual(mapping.confirmedRegions("inexistente"), [])
        XCTAssertEqual(mapping.suggestedRegions("inexistente"), [])
    }

    // MARK: - Helpers

    private func makeTempDirectory() throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("LagcheckCatalogRepositoryTests-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func makeSampleRegions() -> [RemoteCatalogRegion] {
        GlobalProbeRegistry.allRegions.map { region in
            RemoteCatalogRegion(
                id: region.id,
                label: [
                    "pt-BR": region.labelPtBR,
                    "en": region.labelEN,
                    "es": region.labelES
                ],
                probe: region.probeDestination
            )
        }
    }

    private func makeSampleProfiles() -> [RemoteCatalogProfile] {
        let json = """
        [
            {"id":"BATTLE_ROYALE_COMPETITIVE","ruleVersion":"pilot-2026.09.08.1"},
            {"id":"MOBILE_REALTIME","ruleVersion":"mobile-realtime-2026.09.08.1"},
            {"id":"CASUAL_REALTIME","ruleVersion":"casual-realtime-2026.09.08.1"}
        ]
        """
        return (try? JSONDecoder().decode([RemoteCatalogProfile].self, from: Data(json.utf8))) ?? []
    }

    private func makeRawGame(
        id: String,
        igdbId: Int,
        name: String,
        platforms: [String] = ["iOS", "PC (Microsoft Windows)"],
        cover: String? = "https://images.igdb.com/igdb/image/upload/t_cover_big_2x/coda0c.jpg",
        wide: String? = nil,
        profiles: [String]? = nil,
        confirmedRegions: [String] = ["sa-east-1"],
        suggestedRegions: [String] = []
    ) -> [String: Any] {
        var artwork: [String: Any] = [:]
        artwork["cover"] = cover.map { $0 as Any } ?? NSNull()
        artwork["wide"] = wide.map { $0 as Any } ?? NSNull()

        return [
            "id": id,
            "igdbId": igdbId,
            "name": name,
            "platforms": platforms,
            "artwork": artwork,
            "isBaseGame": true,
            "networkMultiplayer": true,
            "onlineProof": "igdb_mmo_battle_royale",
            "profiles": profiles.map { $0 as Any } ?? NSNull(),
            "classification": [
                "genres": ["Shooter"],
                "themes": ["Action"],
                "keywords": ["battle royale"],
                "gameModes": ["Battle Royale"],
                "playerPerspectives": [],
                "franchises": [],
                "onlineMax": 100,
                "onlineCoop": true
            ],
            "regions": [
                "confirmed": confirmedRegions,
                "suggested": suggestedRegions
            ]
        ]
    }

    private func makeRawPageJSON(
        revision: Int64,
        games: [[String: Any]],
        nextCursor: String? = nil
    ) throws -> Data {
        let beacons: [[String: Any]] = GlobalProbeRegistry.allRegions.map { region in
            [
                "id": region.id,
                "label": [
                    "pt-BR": region.labelPtBR,
                    "en": region.labelEN,
                    "es": region.labelES
                ],
                "probe": [
                    "host": region.host,
                    "port": Int(region.port),
                    "protocolKind": "gameLiftPing"
                ]
            ]
        }
        let profiles: [[String: Any]] = [
            ["id": "BATTLE_ROYALE_COMPETITIVE", "ruleVersion": "pilot-2026.09.08.1"],
            ["id": "MOBILE_REALTIME", "ruleVersion": "mobile-realtime-2026.09.08.1"],
            ["id": "CASUAL_REALTIME", "ruleVersion": "casual-realtime-2026.09.08.1"]
        ]
        var payload: [String: Any] = [
            "schemaVersion": 4,
            "revision": revision,
            "beacons": beacons,
            "profiles": profiles,
            "games": games
        ]
        payload["nextCursor"] = nextCursor.map { $0 as Any } ?? NSNull()
        return try JSONSerialization.data(withJSONObject: payload)
    }
}

private actor MockCatalogV2Transport: LagcheckCatalogHTTPTransport {
    struct RecordedRequest: Sendable {
        let url: URL
        let etag: String?
    }

    private let handler: @Sendable (URL, String?) throws -> LagcheckCatalogHTTPResponse
    private(set) var requests: [RecordedRequest] = []

    init(handler: @escaping @Sendable (URL, String?) throws -> LagcheckCatalogHTTPResponse) {
        self.handler = handler
    }

    func fetch(url: URL, etag: String?) async throws -> LagcheckCatalogHTTPResponse {
        requests.append(RecordedRequest(url: url, etag: etag))
        return try handler(url, etag)
    }
}

private final class MutableTestClock: @unchecked Sendable {
    private let lock = NSLock()
    private var current: Date

    init(now: Date) {
        self.current = now
    }

    var now: Date {
        lock.lock()
        defer { lock.unlock() }
        return current
    }

    func advance(by interval: TimeInterval) {
        lock.lock()
        defer { lock.unlock() }
        current = current.addingTimeInterval(interval)
    }
}

private final class MutableTestBox<Value: Sendable>: @unchecked Sendable {
    private let lock = NSLock()
    private var storage: Value

    init(value: Value) {
        self.storage = value
    }

    var value: Value {
        get {
            lock.lock()
            defer { lock.unlock() }
            return storage
        }
        set {
            lock.lock()
            defer { lock.unlock() }
            storage = newValue
        }
    }
}
