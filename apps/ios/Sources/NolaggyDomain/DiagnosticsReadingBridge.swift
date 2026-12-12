import Foundation
import LagCheckEngine

public enum DiagnosticsProtocol: String, Codable, CaseIterable, Hashable, Sendable {
    case udpGameLift = "UDP_GAMELIFT"
    case udpSteamA2S = "UDP_STEAM_A2S"
    case udpDnsLocal = "UDP_DNS_LOCAL"
    case tcpConnect = "TCP_CONNECT"
}

public enum DiagnosticsReadingStatus: String, Codable, CaseIterable, Hashable, Sendable {
    case completed = "COMPLETED"
    case insufficientSamples = "INSUFFICIENT_SAMPLES"
    case noResponse = "NO_RESPONSE"
    case unobservable = "UNOBSERVABLE"
}

public struct DiagnosticsReadingResult: Codable, Equatable, Sendable {
    public let ruleVersion: String
    public let protocolKind: DiagnosticsProtocol
    public let status: DiagnosticsReadingStatus
    public let plannedCount: Int
    public let validCount: Int
    public let failureCount: Int
    public let timeoutCount: Int
    public let transportErrorCount: Int
    public let invalidResponseCount: Int
    public let p50Ms: Double?
    public let p95Ms: Double?
    public let minMs: Double?
    public let maxMs: Double?
    public let jitterMs: Double?
    public let packetLossPercentage: Double?
    public let jitterFormula: String
    public let p95MinSamples: Int

    public init(
        ruleVersion: String = "diagnostics-reading-v1",
        protocolKind: DiagnosticsProtocol,
        status: DiagnosticsReadingStatus,
        plannedCount: Int,
        validCount: Int,
        failureCount: Int,
        timeoutCount: Int,
        transportErrorCount: Int,
        invalidResponseCount: Int,
        p50Ms: Double? = nil,
        p95Ms: Double? = nil,
        minMs: Double? = nil,
        maxMs: Double? = nil,
        jitterMs: Double? = nil,
        packetLossPercentage: Double? = nil,
        jitterFormula: String = "mean_adjacent_rtt_diff_ms",
        p95MinSamples: Int = 10
    ) {
        self.ruleVersion = ruleVersion
        self.protocolKind = protocolKind
        self.status = status
        self.plannedCount = plannedCount
        self.validCount = validCount
        self.failureCount = failureCount
        self.timeoutCount = timeoutCount
        self.transportErrorCount = transportErrorCount
        self.invalidResponseCount = invalidResponseCount
        self.p50Ms = p50Ms
        self.p95Ms = p95Ms
        self.minMs = minMs
        self.maxMs = maxMs
        self.jitterMs = jitterMs
        self.packetLossPercentage = packetLossPercentage
        self.jitterFormula = jitterFormula
        self.p95MinSamples = p95MinSamples
    }

    private enum CodingKeys: String, CodingKey {
        case ruleVersion
        case protocolKind = "protocol"
        case status
        case plannedCount
        case validCount
        case failureCount
        case timeoutCount
        case transportErrorCount
        case invalidResponseCount
        case p50Ms
        case p95Ms
        case minMs
        case maxMs
        case jitterMs
        case packetLossPercentage
        case jitterFormula
        case p95MinSamples
    }
}

public enum DiagnosticsHostKind: String, Codable, CaseIterable, Hashable, Sendable {
    case ipv4 = "IPV4"
    case ipv6 = "IPV6"
    case hostname = "HOSTNAME"
}

public enum DiagnosticsTargetError: String, Codable, CaseIterable, Hashable, Sendable {
    case emptyHost = "EMPTY_HOST"
    case invalidHost = "INVALID_HOST"
    case unspecifiedHost = "UNSPECIFIED_HOST"
    case invalidPort = "INVALID_PORT"
}

public struct DiagnosticsTarget: Codable, Equatable, Hashable, Sendable {
    public let host: String
    public let port: Int
    public let kind: DiagnosticsHostKind

    public init(host: String, port: Int, kind: DiagnosticsHostKind) {
        self.host = host
        self.port = port
        self.kind = kind
    }
}

public struct DiagnosticsTargetValidationResult: Codable, Equatable, Sendable {
    public let valid: Bool
    public let target: DiagnosticsTarget?
    public let error: DiagnosticsTargetError?

    public init(valid: Bool, target: DiagnosticsTarget? = nil, error: DiagnosticsTargetError? = nil) {
        self.valid = valid
        self.target = target
        self.error = error
    }
}

public enum DiagnosticsReadingBridge {
    private struct ReadingRequestDTO: Encodable {
        let `protocol`: DiagnosticsProtocol
        let samples: [EngineSampleDTO]
    }

    private struct TargetRequestDTO: Encodable {
        let host: String
        let port: String?
        let defaultPort: Int?
    }

    public static func evaluate(
        protocol protocolKind: DiagnosticsProtocol,
        samples: [ProbeSample]
    ) -> DiagnosticsReadingResult {
        let sampleDTOs = samples.map { sample -> EngineSampleDTO in
            let sanitizedRTT: Double?
            if let rtt = sample.roundTripMilliseconds, rtt.isFinite {
                sanitizedRTT = rtt
            } else {
                sanitizedRTT = nil
            }
            return EngineSampleDTO(
                sequence: sample.sequence,
                outcome: LagCheckEngineBridge.toOutcomeKey(sample.outcome),
                rttMs: sanitizedRTT,
                arrivalIndex: sample.arrivalIndex
            )
        }

        let request = ReadingRequestDTO(protocol: protocolKind, samples: sampleDTOs)
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        guard let requestData = try? encoder.encode(request),
              let requestJson = String(data: requestData, encoding: .utf8) else {
            return unobservableFallback(protocolKind: protocolKind, plannedCount: samples.count)
        }

        let responseJson = LagCheckEngine.shared.diagnosticsReading(requestJson: requestJson)
        guard let responseData = responseJson.data(using: .utf8),
              let decoded = try? JSONDecoder().decode(DiagnosticsReadingResult.self, from: responseData) else {
            return unobservableFallback(protocolKind: protocolKind, plannedCount: samples.count)
        }
        return decoded
    }

    public static func validateTarget(
        host: String,
        port: String? = nil,
        defaultPort: Int? = nil
    ) -> DiagnosticsTargetValidationResult {
        let request = TargetRequestDTO(host: host, port: port, defaultPort: defaultPort)
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        guard let requestData = try? encoder.encode(request),
              let requestJson = String(data: requestData, encoding: .utf8) else {
            return DiagnosticsTargetValidationResult(valid: false, target: nil, error: .invalidHost)
        }

        let responseJson = LagCheckEngine.shared.validateDiagnosticsTarget(requestJson: requestJson)
        guard let responseData = responseJson.data(using: .utf8),
              let decoded = try? JSONDecoder().decode(DiagnosticsTargetValidationResult.self, from: responseData) else {
            return DiagnosticsTargetValidationResult(valid: false, target: nil, error: .invalidHost)
        }
        return decoded
    }

    private static func unobservableFallback(
        protocolKind: DiagnosticsProtocol,
        plannedCount: Int
    ) -> DiagnosticsReadingResult {
        DiagnosticsReadingResult(
            protocolKind: protocolKind,
            status: .unobservable,
            plannedCount: plannedCount,
            validCount: 0,
            failureCount: plannedCount,
            timeoutCount: 0,
            transportErrorCount: 0,
            invalidResponseCount: 0,
            packetLossPercentage: plannedCount > 0 ? 100.0 : nil
        )
    }
}
