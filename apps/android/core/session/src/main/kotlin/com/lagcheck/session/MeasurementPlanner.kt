package com.lagcheck.session

import com.lagcheck.catalog.CatalogPayload
import com.lagcheck.catalog.CatalogResolutionException
import com.lagcheck.catalog.GameContext
import com.lagcheck.catalog.GameRoutePreflighting
import com.lagcheck.catalog.Platform
import com.lagcheck.catalog.RouteKind
import com.lagcheck.catalog.RemoteCatalogResolution
import com.lagcheck.catalog.RemoteCatalogResolver
import com.lagcheck.catalog.ResolvedMeasurementContext
import java.time.Instant

/** Por que não foi possível medir. Nunca vira nota inventada: a UI mostra estado indisponível. */
enum class PlanFailure { UNSUPPORTED_GAME_OR_PLATFORM, ROUTE_UNAVAILABLE }

sealed class PlanResult {
    data class Ready(val context: ResolvedMeasurementContext) : PlanResult()
    data class Failed(val reason: PlanFailure) : PlanResult()
}

object PlatformLabels {
    const val GENERIC_GAME_ID = "check-geral"

    /** Reconhece todas as variantes do check geral (UI, domínio offline e histórico legado). */
    fun isGenericGameId(gameId: String): Boolean =
        gameId == GENERIC_GAME_ID || gameId == "generic-gaming" || gameId == "generic_gaming"

    /** Rótulo da UI → plataforma do catálogo. Celular (Android) usa o contexto de celular do catálogo. */
    fun toPlatform(label: String): Platform {
        val l = label.lowercase()
        return when {
            "playstation" in l || l == "ps" || l.startsWith("ps5") || l.startsWith("ps4") -> Platform.PLAYSTATION
            "xbox" in l -> Platform.XBOX
            "nintendo" in l || "switch" in l -> Platform.NINTENDO
            l == "pc" || "windows" in l -> Platform.PC
            else -> Platform.MOBILE // "Mobile", "Android", "iPhone"
        }
    }

    /** Plataforma do catálogo → rótulo da UI. O contexto de celular aparece como "Mobile". */
    fun toLabel(platform: Platform): String = when (platform) {
        Platform.MOBILE -> "Mobile"
        Platform.PLAYSTATION -> "PlayStation"
        Platform.XBOX -> "Xbox"
        Platform.PC -> "PC"
        Platform.NINTENDO -> "Nintendo"
    }

    fun labelForCatalogKey(key: String): String? = when (key) {
        "iphone", "android" -> "Mobile"
        "playstation" -> "PlayStation"
        "xbox" -> "Xbox"
        "pc" -> "PC"
        "nintendo" -> "Nintendo"
        else -> null
    }
}

/** Ponte entre o pedido da UI (jogo + plataforma) e o destino assinado do catálogo. */
object MeasurementPlanner {
    fun plan(
        payload: CatalogPayload,
        gameId: String,
        platformLabel: String,
        market: String = "BR",
        now: Instant = Instant.now()
    ): PlanResult {
        val platform = PlatformLabels.toPlatform(platformLabel)
        val context = if (PlatformLabels.isGenericGameId(gameId)) GameContext.genericGaming(market, platform)
        else GameContext(gameId, market, platform)
        return try {
            when (val r = RemoteCatalogResolver.resolve(context, payload, now)) {
                is RemoteCatalogResolution.Available -> PlanResult.Ready(r.context)
                RemoteCatalogResolution.Unavailable -> PlanResult.Failed(PlanFailure.ROUTE_UNAVAILABLE)
            }
        } catch (_: CatalogResolutionException) {
            PlanResult.Failed(PlanFailure.UNSUPPORTED_GAME_OR_PLATFORM)
        }
    }

