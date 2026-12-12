import XCTest
import LagCheckEngine
@testable import NolaggyDomain

final class DiagnosticsReadingBridgeTests: XCTestCase {

    func testReadingMetricsAndThresholdsAcrossProtocols() throws {
        // 9 valid samples: P95 must be nil (< 10), P50/min/max/jitter present
        let nineSamples = [
            ProbeSample(sequence: 0, roundTripMilliseconds: 20, outcome: .received),
            ProbeSample(sequence: 1, roundTripMilliseconds: 30, outcome: .received),
            ProbeSample(sequence: 2, roundTripMilliseconds: 25, outcome: .received),
            ProbeSample(sequence: 3, roundTripMilliseconds: 35, outcome: .received),
            ProbeSample(sequence: 4, roundTripMilliseconds: 40, outcome: .received),
            ProbeSample(sequence: 5, roundTripMilliseconds: 22, outcome: .received),
            ProbeSample(sequence: 6, roundTripMilliseconds: 28, outcome: .received),
            ProbeSample(sequence: 7, roundTripMilliseconds: 32, outcome: .received),
            ProbeSample(sequence: 8, roundTripMilliseconds: 24, outcome: .received),
            ProbeSample(sequence: 9, outcome: .timeout)
        ]

        let nineResult = DiagnosticsReadingBridge.evaluate(protocol: .udpSteamA2S, samples: nineSamples)
        XCTAssertEqual(nineResult.ruleVersion, "diagnostics-reading-v1")
        XCTAssertEqual(nineResult.protocolKind, .udpSteamA2S)
        XCTAssertEqual(nineResult.status, .completed)
        XCTAssertEqual(nineResult.plannedCount, 10)
        XCTAssertEqual(nineResult.validCount, 9)
        XCTAssertEqual(nineResult.failureCount, 1)
        XCTAssertEqual(nineResult.timeoutCount, 1)
        XCTAssertEqual(nineResult.transportErrorCount, 0)
        XCTAssertEqual(nineResult.invalidResponseCount, 0)
        XCTAssertEqual(nineResult.p50Ms ?? -1, 28.0, accuracy: 0.001)
        XCTAssertNil(nineResult.p95Ms)
        XCTAssertEqual(nineResult.p95MinSamples, 10)
        XCTAssertEqual(nineResult.minMs ?? -1, 20.0, accuracy: 0.001)
        XCTAssertEqual(nineResult.maxMs ?? -1, 40.0, accuracy: 0.001)
        XCTAssertNotNil(nineResult.jitterMs)
        XCTAssertEqual(nineResult.jitterFormula, "mean_adjacent_rtt_diff_ms")
        XCTAssertEqual(nineResult.packetLossPercentage ?? -1, 10.0, accuracy: 0.001)

        // 10 valid samples: P95 becomes available
        let tenSamples = (0..<10).map { i in
            ProbeSample(sequence: i, roundTripMilliseconds: Double(10 + i * 10), outcome: .received)
        }
        for proto in DiagnosticsProtocol.allCases {
            let result = DiagnosticsReadingBridge.evaluate(protocol: proto, samples: tenSamples)
            XCTAssertEqual(result.protocolKind, proto)
            XCTAssertEqual(result.status, .completed)
            XCTAssertEqual(result.validCount, 10)
            XCTAssertEqual(result.failureCount, 0)
            XCTAssertNotNil(result.p95Ms)
            XCTAssertEqual(result.minMs ?? -1, 10.0, accuracy: 0.001)
            XCTAssertEqual(result.maxMs ?? -1, 100.0, accuracy: 0.001)
            XCTAssertEqual(result.jitterMs ?? -1, 10.0, accuracy: 0.001)
            XCTAssertEqual(result.packetLossPercentage ?? -1, 0.0, accuracy: 0.001)
        }
    }

    func testStatusesAndFailureAccounting() {
        let empty = DiagnosticsReadingBridge.evaluate(protocol: .udpDnsLocal, samples: [])
        XCTAssertEqual(empty.status, .unobservable)
        XCTAssertNil(empty.p50Ms)
        XCTAssertNil(empty.p95Ms)
        XCTAssertNil(empty.jitterMs)
        XCTAssertNil(empty.packetLossPercentage)

        let noResp = DiagnosticsReadingBridge.evaluate(protocol: .tcpConnect, samples: [
            ProbeSample(sequence: 0, outcome: .timeout),
            ProbeSample(sequence: 1, outcome: .transportError),
            ProbeSample(sequence: 2, roundTripMilliseconds: -5, outcome: .received),
            ProbeSample(sequence: 3, outcome: .invalidResponse)
        ])
        XCTAssertEqual(noResp.status, .noResponse)
        XCTAssertEqual(noResp.validCount, 0)
        XCTAssertEqual(noResp.failureCount, 4)
        XCTAssertEqual(noResp.timeoutCount, 1)
        XCTAssertEqual(noResp.transportErrorCount, 1)
        XCTAssertEqual(noResp.invalidResponseCount, 2)
        XCTAssertEqual(noResp.packetLossPercentage ?? -1, 100.0, accuracy: 0.001)

        let insufficient = DiagnosticsReadingBridge.evaluate(protocol: .udpGameLift, samples: [
            ProbeSample(sequence: 0, roundTripMilliseconds: 15, outcome: .received),
            ProbeSample(sequence: 1, roundTripMilliseconds: .nan, outcome: .received),
            ProbeSample(sequence: 2, outcome: .timeout)
        ])
        XCTAssertEqual(insufficient.status, .insufficientSamples)
        XCTAssertEqual(insufficient.validCount, 1)
        XCTAssertEqual(insufficient.invalidResponseCount, 1)
        XCTAssertEqual(insufficient.timeoutCount, 1)
        XCTAssertEqual(insufficient.p50Ms ?? -1, 15.0, accuracy: 0.001)
        XCTAssertNil(insufficient.jitterMs)
        XCTAssertNil(insufficient.p95Ms)
    }

