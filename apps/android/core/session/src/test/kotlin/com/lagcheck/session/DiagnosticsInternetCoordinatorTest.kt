package com.lagcheck.session

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.rules.RegionalPreReadSample
import com.lagcheck.network.diagnostics.DiagnosticsInternetPresets
import kotlinx.coroutines.runBlocking
import org.junit.Test

class DiagnosticsInternetCoordinatorTest {

    @Test
    fun `resolveClosestRegion picks lowest latency region via RegionalPreReadCoordinator`() = runBlocking {
        val collector = object : RegionalPreReadCollecting {
            override suspend fun collect(candidate: com.lagcheck.session.ResolvedCandidate): List<RegionalPreReadSample> {
                val rtt = when (candidate.regionId) {
                    "sa-east-1" -> 42.0
                    "us-east-1" -> 18.0
                    "eu-central-1" -> 165.0
                    else -> 240.0
                }
                return List(3) { RegionalPreReadSample(ProbeOutcome.RECEIVED, rtt) }
            }
        }
        val coordinator = DiagnosticsInternetCoordinator(
            preReadCoordinator = RegionalPreReadCoordinator(collector)
        )

        val chosen = coordinator.resolveClosestRegion(DiagnosticsInternetPresets.FIXED_REGION_IDS)
        assertThat(chosen).isEqualTo("us-east-1")
    }

    @Test
    fun `resolveClosestRegion falls back to sa-east-1 when pre-read is inconclusive`() = runBlocking {
        val collector = object : RegionalPreReadCollecting {
            override suspend fun collect(candidate: com.lagcheck.session.ResolvedCandidate): List<RegionalPreReadSample> =
                List(3) { RegionalPreReadSample(ProbeOutcome.TIMEOUT, null) }
        }
        val coordinator = DiagnosticsInternetCoordinator(
            preReadCoordinator = RegionalPreReadCoordinator(collector)
        )

        val chosen = coordinator.resolveClosestRegion(DiagnosticsInternetPresets.FIXED_REGION_IDS)
        assertThat(chosen).isEqualTo("sa-east-1")
    }
}
