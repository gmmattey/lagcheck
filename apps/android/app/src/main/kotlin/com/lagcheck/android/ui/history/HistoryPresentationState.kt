package com.lagcheck.android.ui.history

import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.android.data.StabilityHistoryAdapter
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.NetworkFinding
import com.lagcheck.domain.rules.StabilitySummaryEvaluator
import kotlin.math.roundToInt

internal data class HistoryGameFilterOption(
    val gameId: String,
    val gameName: String,
    val count: Int
)

internal sealed interface HistoryPresentationMode {
    data object Empty : HistoryPresentationMode

    data class BelowThreshold(
        val heroItem: CheckHistoryItem,
        val summary: StabilitySummaryEvaluator.Result,
        val comparableCount: Int,
        val missingComparableCount: Int,
        val remainingEntries: List<CheckHistoryItem>
    ) : HistoryPresentationMode

    data class EvolutionReady(
        val summary: StabilitySummaryEvaluator.Result,
        val prioritizedGameId: String?,
        val prioritizedGameName: String?,
        val listEntries: List<CheckHistoryItem>
    ) : HistoryPresentationMode
}

internal data class HistoryPresentationState(
    val mode: HistoryPresentationMode,
    val selectedWindowDays: Int,
    val effectiveGameId: String?,
    val gameOptions: List<HistoryGameFilterOption>,
    val showPeriodSelector: Boolean,
    val contextNetwork: String?,
    val contextRegionId: String?,
    val contextPlatform: String?,
    val networkOptions: List<String> = emptyList(),
    val networkFilter: String? = null
)

internal fun buildHistoryPresentationState(
    historyItems: List<CheckHistoryItem>,
    selectedWindowDays: Int,
    selectedGameId: String?,
    nowEpochMs: Long = System.currentTimeMillis(),
    selectedNetwork: String? = null
): HistoryPresentationState {
    if (historyItems.isEmpty()) {
        return HistoryPresentationState(
            mode = HistoryPresentationMode.Empty,
            selectedWindowDays = selectedWindowDays,
            effectiveGameId = null,
            gameOptions = emptyList(),
            showPeriodSelector = false,
            contextNetwork = null,
            contextRegionId = null,
            contextPlatform = null
        )
    }

    val sortedAll = historyItems.sortedByDescending { it.timestamp }
    val gameOptions = sortedAll
        .groupBy { it.gameId }
        .map { (gameId, items) ->
            HistoryGameFilterOption(
                gameId = gameId,
                gameName = items.first().gameName,
                count = items.size
            )
        }

    val effectiveGameId = selectedGameId?.takeIf { id -> gameOptions.any { it.gameId == id } }
    val gameEntries = if (effectiveGameId != null) {
        sortedAll.filter { it.gameId == effectiveGameId }
    } else {
        sortedAll
    }

    val networks = gameEntries.mapNotNull { it.observedNetwork?.uppercase() }
        .filter { it in setOf("WIFI", "CELLULAR", "ETHERNET", "OTHER") }.distinct().sorted()
    val network = selectedNetwork?.takeIf { it in networks }
    val filteredEntries = gameEntries.filter { network == null || it.observedNetwork.equals(network, ignoreCase = true) }

    val evaluation = evaluateStrictPrioritizedSummary(
        entries = filteredEntries,
        windowDays = selectedWindowDays,
        effectiveGameId = effectiveGameId,
        nowEpochMs = nowEpochMs
    )
    val summary = evaluation.summary

    if (summary.hasSummary) {
        val latestComparable = summary.latest?.let { findHistoryItemForPoint(it, sortedAll) }
            ?: filteredEntries.firstOrNull { !isInconclusiveItem(it) }
            ?: filteredEntries.firstOrNull()
        val gameTitle = when {
            evaluation.prioritizedGameId != null ->
                gameOptions.firstOrNull { it.gameId == evaluation.prioritizedGameId }?.gameName
                    ?: summary.latest?.gameTitle
            else -> null
        }
        return HistoryPresentationState(
            mode = HistoryPresentationMode.EvolutionReady(
                summary = summary,
                prioritizedGameId = evaluation.prioritizedGameId,
                prioritizedGameName = gameTitle,
                listEntries = filteredEntries
            ),
            selectedWindowDays = selectedWindowDays,
            effectiveGameId = effectiveGameId,
            gameOptions = gameOptions,
            showPeriodSelector = true,
            contextNetwork = summary.summaryNetworkType ?: latestComparable?.observedNetwork ?: latestComparable?.connectionType,
            contextRegionId = summary.summaryRegionId ?: latestComparable?.regionId,
            contextPlatform = latestComparable?.platform,
            networkOptions = networks,
            networkFilter = network
        )
    }

    val cutoffMs = nowEpochMs - selectedWindowDays.toLong() * DAY_MILLIS
    val heroItem = filteredEntries.firstOrNull { it.timestamp in cutoffMs..nowEpochMs }
        ?: filteredEntries.first()
    val comparableCount = summary.totalComparableCount.coerceIn(0, StabilitySummaryEvaluator.MINIMUM_COMPARABLE_CHECKS - 1)
    val missingCount = (StabilitySummaryEvaluator.MINIMUM_COMPARABLE_CHECKS - comparableCount).coerceIn(1, StabilitySummaryEvaluator.MINIMUM_COMPARABLE_CHECKS)
    val remainingEntries = filteredEntries.filter { it.id != heroItem.id }

    return HistoryPresentationState(
        mode = HistoryPresentationMode.BelowThreshold(
            heroItem = heroItem,
            summary = summary,
            comparableCount = comparableCount,
            missingComparableCount = missingCount,
            remainingEntries = remainingEntries
        ),
        selectedWindowDays = selectedWindowDays,
        effectiveGameId = effectiveGameId,
        gameOptions = gameOptions,
        showPeriodSelector = selectedWindowDays != 14 || historyItems.size >= 3,
        contextNetwork = heroItem.observedNetwork ?: heroItem.connectionType,
        contextRegionId = heroItem.regionId,
        contextPlatform = heroItem.platform,
        networkOptions = networks,
        networkFilter = network
    )
}

