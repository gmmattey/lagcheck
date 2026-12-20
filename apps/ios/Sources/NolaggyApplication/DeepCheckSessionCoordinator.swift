import Foundation
import NolaggyDomain

public enum NetworkInterfaceType: String, Sendable {
    case wifi
    case cellular
    case other
    case none
}

/// Disponibilidade de interface de rede (Wi-Fi e Celular) separada do observador de mudanças
/// para que os pré-requisitos do Deep Check sejam verificáveis sem depender de `NWPathMonitor` em testes.
public protocol WiFiAvailability: Sendable {
    func isWiFiAvailable() async -> Bool
    func isCellularAvailable() async -> Bool
    func currentInterface() async -> NetworkInterfaceType
}

public extension WiFiAvailability {
    func isCellularAvailable() async -> Bool { false }
    func currentInterface() async -> NetworkInterfaceType {
        if await isWiFiAvailable() { return .wifi }
        if await isCellularAvailable() { return .cellular }
        return .none
    }
}

public struct DeepCheckPlan: Equatable, Sendable {
    public let restProbePlan: QuickCheckPlan
    public let loadProbePlan: QuickCheckPlan
    public let loadRequest: LoadRequest

    public init(restProbePlan: QuickCheckPlan, loadProbePlan: QuickCheckPlan, loadRequest: LoadRequest) {
        self.restProbePlan = restProbePlan
        self.loadProbePlan = loadProbePlan
        self.loadRequest = loadRequest
    }
}

/// A carga não carrega contexto de jogo, pessoa ou sessão; é apenas o limite técnico
/// para o adaptador HTTP autorizado.
public struct LoadRequest: Equatable, Sendable {
    public let url: URL
    public let maximumBytes: Int
    public let maximumDuration: Duration
    public let isWiFi: Bool

    public init(
        url: URL,
        maximumBytes: Int = 10 * 1024 * 1024,
        maximumDuration: Duration = .seconds(ProbeAcceptancePolicy.loadWindowSeconds),
        isWiFi: Bool = true
    ) {
        self.url = url
        self.maximumBytes = maximumBytes
        self.maximumDuration = maximumDuration
        self.isWiFi = isWiFi
    }

    public func configuring(isWiFi: Bool) -> LoadRequest {
        LoadRequest(
            url: url,
            maximumBytes: maximumBytes,
            maximumDuration: maximumDuration,
            isWiFi: isWiFi
        )
    }
}

public enum LoadTransferOutcome: Equatable, Sendable {
    case completed(bytesTransferred: Int)
    case unavailable
}

public protocol LoadTransport: Sendable {
    func transfer(_ request: LoadRequest) async -> LoadTransferOutcome
    /// `onFirstByte` marca o início da rede ocupada (Decisão 185); `onProgress` move a barra da fase (Decisão 186).
    func transfer(
        _ request: LoadRequest,
        onFirstByte: @escaping @Sendable () -> Void,
        onProgress: @escaping @Sendable (Double) -> Void
    ) async -> LoadTransferOutcome
}

public extension LoadTransport {
    func transfer(
        _ request: LoadRequest,
        onFirstByte: @escaping @Sendable () -> Void,
        onProgress _: @escaping @Sendable (Double) -> Void
    ) async -> LoadTransferOutcome {
        onFirstByte()
        return await transfer(request)
    }
}

public enum DeepCheckPhase: Equatable, Sendable {
    case rest
    case load
}

/// Explica à apresentação se a ausência da leitura sob carga veio do transporte HTTP.
/// Dados UDP insuficientes na segunda fase continuam sendo uma medição sem impacto,
/// não uma falha de carga.
public enum DeepCheckLoadAvailability: Equatable, Sendable {
    case measured
    case loadUnavailable
}

public enum DeepCheckSessionState: Equatable, Sendable {
    case idle
    case requiresWiFi
    case requiresCellularConsent
    case measuring(MeasurementSession, DeepCheckPhase)
    case completed(MeasurementSession, DeepCheckEvaluation, DeepCheckLoadAvailability)
    case cancelled(MeasurementSession, MeasurementCancellationReason)
}

