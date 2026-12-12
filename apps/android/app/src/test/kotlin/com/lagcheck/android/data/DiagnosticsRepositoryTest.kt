package com.lagcheck.android.data

import com.google.common.truth.Truth.assertThat
import com.lagcheck.domain.rules.DiagnosticsHostKind
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReading
import com.lagcheck.domain.rules.DiagnosticsReadingResult
import com.lagcheck.domain.rules.DiagnosticsReadingStatus
import com.lagcheck.domain.rules.DiagnosticsTarget
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiagnosticsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleReading(
        protocol: DiagnosticsProtocol = DiagnosticsProtocol.UDP_STEAM_A2S,
        p50: Double? = 24.0
    ) = DiagnosticsReadingResult(
        ruleVersion = DiagnosticsReading.VERSION,
        protocol = protocol,
        status = if (p50 != null) DiagnosticsReadingStatus.COMPLETED else DiagnosticsReadingStatus.NO_RESPONSE,
        plannedCount = 20,
        validCount = if (p50 != null) 20 else 0,
        failureCount = if (p50 != null) 0 else 20,
        timeoutCount = if (p50 != null) 0 else 20,
        transportErrorCount = 0,
        invalidResponseCount = 0,
        p50Ms = p50,
        p95Ms = p50?.plus(4.0),
        minMs = p50?.minus(2.0),
        maxMs = p50?.plus(6.0),
        jitterMs = if (p50 != null) 1.5 else null,
        packetLossPercentage = if (p50 != null) 0.0 else 100.0,
        jitterFormula = DiagnosticsReading.JITTER_FORMULA,
        p95MinSamples = DiagnosticsReading.MINIMUM_P95_SAMPLES
    )

    @Test
    fun `saveTarget and removeTarget persist to diagnostics_saved_targets json and deduplicate by targetKey`() {
        val targetsFile = File(tempFolder.root, DiagnosticsRepository.TARGETS_FILE_NAME)
        val historyFile = File(tempFolder.root, DiagnosticsRepository.HISTORY_FILE_NAME)
        var now = 1_000_000L
        val repo = DiagnosticsRepository(targetsFile, historyFile) { now }

        val targetA = DiagnosticsTarget("play.exemplo.com", 27015, DiagnosticsHostKind.HOSTNAME)
        val targetB = DiagnosticsTarget("2001:db8::1", 7777, DiagnosticsHostKind.IPV6)

        repo.saveTarget(targetA, "Servidor 1")
        now += 1_000L
        repo.saveTarget(targetB)
        now += 1_000L
        repo.saveTarget(targetA, "Atualizado")

        assertThat(targetsFile.exists()).isTrue()
        assertThat(repo.savedTargets.value.map { it.targetKey }).containsExactly("[2001:db8::1]:7777", "play.exemplo.com:27015")
        assertThat(repo.savedTargets.value.first().label).isEqualTo("Atualizado")
        assertThat(repo.isTargetSaved(targetA.toTargetKey())).isTrue()

        // Reload from disk verifies persistence
        val reloaded = DiagnosticsRepository(targetsFile, historyFile) { now }
        assertThat(reloaded.savedTargets.value.map { it.targetKey }).containsExactly("play.exemplo.com:27015", "[2001:db8::1]:7777").inOrder()

        assertThat(reloaded.removeTarget(targetA.toTargetKey())).isTrue()
        assertThat(reloaded.removeTarget(targetA.toTargetKey())).isFalse()
        assertThat(reloaded.savedTargets.value.map { it.targetKey }).containsExactly("[2001:db8::1]:7777")
    }

    @Test
    fun `recordResult enforces 90 days and 100 entries per targetKey isolation and clearHistory preserves savedTargets`() {
        val targetsFile = File(tempFolder.root, DiagnosticsRepository.TARGETS_FILE_NAME)
        val historyFile = File(tempFolder.root, DiagnosticsRepository.HISTORY_FILE_NAME)
        val dayMs = 86_400_000L
        var now = 1_000_000_000_000L
        val repo = DiagnosticsRepository(targetsFile, historyFile) { now }

        val target1 = DiagnosticsTarget("1.1.1.1", 27015, DiagnosticsHostKind.IPV4)
        val target2 = DiagnosticsTarget("8.8.8.8", 27015, DiagnosticsHostKind.IPV4)
        repo.saveTarget(target1)

        // Old entry > 90 days ago
        repo.recordResult(target1, sampleReading(), "1.1.1.1", listOf("1.1.1.1"), "wifi")

        // Advance 91 days and write 105 entries for target1 + 2 entries for target2
        now += 91L * dayMs
        repeat(105) { i ->
            now += 10L
            repo.recordResult(
                target = target1,
                reading = sampleReading(DiagnosticsProtocol.TCP_CONNECT, 10.0 + i),
                usedIp = "1.1.1.1",
                resolvedIps = listOf("1.1.1.1"),
                networkType = "wifi"
            )
        }
        repeat(2) {
            now += 10L
            repo.recordResult(
                target = target2,
                reading = sampleReading(DiagnosticsProtocol.UDP_STEAM_A2S, 30.0),
                usedIp = "8.8.8.8",
                resolvedIps = listOf("8.8.8.8"),
                networkType = "cellular"
            )
        }

        assertThat(historyFile.exists()).isTrue()
        assertThat(repo.historyForTarget(target1.toTargetKey())).hasSize(100)
        assertThat(repo.historyForTarget(target2.toTargetKey())).hasSize(2)
        // Old entry (> 90 days) was evicted
        assertThat(repo.history.value).hasSize(102)

        // Reload from disk verifies persistence
        val reloaded = DiagnosticsRepository(targetsFile, historyFile) { now }
        assertThat(reloaded.history.value).hasSize(102)
        assertThat(reloaded.history.value.first().targetKey).isEqualTo(target2.toTargetKey())

        // clearHistory removes history only, never savedTargets, and never creates legacy files
        reloaded.clearHistory()
        assertThat(reloaded.history.value).isEmpty()
        assertThat(historyFile.exists()).isFalse()
        assertThat(reloaded.savedTargets.value.map { it.targetKey }).containsExactly("1.1.1.1:27015")
        assertThat(File(tempFolder.root, "measurement_history.json").exists()).isFalse()
    }
}
