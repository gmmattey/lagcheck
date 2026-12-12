package com.lagcheck.domain.rules

import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.ProbeSample
import com.lagcheck.engine.LagCheckEngine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiagnosticsReadingTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun completedReadingWithTenOrMoreSamplesComputesAllMetricsWithoutScoreOrVerdict() {
        val rtts = listOf(10.0, 14.0, 12.0, 18.0, 16.0, 20.0, 22.0, 26.0, 24.0, 30.0)
        val samples = rtts.mapIndexed { idx, rtt ->
            ProbeSample(sequence = idx, roundTripMilliseconds = rtt, outcome = ProbeOutcome.RECEIVED)
        } + listOf(
            ProbeSample(sequence = 10, roundTripMilliseconds = null, outcome = ProbeOutcome.TIMEOUT),
            ProbeSample(sequence = 11, roundTripMilliseconds = null, outcome = ProbeOutcome.TRANSPORT_ERROR)
        )

        val result = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_STEAM_A2S, samples)

        assertEquals("diagnostics-reading-v1", result.ruleVersion)
        assertEquals(DiagnosticsProtocol.UDP_STEAM_A2S, result.protocol)
        assertEquals(DiagnosticsReadingStatus.COMPLETED, result.status)
        assertEquals(12, result.plannedCount)
        assertEquals(10, result.validCount)
        assertEquals(2, result.failureCount)
        assertEquals(1, result.timeoutCount)
        assertEquals(1, result.transportErrorCount)
        assertEquals(0, result.invalidResponseCount)
        assertEquals(10.0, result.minMs!!, 1e-9)
        assertEquals(30.0, result.maxMs!!, 1e-9)
        assertEquals(19.0, result.p50Ms!!, 1e-9)
        // Sorted[8]=26.0, Sorted[9]=30.0, pos=9*0.95=8.55 -> 26.0 + 4.0*0.55 = 28.2
        assertEquals(28.2, result.p95Ms!!, 1e-9)
        // |14-10|+|12-14|+|18-12|+|16-18|+|20-16|+|22-20|+|26-22|+|24-26|+|30-24| = 32 / 9
        assertEquals(32.0 / 9.0, result.jitterMs!!, 1e-9)
        assertEquals(2.0 / 12.0 * 100.0, result.packetLossPercentage!!, 1e-9)
        assertEquals("mean_adjacent_rtt_diff_ms", result.jitterFormula)
        assertEquals(10, result.p95MinSamples)

        val samplesJson = samples.joinToString(",") { sample ->
            val rttPart = sample.roundTripMilliseconds?.let { ""","rttMs":$it""" } ?: ""
            """{"sequence":${sample.sequence},"outcome":"${sample.outcome.name}"$rttPart}"""
        }
        val responseJson = LagCheckEngine.diagnosticsReading(
            """{"protocol":"UDP_STEAM_A2S","samples":[$samplesJson]}"""
        )
        assertFalse(responseJson.contains("\"score\""), responseJson)
        assertFalse(responseJson.contains("\"verdict\""), responseJson)

        val obj = json.parseToJsonElement(responseJson).jsonObject
        assertEquals("diagnostics-reading-v1", obj["ruleVersion"]?.jsonPrimitive?.content)
        assertEquals("COMPLETED", obj["status"]?.jsonPrimitive?.content)
        assertEquals(10, obj["validCount"]?.jsonPrimitive?.int)
        assertEquals(28.2, obj["p95Ms"]?.jsonPrimitive?.doubleOrNull!!, 1e-9)
    }

    @Test
    fun readingBetweenThreeAndNineSamplesKeepsP95Null() {
        val threeSamples = listOf(10.0, 20.0, 14.0).mapIndexed { idx, rtt ->
            ProbeSample(sequence = idx, roundTripMilliseconds = rtt, outcome = ProbeOutcome.RECEIVED)
        }
        val threeResult = DiagnosticsReading.evaluate(DiagnosticsProtocol.TCP_CONNECT, threeSamples)
        assertEquals(DiagnosticsReadingStatus.COMPLETED, threeResult.status)
        assertEquals(14.0, threeResult.p50Ms!!, 1e-9)
        assertEquals(10.0, threeResult.minMs!!, 1e-9)
        assertEquals(20.0, threeResult.maxMs!!, 1e-9)
        assertEquals(8.0, threeResult.jitterMs!!, 1e-9)
        assertNull(threeResult.p95Ms)

        val nineSamples = (1..9).map { idx ->
            ProbeSample(sequence = idx, roundTripMilliseconds = idx * 5.0, outcome = ProbeOutcome.RECEIVED)
        }
        val nineResult = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_GAMELIFT, nineSamples)
        assertEquals(DiagnosticsReadingStatus.COMPLETED, nineResult.status)
        assertNotNull(nineResult.p50Ms)
        assertNotNull(nineResult.jitterMs)
        assertNull(nineResult.p95Ms)
    }

    @Test
    fun readingWithOneOrTwoSamplesIsInsufficientSamples() {
        val oneSample = listOf(
            ProbeSample(sequence = 0, roundTripMilliseconds = 15.0, outcome = ProbeOutcome.RECEIVED),
            ProbeSample(sequence = 1, roundTripMilliseconds = null, outcome = ProbeOutcome.TIMEOUT)
        )
        val oneResult = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_DNS_LOCAL, oneSample)
        assertEquals(DiagnosticsReadingStatus.INSUFFICIENT_SAMPLES, oneResult.status)
        assertEquals(15.0, oneResult.p50Ms!!, 1e-9)
        assertEquals(15.0, oneResult.minMs!!, 1e-9)
        assertEquals(15.0, oneResult.maxMs!!, 1e-9)
        assertNull(oneResult.jitterMs)
        assertNull(oneResult.p95Ms)
        assertEquals(50.0, oneResult.packetLossPercentage!!, 1e-9)

        val twoSamples = listOf(
            ProbeSample(sequence = 0, roundTripMilliseconds = 12.0, outcome = ProbeOutcome.RECEIVED),
            ProbeSample(sequence = 1, roundTripMilliseconds = 18.0, outcome = ProbeOutcome.RECEIVED)
        )
        val twoResult = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_DNS_LOCAL, twoSamples)
        assertEquals(DiagnosticsReadingStatus.INSUFFICIENT_SAMPLES, twoResult.status)
        assertEquals(6.0, twoResult.jitterMs!!, 1e-9)
        assertNull(twoResult.p95Ms)
    }

    @Test
    fun zeroResponsesAndZeroPlannedSamplesReportNoResponseAndUnobservable() {
        val noResponseSamples = listOf(
            ProbeSample(sequence = 0, outcome = ProbeOutcome.TIMEOUT),
            ProbeSample(sequence = 1, outcome = ProbeOutcome.TRANSPORT_ERROR),
            ProbeSample(sequence = 2, outcome = ProbeOutcome.INVALID_RESPONSE)
        )
        val noResponse = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_STEAM_A2S, noResponseSamples)
        assertEquals(DiagnosticsReadingStatus.NO_RESPONSE, noResponse.status)
        assertEquals(3, noResponse.plannedCount)
        assertEquals(0, noResponse.validCount)
        assertEquals(3, noResponse.failureCount)
        assertEquals(1, noResponse.timeoutCount)
        assertEquals(1, noResponse.transportErrorCount)
        assertEquals(1, noResponse.invalidResponseCount)
        assertNull(noResponse.p50Ms)
        assertNull(noResponse.p95Ms)
        assertNull(noResponse.minMs)
        assertNull(noResponse.maxMs)
        assertNull(noResponse.jitterMs)
        assertEquals(100.0, noResponse.packetLossPercentage!!, 1e-9)

        val unobservable = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_GAMELIFT, emptyList())
        assertEquals(DiagnosticsReadingStatus.UNOBSERVABLE, unobservable.status)
        assertEquals(0, unobservable.plannedCount)
        assertEquals(0, unobservable.validCount)
        assertEquals(0, unobservable.failureCount)
        assertNull(unobservable.p50Ms)
        assertNull(unobservable.p95Ms)
        assertNull(unobservable.minMs)
        assertNull(unobservable.maxMs)
        assertNull(unobservable.jitterMs)
        assertNull(unobservable.packetLossPercentage)
    }

    @Test
    fun invalidSamplesAreDiscardedAndJitterUsesSequenceOrder() {
        val samples = listOf(
            ProbeSample(sequence = 2, roundTripMilliseconds = 30.0, outcome = ProbeOutcome.RECEIVED),
            ProbeSample(sequence = 4, roundTripMilliseconds = Double.NaN, outcome = ProbeOutcome.RECEIVED),
            ProbeSample(sequence = 0, roundTripMilliseconds = 10.0, outcome = ProbeOutcome.RECEIVED),
            ProbeSample(sequence = 5, roundTripMilliseconds = -1.0, outcome = ProbeOutcome.RECEIVED),
            ProbeSample(sequence = 6, roundTripMilliseconds = Double.POSITIVE_INFINITY, outcome = ProbeOutcome.RECEIVED),
            ProbeSample(sequence = 7, roundTripMilliseconds = null, outcome = ProbeOutcome.RECEIVED),
            ProbeSample(sequence = 3, roundTripMilliseconds = 15.0, outcome = ProbeOutcome.INVALID_RESPONSE),
            ProbeSample(sequence = 1, roundTripMilliseconds = 20.0, outcome = ProbeOutcome.RECEIVED)
        )

        val result = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_GAMELIFT, samples)

        assertEquals(DiagnosticsReadingStatus.COMPLETED, result.status)
        assertEquals(8, result.plannedCount)
        assertEquals(3, result.validCount)
        assertEquals(5, result.failureCount)
        assertEquals(5, result.invalidResponseCount)
        assertEquals(10.0, result.minMs!!, 1e-9)
        assertEquals(30.0, result.maxMs!!, 1e-9)
        assertEquals(20.0, result.p50Ms!!, 1e-9)
        // Ordenado por sequence: [10.0, 20.0, 30.0] -> (|20-10| + |30-20|) / 2 = 10.0
        assertEquals(10.0, result.jitterMs!!, 1e-9)
        assertEquals(62.5, result.packetLossPercentage!!, 1e-9)
    }

    @Test
    fun supportsAllFourDiagnosticsProtocolsViaDomainAndEngine() {
        for (protocol in DiagnosticsProtocol.entries) {
            val samples = listOf(
                ProbeSample(0, 12.0, ProbeOutcome.RECEIVED),
                ProbeSample(1, 14.0, ProbeOutcome.RECEIVED),
                ProbeSample(2, 16.0, ProbeOutcome.RECEIVED)
            )
            val direct = DiagnosticsReading.evaluate(protocol, samples)
            assertEquals(protocol, direct.protocol)
            assertEquals(DiagnosticsReadingStatus.COMPLETED, direct.status)

            val engineJson = LagCheckEngine.diagnosticsReading(
                """{"protocol":"${protocol.name}","samples":[{"sequence":0,"outcome":"RECEIVED","rttMs":12.0},{"sequence":1,"outcome":"RECEIVED","rttMs":14.0},{"sequence":2,"outcome":"RECEIVED","rttMs":16.0}]}"""
            )
            assertTrue(engineJson.contains(""""protocol":"${protocol.name}""""), engineJson)
            assertTrue(engineJson.contains(""""status":"COMPLETED""""), engineJson)
        }

        val malformed = LagCheckEngine.diagnosticsReading("invalid json")
        assertTrue(malformed.contains("\"error\""), malformed)
    }

    @Test
    fun targetValidatorCoversIpv4Ipv6HostnamePortsAndEngineIntegration() {
        // IPv4 válidos
        val ipv4 = DiagnosticsTargetValidator.validate("  1.1.1.1  ", "53")
        assertTrue(ipv4.valid)
        assertEquals(DiagnosticsTarget("1.1.1.1", 53, DiagnosticsHostKind.IPV4), ipv4.target)
        assertNull(ipv4.error)

        val ipv4Inline = DiagnosticsTargetValidator.validate("192.168.0.1:27015", null)
        assertTrue(ipv4Inline.valid)
        assertEquals(DiagnosticsTarget("192.168.0.1", 27015, DiagnosticsHostKind.IPV4), ipv4Inline.target)

        // IPv4 inválidos e 0.0.0.0
        assertEquals(DiagnosticsTargetError.UNSPECIFIED_HOST, DiagnosticsTargetValidator.validate("0.0.0.0", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("999.1.1.1", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("192.168.1", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("01.2.3.4", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("1234", "443").error)

        // IPv6 válidos e inválidos
        val ipv6Bare = DiagnosticsTargetValidator.validate("2001:DB8::1", "443")
        assertTrue(ipv6Bare.valid)
        assertEquals(DiagnosticsTarget("2001:db8::1", 443, DiagnosticsHostKind.IPV6), ipv6Bare.target)

        val ipv6Bracketed = DiagnosticsTargetValidator.validate("[2001:DB8::1]:443", null)
        assertTrue(ipv6Bracketed.valid)
        assertEquals(DiagnosticsTarget("2001:db8::1", 443, DiagnosticsHostKind.IPV6), ipv6Bracketed.target)

        val ipv6Mapped = DiagnosticsTargetValidator.validate("::FFFF:192.0.2.128", null, defaultPort = 443)
        assertTrue(ipv6Mapped.valid)
        assertEquals(DiagnosticsTarget("::ffff:192.0.2.128", 443, DiagnosticsHostKind.IPV6), ipv6Mapped.target)

        assertEquals(DiagnosticsTargetError.UNSPECIFIED_HOST, DiagnosticsTargetValidator.validate("::", "443").error)
        assertEquals(DiagnosticsTargetError.UNSPECIFIED_HOST, DiagnosticsTargetValidator.validate("0:0:0:0:0:0:0:0", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("fe80::1%en0", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("2001:db8::1::2", "443").error)

        // Hostnames válidos e inválidos
        val host = DiagnosticsTargetValidator.validate("Play.Example.COM.", null, defaultPort = 27015)
        assertTrue(host.valid)
        assertEquals(DiagnosticsTarget("play.example.com", 27015, DiagnosticsHostKind.HOSTNAME), host.target)

        assertEquals(DiagnosticsTargetError.EMPTY_HOST, DiagnosticsTargetValidator.validate("   ", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("https://play.example.com", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("play.example.com/path", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("play. example.com", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("user@play.example.com", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("play.example.com?a=1", "443").error)
        assertEquals(DiagnosticsTargetError.INVALID_HOST, DiagnosticsTargetValidator.validate("play.example.com#frag", "443").error)

        // Portas válidas, limites e inválidas
        assertEquals(1, DiagnosticsTargetValidator.validate("play.example.com", "1").target?.port)
        assertEquals(65535, DiagnosticsTargetValidator.validate("play.example.com", "65535").target?.port)
        assertEquals(443, DiagnosticsTargetValidator.validate("play.example.com:443", "443").target?.port)
        assertEquals(DiagnosticsTargetError.INVALID_PORT, DiagnosticsTargetValidator.validate("play.example.com", "0").error)
        assertEquals(DiagnosticsTargetError.INVALID_PORT, DiagnosticsTargetValidator.validate("play.example.com", "65536").error)
        assertEquals(DiagnosticsTargetError.INVALID_PORT, DiagnosticsTargetValidator.validate("play.example.com", "abc").error)
        assertEquals(DiagnosticsTargetError.INVALID_PORT, DiagnosticsTargetValidator.validate("play.example.com", "-1").error)
        assertEquals(DiagnosticsTargetError.INVALID_PORT, DiagnosticsTargetValidator.validate("play.example.com", "+443").error)
        assertEquals(DiagnosticsTargetError.INVALID_PORT, DiagnosticsTargetValidator.validate("play.example.com", null, defaultPort = null).error)
        assertEquals(DiagnosticsTargetError.INVALID_PORT, DiagnosticsTargetValidator.validate("play.example.com:443", "80").error)

        // Integração via LagCheckEngine
        val validEngine = LagCheckEngine.validateDiagnosticsTarget("""{"host":"[2001:DB8::1]:443"}""")
        assertTrue(validEngine.contains(""""valid":true"""), validEngine)
        assertTrue(validEngine.contains(""""host":"2001:db8::1""""), validEngine)
        assertTrue(validEngine.contains(""""port":443"""), validEngine)
        assertTrue(validEngine.contains(""""kind":"IPV6""""), validEngine)

        val invalidEngine = LagCheckEngine.validateDiagnosticsTarget("""{"host":"0.0.0.0","port":"443"}""")
        assertTrue(invalidEngine.contains(""""valid":false"""), invalidEngine)
        assertTrue(invalidEngine.contains(""""error":"UNSPECIFIED_HOST""""), invalidEngine)

        val malformedEngine = LagCheckEngine.validateDiagnosticsTarget("not json")
        assertTrue(malformedEngine.contains(""""error""""), malformedEngine)
    }
}
