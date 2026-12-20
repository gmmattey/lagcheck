package com.lagcheck.domain.presentation

import com.lagcheck.domain.model.GameReadinessAssessment
import com.lagcheck.domain.model.GameReadinessEvaluation
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.MeasurementConfidence
import com.lagcheck.domain.model.NetworkFinding
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.rules.PrimaryCause
import com.lagcheck.domain.util.currentTimeMillis

enum class ReadinessLanguage { PT_BR, EN, ES }

/**
 * Converte a avaliação sem copy do domínio no modelo que a UI consome, localizando as chaves.
 * Telemetria de rádio entra como fato observado (banda, sinal), nunca como causa (Decisão 50).
 */
object ReadinessPresenter {

    fun present(
        assessment: GameReadinessAssessment,
        language: ReadinessLanguage = ReadinessLanguage.PT_BR,
        platform: String,
        connectionType: String,
        declaredExternalLink: com.lagcheck.domain.model.ExternalEquipmentLink? = null,
        destinationName: String,
        confidence: MeasurementConfidence = MeasurementConfidence.HIGH,
        latencySeries: List<Double> = emptyList(),
        radio: RadioTelemetrySnapshot? = null,
        regionLabel: String = "",
        regionIsGameScope: Boolean = false,
        loadStartIndex: Int? = null,
        metrics: com.lagcheck.domain.rules.DeepCheckMetrics? = null,
        timestamp: Long = currentTimeMillis()
    ): GameReadinessEvaluation {
        val table = table(language)
        fun t(key: String) = table[key] ?: key

        val findings = assessment.findings.map {
            NetworkFinding(it.kind, it.severity, t(it.labelKey), it.detail)
        } + radioFindings(radio, language)

        return GameReadinessEvaluation(
            verdict = assessment.verdict,
            headline = t(assessment.headlineKey),
            subtitle = t(assessment.subtitleKey),
            score = assessment.score ?: 0,
            primaryWeight = primaryWeight(assessment, language),
            suitableUses = suitableUses(assessment.verdict, language),
            pingMs = assessment.pingMs,
            jitterMs = assessment.jitterMs,
            packetLossPercentage = assessment.packetLossPercentage,
            worstSpikeMs = assessment.worstSpikeMs,
            isUnderLoadAffected = assessment.isUnderLoadAffected,
            findings = findings,
            latencySeries = latencySeries,
            platform = platform,
            connectionType = connectionType,
            declaredExternalLink = declaredExternalLink,
            destinationName = destinationName,
            confidence = when (confidence) {
                MeasurementConfidence.HIGH -> when (language) { ReadinessLanguage.PT_BR -> "alta"; ReadinessLanguage.EN -> "high"; ReadinessLanguage.ES -> "alta" }
                MeasurementConfidence.MEDIUM -> when (language) { ReadinessLanguage.PT_BR -> "média"; ReadinessLanguage.EN -> "medium"; ReadinessLanguage.ES -> "media" }
            },
            timestamp = timestamp,
            radioTelemetry = radio,
            recommendations = assessment.recommendations.map { RecommendationCopy.localize(it.key, language) },
            stabilityRatio = assessment.stabilityRatio,
            stabilitySummary = t(assessment.stabilitySummaryKey),
            regionLabel = regionLabel,
            regionIsGameScope = regionIsGameScope,
            loadStartIndex = loadStartIndex,
            metrics = metrics
        )
    }

    /**
     * Texto de um resultado reaberto do histórico, que guarda só o veredito. Genérico por veredito: não afirma
     * nada além dele (o texto específico, como "perda de pacotes", só existe na hora da medição).
     */
    fun verdictCopy(verdict: GameReadinessVerdict, language: ReadinessLanguage): Pair<String, String> {
        val table = table(language)
        val (headline, subtitle) = when (verdict) {
            GameReadinessVerdict.READY -> "game_readiness.verdict.ready.headline" to "game_readiness.verdict.ready.stable"
            GameReadinessVerdict.CAUTION -> "game_readiness.verdict.caution.headline" to "game_readiness.verdict.caution.general"
            GameReadinessVerdict.NOT_READY -> "game_readiness.verdict.not_ready.headline" to "game_readiness.verdict.not_ready.risk"
            GameReadinessVerdict.INCONCLUSIVE -> "game_readiness.verdict.inconclusive.headline" to "game_readiness.verdict.inconclusive.subtitle"
        }
        return (table[headline] ?: headline) to (table[subtitle] ?: subtitle)
    }

