package com.lagcheck.domain.rules

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.model.QualityProfileId
import com.lagcheck.domain.model.thinnedForDisplay
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.ProbeSample
import org.junit.Test

/** Portado de DeepCheckEvaluatorTests.swift (carga v2). */
class DeepCheckEvaluatorTest {
    private val br = QualityProfileId.BATTLE_ROYALE_COMPETITIVE

    private fun deep(rest: List<com.lagcheck.domain.model.ProbeSample>, load: List<com.lagcheck.domain.model.ProbeSample>?, profile: QualityProfileId = br): DeepCheckResult =
        (DeepCheckEvaluator.evaluate(rest, load, profile) as DeepCheckEvaluation.Completed).result

    @Test fun restScoreIsPreservedAndImpactIsP50Delta() {
        val rest = received(30, 30.0)
        val r = deep(rest, received(30, 93.0))
        assertThat(r.restResult).isEqualTo(completed(rest))
        assertThat(r.restResult.finalScore).isEqualTo(100)
        assertThat(r.metrics.load?.p50Milliseconds).isEqualTo(93.0)
        val impact = r.metrics.loadImpact!!
        assertThat(impact.increaseMilliseconds).isEqualTo(63.0)
        assertThat(impact.ruleVersion).isEqualTo("deep-load-impact-v5")
        assertThat(impact.classification).isEqualTo(LoadImpactClassification.MATERIAL)
        assertThat(impact.tier).isEqualTo(LoadDegradationTier.SEVERE)
    }

    @Test fun ruleV3Vectors() {
        val br = QualityProfileId.BATTLE_ROYALE_COMPETITIVE
        fun c(p: Double, j: Double, l: Double, s: Int) = DeepCheckLoadImpactRuleV5.classify(br, p, j, l, s)
        assertThat(c(5.0, 2.0, 0.0, 0)).isEqualTo(LoadDegradationTier.LIGHT)
        assertThat(c(12.0, 5.0, 0.0, 0)).isEqualTo(LoadDegradationTier.LIGHT)
        assertThat(c(22.0, 6.0, 0.0, 0)).isEqualTo(LoadDegradationTier.MATERIAL)
        assertThat(c(10.0, 10.0, 0.0, 0)).isEqualTo(LoadDegradationTier.MATERIAL)
        // Δperda em pacotes (Decisão 136, v4): 1 pacote é ruído, 2 é material, 3 é severo no BR.
        assertThat(c(10.0, 2.0, 100.0 / 60.0, 0)).isEqualTo(LoadDegradationTier.LIGHT)
        assertThat(c(10.0, 2.0, 200.0 / 60.0, 0)).isEqualTo(LoadDegradationTier.MATERIAL)
        assertThat(c(10.0, 2.0, 300.0 / 60.0, 0)).isEqualTo(LoadDegradationTier.SEVERE)
        assertThat(DeepCheckLoadImpactRuleV5.extraLostPackets(200.0 / 60.0)).isEqualTo(2)
        // Limites exatos com ≥.
        assertThat(c(4.9, 0.0, 0.0, 0)).isEqualTo(LoadDegradationTier.NONE)
        assertThat(c(14.9, 0.0, 0.0, 0)).isEqualTo(LoadDegradationTier.LIGHT)
        assertThat(c(15.0, 0.0, 0.0, 0)).isEqualTo(LoadDegradationTier.MATERIAL)
        assertThat(c(35.0, 0.0, 0.0, 0)).isEqualTo(LoadDegradationTier.SEVERE)
        assertThat(c(5.0, 0.0, 0.0, 2)).isEqualTo(LoadDegradationTier.MATERIAL)
        assertThat(c(5.0, 0.0, 0.0, 4)).isEqualTo(LoadDegradationTier.SEVERE)
        assertThat(c(45.0, 25.0, 6.0, 4)).isEqualTo(LoadDegradationTier.SEVERE)
    }

    @Test fun failedLoadKeepsRestWithoutImpact() {
        val r = deep(received(30, 30.0), null)
        assertThat(r.restResult.finalScore).isEqualTo(100)
        assertThat(r.metrics.load).isNull()
        assertThat(r.metrics.loadImpact).isNull()
    }

    @Test fun insufficientLoadResponsesMakeTheWholeCheckInconclusive() {
        val e = DeepCheckEvaluator.evaluate(received(30, 30.0), received(9, 90.0) + timeouts(21, 9), br)
        assertThat(e).isInstanceOf(DeepCheckEvaluation.Inconclusive::class.java)
        assertThat((e as DeepCheckEvaluation.Inconclusive).reason.name).isEqualTo("POOR_SAMPLE_QUALITY")
    }

    @Test fun insufficientRestMakesEverythingInconclusive() {
        val e = DeepCheckEvaluator.evaluate(received(9, 30.0) + timeouts(21, 9), received(30, 90.0), br)
        e as DeepCheckEvaluation.Inconclusive
        assertThat(e.diagnostics.validResponseCount).isEqualTo(9)
    }

    @Test fun negativeImpactIsDescriptive() {
        val r = deep(received(30, 93.0), received(30, 30.0))
        assertThat(r.metrics.loadImpact?.increaseMilliseconds).isEqualTo(-63.0)
        assertThat(r.metrics.loadImpact?.classification).isEqualTo(LoadImpactClassification.DESCRIPTIVE)
    }

