import Foundation

/// Snapshot serializável e autocontido da telemetria de rota para consumo em Widgets (iOS 17+).
/// Gravado via App Group ("group.com.lagcheck.app") pela aplicação principal.
/// Decisão 75 (Fase 2 / Item 6): "Zero Mock" / "Nunca uma Nota Inventada".
public struct WidgetTelemetrySnapshot: Codable, Equatable, Sendable {
    public let gameID: String
    public let gameName: String
    public let regionLabel: String
    public let verdict: GameReadinessVerdict
    public let rttMedianMs: Double
    public let jitterMs: Double?
    public let packetLossPercentage: Double
    public let bufferbloatGrade: String?
    /// Contexto originalmente medido. Campos opcionais preservam snapshots de versões anteriores.
    public let platformRawValue: String?
    public let declaredExternalLinkRawValue: String?
    public let capturedAt: Date

    public init(
        gameID: String,
        gameName: String,
        regionLabel: String,
        verdict: GameReadinessVerdict,
        rttMedianMs: Double,
        jitterMs: Double?,
        packetLossPercentage: Double,
        bufferbloatGrade: String? = nil,
        platform: Platform? = nil,
        declaredExternalLink: ExternalEquipmentLink? = nil,
        capturedAt: Date = Date()
    ) {
        self.gameID = gameID
        self.gameName = gameName
        self.regionLabel = regionLabel
        self.verdict = verdict
        self.rttMedianMs = rttMedianMs
        self.jitterMs = jitterMs
        self.packetLossPercentage = packetLossPercentage
        self.bufferbloatGrade = bufferbloatGrade
        self.platformRawValue = platform?.rawValue
        self.declaredExternalLinkRawValue = declaredExternalLink?.rawValue
        self.capturedAt = capturedAt
    }

    public var platform: Platform? { platformRawValue.flatMap(Platform.init(rawValue:)) }
    public var declaredExternalLink: ExternalEquipmentLink? {
        declaredExternalLinkRawValue.flatMap(ExternalEquipmentLink.init(rawValue:))
    }

    /// Tempo de vida competitivo do snapshot no widget (4 horas).
    public static let ttlSeconds: TimeInterval = 14_400

    /// Avalia se a medição ainda é fresca para fins competitivos (TTL = 4 horas).
    public func isFresh(referenceDate: Date = Date()) -> Bool {
        let elapsed = referenceDate.timeIntervalSince(capturedAt)
        return (0..<Self.ttlSeconds).contains(elapsed)
    }

    /// Instante exato em que o snapshot expira.
    public var expiresAt: Date {
        capturedAt.addingTimeInterval(Self.ttlSeconds)
    }
}

/// Modelo puro da entrada de timeline do widget, testável em `NolaggyDomainTests`
/// sem dependência de WidgetKit/SwiftUI.
public struct WidgetTimelineEntryModel: Equatable, Sendable {
    public let date: Date
    public let snapshot: WidgetTelemetrySnapshot?
    public let artworkData: Data?
    public let isExplicitlyExpired: Bool

    public init(
        date: Date,
        snapshot: WidgetTelemetrySnapshot?,
        artworkData: Data?,
        isExplicitlyExpired: Bool = false
    ) {
        self.date = date
        self.snapshot = snapshot
        self.artworkData = artworkData
        self.isExplicitlyExpired = isExplicitlyExpired
    }

    public var isValidAndFresh: Bool {
        guard !isExplicitlyExpired,
              let snapshot,
              snapshot.verdict != .inconclusive,
              snapshot.rttMedianMs.isFinite,
              snapshot.rttMedianMs > 0 else { return false }
        return snapshot.isFresh(referenceDate: date)
    }

    /// Clamp defensivo caso o relógio do aparelho recue após a captura.
    public var clampedCapturedAt: Date? {
        guard let snapshot else { return nil }
        return min(snapshot.capturedAt, date)
    }

    public var isExpired: Bool {
        guard let snapshot else { return false }
        return isExplicitlyExpired || !snapshot.isFresh(referenceDate: date)
    }

