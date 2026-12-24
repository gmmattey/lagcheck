import Foundation

/// Eventos canônicos de produto para validação comercial e funil de conversão do LagCheck.
/// Rigorosamente em conformidade com as diretrizes de privacidade da Apple (Privacy Manifest),
/// sem qualquer coleta de PII, IP, SSID, BSSID, informações de roteador ou amostras brutas de rede.
public enum AnalyticsEvent: Equatable, Sendable {
    case appOpen
    case screenViewed(screenName: String)
    case navigationTabSelected(tabName: String)
    case gameSelected(gameID: String)
    case gameSearchStarted(queryLength: Int)
    case favoriteChanged(gameID: String, isFavorite: Bool)
    case historyFilterChanged(filterType: String, filterValue: String)
    case historyGroupToggled(gameID: String, isExpanded: Bool)
    case historyCheckOpened(gameID: String, platform: String, resultClass: String)
    case historyCleared(entryCount: Int)
    case languageChanged(languageCode: String)
    case referenceRegionChanged(regionID: String)
    case preMatchReminderChanged(action: String, gameID: String)
    case preMatchReminderTriggered(gameID: String)
    case reviewPromptRequested
    case reviewPromptLaunched
    case widgetOpened
    case widgetCheckStarted(gameID: String, platform: String)
    case mobileDataConsentShown(gameID: String, platform: String)
    case mobileDataConsentAction(gameID: String, platform: String, action: String)
    case checkSetupInconclusive(gameID: String, platform: String, reason: String, entryOrigin: String? = nil)
    case platformSelected(platform: String)
    case lagcheckStarted(gameID: String, platform: String, networkType: String, regionID: String, mode: String = "complete", regionSelection: String? = nil, entryOrigin: String? = nil)
    case lagcheckCompleted(gameID: String, platform: String, networkType: String, regionID: String, resultClass: String, durationSeconds: Double)
    case lagcheckInconclusive(gameID: String, platform: String, networkType: String, regionID: String, reason: String)
    case lagcheckCancelled(gameID: String, platform: String, networkType: String, regionID: String, reason: String, stage: String = "unknown")
    case resultViewed(gameID: String, platform: String, resultClass: String)
    case retestStarted(gameID: String, platform: String)
    case detailsViewed(gameID: String, platform: String)
    case recommendationsViewed(gameID: String, platform: String, count: Int)
    case resultShared(gameID: String, platform: String, channel: String, share: ShareParameters? = nil)
    case shareFlow(gameID: String?, platform: String?, share: ShareParameters, channel: String?, stage: String, status: ShareStatus)
    case dxCheckStarted(targetKind: String, protocolName: String, networkType: String)
    case dxCheckCompleted(targetKind: String, protocolName: String, networkType: String, outcomeStatus: String)
    case dxTargetSaved(targetKind: String, protocolName: String, networkType: String)

    public var name: String {
        switch self {
        case .appOpen: "app_open"
        case .screenViewed: "screen_view"
        case .navigationTabSelected: "navigation_tab_selected"
        case .gameSelected: "game_selected"
        case .gameSearchStarted: "game_search_started"
        case .favoriteChanged: "favorite_changed"
        case .historyFilterChanged: "history_filter_changed"
        case .historyGroupToggled: "history_group_toggled"
        case .historyCheckOpened: "history_check_opened"
        case .historyCleared: "history_cleared"
        case .languageChanged: "language_changed"
        case .referenceRegionChanged: "reference_region_changed"
        case .preMatchReminderChanged: "pre_match_reminder_changed"
        case .preMatchReminderTriggered: "pre_match_reminder_triggered"
        case .reviewPromptRequested: "review_prompt_requested"
        case .reviewPromptLaunched: "review_prompt_launched"
        case .widgetOpened: "widget_opened"
        case .widgetCheckStarted: "widget_check_started"
        case .mobileDataConsentShown: "mobile_data_consent_shown"
        case .mobileDataConsentAction: "mobile_data_consent_action"
        case .checkSetupInconclusive: "check_setup_inconclusive"
        case .platformSelected: "platform_selected"
        case .lagcheckStarted: "lagcheck_started"
        case .lagcheckCompleted: "lagcheck_completed"
        case .lagcheckInconclusive: "lagcheck_inconclusive"
        case .lagcheckCancelled: "lagcheck_cancelled"
        case .resultViewed: "result_viewed"
        case .retestStarted: "retest_started"
        case .detailsViewed: "details_viewed"
        case .recommendationsViewed: "recommendations_viewed"
        case .resultShared: "result_shared"
        case .shareFlow: "share_flow"
        case .dxCheckStarted: "dx_check_started"
        case .dxCheckCompleted: "dx_check_completed"
        case .dxTargetSaved: "dx_target_saved"
        }
    }

