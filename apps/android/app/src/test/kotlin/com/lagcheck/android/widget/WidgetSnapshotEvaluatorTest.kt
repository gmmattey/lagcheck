package com.lagcheck.android.widget

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.session.CheckMode
import org.junit.Test

class WidgetSnapshotEvaluatorTest {

    @Test
    fun `remote game without embedded drawable or artwork path remains fresh`() {
        val capturedAt = 1_700_000_000_000L
        val result = WidgetSnapshotEvaluator.evaluate(
            capturedAt = capturedAt,
            gameId = "remote-igdb-999",
            gameName = "Mario Kart World",
            platform = "Nintendo",
            declaredExternalLink = "WIFI",
            regionLabel = "São Paulo",
            verdict = GameReadinessVerdict.READY.name,
            pingMs = 19.0,
            artworkDrawableName = null,
            artworkPath = null,
            now = capturedAt + 60_000L
        )

        assertThat(result).isInstanceOf(WidgetReadResult.Fresh::class.java)
        val state = (result as WidgetReadResult.Fresh).state
        assertThat(state.gameId).isEqualTo("remote-igdb-999")
        assertThat(state.artworkDrawableName).isNull()
        assertThat(state.artworkPath).isNull()
    }

    @Test
    fun `generic gaming and legacy snapshot without artworkPath remain fresh`() {
        val capturedAt = 1_700_000_000_000L
        val generic = WidgetSnapshotEvaluator.evaluate(
            capturedAt = capturedAt,
            gameId = "generic-gaming",
            gameName = "Conexão Geral",
            platform = "Mobile",
            declaredExternalLink = null,
            regionLabel = "São Paulo",
            verdict = GameReadinessVerdict.CAUTION.name,
            pingMs = 45.0,
            artworkDrawableName = "",
            artworkPath = null,
            now = capturedAt + 120_000L
        )
        assertThat(generic).isInstanceOf(WidgetReadResult.Fresh::class.java)

        val legacy = WidgetSnapshotEvaluator.evaluate(
            capturedAt = capturedAt,
            gameId = "valorant",
            gameName = "VALORANT",
            platform = "PC",
            declaredExternalLink = "ETHERNET",
            regionLabel = "São Paulo",
            verdict = GameReadinessVerdict.READY.name,
            pingMs = 14.0,
            artworkDrawableName = "game_valorant",
            artworkPath = null,
            now = capturedAt + 120_000L
        )
        assertThat(legacy).isInstanceOf(WidgetReadResult.Fresh::class.java)
        assertThat((legacy as WidgetReadResult.Fresh).state.artworkDrawableName).isEqualTo("game_valorant")
    }

    @Test
    fun `expiration uses strict four hour half-open interval`() {
        val capturedAt = 1_700_000_000_000L
        fun evalAt(now: Long) = WidgetSnapshotEvaluator.evaluate(
            capturedAt = capturedAt,
            gameId = "valorant",
            gameName = "VALORANT",
            platform = "PC",
            declaredExternalLink = null,
            regionLabel = "São Paulo",
            verdict = GameReadinessVerdict.READY.name,
            pingMs = 15.0,
            artworkDrawableName = null,
            artworkPath = null,
            now = now
        )

        assertThat(evalAt(capturedAt - 1L)).isEqualTo(WidgetReadResult.Expired)
        assertThat(evalAt(capturedAt)).isInstanceOf(WidgetReadResult.Fresh::class.java)
        assertThat(evalAt(capturedAt + WidgetSnapshotEvaluator.FOUR_HOURS - 1L))
            .isInstanceOf(WidgetReadResult.Fresh::class.java)
        assertThat(evalAt(capturedAt + WidgetSnapshotEvaluator.FOUR_HOURS))
            .isEqualTo(WidgetReadResult.Expired)
    }

