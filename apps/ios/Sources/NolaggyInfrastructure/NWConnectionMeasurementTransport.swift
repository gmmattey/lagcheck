import Foundation
import Network
import NolaggyApplication
import NolaggyDomain
import Security

/// Transporte UDP do piloto. Ele só mede o destino configurado e nunca tenta outro protocolo.
/// A composição do app o habilita somente no binário Debug instalado em iPhone.
public struct NWConnectionMeasurementTransport: MeasurementTransport {
    public init() {}

    public func collect(
        session _: MeasurementSession,
        plan: QuickCheckPlan,
        onSample: @escaping @Sendable (ProbeSample) async -> Void
    ) async -> [ProbeSample] {
        await measure(plan: plan, load: nil, onSample: onSample)
    }

    public func collectUnderLoad(
        session _: MeasurementSession,
        plan: QuickCheckPlan,
        load: LoadActivitySignal,
        onSample: @escaping @Sendable (ProbeSample) async -> Void
    ) async -> [ProbeSample] {
        await measure(plan: plan, load: load, onSample: onSample)
    }

    /// Com `load`, envia só enquanto o download está ativo e, em rotas GameLift, por várias portas
    /// (Decisão 185). `onSample` reflete só a primeira porta, no mesmo ritmo do repouso.
    private func measure(
        plan: QuickCheckPlan,
        load: LoadActivitySignal?,
        onSample: @escaping @Sendable (ProbeSample) async -> Void
    ) async -> [ProbeSample] {
        let protocolKind = plan.endpoint.protocolKind
        let ports = load != nil && protocolKind == .gameLiftPing ? ProbeAcceptancePolicy.loadPortCount : 1
        let maximumCount = plan.probeCount * ports
        let minimumCount = load != nil ? min(ProbeAcceptancePolicy.loadMinimumProbes, maximumCount) : maximumCount
        let generated: (probes: [(sequence: Int, payload: Data)], validator: @Sendable (Data, Data) -> Bool)
        do {
            generated = try Self.generateProbes(
                count: maximumCount,
                protocolKind: protocolKind
            )
        } catch {
            return (0..<plan.probeCount).map {
                ProbeSample(sequence: $0, outcome: .transportError)
            }
        }

        let ledger = ProbeLedger(probes: generated.probes, isCorrelatedResponse: generated.validator)
        let challengeHolder = SteamChallengeHolder()
        let emit: @Sendable (ProbeSample) async -> Void = { sample in
            guard sample.sequence % ports == 0 else { return }
            await onSample(ProbeSample(
                sequence: sample.sequence / ports,
                roundTripMilliseconds: sample.roundTripMilliseconds,
                outcome: sample.outcome,
                arrivalIndex: sample.arrivalIndex
            ))
        }

        let connections = (0..<ports).map { _ in
            UDPConnection(
                host: NWEndpoint.Host(plan.endpoint.host),
                port: NWEndpoint.Port(rawValue: plan.endpoint.port)!
            ) { response, receivedAt in
                if protocolKind == .steamA2S && SteamQueryA2SPayloadCodec.isChallengeResponse(response) {
                    if let token = try? SteamQueryA2SPayloadCodec.decodeChallenge(response) {
                        challengeHolder.setToken(token)
                    }
                    return
                }
                if let sample = ledger.accept(response: response, receivedAt: receivedAt) {
                    Task { await emit(sample) }
                }
            }
        }
        let cancelAll: @Sendable () -> Void = { connections.forEach { $0.cancel() } }

        return await withTaskCancellationHandler(operation: {
            for connection in connections {
                guard await connection.start() else {
                    cancelAll()
                    return (0..<plan.probeCount).map {
                        ProbeSample(sequence: $0, outcome: .transportError)
                    }
                }
            }

            // Sem o primeiro byte não há rede ocupada para medir.
            if let load {
                while !load.hasStarted, !load.isFinished, !Task.isCancelled {
                    await sleep(until: DispatchTime.now().uptimeNanoseconds + 5_000_000)
                }
                guard load.hasStarted, !Task.isCancelled else {
                    cancelAll()
                    return []
                }
            }

            // Para Steam A2S, realiza sondagem preliminar para obter o challengeToken antes dos probes.
            if protocolKind == .steamA2S {
                connections[0].send(SteamQueryA2SPayloadCodec.encodeInitialRequest()) {}
                for _ in 0..<6 {
                    if challengeHolder.getToken() != nil { break }
                    await sleep(until: DispatchTime.now().uptimeNanoseconds + 50_000_000)
                }
            }

            let intervalSeconds = plan.sendWindowSeconds / Double(maximumCount)
            let intervalNanoseconds = UInt64(intervalSeconds * 1_000_000_000)
            let closureNanoseconds = UInt64(plan.closureSeconds * 1_000_000_000)

            // `t0` é obtido imediatamente antes do primeiro envio; os payloads já estão prontos.
            let start = DispatchTime.now().uptimeNanoseconds
            var lastSentAt = start
            for probe in generated.probes {
                guard !Task.isCancelled else {
                    cancelAll()
                    return []
                }

                let scheduledAt = start + UInt64(probe.sequence) * intervalNanoseconds
                await sleep(until: scheduledAt)
                guard !Task.isCancelled else {
                    cancelAll()
                    return []
                }
                if let load, probe.sequence >= minimumCount, load.isFinished { break }

                if probe.sequence % ports == 0 {
                    for sample in ledger.expireTimeouts(at: DispatchTime.now().uptimeNanoseconds) {
                        await emit(sample)
                    }
                }

                let payloadToSend: Data
                if protocolKind == .steamA2S, let token = challengeHolder.getToken() {
                    payloadToSend = SteamQueryA2SPayloadCodec.encodeAuthenticatedRequest(challengeToken: token)
                } else {
                    payloadToSend = probe.payload
                }

                lastSentAt = DispatchTime.now().uptimeNanoseconds
                ledger.register(sequence: probe.sequence, payload: payloadToSend, sentAt: lastSentAt)
                connections[probe.sequence % ports].send(payloadToSend) {
                    ledger.markTransportError(sequence: probe.sequence)
                }
            }

            // A drenagem termina no limite de closureSeconds, ou antes se tudo já teve resposta.
            // Na carga o último envio não tem hora fixa: espera o timeout dele.
            let closureDeadline = load == nil
                ? start + closureNanoseconds
                : lastSentAt + UInt64(ProbeAcceptancePolicy.timeoutSeconds * 1_000_000_000)
            while DispatchTime.now().uptimeNanoseconds < closureDeadline,
                  !(plan.closesWhenAllResolved && ledger.isAllResolved(onlySent: load != nil)) {
                guard !Task.isCancelled else {
                    cancelAll()
                    return []
                }
                let nextTick = min(DispatchTime.now().uptimeNanoseconds + 100_000_000, closureDeadline)
                await sleep(until: nextTick)
                for sample in ledger.expireTimeouts(at: DispatchTime.now().uptimeNanoseconds) {
                    await emit(sample)
                }
            }

            cancelAll()
            guard !Task.isCancelled else { return [] }
            let samples = ledger.finish(at: DispatchTime.now().uptimeNanoseconds, onlySent: load != nil)
            guard ports > 1 else { return samples }
            return samples.map {
                ProbeSample(sequence: $0.sequence, roundTripMilliseconds: $0.roundTripMilliseconds, outcome: $0.outcome,
                            arrivalIndex: $0.arrivalIndex, lane: max(0, $0.sequence) % ports)
            }
        }, onCancel: {
            cancelAll()
        })
    }

