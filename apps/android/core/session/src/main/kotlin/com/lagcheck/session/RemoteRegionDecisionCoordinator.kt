package com.lagcheck.session

import com.lagcheck.catalog.CatalogPayload
import com.lagcheck.catalog.GameContext
import com.lagcheck.catalog.ResolvedMeasurementContext
import com.lagcheck.domain.catalog.CatalogGameV2
import com.lagcheck.domain.catalog.RegionArea
import com.lagcheck.domain.catalog.RegionDecisionV3
import com.lagcheck.domain.catalog.RegionGroup
import com.lagcheck.domain.catalog.RemoteRegionRule
import com.lagcheck.domain.rules.RegionalSelectionDecision
import com.lagcheck.domain.rules.RegionalSelectionSnapshot
import kotlinx.coroutines.CancellationException
import java.time.Instant

data class RemoteRegionDecision(
    val gameId: String,
    val isGeneric: Boolean,
    val decision: RegionDecisionV3,
    val manualRegion: Boolean,
    val suggestedOption: Boolean
) {
    val ask: Boolean get() = decision.ask
    val regionIds: List<String> get() = decision.regionIds
    val source: String get() = decision.source
    val regionScopeVersion: String?
        get() = RemoteRegionRule.VERSION.takeIf { !ask && source == "confirmed" }
}

sealed interface RemoteRouteResolution {
    data class Ready(
        val decision: RemoteRegionDecision,
        val context: ResolvedMeasurementContext
    ) : RemoteRouteResolution

    data class AskRegion(val decision: RemoteRegionDecision) : RemoteRouteResolution
    data object UnsupportedGame : RemoteRouteResolution
    data object NoRegionalCandidates : RemoteRouteResolution
    data class NoViableRoute(val decision: RemoteRegionDecision) : RemoteRouteResolution
}

/**
 * Coordenador puro de decisão regional da Decisão 177 (`game-region-scope-4`), mantendo a mesma ordem e
 * resultados do `MainViewModel` do Android:
 * 1. Escolha durante o teste (`testChoice`, válida até outro jogo ser escolhido);
 * 2. Região manual dos Ajustes (`manualRegionId`);
 * 3. Regiões confirmadas do jogo (`confirmedRegions`);
 * 4. Escolha lembrada por jogo (`rememberedRegion`);
 * 5. Estimativa no continente aproximado (`nearArea`, consultada só quando `ask && suggested.isNotEmpty()`);
 * 6. Seletor (`ask = true`), exceto no Teste Geral que mede todas as regiões disponíveis.
 */