    @Test fun materialityUsesRawTwentyMsBoundary() {
        val rest = received(30, 30.0)
        val below = deep(rest, received(30, 49.999)).metrics.loadImpact!!
        val at = deep(rest, received(30, 50.0)).metrics.loadImpact!!
        assertThat(below.classification).isEqualTo(LoadImpactClassification.DESCRIPTIVE)
        assertThat(at.classification).isEqualTo(LoadImpactClassification.MATERIAL)
        assertThat(deep(rest, received(30, 49.999)).restResult).isEqualTo(deep(rest, received(30, 50.0)).restResult)
    }

    @Test fun everyProfileUsesItsOwnRestRule() {
        val rest = received(30, 70.0)
        val load = received(30, 95.0)
        for (p in QualityProfileId.entries) {
            val r = deep(rest, load, p)
            assertThat(r.restResult).isEqualTo(completed(rest, p))
            assertThat(r.metrics.loadImpact?.increaseMilliseconds).isEqualTo(25.0)
            assertThat(r.metrics.loadImpact?.classification).isEqualTo(LoadImpactClassification.MATERIAL)
        }
    }

    @Test fun bufferbloatGradeThresholdBoundaries() {
        assertThat(BufferbloatRuleV1.VERSION).isEqualTo("bufferbloat-grade-v1")
        
        // Exact thresholds and edge cases
        assertThat(BufferbloatGrade.fromIncrease(-5.0)).isEqualTo(BufferbloatGrade.A_PLUS)
        assertThat(BufferbloatGrade.fromIncrease(0.0)).isEqualTo(BufferbloatGrade.A_PLUS)
        assertThat(BufferbloatGrade.fromIncrease(2.0)).isEqualTo(BufferbloatGrade.A_PLUS)
        assertThat(BufferbloatGrade.fromIncrease(2.001)).isEqualTo(BufferbloatGrade.A)
        assertThat(BufferbloatGrade.fromIncrease(5.0)).isEqualTo(BufferbloatGrade.A)
        assertThat(BufferbloatGrade.fromIncrease(5.01)).isEqualTo(BufferbloatGrade.B)
        assertThat(BufferbloatGrade.fromIncrease(15.0)).isEqualTo(BufferbloatGrade.B)
        assertThat(BufferbloatGrade.fromIncrease(15.001)).isEqualTo(BufferbloatGrade.C)
        assertThat(BufferbloatGrade.fromIncrease(35.0)).isEqualTo(BufferbloatGrade.C)
        assertThat(BufferbloatGrade.fromIncrease(35.01)).isEqualTo(BufferbloatGrade.D)
        assertThat(BufferbloatGrade.fromIncrease(60.0)).isEqualTo(BufferbloatGrade.D)
        assertThat(BufferbloatGrade.fromIncrease(60.001)).isEqualTo(BufferbloatGrade.F)
        assertThat(BufferbloatGrade.fromIncrease(120.0)).isEqualTo(BufferbloatGrade.F)
    }

    @Test fun bufferbloatIntegratedInDeepCheckResult() {
        val rest = received(30, 20.0)
        val load = received(30, 23.0) // delta = +3.0 -> Grade A
        val result = deep(rest, load)
        assertThat(result.metrics.loadImpact?.bufferbloatGrade).isEqualTo(BufferbloatGrade.A)
    }

    // Decisão 185: a série sob carga tem tamanho variável; perda e picos valem "por 60 envios".
    private fun series(count: Int, lost: Int, spikes: Int) = List(count) {
        when {
            it < lost -> com.lagcheck.domain.model.ProbeSample(it, outcome = com.lagcheck.domain.model.ProbeOutcome.TIMEOUT)
            else -> com.lagcheck.domain.model.ProbeSample(
                it, if (it >= count - spikes) 250.0 else 30.0, com.lagcheck.domain.model.ProbeOutcome.RECEIVED
            )
        }
    }

    @Test fun denseLoadSeriesCountsLossAndSpikesAsRates() {
        val impact = deep(received(60, 30.0), series(600, lost = 6, spikes = 6)).metrics.loadImpact!!
        assertThat(impact.deltaLossPercentage).isWithin(0.001).of(1.0)
        assertThat(impact.deltaSpikesCount).isEqualTo(1)
        assertThat(impact.tier).isEqualTo(LoadDegradationTier.NONE)
        val bad = deep(received(60, 30.0), series(600, lost = 30, spikes = 0)).metrics.loadImpact!!
        assertThat(bad.tier).isEqualTo(LoadDegradationTier.SEVERE)
    }

    @Test fun shortLoadSeriesStillCountsRealPackets() {
        val impact = deep(received(60, 30.0), series(30, lost = 2, spikes = 0)).metrics.loadImpact!!
        assertThat(DeepCheckLoadImpactRuleV5.extraLostPackets(impact.deltaLossPercentage!!)).isEqualTo(2)
    }

    @Test fun jitterUnderLoadComparesOnlySamplesFromTheSamePort() {
        // Duas portas com caminhos de 30 ms e 50 ms, ambas estáveis: não há jitter.
        val load = List(60) { ProbeSample(it, if (it % 2 == 0) 30.0 else 50.0, ProbeOutcome.RECEIVED, lane = it % 2) }
        assertThat(deep(received(60, 30.0), load).metrics.load!!.jitterMilliseconds).isWithin(0.001).of(0.0)
    }

    @Test fun thinnedSeriesKeepsAtMostSixtyPointsInOrder() {
        val thinned = received(600, 30.0).thinnedForDisplay()
        assertThat(thinned).hasSize(60)
        assertThat(thinned.map { it.sequence }).isInStrictOrder()
        assertThat(received(30, 30.0).thinnedForDisplay()).hasSize(30)
    }
}
