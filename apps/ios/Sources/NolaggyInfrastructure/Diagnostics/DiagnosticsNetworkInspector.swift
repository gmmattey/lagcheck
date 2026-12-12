import Foundation
import Network
import NolaggyApplication
#if canImport(Darwin)
import Darwin
#endif

public protocol VPNInterfaceDetecting: Sendable {
    func hasActiveVPNInterface() -> Bool
}

public struct DarwinVPNInterfaceDetector: VPNInterfaceDetecting {
    public init() {}

    public func hasActiveVPNInterface() -> Bool {
        #if canImport(Darwin)
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else {
            return false
        }
        defer { freeifaddrs(ifaddr) }

        for ptr in sequence(first: firstAddr, next: { $0.pointee.ifa_next }) {
            let flags = Int32(ptr.pointee.ifa_flags)
            let isUp = (flags & IFF_UP) == IFF_UP
            let isRunning = (flags & IFF_RUNNING) == IFF_RUNNING
            let isLoopback = (flags & IFF_LOOPBACK) == IFF_LOOPBACK
            guard isUp, isRunning, !isLoopback else { continue }

            let name = String(cString: ptr.pointee.ifa_name).lowercased()
            let isVPNName = name.hasPrefix("utun") || name.hasPrefix("ppp") || name.hasPrefix("ipsec")
            guard isVPNName, let addr = ptr.pointee.ifa_addr else { continue }

            let family = addr.pointee.sa_family
            if family == UInt8(AF_INET) {
                return true
            }
            if family == UInt8(AF_INET6) {
                let sin6 = addr.withMemoryRebound(to: sockaddr_in6.self, capacity: 1) { $0.pointee.sin6_addr }
                // Ignora endereços link-local (fe80::/10) criados pelo sistema sem túnel ativo
                let isLinkLocal = sin6.__u6_addr.__u6_addr8.0 == 0xFE && (sin6.__u6_addr.__u6_addr8.1 & 0xC0) == 0x80
                if !isLinkLocal {
                    return true
                }
            }
        }
        #endif
        return false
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

        let pathResult: (interface: DiagnosticsNetworkInterface, pathImpliesVPN: Bool) = await withTaskCancellationHandler(operation: {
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

        let vpnActive = pathResult.pathImpliesVPN || vpnDetector.hasActiveVPNInterface()
        return DiagnosticsNetworkSnapshot(interface: pathResult.interface, isVPNActive: vpnActive)
    }

    static func classify(path: NWPath) -> (interface: DiagnosticsNetworkInterface, pathImpliesVPN: Bool) {
        guard path.status == .satisfied else {
            return (.offline, false)
        }

        let hasWiFi = path.usesInterfaceType(.wifi)
        let hasCellular = path.usesInterfaceType(.cellular)
        let hasEthernet = path.usesInterfaceType(.wiredEthernet)

        if hasEthernet && !hasWiFi && !hasCellular {
            return (.ethernet, false)
        }
        if hasWiFi {
            let hasOtherTunnel = path.usesInterfaceType(.other)
            return (.wifi, hasOtherTunnel)
        }
        if hasCellular {
            let hasOtherTunnel = path.usesInterfaceType(.other)
            return (.cellular, hasOtherTunnel)
        }
        if path.usesInterfaceType(.other) {
            if path.availableInterfaces.contains(where: { $0.type == .wiredEthernet }) {
                return (.ethernet, false)
            }
            if path.availableInterfaces.contains(where: { $0.type == .wifi }) {
                return (.wifi, true)
            }
            if path.availableInterfaces.contains(where: { $0.type == .cellular }) {
                return (.cellular, true)
            }
            return (.wifi, true)
        }
        return (.offline, false)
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