class RemoteRegionDecisionCoordinator(
    private val manualRegionId: () -> String? = { null },
    private val rememberedRegion: (gameId: String) -> String? = { null },
    private val rememberRegion: (gameId: String, choiceId: String) -> Unit = { _, _ -> },
    private val nearArea: suspend () -> String? = { null },
    private val preReadCoordinator: RegionalPreReadCoordinator = RegionalPreReadCoordinator()
) {
    private val stateLock = Any()
    private var testRegion: Pair<String, String>? = null

    /** Limpa a escolha temporária do teste anterior quando outro jogo é selecionado. */
    fun onGameSelected(gameId: String?) {
        val id = canonicalGameId(gameId)
        synchronized(stateLock) {
            if (testRegion?.first != id) {
                testRegion = null
            }
        }
    }

    /** Escolha temporária ativa para [gameId] (troca durante o teste). */
    fun currentTestChoice(gameId: String?): String? {
        val id = canonicalGameId(gameId)
        return synchronized(stateLock) {
            testRegion?.takeIf { it.first == id }?.second
        }
    }

    /** Escolha no seletor de antes do teste: fica lembrada para o jogo. */
    fun chooseRegion(gameId: String?, choiceId: String) {
        val id = canonicalGameId(gameId)
        if (!PlatformLabels.isGenericGameId(id)) {
            rememberRegion(id, choiceId)
        }
    }

    /** Troca durante o teste: sobrepõe Ajustes para este jogo e também lembra a escolha por jogo. */
    fun changeRegionDuringTest(gameId: String?, choiceId: String) {
        val id = canonicalGameId(gameId)
        synchronized(stateLock) {
            testRegion = id to choiceId
        }
        if (!PlatformLabels.isGenericGameId(id)) {
            rememberRegion(id, choiceId)
        }
    }

    fun clearTestChoice() {
        synchronized(stateLock) {
            testRegion = null
        }
    }

    suspend fun decide(
        payload: CatalogPayload,
        game: CatalogGameV2?,
        gameId: String? = game?.id,
        testChoiceOverride: String? = null
    ): RemoteRegionDecision? = decide(
        availableRegionIds = payload.regions.map { it.id },
        game = game,
        gameId = gameId,
        testChoiceOverride = testChoiceOverride
    )

    suspend fun decide(
        availableRegionIds: List<String>,
        game: CatalogGameV2?,
        gameId: String? = game?.id,
        testChoiceOverride: String? = null
    ): RemoteRegionDecision? {
        val id = canonicalGameId(gameId)
        val isGeneric = PlatformLabels.isGenericGameId(id)
        if (!isGeneric && game == null) return null

        val activeTestChoice = testChoiceOverride ?: currentTestChoice(id)
        val settings = manualRegionId()
        val confirmed = game?.confirmedRegions.orEmpty()
        val suggested = game?.suggestedRegions.orEmpty()
        val remembered = rememberedRegion(id)

        fun evaluate(area: String?): RegionDecisionV3 = RemoteRegionRule.decide(
            testChoice = activeTestChoice,
            settingsRegion = settings,
            confirmed = confirmed,
            suggested = suggested,
            remembered = remembered,
            available = availableRegionIds,
            nearArea = area
        )

        var ruleDecision = evaluate(null)
        // Só consulta a área aproximada quando isso pode mudar a abertura do seletor.
        if (ruleDecision.ask && ruleDecision.regionIds.isNotEmpty()) {
            val area = nearArea()
            if (area != null) {
                ruleDecision = evaluate(area)
            }
        }
        val finalDecision = if (isGeneric && ruleDecision.ask) {
            ruleDecision.copy(ask = false, regionIds = availableRegionIds)
        } else {
            ruleDecision
        }

        val manual = game?.manualRegion == true
        val suggestedOption = game != null && game.suggestedRegions.any { it in availableRegionIds } && !manual
        return RemoteRegionDecision(
            gameId = id,
            isGeneric = isGeneric,
            decision = finalDecision,
            manualRegion = manual,
            suggestedOption = suggestedOption
        )
    }

    fun regionGroups(availableRegionIds: List<String>, language: String): List<RegionGroup> =
        RegionArea.group(availableRegionIds, language)

    fun planRegional(
        payload: CatalogPayload,
        decision: RemoteRegionDecision,
        platformLabel: String,
        market: String = "BR",
        now: Instant = Instant.now()
    ): RegionalSelectionSnapshot<GameContext, ResolvedCandidate>? {
        if (decision.ask || decision.regionIds.isEmpty()) return null
        return MeasurementPlanner.planRegional(
            payload = payload,
            gameId = decision.gameId,
            platformLabel = platformLabel,
            market = market,
            now = now,
            regionIds = decision.regionIds.toSet(),
            regionScopeVersion = decision.regionScopeVersion
        )
    }

    /**
     * Resolve a rota efetiva de medição para a região decidida, usando a pré-leitura regional e entregando o
     * `ResolvedMeasurementContext` com o destino GameLift da região escolhida.
     */
    suspend fun resolveForMeasurement(
        payload: CatalogPayload,
        game: CatalogGameV2?,
        platformLabel: String,
        gameId: String? = game?.id,
        market: String = "BR",
        now: Instant = Instant.now(),
        testChoiceOverride: String? = null,
        rememberOverride: Boolean = false
    ): RemoteRouteResolution {
        val decision = decide(payload, game, gameId, testChoiceOverride)
            ?: return RemoteRouteResolution.UnsupportedGame
        if (decision.ask) {
            return RemoteRouteResolution.AskRegion(decision)
        }
        if (rememberOverride && testChoiceOverride != null && !decision.isGeneric && decision.source == "test") {
            rememberRegion(decision.gameId, testChoiceOverride)
        }
        val snapshot = planRegional(payload, decision, platformLabel, market, now)
            ?.takeIf { it.candidates.isNotEmpty() }
            ?: return RemoteRouteResolution.NoRegionalCandidates

        val selection = try {
            preReadCoordinator.select(snapshot, manualRegionId = null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return RemoteRouteResolution.NoViableRoute(decision)
        }

        return when (selection) {
            is RegionalSelectionDecision.Selected ->
                RemoteRouteResolution.Ready(decision, selection.result.selected.resolvedContext)
            is RegionalSelectionDecision.Inconclusive ->
                RemoteRouteResolution.NoViableRoute(decision)
        }
    }

    private fun canonicalGameId(gameId: String?): String =
        if (gameId.isNullOrBlank() || PlatformLabels.isGenericGameId(gameId)) GameContext.GENERIC_GAMING_ID
        else gameId
}
