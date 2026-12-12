import Foundation
import NolaggyDomain

public enum DiagnosticsTargetKind: String, Codable, CaseIterable, Hashable, Sendable {
    case customServer = "custom_server"
    case myNetwork = "my_network"
    case internet = "internet"
}

public enum DiagnosticsNetworkInterface: String, Codable, CaseIterable, Hashable, Sendable {
    case wifi
    case cellular
    case ethernet
    case offline
}

public struct DiagnosticsNetworkSnapshot: Equatable, Sendable {
    public let interface: DiagnosticsNetworkInterface
    public let isVPNActive: Bool

    public init(interface: DiagnosticsNetworkInterface, isVPNActive: Bool = false) {
        self.interface = interface
        self.isVPNActive = isVPNActive
    }

    public var isSupportedForLocalDiagnostics: Bool {
        interface == .wifi || interface == .cellular
    }

    public var analyticsNetworkType: String {
        if isVPNActive {
            return "\(interface.rawValue)_vpn"
        }
        return interface.rawValue
    }
}

public protocol DiagnosticsNetworkInspecting: Sendable {
    func currentSnapshot() async -> DiagnosticsNetworkSnapshot
}

public enum DiagnosticsCustomServerStage: Equatable, Sendable {
    case resolvingDNS
    case probingUDP(completed: Int, total: Int)
    case fallingBackToTCP
    case probingTCP(completed: Int, total: Int)
}

public enum DiagnosticsCustomServerProgress: Equatable, Sendable {
    case resolvedIPs([String], selectedIP: String)
    case stage(DiagnosticsCustomServerStage)
}

public struct DiagnosticsCustomServerOutcome: Equatable, Sendable {
    public let target: DiagnosticsTarget
    public let resolvedIPs: [String]
    public let usedIP: String?
    public let reading: DiagnosticsReadingResult
    public let dnsResolutionFailed: Bool

    public init(
        target: DiagnosticsTarget,
        resolvedIPs: [String],
        usedIP: String?,
        reading: DiagnosticsReadingResult,
        dnsResolutionFailed: Bool = false
    ) {
        self.target = target
        self.resolvedIPs = resolvedIPs
        self.usedIP = usedIP
        self.reading = reading
        self.dnsResolutionFailed = dnsResolutionFailed
    }
}

public protocol DiagnosticsCustomServerProbing: Sendable {
    func probe(
        target: DiagnosticsTarget,
        onProgress: @escaping @Sendable (DiagnosticsCustomServerProgress) async -> Void
    ) async -> DiagnosticsCustomServerOutcome
}

public struct DiagnosticsLocalNetworkOutcome: Equatable, Sendable {
    public let networkSnapshot: DiagnosticsNetworkSnapshot
    public let gatewayIPv4: String?
    public let localNetworkPermissionDenied: Bool
    public let reading: DiagnosticsReadingResult

    public init(
        networkSnapshot: DiagnosticsNetworkSnapshot,
        gatewayIPv4: String?,
        localNetworkPermissionDenied: Bool,
        reading: DiagnosticsReadingResult
    ) {
        self.networkSnapshot = networkSnapshot
        self.gatewayIPv4 = gatewayIPv4
        self.localNetworkPermissionDenied = localNetworkPermissionDenied
        self.reading = reading
    }
}

public protocol DiagnosticsLocalNetworkProbing: Sendable {
    func probe(
        onProgress: @escaping @Sendable (_ completed: Int, _ total: Int) async -> Void
    ) async -> DiagnosticsLocalNetworkOutcome
}

public enum DiagnosticsInternetPreset: String, CaseIterable, Hashable, Identifiable, Sendable {
    case nearest = "nearest"
    case saoPaulo = "sa-east-1"
    case virginia = "us-east-1"
    case frankfurt = "eu-central-1"
    case tokyo = "ap-northeast-1"

    public var id: String { rawValue }

    public var explicitRegionID: String? {
        self == .nearest ? nil : rawValue
    }

    public static let candidateRegionIDs: [String] = [
        "sa-east-1",
        "us-east-1",
        "eu-central-1",
        "ap-northeast-1"
    ]
}

public enum DiagnosticsInternetStage: Equatable, Sendable {
    case selectingNearest
    case probing(regionID: String, completed: Int, total: Int)
}

public struct DiagnosticsInternetOutcome: Equatable, Sendable {
    public let preset: DiagnosticsInternetPreset
    public let resolvedRegionID: String
    public let reading: DiagnosticsReadingResult

    public init(
        preset: DiagnosticsInternetPreset,
        resolvedRegionID: String,
        reading: DiagnosticsReadingResult
    ) {
        self.preset = preset
        self.resolvedRegionID = resolvedRegionID
        self.reading = reading
    }
}

public protocol DiagnosticsInternetProbing: Sendable {
    func probe(
        preset: DiagnosticsInternetPreset,
        onProgress: @escaping @Sendable (DiagnosticsInternetStage) async -> Void
    ) async -> DiagnosticsInternetOutcome
}
