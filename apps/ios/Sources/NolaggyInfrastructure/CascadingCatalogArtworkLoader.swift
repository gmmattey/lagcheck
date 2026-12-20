import CryptoKit
import Foundation
import NolaggyDomain

/// Decisão 159 (só Android e iOS): carrega a primeira arte oficial válida na
/// cascata IGDB → Steam → Apple, com cache local em disco. Nunca decide o
/// fallback para a arte autoral local — isso é responsabilidade da UI, que
/// sempre tem o recurso local como piso garantido, mesmo com a lista de
/// candidatos vazia ou toda inválida.
///
/// Implementado à parte de `VerifiedRemoteArtworkLoader` (que resolve a arte
/// autoral assinada do próprio catálogo) para não alterar seu comportamento
/// já testado extensivamente — mudança cirúrgica, zero risco cruzado.
public actor CascadingCatalogArtworkLoader {
    public static let maximumArtworkBytes = 8 * 1024 * 1024
    private static let allowedMIMETypes: Set<String> = ["image/png", "image/jpeg", "image/webp"]
    private static let cacheTTL: TimeInterval = 24 * 60 * 60

    private let session: URLSession
    private let directory: URL

    public init(session: URLSession = .shared, cacheDirectory: URL? = nil) {
        self.session = session
        directory = cacheDirectory ?? FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("lagcheck-artwork-igdb", isDirectory: true)
    }

    public func loadFirstValidImage(candidates: [RemoteCatalogArtworkCandidate]) async -> Data? {
        for candidate in candidates {
            guard let url = URL(string: candidate.url), url.scheme == "https" else { continue }
            if let data = await fetchValidated(url: url) {
                return data
            }
        }
        return nil
    }

    /// Lê apenas o cache local em disco (sem disparar rede e ignorando TTL de 24 h)
    /// para gerar a miniatura do widget sem depender de conexão.
    public func cachedImageData(candidates: [RemoteCatalogArtworkCandidate]) -> Data? {
        for candidate in candidates {
            guard let url = URL(string: candidate.url), url.scheme == "https" else { continue }
            let file = cacheFile(for: url)
            if let cached = try? Data(contentsOf: file),
               !cached.isEmpty, cached.count <= Self.maximumArtworkBytes {
                return cached
            }
        }
        return nil
    }

    private func fetchValidated(url: URL) async -> Data? {
        let file = cacheFile(for: url)
        let cached = (try? Data(contentsOf: file))
        let modified = (try? file.resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate
        if let cached, let modified, Date().timeIntervalSince(modified) < Self.cacheTTL {
            return cached
        }

        var request = URLRequest(url: url)
        request.timeoutInterval = 8
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.setValue("image/png,image/jpeg,image/webp", forHTTPHeaderField: "Accept")

        guard let (data, response) = try? await session.data(for: request),
              let http = response as? HTTPURLResponse, http.statusCode == 200,
              Self.allowedMIMETypes.contains(http.mimeType ?? ""),
              !data.isEmpty, data.count <= Self.maximumArtworkBytes
        else {
            return cached
        }

        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        try? data.write(to: file, options: .atomic)
        return data
    }

    private func cacheFile(for url: URL) -> URL {
        let digest = SHA256.hash(data: Data(url.absoluteString.utf8)).map { String(format: "%02x", $0) }.joined()
        return directory.appendingPathComponent(digest)
    }
}
