import XCTest
@testable import NolaggyApplication
@testable import NolaggyDomain
@testable import NolaggyInfrastructure

final class DiagnosticsProbersTests: XCTestCase {

    // MARK: - DX-01 Custom Server Prober

    func testCustomServerStaysOnSteamA2SWhenChallengeOrInfoResponds() async {
        let transport = MockCustomServerTransport(handshakeResult: .challenge(42), tcpCalledBox: Box(false))
        let prober = DiagnosticsCustomServerProber(
            dnsResolver: MockDNSResolver(ips: ["203.0.113.10", "2001:db8::10"]),
            transport: transport,
            handshakeTimeoutSeconds: 0.05,
            probeTimeoutSeconds: 0.05,
            interProbeDelay: .zero
        )
        let target = DiagnosticsTarget(host: "play.example.com", port: 27015, kind: .hostname)
        let stages = StageRecorder()

        let outcome = await prober.probe(target: target) { progress in
            await stages.record(progress)
        }

        XCTAssertFalse(outcome.dnsResolutionFailed)
        XCTAssertEqual(outcome.resolvedIPs, ["203.0.113.10", "2001:db8::10"])
        XCTAssertEqual(outcome.usedIP, "203.0.113.10")
        XCTAssertEqual(outcome.reading.protocolKind, .udpSteamA2S)
        XCTAssertEqual(outcome.reading.status, .completed)
        XCTAssertEqual(outcome.reading.validCount, 20)
        XCTAssertFalse(transport.tcpCalledBox.value)
        let recorded = await stages.items
        XCTAssertFalse(recorded.contains(.stage(.fallingBackToTCP)))
    }

    func testCustomServerFallsBackExplicitlyToTCPConnectWhenUDPUnanswered() async {
        let transport = MockCustomServerTransport(handshakeResult: .noResponse, tcpCalledBox: Box(false))
        let prober = DiagnosticsCustomServerProber(
            dnsResolver: MockDNSResolver(ips: ["198.51.100.2"]),
            transport: transport,
            handshakeTimeoutSeconds: 0.05,
            probeTimeoutSeconds: 0.05,
            interProbeDelay: .zero
        )
        let target = DiagnosticsTarget(host: "198.51.100.2", port: 443, kind: .ipv4)
        let stages = StageRecorder()

        let outcome = await prober.probe(target: target) { progress in
            await stages.record(progress)
        }

        XCTAssertTrue(transport.tcpCalledBox.value)
        XCTAssertEqual(outcome.reading.protocolKind, .tcpConnect)
        XCTAssertEqual(outcome.reading.status, .completed)
        XCTAssertEqual(outcome.reading.validCount, 20)
        let recorded = await stages.items
        XCTAssertTrue(recorded.contains(.stage(.fallingBackToTCP)))
    }

    func testCustomServerDNSFailureReturnsUnobservableWithoutOpeningSockets() async {
        let transport = MockCustomServerTransport(handshakeResult: .info, tcpCalledBox: Box(false))
        let prober = DiagnosticsCustomServerProber(
            dnsResolver: MockDNSResolver(ips: []),
            transport: transport,
            handshakeTimeoutSeconds: 0.05,
            probeTimeoutSeconds: 0.05,
            interProbeDelay: .zero
        )
        let target = DiagnosticsTarget(host: "nonexistent.invalid", port: 27015, kind: .hostname)

        let outcome = await prober.probe(target: target) { _ in }

        XCTAssertTrue(outcome.dnsResolutionFailed)
        XCTAssertNil(outcome.usedIP)
        XCTAssertEqual(outcome.reading.status, .unobservable)
        XCTAssertFalse(transport.tcpCalledBox.value)
    }

    func testCustomServerCancellationDiscardsPartialSamples() async {
        let transport = SlowTCPTransport()
        let prober = DiagnosticsCustomServerProber(
            dnsResolver: MockDNSResolver(ips: ["198.51.100.2"]),
            transport: transport,
            handshakeTimeoutSeconds: 0.01,
            probeTimeoutSeconds: 0.5,
            interProbeDelay: .milliseconds(50)
        )
        let target = DiagnosticsTarget(host: "198.51.100.2", port: 27015, kind: .ipv4)

        let task = Task {
            await prober.probe(target: target) { _ in }
        }
        try? await Task.sleep(for: .milliseconds(40))
        task.cancel()
        let outcome = await task.value

        XCTAssertLessThan(outcome.reading.validCount, 20)
        XCTAssertEqual(outcome.reading.status, .unobservable)
    }