    public var parameters: [String: String] {
        switch self {
        case .appOpen:
            return [:]
        case let .screenViewed(screenName):
            return ["screen_name": screenName]
        case let .navigationTabSelected(tabName):
            return ["tab_name": tabName]
        case let .gameSelected(gameID):
            return ["game_id": gameID]
        case let .gameSearchStarted(queryLength):
            return ["query_length": String(max(0, queryLength))]
        case let .favoriteChanged(gameID, isFavorite):
            return ["game_id": gameID, "is_favorite": String(isFavorite)]
        case let .historyFilterChanged(filterType, filterValue):
            return ["filter_type": filterType, "filter_value": filterValue]
        case let .historyGroupToggled(gameID, isExpanded):
            return ["game_id": gameID, "is_expanded": String(isExpanded)]
        case let .historyCheckOpened(gameID, platform, resultClass):
            return ["game_id": gameID, "game_platform": platform, "result_class": resultClass]
        case let .historyCleared(entryCount):
            return ["entry_count": String(max(0, entryCount))]
        case let .languageChanged(languageCode):
            return ["language_code": languageCode]
        case let .referenceRegionChanged(regionID):
            return ["region_id": regionID]
        case let .preMatchReminderChanged(action, gameID):
            return ["action": action, "game_id": gameID]
        case let .preMatchReminderTriggered(gameID):
            return ["game_id": gameID]
        case .reviewPromptRequested, .reviewPromptLaunched, .widgetOpened:
            return [:]
        case let .widgetCheckStarted(gameID, platform):
            return ["game_id": gameID, "game_platform": platform]
        case let .mobileDataConsentShown(gameID, platform):
            return ["game_id": gameID, "game_platform": platform]
        case let .mobileDataConsentAction(gameID, platform, action):
            return ["game_id": gameID, "game_platform": platform, "action": action]
        case let .checkSetupInconclusive(gameID, platform, reason, entryOrigin):
            var values = ["game_id": gameID, "game_platform": platform, "reason": reason]
            values["entry_origin"] = entryOrigin
            return values
        case let .platformSelected(platform):
            return ["platform": platform]
        case let .lagcheckStarted(gameID, platform, networkType, regionID, _, regionSelection, entryOrigin):
            var values = [
                "game_id": gameID,
                "platform": platform,
                "network_type": networkType,
                "region_id": regionID
            ]
            values["region_selection"] = regionSelection
            values["entry_origin"] = entryOrigin
            return values
        case let .lagcheckCompleted(gameID, platform, networkType, regionID, resultClass, duration):
            return [
                "game_id": gameID,
                "platform": platform,
                "network_type": networkType,
                "region_id": regionID,
                "result_class": resultClass,
                "duration_seconds": String(format: "%.1f", duration)
            ]
        case let .lagcheckInconclusive(gameID, platform, networkType, regionID, reason):
            return [
                "game_id": gameID,
                "platform": platform,
                "network_type": networkType,
                "region_id": regionID,
                "inconclusive_reason": reason
            ]
        case let .lagcheckCancelled(gameID, platform, networkType, regionID, reason, stage):
            return [
                "game_id": gameID,
                "platform": platform,
                "network_type": networkType,
                "region_id": regionID,
                "cancellation_reason": reason,
                "cancellation_stage": stage
            ]
        case let .resultViewed(gameID, platform, resultClass):
            return [
                "game_id": gameID,
                "platform": platform,
                "result_class": resultClass
            ]
        case let .retestStarted(gameID, platform):
            return [
                "game_id": gameID,
                "platform": platform
            ]
        case let .detailsViewed(gameID, platform):
            return [
                "game_id": gameID,
                "platform": platform
            ]
        case let .recommendationsViewed(gameID, platform, count):
            return [
                "game_id": gameID,
                "platform": platform,
                "recommendation_count": String(count)
            ]
        case let .resultShared(gameID, platform, channel, share):
            return [
                "game_id": gameID,
                "platform": platform,
                "share_channel": channel
            ].merging(share?.dictionary ?? [:]) { current, _ in current }
        case let .shareFlow(gameID, platform, share, channel, stage, status):
            var values = share.dictionary
            values["game_id"] = gameID
            values["platform"] = platform
            values["share_channel"] = channel
            values["share_stage"] = stage
            values["share_status"] = status.rawValue
            return values
        case let .dxCheckStarted(targetKind, protocolName, networkType):
            return [
                "target_kind": targetKind,
                "protocol": protocolName,
                "network_type": networkType
            ]
        case let .dxCheckCompleted(targetKind, protocolName, networkType, outcomeStatus):
            return [
                "target_kind": targetKind,
                "protocol": protocolName,
                "network_type": networkType,
                "outcome_status": outcomeStatus
            ]
        case let .dxTargetSaved(targetKind, protocolName, networkType):
            return [
                "target_kind": targetKind,
                "protocol": protocolName,
                "network_type": networkType
            ]
        }
    }
}

/// Correlaciona os eventos do início ao fim (Decisão 182), sem identificar ninguém: `journey_id`
/// vale para uma visita (renovado após 30 min sem eventos) e `attempt_id` para um teste. Os dois
/// são aleatórios e só existem em memória; o usuário continua sendo o id anônimo do Firebase.
public final class AnalyticsJourney: @unchecked Sendable {
    public static let shared = AnalyticsJourney()

