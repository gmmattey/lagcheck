import Foundation
import NolaggyApplication
import NolaggyDomain

public struct DiagnosticsInternetProber: DiagnosticsInternetProbing {
    public static let probeCount = 20
    public static let earlyExitConsecutiveTimeoutLimit = 8

    private let transport: any MeasurementTransport
    private let preReadCollector: any RegionalPreReadCollecting
    private let sendWindowSeconds: TimeInterval
    private let closureSeconds: TimeInterval

    public init(
        transport: any MeasurementTransport = NWConnectionMeasurementTransport(),
        preReadCollector: any RegionalPreReadCollecting = NWRegionalPreReadCollector(),
        // 20 sondas a cada 450 ms, como no Android: acima de ~3/s a referência descarta e vira perda falsa.
        sendWindowSeconds: TimeInterval = 9.0,
        closureSeconds: TimeInterval = 6.0
    ) {
        self.transport = transport
        self.preReadCollector = preReadCollector
        self.sendWindowSeconds = sendWindowSeconds
        self.closureSeconds = closureSeconds
    }

    public func probe(
        preset: DiagnosticsInternetPreset,
        onProgress: @escaping @Sendable (DiagnosticsInternetStage) async -> Void
    ) async -> DiagnosticsInternetOutcome {
        let targetRegionID = await resolveRegionID(for: preset, onProgress: onProgress)
        let region = GlobalProbeRegistry.definition(for: targetRegionID)
            ?? GlobalProbeRegistry.definition(for: "sa-east-1")!

        guard !Task.isCancelled else {
            return DiagnosticsInternetOutcome(
                preset: preset,
                resolvedRegionID: region.id,
                reading: DiagnosticsReadingBridge.evaluate(protocol: .udpGameLift, samples: [])
            )
        }

        await onProgress(.probing(regionID: region.id, completed: 0, total: Self.probeCount))

        let destination = region.probeDestination
        let resolvedContext = ResolvedMeasurementContext(
            context: GameContext.genericGaming(market: "BR", platform: .iphone),
            catalogVersion: "diagnostics-internet",
            profileID: .battleRoyaleCompetitive,
            regionID: region.id,
            destination: destination,
            strategy: .genericRegion,
            confidence: .medium
        )
        let session = MeasurementSession(resolvedContext: resolvedContext)
        let plan = QuickCheckPlan(
            endpoint: MeasurementEndpoint(
                host: region.host,
                port: region.port,
                protocolKind: .gameLiftPing
            ),
            probeCount: Self.probeCount,
            sendWindowSeconds: sendWindowSeconds,
            closureSeconds: closureSeconds
        )

        let tracker = EarlyExitTracker(limit: Self.earlyExitConsecutiveTimeoutLimit)
        let taskBox = CancellationTaskBox()
        let transport = self.transport

        let samples: [ProbeSample] = await withTaskCancellationHandler(operation: {
            let collectionTask = Task {
                await transport.collect(session: session, plan: plan) { sample in
                    let count = tracker.record(sample)
                    await onProgress(.probing(regionID: region.id, completed: min(count, Self.probeCount), total: Self.probeCount))
                }
            }
            taskBox.setTask(collectionTask)

            // Observa early-exit sem bloquear a coleta normal
            let watchdog = Task {
                while !collectionTask.isCancelled && !Task.isCancelled {
                    if tracker.shouldEarlyExit() {
                        collectionTask.cancel()
                        break
                    }
                    try? await Task.sleep(for: .milliseconds(100))
                }
            }

            let raw = await collectionTask.value
            watchdog.cancel()

            if Task.isCancelled {
                return []
            }

            if raw.isEmpty && tracker.shouldEarlyExit() {
                return tracker.paddedSamples(totalCount: Self.probeCount)
            }
            return raw
        }, onCancel: {
            tracker.markParentCancelled()
            taskBox.cancel()
        })

        guard !Task.isCancelled else {
            return DiagnosticsInternetOutcome(
                preset: preset,
                resolvedRegionID: region.id,
                reading: DiagnosticsReadingBridge.evaluate(protocol: .udpGameLift, samples: [])
            )
        }

        let reading = DiagnosticsReadingBridge.evaluate(protocol: .udpGameLift, samples: samples)
        return DiagnosticsInternetOutcome(
            preset: preset,
            resolvedRegionID: region.id,
            reading: reading
        )
    }

