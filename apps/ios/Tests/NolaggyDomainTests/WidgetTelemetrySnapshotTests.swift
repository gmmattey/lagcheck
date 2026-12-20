import XCTest
@testable import NolaggyDomain

final class WidgetTelemetrySnapshotTests: XCTestCase {
    func testRetainsMeasurementContextForWidgetReturn() {
        let snapshot = WidgetTelemetrySnapshot(
            gameID: "valorant",
            gameName: "VALORANT",
            regionLabel: "São Paulo",
            verdict: .ready,
            rttMedianMs: 18,
            jitterMs: 2,
            packetLossPercentage: 0,
            platform: .pc,
            declaredExternalLink: .ethernet
        )

        XCTAssertEqual(snapshot.platform, .pc)
        XCTAssertEqual(snapshot.declaredExternalLink, .ethernet)
    }

    func testDecodesSnapshotWrittenBeforeContextFieldsExisted() throws {
        let legacy = """
        {"gameID":"valorant","gameName":"VALORANT","regionLabel":"São Paulo","verdict":"ready","rttMedianMs":18,"jitterMs":2,"packetLossPercentage":0,"capturedAt":0}
        """.data(using: .utf8)!

        let snapshot = try JSONDecoder().decode(WidgetTelemetrySnapshot.self, from: legacy)
        XCTAssertNil(snapshot.platform)
        XCTAssertNil(snapshot.declaredExternalLink)
    }

    func testTimelineEmitsCurrentAndExplicitExpiredAtExactFourHoursWithoutArtwork() {
        let captured = Date(timeIntervalSince1970: 1_700_000_000)
        let snapshot = WidgetTelemetrySnapshot(
            gameID: "generic-gaming",
            gameName: "Conexão Geral",
            regionLabel: "São Paulo",
            verdict: .caution,
            rttMedianMs: 42,
            jitterMs: 6,
            packetLossPercentage: 0,
            platform: .playstation,
            declaredExternalLink: .wifi,
            capturedAt: captured
        )

        let entries = WidgetTimelineEntryModel.timelineEntries(
            snapshot: snapshot,
            artworkData: nil,
            now: captured.addingTimeInterval(60)
        )
        XCTAssertEqual(entries.count, 2)
        XCTAssertTrue(entries[0].isValidAndFresh)
        XCTAssertFalse(entries[0].isExpired)
        XCTAssertEqual(
            entries[0].destinationURL?.absoluteString,
            "lagcheck://check?game=generic-gaming&platform=playstation&external_link=wifi&source=widget"
        )

        XCTAssertEqual(entries[1].date, captured.addingTimeInterval(WidgetTelemetrySnapshot.ttlSeconds))
        XCTAssertFalse(entries[1].isValidAndFresh)
        XCTAssertTrue(entries[1].isExpired)
        XCTAssertEqual(entries[1].destinationURL?.absoluteString, "lagcheck://quicktest?source=widget")
    }

    func testIsFreshRespectsHalfOpenFourHourBoundary() {
        let captured = Date(timeIntervalSince1970: 1_700_000_000)
        let snapshot = WidgetTelemetrySnapshot(
            gameID: "remote-game",
            gameName: "Remote Game",
            regionLabel: "São Paulo",
            verdict: .ready,
            rttMedianMs: 20,
            jitterMs: 1,
            packetLossPercentage: 0,
            capturedAt: captured
        )
        XCTAssertFalse(snapshot.isFresh(referenceDate: captured.addingTimeInterval(-1)))
        XCTAssertTrue(snapshot.isFresh(referenceDate: captured))
        XCTAssertTrue(snapshot.isFresh(referenceDate: captured.addingTimeInterval(14_399.9)))
        XCTAssertFalse(snapshot.isFresh(referenceDate: captured.addingTimeInterval(14_400)))
    }

    func testInconclusiveSnapshotProducesEmptyTimelineEntry() {
        let snapshot = WidgetTelemetrySnapshot(
            gameID: "valorant",
            gameName: "VALORANT",
            regionLabel: "São Paulo",
            verdict: .inconclusive,
            rttMedianMs: 20,
            jitterMs: 1,
            packetLossPercentage: 0
        )
        let entries = WidgetTimelineEntryModel.timelineEntries(snapshot: snapshot, artworkData: nil)
        XCTAssertEqual(entries.count, 1)
        XCTAssertFalse(entries[0].isValidAndFresh)
        XCTAssertFalse(entries[0].isExpired)
        XCTAssertEqual(entries[0].destinationURL?.absoluteString, "lagcheck://quicktest?source=widget")
    }

