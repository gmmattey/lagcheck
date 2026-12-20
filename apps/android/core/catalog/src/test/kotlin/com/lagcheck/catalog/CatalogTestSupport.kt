package com.lagcheck.catalog

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.time.Instant
import java.util.Base64

internal object CatalogTestSupport {
    /** Instante dentro da janela de validade do catálogo local v3. */
    val NOW: Instant = Instant.parse("2026-10-17T12:00:00Z")

    /**
     * Payload schema 3 sintético de teste (substitui a antiga cópia embarcada no desktop após a Decisão 193)
     * para validar o decodificador legado e a resolução de rotas sem depender de arquivo do Windows.
     */
    fun realEnvelopeBytes(): ByteArray {
        val regionOrder = listOf(
            "sa-east-1", "us-east-1", "us-east-2", "us-west-1", "us-west-2", "ca-central-1",
            "eu-central-1", "eu-west-1", "eu-west-2", "eu-west-3", "eu-north-1", "eu-south-1",
            "ap-northeast-1", "ap-northeast-2", "ap-northeast-3", "ap-southeast-1", "ap-southeast-2",
            "ap-south-1", "ap-east-1", "me-south-1", "af-south-1"
        )
        val regionsJson = regionOrder.joinToString(",") { defaultRegion(id = it) }

        fun bundledGame(id: String, name: String, platforms: String, profile: String): String {
            val owned = route(
                id = "$id-owned", kind = "gameOwned", status = "pending", region = "$id-br",
                strategy = "dedicatedServer", confidence = "high", precision = "dedicatedServer"
            )
            val aws = route(id = "$id-aws")
            return defaultGame(
                id = id,
                name = name,
                contexts = context(platforms = platforms, profile = profile, routes = "$owned,$aws")
            )
        }

        val mobileAndAll = """"iphone","android","playstation","xbox","pc","nintendo""""
        val mobileOnly = """"iphone","android""""
        val pcAndConsole = """"playstation","xbox","pc""""

        val namedGames = listOf(
            bundledGame("fortnite", "Fortnite", mobileAndAll, "BATTLE_ROYALE_COMPETITIVE"),
            bundledGame("valorant", "VALORANT", pcAndConsole, "BATTLE_ROYALE_COMPETITIVE"),
            bundledGame("roblox", "Roblox", """"iphone","android","pc"""", "CASUAL_REALTIME"),
            bundledGame("brawl-stars", "Brawl Stars", mobileOnly, "MOBILE_REALTIME"),
            bundledGame("call-of-duty-mobile", "COD Mobile", mobileOnly, "BATTLE_ROYALE_COMPETITIVE"),
            bundledGame("free-fire", "Free Fire", mobileOnly, "BATTLE_ROYALE_COMPETITIVE"),
            bundledGame("pubg-mobile", "PUBG Mobile", mobileOnly, "BATTLE_ROYALE_COMPETITIVE"),
            bundledGame("wild-rift", "Wild Rift", mobileOnly, "MOBILE_REALTIME"),
            bundledGame("minecraft", "Minecraft", mobileAndAll, "CASUAL_REALTIME"),
            bundledGame("blood-strike", "Blood Strike", """"iphone","android","pc"""", "BATTLE_ROYALE_COMPETITIVE"),
            bundledGame("rainbow-six-mobile", "Rainbow Six Mobile", mobileOnly, "BATTLE_ROYALE_COMPETITIVE"),
            bundledGame("rocket-league-sideswipe", "Rocket League Sideswipe", mobileOnly, "CASUAL_REALTIME"),
            bundledGame("clash-royale", "Clash Royale", mobileOnly, "MOBILE_REALTIME"),
            bundledGame("delta-force", "Delta Force", """"iphone","android","pc"""", "BATTLE_ROYALE_COMPETITIVE"),
            bundledGame("standoff-2", "Standoff 2", mobileOnly, "BATTLE_ROYALE_COMPETITIVE"),
        )
        val extraGames = (1..109).map { index ->
            bundledGame("sample-game-$index", "Sample Game $index", mobileOnly, "CASUAL_REALTIME")
        }
        return payload(
            games = (namedGames + extraGames).joinToString(","),
            regions = regionsJson,
            assetBase = "https://lagcheck.signallq.com/",
            catalogVersion = "v1-test-schema3"
        ).toByteArray(Charsets.UTF_8)
    }

    fun newKeyPair(): KeyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    fun rawPublicKeyBase64(kp: KeyPair): String =
        Base64.getEncoder().encodeToString(kp.public.encoded.takeLast(32).toByteArray())

    /** Assina um payload com chave de teste e monta o envelope (a chave real nunca está no repositório). */
    fun envelope(
        payloadJson: String,
        kp: KeyPair,
        schemaVersion: Int = 3,
        catalogVersion: String = "test-catalog",
        issuedAt: String = "2026-09-19T15:30:00Z",
        expiresAt: String = "2026-10-19T15:30:00Z",
        algorithm: String = "Ed25519"
    ): ByteArray {
        val payload = payloadJson.toByteArray(Charsets.UTF_8)
        val sig = Signature.getInstance("Ed25519").apply { initSign(kp.private); update(payload) }.sign()
        val b64 = Base64.getEncoder()
        return """{"schemaVersion":$schemaVersion,"catalogVersion":"$catalogVersion","issuedAt":"$issuedAt","expiresAt":"$expiresAt","algorithm":"$algorithm","payloadBase64":"${b64.encodeToString(payload)}","signatureBase64":"${b64.encodeToString(sig)}"}""".toByteArray()
    }

    /** Payload mínimo válido para o schema 3, parametrizável para testar cada regra de negócio. */
    fun payload(
        games: String = defaultGame(),
        regions: String = defaultRegion(),
        profiles: String = defaultProfiles(),
        assetBase: String = "https://assets.example.com/",
        catalogVersion: String = "test-catalog"
    ) = """{"schemaVersion":3,"catalogVersion":"$catalogVersion","assetBaseURL":"$assetBase","profiles":[$profiles],"regions":[$regions],"games":[$games]}"""

    fun defaultProfiles() =
        """{"id":"BATTLE_ROYALE_COMPETITIVE","ruleVersion":"pilot-2026.09.08.1"},{"id":"MOBILE_REALTIME","ruleVersion":"mobile-realtime-2026.09.08.1"},{"id":"CASUAL_REALTIME","ruleVersion":"casual-realtime-2026.09.08.1"}"""

    fun defaultRegion(id: String = "sa-east-1", host: String = "gamelift-ping.$id.api.aws", port: Int = 7770) =
        """{"id":"$id","label":{"pt-BR":"São Paulo","en":"São Paulo"},"probe":{"host":"$host","port":$port,"protocolKind":"gameLiftPing"}}"""

    fun route(
        id: String = "g-aws", kind: String = "awsFallback", status: String = "active", region: String = "sa-east-1",
        strategy: String = "genericRegion", confidence: String = "medium", precision: String = "regionalReference",
        extra: String = ""
    ) = """{"id":"$id","kind":"$kind","status":"$status","regionID":"$region","strategy":"$strategy","confidence":"$confidence","precisionKey":"$precision"$extra}"""

    fun context(
        platforms: String = """"iphone"""", profile: String = "BATTLE_ROYALE_COMPETITIVE", availability: String = "available",
        routes: String = route(), market: String = "BR", measurement: String = "null"
    ) = """{"market":"$market","platforms":[$platforms],"profileID":"$profile","availability":"$availability","measurement":$measurement,"routes":[$routes]}"""

    fun defaultGame(
        id: String = "g", name: String = "G", contexts: String = context(),
        artwork: String = """{"path":"artwork/games/g.jpg","sha256":"${"a".repeat(64)}"}""",
        rating: String = """{"status":"pendingVerification","sourceName":"pendente"}""",
        /** Decisão 159: opcional. `null` reproduz exatamente o catálogo legado (sem a chave "igdb" no JSON). */
        igdb: String? = null
    ) = """{"id":"$id","name":"$name","artwork":$artwork,"rating":$rating,"contexts":[$contexts]${if (igdb != null) ""","igdb":$igdb""" else ""}}"""
}
