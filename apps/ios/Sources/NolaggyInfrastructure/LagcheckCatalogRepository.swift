import Foundation
import LagCheckEngine
import NolaggyDomain

/// Resposta HTTP crua do catálogo remoto v2 (`shared/catalog/CONTRATO_V2.md`).
public struct LagcheckCatalogHTTPResponse: Equatable, Sendable {
    public let statusCode: Int
    public let body: Data
    public let etag: String?

    public init(statusCode: Int, body: Data, etag: String? = nil) {
        self.statusCode = statusCode
        self.body = body
        self.etag = etag
    }
}

/// Transporte injetável para o catálogo remoto v2.
public protocol LagcheckCatalogHTTPTransport: Sendable {
    func fetch(url: URL, etag: String?) async throws -> LagcheckCatalogHTTPResponse
}

public struct URLSessionLagcheckCatalogTransport: LagcheckCatalogHTTPTransport {
    public static let defaultTimeout: TimeInterval = 8

    private let session: URLSession
    private let timeout: TimeInterval

    public init(
        session: URLSession = .shared,
        timeout: TimeInterval = URLSessionLagcheckCatalogTransport.defaultTimeout
    ) {
        self.session = session
        self.timeout = timeout
    }

    public func fetch(url: URL, etag: String?) async throws -> LagcheckCatalogHTTPResponse {
        var request = URLRequest(url: url)
        request.timeoutInterval = timeout
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let etag, !etag.isEmpty {
            request.setValue(etag, forHTTPHeaderField: "If-None-Match")
        }
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw URLError(.badServerResponse)
        }
        return LagcheckCatalogHTTPResponse(
            statusCode: http.statusCode,
            body: data,
            etag: http.value(forHTTPHeaderField: "ETag")
        )
    }
}

/// Jogo já validado e normalizado pelo motor compartilhado (`RemoteCatalogV2` / Decisão 177).
public struct LagcheckCatalogGame: Codable, Equatable, Hashable, Sendable, Identifiable {
    public let id: String
    public let igdbId: Int64
    public let name: String
    public let category: String
    public let platformKeys: [String]
    public let profileIds: [String]
    public let coverUrl: String?
    public let wideUrl: String?
    public let confirmedRegions: [String]
    public let suggestedRegions: [String]
    public let manualRegion: Bool

    public init(
        id: String,
        igdbId: Int64,
        name: String,
        category: String,
        platformKeys: [String],
        profileIds: [String],
        coverUrl: String? = nil,
        wideUrl: String? = nil,
        confirmedRegions: [String] = [],
        suggestedRegions: [String] = [],
        manualRegion: Bool = false
    ) {
        self.id = id
        self.igdbId = igdbId
        self.name = name
        self.category = category
        self.platformKeys = platformKeys
        self.profileIds = profileIds
        self.coverUrl = coverUrl
        self.wideUrl = wideUrl
        self.confirmedRegions = confirmedRegions
        self.suggestedRegions = suggestedRegions
        self.manualRegion = manualRegion
    }

    private enum CodingKeys: String, CodingKey {
        case id
        case igdbId
        case name
        case category
        case platformKeys
        case profileIds
        case coverUrl
        case wideUrl
        case confirmedRegions
        case suggestedRegions
        case manualRegion
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        id = try container.decode(String.self, forKey: .id)
        igdbId = try container.decode(Int64.self, forKey: .igdbId)
        name = try container.decode(String.self, forKey: .name)
        category = try container.decode(String.self, forKey: .category)
        platformKeys = try container.decode([String].self, forKey: .platformKeys)
        profileIds = try container.decode([String].self, forKey: .profileIds)
        coverUrl = try container.decodeIfPresent(String.self, forKey: .coverUrl)
        wideUrl = try container.decodeIfPresent(String.self, forKey: .wideUrl)
        confirmedRegions = try container.decodeIfPresent([String].self, forKey: .confirmedRegions) ?? []
        suggestedRegions = try container.decodeIfPresent([String].self, forKey: .suggestedRegions) ?? []
        manualRegion = try container.decodeIfPresent(Bool.self, forKey: .manualRegion) ?? false
    }
}

/// Estado persistido do catálogo remoto v2 (`catalog-v2.json`).
public struct LagcheckCatalogSnapshot: Codable, Equatable, Sendable {
    public let fetchedAt: Date
    public let etag: String?
    public let revision: Int64
    public let beacons: [RemoteCatalogRegion]
    public let profiles: [RemoteCatalogProfile]
    public let games: [LagcheckCatalogGame]
    public let nextCursor: String?