    // MARK: - DX-02 Local Network Prober

    func testLocalNetworkWiFiEvaluatesUDP53Samples() async {
        let samples = (0..<5).map { ProbeSample(sequence: $0, roundTripMilliseconds: Double(2 + $0), outcome: .received) }
        let prober = DiagnosticsLocalNetworkProber(
            networkInspector: MockNetworkInspector(snapshot: DiagnosticsNetworkSnapshot(interface: .wifi, isVPNActive: true)),
            gatewayProber: MockGatewayProber(result: LocalGatewayDetailedProbeResult(gatewayIPv4: "192.168.1.1", samples: samples))
        )

        let outcome = await prober.probe { _, _ in }

        XCTAssertEqual(outcome.networkSnapshot.interface, .wifi)
        XCTAssertTrue(outcome.networkSnapshot.isVPNActive)
        XCTAssertEqual(outcome.networkSnapshot.analyticsNetworkType, "wifi_vpn")
        XCTAssertEqual(outcome.gatewayIPv4, "192.168.1.1")
        XCTAssertFalse(outcome.localNetworkPermissionDenied)
        XCTAssertEqual(outcome.reading.protocolKind, .udpDnsLocal)
        XCTAssertEqual(outcome.reading.status, .completed)
        XCTAssertNil(outcome.reading.p95Ms) // < 10 amostras
    }

    func testLocalNetworkPermissionDeniedIsReportedWithoutHanging() async {
        let prober = DiagnosticsLocalNetworkProber(
            networkInspector: MockNetworkInspector(snapshot: DiagnosticsNetworkSnapshot(interface: .wifi, isVPNActive: false)),
            gatewayProber: MockGatewayProber(result: LocalGatewayDetailedProbeResult(gatewayIPv4: "192.168.1.1", samples: [], localNetworkPermissionDenied: true))
        )

        let outcome = await prober.probe { _, _ in }

        XCTAssertTrue(outcome.localNetworkPermissionDenied)
        XCTAssertEqual(outcome.reading.status, .unobservable)
    }

    func testLocalNetworkCellularAndEthernetDoNotProbeGateway() async {
        let gateway = MockGatewayProber(result: LocalGatewayDetailedProbeResult(gatewayIPv4: "192.168.1.1", samples: []))

        let cellularProber = DiagnosticsLocalNetworkProber(
            networkInspector: MockNetworkInspector(snapshot: DiagnosticsNetworkSnapshot(interface: .cellular, isVPNActive: false)),
            gatewayProber: gateway
        )
        let cellular = await cellularProber.probe { _, _ in }
        XCTAssertEqual(cellular.reading.status, .unobservable)
        XCTAssertFalse(gateway.called.value)

        let ethernetProber = DiagnosticsLocalNetworkProber(
            networkInspector: MockNetworkInspector(snapshot: DiagnosticsNetworkSnapshot(interface: .ethernet, isVPNActive: false)),
            gatewayProber: gateway
        )
        let ethernet = await ethernetProber.probe { _, _ in }
        XCTAssertEqual(ethernet.networkSnapshot.interface, .ethernet)
        XCTAssertFalse(ethernet.networkSnapshot.isSupportedForLocalDiagnostics)
        XCTAssertEqual(ethernet.reading.status, .unobservable)
        XCTAssertFalse(gateway.called.value)
    }

    // MARK: - DX-03 Internet Prober

    func testInternetProberSelectsNearestAndEvaluates20GameLiftProbes() async {
        let transport = MockGameLiftTransport()
        let preRead = MockPreReadCollector(rttsByRegion: [
            "sa-east-1": 85,
            "us-east-1": 18,
            "eu-central-1": 140,
            "ap-northeast-1": 230
        ])
        let prober = DiagnosticsInternetProber(
            transport: transport,
            preReadCollector: preRead,
            sendWindowSeconds: 0.1,
            closureSeconds: 0.2
        )

        let outcome = await prober.probe(preset: .nearest) { _ in }

        XCTAssertEqual(outcome.resolvedRegionID, "us-east-1")
        XCTAssertEqual(outcome.reading.protocolKind, .udpGameLift)
        XCTAssertEqual(outcome.reading.status, .completed)
        XCTAssertEqual(outcome.reading.validCount, 20)
        XCTAssertNotNil(outcome.reading.p95Ms)
    }
}

