import Foundation
import NolaggyDomain

/// Repositório e gerenciador do snapshot de telemetria compartilhado entre o App e Widgets.
/// Utiliza App Group "group.com.lagcheck.app" com fallback gracioso para UserDefaults.standard.
/// Decisão 75 (Fase 2 / Item 6): "Zero Mock / Nunca uma Nota Inventada".
public final class SharedAppGroupStore: @unchecked Sendable {
    public static let shared = SharedAppGroupStore()

    public static let appGroupIdentifier = "group.com.lagcheck.app"
    public static let snapshotKey = "lagcheck.shared.telemetry.snapshot"
    public static let artworkKey = "lagcheck.shared.telemetry.artwork"
    public static let artworkFilename = "widget-artwork.jpg"
    public static let maximumArtworkBytes = 200_000
    private static let legacyMaximumArtworkBytes = 1_000_000

    private let userDefaults: UserDefaults
    private let containerURL: URL?

    public init(
        suiteName: String? = SharedAppGroupStore.appGroupIdentifier,
        containerURL: URL? = nil
    ) {
        if let suite = suiteName, let defaults = UserDefaults(suiteName: suite) {
            self.userDefaults = defaults
        } else {
            self.userDefaults = .standard
        }
        if let containerURL {
            self.containerURL = containerURL
        } else if suiteName == Self.appGroupIdentifier {
            self.containerURL = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: Self.appGroupIdentifier)
        } else {
            self.containerURL = nil
        }
    }

    private var artworkFileURL: URL? {
        containerURL?.appendingPathComponent(Self.artworkFilename)
    }

    /// Salva o snapshot imutável da última medição real.
    public func saveLatestSnapshot(_ snapshot: WidgetTelemetrySnapshot) {
        let encoder = JSONEncoder()
        if let data = try? encoder.encode(snapshot) {
            userDefaults.set(data, forKey: SharedAppGroupStore.snapshotKey)
        }
    }

    /// Carrega o snapshot mais recente salvo no App Group.
    /// Retorna nil caso não exista ou esteja corrompido.
    public func loadLatestSnapshot() -> WidgetTelemetrySnapshot? {
        guard let data = userDefaults.data(forKey: SharedAppGroupStore.snapshotKey) else {
            return nil
        }
        let decoder = JSONDecoder()
        return try? decoder.decode(WidgetTelemetrySnapshot.self, from: data)
    }

    /// A miniatura é um derivado local da arte já aprovada pelo cliente iOS.
    /// O widget nunca baixa arte nem consulta o catálogo por conta própria.
    @discardableResult
    public func saveLatestArtwork(_ data: Data?) -> Bool {
        // Remove eventual blob legado no UserDefaults ao atualizar a miniatura.
        userDefaults.removeObject(forKey: Self.artworkKey)
        guard let data, !data.isEmpty, data.count <= Self.maximumArtworkBytes else {
            if let fileURL = artworkFileURL {
                try? FileManager.default.removeItem(at: fileURL)
            }
            return false
        }
        if let fileURL = artworkFileURL {
            do {
                try FileManager.default.createDirectory(at: fileURL.deletingLastPathComponent(), withIntermediateDirectories: true)
                try data.write(to: fileURL, options: .atomic)
                return true
            } catch {
                return false
            }
        }
        userDefaults.set(data, forKey: Self.artworkKey)
        return true
    }

    public func loadLatestArtwork() -> Data? {
        if let fileURL = artworkFileURL,
           let data = try? Data(contentsOf: fileURL),
           !data.isEmpty, data.count <= Self.maximumArtworkBytes {
            return data
        }
        guard let legacyData = userDefaults.data(forKey: Self.artworkKey),
              !legacyData.isEmpty, legacyData.count <= Self.legacyMaximumArtworkBytes else { return nil }
        return legacyData
    }

    /// Limpa o snapshot compartilhado (usado em testes ou reset de diagnóstico).
    public func clearSnapshot() {
        userDefaults.removeObject(forKey: SharedAppGroupStore.snapshotKey)
        userDefaults.removeObject(forKey: SharedAppGroupStore.artworkKey)
        if let fileURL = artworkFileURL {
            try? FileManager.default.removeItem(at: fileURL)
        }
    }
}