    static func generateProbes(
        count: Int,
        protocolKind: ProbeProtocolKind
    ) throws -> (probes: [(sequence: Int, payload: Data)], validator: @Sendable (Data, Data) -> Bool) {
        switch protocolKind {
        case .gameLiftPing:
            let sessionID = try SecureRandom.uuid()
            let probes = try (0..<count).map { sequence in
                let payload = PingBeaconPayload(
                    sessionID: sessionID,
                    sequence: UInt32(sequence),
                    nonce: try SecureRandom.uint64()
                )
                return (sequence, PingBeaconPayloadCodec.encode(payload))
            }
            return (probes, { req, resp in PingBeaconPayloadCodec.isExactEcho(of: req, response: resp) })

        case .playFabQoS:
            let sessionID = try SecureRandom.uuid()
            let probes = try (0..<count).map { sequence in
                let payload = PlayFabQoSPayload(
                    sessionID: sessionID,
                    sequence: UInt32(sequence),
                    nonce: try SecureRandom.uint64()
                )
                return (sequence, PlayFabQoSPayloadCodec.encode(payload))
            }
            return (probes, { req, resp in PlayFabQoSPayloadCodec.isValidEcho(of: req, response: resp) })

        case .steamA2S:
            let initialPayload = SteamQueryA2SPayloadCodec.encodeInitialRequest()
            let probes = (0..<count).map { sequence in
                (sequence, initialPayload)
            }
            return (probes, { _, resp in SteamQueryA2SPayloadCodec.isValidInfoResponse(resp) })
        }
    }

