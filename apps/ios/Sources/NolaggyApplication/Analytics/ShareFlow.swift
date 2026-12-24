import Foundation

/// Origem da entrada de um teste (`entry_origin`).
public enum EntryOrigin: String, Sendable {
    case home, game, history, retest, widget, reminder, duel
}

/// Como a região medida foi definida (`region_selection`). `source` é o devolvido pela regra da Decisão 177.
public enum RegionSelectionOrigin {
    public static func classify(
        source: String, testChoice: String?, settingsRegion: String?, remembered: String?,
        available: [String], suggested: [String]
    ) -> String {
        // Escolha salva que não pôde ser usada: a regra caiu na seguinte.
        func unusable(_ choice: String?) -> Bool {
            guard let choice, choice != "automatic" else { return false }
            return choice == "suggested" ? !suggested.contains(where: available.contains) : !available.contains(choice)
        }
        let chosen: String?
        let skipped: [String?]
        switch source {
        case "test": (chosen, skipped) = (testChoice, [])
        case "settings": (chosen, skipped) = (settingsRegion, [testChoice])
        case "remembered": (chosen, skipped) = (remembered, [testChoice, settingsRegion])
        case "confirmed": (chosen, skipped) = (nil, [testChoice, settingsRegion])
        default: (chosen, skipped) = (nil, [testChoice, settingsRegion, remembered])
        }
        if skipped.contains(where: unusable) { return "fallback" }
        // "suggested" é aceitar a estimativa do app, não fixar uma região.
        guard let chosen, chosen != "suggested" else { return "auto" }
        return "manual"
    }
}

public enum ShareOrigin: String, Sendable {
    case resultNetwork = "result_network"
    case resultPDF = "result_pdf"
    case cardPreview = "card_preview"
    case duelVersus = "duel_versus"
    case duelInvite = "duel_invite"
    case diagnosticsPDF = "diagnostics_pdf"
}

public enum ShareChannelGroup: String, Sendable {
    case message, social, copy, save, other, unknown

    public static func of(channel: String?) -> ShareChannelGroup {
        switch channel {
        case nil: .unknown
        case "whatsapp", "telegram", "discord": .message
        case "x", "tiktok", "instagram": .social
        default: .other
        }
    }

    /// Converte o tipo de atividade do menu do sistema no grupo. O identificador bruto nunca é enviado.
    public static func of(activityType: String?) -> ShareChannelGroup {
        guard let value = activityType?.lowercased() else { return .unknown }
        func has(_ parts: [String]) -> Bool { parts.contains(where: value.contains) }
        if has(["copytopasteboard"]) { return .copy }
        if has(["savetocameraroll", "savetofiles"]) { return .save }
        if has(["whatsapp", "telegraph", "telegram", "discord", "message", "mail"]) { return .message }
        if has(["tiktok", "musically", "instagram", "burbn", "twitter", "tweetie", "facebook"]) { return .social }
        return .other
    }
}

/// Desfecho do compartilhamento. Sem informação do sistema, `notObserved`.
public enum ShareStatus: String, Sendable {
    case completed, cancelled, failed
    case notObserved = "not_observed"
}

public struct ShareParameters: Equatable, Sendable {
    public let attemptID: String
    public let origin: ShareOrigin
    public let channelGroup: ShareChannelGroup

    public var dictionary: [String: String] {
        ["share_attempt_id": attemptID, "share_origin": origin.rawValue, "share_channel_group": channelGroup.rawValue]
    }
}

/// Um toque em um ponto de compartilhamento, do toque ao desfecho. O id é aleatório e só existe em memória.
public final class ShareAttempt: @unchecked Sendable {
    public let origin: ShareOrigin
    public let channel: String?
    public let parameters: ShareParameters
    private let lock = NSLock()
    private var finished = false

    public init(origin: ShareOrigin, channel: String? = nil, group: ShareChannelGroup? = nil, id: String = ShareAttempt.newID()) {
        self.origin = origin
        self.channel = channel
        parameters = ShareParameters(attemptID: id, origin: origin, channelGroup: group ?? .of(channel: channel))
    }

    public static func newID() -> String {
        String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(16))
    }

    /// Eventos do toque. `result_shared` continua só nas redes e no PDF do resultado, como antes.
    public func openedEvents(gameID: String?, platform: String?) -> [AnalyticsEvent] {
        var events: [AnalyticsEvent] = []
        if origin == .resultNetwork || origin == .resultPDF, let gameID, let platform, let channel {
            events.append(.resultShared(gameID: gameID, platform: platform, channel: channel, share: parameters))
        }
        events.append(.shareFlow(gameID: gameID, platform: platform, share: parameters, channel: channel,
                                 stage: "opened", status: .notObserved))
        return events
    }

    /// Só o primeiro desfecho conta.
    public func finishedEvent(gameID: String?, platform: String?, status: ShareStatus, group: ShareChannelGroup? = nil) -> AnalyticsEvent? {
        lock.lock()
        defer { lock.unlock() }
        guard !finished else { return nil }
        finished = true
        let share = ShareParameters(attemptID: parameters.attemptID, origin: origin, channelGroup: group ?? parameters.channelGroup)
        return .shareFlow(gameID: gameID, platform: platform, share: share, channel: channel, stage: "finished", status: status)
    }
}

/// O que a tela de compartilhamento informa a quem registra os eventos.
public enum ShareSignal: Sendable {
    case opened(ShareAttempt)
    case finished(ShareAttempt, ShareStatus, ShareChannelGroup? = nil)

    public func events(gameID: String?, platform: String?) -> [AnalyticsEvent] {
        switch self {
        case let .opened(attempt):
            attempt.openedEvents(gameID: gameID, platform: platform)
        case let .finished(attempt, status, group):
            attempt.finishedEvent(gameID: gameID, platform: platform, status: status, group: group).map { [$0] } ?? []
        }
    }
}
