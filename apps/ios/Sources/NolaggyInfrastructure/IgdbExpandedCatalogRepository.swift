import Foundation
import NolaggyDomain

/// Catálogo complementar da Decisão 171. Ele só descreve descoberta. A
/// classificação continua no motor e a rota continua vindo do catálogo de
/// medição validado, portanto este arquivo nunca carrega host, porta ou score.
public actor IgdbExpandedCatalogRepository {
    public static let maximumPayloadBytes = 5 * 1024 * 1024
    public static let endpoint = URL(string: "https://lagcheck.signallq.com/v1/catalog/igdb/expanded-v1.json")!
    public static let minimumSyncInterval: TimeInterval = 6 * 60 * 60
    private static let lastSyncDefaultsKey = "lagcheck.igdb-expanded-v1.last-sync"

    public struct Payload: Codable, Equatable, Sendable {
        public let schemaVersion: Int
        public let revision: Int
        public let results: [IgdbCatalogEntry]
    }

    private var syncing = false
    private let bundledData: Data
    private let remoteURL: URL
    private let transport: any IgdbCatalogHTTPTransport
    private let cacheURL: URL

    public init(
        bundledData: Data = IgdbExpandedCatalogRepository.bundledData(),
        remoteURL: URL = endpoint,
        transport: any IgdbCatalogHTTPTransport = URLSessionIgdbCatalogTransport(),
        cacheDirectory: URL? = nil
    ) {
        self.bundledData = bundledData
        self.remoteURL = remoteURL
        self.transport = transport
        let directory = cacheDirectory ?? FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("lagcheck-catalog", isDirectory: true)
        self.cacheURL = directory.appendingPathComponent("igdb-expanded-v1.json")
    }

    public func loadLocal() -> Payload {
        let bundled = (try? Self.decodeAndValidate(bundledData)) ?? Payload(schemaVersion: 1, revision: 0, results: [])
        guard let data = try? Data(contentsOf: cacheURL),
              let cached = try? Self.decodeAndValidate(data),
              cached.revision > bundled.revision else { return bundled }
        return cached
    }

    /// Falha de rede, contrato ou escrita não afeta o catálogo local existente.
    public func syncIfNewer(than current: Payload) async -> Payload? {
        let now = Date().timeIntervalSince1970
        let lastSync = UserDefaults.standard.double(forKey: Self.lastSyncDefaultsKey)
        guard !syncing, now - lastSync >= Self.minimumSyncInterval else { return nil }
        syncing = true
        defer { syncing = false }
        guard let response = await transport.fetch(url: remoteURL), response.statusCode == 200,
              let candidate = try? Self.decodeAndValidate(response.data),
              candidate.revision > current.revision else {
            UserDefaults.standard.set(now, forKey: Self.lastSyncDefaultsKey)
            return nil
        }
        let directory = cacheURL.deletingLastPathComponent()
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            try response.data.write(to: cacheURL, options: .atomic)
            UserDefaults.standard.set(now, forKey: Self.lastSyncDefaultsKey)
            return candidate
        } catch {
            return nil
        }
    }

    public static func bundledData(bundle: Bundle? = nil) -> Data {
        let resolvedBundle = bundle ?? Bundle(for: ExpandedCatalogBundleMarker.self)
        guard let url = resolvedBundle.url(forResource: "expanded-v1", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return Data() }
        return data
    }

    public static func decodeAndValidate(_ data: Data) throws -> Payload {
        guard !data.isEmpty, data.count <= maximumPayloadBytes else { throw CatalogError.invalidPayload }
        let payload = try JSONDecoder().decode(Payload.self, from: data)
        guard payload.schemaVersion == 1, payload.revision >= 1, (1...10_000).contains(payload.results.count) else { throw CatalogError.invalidPayload }
        var ids = Set<Int>()
        for entry in payload.results {
            guard entry.igdbId > 0, ids.insert(entry.igdbId).inserted,
                  entry.isBaseGame, entry.networkMultiplayer,
                  !entry.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                  !entry.platforms.isEmpty,
                  entry.profileClassification.eligible,
                  entry.platforms.allSatisfy(Self.isValidPlatform),
                  entry.artworkCandidates.allSatisfy(Self.isSafeArtwork)
            else { throw CatalogError.invalidPayload }
        }
        return payload
    }

    public static func platform(for raw: String) -> Platform? {
        switch raw {
        case "ios": return .iphone
        case "playstation 4", "playstation 5": return .playstation
        case "xbox one", "xbox series x|s": return .xbox
        case "nintendo switch", "nintendo switch 2": return .nintendo
        case "pc (microsoft windows)": return .pc
        default: return nil
        }
    }

    /// O contrato publicado usa os nomes IGDB em minúsculas. Android é um
    /// sinal de catálogo válido, embora o modelo de contexto atual agrupe o
    /// teste mobile em iPhone. Nenhuma plataforma desconhecida é promovida.
    private static func isValidPlatform(_ raw: String) -> Bool {
        raw == "android" || platform(for: raw) != nil
    }

    public static func preferredPlatform(for entry: IgdbCatalogEntry) -> Platform? {
        let available = Set(entry.platforms.compactMap(platform(for:)))
        return [.iphone, .pc, .playstation, .xbox, .nintendo].first(where: available.contains)
    }

    private static func isSafeArtwork(_ artwork: IgdbArtworkCandidate) -> Bool {
        artwork.source == "igdb" && artwork.url.range(
            of: #"^https://images\.igdb\.com/igdb/image/upload/t_cover_big/[A-Za-z0-9_-]+\.jpg$"#,
            options: .regularExpression
        ) != nil
    }

    public enum CatalogError: Error { case invalidPayload }
}

final class ExpandedCatalogBundleMarker {}