    private func sleep(until deadline: UInt64) async {
        let now = DispatchTime.now().uptimeNanoseconds
        guard deadline > now else { return }
        try? await Task.sleep(nanoseconds: deadline - now)
    }
}

/// Coleta exclusiva da pré-leitura regional: três probes, um por segundo,
/// cada um válido apenas durante dois segundos. O destino vem do snapshot.
public struct NWRegionalPreReadCollector: RegionalPreReadCollecting {
    private let onEvent: RegionalPreReadEventHandler?

    /// `onEvent` recebe cada envio e cada resposta real, para o mapa de medição.
    public init(onEvent: RegionalPreReadEventHandler? = nil) {
        self.onEvent = onEvent
    }

    public func collect(candidate: RegionalSelectionCandidate) async -> [RegionalPreReadSample] {
        let portRaw = candidate.resolvedContext.destination.port
        let protocolKind = candidate.resolvedContext.probeProtocol
        guard let port = NWEndpoint.Port(rawValue: portRaw) else {
            return Array(repeating: RegionalPreReadSample(outcome: .transportError), count: 3)
        }
        let generated: (probes: [(sequence: Int, payload: Data)], validator: @Sendable (Data, Data) -> Bool)
        do {
            generated = try NWConnectionMeasurementTransport.generateProbes(
                count: 3,
                protocolKind: candidate.resolvedContext.destination.protocolKind
            )
        } catch {
            return Array(repeating: RegionalPreReadSample(outcome: .transportError), count: 3)
        }
        guard generated.probes.count == 3 else {
            return Array(repeating: RegionalPreReadSample(outcome: .transportError), count: 3)
        }
        let ledger = ProbeLedger(probes: generated.probes, isCorrelatedResponse: generated.validator)
        let regionID = candidate.regionID
        let onEvent = onEvent
        let connection = UDPConnection(host: NWEndpoint.Host(candidate.resolvedContext.destination.host), port: port) { response, receivedAt in
            if let sample = ledger.accept(response: response, receivedAt: receivedAt),
               sample.isValidResponse, let rtt = sample.roundTripMilliseconds {
                onEvent?(regionID, .answered(rttMilliseconds: rtt))
            }
        }
        guard await connection.start() else {
            connection.cancel()
            return Array(repeating: RegionalPreReadSample(outcome: .transportError), count: 3)
        }
        let start = DispatchTime.now().uptimeNanoseconds
        for (sequence, payload) in generated.probes {
            guard !Task.isCancelled else { connection.cancel(); return [] }
            let deadline = start + UInt64(sequence) * 1_000_000_000
            let now = DispatchTime.now().uptimeNanoseconds
            if deadline > now { try? await Task.sleep(nanoseconds: deadline - now) }
            let sentAt = DispatchTime.now().uptimeNanoseconds
            ledger.register(sequence: sequence, payload: payload, sentAt: sentAt)
            connection.send(payload) { ledger.markTransportError(sequence: sequence) }
            onEvent?(regionID, .sent)
        }
        try? await Task.sleep(nanoseconds: 2_000_000_000)
        connection.cancel()
        let samples = ledger.finish(at: DispatchTime.now().uptimeNanoseconds).filter { $0.sequence >= 0 }
        for sample in samples where !sample.isValidResponse {
            onEvent?(regionID, .unanswered)
        }
        return samples.map { RegionalPreReadSample(outcome: $0.outcome, roundTripMilliseconds: $0.roundTripMilliseconds) }
    }
}

