package com.lagcheck.android.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

class RemoteCatalogSyncRepositoryTest {
    @Test
    fun syncUpdatesCacheAndRejectsDegradedPayload() {
        val baseBytes = File("src/main/assets/catalog-base.json").readBytes()
        val tempDir = Files.createTempDirectory("catalog-sync-test").toFile()
        try {
            val cacheFile = File(tempDir, "catalog-v3.json")
            val prefs = InMemorySharedPreferences()
            val seedRepo = RemoteCatalogSyncRepository(
                bundledEnvelope = baseBytes,
                cacheFile = cacheFile,
                prefs = prefs,
                transport = FakeCatalogTransport(emptyList()),
                refreshIntervalMs = 0L
            )
            val expectedBaseVersion = requireNotNull(seedRepo.loadLocal()?.catalogVersion) {
                "Bundled catalog-base.json must declare a catalogVersion"
            }
            val updatedBytes = makeEnvelope(baseBytes, baseVersion = expectedBaseVersion, version = "v1-remote-android", maxRegions = null)
            val degradedBytes = makeEnvelope(baseBytes, baseVersion = expectedBaseVersion, version = "v1-shrunk", maxRegions = 1)
            val transport = FakeCatalogTransport(
                listOf(
                    CatalogHttpTransport.Response(200, updatedBytes, "\"etag-1\""),
                    CatalogHttpTransport.Response(304, ByteArray(0), null),
                    CatalogHttpTransport.Response(200, degradedBytes, "\"etag-2\"")
                )
            )
            val liveRepo = RemoteCatalogSyncRepository(
                bundledEnvelope = baseBytes,
                cacheFile = cacheFile,
                prefs = prefs,
                transport = transport,
                refreshIntervalMs = 0L
            )

            val synced = liveRepo.syncIfNeeded(force = true)
            assertEquals("v1-remote-android", synced?.catalogVersion)
            assertEquals("v1-remote-android", liveRepo.loadLocal()?.catalogVersion)

            assertNull(liveRepo.syncIfNeeded(force = true))
            assertNull(liveRepo.syncIfNeeded(force = true))
            assertEquals("v1-remote-android", liveRepo.loadLocal()?.catalogVersion)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // Decisão 159 (só Android e iOS): o catálogo vivo nunca pode disparar uma
    // requisição a cada abertura do app — só fora da janela de TTL.
    @Test
    fun syncIfNeededRespectsTtlAndNeverCallsTransportWithinWindow() {
        val baseBytes = File("src/main/assets/catalog-base.json").readBytes()
        val tempDir = Files.createTempDirectory("catalog-sync-ttl-test").toFile()
        try {
            val cacheFile = File(tempDir, "catalog-v3.json")
            val prefs = InMemorySharedPreferences()
            val transport = CountingCatalogTransport()
            val repo = RemoteCatalogSyncRepository(
                bundledEnvelope = baseBytes,
                cacheFile = cacheFile,
                prefs = prefs,
                transport = transport,
                refreshIntervalMs = 6L * 60L * 60L * 1000L
            )

            val firstCheckAt = 1_000_000L
            repo.syncIfNeeded(nowMs = firstCheckAt)
            assertEquals(1, transport.callCount)

            // Dentro da janela de TTL (poucos segundos depois): nenhuma nova chamada de rede.
            repo.syncIfNeeded(nowMs = firstCheckAt + 5_000L)
            assertEquals(1, transport.callCount)

            // Fora da janela de TTL: volta a sincronizar.
            repo.syncIfNeeded(nowMs = firstCheckAt + 7L * 60L * 60L * 1000L)
            assertEquals(2, transport.callCount)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    // Decisão 159 (só Android e iOS): falha total de rede nunca deixa o app sem catálogo —
    // `loadLocal()` sempre tem o envelope embutido no build como piso garantido.
    @Test
    fun loadLocalFallsBackToBundledEnvelopeWhenNetworkAlwaysFails() {
        val baseBytes = File("src/main/assets/catalog-base.json").readBytes()
        val tempDir = Files.createTempDirectory("catalog-sync-offline-test").toFile()
        try {
            val cacheFile = File(tempDir, "catalog-v3.json")
            val prefs = InMemorySharedPreferences()
            val repo = RemoteCatalogSyncRepository(
                bundledEnvelope = baseBytes,
                cacheFile = cacheFile,
                prefs = prefs,
                transport = ThrowingCatalogTransport(),
                refreshIntervalMs = 0L
            )

            assertNull(repo.syncIfNeeded(force = true))
            val fallback = requireNotNull(repo.loadLocal()) { "loadLocal nunca pode ficar vazio, mesmo sob falha total de rede" }
            assert(fallback.games.isNotEmpty()) { "catálogo embutido no build deve continuar utilizável" }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test fun `recusa refresh que remove qualquer jogo do bundle de 124`() {
        val baseBytes = File("src/main/assets/catalog-base.json").readBytes()
        val tempDir = Files.createTempDirectory("catalog-sync-missing-game-test").toFile()
        try {
            val incomplete = removeFirstGame(baseBytes)
            val repo = RemoteCatalogSyncRepository(
                bundledEnvelope = baseBytes,
                cacheFile = File(tempDir, "catalog-v3.json"),
                prefs = InMemorySharedPreferences(),
                transport = FakeCatalogTransport(listOf(CatalogHttpTransport.Response(200, incomplete, null))),
                refreshIntervalMs = 0L
            )
            assertNull(repo.syncIfNeeded(force = true))
            assertEquals(124, requireNotNull(repo.loadLocal()).games.size)
        } finally { tempDir.deleteRecursively() }
    }

    private fun removeFirstGame(bytes: ByteArray): ByteArray {
        val root = Json.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
        val games = root.getValue("games").jsonArray.drop(1)
        return buildJsonObject {
            root.forEach { (key, value) -> put(key, if (key == "games") JsonArray(games) else value) }
        }.toString().toByteArray()
    }

    private fun makeEnvelope(baseBytes: ByteArray, baseVersion: String, version: String, maxRegions: Int?): ByteArray {
        val envText = String(baseBytes, Charsets.UTF_8)
        val b64Match = Regex(""""payloadBase64"\s*:\s*"([^"]+)"""").find(envText)
        var payloadText = if (b64Match != null) {
            String(Base64.getDecoder().decode(b64Match.groupValues[1]), Charsets.UTF_8)
        } else {
            envText
        }
        payloadText = payloadText.replace(baseVersion, version)
        if (maxRegions != null) {
            // Substitui a lista de regiões por apenas 1 região para testar a trava contra downgrade.
            payloadText = payloadText.replace(
                Regex(""""regions"\s*:\s*\[.*?],"games""""),
                """"regions":[{"id":"sa-east-1","label":{"pt-BR":"São Paulo","en":"São Paulo","es":"São Paulo"},"probe":{"host":"gamelift-ping.sa-east-1.api.aws","port":7770,"protocolKind":"gameLiftPing"}}],"games""""
            )
        }
        return payloadText.toByteArray(Charsets.UTF_8)
    }
}

private class FakeCatalogTransport(
    private val responses: List<CatalogHttpTransport.Response>
) : CatalogHttpTransport {
    private var idx = 0
    override fun fetch(url: String, etag: String?): CatalogHttpTransport.Response {
        val current = responses[minOf(idx, responses.lastIndex)]
        idx += 1
        return current
    }
}

/** Conta chamadas sem bater rede de fato — usada para provar a janela de TTL. */
private class CountingCatalogTransport : CatalogHttpTransport {
    var callCount = 0
    override fun fetch(url: String, etag: String?): CatalogHttpTransport.Response {
        callCount += 1
        return CatalogHttpTransport.Response(304, ByteArray(0), null)
    }
}

/** Simula falha total de rede (sem conectividade) para provar o fallback offline. */
private class ThrowingCatalogTransport : CatalogHttpTransport {
    override fun fetch(url: String, etag: String?): CatalogHttpTransport.Response {
        throw java.io.IOException("sem conectividade (teste)")
    }
}

private class InMemorySharedPreferences : SharedPreferences {
    private val map = mutableMapOf<String, Any?>()
    override fun getAll(): MutableMap<String, *> = map.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
    override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = map.containsKey(key)
    override fun edit(): SharedPreferences.Editor = Editor(map)
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    private class Editor(private val map: MutableMap<String, Any?>) : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()
        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun remove(key: String?): SharedPreferences.Editor = apply { if (key != null) pending[key] = null }
        override fun clear(): SharedPreferences.Editor = apply { map.clear(); pending.clear() }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() {
            for ((k, v) in pending) {
                if (v == null) map.remove(k) else map[k] = v
            }
            pending.clear()
        }
    }
}
