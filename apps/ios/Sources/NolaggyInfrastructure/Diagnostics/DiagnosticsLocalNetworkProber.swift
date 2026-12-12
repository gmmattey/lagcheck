import Foundation
import NolaggyApplication
import NolaggyDomain

public protocol LocalGatewayDetailedProbing: Sendable {
    func probeLocalGatewayDetailed(
        sampleCount: Int,
        timeoutPerSampleSeconds: TimeInterval,
        onSample: (@Sendable (Int, Int) async -> Void)?
    ) async -> LocalGatewayDetailedProbeResult
}

extension BSDWiFiLocalGatewayProber: LocalGatewayDetailedProbing {}

public struct DiagnosticsLocalNetworkProber: DiagnosticsLocalNetworkProbing {
    public static let defaultSampleCount = 5

    private let networkInspector: any DiagnosticsNetworkInspecting
    private let gatewayProber: any LocalGatewayDetailedProbing
    private let timeoutPerSampleSeconds: TimeInterval

    public init(
        networkInspector: any DiagnosticsNetworkInspecting = DiagnosticsNetworkSnapshotProvider(),
        gatewayProber: any LocalGatewayDetailedProbing = BSDWiFiLocalGatewayProber(),
        timeoutPerSampleSeconds: TimeInterval = 0.5
    ) {
        self.networkInspector = networkInspector
        self.gatewayProber = gatewayProber
        self.timeoutPerSampleSeconds = timeoutPerSampleSeconds
    }

    public func probe(
        onProgress: @escaping @Sendable (_ completed: Int, _ total: Int) async -> Void
    ) async -> DiagnosticsLocalNetworkOutcome {
        let snapshot = await networkInspector.currentSnapshot()
        guard !Task.isCancelled else {
            return unobservableOutcome(snapshot: snapshot)
        }

        // Aceita apenas Wi-Fi ou Dados móveis (nunca Ethernet; sem conexão também não mede)
        guard snapshot.isSupportedForLocalDiagnostics else {
            return unobservableOutcome(snapshot: snapshot)
        }

        // Em dados móveis não há gateway LAN observável
        guard snapshot.interface == .wifi else {
            return unobservableOutcome(snapshot: snapshot)
        }

        let detailed = await gatewayProber.probeLocalGatewayDetailed(
            sampleCount: Self.defaultSampleCount,
            timeoutPerSampleSeconds: timeoutPerSampleSeconds,
            onSample: onProgress
        )

        guard !Task.isCancelled else {
            return unobservableOutcome(snapshot: snapshot, gatewayIPv4: detailed.gatewayIPv4)
        }

        if detailed.localNetworkPermissionDenied {
            let emptyReading = DiagnosticsReadingBridge.evaluate(protocol: .udpDnsLocal, samples: [])
            return DiagnosticsLocalNetworkOutcome(
                networkSnapshot: snapshot,
                gatewayIPv4: detailed.gatewayIPv4,
                localNetworkPermissionDenied: true,
                reading: emptyReading
            )
        }

        let reading = DiagnosticsReadingBridge.evaluate(protocol: .udpDnsLocal, samples: detailed.samples)
        return DiagnosticsLocalNetworkOutcome(
            networkSnapshot: snapshot,
            gatewayIPv4: detailed.gatewayIPv4,
            localNetworkPermissionDenied: false,
            reading: reading
        )
    }

    private func unobservableOutcome(
        snapshot: DiagnosticsNetworkSnapshot,
        gatewayIPv4: String? = nil
    ) -> DiagnosticsLocalNetworkOutcome {
        let reading = DiagnosticsReadingBridge.evaluate(protocol: .udpDnsLocal, samples: [])
        return DiagnosticsLocalNetworkOutcome(
            networkSnapshot: snapshot,
            gatewayIPv4: gatewayIPv4,
            localNetworkPermissionDenied: false,
            reading: reading
        )
    }
}