private final class SteamChallengeHolder: @unchecked Sendable {
    private let lock = NSLock()
    private var token: UInt32?

    func setToken(_ t: UInt32) {
        lock.withLock { token = t }
    }

    func getToken() -> UInt32? {
        lock.withLock { token }
    }
}

private enum SecureRandom {
    static func uuid() throws -> UUID {
        var bytes = [UInt8](repeating: 0, count: 16)
        let status = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        guard status == errSecSuccess else { throw RandomError.unavailable }
        return UUID(uuid: (
            bytes[0], bytes[1], bytes[2], bytes[3],
            bytes[4], bytes[5], bytes[6], bytes[7],
            bytes[8], bytes[9], bytes[10], bytes[11],
            bytes[12], bytes[13], bytes[14], bytes[15]
        ))
    }

    static func uint64() throws -> UInt64 {
        var value: UInt64 = 0
        let status = withUnsafeMutableBytes(of: &value) { bytes in
            SecRandomCopyBytes(kSecRandomDefault, bytes.count, bytes.baseAddress!)
        }
        guard status == errSecSuccess else { throw RandomError.unavailable }
        return value
    }

    enum RandomError: Error { case unavailable }
}

/// Mantém a correlação e os prazos fora de `NWConnection`, para que possam ser testados sem rede.
final class ProbeLedger: @unchecked Sendable {
    private struct PendingProbe {
        let payload: Data
        var sentAt: UInt64?
        var result: ProbeSample?
    }

    private let lock = NSLock()
    private var probes: [Int: PendingProbe]
    private var invalidResponseCount = 0
    private var receivedCount = 0
    private let isCorrelatedResponse: @Sendable (_ request: Data, _ response: Data) -> Bool

    init(
        probes: [(sequence: Int, payload: Data)],
        isCorrelatedResponse: @escaping @Sendable (_ request: Data, _ response: Data) -> Bool = { $0 == $1 }
    ) {
        self.probes = Dictionary(uniqueKeysWithValues: probes.map { ($0.sequence, PendingProbe(payload: $0.payload, sentAt: nil, result: nil)) })
        self.isCorrelatedResponse = isCorrelatedResponse
    }

    convenience init(probes: [(sequence: Int, payload: Data)], protocolKind: ProbeProtocolKind) {
        let validator: @Sendable (Data, Data) -> Bool
        switch protocolKind {
        case .gameLiftPing:
            validator = { req, resp in PingBeaconPayloadCodec.isExactEcho(of: req, response: resp) }
        case .playFabQoS:
            validator = { req, resp in PlayFabQoSPayloadCodec.isValidEcho(of: req, response: resp) }
        case .steamA2S:
            validator = { _, resp in SteamQueryA2SPayloadCodec.isValidInfoResponse(resp) }
        }
        self.init(probes: probes, isCorrelatedResponse: validator)
    }

    func register(sequence: Int, payload: Data, sentAt: UInt64) {
        lock.withLock {
            guard var probe = probes[sequence] else { return }
            probe.sentAt = sentAt
            probes[sequence] = PendingProbe(payload: payload, sentAt: sentAt, result: probe.result)
        }
    }

