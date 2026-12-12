import XCTest
@testable import NolaggyApplication

final class AnalyticsTests: XCTestCase {

    final class MockTracker: AnalyticsTracker, @unchecked Sendable {
        private let lock = NSLock()
        private var _events: [AnalyticsEvent] = []

        func track(_ event: AnalyticsEvent) {
            lock.lock()
            defer { lock.unlock() }
            _events.append(event)
        }

        var events: [AnalyticsEvent] {
            lock.lock()
            defer { lock.unlock() }
            return _events
        }
    }

    func testEventNamesMatchFunnelRequirements() {
        XCTAssertEqual(AnalyticsEvent.appOpen.name, "app_open")
        XCTAssertEqual(AnalyticsEvent.screenViewed(screenName: "home").name, "screen_view")
        XCTAssertEqual(AnalyticsEvent.navigationTabSelected(tabName: "games").name, "navigation_tab_selected")
        XCTAssertEqual(AnalyticsEvent.gameSelected(gameID: "fortnite").name, "game_selected")
        XCTAssertEqual(AnalyticsEvent.gameSearchStarted(queryLength: 8).name, "game_search_started")
        XCTAssertEqual(AnalyticsEvent.favoriteChanged(gameID: "fortnite", isFavorite: true).name, "favorite_changed")
        XCTAssertEqual(AnalyticsEvent.historyFilterChanged(filterType: "period_days", filterValue: "14").name, "history_filter_changed")
        XCTAssertEqual(AnalyticsEvent.historyGroupToggled(gameID: "fortnite", isExpanded: true).name, "history_group_toggled")
        XCTAssertEqual(AnalyticsEvent.historyCheckOpened(gameID: "fortnite", platform: "mobile", resultClass: "ready").name, "history_check_opened")
        XCTAssertEqual(AnalyticsEvent.historyCleared(entryCount: 4).name, "history_cleared")
        XCTAssertEqual(AnalyticsEvent.languageChanged(languageCode: "pt_br").name, "language_changed")
        XCTAssertEqual(AnalyticsEvent.referenceRegionChanged(regionID: "automatic").name, "reference_region_changed")
        XCTAssertEqual(AnalyticsEvent.preMatchReminderChanged(action: "enabled", gameID: "fortnite").name, "pre_match_reminder_changed")
        XCTAssertEqual(AnalyticsEvent.preMatchReminderTriggered(gameID: "fortnite").name, "pre_match_reminder_triggered")
        XCTAssertEqual(AnalyticsEvent.reviewPromptRequested.name, "review_prompt_requested")
        XCTAssertEqual(AnalyticsEvent.reviewPromptLaunched.name, "review_prompt_launched")
        XCTAssertEqual(AnalyticsEvent.mobileDataConsentShown(gameID: "fortnite", platform: "mobile").name, "mobile_data_consent_shown")
        XCTAssertEqual(AnalyticsEvent.mobileDataConsentAction(gameID: "fortnite", platform: "mobile", action: "accepted").name, "mobile_data_consent_action")
        XCTAssertEqual(AnalyticsEvent.checkSetupInconclusive(gameID: "fortnite", platform: "mobile", reason: "connection_required").name, "check_setup_inconclusive")
        XCTAssertEqual(AnalyticsEvent.platformSelected(platform: "iphone").name, "platform_selected")
        XCTAssertEqual(AnalyticsEvent.lagcheckStarted(gameID: "fortnite", platform: "iphone", networkType: "wifi", regionID: "sa-east-1").name, "lagcheck_started")
        XCTAssertEqual(AnalyticsEvent.lagcheckCompleted(gameID: "fortnite", platform: "iphone", networkType: "wifi", regionID: "sa-east-1", resultClass: "excellent", durationSeconds: 15.2).name, "lagcheck_completed")
        XCTAssertEqual(AnalyticsEvent.lagcheckInconclusive(gameID: "fortnite", platform: "iphone", networkType: "wifi", regionID: "sa-east-1", reason: "insufficient_samples").name, "lagcheck_inconclusive")
        XCTAssertEqual(AnalyticsEvent.lagcheckCancelled(gameID: "fortnite", platform: "iphone", networkType: "wifi", regionID: "sa-east-1", reason: "user_cancelled", stage: "rest").name, "lagcheck_cancelled")
        XCTAssertEqual(AnalyticsEvent.resultViewed(gameID: "fortnite", platform: "iphone", resultClass: "excellent").name, "result_viewed")
        XCTAssertEqual(AnalyticsEvent.retestStarted(gameID: "fortnite", platform: "iphone").name, "retest_started")
        XCTAssertEqual(AnalyticsEvent.detailsViewed(gameID: "fortnite", platform: "iphone").name, "details_viewed")
        XCTAssertEqual(AnalyticsEvent.recommendationsViewed(gameID: "fortnite", platform: "iphone", count: 2).name, "recommendations_viewed")
        XCTAssertEqual(AnalyticsEvent.resultShared(gameID: "fortnite", platform: "iphone", channel: "whatsapp").name, "result_shared")

        let cancelled = AnalyticsEvent.lagcheckCancelled(gameID: "fortnite", platform: "iphone", networkType: "wifi", regionID: "sa-east-1", reason: "user_cancelled", stage: "load")
        XCTAssertEqual(cancelled.parameters["cancellation_stage"], "load")
        XCTAssertEqual(AnalyticsEvent.recommendationsViewed(gameID: "fortnite", platform: "iphone", count: 2).parameters["recommendation_count"], "2")
        XCTAssertEqual(AnalyticsEvent.resultShared(gameID: "fortnite", platform: "iphone", channel: "whatsapp").parameters["share_channel"], "whatsapp")
        XCTAssertEqual(AnalyticsEvent.gameSearchStarted(queryLength: -1).parameters["query_length"], "0")
        XCTAssertEqual(AnalyticsEvent.favoriteChanged(gameID: "fortnite", isFavorite: true).parameters["is_favorite"], "true")
        XCTAssertEqual(AnalyticsEvent.historyCleared(entryCount: 4).parameters["entry_count"], "4")
    }

