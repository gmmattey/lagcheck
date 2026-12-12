import Foundation
import Network
import NolaggyApplication
import NolaggyDomain
import os
#if canImport(Darwin)
import Darwin
#endif

public protocol DiagnosticsDNSResolving: Sendable {
    func resolveIPs(host: String) async -> [String]
}

public struct POSIXDiagnosticsDNSResolver: DiagnosticsDNSResolving {
    public init() {}

    public func resolveIPs(host: String) async -> [String] {
        await withCheckedContinuation { continuation in
            DispatchQueue.global(qos: .userInitiated).async {
                continuation.resume(returning: Self.resolveSynchronously(host: host))
            }
        }
    }

    static func resolveSynchronously(host: String) -> [String] {
        #if canImport(Darwin)
        var results = resolve(host: host, flags: AI_ADDRCONFIG)
        if results.isEmpty {
            results = resolve(host: host, flags: 0)
        }
        return results
        #else
        return []
        #endif
    }

    #if canImport(Darwin)
    private static func resolve(host: String, flags: Int32) -> [String] {
        var hints = addrinfo()
        hints.ai_family = AF_UNSPEC
        hints.ai_socktype = SOCK_DGRAM
        hints.ai_flags = flags

        var infoPtr: UnsafeMutablePointer<addrinfo>?
        guard getaddrinfo(host, nil, &hints, &infoPtr) == 0, let first = infoPtr else {
            return []
        }
        defer { freeaddrinfo(first) }

        var ips: [String] = []
        var seen = Set<String>()
        var current: UnsafeMutablePointer<addrinfo>? = first

        while let node = current {
            if let addr = node.pointee.ai_addr {
                let family = Int32(addr.pointee.sa_family)
                if family == AF_INET {
                    var sinAddr = addr.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { $0.pointee.sin_addr }
                    var buffer = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
                    if inet_ntop(AF_INET, &sinAddr, &buffer, socklen_t(INET_ADDRSTRLEN)) != nil {
                        let ip = String(cString: buffer)
                        if seen.insert(ip).inserted { ips.append(ip) }
                    }
                } else if family == AF_INET6 {
                    var sin6Addr = addr.withMemoryRebound(to: sockaddr_in6.self, capacity: 1) { $0.pointee.sin6_addr }
                    var buffer = [CChar](repeating: 0, count: Int(INET6_ADDRSTRLEN))
                    if inet_ntop(AF_INET6, &sin6Addr, &buffer, socklen_t(INET6_ADDRSTRLEN)) != nil {
                        let ip = String(cString: buffer)
                        if seen.insert(ip).inserted { ips.append(ip) }
                    }
                }
            }
            current = node.pointee.ai_next
        }
        return ips
    }
    #endif
}

public enum SteamA2SHandshakeResult: Equatable, Sendable {
    case challenge(UInt32)
    case info
    case noResponse
}

public protocol DiagnosticsCustomServerTransport: Sendable {
    func probeSteamA2SHandshake(ip: String, port: UInt16, timeoutSeconds: TimeInterval) async -> SteamA2SHandshakeResult
    func probeSteamA2SSample(
        ip: String,
        port: UInt16,
        sequence: Int,
        challengeToken: UInt32?,
        timeoutSeconds: TimeInterval
    ) async -> (sample: ProbeSample, updatedChallengeToken: UInt32?)
    func probeTCPConnectSample(
        ip: String,
        port: UInt16,
        sequence: Int,
        timeoutSeconds: TimeInterval
    ) async -> ProbeSample
}

public struct NWDiagnosticsCustomServerTransport: DiagnosticsCustomServerTransport {
    public init() {}

    public func probeSteamA2SHandshake(
        ip: String,
        port: UInt16,
        timeoutSeconds: TimeInterval
    ) async -> SteamA2SHandshakeResult {
        guard let nwPort = NWEndpoint.Port(rawValue: port) else { return .noResponse }
        let connection = NWConnection(host: NWEndpoint.Host(ip), port: nwPort, using: .udp)
        let queue = DispatchQueue(label: "com.lagcheck.dx.a2s-handshake")
        let timer = DispatchSource.makeTimerSource(queue: queue)
        let request = SteamQueryA2SPayloadCodec.encodeInitialRequest()

        return await withTaskCancellationHandler(operation: {
            await withCheckedContinuation { continuation in
                let isResumed = OSAllocatedUnfairLock(initialState: false)
                let finish: @Sendable (SteamA2SHandshakeResult) -> Void = { result in
                    let shouldResume = isResumed.withLock { resumed -> Bool in
                        guard !resumed else { return false }
                        resumed = true
                        return true
                    }
                    guard shouldResume else { return }
                    timer.cancel()
                    connection.cancel()
                    continuation.resume(returning: result)
                }

                timer.schedule(deadline: .now() + timeoutSeconds)
                timer.setEventHandler { finish(.noResponse) }
                timer.resume()

                connection.stateUpdateHandler = { state in
                    switch state {
                    case .ready:
                        connection.send(content: request, completion: .contentProcessed { sendError in
                            guard sendError == nil else {
                                finish(.noResponse)
                                return
                            }
                            connection.receiveMessage { data, _, _, recvError in
                                guard recvError == nil, let data else {
                                    finish(.noResponse)
                                    return
                                }
                                if SteamQueryA2SPayloadCodec.isChallengeResponse(data),
                                   let token = try? SteamQueryA2SPayloadCodec.decodeChallenge(data) {
                                    finish(.challenge(token))
                                } else if SteamQueryA2SPayloadCodec.isValidInfoResponse(data) {
                                    finish(.info)
                                } else {
                                    finish(.noResponse)
                                }
                            }
                        })
                    case .failed, .cancelled:
                        finish(.noResponse)
                    default:
                        break
                    }
                }
                connection.start(queue: queue)
            }
        }, onCancel: {
            timer.cancel()
            connection.cancel()
        })
    }

