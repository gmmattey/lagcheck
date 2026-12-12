package com.lagcheck.catalog

import com.lagcheck.domain.catalog.CatalogPageV2
import com.lagcheck.domain.model.MeasurementConfidence
import com.lagcheck.domain.model.QualityProfileId
import com.lagcheck.domain.rules.QualityEvaluator
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Catálogo remoto v2 (Decisão 177) → o mesmo `CatalogPayload` que a medição já usa. Os pontos de medição passam pela
 * mesma trava do catálogo assinado: só GameLift nas regiões homologadas, para a rota nunca apontar para outro host.
 */
object LagcheckCatalogMapping {
    private const val REFERENCE_REGION = "sa-east-1"

    fun payload(page: CatalogPageV2): CatalogPayload {
        fun invalid(): Nothing = throw RemoteCatalogException(RemoteCatalogError.UNKNOWN_REGION)
        val regions = page.beacons.map { RemoteCatalogVerifier.decodeRegion(it as? JsonObject ?: invalid()) }
        if (!regions.all {
                it.id in GlobalProbeRegions.allowedRegionIds && it.probe.host == "gamelift-ping.${it.id}.api.aws" &&
                    it.probe.port == 7770 && it.probe.protocolKind == ProbeProtocolKind.GAMELIFT_PING
            }
        ) invalid()

        val profiles = page.profiles.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val version = (o["ruleVersion"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val profile = QualityProfileId.fromRaw(id) ?: return@mapNotNull null
            CatalogProfile(id, version).takeIf { QualityEvaluator.supports(profile, version) }
        }
        if (profiles.isEmpty()) throw RemoteCatalogException(RemoteCatalogError.UNKNOWN_PROFILE)

        return CatalogPayload(
            schemaVersion = RemoteCatalogVerifier.ROUTED_SCHEMA_VERSION,
            catalogVersion = "remote-${page.revision}",
            assetBaseUrl = null,
            profiles = profiles,
            regions = regions,
            games = page.games.map { game ->
                CatalogGame(
                    id = game.id,
                    name = game.name,
                    artwork = null,
                    rating = null,
                    contexts = listOf(
                        CatalogGameContext(
                            market = "BR",
                            platformKeys = game.platformKeys.toSet(),
                            profileId = game.profileIds.first(),
                            availableForMeasurement = true,
                            hasLegacyMeasurement = false,
                            routes = listOf(
                                CatalogRoute(
                                    id = "${game.id}-aws", kind = RouteKind.AWS_FALLBACK, status = RouteStatus.ACTIVE,
                                    regionId = REFERENCE_REGION, destination = null,
                                    strategy = MeasurementStrategy.GENERIC_REGION,
                                    confidence = MeasurementConfidence.MEDIUM, precisionKey = "regionalReference",
                                    validUntil = null, selectionMaxCandidates = null, candidates = null
                                )
                            ),
                            candidateProfileIds = game.profileIds
                        )
                    )
                )
            }
        )
    }
}