// MARK: - Test Doubles

private final class Box<T>: @unchecked Sendable {
    private let lock = NSLock()
    private var _value: T
    init(_ value: T) { _value = value }
    var value: T {
        get { lock.withLock { _value } }
        set { lock.withLock { _value = newValue } }
    }
}

private actor StageRecorder {
    private(set) var items: [DiagnosticsCustomServerProgress] = []
    func record(_ progress: DiagnosticsCustomServerProgress) { items.append(progress) }
}

private struct MockDNSResolver: DiagnosticsDNSResolving {
    let ips: [String]
    func resolveIPs(host: String) async -> [String] { ips }
}

private struct MockCustomServerTransport: DiagnosticsCustomServerTransport {
    let handshakeResult: SteamA2SHandshakeResult
    let tcpCalledBox: Box<Bool>

    func probeSteamA2SHandshake(ip: String, port: UInt16, timeoutSeconds: TimeInterval) async -> SteamA2SHandshakeResult {
        handshakeResult
    }

    func probeSteamA2SSample(
        ip: String,
        port: UInt16,
        sequence: Int,
        challengeToken: UInt32?,
        timeoutSeconds: TimeInterval
    ) async -> (sample: ProbeSample, updatedChallengeToken: UInt32?) {
        (ProbeSample(sequence: sequence, roundTripMilliseconds: 25 + Double(sequence % 3), outcome: .received), challengeToken)
    }

    func probeTCPConnectSample(
        ip: String,
        port: UInt16,
        sequence: Int,
        timeoutSeconds: TimeInterval
    ) async -> ProbeSample {
        tcpCalledBox.value = true
        return ProbeSample(sequence: sequence, roundTripMilliseconds: 30 + Double(sequence % 4), outcome: .received)
    }
}

private struct SlowTCPTransport: DiagnosticsCustomServerTransport {
    func probeSteamA2SHandshake(ip: String, port: UInt16, timeoutSeconds: TimeInterval) async -> SteamA2SHandshakeResult {
        .noResponse
    }

    func probeSteamA2SSample(
        ip: String,
        port: UInt16,
        sequence: Int,
        challengeToken: UInt32?,
        timeoutSeconds: TimeInterval
    ) async -> (sample: ProbeSample, updatedChallengeToken: UInt32?) {
        (ProbeSample(sequence: sequence, outcome: .timeout), nil)
    }

    func probeTCPConnectSample(
        ip: String,
        port: UInt16,
        sequence: Int,
        timeoutSeconds: TimeInterval
    ) async -> ProbeSample {
        try? await Task.sleep(for: .milliseconds(200))
        return ProbeSample(sequence: sequence, roundTripMilliseconds: 15, outcome: .received)
    }
}

private struct MockNetworkInspector: DiagnosticsNetworkInspecting {
    let snapshot: DiagnosticsNetworkSnapshot
    func currentSnapshot() async -> DiagnosticsNetworkSnapshot { snapshot }
}

private struct MockGatewayProber: LocalGatewayDetailedProbing {
    let result: LocalGatewayDetailedProbeResult
    let called = Box(false)

    func probeLocalGatewayDetailed(
        sampleCount: Int,
        timeoutPerSampleSeconds: TimeInterval,
        onSample: (@Sendable (Int, Int) async -> Void)?
    ) async -> LocalGatewayDetailedProbeResult {
        called.value = true
        return result
    }
}

private struct MockPreReadCollector: RegionalPreReadCollecting {
    let rttsByRegion: [String: Double]
    func collect(candidate: RegionalSelectionCandidate) async -> [RegionalPreReadSample] {
        guard let rtt = rttsByRegion[candidate.regionID] else {
            return Array(repeating: RegionalPreReadSample(outcome: .timeout), count: 3)
        }
        return (0..<3).map { _ in RegionalPreReadSample(outcome: .received, roundTripMilliseconds: rtt) }
    }
}

private struct MockGameLiftTransport: MeasurementTransport {
    func collect(
        session: MeasurementSession,
        plan: QuickCheckPlan,
        onSample: @escaping @Sendable (ProbeSample) async -> Void
    ) async -> [ProbeSample] {
        var samples: [ProbeSample] = []
        for i in 0..<plan.probeCount {
            let sample = ProbeSample(sequence: i, roundTripMilliseconds: 20 + Double(i % 5), outcome: .received)
            samples.append(sample)
            await onSample(sample)
        }
        return samples
    }
}
