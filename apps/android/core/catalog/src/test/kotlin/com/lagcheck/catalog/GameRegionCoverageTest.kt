package com.lagcheck.catalog

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.rules.GameRegionTable
import java.io.File
import org.junit.Test

/**
 * Decisões 177 e 193: nenhum app leva catálogo de jogos. O que se confere aqui é o mapa compartilhado de regiões
 * (usado fora do app): todo regionId dele é um beacon homologado.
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

    @Test fun mapRegionsAreApprovedBeacons() {
        val table = GameRegionTable.parse(up("shared/catalog/game-server-regions.json").readText())
        assertThat(GlobalProbeRegions.allowedRegionIds).containsAtLeastElementsIn(table.regions)
    }
}
