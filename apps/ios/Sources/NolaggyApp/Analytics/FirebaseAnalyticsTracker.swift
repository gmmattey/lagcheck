import FirebaseAnalytics
import FirebaseCore
import Foundation
import NolaggyApplication
import os

/// Adaptador do contrato canônico do app para o Firebase. Eventos automáticos
/// do SDK (por exemplo, first_open e session_start) não são duplicados aqui.
struct FirebaseAnalyticsTracker: AnalyticsTracker {
    func track(_ event: AnalyticsEvent) {
        guard let payload = FirebaseAnalyticsPayload(event: event) else { return }
        guard let parameters = AnalyticsJourney.shared.enrich(name: payload.name, parameters: payload.parameters) else { return }
        Analytics.logEvent(payload.name, parameters: parameters)
    }
}

enum FirebaseAnalyticsRuntime {
    private static let logger = Logger(subsystem: "com.lagcheck.app", category: "FirebaseAnalytics")

    static func configure(collectionEnabled: Bool) {
        guard FirebaseApp.app() == nil else {
            Analytics.setAnalyticsCollectionEnabled(collectionEnabled)
            if collectionEnabled { setLagCheckUserProperties() }
            return
        }

        guard Bundle.main.url(forResource: "GoogleService-Info", withExtension: "plist") != nil else {
            logger.error("Firebase não configurado: GoogleService-Info.plist ausente no bundle principal")
            return
        }

        FirebaseApp.configure()
        Analytics.setAnalyticsCollectionEnabled(collectionEnabled)
        if collectionEnabled { setLagCheckUserProperties() }
    }

    static func setCollectionEnabled(_ enabled: Bool) {
        guard FirebaseApp.app() != nil else { return }
        Analytics.setAnalyticsCollectionEnabled(enabled)
        if enabled { setLagCheckUserProperties() }
    }

    private static func setLagCheckUserProperties() {
        Analytics.setUserProperty("ios", forName: "app_platform")
        let channel = distributionChannel()
        Analytics.setUserProperty(channel, forName: "distribution_channel")
        Analytics.setUserProperty(channel == "app_store" ? "production" : "testing", forName: "environment")
        if let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String {
            Analytics.setUserProperty(build, forName: "app_build")
        }
    }

    private static func distributionChannel(receiptURL: URL? = Bundle.main.appStoreReceiptURL) -> String {
        #if DEBUG
        return "debug"
        #else
        return receiptURL?.lastPathComponent == "sandboxReceipt" ? "testflight" : "app_store"
        #endif
    }
}

private struct FirebaseAnalyticsPayload {
    let name: String
    let parameters: [String: Any]

