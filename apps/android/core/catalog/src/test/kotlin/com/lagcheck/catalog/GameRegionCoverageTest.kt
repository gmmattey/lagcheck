package com.lagcheck.catalog

import com.google.common.truth.Truth.assertThat
import com.lagcheck.catalog.CatalogTestSupport.realEnvelopeBytes
import com.lagcheck.domain.rules.GameRegionTable
import java.io.File
import org.junit.Test

/**
 * Decisão 177: todo gameId dos catálogos (catalog-v3 das versões antigas e do desktop) tem entrada no mapa de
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

    @Test fun mapRegionsMatchTheSignedCatalogBeacons() {
        assertThat(table.regions.toSet()).isEqualTo(payload.regions.map { it.id }.toSet())
    }

    @Test fun assetCopyIsByteIdenticalToTheSharedSource() {
        val shared = up("shared/catalog/game-server-regions.json").readBytes()
        val asset = up("android/engine-host/src/main/resources/game-server-regions.json").readBytes()
        assertThat(asset).isEqualTo(shared)
    }
}
