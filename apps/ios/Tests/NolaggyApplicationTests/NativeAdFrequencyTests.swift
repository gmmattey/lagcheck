import XCTest
@testable import NolaggyApplication

final class NativeAdFrequencyTests: XCTestCase {
    @MainActor
    func testPlacementWindowsAreIndependentAndRetriesDoNotPostponeExpiry() {
        let session = NativeAdFrequency()
        let start = ContinuousClock.now
        for position in NativeAdFrequency.Placement.allCases {
            XCTAssertTrue(session.claim(position, now: start))
            XCTAssertFalse(session.claim(position, now: start))
            XCTAssertFalse(session.claim(position, now: start.advanced(by: .milliseconds(299_999))))
            XCTAssertTrue(session.claim(position, now: start.advanced(by: .seconds(300))))
            XCTAssertFalse(session.claim(position, now: start.advanced(by: .seconds(301))))
        }
        XCTAssertTrue(NativeAdFrequency().claim(.home, now: start))
    }
}
