import XCTest
@testable import NolaggyInfrastructure
@testable import NolaggyDomain

final class NWConnectionMeasurementTransportTests: XCTestCase {
    func testAcceptsOnlyTheExactEchoBeforeItsIndividualTimeout() {
        let payload = Data(repeating: 7, count: 33)
        let ledger = ProbeLedger(probes: [(sequence: 0, payload: payload)])
        ledger.register(sequence: 0, payload: payload, sentAt: 1_000_000_000)

        XCTAssertEqual(
            ledger.accept(response: payload, receivedAt: 1_125_000_000),
            ProbeSample(sequence: 0, roundTripMilliseconds: 125, outcome: .received)
        )

        XCTAssertEqual(
            ledger.finish(at: 17_000_000_000),
            [ProbeSample(sequence: 0, roundTripMilliseconds: 125, outcome: .received)]
        )
    }

    func testRejectsDifferentDuplicateAndLateResponsesWithoutTurningThemIntoSuccess() {
        let payload = Data(repeating: 7, count: 33)
        let differentPayload = Data(repeating: 8, count: 33)
        let ledger = ProbeLedger(probes: [(sequence: 0, payload: payload)])
        ledger.register(sequence: 0, payload: payload, sentAt: 1_000_000_000)

        XCTAssertNil(ledger.accept(response: differentPayload, receivedAt: 1_100_000_000))
        XCTAssertNil(ledger.accept(response: payload, receivedAt: 3_000_000_000))

        let samples = ledger.finish(at: 17_000_000_000)
        XCTAssertEqual(samples.filter { $0.outcome == .received }.count, 0)
        XCTAssertEqual(samples.filter { $0.outcome == .timeout }.count, 1)
        XCTAssertEqual(samples.filter { $0.outcome == .invalidResponse }.count, 2)
    }

    func testLedgerExpiresProbeOnlyOnceAndRejectsLateResponses() {
        let payload = Data(repeating: 7, count: 33)
        let ledger = ProbeLedger(probes: [(sequence: 0, payload: payload)])
        let sentAt: UInt64 = 1_000_000_000
        ledger.register(sequence: 0, payload: payload, sentAt: sentAt)

        let timeoutNanos = UInt64(ProbeAcceptancePolicy.timeoutSeconds * 1_000_000_000)

        // Antes do prazo de 2 s: nenhum timeout
        let beforeTimeout = ledger.expireTimeouts(at: sentAt + timeoutNanos - 1)
        XCTAssertTrue(beforeTimeout.isEmpty)

        // Ao atingir o prazo: emite timeout uma vez
        let atTimeout = ledger.expireTimeouts(at: sentAt + timeoutNanos)
        XCTAssertEqual(atTimeout, [ProbeSample(sequence: 0, outcome: .timeout)])

        // Chamada posterior: não emite novamente (vence uma vez só)
        let afterTimeout = ledger.expireTimeouts(at: sentAt + timeoutNanos + 500_000_000)
        XCTAssertTrue(afterTimeout.isEmpty)

        // Resposta tardia chegando após timeout: rejeitada
        XCTAssertNil(ledger.accept(response: payload, receivedAt: sentAt + timeoutNanos + 100_000_000))

        // O resultado final finish mantém o timeout emitido
        let finalSamples = ledger.finish(at: sentAt + UInt64(ProbeAcceptancePolicy.closureSeconds * 1_000_000_000))
        XCTAssertEqual(finalSamples.filter { $0.sequence == 0 }, [ProbeSample(sequence: 0, outcome: .timeout)])
    }

    func testTransportErrorDoesNotBecomeAValidResponse() {
        let payload = Data(repeating: 7, count: 33)
        let ledger = ProbeLedger(probes: [(sequence: 0, payload: payload)])
        ledger.register(sequence: 0, payload: payload, sentAt: 1_000_000_000)
        ledger.markTransportError(sequence: 0)

        XCTAssertEqual(
            ledger.finish(at: 17_000_000_000),
            [ProbeSample(sequence: 0, outcome: .transportError)]
        )
    }