    func testRawEngineOutputContainsNoScoreOrVerdict() {
        let rawJson = LagCheckEngine.shared.diagnosticsReading(
            requestJson: #"{"protocol":"UDP_GAMELIFT","samples":[{"outcome":"RECEIVED","rttMs":22.0,"sequence":0},{"outcome":"RECEIVED","rttMs":24.0,"sequence":1},{"outcome":"RECEIVED","rttMs":26.0,"sequence":2}]}"#
        )
        XCTAssertFalse(rawJson.contains("\"score\""))
        XCTAssertFalse(rawJson.contains("\"verdict\""))
        XCTAssertTrue(rawJson.contains("diagnostics-reading-v1"))
    }

    func testValidateTargetIPv4IPv6HostnameAndPorts() {
        let ipv4 = DiagnosticsReadingBridge.validateTarget(host: "1.1.1.1", port: nil, defaultPort: 27015)
        XCTAssertTrue(ipv4.valid)
        XCTAssertEqual(ipv4.target, DiagnosticsTarget(host: "1.1.1.1", port: 27015, kind: .ipv4))
        XCTAssertNil(ipv4.error)

        let ipv4WithPort = DiagnosticsReadingBridge.validateTarget(host: "8.8.8.8:53", port: "", defaultPort: 27015)
        XCTAssertTrue(ipv4WithPort.valid)
        XCTAssertEqual(ipv4WithPort.target, DiagnosticsTarget(host: "8.8.8.8", port: 53, kind: .ipv4))

        let ipv6Bracketed = DiagnosticsReadingBridge.validateTarget(host: "[2001:DB8::1]:27016", port: nil, defaultPort: 27015)
        XCTAssertTrue(ipv6Bracketed.valid)
        XCTAssertEqual(ipv6Bracketed.target, DiagnosticsTarget(host: "2001:db8::1", port: 27016, kind: .ipv6))

        let ipv6Bare = DiagnosticsReadingBridge.validateTarget(host: "2606:4700:4700::1111", port: "443", defaultPort: 27015)
        XCTAssertTrue(ipv6Bare.valid)
        XCTAssertEqual(ipv6Bare.target, DiagnosticsTarget(host: "2606:4700:4700::1111", port: 443, kind: .ipv6))

        let hostname = DiagnosticsReadingBridge.validateTarget(host: "Play.Example.COM.", port: "27015", defaultPort: 27015)
        XCTAssertTrue(hostname.valid)
        XCTAssertEqual(hostname.target, DiagnosticsTarget(host: "play.example.com", port: 27015, kind: .hostname))

        XCTAssertEqual(DiagnosticsReadingBridge.validateTarget(host: "   ", port: "27015").error, .emptyHost)
        XCTAssertEqual(DiagnosticsReadingBridge.validateTarget(host: "0.0.0.0", port: "27015").error, .unspecifiedHost)
        XCTAssertEqual(DiagnosticsReadingBridge.validateTarget(host: "::", port: "27015").error, .unspecifiedHost)
        XCTAssertEqual(DiagnosticsReadingBridge.validateTarget(host: "https://example.com", port: "443").error, .invalidHost)
        XCTAssertEqual(DiagnosticsReadingBridge.validateTarget(host: "example.com/path", port: "443").error, .invalidHost)
        XCTAssertEqual(DiagnosticsReadingBridge.validateTarget(host: "fe80::1%en0", port: "443").error, .invalidHost)
        XCTAssertEqual(DiagnosticsReadingBridge.validateTarget(host: "1.1.1.1", port: "0").error, .invalidPort)
        XCTAssertEqual(DiagnosticsReadingBridge.validateTarget(host: "1.1.1.1", port: "65536").error, .invalidPort)
        XCTAssertEqual(DiagnosticsReadingBridge.validateTarget(host: "1.1.1.1:443", port: "80").error, .invalidPort)
    }
}
