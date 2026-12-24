import CFNetwork
import Foundation
import Network
import NolaggyApplication

public protocol VPNInterfaceDetecting: Sendable {
    func hasActiveVPNInterface() -> Bool
}

public struct DarwinVPNInterfaceDetector: VPNInterfaceDetecting {
    public init() {}

    /// Só conta túnel que aparece na configuração de rede do sistema (VPN conectada). Listar as
    /// interfaces não serve: o iOS mantém `utun`/`ipsec` próprios sem VPN nenhuma.
    public func hasActiveVPNInterface() -> Bool {
        let settings = CFNetworkCopySystemProxySettings()?.takeRetainedValue() as? [String: Any]
        let scoped = settings?["__SCOPED__"] as? [String: Any]
        return Self.containsTunnel(scoped.map { Array($0.keys) } ?? [])
    }

    static func containsTunnel(_ interfaceNames: [String]) -> Bool {
        interfaceNames.contains { name in
            ["utun", "tun", "tap", "ppp", "ipsec"].contains { name.lowercased().hasPrefix($0) }
        }
    }
}

public struct DiagnosticsNetworkSnapshotProvider: DiagnosticsNetworkInspecting {
    private let vpnDetector: any VPNInterfaceDetecting

    public init(vpnDetector: any VPNInterfaceDetecting = DarwinVPNInterfaceDetector()) {
        self.vpnDetector = vpnDetector
    }

    public func currentSnapshot() async -> DiagnosticsNetworkSnapshot {
        let monitor = NWPathMonitor()
        let queue = DispatchQueue(label: "com.lagcheck.diagnostics.network-inspector")

        let interface: DiagnosticsNetworkInterface = await withTaskCancellationHandler(operation: {
            await withCheckedContinuation { continuation in
                let gate = ContinuationGate()
                monitor.pathUpdateHandler = { path in
                    guard gate.tryFinish() else { return }
                    monitor.cancel()
                    continuation.resume(returning: Self.classify(path: path))
                }
                monitor.start(queue: queue)
            }
        }, onCancel: {
            monitor.cancel()
        })

        return DiagnosticsNetworkSnapshot(interface: interface, isVPNActive: vpnDetector.hasActiveVPNInterface())
    }

    static func classify(path: NWPath) -> DiagnosticsNetworkInterface {
        guard path.status == .satisfied else {
            return .offline
        }

        let hasWiFi = path.usesInterfaceType(.wifi)
        let hasCellular = path.usesInterfaceType(.cellular)
        let hasEthernet = path.usesInterfaceType(.wiredEthernet)

        if hasEthernet && !hasWiFi && !hasCellular {
            return .ethernet
        }
        if hasWiFi {
            return .wifi
        }
        if hasCellular {
            return .cellular
        }
        if path.usesInterfaceType(.other) {
            if path.availableInterfaces.contains(where: { $0.type == .wiredEthernet }) {
                return .ethernet
            }
            if path.availableInterfaces.contains(where: { $0.type == .wifi }) {
                return .wifi
            }
            if path.availableInterfaces.contains(where: { $0.type == .cellular }) {
                return .cellular
            }
            return .wifi
        }
        return .offline
    }

    private final class ContinuationGate: @unchecked Sendable {
        private let lock = NSLock()
        private var finished = false

        func tryFinish() -> Bool {
            lock.lock()
            defer { lock.unlock() }
            guard !finished else { return false }
            finished = true
            return true
        }
    }
}