    public func probeSteamA2SSample(
        ip: String,
        port: UInt16,
        sequence: Int,
        challengeToken: UInt32?,
        timeoutSeconds: TimeInterval
    ) async -> (sample: ProbeSample, updatedChallengeToken: UInt32?) {
        guard let nwPort = NWEndpoint.Port(rawValue: port) else {
            return (ProbeSample(sequence: sequence, outcome: .transportError), challengeToken)
        }

        let connection = NWConnection(host: NWEndpoint.Host(ip), port: nwPort, using: .udp)
        let queue = DispatchQueue(label: "com.lagcheck.dx.a2s-probe")
        let timer = DispatchSource.makeTimerSource(queue: queue)

        return await withTaskCancellationHandler(operation: {
            await withCheckedContinuation { continuation in
                let isResumed = OSAllocatedUnfairLock(initialState: false)
                let tokenState = OSAllocatedUnfairLock(initialState: challengeToken)
                let startHolder = OSAllocatedUnfairLock(initialState: ContinuousClock.now)

                let finish: @Sendable (ProbeSample) -> Void = { sample in
                    let shouldResume = isResumed.withLock { resumed -> Bool in
                        guard !resumed else { return false }
                        resumed = true
                        return true
                    }
                    guard shouldResume else { return }
                    timer.cancel()
                    connection.cancel()
                    let latestToken = tokenState.withLock { $0 }
                    continuation.resume(returning: (sample, latestToken))
                }

                @Sendable func sendProbe(with token: UInt32?) {
                    let payload = token.map { SteamQueryA2SPayloadCodec.encodeAuthenticatedRequest(challengeToken: $0) }
                        ?? SteamQueryA2SPayloadCodec.encodeInitialRequest()
                    startHolder.withLock { $0 = ContinuousClock.now }
                    connection.send(content: payload, completion: .contentProcessed { sendError in
                        guard sendError == nil else {
                            finish(ProbeSample(sequence: sequence, outcome: .transportError))
                            return
                        }
                        awaitResponse(allowChallengeRetry: true)
                    })
                }

                @Sendable func awaitResponse(allowChallengeRetry: Bool) {
                    connection.receiveMessage { data, _, _, recvError in
                        guard recvError == nil, let data else {
                            finish(ProbeSample(sequence: sequence, outcome: .transportError))
                            return
                        }
                        if SteamQueryA2SPayloadCodec.isValidInfoResponse(data) {
                            let start = startHolder.withLock { $0 }
                            let elapsed = ContinuousClock.now - start
                            let rttMs = Double(elapsed.components.seconds) * 1000.0
                                + Double(elapsed.components.attoseconds) / 1_000_000_000_000_000.0
                            finish(ProbeSample(sequence: sequence, roundTripMilliseconds: rttMs, outcome: .received))
                        } else if allowChallengeRetry,
                                  SteamQueryA2SPayloadCodec.isChallengeResponse(data),
                                  let newToken = try? SteamQueryA2SPayloadCodec.decodeChallenge(data) {
                            tokenState.withLock { $0 = newToken }
                            let authPayload = SteamQueryA2SPayloadCodec.encodeAuthenticatedRequest(challengeToken: newToken)
                            startHolder.withLock { $0 = ContinuousClock.now }
                            connection.send(content: authPayload, completion: .contentProcessed { sendError in
                                guard sendError == nil else {
                                    finish(ProbeSample(sequence: sequence, outcome: .transportError))
                                    return
                                }
                                awaitResponse(allowChallengeRetry: false)
                            })
                        } else {
                            finish(ProbeSample(sequence: sequence, outcome: .invalidResponse))
                        }
                    }
                }

                timer.schedule(deadline: .now() + timeoutSeconds)
                timer.setEventHandler {
                    finish(ProbeSample(sequence: sequence, outcome: .timeout))
                }
                timer.resume()

                connection.stateUpdateHandler = { state in
                    switch state {
                    case .ready:
                        sendProbe(with: challengeToken)
                    case .failed, .cancelled:
                        finish(ProbeSample(sequence: sequence, outcome: .transportError))
                    default:
                        break
                    }
                }
                connection.start(queue: queue)
            }
        }, onCancel: {
            timer.cancel()
            connection.cancel()
        })
    }

