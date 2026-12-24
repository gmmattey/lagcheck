import XCTest
@testable import NolaggyApplication

final class ShareFlowTests: XCTestCase {
    private func enrich(_ journey: AnalyticsJourney, _ event: AnalyticsEvent) -> [String: Any]? {
        journey.enrich(name: event.name, parameters: event.parameters)
    }

    private func start(_ journey: AnalyticsJourney, selection: String? = nil) -> [String: Any]? {
        enrich(journey, .lagcheckStarted(gameID: "g", platform: "iphone", networkType: "wifi", regionID: "r",
                                         regionSelection: selection, entryOrigin: "home"))
    }

    func testRetestGetsNewAttemptAndEachHasOneOutcome() {
        let journey = AnalyticsJourney()
        let first = start(journey, selection: "manual")
        let ref = journey.currentCheck()
        let cancelled = journey.enrich(name: "lagcheck_cancelled", parameters: ["cancellation_reason": "region_changed"])
        XCTAssertEqual(cancelled?["region_selection"] as? String, "manual")
        XCTAssertEqual(cancelled?["outcome"] as? String, "interrupted")
        XCTAssertNil(journey.enrich(name: "lagcheck_completed", parameters: [:]))

        journey.resume(ref)
        let retest = journey.enrich(name: "retest_started", parameters: [:])
        let second = start(journey)
        XCTAssertEqual(retest?["attempt_id"] as? String, first?["attempt_id"] as? String)
        XCTAssertNotEqual(second?["attempt_id"] as? String, first?["attempt_id"] as? String)
        XCTAssertNotNil(journey.enrich(name: "lagcheck_completed", parameters: [:]))
        XCTAssertNil(journey.enrich(name: "lagcheck_inconclusive", parameters: [:]))
    }

    func testSetupInconclusiveDoesNotInheritPreviousAttempt() {
        let journey = AnalyticsJourney()
        _ = start(journey)
        let failed = journey.enrich(name: "check_setup_inconclusive", parameters: [:])
        XCTAssertNil(failed?["attempt_id"])
        XCTAssertNil(journey.enrich(name: "result_viewed", parameters: [:])?["attempt_id"])
        XCTAssertNil(journey.enrich(name: "retest_started", parameters: [:])?["attempt_id"])
    }

    func testResultKeepsItsAttemptAfterAnotherGameAndIdle() {
        nonisolated(unsafe) var now = Date(timeIntervalSince1970: 0)
        let journey = AnalyticsJourney(now: { now })
        let started = start(journey)
        _ = journey.enrich(name: "lagcheck_completed", parameters: [:])
        let ref = journey.currentCheck()
        _ = journey.enrich(name: "game_selected", parameters: [:])
        now += 31 * 60

        journey.resume(ref)
        let shared = journey.enrich(name: "share_flow", parameters: ["share_origin": "result_network"])
        XCTAssertEqual(shared?["attempt_id"] as? String, started?["attempt_id"] as? String)
        XCTAssertNotEqual(shared?["journey_id"] as? String, started?["journey_id"] as? String)
        XCTAssertNil(journey.enrich(name: "result_viewed", parameters: [:]))
        XCTAssertNil(journey.enrich(name: "lagcheck_cancelled", parameters: [:]))
    }

    func testDiagnosticsShareHasNoAttempt() {
        let journey = AnalyticsJourney()
        _ = start(journey)
        let share = ShareAttempt(origin: .diagnosticsPDF, channel: "pdf")
        let events = share.openedEvents(gameID: nil, platform: nil)
        XCTAssertEqual(events.map(\.name), ["share_flow"])
        XCTAssertNil(enrich(journey, events[0])?["attempt_id"])
    }

    func testResultSharedKeepsTriggerAndChannelAndOnlyFirstOutcomeCounts() {
        let share = ShareAttempt(origin: .resultNetwork, channel: "whatsapp", id: "abc")
        let opened = share.openedEvents(gameID: "g", platform: "iphone")
        XCTAssertEqual(opened.map(\.name), ["result_shared", "share_flow"])
        XCTAssertEqual(opened[0].parameters["share_channel"] as? String, "whatsapp")
        XCTAssertEqual(opened[0].parameters["share_channel_group"] as? String, "message")
        XCTAssertEqual(opened[0].parameters["share_attempt_id"] as? String, "abc")
        XCTAssertEqual(opened[1].parameters["share_status"] as? String, "not_observed")

        let finished = share.finishedEvent(gameID: "g", platform: "iphone", status: .completed, group: .copy)
        XCTAssertEqual(finished?.parameters["share_stage"] as? String, "finished")
        XCTAssertEqual(finished?.parameters["share_channel_group"] as? String, "copy")
        XCTAssertNil(share.finishedEvent(gameID: "g", platform: "iphone", status: .cancelled))
    }

    func testOtherOriginsStayOutOfResultShared() {
        for origin in [ShareOrigin.cardPreview, .duelVersus, .duelInvite] {
            XCTAssertEqual(ShareAttempt(origin: origin).openedEvents(gameID: "g", platform: "iphone").map(\.name), ["share_flow"])
        }
        XCTAssertNotEqual(ShareAttempt.newID(), ShareAttempt.newID())
    }

    func testActivityTypeNeverLeavesAsRawIdentifier() {
        XCTAssertEqual(ShareChannelGroup.of(activityType: "net.whatsapp.WhatsApp.ShareExtension"), .message)
        XCTAssertEqual(ShareChannelGroup.of(activityType: "com.apple.UIKit.activity.CopyToPasteboard"), .copy)
        XCTAssertEqual(ShareChannelGroup.of(activityType: "com.apple.UIKit.activity.SaveToCameraRoll"), .save)
        XCTAssertEqual(ShareChannelGroup.of(activityType: "com.burbn.instagram.shareextension"), .social)
        XCTAssertEqual(ShareChannelGroup.of(activityType: "com.example.outro"), .other)
        XCTAssertEqual(ShareChannelGroup.of(activityType: nil), .unknown)
    }

    func testRegionSelection() {
        func classify(_ source: String, test: String? = nil, settings: String? = nil, remembered: String? = nil) -> String {
            RegionSelectionOrigin.classify(source: source, testChoice: test, settingsRegion: settings,
                                           remembered: remembered, available: ["br", "us"], suggested: ["br"])
        }
        XCTAssertEqual(classify("test", test: "us"), "manual")
        XCTAssertEqual(classify("test", test: "suggested"), "auto")
        XCTAssertEqual(classify("settings", settings: "br"), "manual")
        XCTAssertEqual(classify("remembered", settings: "automatic", remembered: "us"), "manual")
        XCTAssertEqual(classify("confirmed"), "auto")
        XCTAssertEqual(classify("ask"), "auto")
        XCTAssertEqual(classify("remembered", settings: "eu", remembered: "us"), "fallback")
        XCTAssertEqual(classify("nearby", remembered: "eu"), "fallback")
    }

    func testDeniedConsentSendsNothing() {
        let inner = AnalyticsTests.MockTracker()
        let gated = CollectionGatedAnalyticsTracker(
            preference: AnalyticsCollectionPreference(arguments: [], environment: [:], defaultCollectionEnabled: false),
            tracker: inner
        )
        ShareAttempt(origin: .resultPDF, channel: "pdf")
            .openedEvents(gameID: "g", platform: "iphone").forEach(gated.track)
        XCTAssertTrue(inner.events.isEmpty)
    }
}