    func testEventParametersContainOnlySafeAndApprovedFields() {
        let completed = AnalyticsEvent.lagcheckCompleted(
            gameID: "fortnite",
            platform: "iphone",
            networkType: "wifi",
            regionID: "sa-east-1",
            resultClass: "excellent",
            durationSeconds: 15.2
        )
        let params = completed.parameters
        XCTAssertEqual(params["game_id"], "fortnite")
        XCTAssertEqual(params["platform"], "iphone")
        XCTAssertEqual(params["network_type"], "wifi")
        XCTAssertEqual(params["region_id"], "sa-east-1")
        XCTAssertEqual(params["result_class"], "excellent")
        XCTAssertEqual(params["duration_seconds"], "15.2")

        // Validação estrita de não-vazamento de dados privados ou sensíveis
        XCTAssertNil(params["ip"])
        XCTAssertNil(params["ssid"])
        XCTAssertNil(params["bssid"])
        XCTAssertNil(params["router"])
        XCTAssertNil(params["raw_samples"])
        XCTAssertNil(params["user_id"])
    }

    func testDiagnosticsEventsAreStrictlyCategoricalWithoutNetworkPII() {
        let started = AnalyticsEvent.dxCheckStarted(
            targetKind: "custom_server",
            protocolName: "UDP_STEAM_A2S",
            networkType: "wifi"
        )
        XCTAssertEqual(started.name, "dx_check_started")
        XCTAssertEqual(started.parameters, [
            "target_kind": "custom_server",
            "protocol": "UDP_STEAM_A2S",
            "network_type": "wifi"
        ])

        let completed = AnalyticsEvent.dxCheckCompleted(
            targetKind: "internet",
            protocolName: "UDP_GAMELIFT",
            networkType: "cellular",
            outcomeStatus: "COMPLETED"
        )
        XCTAssertEqual(completed.name, "dx_check_completed")
        XCTAssertEqual(completed.parameters, [
            "target_kind": "internet",
            "protocol": "UDP_GAMELIFT",
            "network_type": "cellular",
            "outcome_status": "COMPLETED"
        ])

        let saved = AnalyticsEvent.dxTargetSaved(
            targetKind: "custom_server",
            protocolName: "TCP_CONNECT",
            networkType: "wifi_vpn"
        )
        XCTAssertEqual(saved.name, "dx_target_saved")
        XCTAssertEqual(saved.parameters, [
            "target_kind": "custom_server",
            "protocol": "TCP_CONNECT",
            "network_type": "wifi_vpn"
        ])

        for event in [started, completed, saved] {
            let params = event.parameters
            XCTAssertNil(params["ip"])
            XCTAssertNil(params["host"])
            XCTAssertNil(params["hostname"])
            XCTAssertNil(params["port"])
            XCTAssertNil(params["gateway"])
            XCTAssertNil(params["ssid"])
            XCTAssertNil(params["mac"])
            XCTAssertNil(params["game_id"])
        }
    }

    func testTrackerRecordsEventsInOrder() {
        let tracker = MockTracker()
        tracker.track(.appOpen)
        tracker.track(.gameSelected(gameID: "fortnite"))
        tracker.track(.platformSelected(platform: "iphone"))
        tracker.track(.lagcheckStarted(gameID: "fortnite", platform: "iphone", networkType: "wifi", regionID: "sa-east-1"))
        tracker.track(.lagcheckCompleted(gameID: "fortnite", platform: "iphone", networkType: "wifi", regionID: "sa-east-1", resultClass: "excellent", durationSeconds: 15.0))
        tracker.track(.resultViewed(gameID: "fortnite", platform: "iphone", resultClass: "excellent"))
        tracker.track(.retestStarted(gameID: "fortnite", platform: "iphone"))

        let recorded = tracker.events
        XCTAssertEqual(recorded.count, 7)
        XCTAssertEqual(recorded[0], .appOpen)
        XCTAssertEqual(recorded[1], .gameSelected(gameID: "fortnite"))
        XCTAssertEqual(recorded[2], .platformSelected(platform: "iphone"))
        XCTAssertEqual(recorded[3], .lagcheckStarted(gameID: "fortnite", platform: "iphone", networkType: "wifi", regionID: "sa-east-1"))
        XCTAssertEqual(recorded[5], .resultViewed(gameID: "fortnite", platform: "iphone", resultClass: "excellent"))
        XCTAssertEqual(recorded[6], .retestStarted(gameID: "fortnite", platform: "iphone"))
    }