    fileprivate struct Attempt: Sendable {
        let id: String
        let mode: String?
        let startedAt: Date
        var finished = false
        var viewed = false
        var requestedProtocol: String?
        var regionSelection: String?
    }

    /// Tentativa guardada pelo resultado na tela, para detalhes e compartilhamento não herdarem outra.
    public struct AttemptRef: Sendable {
        fileprivate let attempt: Attempt
    }

    private static let idleLimit: TimeInterval = 30 * 60
    private static let terminalEvents: Set<String> = [
        "lagcheck_completed", "lagcheck_inconclusive", "lagcheck_cancelled", "dx_check_completed"
    ]
    private static let checkEvents: Set<String> = [
        "lagcheck_started", "lagcheck_completed", "lagcheck_inconclusive", "lagcheck_cancelled",
        "result_viewed", "details_viewed", "recommendations_viewed", "result_shared", "retest_started", "share_flow"
    ]

    private let lock = NSLock()
    private let now: @Sendable () -> Date
    private let newID: @Sendable () -> String
    private var journeyID: String
    private var lastEventAt: Date?
    private var check: Attempt?
    private var dx: Attempt?

    /// Desfecho comum aos dois funis; interrupção (segundo plano, troca de rede) não é cancelamento.
    private static func outcome(name: String, parameters: [String: Any]) -> String {
        switch name {
        case "lagcheck_completed":
            return "valid"
        case "lagcheck_inconclusive":
            return parameters["inconclusive_reason"] as? String == "measurement_error" ? "failure" : "inconclusive"
        case "lagcheck_cancelled":
            switch parameters["cancellation_reason"] as? String {
            case "user_cancelled": return "cancelled"
            case "error": return "failure"
            default: return "interrupted"
            }
        default:
            switch parameters["outcome_status"] as? String {
            case "completed": return "valid"
            case "cancelled": return "cancelled"
            case "no_response", "dns_failed": return "failure"
            default: return "inconclusive"
            }
        }
    }

    public init(
        now: @escaping @Sendable () -> Date = { Date() },
        newID: @escaping @Sendable () -> String = {
            String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(16))
        }
    ) {
        self.now = now
        self.newID = newID
        journeyID = newID()
    }

    public func currentCheck() -> AttemptRef? {
        lock.lock()
        defer { lock.unlock() }
        return check.map { AttemptRef(attempt: $0) }
    }

    /// Volta a correlacionar com a tentativa do resultado exibido (seleção de jogo, Histórico ou pausa longa).
    public func resume(_ ref: AttemptRef?) {
        guard let ref else { return }
        lock.lock()
        defer { lock.unlock() }
        let time = now()
        expireIfIdle(time)
        lastEventAt = time
        guard check?.id != ref.attempt.id else { return }
        var attempt = ref.attempt
        attempt.finished = true
        attempt.viewed = true
        check = attempt
    }

    private func expireIfIdle(_ time: Date) {
        guard let last = lastEventAt, time.timeIntervalSince(last) > Self.idleLimit else { return }
        journeyID = newID()
        check = nil
        dx = nil
    }

    /// Devolve os parâmetros com a correlação, ou `nil` para desfecho ou resultado visto repetido.
    public func enrich(name: String, parameters: [String: Any]) -> [String: Any]? {
        lock.lock()
        defer { lock.unlock() }
        let time = now()
        expireIfIdle(time)
        lastEventAt = time

        switch name {
        case "game_selected", "history_check_opened", "check_setup_inconclusive": check = nil
        case "lagcheck_started":
            check = Attempt(id: newID(), mode: parameters["test_mode"] as? String, startedAt: time,
                            regionSelection: parameters["region_selection"] as? String)
        case "dx_check_started": dx = Attempt(id: newID(), mode: nil, startedAt: time, requestedProtocol: parameters["protocol"] as? String)
        default: break
        }

        var enriched = parameters
        enriched["journey_id"] = journeyID
        let isDx = name.hasPrefix("dx_")
        // O PDF do Raio-X não pertence a um teste por jogo.
        let isDiagnosticsShare = parameters["share_origin"] as? String == ShareOrigin.diagnosticsPDF.rawValue
        guard isDx || (Self.checkEvents.contains(name) && !isDiagnosticsShare), var attempt = isDx ? dx : check else { return enriched }
        enriched["attempt_id"] = attempt.id
        if let mode = attempt.mode { enriched["test_mode"] = mode }
        if name == "result_viewed" {
            if attempt.viewed { return nil }
            attempt.viewed = true
            check = attempt
        }
        if Self.terminalEvents.contains(name) {
            if attempt.finished { return nil }
            attempt.finished = true
            if let selection = attempt.regionSelection { enriched["region_selection"] = selection }
            enriched["duration_ms"] = max(0, Int(time.timeIntervalSince(attempt.startedAt) * 1000))
            enriched["outcome"] = Self.outcome(name: name, parameters: parameters)
            if let requested = attempt.requestedProtocol { enriched["requested_protocol"] = requested }
            if isDx { dx = attempt } else { check = attempt }
        }
        return enriched
    }
}
