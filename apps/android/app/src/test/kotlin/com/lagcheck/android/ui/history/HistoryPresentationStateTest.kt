package com.lagcheck.android.ui.history

import com.google.common.truth.Truth.assertThat
import com.lagcheck.android.data.CheckHistoryItem
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.NetworkFinding
import org.junit.Test

class HistoryPresentationStateTest {

    @Test
    fun changingNetworkUsesTheRecordedRegionAndFiltersBothChartAndRows() {
        val wifi = (1..3).map { sampleItem("wifi-$it", NOW - it * DAY, 23.0) }
        val cellular = sampleItem("mobile", NOW - 1000, 37.0).copy(observedNetwork = "CELLULAR", regionId = "eu-west-1")
        val records = wifi + cellular
        val all = buildHistoryPresentationState(records, 14, null, NOW)
        assertThat(all.contextRegionId).isEqualTo("eu-west-1")
        val filtered = buildHistoryPresentationState(records, 14, null, NOW, selectedNetwork = "WIFI")
        assertThat(filtered.contextRegionId).isEqualTo("sa-east-1")
        val trend = filtered.mode as HistoryPresentationMode.EvolutionReady
        assertThat(trend.listEntries).hasSize(3)
        assertThat(trend.summary.totalComparableCount).isEqualTo(3)
    }

    @Test
    fun emptyHistoryProducesEmptyState() {
        val state = buildHistoryPresentationState(
            historyItems = emptyList(),
            selectedWindowDays = 14,
            selectedGameId = null,
            nowEpochMs = NOW
        )

        assertThat(state.mode).isEqualTo(HistoryPresentationMode.Empty)
        assertThat(state.showPeriodSelector).isFalse()
    }

    @Test
    fun singleValidCheckProducesBelowThresholdWithoutDuplicationAndExtractsRestSeries() {
        val item = sampleItem(
            id = "one",
            timestamp = NOW - 60_000L,
            pingMs = 16.0,
            idleP50 = 16.0,
            loadP50 = 28.0,
            worstSpikeMs = 82.0,
            idleSpikeCount = 2,
            validResponseCount = 5,
            latencySeries = listOf(16.0, 15.0, 17.0, 82.0, 16.0, 30.0, 45.0, 50.0),
            verdict = GameReadinessVerdict.CAUTION
        )

        val state = buildHistoryPresentationState(
            historyItems = listOf(item),
            selectedWindowDays = 14,
            selectedGameId = null,
            nowEpochMs = NOW
        )

        val mode = state.mode as HistoryPresentationMode.BelowThreshold
        assertThat(mode.heroItem.id).isEqualTo("one")
        assertThat(mode.comparableCount).isEqualTo(0) // validResponseCount = 5 (< 10) is not comparable
        assertThat(mode.remainingEntries).isEmpty()

        val validCountItem = item.copy(
            validResponseCount = 12,
            latencySeries = List(12) { 16.0 } + List(12) { 45.0 }
        )
        val restSeries = extractRestLatencySeries(validCountItem)
        assertThat(restSeries).hasSize(12)
        assertThat(restSeries.all { it == 16.0 }).isTrue()
        assertThat(hasProvenLatencySpike(validCountItem)).isTrue()
    }

    @Test
    fun loadMeasuredWithoutValidResponseCountDoesNotLeakLoadIntoRestSeries() {
        val legacyLoadItem = sampleItem(
            id = "legacy-load",
            timestamp = NOW - 60_000L,
            pingMs = 20.0,
            idleP50 = 20.0,
            loadP50 = 60.0,
            validResponseCount = null,
            latencySeries = listOf(20.0, 21.0, 60.0, 65.0)
        )

        assertThat(extractRestLatencySeries(legacyLoadItem)).isEmpty()
    }