    func accept(response: Data, receivedAt: UInt64) -> ProbeSample? {
        lock.withLock {
            let timeoutNanoseconds = UInt64(ProbeAcceptancePolicy.timeoutSeconds * 1_000_000_000)
            guard let match = probes
                .filter({ entry in
                    guard let sentAt = entry.value.sentAt,
                          entry.value.result == nil,
                          receivedAt >= sentAt,
                          receivedAt - sentAt < timeoutNanoseconds else {
                        return false
                    }
                    return true
                })
                .sorted(by: {
                    ($0.value.sentAt ?? 0) < ($1.value.sentAt ?? 0)
                })
                .first(where: { isCorrelatedResponse($0.value.payload, response) }),
                var probe = probes[match.key],
                let sentAt = probe.sentAt else {
                invalidResponseCount += 1
                return nil
            }

            let arrival = receivedCount
            receivedCount += 1

            let sample = ProbeSample(
                sequence: match.key,
                roundTripMilliseconds: Double(receivedAt - sentAt) / 1_000_000,
                outcome: .received,
                arrivalIndex: arrival
            )
            probe.result = sample
            probes[match.key] = probe
            return sample
        }
    }

    /// Com `onlySent`, ignora o que nunca saiu (fase de carga, de tamanho variável).
    func isAllResolved(onlySent: Bool = false) -> Bool {
        lock.withLock { probes.values.allSatisfy { $0.result != nil || (onlySent && $0.sentAt == nil) } }
    }

    func expireTimeouts(at currentTime: UInt64, timeoutNanoseconds: UInt64 = UInt64(ProbeAcceptancePolicy.timeoutSeconds * 1_000_000_000)) -> [ProbeSample] {
        lock.withLock {
            var timedOut: [ProbeSample] = []
            for sequence in probes.keys.sorted() {
                guard var probe = probes[sequence],
                      let sentAt = probe.sentAt,
                      probe.result == nil else { continue }
                if currentTime >= sentAt + timeoutNanoseconds {
                    let sample = ProbeSample(sequence: sequence, outcome: .timeout)
                    probe.result = sample
                    probes[sequence] = probe
                    timedOut.append(sample)
                }
            }
            return timedOut
        }
    }

    func markTransportError(sequence: Int) {
        lock.withLock {
            guard var probe = probes[sequence], probe.sentAt != nil, probe.result == nil else { return }
            probe.result = ProbeSample(sequence: sequence, outcome: .transportError)
            probes[sequence] = probe
        }
    }

    func finish(at closureTime: UInt64, onlySent: Bool = false) -> [ProbeSample] {
        lock.withLock {
            let keys = probes.keys.sorted().filter { !onlySent || probes[$0]?.sentAt != nil }
            let planned = keys.map { sequence -> ProbeSample in
                guard let probe = probes[sequence] else { return ProbeSample(sequence: sequence, outcome: .transportError) }
                if let result = probe.result { return result }
                return ProbeSample(sequence: sequence, outcome: .timeout)
            }
            // Uma resposta inválida é diagnóstico separado: ela não substitui o timeout do probe.
            let invalid = (0..<invalidResponseCount).map { _ in
                ProbeSample(sequence: -1, outcome: .invalidResponse)
            }
            return planned + invalid
        }
    }
}

private final class ConnectionReadyWaiter: @unchecked Sendable {
    private let lock = NSLock()
    private var continuation: CheckedContinuation<Bool, Never>?

    init(continuation: CheckedContinuation<Bool, Never>) {
        self.continuation = continuation
    }

    func resume(_ value: Bool) {
        lock.lock()
        let cont = continuation
        continuation = nil
        lock.unlock()
        cont?.resume(returning: value)
    }
}

private final class UDPConnection: @unchecked Sendable {
    private let connection: NWConnection
    private let queue = DispatchQueue(label: "com.nolaggy.pilot.udp")
    private let onResponse: @Sendable (Data, UInt64) -> Void

    init(host: NWEndpoint.Host, port: NWEndpoint.Port, onResponse: @escaping @Sendable (Data, UInt64) -> Void) {
        connection = NWConnection(host: host, port: port, using: .udp)
        self.onResponse = onResponse
    }

