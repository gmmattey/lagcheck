package com.lagcheck.desktop.library

import com.lagcheck.desktop.library.model.GameInfo
import com.lagcheck.desktop.library.model.GameModes
import com.lagcheck.desktop.library.model.GameNetworkSupport
import com.lagcheck.desktop.library.model.GamePlatform
import com.lagcheck.desktop.library.model.PcGame
import com.lagcheck.desktop.library.network.CatalogGame
import com.lagcheck.desktop.library.network.NetworkSupportResolver
import kotlin.test.*

class NetworkSupportResolverTest {
    private val catalog = listOf(
        CatalogGame("cs2", "Counter-Strike 2"), CatalogGame("warzone", "Call of Duty: Warzone"),
        CatalogGame("rocket-league", "Rocket League"), CatalogGame("rust", "Rust"),
        CatalogGame("rainbow-six", "Rainbow Six Siege"),
    )
    private val resolver = NetworkSupportResolver({ catalog }, { "São Paulo" })
    private fun steam(id: String, title: String) = PcGame(id, title, GamePlatform.STEAM)

    @Test
    fun casaSomentePorNomeNormalizadoSemTabelaFixaDeIds() {
        val cs2 = resolver.resolve(steam("steam_730", "Counter-Strike 2"))
        assertEquals("cs2", (cs2 as GameNetworkSupport.LagcheckSupported).catalogId)
        assertEquals("São Paulo", cs2.regionLabel)

        val epic = PcGame("epic_a1", "Rocket League®", GamePlatform.EPIC_GAMES)
        assertEquals("rocket-league", (resolver.resolve(epic) as GameNetworkSupport.LagcheckSupported).catalogId)

        // Sem tabela fixa de id da Steam: título diferente não casa pelo appId.
        assertTrue(resolver.resolve(steam("steam_1938090", "Call of Duty")) is GameNetworkSupport.GeneralConnectionOnly)
        assertTrue(resolver.resolve(steam("steam_359550", "Tom Clancy's Rainbow Six Siege")) is GameNetworkSupport.GeneralConnectionOnly)
    }

    @Test
    fun naoCasaPorTrechoDeTitulo() {
        assertTrue(resolver.resolve(steam("steam_1", "Trust Fall Simulator")) is GameNetworkSupport.GeneralConnectionOnly)
        assertTrue(resolver.resolve(steam("steam_2", "Call of Duty: Modern Warfare II")) is GameNetworkSupport.GeneralConnectionOnly)
        assertTrue(resolver.resolve(steam("steam_3", "Counter-Strike")) is GameNetworkSupport.GeneralConnectionOnly)
    }

    @Test
    fun semCatalogoCarregadoVirouConexaoGeral() {
        val semCatalogo = NetworkSupportResolver({ emptyList() })
        assertTrue(semCatalogo.resolve(steam("steam_730", "Counter-Strike 2")) is GameNetworkSupport.GeneralConnectionOnly)
        assertTrue(NetworkSupportResolver.NONE.resolve(steam("steam_730", "Counter-Strike 2")) is GameNetworkSupport.GeneralConnectionOnly)
    }

    @Test
    fun jogoSoloSemProvaDaLojaNaoEhMarcadoComoSolo() {
        assertTrue(resolver.resolve(steam("steam_949230", "Cities: Skylines II")) is GameNetworkSupport.GeneralConnectionOnly)
        val solo = GameInfo(modes = listOf(GameModes.SINGLEPLAYER))
        assertTrue(resolver.resolve(steam("steam_949230", "Cities: Skylines II"), solo) is GameNetworkSupport.OfflineSingleplayer)
    }

    @Test
    fun jogoDesconhecidoRecebeSoConexaoGeral() {
        assertTrue(resolver.resolve(steam("steam_5", "Qualquer Jogo")) is GameNetworkSupport.GeneralConnectionOnly)
    }
}
