import XCTest
import NolaggyDomain
@testable import NolaggyInfrastructure

final class CascadingCatalogArtworkLoaderTests: XCTestCase {
    func testUsesFirstValidCandidateAndNeverCallsTheNext() async throws {
        let directory = temporaryDirectory()
        defer { try? FileManager.default.removeItem(at: directory) }
        CascadingArtworkProtocol.requestedHosts = []
        let loader = makeLoader(directory: directory)
        let data = await loader.loadFirstValidImage(candidates: [
            RemoteCatalogArtworkCandidate(source: "igdb", url: "https://valid.example.com/a.png"),
            RemoteCatalogArtworkCandidate(source: "steam", url: "https://must-not-be-called.example.com/b.png")
        ])
        XCTAssertEqual(data, CascadingArtworkProtocol.png)
        XCTAssertFalse(CascadingArtworkProtocol.requestedHosts.contains("must-not-be-called.example.com"))
    }

    func testFallsBackSilentlyToTheNextCandidateOnFailure() async throws {
        let directory = temporaryDirectory()
        defer { try? FileManager.default.removeItem(at: directory) }
        let loader = makeLoader(directory: directory)
        let data = await loader.loadFirstValidImage(candidates: [
            RemoteCatalogArtworkCandidate(source: "igdb", url: "https://broken.example.com/missing.png"),
            RemoteCatalogArtworkCandidate(source: "steam", url: "https://valid.example.com/b.png")
        ])
        XCTAssertEqual(data, CascadingArtworkProtocol.png)
    }

    func testEmptyOrAllInvalidCandidatesReturnNilWithoutThrowing() async throws {
        let directory = temporaryDirectory()
        defer { try? FileManager.default.removeItem(at: directory) }
        let loader = makeLoader(directory: directory)
        let emptyResult = await loader.loadFirstValidImage(candidates: [])
        XCTAssertNil(emptyResult)
        let allInvalidResult = await loader.loadFirstValidImage(candidates: [
            RemoteCatalogArtworkCandidate(source: "igdb", url: "http://plain-http.example.com/a.png"),
            RemoteCatalogArtworkCandidate(source: "igdb", url: "https://broken.example.com/missing.png")
        ])
        XCTAssertNil(allInvalidResult)
    }

    func testCachedImageDataReadsDiskWithoutNetworkCallsEvenAfterTTL() async throws {
        let directory = temporaryDirectory()
        defer { try? FileManager.default.removeItem(at: directory) }
        let loader = makeLoader(directory: directory)
        let url = "https://valid.example.com/cached.png"
        _ = await loader.loadFirstValidImage(candidates: [RemoteCatalogArtworkCandidate(source: "igdb", url: url)])

        // Retrodata o arquivo para além do TTL de 24h e garante leitura sem nenhuma chamada de rede
        let files = try FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)
        XCTAssertEqual(files.count, 1)
        try FileManager.default.setAttributes(
            [.modificationDate: Date().addingTimeInterval(-48 * 3600)],
            ofItemAtPath: files[0].path
        )

        CascadingArtworkProtocol.requestedHosts = []
        let cached = await loader.cachedImageData(candidates: [RemoteCatalogArtworkCandidate(source: "igdb", url: url)])
        XCTAssertEqual(cached, CascadingArtworkProtocol.png)
        XCTAssertTrue(CascadingArtworkProtocol.requestedHosts.isEmpty)
    }

    private func temporaryDirectory() -> URL {
        FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
    }

    private func makeLoader(directory: URL) -> CascadingCatalogArtworkLoader {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [CascadingArtworkProtocol.self]
        return CascadingCatalogArtworkLoader(session: URLSession(configuration: configuration), cacheDirectory: directory)
    }
}

private final class CascadingArtworkProtocol: URLProtocol, @unchecked Sendable {
    static let png = Data(base64Encoded: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=")!
    nonisolated(unsafe) static var requestedHosts: [String] = []

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let url = request.url!
        if let host = url.host { Self.requestedHosts.append(host) }
        if url.host == "broken.example.com" {
            client?.urlProtocol(self, didFailWithError: URLError(.fileDoesNotExist))
            return
        }
        let response = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: ["Content-Type": "image/png"])!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Self.png)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}