    /** Nome localizado do tipo de NAT (mesmas chaves do iOS). */
    fun natLabel(type: com.lagcheck.domain.model.NatType, language: ReadinessLanguage): String = table(language)[type.titleKey] ?: type.shortLabel

    /** Texto localizado de uma chave `network.band.*` do iOS. */
    fun bandText(key: String, language: ReadinessLanguage): String = table(language)[key] ?: key

    /** O que o Teste Completo comprovou nesta medição (textos prontos no idioma ativo). */
    fun whatItProves(
        language: ReadinessLanguage,
        loadMeasured: Boolean,
        isInconclusive: Boolean = false
    ): List<String> = if (isInconclusive) {
        listOf(
            when (language) {
                ReadinessLanguage.PT_BR -> "Quantas respostas UDP válidas chegaram até a região medida antes do encerramento."
                ReadinessLanguage.EN -> "How many valid UDP replies arrived from the measured region before the test ended."
                ReadinessLanguage.ES -> "Cuántas respuestas UDP válidas llegaron desde la región medida antes de finalizar."
            }
        )
    } else {
        buildList {
            add(
                when (language) {
                    ReadinessLanguage.PT_BR -> "Latência, variação (jitter) e perda de pacotes em repouso até a região medida via UDP."
                    ReadinessLanguage.EN -> "Latency, jitter, and packet loss at rest to the measured region over UDP."
                    ReadinessLanguage.ES -> "Latencia, variación (jitter) y pérdida de paquetes en reposo hasta la región medida por UDP."
                }
            )
            if (loadMeasured) {
                add(
                    when (language) {
                        ReadinessLanguage.PT_BR -> "Como a conexão responde quando a rede fica ocupada por download simultâneo."
                        ReadinessLanguage.EN -> "How the connection responds while the network is busy with a simultaneous download."
                        ReadinessLanguage.ES -> "Cómo responde la conexión cuando la red está ocupada por una descarga simultánea."
                    }
                )
            }
        }
    }

    /** Limites honestos do que o Teste Completo não comprova (textos prontos no idioma ativo). */
    fun whatItDoesNotProve(
        language: ReadinessLanguage,
        isEstimate: Boolean = false,
        loadMeasured: Boolean = true
    ): List<String> = buildList {
        add(
            when (language) {
                ReadinessLanguage.PT_BR -> "Não é o ping real do servidor da sua partida nem garante desempenho futuro."
                ReadinessLanguage.EN -> "It is not the real ping of your match server and does not guarantee future performance."
                ReadinessLanguage.ES -> "No es el ping real del servidor de tu partida ni garantiza el rendimiento futuro."
            }
        )
        add(
            when (language) {
                ReadinessLanguage.PT_BR -> "Não identifica se uma falha veio do roteador local ou da operadora sem medição local separada."
                ReadinessLanguage.EN -> "It does not identify whether an issue came from your local router or ISP without a separate local check."
                ReadinessLanguage.ES -> "No identifica si una falla vino del router local o del proveedor sin una medición local aparte."
            }
        )
        if (isEstimate) {
            add(
                when (language) {
                    ReadinessLanguage.PT_BR -> "Para este jogo sem versão nativa de PC, o resultado é uma estimativa regional medida pelo computador."
                    ReadinessLanguage.EN -> "For this game without a native PC version, the result is a regional estimate measured from your computer."
                    ReadinessLanguage.ES -> "Para este juego sin versión nativa de PC, el resultado es una estimación regional medida desde tu computadora."
                }
            )
        }
        if (!loadMeasured) {
            add(
                when (language) {
                    ReadinessLanguage.PT_BR -> "Não avaliou o comportamento da conexão sob carga simultânea."
                    ReadinessLanguage.EN -> "It did not evaluate how the connection behaves under simultaneous load."
                    ReadinessLanguage.ES -> "No evaluó cómo se comporta la conexión bajo carga simultánea."
                }
            )
        }
    }

    private fun table(language: ReadinessLanguage) = when (language) {
        ReadinessLanguage.PT_BR -> ReadinessCopyTable.pt_br
        ReadinessLanguage.EN -> ReadinessCopyTable.en
        ReadinessLanguage.ES -> ReadinessCopyTable.es
    }

