package com.lagcheck.enginehost

import com.lagcheck.desktop.location.ApproxLocation
import com.lagcheck.desktop.location.IpLocationClient
import com.lagcheck.domain.catalog.RegionArea
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

/** Localização aproximada apenas em memória (Decisão 177), sempre condicionada a `approximateLocationEnabled`. */
internal class LocationBridge(
    private val settings: SettingsBridge,
    private val client: IpLocationClient,
    private val ioDispatcher: CoroutineDispatcher,
) {
    fun cached(): ApproxLocation? = if (settings.locationEnabled()) client.cached() else null

    fun refresh(): ApproxLocation? = if (settings.locationEnabled()) client.fetch() else null

    fun clear() {
        client.clearCache()
    }

    suspend fun nearArea(): String? {
        if (!settings.locationEnabled()) return null
        val loc = cached() ?: withContext(ioDispatcher) { refresh() } ?: return null
        return RegionArea.near(loc.lat, loc.lon)
    }

    fun responseJson(requestId: String?, value: ApproxLocation?, version: ProtocolVersion): JsonObject =
        HostJson.message("location", requestId) {
            put("enabled", settings.locationEnabled())
            value?.let { loc ->
                when (version) {
                    ProtocolVersion.V1 -> {
                        put("city", loc.city ?: "")
                        put("country", loc.country ?: "")
                    }
                    ProtocolVersion.V2 -> {
                        loc.city?.takeIf { it.isNotBlank() }?.let { put("city", it) }
                        loc.country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
                    }
                }
                put("latitude", loc.lat)
                put("longitude", loc.lon)
            }
        }
}