    public func probeTCPConnectSample(
        ip: String,
        port: UInt16,
        sequence: Int,
        timeoutSeconds: TimeInterval
    ) async -> ProbeSample {
        guard let nwPort = NWEndpoint.Port(rawValue: port) else {
            return ProbeSample(sequence: sequence, outcome: .transportError)
        }

        let connection = NWConnection(host: NWEndpoint.Host(ip), port: nwPort, using: .tcp)
        let queue = DispatchQueue(label: "com.lagcheck.dx.tcp-connect")
        let timer = DispatchSource.makeTimerSource(queue: queue)

        return await withTaskCancellationHandler(operation: {
            await withCheckedContinuation { continuation in
                let start = ContinuousClock.now
                let isResumed = OSAllocatedUnfairLock(initialState: false)
                let finish: @Sendable (ProbeSample) -> Void = { sample in
                    let shouldResume = isResumed.withLock { resumed -> Bool in
                        guard !resumed else { return false }
                        resumed = true
                        return true
                    }
                    guard shouldResume else { return }
                    timer.cancel()
                    connection.cancel()
                    continuation.resume(returning: sample)
                }

                timer.schedule(deadline: .now() + timeoutSeconds)
                timer.setEventHandler {
                    finish(ProbeSample(sequence: sequence, outcome: .timeout))
                }
                timer.resume()

                connection.stateUpdateHandler = { state in
                    switch state {
                    case .ready:
                        let elapsed = ContinuousClock.now - start
                        let rttMs = Double(elapsed.components.seconds) * 1000.0
                            + Double(elapsed.components.attoseconds) / 1_000_000_000_000_000.0
                        finish(ProbeSample(sequence: sequence, roundTripMilliseconds: rttMs, outcome: .received))
                    case .failed, .cancelled:
                        finish(ProbeSample(sequence: sequence, outcome: .transportError))
                    default:
                        break
                    }
                }
                connection.start(queue: queue)
            }
        }, onCancel: {
            timer.cancel()
            connection.cancel()
        })
    }
}

public struct DiagnosticsCustomServerProber: DiagnosticsCustomServerProbing {
    public static let defaultProbeCount = 20
    private static let tcpGiveUpAfter = 5
    public static let handshakeAttempts = 3

    private let dnsResolver: any DiagnosticsDNSResolving
    private let transport: any DiagnosticsCustomServerTransport
    private let handshakeTimeoutSeconds: TimeInterval
    private let probeTimeoutSeconds: TimeInterval
    private let interProbeDelay: Duration

    public init(
        dnsResolver: any DiagnosticsDNSResolving = POSIXDiagnosticsDNSResolver(),
        transport: any DiagnosticsCustomServerTransport = NWDiagnosticsCustomServerTransport(),
        handshakeTimeoutSeconds: TimeInterval = 0.55,
        probeTimeoutSeconds: TimeInterval = 1.5,
        interProbeDelay: Duration = .milliseconds(150)
    ) {
        self.dnsResolver = dnsResolver
        self.transport = transport
        self.handshakeTimeoutSeconds = handshakeTimeoutSeconds
        self.probeTimeoutSeconds = probeTimeoutSeconds
        self.interProbeDelay = interProbeDelay
    }