    init?(event: AnalyticsEvent) {
        switch event {
        case let .screenViewed(screenName):
            name = "screen_view"
            parameters = ["screen_name": screenName]
        case let .navigationTabSelected(tabName):
            name = "navigation_tab_selected"
            parameters = ["tab_name": tabName]
        case let .gameSelected(gameID):
            name = "game_selected"
            parameters = ["game_id": gameID]
        case let .gameSearchStarted(queryLength):
            name = "game_search_started"
            parameters = ["query_length": max(0, queryLength)]
        case let .favoriteChanged(gameID, isFavorite):
            name = "favorite_changed"
            parameters = ["game_id": gameID, "is_favorite": String(isFavorite)]
        case let .historyFilterChanged(filterType, filterValue):
            name = "history_filter_changed"
            parameters = ["filter_type": filterType, "filter_value": filterValue]
        case let .historyGroupToggled(gameID, isExpanded):
            name = "history_group_toggled"
            parameters = ["game_id": gameID, "is_expanded": String(isExpanded)]
        case let .historyCheckOpened(gameID, platform, resultClass):
            name = "history_check_opened"
            parameters = [
                "game_id": gameID,
                "game_platform": Self.gamePlatform(platform),
                "result_class": resultClass
            ]
        case let .historyCleared(entryCount):
            name = "history_cleared"
            parameters = ["entry_count": max(0, entryCount)]
        case let .languageChanged(languageCode):
            name = "language_changed"
            parameters = ["language_code": languageCode]
        case let .referenceRegionChanged(regionID):
            name = "reference_region_changed"
            parameters = ["region_id": regionID]
        case let .preMatchReminderChanged(action, gameID):
            name = "pre_match_reminder_changed"
            parameters = ["action": action, "game_id": gameID]
        case let .preMatchReminderTriggered(gameID):
            name = "pre_match_reminder_triggered"
            parameters = ["game_id": gameID]
        case .reviewPromptRequested:
            name = "review_prompt_requested"
            parameters = [:]
        case .reviewPromptLaunched:
            name = "review_prompt_launched"
            parameters = [:]
        case .widgetOpened:
            name = "widget_opened"
            parameters = [:]
        case let .widgetCheckStarted(gameID, platform):
            name = "widget_check_started"
            parameters = ["game_id": gameID, "game_platform": Self.gamePlatform(platform)]
        case let .mobileDataConsentShown(gameID, platform):
            name = "mobile_data_consent_shown"
            parameters = ["game_id": gameID, "game_platform": Self.gamePlatform(platform)]
        case let .mobileDataConsentAction(gameID, platform, action):
            name = "mobile_data_consent_action"
            parameters = ["game_id": gameID, "game_platform": Self.gamePlatform(platform), "action": action]
        case let .checkSetupInconclusive(gameID, platform, reason, entryOrigin):
            name = "check_setup_inconclusive"
            var values: [String: Any] = ["game_id": gameID, "game_platform": Self.gamePlatform(platform), "reason": reason]
            values["entry_origin"] = entryOrigin
            parameters = values
        case let .platformSelected(platform):
            name = "platform_selected"
            parameters = ["game_platform": Self.gamePlatform(platform)]
        case let .lagcheckStarted(gameID, platform, networkType, regionID, mode, regionSelection, entryOrigin):
            name = "lagcheck_started"
            var values = Self.contextParameters(gameID: gameID, platform: platform, networkType: networkType, regionID: regionID)
            values["test_mode"] = mode
            values["region_selection"] = regionSelection
            values["entry_origin"] = entryOrigin
            parameters = values
        case let .lagcheckCompleted(gameID, platform, networkType, regionID, resultClass, durationSeconds):
            name = "lagcheck_completed"
            parameters = Self.contextParameters(gameID: gameID, platform: platform, networkType: networkType, regionID: regionID)
                .merging([
                    "result_class": resultClass,
                    "duration_seconds": max(0, durationSeconds)
                ]) { _, new in new }
        case let .lagcheckInconclusive(gameID, platform, networkType, regionID, reason):
            name = "lagcheck_inconclusive"
            parameters = Self.contextParameters(gameID: gameID, platform: platform, networkType: networkType, regionID: regionID)
                .merging(["inconclusive_reason": reason]) { _, new in new }
        case let .lagcheckCancelled(gameID, platform, networkType, regionID, reason, stage):
            name = "lagcheck_cancelled"
            parameters = Self.contextParameters(gameID: gameID, platform: platform, networkType: networkType, regionID: regionID)
                .merging([
                    "cancellation_reason": reason,
                    "cancellation_stage": stage
                ]) { _, new in new }
        case let .resultViewed(gameID, platform, resultClass):
            name = "result_viewed"
            parameters = [
                "game_id": gameID,
                "game_platform": Self.gamePlatform(platform),
                "result_class": resultClass
            ]
        case let .retestStarted(gameID, platform):
            name = "retest_started"
            parameters = [
                "game_id": gameID,
                "game_platform": Self.gamePlatform(platform)
            ]
        case let .detailsViewed(gameID, platform):
            name = "details_viewed"
            parameters = [
                "game_id": gameID,
                "game_platform": Self.gamePlatform(platform)
            ]
        case let .recommendationsViewed(gameID, platform, count):
            name = "recommendations_viewed"
            parameters = [
                "game_id": gameID,
                "game_platform": Self.gamePlatform(platform),
                "recommendation_count": count
            ]
        case let .resultShared(gameID, platform, channel, share):
            name = "result_shared"
            var values: [String: Any] = [
                "game_id": gameID,
                "game_platform": Self.gamePlatform(platform),
                "share_channel": channel
            ]
            share?.dictionary.forEach { values[$0.key] = $0.value }
            parameters = values
        case let .shareFlow(gameID, platform, share, channel, stage, status):
            name = "share_flow"
            var values: [String: Any] = share.dictionary
            values["game_id"] = gameID
            values["game_platform"] = platform.map(Self.gamePlatform)
            values["share_channel"] = channel
            values["share_stage"] = stage
            values["share_status"] = status.rawValue
            parameters = values
        case let .dxCheckStarted(targetKind, protocolName, networkType):
            name = "dx_check_started"
            parameters = [
                "target_kind": targetKind == "internet" ? "internet_reference" : targetKind,
                "protocol": protocolName.lowercased(),
                "network_type": Self.dxNetworkType(networkType)
            ]
        case let .dxCheckCompleted(targetKind, protocolName, networkType, outcomeStatus):
            name = "dx_check_completed"
            parameters = [
                "target_kind": targetKind == "internet" ? "internet_reference" : targetKind,
                "protocol": protocolName.lowercased(),
                "network_type": Self.dxNetworkType(networkType),
                "outcome_status": outcomeStatus.lowercased()
            ]
        case let .dxTargetSaved(targetKind, protocolName, networkType):
            name = "dx_target_saved"
            parameters = [
                "target_kind": targetKind == "internet" ? "internet_reference" : targetKind,
                "protocol": protocolName.lowercased(),
                "network_type": Self.dxNetworkType(networkType)
            ]
        case .appOpen:
            return nil
        }
    }

    private static func contextParameters(gameID: String, platform: String, networkType: String, regionID: String) -> [String: Any] {
        [
            "game_id": gameID,
            "game_platform": gamePlatform(platform),
            "network_type": networkType,
            "region_id": regionID
        ]
    }

    private static func dxNetworkType(_ networkType: String) -> String {
        ["wifi", "cellular"].contains(networkType) ? networkType : "other"
    }

    private static func gamePlatform(_ platform: String) -> String {
        switch platform.lowercased() {
        case "iphone", "android", "mobile": "mobile"
        case "playstation": "playstation"
        case "xbox": "xbox"
        case "pc": "pc"
        case "nintendo", "switch": "nintendo"
        default: platform.lowercased()
        }
    }
}