    public var destinationURL: URL? {
        guard isValidAndFresh, let snapshot else {
            return URL(string: "lagcheck://quicktest?source=widget")
        }
        var components = URLComponents()
        components.scheme = "lagcheck"
        components.host = "check"
        var items = [
            URLQueryItem(name: "game", value: snapshot.gameID)
        ]
        if let platform = snapshot.platform {
            items.append(URLQueryItem(name: "platform", value: platform.rawValue))
        }
        if let externalLink = snapshot.declaredExternalLink {
            items.append(URLQueryItem(name: "external_link", value: externalLink.rawValue))
        }
        items.append(URLQueryItem(name: "source", value: "widget"))
        components.queryItems = items
        return components.url
    }

    /// Gera as 2 entradas determinísticas da timeline: leitura atual (`now`) + expiração exata (`capturedAt + 4h`).
    /// Se `capturedAt > now`, trata como fora da janela fresca (`isExplicitlyExpired`), nunca exibindo leitura futura.
    public static func timelineEntries(
        snapshot: WidgetTelemetrySnapshot?,
        artworkData: Data?,
        now: Date = Date()
    ) -> [WidgetTimelineEntryModel] {
        guard let snapshot,
              snapshot.verdict != .inconclusive,
              snapshot.rttMedianMs.isFinite,
              snapshot.rttMedianMs > 0 else {
            return [WidgetTimelineEntryModel(date: now, snapshot: nil, artworkData: nil)]
        }
        guard snapshot.isFresh(referenceDate: now) else {
            return [WidgetTimelineEntryModel(
                date: now,
                snapshot: snapshot,
                artworkData: nil,
                isExplicitlyExpired: true
            )]
        }
        return [
            WidgetTimelineEntryModel(date: now, snapshot: snapshot, artworkData: artworkData),
            WidgetTimelineEntryModel(
                date: snapshot.expiresAt,
                snapshot: snapshot,
                artworkData: nil,
                isExplicitlyExpired: true
            )
        ]
    }
}

/// Formatação pura para apresentação do widget (sem dependência de UI).
public enum WidgetPresentationFormatter {
    public static func estimatedPlatformShortLabel(for platform: Platform?, languageCode: String) -> String? {
        guard let platform, platform != .iphone else { return nil }
        let estSuffix = languageCode == "en" ? "est." : "est."
        switch platform {
        case .iphone: return nil
        case .playstation: return "PS (\(estSuffix))"
        case .xbox: return "Xbox (\(estSuffix))"
        case .pc: return "PC (\(estSuffix))"
        case .nintendo: return "Switch (\(estSuffix))"
        }
    }

    public static func estimatedPlatformLongLabel(for platform: Platform?, languageCode: String) -> String {
        guard let platform else { return "iPhone" }
        let estSuffix = "est."
        switch platform {
        case .iphone: return "iPhone"
        case .playstation: return "PlayStation (\(estSuffix))"
        case .xbox: return "Xbox (\(estSuffix))"
        case .pc: return "PC (\(estSuffix))"
        case .nintendo: return "Switch (\(estSuffix))"
        }
    }

    public static func displayGameTitle(gameID: String, gameName: String, languageCode: String) -> String {
        if gameID == GameContext.genericGamingID {
            switch languageCode {
            case "pt": return "TESTE GERAL"
            case "es": return "TEST GENERAL"
            default: return "GENERAL TEST"
            }
        }
        return gameName
    }

    public static func formattedJitter(_ jitterMs: Double?) -> String {
        guard let jitterMs, jitterMs.isFinite, jitterMs >= 0 else { return "—" }
        return "\(Int(jitterMs.rounded()))ms"
    }

    public static func formattedPacketLoss(_ packetLossPercentage: Double) -> String {
        guard packetLossPercentage.isFinite, packetLossPercentage >= 0 else { return "—" }
        if packetLossPercentage <= 0.05 { return "0%" }
        if packetLossPercentage < 10 {
            let rounded = (packetLossPercentage * 10).rounded() / 10
            if rounded.truncatingRemainder(dividingBy: 1) == 0 {
                return "\(Int(rounded))%"
            }
            return String(format: "%.1f%%", rounded)
        }
        return "\(Int(packetLossPercentage.rounded()))%"
    }

    public static func formattedClockTime(_ date: Date, locale: Locale, timeZone: TimeZone = .current) -> String {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.timeZone = timeZone
        formatter.dateStyle = .none
        formatter.timeStyle = .short
        return formatter.string(from: date)
    }
}
