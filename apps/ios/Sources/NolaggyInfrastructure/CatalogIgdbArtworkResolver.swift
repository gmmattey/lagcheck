import Foundation
import NolaggyDomain

/// Decisão 159 (só Android e iOS): resolve e mantém em cache local (24 h)
/// os candidatos de capa vertical da IGDB (fallback Steam → Apple) para
/// qualquer jogo do catálogo usando a rota própria `/v1/catalog/igdb` no
/// Worker `lagcheck-site` — nunca usa rota de outro produto.
public actor CatalogIgdbArtworkResolver {
    public static let shared = CatalogIgdbArtworkResolver()
    private static let cacheTTL: TimeInterval = 24 * 60 * 60
    private static let failureCooldown: TimeInterval = 60

    private struct CachedEntry: Codable {
        let fetchedAt: TimeInterval
        let candidates: [RemoteCatalogArtworkCandidate]
    }

    private let client: IgdbCatalogClient
    private let cacheFileURL: URL
    private var memoryCache: [String: CachedEntry] = [:]
    private var failedAt: [String: TimeInterval] = [:]
    private var inFlight: [String: Task<[RemoteCatalogArtworkCandidate], Never>] = [:]
    private var hasLoadedDiskCache = false

    public init(
        client: IgdbCatalogClient = IgdbCatalogClient(),
        cacheDirectory: URL? = nil
    ) {
        self.client = client
        let dir = cacheDirectory ?? FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("lagcheck-artwork-igdb", isDirectory: true)
        self.cacheFileURL = dir.appendingPathComponent("catalog-igdb-candidates-v1.json")
    }

    public func candidates(forGameID gameID: String, name: String) async -> [RemoteCatalogArtworkCandidate] {
        let siteCandidates = SiteIgdbCoverRegistry.candidates(forGameID: gameID)
        if !siteCandidates.isEmpty {
            return siteCandidates
        }

        loadDiskCacheIfNeeded()

        let key = cacheKey(gameID: gameID, name: name)
        let now = Date().timeIntervalSince1970

        if let cached = memoryCache[key], !cached.candidates.isEmpty, (now - cached.fetchedAt) < Self.cacheTTL {
            return cached.candidates
        }
        if let lastFailure = failedAt[key], (now - lastFailure) < Self.failureCooldown {
            return memoryCache[key]?.candidates ?? []
        }
        if let existingTask = inFlight[key] {
            return await existingTask.value
        }

        let client = self.client
        let queryName = Self.searchQuery(forGameID: gameID, fallbackName: name)
        let task = Task<[RemoteCatalogArtworkCandidate], Never> {
            let entries = await client.search(query: queryName, limit: 5)
            return Self.selectCandidates(from: entries, matchingName: name, queryName: queryName)
        }
        inFlight[key] = task
        let resolved = await task.value
        inFlight[key] = nil

        if resolved.isEmpty {
            failedAt[key] = Date().timeIntervalSince1970
            return memoryCache[key]?.candidates ?? []
        }

        failedAt.removeValue(forKey: key)
        memoryCache[key] = CachedEntry(fetchedAt: Date().timeIntervalSince1970, candidates: resolved)
        persistDiskCache()
        return resolved
    }

    private func loadDiskCacheIfNeeded() {
        guard !hasLoadedDiskCache else { return }
        hasLoadedDiskCache = true
        guard let data = try? Data(contentsOf: cacheFileURL),
              let decoded = try? JSONDecoder().decode([String: CachedEntry].self, from: data) else {
            return
        }
        memoryCache = decoded
    }

    private func persistDiskCache() {
        let directory = cacheFileURL.deletingLastPathComponent()
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        guard let data = try? JSONEncoder().encode(memoryCache) else { return }
        try? data.write(to: cacheFileURL, options: .atomic)
    }

    private func cacheKey(gameID: String, name: String) -> String {
        let trimmedID = gameID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !trimmedID.isEmpty { return trimmedID }
        return Self.normalize(name)
    }

    private static func searchQuery(forGameID gameID: String, fallbackName: String) -> String {
        switch gameID.lowercased() {
        case "ea_fc", "ea-fc":
            return "EA Sports FC"
        case "cod_mobile", "cod-mobile", "call-of-duty-mobile":
            return "Call of Duty: Mobile"
        case "cs2":
            return "Counter-Strike 2"
        default:
            return fallbackName
        }
    }

    private static func selectCandidates(
        from entries: [IgdbCatalogEntry],
        matchingName name: String,
        queryName: String
    ) -> [RemoteCatalogArtworkCandidate] {
        let eligible = entries.filter { !$0.artworkCandidates.isEmpty }
        guard !eligible.isEmpty else { return [] }

        let targetNorm = normalize(name)
        let queryNorm = normalize(queryName)

        let chosen = eligible.first { normalize($0.name) == targetNorm }
            ?? eligible.first { normalize($0.name) == queryNorm }
            ?? eligible.first { $0.artworkCandidates.contains(where: { $0.source.lowercased() == "igdb" }) }
            ?? eligible.first

        guard let chosen else { return [] }
        let ordered = chosen.artworkCandidates.sorted { lhs, rhs in
            priority(for: lhs.source) < priority(for: rhs.source)
        }
        return ordered.map { RemoteCatalogArtworkCandidate(source: $0.source, url: $0.url) }
    }

    private static func priority(for source: String) -> Int {
        switch source.lowercased() {
        case "igdb": return 0
        case "steam": return 1
        case "apple": return 2
        default: return 3
        }
    }

    private static func normalize(_ value: String) -> String {
        value
            .folding(options: [.diacriticInsensitive, .caseInsensitive], locale: .current)
            .components(separatedBy: CharacterSet.alphanumerics.inverted)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
    }
}