    private func resolveRegionID(
        for preset: DiagnosticsInternetPreset,
        onProgress: @escaping @Sendable (DiagnosticsInternetStage) async -> Void
    ) async -> String {
        if let explicit = preset.explicitRegionID {
            return explicit
        }

        await onProgress(.selectingNearest)
        let candidates: [RegionalSelectionCandidate] = DiagnosticsInternetPreset.candidateRegionIDs.enumerated().compactMap { index, regionID in
            guard let def = GlobalProbeRegistry.definition(for: regionID) else { return nil }
            let ctx = ResolvedMeasurementContext(
                context: GameContext.genericGaming(market: "BR", platform: .iphone),
                catalogVersion: "diagnostics-internet",
                profileID: .battleRoyaleCompetitive,
                regionID: def.id,
                destination: def.probeDestination,
                strategy: .genericRegion,
                confidence: .medium
            )
            return try? RegionalSelectionCandidate(resolvedContext: ctx, priority: index)
        }

        guard let snapshot = try? RegionalSelectionSnapshot(
            catalogVersion: "diagnostics-internet",
            context: GameContext.genericGaming(market: "BR", platform: .iphone),
            candidates: candidates
        ) else {
            return "sa-east-1"
        }

        let coordinator = RegionalPreReadCoordinator(collector: preReadCollector)
        if let decision = try? await coordinator.select(snapshot: snapshot),
           case let .selected(result) = decision {
            return result.selected.regionID
        }
        return "sa-east-1"
    }

    private final class EarlyExitTracker: @unchecked Sendable {
        private let lock = NSLock()
        private let limit: Int
        private var recordedBySequence: [Int: ProbeSample] = [:]
        private var consecutiveFailures = 0
        private var hasAnyValid = false
        private var parentCancelled = false

        init(limit: Int) {
            self.limit = limit
        }

        func record(_ sample: ProbeSample) -> Int {
            lock.lock()
            defer { lock.unlock() }
            if sample.sequence >= 0 {
                recordedBySequence[sample.sequence] = sample
            }
            if sample.isValidResponse {
                hasAnyValid = true
                consecutiveFailures = 0
            } else if sample.outcome == .timeout || sample.outcome == .transportError {
                consecutiveFailures += 1
            }
            return recordedBySequence.count
        }

        func shouldEarlyExit() -> Bool {
            lock.lock()
            defer { lock.unlock() }
            return !parentCancelled && !hasAnyValid && consecutiveFailures >= limit
        }

        func markParentCancelled() {
            lock.lock()
            parentCancelled = true
            lock.unlock()
        }

        func paddedSamples(totalCount: Int) -> [ProbeSample] {
            lock.lock()
            defer { lock.unlock() }
            return (0..<totalCount).map { seq in
                recordedBySequence[seq] ?? ProbeSample(sequence: seq, outcome: .timeout)
            }
        }
    }

    private final class CancellationTaskBox: @unchecked Sendable {
        private let lock = NSLock()
        private var task: Task<[ProbeSample], Never>?
        private var cancelled = false

        func setTask(_ task: Task<[ProbeSample], Never>) {
            lock.lock()
            let shouldCancel = cancelled
            self.task = task
            lock.unlock()
            if shouldCancel { task.cancel() }
        }

        func cancel() {
            lock.lock()
            cancelled = true
            let current = task
            lock.unlock()
            current?.cancel()
        }
    }
}