/// Amostras válidas da fase em curso, destinadas apenas à apresentação ao vivo.
/// A sessão as descarta ao cancelar ou concluir; histórico nunca as recebe.
/// Série final efêmera do Deep Check, retida somente enquanto o resultado da
/// mesma sessão permanece aberto. Nunca entra em histórico ou persistência.
public struct FinalDeepCheckTrace: Equatable, Sendable {
    public let sessionID: UUID
    public let restSamples: [ProbeSample]
    public let loadSamples: [ProbeSample]

    public init(sessionID: UUID, restSamples: [ProbeSample], loadSamples: [ProbeSample]) {
        self.sessionID = sessionID
        self.restSamples = restSamples
        self.loadSamples = loadSamples
    }
}

public struct DeepCheckMeasurementProgress: Equatable, Sendable {
    public let phase: DeepCheckPhase
    public let receivedSamples: [ProbeSample]
    /// Série concluída de repouso exposta somente enquanto a fase de carga está ativa.
    /// A apresentação pode desenhá-la como referência, sem misturar as distribuições.
    public let restSamples: [ProbeSample]

    /// Quanto do download da fase de carga já foi (0 a 1); 0 no repouso.
    public let loadFraction: Double

    public init(phase: DeepCheckPhase, receivedSamples: [ProbeSample], restSamples: [ProbeSample] = [], loadFraction: Double = 0) {
        self.loadFraction = loadFraction
        self.phase = phase
        self.receivedSamples = receivedSamples
        self.restSamples = restSamples
    }
}

public enum DeepCheckSessionError: Error, Equatable, Sendable {
    case requiresWiFi
    case requiresCellularConsent
    case noConnection
    case alreadyActive
}