    @Test
    fun inconclusiveItemIsIsolatedFromEvolutionAndHasNoRestCurve() {
        val valid1 = sampleItem(id = "v1", timestamp = NOW - 3 * DAY, pingMs = 20.0)
        val valid2 = sampleItem(id = "v2", timestamp = NOW - 2 * DAY, pingMs = 22.0)
        val valid3 = sampleItem(id = "v3", timestamp = NOW - 1 * DAY, pingMs = 18.0)
        val inconclusive = sampleItem(
            id = "inc",
            timestamp = NOW - 10_000L,
            pingMs = null,
            verdict = GameReadinessVerdict.INCONCLUSIVE,
            validResponseCount = 2,
            latencySeries = listOf(99.0, 120.0)
        )

        val state = buildHistoryPresentationState(
            historyItems = listOf(valid1, valid2, valid3, inconclusive),
            selectedWindowDays = 14,
            selectedGameId = null,
            nowEpochMs = NOW
        )

        val mode = state.mode as HistoryPresentationMode.EvolutionReady
        assertThat(mode.summary.totalComparableCount).isEqualTo(3)
        assertThat(mode.summary.inconclusiveCount).isEqualTo(1)
        assertThat(mode.listEntries.map { it.id }).containsExactly("inc", "v3", "v2", "v1").inOrder()
        assertThat(isInconclusiveItem(inconclusive)).isTrue()
        assertThat(extractRestLatencySeries(inconclusive)).isEmpty()
        assertThat(hasProvenLatencySpike(inconclusive)).isFalse()
    }

    @Test
    fun latestGameDoesNotInheritAnotherGamesTrend() {
        val generalChecks = (1..4).map { idx ->
            sampleItem(
                id = "gen-$idx",
                gameId = "generic-gaming",
                gameName = "Conexão Geral",
                timestamp = NOW - idx * DAY,
                pingMs = 20.0 + idx
            )
        }
        val latestOtherGame = sampleItem(
            id = "cod-1",
            gameId = "call-of-duty-mobile",
            gameName = "Call of Duty: Warzone Mobile",
            timestamp = NOW - 1_000L,
            pingMs = 21.0
        )

        val state = buildHistoryPresentationState(
            historyItems = generalChecks + latestOtherGame,
            selectedWindowDays = 14,
            selectedGameId = null,
            nowEpochMs = NOW
        )

        val mode = state.mode as HistoryPresentationMode.BelowThreshold
        assertThat(mode.heroItem.id).isEqualTo("cod-1")
        assertThat(mode.comparableCount).isEqualTo(1)
        assertThat(mode.remainingEntries).hasSize(4)
        val filtered = buildHistoryPresentationState(generalChecks + latestOtherGame, 14, "generic-gaming", NOW)
        val trend = filtered.mode as HistoryPresentationMode.EvolutionReady
        assertThat(trend.summary.totalComparableCount).isEqualTo(4)
    }

    @Test
    fun switchingGameFilterUpdatesModeAndList() {
        val generalChecks = (1..3).map { idx ->
            sampleItem(
                id = "gen-$idx",
                gameId = "generic-gaming",
                gameName = "Conexão Geral",
                timestamp = NOW - idx * DAY,
                pingMs = 20.0 + idx
            )
        }
        val codCheck = sampleItem(
            id = "cod-1",
            gameId = "call-of-duty-mobile",
            gameName = "Call of Duty: Warzone Mobile",
            timestamp = NOW - 500L,
            pingMs = 21.0
        )

        val filteredState = buildHistoryPresentationState(
            historyItems = generalChecks + codCheck,
            selectedWindowDays = 14,
            selectedGameId = "call-of-duty-mobile",
            nowEpochMs = NOW
        )

        val mode = filteredState.mode as HistoryPresentationMode.BelowThreshold
        assertThat(filteredState.effectiveGameId).isEqualTo("call-of-duty-mobile")
        assertThat(mode.heroItem.id).isEqualTo("cod-1")
        assertThat(mode.comparableCount).isEqualTo(1)
        assertThat(mode.missingComparableCount).isEqualTo(2)
        assertThat(mode.remainingEntries).isEmpty()
    }

    @Test
    fun switchingPeriodAllowsRecoveringEvolutionWhenSevenDaysDropsBelowThree() {
        val old1 = sampleItem(id = "o1", timestamp = NOW - 10 * DAY, pingMs = 24.0)
        val old2 = sampleItem(id = "o2", timestamp = NOW - 9 * DAY, pingMs = 22.0)
        val recent = sampleItem(id = "r1", timestamp = NOW - 1 * DAY, pingMs = 19.0)

        val sevenDayState = buildHistoryPresentationState(
            historyItems = listOf(old1, old2, recent),
            selectedWindowDays = 7,
            selectedGameId = null,
            nowEpochMs = NOW
        )
        assertThat(sevenDayState.mode).isInstanceOf(HistoryPresentationMode.BelowThreshold::class.java)
        assertThat(sevenDayState.showPeriodSelector).isTrue()

        val fourteenDayState = buildHistoryPresentationState(
            historyItems = listOf(old1, old2, recent),
            selectedWindowDays = 14,
            selectedGameId = null,
            nowEpochMs = NOW
        )
        assertThat(fourteenDayState.mode).isInstanceOf(HistoryPresentationMode.EvolutionReady::class.java)
    }