    func testFinalSamplesUseSendingSequenceWhenCorrelatedResponsesArriveOutOfOrder() {
        let first = Data(repeating: 1, count: 33)
        let second = Data(repeating: 2, count: 33)
        let ledger = ProbeLedger(probes: [
            (sequence: 0, payload: first),
            (sequence: 1, payload: second)
        ])
        ledger.register(sequence: 0, payload: first, sentAt: 1_000_000_000)
        ledger.register(sequence: 1, payload: second, sentAt: 1_000_000_000)

        XCTAssertEqual(
            ledger.accept(response: second, receivedAt: 1_050_000_000),
            ProbeSample(sequence: 1, roundTripMilliseconds: 50, outcome: .received)
        )
        XCTAssertEqual(
            ledger.accept(response: first, receivedAt: 1_100_000_000),
            ProbeSample(sequence: 0, roundTripMilliseconds: 100, outcome: .received)
        )

        XCTAssertEqual(
            ledger.finish(at: 17_000_000_000),
            [
                ProbeSample(sequence: 0, roundTripMilliseconds: 100, outcome: .received),
                ProbeSample(sequence: 1, roundTripMilliseconds: 50, outcome: .received)
            ]
        )
    }

    func testPlayFabPort3075AcceptsFlippedHeaderEcho() {
        let requestPayload = Data([0xFF, 0xFF] + Array(repeating: UInt8(5), count: 31))
        let validFlippedResponse = Data([0x00, 0x00] + Array(repeating: UInt8(5), count: 31))
        let unflippedResponse = requestPayload

        let ledger = ProbeLedger(probes: [(sequence: 0, payload: requestPayload)], protocolKind: .playFabQoS)
        ledger.register(sequence: 0, payload: requestPayload, sentAt: 1_000_000_000)

        // Exact reflection without flip is rejected as invalidResponse
        XCTAssertNil(ledger.accept(response: unflippedResponse, receivedAt: 1_040_000_000))

        // Flipped response is accepted
        XCTAssertEqual(
            ledger.accept(response: validFlippedResponse, receivedAt: 1_080_000_000),
            ProbeSample(sequence: 0, roundTripMilliseconds: 80, outcome: .received)
        )
    }

    func testSteamPort27015AcceptsA2SInfoResponse() {
        let requestPayload = SteamQueryA2SPayloadCodec.encodeAuthenticatedRequest(challengeToken: 0x1234_5678)
        let validInfoResponse = Data([0xFF, 0xFF, 0xFF, 0xFF, 0x49, 0x11, 0x54, 0x65, 0x73, 0x74, 0x00])
        let malformedResponse = Data([0xFF, 0xFF, 0xFF, 0xFF, 0x00])

        let ledger = ProbeLedger(probes: [(sequence: 0, payload: requestPayload)], protocolKind: .steamA2S)
        ledger.register(sequence: 0, payload: requestPayload, sentAt: 1_000_000_000)

        // Malformed response is rejected
        XCTAssertNil(ledger.accept(response: malformedResponse, receivedAt: 1_030_000_000))

        // Valid A2S_INFO response is accepted
        XCTAssertEqual(
            ledger.accept(response: validInfoResponse, receivedAt: 1_060_000_000),
            ProbeSample(sequence: 0, roundTripMilliseconds: 60, outcome: .received)
        )
    }

    func testProbeGenerationUsesTheDeclaredProtocolRatherThanThePort() throws {
        let gameLift = try NWConnectionMeasurementTransport.generateProbes(
            count: 1,
            protocolKind: .gameLiftPing
        )
        let playFab = try NWConnectionMeasurementTransport.generateProbes(
            count: 1,
            protocolKind: .playFabQoS
        )
        let steam = try NWConnectionMeasurementTransport.generateProbes(
            count: 1,
            protocolKind: .steamA2S
        )

        XCTAssertEqual(gameLift.probes[0].payload.prefix(5), Data([0x4E, 0x4C, 0x50, 0x47, 0x01]))
        XCTAssertEqual(playFab.probes[0].payload.prefix(2), Data([0xFF, 0xFF]))
        XCTAssertEqual(steam.probes[0].payload, SteamQueryA2SPayloadCodec.encodeInitialRequest())
    }

    // Decisão 185: na carga o total de envios é variável; o que não saiu não vira perda.
    func testLoadPhaseLedgerIgnoresProbesThatWereNeverSent() {
        let payload = Data(repeating: 7, count: 33)
        let ledger = ProbeLedger(probes: (0..<5).map { (sequence: $0, payload: payload) })
        ledger.register(sequence: 0, payload: payload, sentAt: 1_000_000_000)
        XCTAssertNotNil(ledger.accept(response: payload, receivedAt: 1_010_000_000))

        XCTAssertFalse(ledger.isAllResolved())
        XCTAssertTrue(ledger.isAllResolved(onlySent: true))
        XCTAssertEqual(ledger.finish(at: 2_000_000_000, onlySent: true).map(\.sequence), [0])
    }
}