/// Orquestra as duas fases sem misturar suas amostras. Persiste somente o snapshot
/// final por meio do repositório; não produz UI nem reavalia o score do repouso.
public actor DeepCheckSessionCoordinator {
    private var activeSession: MeasurementSession?
    private var state: DeepCheckSessionState = .idle
    private var activePhase: DeepCheckPhase?
    private var activeCellularConsent: Bool = false
    private var partialSamples: [ProbeSample] = []
    private var allReceivedSamples: [ProbeSample] = []
    private var completedRestSamples: [ProbeSample] = []
    private var activeLoadActivity: LoadActivitySignal?
    private var finalTrace: FinalDeepCheckTrace?
    private var executionTask: Task<Void, Never>?
    private var pathTask: Task<Void, Never>?
    private let transport: any MeasurementTransport
    private let loadTransport: any LoadTransport
    private let pathObserver: any NetworkPathObserver
    private let wifiAvailability: any WiFiAvailability
    private let historyRepository: any MeasurementHistoryRepository

    public init(
        transport: any MeasurementTransport,
        loadTransport: any LoadTransport,
        pathObserver: any NetworkPathObserver,
        wifiAvailability: any WiFiAvailability,
        historyRepository: any MeasurementHistoryRepository = NoopMeasurementHistoryRepository()
    ) {
        self.transport = transport
        self.loadTransport = loadTransport
        self.pathObserver = pathObserver
        self.wifiAvailability = wifiAvailability
        self.historyRepository = historyRepository
    }

    @discardableResult
    public func start(
        resolvedContext: ResolvedMeasurementContext,
        plan: DeepCheckPlan,
        hasCellularConsent: Bool = false
    ) async throws -> MeasurementSession {
        guard activeSession == nil else { throw DeepCheckSessionError.alreadyActive }
        finalTrace = nil
        let currentInterface = await wifiAvailability.currentInterface()
        guard currentInterface == .wifi || currentInterface == .cellular else {
            state = .requiresWiFi
            throw DeepCheckSessionError.requiresWiFi
        }

        if currentInterface == .cellular && !hasCellularConsent {
            state = .requiresCellularConsent
            throw DeepCheckSessionError.requiresCellularConsent
        }

        let observedPhoneNetwork: NetworkKind = currentInterface == .cellular ? .cellular : .wifi
        let contextWithObservedPhoneNetwork = resolvedContext.withObservedPhoneNetwork(observedPhoneNetwork)
        let session = MeasurementSession(resolvedContext: contextWithObservedPhoneNetwork)

        activeSession = session
        activePhase = .rest
        activeCellularConsent = hasCellularConsent
        partialSamples = []
        completedRestSamples = []
        state = .measuring(session, .rest)

        let coordinator = self
        let observer = pathObserver.pathChanges()
        pathTask = Task { [coordinator] in
            for await _ in observer {
                await coordinator.cancel(id: session.id, reason: .networkPathChanged)
                return
            }
        }
        let transport = transport
        let loadTransport = loadTransport
        let wifiAvailability = wifiAvailability
        executionTask = Task { [coordinator, transport, loadTransport, wifiAvailability] in
            let restSamples = await transport.collect(session: session, plan: plan.restProbePlan) { sample in
                await coordinator.record(sample: sample, for: session.id, phase: .rest)
            }
            await coordinator.beginLoadPhase(
                sessionID: session.id,
                session: session,
                restSamples: restSamples,
                plan: plan,
                transport: transport,
                loadTransport: loadTransport,
                wifiAvailability: wifiAvailability
            )
        }
        return session
    }

    public func cancel(id: UUID, reason: MeasurementCancellationReason = .userInitiated) {
        guard activeSession?.id == id else { return }
        let session = activeSession!
        activeSession = nil
        activePhase = nil
        activeCellularConsent = false
        partialSamples = []
        completedRestSamples = []
        allReceivedSamples = []
        finalTrace = nil
        executionTask?.cancel()
        pathTask?.cancel()
        executionTask = nil
        pathTask = nil
        state = .cancelled(session, reason)
    }

    public func appDidEnterBackground() {
        if let session = activeSession {
            cancel(id: session.id, reason: .appEnteredBackground)
            return
        }
        if case let .completed(session, _, _) = state {
            discardFinalDeepCheckTrace(for: session.id)
        }
    }

    public func currentSession() -> MeasurementSession? { activeSession }
    public func sessionState() -> DeepCheckSessionState { state }

    /// Retorna somente o traço final da mesma sessão que ainda está no estado concluído.
    public func finalDeepCheckTrace(for sessionID: UUID) -> FinalDeepCheckTrace? {
        guard case let .completed(session, _, _) = state,
              session.id == sessionID,
              finalTrace?.sessionID == sessionID else { return nil }
        return finalTrace
    }

    /// Descarta o traço somente para o resultado concluído que o expôs.
    public func discardFinalDeepCheckTrace(for sessionID: UUID) {
        guard case let .completed(session, _, _) = state, session.id == sessionID else { return }
        finalTrace = nil
    }

    public func measurementProgress() -> DeepCheckMeasurementProgress? {
        guard activeSession != nil, let activePhase else { return nil }
        return DeepCheckMeasurementProgress(
            phase: activePhase,
            receivedSamples: partialSamples,
            restSamples: completedRestSamples,
            loadFraction: activePhase == .load ? (activeLoadActivity?.fraction ?? 0) : 0
        )
    }

    private func beginLoadPhase(
        sessionID: UUID,
        session: MeasurementSession,
        restSamples: [ProbeSample],
        plan: DeepCheckPlan,
        transport: any MeasurementTransport,
        loadTransport: any LoadTransport,
        wifiAvailability: any WiFiAvailability
    ) async {
        guard activeSession?.id == sessionID else { return }
        let currentInterface = await wifiAvailability.currentInterface()
        guard currentInterface == .wifi || (currentInterface == .cellular && activeCellularConsent) else {
            cancel(id: sessionID, reason: .networkPathChanged)
            return
        }
        activePhase = .load
        partialSamples = []
        allReceivedSamples = []
        completedRestSamples = restSamples.filter(\.isValidResponse)
        state = .measuring(session, .load)

        let coordinator = self
        let isWiFi = currentInterface == .wifi
        let loadRequest = plan.loadRequest.configuring(isWiFi: isWiFi)
        let activity = LoadActivitySignal()
        activeLoadActivity = activity
        async let loadSamples = transport.collectUnderLoad(session: session, plan: plan.loadProbePlan, load: activity) { sample in
            await coordinator.record(sample: sample, for: sessionID, phase: .load)
        }
        async let loadOutcome = Self.runLoad(loadTransport, loadRequest, activity)
        let (samples, outcome) = await (loadSamples, loadOutcome)
        await finish(sessionID: sessionID, session: session, restSamples: restSamples, loadSamples: samples, loadOutcome: outcome)
    }

    private static func runLoad(
        _ transport: any LoadTransport,
        _ request: LoadRequest,
        _ activity: LoadActivitySignal
    ) async -> LoadTransferOutcome {
        defer { activity.markFinished() }
        return await transport.transfer(
            request,
            onFirstByte: { activity.markStarted() },
            onProgress: { activity.report(fraction: $0) }
        )
    }

    private func finish(
        sessionID: UUID,
        session: MeasurementSession,
        restSamples: [ProbeSample],
        loadSamples: [ProbeSample],
        loadOutcome: LoadTransferOutcome
    ) async {
        guard activeSession?.id == sessionID else { return }
        activeSession = nil
        activePhase = nil
        activeCellularConsent = false
        partialSamples = []
        completedRestSamples = []
        allReceivedSamples = []
        finalTrace = nil
        pathTask?.cancel()
        pathTask = nil
        executionTask = nil
        let evaluation: DeepCheckEvaluation
        switch session.resolvedContext.profileID {
        case .battleRoyaleCompetitive:
            evaluation = DeepCheckEvaluator.evaluateBattleRoyaleCompetitive(
                restSamples: restSamples,
                loadSamples: loadOutcome == .unavailable ? nil : loadSamples
            )
        case .mobileRealtime:
            evaluation = DeepCheckEvaluator.evaluateMobileRealtime(
                restSamples: restSamples,
                loadSamples: loadOutcome == .unavailable ? nil : loadSamples
            )
        case .casualRealtime:
            evaluation = DeepCheckEvaluator.evaluateCasualRealtime(
                restSamples: restSamples,
                loadSamples: loadOutcome == .unavailable ? nil : loadSamples
            )
        }
        let availability: DeepCheckLoadAvailability = loadOutcome == .unavailable ? .loadUnavailable : .measured
        if case let .completed(result) = evaluation,
           case let .completed(bytesTransferred) = loadOutcome,
           bytesTransferred > 0,
           result.metrics.load != nil,
           result.metrics.loadImpact != nil,
           restSamples.filter(\.isValidResponse).count >= 10,
           loadSamples.filter(\.isValidResponse).count >= 10 {
            finalTrace = FinalDeepCheckTrace(
                sessionID: session.id,
                restSamples: restSamples,
                loadSamples: Self.thinnedForDisplay(loadSamples)
            )
        }
        if case let .completed(result) = evaluation {
            // O histórico recebe somente o fato final: repouso e complemento agregado de carga.
            try? await historyRepository.save(.completedDeepCheck(resolvedContext: session.resolvedContext, result: result))
        } else if case let .inconclusive(_, diagnostics) = evaluation {
            try? await historyRepository.save(
                .completedInconclusive(
                    resolvedContext: session.resolvedContext,
                    diagnostics: diagnostics,
                    kind: .deep
                )
            )
        }
        state = .completed(session, evaluation, availability)
    }

    /// Só para gráfico: a fase de carga pode ter centenas de envios e espremeria o desenho.
    static func thinnedForDisplay(_ samples: [ProbeSample], maximum: Int = ProbeAcceptancePolicy.plannedProbeCount) -> [ProbeSample] {
        guard samples.count > maximum else { return samples }
        return (0..<maximum).map { samples[$0 * samples.count / maximum] }
    }

    private func record(sample: ProbeSample, for sessionID: UUID, phase: DeepCheckPhase) {
        guard activeSession?.id == sessionID, activePhase == phase else { return }
        allReceivedSamples.append(sample)
        if sample.isValidResponse {
            partialSamples.append(sample)
        }
        let assessment = SampleQualityEvaluator.assess(samples: allReceivedSamples)
        if case .shouldAbort = assessment.status {
            cancel(id: sessionID, reason: .poorSampleQuality)
        }
    }
}

public struct NoopWiFiAvailability: WiFiAvailability {
    public init() {}
    public func isWiFiAvailable() async -> Bool { false }
    public func isCellularAvailable() async -> Bool { false }
    public func currentInterface() async -> NetworkInterfaceType { .none }
}

public struct NoopLoadTransport: LoadTransport {
    public init() {}
    public func transfer(_: LoadRequest) async -> LoadTransferOutcome { .unavailable }
}