    /**
     * Decisão 160 (corrigida em 29/11/2026): plano de medição para um jogo achado via busca
     * IGDB e classificado pelo `AutomaticProfileClassifier v1` — nunca passa pelo catálogo
     * curado (`catalog-v3`). Quem chama só precisa garantir `classification.eligible == true`
     * antes de chamar isto; chamar com uma classificação inelegível é erro de quem chamou,
     * não um caso a tratar aqui. Resolve só uma região preferida — para o fluxo real de
     * Check (pré-leitura de todas as regiões assinadas), use `planRegionalAutomaticIgdb`.
     */
    fun planAutomatic(
        payload: CatalogPayload,
        gameId: String,
        classification: com.lagcheck.domain.model.AutomaticProfileClassification,
        platformLabel: String,
        market: String = "BR"
    ): PlanResult {
        require(classification.eligible) { "planAutomatic exige classification.eligible == true" }
        val platform = PlatformLabels.toPlatform(platformLabel)
        val context = GameContext(gameId, market, platform)
        return try {
            when (val r = RemoteCatalogResolver.resolveAutomatic(context, classification, payload)) {
                is RemoteCatalogResolution.Available -> PlanResult.Ready(r.context)
                RemoteCatalogResolution.Unavailable -> PlanResult.Failed(PlanFailure.ROUTE_UNAVAILABLE)
            }
        } catch (_: CatalogResolutionException) {
            PlanResult.Failed(PlanFailure.UNSUPPORTED_GAME_OR_PLATFORM)
        }
    }

    /**
     * Decisão 160: mesmo jogo automático acima, mas no formato de pré-leitura de todas as
     * regiões assinadas (`RegionalSelectionSnapshot`) — o que `startCheck` usa de verdade
     * para escolher a região de menor RTT real, igual ao Check Geral já faz em produção.
     */
    fun planRegionalAutomaticIgdb(
        payload: CatalogPayload,
        gameId: String,
        classification: com.lagcheck.domain.model.AutomaticProfileClassification,
        platformLabel: String,
        market: String = "BR"
    ): com.lagcheck.domain.rules.RegionalSelectionSnapshot<GameContext, ResolvedCandidate>? {
        require(classification.eligible) { "planRegionalAutomaticIgdb exige classification.eligible == true" }
        val platform = PlatformLabels.toPlatform(platformLabel)
        val context = GameContext(gameId, market, platform)
        return try {
            val contexts = scopedToGameRegions(gameId, RemoteCatalogResolver.resolveAutomaticCandidates(context, classification, payload))
            if (contexts.isEmpty()) null
            else com.lagcheck.domain.rules.RegionalSelectionSnapshot(
                catalogVersion = payload.catalogVersion,
                context = context,
                candidates = contexts.map { ctx ->
                    ResolvedCandidate(
                        regionId = ctx.regionId, priority = 0, catalogVersion = payload.catalogVersion,
                        context = context, resolvedContext = ctx
                    )
                }
            )
        } catch (_: CatalogResolutionException) {
            null
        }
    }

    /**
     * Decisão 177: só sondamos as regiões onde o jogo tem servidor (`game-region-scope-2`). Todo jogo tem escopo; sem
     * cruzamento (ou sem tabela instalada) a lista fica vazia e o plano não sai. O contexto leva a versão do escopo.
     */
    private fun scopedToGameRegions(gameId: String, contexts: List<ResolvedMeasurementContext>): List<ResolvedMeasurementContext> {
        // O Check Geral não mede um jogo: é a rota de referência regional e mantém todas as regiões homologadas.
        if (PlatformLabels.isGenericGameId(gameId)) return contexts
        val scoped = com.lagcheck.domain.rules.GameRegionScope.restrict(gameId, contexts) { it.regionId } ?: return emptyList()
        return scoped.candidates.map { it.copy(regionScopeVersion = com.lagcheck.domain.rules.GameRegionScope.VERSION) }
    }