    func start() async -> Bool {
        await withCheckedContinuation { continuation in
            let waiter = ConnectionReadyWaiter(continuation: continuation)
            connection.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    waiter.resume(true)
                case .failed, .cancelled:
                    waiter.resume(false)
                default:
                    break
                }
            }
            connection.start(queue: queue)
            receiveNext()
            Task {
                try? await Task.sleep(for: .seconds(3))
                waiter.resume(false)
            }
        }
    }

    func send(_ payload: Data, onError: @escaping @Sendable () -> Void) {
        connection.send(content: payload, completion: .contentProcessed { error in
            if error != nil { onError() }
        })
    }

    func cancel() {
        connection.cancel()
    }

    private func receiveNext() {
        connection.receiveMessage { [weak self] data, _, _, error in
            guard let self else { return }
            if let data {
                self.onResponse(data, DispatchTime.now().uptimeNanoseconds)
            }
            guard error == nil else { return }
            self.receiveNext()
        }
    }
}

/// Pré-validação curta e silenciosa para um candidato A2S já assinado. Não é
/// scanner: abre no máximo uma conexão UDP para o host/porta recebido e só
/// aceita uma resposta cuja identidade seja a esperada.
public final class SteamA2SRoutePreflight: GameRoutePreflighting, @unchecked Sendable {
    private let timeout: Duration
    private let queue: DispatchQueue

    public init(timeout: Duration = .seconds(2), queue: DispatchQueue = DispatchQueue(label: "com.lagcheck.a2s-preflight")) {
        self.timeout = timeout
        self.queue = queue
    }

    public func validates(candidate: ResolvedMeasurementContext, identity: RemoteCatalogRouteIdentity) async -> Bool {
        guard candidate.destination.protocolKind == .steamA2S,
              let port = NWEndpoint.Port(rawValue: candidate.destination.port) else { return false }
        let connection = NWConnection(host: NWEndpoint.Host(candidate.destination.host), port: port, using: .udp)
        return await withCheckedContinuation { continuation in
            let completion = A2SPreflightCompletion(connection: connection, continuation: continuation)
            let machine = A2SPreflightMachineBox(SteamA2SPreflightMachine(identity: identity))
            connection.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    Self.send(machine.initialRequest, on: connection, machine: machine, completion: completion)
                case .failed, .cancelled:
                    completion.finish(false)
                default:
                    break
                }
            }
            connection.start(queue: queue)
            Task { [timeout] in
                try? await Task.sleep(for: timeout)
                completion.finish(false)
            }
        }
    }

    private static func send(_ payload: Data, on connection: NWConnection, machine: A2SPreflightMachineBox, completion: A2SPreflightCompletion) {
        connection.send(content: payload, completion: .contentProcessed { error in
            guard error == nil else { completion.finish(false); return }
            connection.receiveMessage { data, _, _, error in
                switch machine.receive(error == nil ? data : nil) {
                case let .send(next): send(next, on: connection, machine: machine, completion: completion)
                case .accept: completion.finish(true)
                case .reject: completion.finish(false)
                }
            }
        })
    }
}

private final class A2SPreflightMachineBox: @unchecked Sendable {
    private let lock = NSLock()
    private var machine: SteamA2SPreflightMachine

    init(_ machine: SteamA2SPreflightMachine) { self.machine = machine }

    var initialRequest: Data { machine.initialRequest }

    func receive(_ datagram: Data?) -> SteamA2SPreflightMachine.Step {
        lock.lock(); defer { lock.unlock() }
        return machine.receive(datagram)
    }
}

private final class A2SPreflightCompletion: @unchecked Sendable {
    private let lock = NSLock()
    private var continuation: CheckedContinuation<Bool, Never>?
    private let connection: NWConnection

    init(connection: NWConnection, continuation: CheckedContinuation<Bool, Never>) {
        self.connection = connection
        self.continuation = continuation
    }

    func finish(_ value: Bool) {
        lock.lock()
        let continuation = self.continuation
        self.continuation = nil
        lock.unlock()
        guard let continuation else { return }
        connection.cancel()
        continuation.resume(returning: value)
    }
}
