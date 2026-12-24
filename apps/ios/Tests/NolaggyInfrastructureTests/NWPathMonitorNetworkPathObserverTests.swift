import XCTest
@testable import NolaggyInfrastructure

final class NWPathMonitorNetworkPathObserverTests: XCTestCase {
    private let wifi = NetworkPathSnapshot(isConnected: true, primaryInterface: .wifi, ipv4Gateways: ["192.168.0.1"])

    func testFirstSnapshotEstablishesBaselineWithoutInvalidatingSession() {
        let detector = NetworkPathChangeDetector()

        XCTAssertFalse(detector.register(wifi))
        XCTAssertFalse(detector.register(wifi))
    }

    func testInterfaceConnectionOrGatewayChangeIsAnotherNetwork() {
        let detector = NetworkPathChangeDetector()
        _ = detector.register(wifi)

        XCTAssertTrue(detector.register(NetworkPathSnapshot(isConnected: true, primaryInterface: .cellular)))
        XCTAssertTrue(detector.register(NetworkPathSnapshot(isConnected: false, primaryInterface: nil)))
        XCTAssertTrue(detector.register(NetworkPathSnapshot(isConnected: true, primaryInterface: .wifi, ipv4Gateways: ["10.0.0.1"])))
    }

    func testReturningToTheSameNetworkClearsTheChange() {
        let detector = NetworkPathChangeDetector()
        _ = detector.register(wifi)
        _ = detector.register(NetworkPathSnapshot(isConnected: false, primaryInterface: nil))

        XCTAssertFalse(detector.register(wifi))
    }

    func testMissingGatewayIsNotAChange() {
        let detector = NetworkPathChangeDetector()
        _ = detector.register(wifi)

        XCTAssertFalse(detector.register(NetworkPathSnapshot(isConnected: true, primaryInterface: .wifi)))
    }
}

final class VPNInterfaceDetectorTests: XCTestCase {
    func testOnlyTunnelInTheSystemConfigurationCountsAsVPN() {
        XCTAssertFalse(DarwinVPNInterfaceDetector.containsTunnel([]))
        XCTAssertFalse(DarwinVPNInterfaceDetector.containsTunnel(["en0", "pdp_ip0", "awdl0"]))
        XCTAssertTrue(DarwinVPNInterfaceDetector.containsTunnel(["en0", "utun4"]))
        XCTAssertTrue(DarwinVPNInterfaceDetector.containsTunnel(["ipsec0"]))
    }
}