    public init(
        fetchedAt: Date,
        etag: String?,
        revision: Int64,
        beacons: [RemoteCatalogRegion],
        profiles: [RemoteCatalogProfile],
        games: [LagcheckCatalogGame],
        nextCursor: String?
    ) {
        self.fetchedAt = fetchedAt
        self.etag = etag
        self.revision = revision
        self.beacons = beacons
        self.profiles = profiles
        self.games = games
        self.nextCursor = nextCursor
    }
}

/// Camada de dados do catálogo remoto v2 no iOS (Decisão 177).
/// Nenhum arquivo de jogos acompanha o app: toda resposta passa pelo motor KMP
/// (`LagCheckEngine.shared.normalizeCatalogV2`) e o cache local persiste de forma atômica.
public actor LagcheckCatalogRepository {
    public typealias Snapshot = LagcheckCatalogSnapshot
    public typealias Game = LagcheckCatalogGame

    public static let defaultBaseURL = URL(string: "https://lagcheck.signallq.com/v2/catalog")!
    public static let refreshInterval: TimeInterval = 24 * 60 * 60
    public static let pageLimit = 50
    public static let maximumRefreshPages = 4
    public static let minimumBeaconCount = 20
    public static let minimumSearchLength = 2
    public static let maximumSearchLength = 60
    public static let cacheDirectoryName = "lagcheck-catalog"
    public static let cacheFileName = "catalog-v2.json"

    private let baseURL: URL
    private let transport: any LagcheckCatalogHTTPTransport
    private let cacheURL: URL
    private let clock: @Sendable () -> Date

    private var cachedSnapshot: Snapshot?
    private var hasLoadedDiskCache = false

    public init(
        baseURL: URL = LagcheckCatalogRepository.defaultBaseURL,
        transport: any LagcheckCatalogHTTPTransport = URLSessionLagcheckCatalogTransport(),
        cacheDirectory: URL? = nil,
        clock: @escaping @Sendable () -> Date = { Date() }
    ) {
        self.baseURL = baseURL
        self.transport = transport
        let directory = cacheDirectory ?? (
            FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
                ?? FileManager.default.temporaryDirectory
        ).appendingPathComponent(Self.cacheDirectoryName, isDirectory: true)
        self.cacheURL = directory.appendingPathComponent(Self.cacheFileName)
        self.clock = clock
    }

    /// Retorna o cache local de qualquer idade. Mesmo vencido e sem rede, continua valendo.
    public func snapshot() -> Snapshot? {
        if let cachedSnapshot {
            return cachedSnapshot
        }
        guard !hasLoadedDiskCache else {
            return nil
        }
        hasLoadedDiskCache = true
        guard let loaded = loadPersistedSnapshot() else {
            return nil
        }
        cachedSnapshot = loaded
        return loaded
    }

    /// Atualiza o catálogo remoto se o cache estiver ausente, vencido (>= 24 h) ou com `force == true`.
    /// Falha em qualquer página devolve `nil` e mantém o cache anterior intacto.
    public func refresh(pinnedIDs: [String] = [], force: Bool = false) async -> Snapshot? {
        let current = snapshot()
        let now = clock()

        if !force, let current {
            let elapsed = now.timeIntervalSince(current.fetchedAt)
            if elapsed >= 0, elapsed < Self.refreshInterval {
                return nil
            }
        }

        guard let firstPageURL = makeGamesURL(cursor: nil, limit: Self.pageLimit) else {
            return nil
        }

        let firstResponse: LagcheckCatalogHTTPResponse
        do {
            firstResponse = try await transport.fetch(url: firstPageURL, etag: current?.etag)
        } catch {
            return nil
        }

        if firstResponse.statusCode == 304 {
            guard let current else {
                return nil
            }
            let renewedETag = firstResponse.etag.flatMap { $0.isEmpty ? nil : $0 } ?? current.etag
            let renewed = Snapshot(
                fetchedAt: now,
                etag: renewedETag,
                revision: current.revision,
                beacons: current.beacons,
                profiles: current.profiles,
                games: current.games,
                nextCursor: current.nextCursor
            )
            guard persist(renewed) else {
                return nil
            }
            cachedSnapshot = renewed
            hasLoadedDiskCache = true
            return renewed
        }

        guard firstResponse.statusCode == 200,
              let firstPage = Self.normalizeAndDecode(firstResponse.body) else {
            return nil
        }

        var mergedGames: [Game] = []
        var gameIndexByID: [String: Int] = [:]
        Self.mergeGames(
            into: &mergedGames,
            indexByID: &gameIndexByID,
            incoming: firstPage.games,
            replaceExisting: false
        )

        var cursor = firstPage.nextCursor
        var pagesFetched = 1

        while let nextCursor = cursor, !nextCursor.isEmpty, pagesFetched < Self.maximumRefreshPages {
            guard let pageURL = makeGamesURL(cursor: nextCursor, limit: Self.pageLimit) else {
                return nil
            }
            let pageResponse: LagcheckCatalogHTTPResponse
            do {
                pageResponse = try await transport.fetch(url: pageURL, etag: nil)
            } catch {
                return nil
            }
            guard pageResponse.statusCode == 200,
                  let page = Self.normalizeAndDecode(pageResponse.body) else {
                return nil
            }
            Self.mergeGames(
                into: &mergedGames,
                indexByID: &gameIndexByID,
                incoming: page.games,
                replaceExisting: false
            )
            cursor = page.nextCursor
            pagesFetched += 1
        }

        let cachedGamesByID: [String: Game] = Dictionary(
            (current?.games ?? []).map { ($0.id, $0) },
            uniquingKeysWith: { first, _ in first }
        )

        var seenPinned = Set<String>()
        for rawID in pinnedIDs {
            let id = rawID.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !id.isEmpty, seenPinned.insert(id).inserted, gameIndexByID[id] == nil else {
                continue
            }
            guard let gameURL = makeGameURL(id: id) else {
                if let fallback = cachedGamesByID[id] {
                    Self.mergeGames(
                        into: &mergedGames,
                        indexByID: &gameIndexByID,
                        incoming: [fallback],
                        replaceExisting: false
                    )
                }
                continue
            }
            do {
                let pinResponse = try await transport.fetch(url: gameURL, etag: nil)
                if pinResponse.statusCode == 404 {
                    continue
                }
                if pinResponse.statusCode == 200,
                   let pinPage = Self.normalizeAndDecode(pinResponse.body) {
                    if let matched = pinPage.games.first(where: { $0.id == id }) {
                        Self.mergeGames(
                            into: &mergedGames,
                            indexByID: &gameIndexByID,
                            incoming: [matched],
                            replaceExisting: false
                        )
                    }
                    continue
                }
                if let fallback = cachedGamesByID[id] {
                    Self.mergeGames(
                        into: &mergedGames,
                        indexByID: &gameIndexByID,
                        incoming: [fallback],
                        replaceExisting: false
                    )
                }
            } catch {
                if let fallback = cachedGamesByID[id] {
                    Self.mergeGames(
                        into: &mergedGames,
                        indexByID: &gameIndexByID,
                        incoming: [fallback],
                        replaceExisting: false
                    )
                }
            }
        }

        let updated = Snapshot(
            fetchedAt: now,
            etag: firstResponse.etag.flatMap { $0.isEmpty ? nil : $0 },
            revision: firstPage.revision,
            beacons: firstPage.beacons,
            profiles: firstPage.profiles,
            games: mergedGames,
            nextCursor: cursor
        )
        guard persist(updated) else {
            return nil
        }
        cachedSnapshot = updated
        hasLoadedDiskCache = true
        return updated
    }

    /// Carrega a próxima página pelo `nextCursor`, acrescenta sem duplicar e persiste sem alterar `fetchedAt`.
    public func loadMore() async -> Snapshot? {
        guard let current = snapshot(),
              let cursor = current.nextCursor, !cursor.isEmpty,
              let url = makeGamesURL(cursor: cursor, limit: Self.pageLimit) else {
            return nil
        }

        let response: LagcheckCatalogHTTPResponse
        do {
            response = try await transport.fetch(url: url, etag: nil)
        } catch {
            return nil
        }

        guard response.statusCode == 200,
              let page = Self.normalizeAndDecode(response.body) else {
            return nil
        }

        let latest = snapshot() ?? current
        var mergedGames = latest.games
        var gameIndexByID: [String: Int] = Dictionary(
            mergedGames.enumerated().map { ($0.element.id, $0.offset) },
            uniquingKeysWith: { first, _ in first }
        )
        Self.mergeGames(
            into: &mergedGames,
            indexByID: &gameIndexByID,
            incoming: page.games,
            replaceExisting: true
        )

        let updated = Snapshot(
            fetchedAt: latest.fetchedAt,
            etag: latest.etag,
            revision: latest.revision,
            beacons: page.beacons,
            profiles: page.profiles,
            games: mergedGames,
            nextCursor: page.nextCursor
        )
        guard persist(updated) else {
            return nil
        }
        cachedSnapshot = updated
        hasLoadedDiskCache = true
        return updated
    }

    /// Busca jogos no catálogo remoto (2 a 60 caracteres) e acrescenta/atualiza os achados no cache.
    public func search(_ query: String) async -> Snapshot? {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard (Self.minimumSearchLength...Self.maximumSearchLength).contains(trimmed.count),
              let url = makeSearchURL(query: trimmed, limit: Self.pageLimit) else {
            return nil
        }

        let response: LagcheckCatalogHTTPResponse
        do {
            response = try await transport.fetch(url: url, etag: nil)
        } catch {
            return nil
        }

        guard response.statusCode == 200,
              let page = Self.normalizeAndDecode(response.body) else {
            return nil
        }

        let current = snapshot()
        var mergedGames = current?.games ?? []
        var gameIndexByID: [String: Int] = Dictionary(
            mergedGames.enumerated().map { ($0.element.id, $0.offset) },
            uniquingKeysWith: { first, _ in first }
        )
        Self.mergeGames(
            into: &mergedGames,
            indexByID: &gameIndexByID,
            incoming: page.games,
            replaceExisting: true
        )

        let updated = Snapshot(
            fetchedAt: current?.fetchedAt ?? Date(timeIntervalSince1970: 0),
            etag: current?.etag,
            revision: current?.revision ?? page.revision,
            beacons: page.beacons,
            profiles: page.profiles,
            games: mergedGames,
            nextCursor: current?.nextCursor
        )
        guard persist(updated) else {
            return nil
        }
        cachedSnapshot = updated
        hasLoadedDiskCache = true
        return updated
    }

    // MARK: - Normalization & Persistence

    private struct NormalizedCatalogPage: Decodable {
        let revision: Int64
        let beacons: [RemoteCatalogRegion]
        let profiles: [RemoteCatalogProfile]
        let games: [Game]
        let nextCursor: String?
    }

    private static func normalizeAndDecode(_ body: Data) -> NormalizedCatalogPage? {
        guard !body.isEmpty,
              let rawJson = String(data: body, encoding: .utf8) else {
            return nil
        }
        let normalizedJson = LagCheckEngine.shared.normalizeCatalogV2(pageJson: rawJson)
        guard !normalizedJson.isEmpty,
              let normalizedData = normalizedJson.data(using: .utf8),
              let page = try? makeDecoder().decode(NormalizedCatalogPage.self, from: normalizedData),
              page.beacons.count >= minimumBeaconCount,
              !page.profiles.isEmpty else {
            return nil
        }
        return page
    }

    private static func mergeGames(
        into games: inout [Game],
        indexByID: inout [String: Int],
        incoming: [Game],
        replaceExisting: Bool
    ) {
        for game in incoming {
            if let existingIndex = indexByID[game.id] {
                if replaceExisting {
                    games[existingIndex] = game
                }
            } else {
                indexByID[game.id] = games.count
                games.append(game)
            }
        }
    }

    private func loadPersistedSnapshot() -> Snapshot? {
        guard let data = try? Data(contentsOf: cacheURL),
              !data.isEmpty,
              let decoded = try? Self.makeDecoder().decode(Snapshot.self, from: data),
              decoded.beacons.count >= Self.minimumBeaconCount,
              !decoded.profiles.isEmpty else {
            return nil
        }
        return decoded
    }

    private func persist(_ snapshot: Snapshot) -> Bool {
        let directory = cacheURL.deletingLastPathComponent()
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            let data = try Self.makeEncoder().encode(snapshot)
            try data.write(to: cacheURL, options: .atomic)
            return true
        } catch {
            return false
        }
    }

    private static func makeEncoder() -> JSONEncoder {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .secondsSince1970
        return encoder
    }

    private static func makeDecoder() -> JSONDecoder {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .secondsSince1970
        return decoder
    }

    // MARK: - URL Building

    private func makeGamesURL(cursor: String?, limit: Int) -> URL? {
        var components = URLComponents(
            url: baseURL.appendingPathComponent("games"),
            resolvingAgainstBaseURL: false
        )
        var items: [URLQueryItem] = []
        if let cursor, !cursor.isEmpty {
            items.append(URLQueryItem(name: "cursor", value: cursor))
        }
        items.append(URLQueryItem(name: "limit", value: String(limit)))
        components?.queryItems = items
        return components?.url
    }

    private func makeGameURL(id: String) -> URL? {
        guard !id.isEmpty,
              !id.contains("/"),
              !id.contains(".."),
              !id.contains("?"),
              !id.contains("#") else {
            return nil
        }
        return baseURL
            .appendingPathComponent("games")
            .appendingPathComponent(id)
    }

    private func makeSearchURL(query: String, limit: Int) -> URL? {
        var components = URLComponents(
            url: baseURL.appendingPathComponent("search"),
            resolvingAgainstBaseURL: false
        )
        components?.queryItems = [
            URLQueryItem(name: "q", value: query),
            URLQueryItem(name: "limit", value: String(limit))
        ]
        return components?.url
    }
}