    @Test
    fun `inconclusive or invalid ping returns empty and is not saveable`() {
        assertThat(WidgetSnapshotEvaluator.isSaveable(GameReadinessVerdict.INCONCLUSIVE, 20.0)).isFalse()
        assertThat(WidgetSnapshotEvaluator.isSaveable(GameReadinessVerdict.READY, null)).isFalse()
        assertThat(WidgetSnapshotEvaluator.isSaveable(GameReadinessVerdict.READY, 0.0)).isFalse()
        assertThat(WidgetSnapshotEvaluator.isSaveable(GameReadinessVerdict.READY, 18.0)).isTrue()

        val capturedAt = 1_700_000_000_000L
        val result = WidgetSnapshotEvaluator.evaluate(
            capturedAt = capturedAt,
            gameId = "valorant",
            gameName = "VALORANT",
            platform = "PC",
            declaredExternalLink = null,
            regionLabel = "São Paulo",
            verdict = GameReadinessVerdict.INCONCLUSIVE.name,
            pingMs = 15.0,
            artworkDrawableName = null,
            artworkPath = null,
            now = capturedAt + 1000L
        )
        assertThat(result).isEqualTo(WidgetReadResult.Empty)
    }

    @Test
    fun `calculateInSampleSize downsamples multi-megapixel drawables safely`() {
        val sampleSize = WidgetSnapshotStore.calculateInSampleSize(
            srcWidth = 2400,
            srcHeight = 1600,
            reqWidth = WidgetSnapshotStore.MAX_ARTWORK_WIDTH,
            reqHeight = WidgetSnapshotStore.MAX_ARTWORK_HEIGHT
        )
        assertThat(sampleSize).isAtLeast(4)
        assertThat(2400 / sampleSize).isAtMost(600)
    }

    @Test
    fun `completion policy clears widget on poor quality, measurement error, and inconclusive`() {
        assertThat(
            WidgetCompletionPolicy.decide(
                mode = CheckMode.COMPLETE,
                hasAbortReason = true,
                threwError = false,
                verdict = null,
                pingMs = null
            )
        ).isEqualTo(WidgetTerminalAction.CLEAR)

        assertThat(
            WidgetCompletionPolicy.decide(
                mode = CheckMode.COMPLETE,
                hasAbortReason = false,
                threwError = true,
                verdict = null,
                pingMs = null
            )
        ).isEqualTo(WidgetTerminalAction.CLEAR)

        assertThat(
            WidgetCompletionPolicy.decide(
                mode = CheckMode.COMPLETE,
                hasAbortReason = false,
                threwError = false,
                verdict = GameReadinessVerdict.INCONCLUSIVE,
                pingMs = 20.0
            )
        ).isEqualTo(WidgetTerminalAction.CLEAR)

        assertThat(
            WidgetCompletionPolicy.decide(
                mode = CheckMode.COMPLETE,
                hasAbortReason = false,
                threwError = false,
                verdict = GameReadinessVerdict.READY,
                pingMs = 20.0
            )
        ).isEqualTo(WidgetTerminalAction.SAVE)

        assertThat(
            WidgetCompletionPolicy.decide(
                mode = CheckMode.QUICK,
                hasAbortReason = false,
                threwError = false,
                verdict = GameReadinessVerdict.READY,
                pingMs = 20.0
            )
        ).isEqualTo(WidgetTerminalAction.KEEP)
    }

    @Test
    fun `jitter and packet loss preserve real values and sanitize invalid or legacy nulls`() {
        val capturedAt = 1_700_000_000_000L
        val valid = WidgetSnapshotEvaluator.evaluate(
            capturedAt = capturedAt,
            gameId = "valorant",
            gameName = "VALORANT",
            platform = "PC",
            declaredExternalLink = "ETHERNET",
            regionLabel = "São Paulo",
            verdict = GameReadinessVerdict.READY.name,
            pingMs = 28.0,
            artworkDrawableName = null,
            artworkPath = null,
            now = capturedAt + 10_000L,
            jitterMs = 2.4,
            packetLossPercent = 0.0
        ) as WidgetReadResult.Fresh
        assertThat(valid.state.jitterMs).isEqualTo(2.4)
        assertThat(valid.state.packetLossPercent).isEqualTo(0.0)

        val invalidMetrics = WidgetSnapshotEvaluator.evaluate(
            capturedAt = capturedAt,
            gameId = "valorant",
            gameName = "VALORANT",
            platform = "PC",
            declaredExternalLink = null,
            regionLabel = "São Paulo",
            verdict = GameReadinessVerdict.CAUTION.name,
            pingMs = 54.0,
            artworkDrawableName = null,
            artworkPath = null,
            now = capturedAt + 10_000L,
            jitterMs = Double.NaN,
            packetLossPercent = -1.0
        ) as WidgetReadResult.Fresh
        assertThat(invalidMetrics.state.jitterMs).isNull()
        assertThat(invalidMetrics.state.packetLossPercent).isNull()
    }
}
