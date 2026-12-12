package com.lagcheck.catalog

/** Regiões GameLift homologadas (espelho de `GlobalProbeRegistry.allowedRegionIDs` do iOS). */
object GlobalProbeRegions {
    val allowedRegionIds: Set<String> = setOf(
        "sa-east-1", "us-east-1", "us-east-2", "us-west-1", "us-west-2", "ca-central-1",
        "eu-central-1", "eu-west-1", "eu-west-2", "eu-west-3", "eu-north-1", "eu-south-1",
        "ap-northeast-1", "ap-northeast-2", "ap-northeast-3", "ap-southeast-1", "ap-southeast-2",
        "ap-south-1", "ap-east-1", "me-south-1", "af-south-1"
    )

    /** Nomes das cidades (espelho do `GlobalProbeRegistry` do iOS): pt, en, es. */
    private val names: Map<String, Triple<String, String, String>> = mapOf(
        "sa-east-1" to Triple("São Paulo", "São Paulo", "São Paulo"),
        "us-east-1" to Triple("Virgínia do Norte", "N. Virginia", "Virginia del Norte"),
        "us-east-2" to Triple("Ohio", "Ohio", "Ohio"),
        "us-west-1" to Triple("Norte da Califórnia", "N. California", "Norte de California"),
        "us-west-2" to Triple("Oregon", "Oregon", "Oregón"),
        "ca-central-1" to Triple("Canadá Central", "Central Canada", "Canadá Central"),
        "eu-central-1" to Triple("Frankfurt", "Frankfurt", "Fráncfort"),
        "eu-west-1" to Triple("Irlanda", "Ireland", "Irlanda"),
        "eu-west-2" to Triple("Londres", "London", "Londres"),
        "eu-west-3" to Triple("Paris", "Paris", "París"),
        "eu-north-1" to Triple("Estocolmo", "Stockholm", "Estocolmo"),
        "eu-south-1" to Triple("Milão", "Milan", "Milán"),
        "ap-northeast-1" to Triple("Tóquio", "Tokyo", "Tokio"),
        "ap-northeast-2" to Triple("Seul", "Seoul", "Seúl"),
        "ap-northeast-3" to Triple("Osaka", "Osaka", "Osaka"),
        "ap-southeast-1" to Triple("Cingapura", "Singapore", "Singapur"),
        "ap-southeast-2" to Triple("Sydney", "Sydney", "Sídney"),
        "ap-south-1" to Triple("Mumbai", "Mumbai", "Mumbai"),
        "ap-east-1" to Triple("Hong Kong", "Hong Kong", "Hong Kong"),
        "me-south-1" to Triple("Bahrein", "Bahrain", "Baréin"),
        "af-south-1" to Triple("Cidade do Cabo", "Cape Town", "Ciudad del Cabo")
    )

    fun label(regionId: String, language: String): String {
        val (pt, en, es) = names[regionId] ?: return regionId
        return when {
            language.startsWith("pt", ignoreCase = true) -> pt
            language.startsWith("es", ignoreCase = true) -> es
            else -> en
        }
    }
}