    func testOwnerExclusionPersistsAcrossCollectionPreferences() {
        let suiteName = "test.lagcheck.analytics.preference.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let firstLaunch = AnalyticsCollectionPreference(
            userDefaults: defaults,
            arguments: [],
            environment: [:],
            defaultCollectionEnabled: true
        )
        XCTAssertTrue(firstLaunch.isCollectionEnabled)

        firstLaunch.setOwnerExcluded(true)
        let nextLaunch = AnalyticsCollectionPreference(
            userDefaults: defaults,
            arguments: [],
            environment: [:],
            defaultCollectionEnabled: true
        )
        XCTAssertFalse(nextLaunch.isCollectionEnabled)
    }

    func testAutomatedTestsAndExplicitLaunchArgumentSuppressCollection() {
        let suiteName = "test.lagcheck.analytics.suppression.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }

        let fixture = AnalyticsCollectionPreference(
            userDefaults: defaults,
            arguments: ["-ui-fixture-valid-result"],
            environment: [:],
            defaultCollectionEnabled: true
        )
        XCTAssertFalse(fixture.isCollectionEnabled)

        let explicit = AnalyticsCollectionPreference(
            userDefaults: defaults,
            arguments: [AnalyticsCollectionPreference.disableLaunchArgument],
            environment: [:],
            defaultCollectionEnabled: true
        )
        XCTAssertFalse(explicit.isCollectionEnabled)
    }

    func testCollectionGateDoesNotForwardExcludedEvents() {
        let suiteName = "test.lagcheck.analytics.gate.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defer { defaults.removePersistentDomain(forName: suiteName) }
        let preference = AnalyticsCollectionPreference(
            userDefaults: defaults,
            arguments: [],
            environment: [:],
            defaultCollectionEnabled: true
        )
        let tracker = MockTracker()
        let gate = CollectionGatedAnalyticsTracker(preference: preference, tracker: tracker)

        preference.setOwnerExcluded(true)
        gate.track(.gameSelected(gameID: "fortnite"))
        XCTAssertTrue(tracker.events.isEmpty)

        preference.setOwnerExcluded(false)
        gate.track(.gameSelected(gameID: "fortnite"))
        XCTAssertEqual(tracker.events, [.gameSelected(gameID: "fortnite")])
    }
}

final class AnalyticsJourneyTests: XCTestCase {
    func testAttemptTiesStartToResultAndAllowsOneOutcome() {
        let journey = AnalyticsJourney()
        let selected = journey.enrich(name: "game_selected", parameters: [:])
        let started = journey.enrich(name: "lagcheck_started", parameters: ["test_mode": "quick"])
        let completed = journey.enrich(name: "lagcheck_completed", parameters: [:])
        let viewed = journey.enrich(name: "result_viewed", parameters: [:])

        XCTAssertEqual(selected?["journey_id"] as? String, viewed?["journey_id"] as? String)
        XCTAssertNil(selected?["attempt_id"])
        XCTAssertEqual(started?["attempt_id"] as? String, completed?["attempt_id"] as? String)
        XCTAssertEqual(started?["attempt_id"] as? String, viewed?["attempt_id"] as? String)
        XCTAssertEqual(completed?["test_mode"] as? String, "quick")
        XCTAssertNotNil(completed?["duration_ms"])
        XCTAssertNil(journey.enrich(name: "lagcheck_cancelled", parameters: [:]))
        XCTAssertNil(journey.enrich(name: "result_viewed", parameters: [:]))
        XCTAssertEqual(completed?["outcome"] as? String, "valid")
    }

    func testInterruptionIsNotCancellationAndDxKeepsRequestedProtocol() {
        let journey = AnalyticsJourney()
        _ = journey.enrich(name: "lagcheck_started", parameters: [:])
        let interrupted = journey.enrich(name: "lagcheck_cancelled", parameters: ["cancellation_reason": "background"])
        XCTAssertEqual(interrupted?["outcome"] as? String, "interrupted")
        _ = journey.enrich(name: "dx_check_started", parameters: ["protocol": "udp_steam_a2s"])
        let dx = journey.enrich(name: "dx_check_completed", parameters: ["protocol": "tcp_connect", "outcome_status": "completed"])
        XCTAssertEqual(dx?["requested_protocol"] as? String, "udp_steam_a2s")
        XCTAssertEqual(dx?["outcome"] as? String, "valid")
    }
}