    private fun primaryWeight(a: GameReadinessAssessment, lang: ReadinessLanguage): String {
        if (a.verdict == GameReadinessVerdict.INCONCLUSIVE) {
            return table(lang)["game_readiness.finding.insufficient_samples"] ?: "—"
        }
        val cause = a.primaryCause
        val (pt, en, es) = when (cause) {
            PrimaryCause.PACKET_LOSS -> Triple("Perda de pacotes na rota", "Packet loss on route", "Pérdida de paquetes en la ruta")
            PrimaryCause.HIGH_LATENCY -> Triple("Latência acima do ideal", "Latency above target", "Latencia por encima del objetivo")
            PrimaryCause.SEVERE_SPIKES -> Triple("Picos de latência", "Latency spikes", "Picos de latencia")
            PrimaryCause.HIGH_JITTER -> Triple("Variação de latência (jitter)", "Latency variation (jitter)", "Variación de latencia (jitter)")
            PrimaryCause.LOAD_DEGRADATION, PrimaryCause.LOAD_INSTABILITY ->
                Triple("Degradação sob carga", "Degradation under load", "Degradación bajo carga")
            PrimaryCause.OUT_OF_ORDER -> Triple("Pacotes fora de ordem", "Out-of-order packets", "Paquetes fuera de orden")
            PrimaryCause.TAIL_LATENCY -> Triple("Latência de cauda", "Tail latency", "Latencia de cola")
            PrimaryCause.STABLE_CONNECTION, null -> Triple("Rota estável", "Stable route", "Ruta estable")
        }
        return when (lang) { ReadinessLanguage.PT_BR -> pt; ReadinessLanguage.EN -> en; ReadinessLanguage.ES -> es }
    }

    private fun suitableUses(verdict: GameReadinessVerdict, lang: ReadinessLanguage): List<String> {
        val ranked = when (lang) { ReadinessLanguage.EN -> "Ranked"; else -> "Ranked" }
        val casual = "Casual"
        val party = "Party"
        val turn = when (lang) {
            ReadinessLanguage.PT_BR -> "Jogos por turno"
            ReadinessLanguage.EN -> "Turn-based"
            ReadinessLanguage.ES -> "Juegos por turnos"
        }
        return when (verdict) {
            GameReadinessVerdict.READY -> listOf(ranked, casual, party)
            GameReadinessVerdict.CAUTION -> listOf(casual, party)
            GameReadinessVerdict.NOT_READY -> listOf(party, turn)
            GameReadinessVerdict.INCONCLUSIVE -> listOf("—")
        }
    }

    /** Fatos de enlace local observados pelo Android. Não afirmam causa do lag. */
    private fun radioFindings(radio: RadioTelemetrySnapshot?, lang: ReadinessLanguage): List<NetworkFinding> {
        val wifi = radio?.wifiDetails ?: return emptyList()
        val ghz = when (wifi.band) {
            RadioTelemetrySnapshot.WifiBand.BAND_2_4_GHZ -> "2.4 GHz"
            RadioTelemetrySnapshot.WifiBand.BAND_5_GHZ -> "5 GHz"
            RadioTelemetrySnapshot.WifiBand.BAND_6_GHZ -> "6 GHz"
            RadioTelemetrySnapshot.WifiBand.UNKNOWN -> return emptyList()
        }
        val signalLabel = when (lang) {
            ReadinessLanguage.PT_BR -> "Sinal Wi-Fi fraco (${wifi.rssiDbm} dBm)"
            ReadinessLanguage.EN -> "Weak Wi-Fi signal (${wifi.rssiDbm} dBm)"
            ReadinessLanguage.ES -> "Señal Wi-Fi débil (${wifi.rssiDbm} dBm)"
        }
        val out = mutableListOf<NetworkFinding>()
        if (wifi.band == RadioTelemetrySnapshot.WifiBand.BAND_2_4_GHZ) {
            out += NetworkFinding(
                NetworkFinding.Kind.WIFI_BAND_2_4GHZ, NetworkFinding.Severity.WARNING,
                when (lang) {
                    ReadinessLanguage.PT_BR -> "Wi-Fi 2.4 GHz"
                    ReadinessLanguage.EN -> "Wi-Fi 2.4 GHz"
                    ReadinessLanguage.ES -> "Wi-Fi 2.4 GHz"
                },
                "${wifi.frequencyMhz} MHz"
            )
        } else {
            out += NetworkFinding(
                NetworkFinding.Kind.WIFI_BAND_5GHZ, NetworkFinding.Severity.POSITIVE,
                "Wi-Fi $ghz", "${wifi.rssiDbm} dBm · ${wifi.txLinkSpeedMbps} Mbps"
            )
        }
        if (wifi.isSignalCritical) {
            out += NetworkFinding(NetworkFinding.Kind.WIFI_SIGNAL_CRITICAL, NetworkFinding.Severity.WARNING, signalLabel, "${wifi.rssiDbm} dBm")
        }
        return out
    }
}