private data class PrioritizedEvaluation(
    val summary: StabilitySummaryEvaluator.Result,
    val prioritizedGameId: String?
)

private fun evaluateStrictPrioritizedSummary(
    entries: List<CheckHistoryItem>,
    windowDays: Int,
    effectiveGameId: String?,
    nowEpochMs: Long
): PrioritizedEvaluation {
    val focus = effectiveGameId ?: entries.firstOrNull()?.gameId
    return PrioritizedEvaluation(
        summary = StabilityHistoryAdapter.evaluate(
            entries = entries.filter { it.gameId == focus },
            windowDays = windowDays,
            gameIdFilter = if (focus != null && isEvaluatorGeneralId(focus)) "__general__" else focus,
            nowEpochMs = nowEpochMs
        ),
        prioritizedGameId = focus
    )
}

private fun isEvaluatorGeneralId(gameId: String): Boolean =
    gameId.equals("__general__", ignoreCase = true) ||
        gameId.equals("general", ignoreCase = true) ||
        gameId.equals("generic-gaming", ignoreCase = true) ||
        gameId.equals("BATTLE_ROYALE_COMPETITIVE", ignoreCase = true) ||
        gameId.equals("MOBILE_REALTIME", ignoreCase = true) ||
        gameId.equals("CASUAL_REALTIME", ignoreCase = true)

internal fun isGenericDisplayGame(gameId: String, gameName: String): Boolean =
    isEvaluatorGeneralId(gameId) ||
        gameId.equals("check-geral", ignoreCase = true) ||
        gameId.equals("generic_gaming", ignoreCase = true) ||
        gameName.equals("Conexão Geral", ignoreCase = true)

internal fun isInconclusiveItem(item: CheckHistoryItem): Boolean {
    if (item.verdict == GameReadinessVerdict.INCONCLUSIVE) return true
    if (item.pingMs == null || !item.pingMs.isFinite()) return true
    val validCount = item.validResponseCount
    return validCount != null && validCount < 10
}

/**
 * Extrai somente a série de ping em repouso quando comprovada.
 * Em testes com carga medida, `latencySeries` concatena repouso + carga; sem `validResponseCount`
 * válido, não é seguro separar as fases, portanto retorna lista vazia.
 */
internal fun extractRestLatencySeries(item: CheckHistoryItem): List<Double> {
    if (isInconclusiveItem(item)) return emptyList()
    val raw = item.latencySeries.filter { it.isFinite() && it >= 0.0 }
    if (raw.size < 2) return emptyList()
    return when {
        item.loadP50 == null -> raw
        item.validResponseCount != null && item.validResponseCount in 2..raw.size ->
            raw.take(item.validResponseCount)
        else -> emptyList()
    }
}

internal fun hasProvenLatencySpike(item: CheckHistoryItem): Boolean {
    if (isInconclusiveItem(item)) return false
    val typical = (item.idleP50 ?: item.pingMs)?.takeIf { it.isFinite() }?.roundToInt() ?: return false
    val peak = item.worstSpikeMs?.takeIf { it.isFinite() }?.roundToInt() ?: return false
    if (peak <= typical) return false
    val hasSpikeFinding = item.findings.any {
        it.kind == NetworkFinding.Kind.LATENCY_SPIKES &&
            (it.severity == NetworkFinding.Severity.WARNING || it.severity == NetworkFinding.Severity.NEGATIVE)
    }
    return hasSpikeFinding || (item.idleSpikeCount ?: 0) > 0
}

internal fun findHistoryItemForPoint(
    point: StabilitySummaryEvaluator.Point,
    entries: List<CheckHistoryItem>
): CheckHistoryItem? {
    val exactTimestamp = entries.filter { it.timestamp == point.capturedAtEpochMs }
    if (exactTimestamp.isEmpty()) return null
    if (exactTimestamp.size == 1) return exactTimestamp.first()
    val pointGameId = point.gameId
    if (pointGameId != null) {
        exactTimestamp.firstOrNull { it.gameId.equals(pointGameId, ignoreCase = true) }?.let { return it }
    }
    return exactTimestamp.firstOrNull { !isInconclusiveItem(it) } ?: exactTimestamp.first()
}

private const val DAY_MILLIS = 86_400_000L