    fun planRegional(
        payload: CatalogPayload,
        gameId: String,
        platformLabel: String,
        market: String = "BR",
        now: Instant = Instant.now(),
        regionIds: Set<String>? = null,
        regionScopeVersion: String? = null
    ): com.lagcheck.domain.rules.RegionalSelectionSnapshot<GameContext, ResolvedCandidate>? {
        val platform = PlatformLabels.toPlatform(platformLabel)
        val context = if (PlatformLabels.isGenericGameId(gameId)) GameContext.genericGaming(market, platform)
        else GameContext(gameId, market, platform)

        return try {
            val all = RemoteCatalogResolver.resolveCandidates(context, payload, now)
            // Catálogo remoto (Decisão 177): quem chama já decidiu as regiões. Sem elas, vale a tabela instalada.
            val contexts = if (regionIds == null) scopedToGameRegions(gameId, all)
            else all.filter { it.regionId in regionIds }.map { it.copy(regionScopeVersion = regionScopeVersion) }
            if (contexts.isEmpty()) null
            else {
                val candidates = contexts.map { ctx ->
                    ResolvedCandidate(
                        regionId = ctx.regionId,
                        // A ordem assinada serve apenas para apresentação;
                        // nunca pode escolher uma região num empate de RTT.
                        priority = 0,
                        catalogVersion = payload.catalogVersion,
                        context = context,
                        resolvedContext = ctx
                    )
                }
                com.lagcheck.domain.rules.RegionalSelectionSnapshot(
                    catalogVersion = payload.catalogVersion,
                    context = context,
                    candidates = candidates
                )
            }
        } catch (_: CatalogResolutionException) {
            null
        }
    }

    /**
     * Decisão 78/90: uma rota própria só vence após a pré-validação completa de identidade; senão vale a pré-leitura
     * das regiões AWS assinadas (`planRegional`). Corre em segundo plano e não expõe host/porta.
     */
    suspend fun planRegionalAutomatic(
        payload: CatalogPayload,
        gameId: String,
        platformLabel: String,
        preflight: GameRoutePreflighting,
        market: String = "BR",
        now: Instant = Instant.now()
    ): AutomaticRegionalPlan? {
        val platform = PlatformLabels.toPlatform(platformLabel)
        val context = if (PlatformLabels.isGenericGameId(gameId)) GameContext.genericGaming(market, platform)
        else GameContext(gameId, market, platform)
        val resolved = try {
            AutomaticGameRouteResolver.resolve(context, payload, preflight, now)
        } catch (_: CatalogResolutionException) {
            null
        }
        if (resolved != null && resolved.routeKind == RouteKind.GAME_OWNED) {
            val candidate = ResolvedCandidate(
                regionId = resolved.regionId,
                priority = 0,
                catalogVersion = payload.catalogVersion,
                context = context,
                resolvedContext = resolved
            )
            return AutomaticRegionalPlan(
                com.lagcheck.domain.rules.RegionalSelectionSnapshot(payload.catalogVersion, context, listOf(candidate)),
                isGameOwned = true
            )
        }
        val snapshot = planRegional(payload, gameId, platformLabel, market, now) ?: return null
        return AutomaticRegionalPlan(snapshot, isGameOwned = false)
    }
}

/**
 * Resolve a rota de uma medição sem expor servidores na UI (espelho de `AutomaticGameRouteResolver` do iOS). Só
 * candidatos A2S assinados são tentados, em ordem (prioridade, id); todo timeout, resposta inválida, challenge
 * malformado ou identidade divergente passa ao próximo e, por fim, à AWS assinada. O score segue a sessão normal.
 */
object AutomaticGameRouteResolver {
    suspend fun resolve(
        context: GameContext,
        payload: CatalogPayload,
        preflight: GameRoutePreflighting,
        now: Instant = Instant.now()
    ): ResolvedMeasurementContext? {
        val plan = RemoteCatalogResolver.automaticRoutePlan(context, payload, now)
            ?: return (RemoteCatalogResolver.resolve(context, payload, now) as? RemoteCatalogResolution.Available)?.context
        for (candidate in plan.ownedCandidates) {
            if (candidate.context.destination.protocolKind != com.lagcheck.catalog.ProbeProtocolKind.STEAM_A2S) continue
            if (preflight.validates(candidate.context, candidate.identity)) return candidate.context
        }
        return plan.fallback
    }
}

/** Plano regional já decidido; `isGameOwned` indica rota própria validada (nunca vinda de preferência manual). */
data class AutomaticRegionalPlan(
    val snapshot: com.lagcheck.domain.rules.RegionalSelectionSnapshot<GameContext, ResolvedCandidate>,
    val isGameOwned: Boolean
)

data class ResolvedCandidate(
    override val regionId: String,
    override val priority: Int,
    override val catalogVersion: String,
    override val context: GameContext,
    val resolvedContext: ResolvedMeasurementContext
) : com.lagcheck.domain.rules.RegionalSelectionCandidate<GameContext>
