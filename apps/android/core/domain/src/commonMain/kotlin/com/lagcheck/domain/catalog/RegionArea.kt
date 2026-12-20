package com.lagcheck.domain.catalog

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Um continente do seletor e as regiões dele que estão disponíveis. */
@Serializable
data class RegionGroup(val area: String, val name: String, val regionIds: List<String>)

/**
 * Decisão 177: continente de cada ponto de medição. Agrupa o seletor de região e diz se a pessoa está onde o jogo
 * tem servidor conhecido. As coordenadas são as mesmas do mapa de medição.
 */
object RegionArea {
    /** Ordem em que os continentes aparecem no seletor. */
    val ORDER = listOf("sa", "na", "eu", "asia", "me", "af", "oce")

    private val coordinates = mapOf(
        "sa-east-1" to (-23.55 to -46.63), "us-east-1" to (38.95 to -77.45), "us-east-2" to (39.96 to -83.00),
        "us-west-1" to (37.34 to -121.89), "us-west-2" to (45.52 to -122.68), "ca-central-1" to (45.42 to -75.70),
        "eu-central-1" to (50.11 to 8.68), "eu-west-1" to (53.35 to -6.26), "eu-west-2" to (51.51 to -0.13),
        "eu-west-3" to (48.86 to 2.35), "eu-north-1" to (59.33 to 18.07), "eu-south-1" to (45.46 to 9.19),
        "ap-northeast-1" to (35.68 to 139.69), "ap-northeast-2" to (37.57 to 126.98),
        "ap-northeast-3" to (34.69 to 135.50), "ap-southeast-1" to (1.35 to 103.82),
        "ap-southeast-2" to (-33.87 to 151.21), "ap-south-1" to (19.08 to 72.88), "ap-east-1" to (22.32 to 114.17),
        "me-south-1" to (26.22 to 50.59), "af-south-1" to (-33.92 to 18.42)
    )

    fun of(regionId: String): String = when {
        regionId.startsWith("sa-") -> "sa"
        regionId.startsWith("us-") || regionId.startsWith("ca-") || regionId.startsWith("mx-") -> "na"
        regionId.startsWith("eu-") -> "eu"
        regionId.startsWith("me-") || regionId.startsWith("il-") -> "me"
        regionId.startsWith("af-") -> "af"
        regionId == "ap-southeast-2" || regionId == "ap-southeast-4" || regionId == "ap-southeast-6" -> "oce"
        else -> "asia"
    }

    fun name(area: String, language: String): String {
        val names = when (area) {
            "sa" -> Triple("América do Sul", "South America", "Sudamérica")
            "na" -> Triple("América do Norte", "North America", "Norteamérica")
            "eu" -> Triple("Europa", "Europe", "Europa")
            "asia" -> Triple("Ásia", "Asia", "Asia")
            "me" -> Triple("Oriente Médio", "Middle East", "Oriente Medio")
            "af" -> Triple("África", "Africa", "África")
            else -> Triple("Oceania", "Oceania", "Oceanía")
        }
        return when {
            language.startsWith("pt", ignoreCase = true) -> names.first
            language.startsWith("es", ignoreCase = true) -> names.third
            else -> names.second
        }
    }

    /** Regiões agrupadas por continente, na ordem do seletor e sem continente vazio. */
    fun group(regionIds: List<String>, language: String): List<RegionGroup> = ORDER.mapNotNull { area ->
        regionIds.filter { of(it) == area }.takeIf { it.isNotEmpty() }?.let { RegionGroup(area, name(area, language), it) }
    }

    /** Continente do ponto de medição mais próximo da posição aproximada. */
    fun near(lat: Double, lon: Double): String = of(coordinates.minBy { (_, point) -> distance(lat, lon, point) }.key)

    /** Coordenadas (latitude, longitude) do ponto de medição homologado. */
    fun coordinatesOf(regionId: String): Pair<Double, Double>? = coordinates[regionId]

    private fun distance(lat: Double, lon: Double, point: Pair<Double, Double>): Double {
        fun rad(degrees: Double) = degrees * PI / 180
        val a = sin(rad(point.first - lat) / 2).pow(2) +
            cos(rad(lat)) * cos(rad(point.first)) * sin(rad(point.second - lon) / 2).pow(2)
        return asin(sqrt(a))
    }
}
