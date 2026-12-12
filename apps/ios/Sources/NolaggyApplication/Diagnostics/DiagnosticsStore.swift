import Foundation
import NolaggyDomain

public struct SavedDiagnosticsTarget: Codable, Equatable, Hashable, Identifiable, Sendable {
    public var id: String { targetKey }
    public let targetKey: String
    public let label: String
    public let host: String
    public let port: Int
    public let hostKind: DiagnosticsHostKind
    public let lastProtocol: DiagnosticsProtocol?
    public let savedAt: Date

    public init(
        targetKey: String,
        label: String,
        host: String,
        port: Int,
        hostKind: DiagnosticsHostKind,
        lastProtocol: DiagnosticsProtocol? = nil,
        savedAt: Date = Date()
    ) {
        self.targetKey = targetKey
        self.label = label
        self.host = host
        self.port = port
        self.hostKind = hostKind
        self.lastProtocol = lastProtocol
        self.savedAt = savedAt
    }

    public static func makeTargetKey(host: String, port: Int) -> String {
        "server:\(host.lowercased()):\(port)"
    }
}

public struct DiagnosticsHistoryEntry: Codable, Equatable, Identifiable, Sendable {
    public let id: UUID
    public let targetKey: String
    public let targetKind: DiagnosticsTargetKind
    public let targetLabel: String
    public let measuredAt: Date
    public let networkType: String
    public let isVPNActive: Bool
    public let resolvedIPs: [String]
    public let usedIP: String?
    public let reading: DiagnosticsReadingResult

    public init(
        id: UUID = UUID(),
        targetKey: String,
        targetKind: DiagnosticsTargetKind,
        targetLabel: String,
        measuredAt: Date = Date(),
        networkType: String,
        isVPNActive: Bool = false,
        resolvedIPs: [String] = [],
        usedIP: String? = nil,
        reading: DiagnosticsReadingResult
    ) {
        self.id = id
        self.targetKey = targetKey
        self.targetKind = targetKind
        self.targetLabel = targetLabel
        self.measuredAt = measuredAt
        self.networkType = networkType
        self.isVPNActive = isVPNActive
        self.resolvedIPs = resolvedIPs
        self.usedIP = usedIP
        self.reading = reading
    }
}

/// Persistência local dedicada e isolada para alvos salvos e histórico do Diagnostics (DX-04).
/// Separada de `FavoriteGamesStore` e de `SwiftDataMeasurementHistoryRepository`.
@MainActor
public final class DiagnosticsStore: ObservableObject {
    public static let shared = DiagnosticsStore()

    public static let retentionDays: Int = 90
    public static let maxEntriesPerTarget: Int = 100

    private struct Snapshot: Codable {
        var savedTargets: [SavedDiagnosticsTarget]
        var history: [DiagnosticsHistoryEntry]
    }

    @Published public private(set) var savedTargets: [SavedDiagnosticsTarget] = []
    @Published public private(set) var history: [DiagnosticsHistoryEntry] = []

    private let storageURL: URL
    private let fileManager: FileManager

    public init(storageURL: URL? = nil, fileManager: FileManager = .default) {
        self.fileManager = fileManager
        if let storageURL {
            self.storageURL = storageURL
        } else {
            let appSupport = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
                ?? fileManager.temporaryDirectory
            self.storageURL = appSupport
                .appendingPathComponent("LagcheckDiagnostics", isDirectory: true)
                .appendingPathComponent("diagnostics-store-v1.json", isDirectory: false)
        }
        load()
    }

    public func saveTarget(_ target: SavedDiagnosticsTarget) {
        var updated = savedTargets.filter { $0.targetKey != target.targetKey }
        updated.insert(target, at: 0)
        savedTargets = updated
        persist()
    }

    public func removeTarget(targetKey: String) {
        savedTargets.removeAll { $0.targetKey == targetKey }
        persist()
    }

    public func isSaved(targetKey: String) -> Bool {
        savedTargets.contains { $0.targetKey == targetKey }
    }

    public func recordEntry(_ entry: DiagnosticsHistoryEntry, now: Date = Date()) {
        var combined = [entry] + history
        combined = applyRetention(to: combined, now: now)
        history = combined
        persist()
    }

    public func history(for targetKey: String) -> [DiagnosticsHistoryEntry] {
        history.filter { $0.targetKey == targetKey }
    }

    public func clearHistory() {
        history = []
        persist()
    }

    public func clearHistory(for targetKey: String) {
        history.removeAll { $0.targetKey == targetKey }
        persist()
    }

    private func applyRetention(to entries: [DiagnosticsHistoryEntry], now: Date) -> [DiagnosticsHistoryEntry] {
        let cutoff = now.addingTimeInterval(-TimeInterval(Self.retentionDays) * 86_400)
        let sorted = entries
            .filter { $0.measuredAt >= cutoff }
            .sorted { $0.measuredAt > $1.measuredAt }

        var countsByTarget: [String: Int] = [:]
        var retained: [DiagnosticsHistoryEntry] = []
        retained.reserveCapacity(sorted.count)

        for entry in sorted {
            let count = countsByTarget[entry.targetKey, default: 0]
            guard count < Self.maxEntriesPerTarget else { continue }
            countsByTarget[entry.targetKey] = count + 1
            retained.append(entry)
        }
        return retained
    }

    private func load() {
        guard fileManager.fileExists(atPath: storageURL.path),
              let data = try? Data(contentsOf: storageURL) else {
            return
        }
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        guard let decoded = try? decoder.decode(Snapshot.self, from: data) else {
            return
        }
        savedTargets = decoded.savedTargets
        history = applyRetention(to: decoded.history, now: Date())
    }

    private func persist() {
        let directory = storageURL.deletingLastPathComponent()
        try? fileManager.createDirectory(at: directory, withIntermediateDirectories: true)
        let snapshot = Snapshot(savedTargets: savedTargets, history: history)
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        encoder.dateEncodingStrategy = .iso8601
        guard let data = try? encoder.encode(snapshot) else { return }
        try? data.write(to: storageURL, options: [.atomic])
    }
}
