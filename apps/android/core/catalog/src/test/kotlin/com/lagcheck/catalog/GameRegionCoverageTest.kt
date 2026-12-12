package com.lagcheck.catalog

import com.google.common.truth.Truth.assertThat
import com.lagcheck.catalog.CatalogTestSupport.realEnvelopeBytes
import com.lagcheck.domain.rules.GameRegionTable
import java.io.File
import org.junit.Test

/**
 * Decisão 177: todo gameId dos catálogos (catalog-v3 embarcado e complemento expanded-v1) tem entrada no mapa de
 * regiões, e todo regionId do mapa é um beacon homologado do catálogo assinado.
 */
class GameRegionCoverageTest {
    private fun up(path: String): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val f = File(dir, path)
            if (f.exists()) return f
            dir = dir.parentFile
        }
        error("$path não encontrado")
    }

    private val table = GameRegionTable.parse(up("shared/catalog/game-server-regions.json").readText())
    private val payload = RemoteCatalogVerifier.decodeBundled(realEnvelopeBytes())

    @Test fun everyBundledGameHasRegions() {
        val missing = payload.games.map { it.id }.filter { table.entryFor(it) == null }
        assertThat(missing).isEmpty()
    }

    @Test fun everyExpandedGameHasRegions() {
        val text = up("android/app/src/main/assets/expanded-v1.json").readText()
        val ids = Regex(""""igdbId"\s*:\s*(\d+)""").findAll(text).map { "igdb-${it.groupValues[1]}" }.toList()
        assertThat(ids).isNotEmpty()
        assertThat(ids.filter { table.entryFor(it) == null }).isEmpty()
    }

    @Test fun mapRegionsMatchTheSignedCatalogBeacons() {
        assertThat(table.regions.toSet()).isEqualTo(payload.regions.map { it.id }.toSet())
    }

    @Test fun assetCopyIsByteIdenticalToTheSharedSource() {
        val shared = up("shared/catalog/game-server-regions.json").readBytes()
        val asset = up("android/app/src/main/assets/game-server-regions.json").readBytes()
        assertThat(asset).isEqualTo(shared)
    }
}
