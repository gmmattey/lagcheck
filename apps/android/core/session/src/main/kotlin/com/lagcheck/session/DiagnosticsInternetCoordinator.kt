package com.lagcheck.session

import com.lagcheck.catalog.GameContext
import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.domain.model.MeasurementConfidence
import com.lagcheck.catalog.MeasurementStrategy
import com.lagcheck.catalog.ResolvedMeasurementContext
import com.lagcheck.domain.model.QualityProfileId
import com.lagcheck.domain.rules.DiagnosticsReadingResult
import com.lagcheck.domain.rules.RegionalSelectionDecision
import com.lagcheck.domain.rules.RegionalSelectionSnapshot
import com.lagcheck.network.diagnostics.DiagnosticsInternetPresets
import com.lagcheck.network.diagnostics.DiagnosticsProber
import kotlinx.coroutines.CancellationException

data class InternetDiagnosticsResult(
    val regionId: String,
    val reading: DiagnosticsReadingResult
)

/**
 * Coordena os presets regionais de DX-03 (Internet):
 * - Quando `CLOSEST_OPTION_ID` ("Mais próxima") é escolhido, usa `RegionalPreReadCoordinator`
 *   nos presets ou beacons GameLift disponíveis para escolher a menor latência, com fallback para `sa-east-1`.
 * - Executa a medição final de 20 sondas UDP GameLift por `DiagnosticsProber`.
 */
class DiagnosticsInternetCoordinator(
    private val prober: DiagnosticsProber = DiagnosticsProber(),
    private val preReadCoordinator: RegionalPreReadCoordinator = RegionalPreReadCoordinator()
) {
    suspend fun resolveClosestRegion(
        candidateRegionIds: List<String> = DiagnosticsInternetPresets.FIXED_REGION_IDS
    ): String {
        val validIds = candidateRegionIds.filter { it in GlobalProbeRegions.allowedRegionIds }.distinct()
        if (validIds.isEmpty()) return DiagnosticsInternetPresets.FALLBACK_REGION_ID

        val context = GameContext.genericGaming()
        val catalogVersion = "diagnostics-presets-1"
        val candidates = validIds.map { regionId ->
            val destination = DiagnosticsInternetPresets.destinationForRegion(regionId)
            ResolvedCandidate(
                regionId = regionId,
                priority = 0,
                catalogVersion = catalogVersion,
                context = context,
                resolvedContext = ResolvedMeasurementContext(
                    context = context,
                    catalogVersion = catalogVersion,
                    profileId = QualityProfileId.CASUAL_REALTIME,
                    profileRuleVersion = "diagnostics-reading-v1",
                    regionId = regionId,
                    destination = destination,
                    strategy = MeasurementStrategy.GENERIC_REGION,
                    confidence = MeasurementConfidence.MEDIUM,
                    precisionKey = "diagnostics_internet"
                )
            )
        }
        val snapshot = RegionalSelectionSnapshot(
            catalogVersion = catalogVersion,
            context = context,
            candidates = candidates
        )
        return try {
            when (val decision = preReadCoordinator.select(snapshot, manualRegionId = null)) {
                is RegionalSelectionDecision.Selected -> decision.result.selected.regionId
                is RegionalSelectionDecision.Inconclusive -> DiagnosticsInternetPresets.FALLBACK_REGION_ID
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            DiagnosticsInternetPresets.FALLBACK_REGION_ID
        }
    }

    suspend fun probe(
        selectedRegionOrClosest: String?,
        availableRegionIds: List<String> = DiagnosticsInternetPresets.FIXED_REGION_IDS,
        onRegionResolved: (String) -> Unit = {},
        onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit = { _, _, _ -> }
    ): InternetDiagnosticsResult {
        val regionId = if (selectedRegionOrClosest == null || selectedRegionOrClosest == CLOSEST_OPTION_ID) {
            resolveClosestRegion(availableRegionIds)
        } else {
            selectedRegionOrClosest.takeIf { it in GlobalProbeRegions.allowedRegionIds }
                ?: DiagnosticsInternetPresets.FALLBACK_REGION_ID
        }
        onRegionResolved(regionId)
        val reading = prober.probeInternetRegion(regionId = regionId, onProgress = onProgress)
        return InternetDiagnosticsResult(regionId = regionId, reading = reading)
    }

    companion object {
        const val CLOSEST_OPTION_ID = "closest"
    }
}
