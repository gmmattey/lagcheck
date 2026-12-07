import Foundation
import LagCheckEngine

/// Decisão 159/160 (só Android e iOS): cliente da rota `/v1/catalog/igdb`
/// publicada no Worker `lagcheck-site`. Usado para buscar/consultar
/// metadados IGDB para expandir o catálogo de descoberta (categoria,
/// candidatos de arte, sinais de classificação) — o Worker nunca decide
/// `profileID`; a classificação roda aqui via `AutomaticProfileClassifier v1`
/// (motor KMP), chamado pela ponte JSON `LagCheckEngine.classifyIgdbSignals`
/// (ver `LagCheckEngineBridge.swift`). Um `IgdbCatalogEntry` é sempre
/// candidato de descoberta, nunca entra direto no catálogo de medição
/// (`catalog-v3`). Qualquer falha de rede/parse retorna vazio/nulo
/// silenciosamente; nunca derruba a tela.
public struct IgdbArtworkCandidate: Codable, Equatable, Sendable {
    public let source: String
    public let url: String
}

public struct IgdbClassificationSignalsDTO: Codable, Equatable, Sendable {
    public let genres: [String]
    public let themes: [String]
    public let keywords: [String]
    public let gameModes: [String]
    public let playerPerspectives: [String]
    public let franchises: [String]
    public let onlineMax: Int?
    public let onlineCoop: Bool?
}

public struct IgdbCatalogEntry: Codable, Equatable, Sendable {
    public let igdbId: Int
    public let slug: String?
    public let name: String
    public let category: String
    public let isBaseGame: Bool
    public let networkMultiplayer: Bool
    public let allowlisted: Bool
    public let platforms: [String]
    public let artworkCandidates: [IgdbArtworkCandidate]
    public let classification: IgdbClassificationSignalsDTO?

    /// Classifica os sinais via `AutomaticProfileClassifier v1` (Decisão 160). `classification`
    /// ausente (Worker antigo em cache) nunca derruba a leitura — vira sinais vazios, que o
    /// classificador trata como inelegível, nunca finge confiança. `platforms` vem do nível
    /// do jogo (não de `classification`) — passado explicitamente, senão o peso +10 de
    /// plataforma do classificador nunca dispara em aparelho real (achado do Camillo/Renan).
    public var profileClassification: IgdbProfileClassification {
        IgdbProfileClassification.classify(signals: classification, isBaseGame: isBaseGame, platforms: platforms)
    }
}

/// Resultado do `AutomaticProfileClassifier v1` (Decisão 160), decodificado da ponte JSON
/// `LagCheckEngine.classifyIgdbSignals`. Nunca decide perfil único sem confiança suficiente —
/// quando `candidateProfiles` tem mais de um valor, a próxima fatia (avaliação de prontidão)
/// precisa considerar todos e usar o resultado mais rigoroso.
public struct IgdbProfileClassification: Codable, Equatable, Sendable {
    public let eligible: Bool
    public let candidateProfiles: [String]
    public let primaryProfile: String?
    public let confidence: Int
    public let classifierVersion: String
    public let evidenceDigest: String

    public static func classify(signals: IgdbClassificationSignalsDTO?, isBaseGame: Bool, platforms: [String] = []) -> IgdbProfileClassification {
        let requestDto = ClassifyRequestDTO(
            genres: signals?.genres ?? [],
            themes: signals?.themes ?? [],
            keywords: signals?.keywords ?? [],
            gameModes: signals?.gameModes ?? [],
            playerPerspectives: signals?.playerPerspectives ?? [],
            platforms: platforms,
            franchises: signals?.franchises ?? [],
            isBaseGame: isBaseGame,
            onlineMax: signals?.onlineMax,
            onlineCoop: signals?.onlineCoop
        )
        guard let requestData = try? JSONEncoder().encode(requestDto),
              let requestJson = String(data: requestData, encoding: .utf8),
              let responseData = LagCheckEngine.shared.classifyIgdbSignals(signalsJson: requestJson).data(using: .utf8),
              let decoded = try? JSONDecoder().decode(IgdbProfileClassification.self, from: responseData)
        else {
            return IgdbProfileClassification(eligible: false, candidateProfiles: [], primaryProfile: nil, confidence: 0, classifierVersion: "igdb-auto-classifier-v1", evidenceDigest: "")
        }
        return decoded
    }
}

private struct ClassifyRequestDTO: Codable {
    let genres: [String]
    let themes: [String]
    let keywords: [String]
    let gameModes: [String]
    let playerPerspectives: [String]
    let platforms: [String]
    let franchises: [String]
    let isBaseGame: Bool
    let onlineMax: Int?
    let onlineCoop: Bool?
}

private struct IgdbSearchResponse: Codable {
    let ok: Bool
    let results: [IgdbCatalogEntry]?
}

private struct IgdbGameResponse: Codable {
    let ok: Bool
    let game: IgdbCatalogEntry?
}

public protocol IgdbCatalogHTTPTransport: Sendable {
    /// `nil` em qualquer falha de rede; nunca lança.
    func fetch(url: URL) async -> (statusCode: Int, data: Data)?
}

public struct URLSessionIgdbCatalogTransport: IgdbCatalogHTTPTransport {
    private let session: URLSession

    public init(session: URLSession = .shared) {
        self.session = session
    }

    public func fetch(url: URL) async -> (statusCode: Int, data: Data)? {
        var request = URLRequest(url: url)
        request.timeoutInterval = 8
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        guard let (data, response) = try? await session.data(for: request),
              let http = response as? HTTPURLResponse else { return nil }
        return (http.statusCode, data)
    }
}

/// Cliente de leitura (busca e detalhe de jogo) da rota IGDB do catálogo.
/// Não grava nada, não decide classificação final — o resultado é um
/// candidato para curadoria, não um jogo já elegível para medição.
public struct IgdbCatalogClient: Sendable {
    public static let defaultBaseURL = URL(string: "https://lagcheck.signallq.com/v1/catalog/igdb")!

    private let baseURL: URL
    private let transport: any IgdbCatalogHTTPTransport

    public init(baseURL: URL = IgdbCatalogClient.defaultBaseURL, transport: any IgdbCatalogHTTPTransport = URLSessionIgdbCatalogTransport()) {
        self.baseURL = baseURL
        self.transport = transport
    }

    /// Busca por nome. Retorna lista vazia em qualquer falha (rede, 503, 429, payload malformado).
    public func search(query: String, limit: Int? = nil) async -> [IgdbCatalogEntry] {
        var components = URLComponents(url: baseURL.appendingPathComponent("search"), resolvingAgainstBaseURL: false)
        var items = [URLQueryItem(name: "q", value: query)]
        if let limit { items.append(URLQueryItem(name: "limit", value: String(limit))) }
        components?.queryItems = items
        guard let url = components?.url,
              let (statusCode, data) = await transport.fetch(url: url),
              statusCode == 200,
              let decoded = try? JSONDecoder().decode(IgdbSearchResponse.self, from: data),
              decoded.ok
        else { return [] }
        return decoded.results ?? []
    }

    /// Detalhe de um jogo por id IGDB. `nil` em qualquer falha ou jogo não elegível.
    public func getGame(igdbId: Int) async -> IgdbCatalogEntry? {
        let url = baseURL.appendingPathComponent("game").appendingPathComponent(String(igdbId))
        guard let (statusCode, data) = await transport.fetch(url: url), statusCode == 200,
              let decoded = try? JSONDecoder().decode(IgdbGameResponse.self, from: data),
              decoded.ok
        else { return nil }
        return decoded.game
    }
}