    public func probe(
        target: DiagnosticsTarget,
        onProgress: @escaping @Sendable (DiagnosticsCustomServerProgress) async -> Void
    ) async -> DiagnosticsCustomServerOutcome {
        await onProgress(.stage(.resolvingDNS))
        guard !Task.isCancelled else {
            return cancelledOutcome(target: target, resolvedIPs: [], usedIP: nil, protocolKind: .udpSteamA2S)
        }

        let resolvedIPs: [String]
        switch target.kind {
        case .ipv4, .ipv6:
            resolvedIPs = [target.host]
        case .hostname:
            resolvedIPs = await dnsResolver.resolveIPs(host: target.host)
        }

        guard !Task.isCancelled else {
            return cancelledOutcome(target: target, resolvedIPs: resolvedIPs, usedIP: nil, protocolKind: .udpSteamA2S)
        }

        guard let selectedIP = resolvedIPs.first else {
            let emptyReading = DiagnosticsReadingBridge.evaluate(protocol: .udpSteamA2S, samples: [])
            return DiagnosticsCustomServerOutcome(
                target: target,
                resolvedIPs: [],
                usedIP: nil,
                reading: emptyReading,
                dnsResolutionFailed: true
            )
        }

        await onProgress(.resolvedIPs(resolvedIPs, selectedIP: selectedIP))
        let port = UInt16(clamping: target.port)

        // Etapa 1: tenta UDP Steam A2S na porta exata (3 tentativas curtas de handshake/info)
        await onProgress(.stage(.probingUDP(completed: 0, total: Self.defaultProbeCount)))
        var matchedUDP = false
        var challengeToken: UInt32?

        for _ in 0..<Self.handshakeAttempts {
            if Task.isCancelled {
                return cancelledOutcome(target: target, resolvedIPs: resolvedIPs, usedIP: selectedIP, protocolKind: .udpSteamA2S)
            }
            let handshake = await transport.probeSteamA2SHandshake(
                ip: selectedIP,
                port: port,
                timeoutSeconds: handshakeTimeoutSeconds
            )
            switch handshake {
            case .challenge(let token):
                matchedUDP = true
                challengeToken = token
            case .info:
                matchedUDP = true
            case .noResponse:
                break
            }
            if matchedUDP { break }
        }

        guard !Task.isCancelled else {
            return cancelledOutcome(target: target, resolvedIPs: resolvedIPs, usedIP: selectedIP, protocolKind: .udpSteamA2S)
        }

        if matchedUDP {
            var samples: [ProbeSample] = []
            samples.reserveCapacity(Self.defaultProbeCount)
            for seq in 0..<Self.defaultProbeCount {
                if Task.isCancelled {
                    return cancelledOutcome(target: target, resolvedIPs: resolvedIPs, usedIP: selectedIP, protocolKind: .udpSteamA2S)
                }
                let result = await transport.probeSteamA2SSample(
                    ip: selectedIP,
                    port: port,
                    sequence: seq,
                    challengeToken: challengeToken,
                    timeoutSeconds: probeTimeoutSeconds
                )
                challengeToken = result.updatedChallengeToken
                samples.append(result.sample)
                await onProgress(.stage(.probingUDP(completed: seq + 1, total: Self.defaultProbeCount)))
                if seq < Self.defaultProbeCount - 1, interProbeDelay > .zero {
                    try? await Task.sleep(for: interProbeDelay)
                }
            }
            let reading = DiagnosticsReadingBridge.evaluate(protocol: .udpSteamA2S, samples: samples)
            return DiagnosticsCustomServerOutcome(
                target: target,
                resolvedIPs: resolvedIPs,
                usedIP: selectedIP,
                reading: reading
            )
        }

        // Etapa 2: somente sem resposta UDP, transiciona explicitamente para TCP Connect na mesma porta exata
        await onProgress(.stage(.fallingBackToTCP))
        await onProgress(.stage(.probingTCP(completed: 0, total: Self.defaultProbeCount)))

        var tcpSamples: [ProbeSample] = []
        tcpSamples.reserveCapacity(Self.defaultProbeCount)
        for seq in 0..<Self.defaultProbeCount {
            if Task.isCancelled {
                return cancelledOutcome(target: target, resolvedIPs: resolvedIPs, usedIP: selectedIP, protocolKind: .tcpConnect)
            }
            let sample = await transport.probeTCPConnectSample(
                ip: selectedIP,
                port: port,
                sequence: seq,
                timeoutSeconds: probeTimeoutSeconds
            )
            tcpSamples.append(sample)
            await onProgress(.stage(.probingTCP(completed: seq + 1, total: Self.defaultProbeCount)))
            // Nada respondeu nas primeiras tentativas: não insiste até o fim.
            if seq + 1 >= Self.tcpGiveUpAfter, tcpSamples.allSatisfy({ $0.outcome != .received }) { break }
            if seq < Self.defaultProbeCount - 1, interProbeDelay > .zero {
                try? await Task.sleep(for: interProbeDelay)
            }
        }

        let reading = DiagnosticsReadingBridge.evaluate(protocol: .tcpConnect, samples: tcpSamples)
        return DiagnosticsCustomServerOutcome(
            target: target,
            resolvedIPs: resolvedIPs,
            usedIP: selectedIP,
            reading: reading
        )
    }

    private func cancelledOutcome(
        target: DiagnosticsTarget,
        resolvedIPs: [String],
        usedIP: String?,
        protocolKind: DiagnosticsProtocol
    ) -> DiagnosticsCustomServerOutcome {
        DiagnosticsCustomServerOutcome(
            target: target,
            resolvedIPs: resolvedIPs,
            usedIP: usedIP,
            reading: DiagnosticsReadingBridge.evaluate(protocol: protocolKind, samples: [])
        )
    }
}