    func testTimelineAlwaysEmitsTwoEntriesWhenFresh() {
        let captured = Date(timeIntervalSince1970: 1_700_000_000)
        let snapshot = WidgetTelemetrySnapshot(
            gameID: "valorant",
            gameName: "VALORANT",
            regionLabel: "São Paulo",
            verdict: .ready,
            rttMedianMs: 28,
            jitterMs: nil,
            packetLossPercentage: 0,
            platform: .playstation,
            capturedAt: captured
        )

        let earlyEntries = WidgetTimelineEntryModel.timelineEntries(
            snapshot: snapshot,
            artworkData: nil,
            now: captured.addingTimeInterval(10)
        )
        XCTAssertEqual(earlyEntries.count, 2)
        XCTAssertTrue(earlyEntries[0].isValidAndFresh)
        XCTAssertEqual(earlyEntries[1].date, captured.addingTimeInterval(WidgetTelemetrySnapshot.ttlSeconds))
        XCTAssertTrue(earlyEntries[1].isExpired)

        let lateEntries = WidgetTimelineEntryModel.timelineEntries(
            snapshot: snapshot,
            artworkData: nil,
            now: captured.addingTimeInterval(120)
        )
        XCTAssertEqual(lateEntries.count, 2)
        XCTAssertTrue(lateEntries[0].isValidAndFresh)
        XCTAssertTrue(lateEntries[1].isExpired)
    }

    func testDefensiveClampAndNullJitterDecoding() throws {
        let payload = """
        {"gameID":"generic-gaming","gameName":"Conexão Geral","regionLabel":"São Paulo","verdict":"ready","rttMedianMs":24,"jitterMs":null,"packetLossPercentage":0,"capturedAt":1700000000}
        """.data(using: .utf8)!
        let decoded = try JSONDecoder().decode(WidgetTelemetrySnapshot.self, from: payload)
        XCTAssertNil(decoded.jitterMs)

        let past = decoded.capturedAt.addingTimeInterval(-30)
        let entry = WidgetTimelineEntryModel(date: past, snapshot: decoded, artworkData: nil)
        XCTAssertFalse(entry.isValidAndFresh)
        XCTAssertEqual(entry.clampedCapturedAt, past)
    }

    func testWidgetPresentationFormatterRules() {
        XCTAssertEqual(
            WidgetPresentationFormatter.displayGameTitle(gameID: GameContext.genericGamingID, gameName: "Conexão Geral", languageCode: "pt"),
            "TESTE GERAL"
        )
        XCTAssertEqual(
            WidgetPresentationFormatter.displayGameTitle(gameID: GameContext.genericGamingID, gameName: "Conexão Geral", languageCode: "en"),
            "GENERAL TEST"
        )
        XCTAssertEqual(
            WidgetPresentationFormatter.displayGameTitle(gameID: GameContext.genericGamingID, gameName: "Conexão Geral", languageCode: "es"),
            "TEST GENERAL"
        )
        XCTAssertEqual(WidgetPresentationFormatter.estimatedPlatformShortLabel(for: .playstation, languageCode: "pt"), "PS (est.)")
        XCTAssertEqual(WidgetPresentationFormatter.estimatedPlatformLongLabel(for: .playstation, languageCode: "pt"), "PlayStation (est.)")
        XCTAssertNil(WidgetPresentationFormatter.estimatedPlatformShortLabel(for: .iphone, languageCode: "pt"))
        XCTAssertEqual(WidgetPresentationFormatter.formattedJitter(nil), "—")
        XCTAssertEqual(WidgetPresentationFormatter.formattedJitter(2.4), "2ms")
        XCTAssertEqual(WidgetPresentationFormatter.formattedPacketLoss(0.0), "0%")
        XCTAssertEqual(WidgetPresentationFormatter.formattedPacketLoss(1.5), "1.5%")
        let clock = WidgetPresentationFormatter.formattedClockTime(
            Date(timeIntervalSince1970: 1_700_000_000),
            locale: Locale(identifier: "pt-BR"),
            timeZone: TimeZone(secondsFromGMT: -3 * 3600)!
        )
        XCTAssertEqual(clock, "19:13")
    }
}