    @Test
    fun provenSpikeRequiresSpikeEvidence() {
        val readyWithSmallVariance = sampleItem(
            id = "ready",
            timestamp = NOW - 10_000L,
            pingMs = 20.0,
            idleP50 = 20.0,
            worstSpikeMs = 24.0,
            idleSpikeCount = 0,
            verdict = GameReadinessVerdict.READY
        )
        assertThat(hasProvenLatencySpike(readyWithSmallVariance)).isFalse()

        val cautionWithFinding = sampleItem(
            id = "caution-spike",
            timestamp = NOW - 10_000L,
            pingMs = 16.0,
            idleP50 = 16.0,
            worstSpikeMs = 82.0,
            idleSpikeCount = 2,
            verdict = GameReadinessVerdict.CAUTION,
            findings = listOf(
                NetworkFinding(
                    kind = NetworkFinding.Kind.LATENCY_SPIKES,
                    severity = NetworkFinding.Severity.WARNING,
                    label = "Picos intermitentes de latência"
                )
            )
        )
        assertThat(hasProvenLatencySpike(cautionWithFinding)).isTrue()
    }

    @Test
    fun findHistoryItemForPointMatchesTimestampAndGame() {
        val itemA = sampleItem(id = "a", gameId = "fortnite", timestamp = NOW - DAY, pingMs = 20.0)
        val itemB = sampleItem(id = "b", gameId = "valorant", timestamp = NOW - 2 * DAY, pingMs = 25.0)
        val itemC = sampleItem(id = "c", gameId = "fortnite", timestamp = NOW - 3 * DAY, pingMs = 22.0)

        val state = buildHistoryPresentationState(
            historyItems = listOf(
                itemA,
                sampleItem(id = "a2", gameId = "fortnite", timestamp = NOW - 4 * DAY, pingMs = 23.0),
                itemC,
                itemB
            ),
            selectedWindowDays = 14,
            selectedGameId = "fortnite",
            nowEpochMs = NOW
        )
        val mode = state.mode as HistoryPresentationMode.EvolutionReady
        val matched = findHistoryItemForPoint(mode.summary.points.last(), listOf(itemA, itemB, itemC))
        assertThat(matched?.id).isEqualTo("a")
    }

    private fun sampleItem(
        id: String,
        timestamp: Long,
        pingMs: Double?,
        gameId: String = "fortnite",
        gameName: String = "Fortnite",
        verdict: GameReadinessVerdict = GameReadinessVerdict.READY,
        validResponseCount: Int? = 30,
        idleP50: Double? = pingMs,
        loadP50: Double? = null,
        worstSpikeMs: Double? = pingMs,
        idleSpikeCount: Int? = 0,
        latencySeries: List<Double> = emptyList(),
        findings: List<NetworkFinding> = emptyList()
    ) = CheckHistoryItem(
        id = id,
        gameId = gameId,
        gameName = gameName,
        platform = "Mobile",
        connectionType = "Wi-Fi",
        declaredExternalLink = null,
        profileRuleVersion = "readiness-v3.0",
        regionId = "sa-east-1",
        observedNetwork = "WIFI",
        validResponseCount = validResponseCount,
        timestamp = timestamp,
        verdict = verdict,
        score = if (verdict == GameReadinessVerdict.INCONCLUSIVE) 0 else 88,
        pingMs = pingMs,
        jitterMs = if (pingMs == null) null else 3.0,
        packetLossPercentage = if (pingMs == null) null else 0.0,
        worstSpikeMs = worstSpikeMs,
        primaryWeight = "Rota estável",
        suitableUses = emptyList(),
        latencySeries = latencySeries,
        findings = findings,
        idleP50 = idleP50,
        loadP50 = loadP50,
        idleSpikeCount = idleSpikeCount
    )

    private companion object {
        const val DAY = 86_400_000L
        const val NOW = 100 * DAY
    }
}
