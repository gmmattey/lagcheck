@file:OptIn(kotlin.js.ExperimentalJsExport::class)

package com.lagcheck.engine

import com.lagcheck.domain.rules.RegionalPreReadSample
import com.lagcheck.domain.rules.RegionalSelectionCandidate
import com.lagcheck.domain.rules.RegionalSelectionDecision
import com.lagcheck.domain.rules.RegionalSelectionRule
import com.lagcheck.domain.rules.RegionalSelectionSnapshot
import com.lagcheck.domain.catalog.CatalogPageV2
import com.lagcheck.domain.catalog.RemoteCatalogV2
import com.lagcheck.domain.catalog.RegionArea
import com.lagcheck.domain.catalog.RemoteRegionRule
import com.lagcheck.domain.catalog.RegionDecisionV3
import com.lagcheck.domain.catalog.RegionGroup
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import com.lagcheck.domain.model.GameServerArchitecture
import com.lagcheck.domain.model.GatewayProbeOutcome
import com.lagcheck.domain.model.MeasurementSource
import com.lagcheck.domain.model.NatType
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.ProbeSample
import com.lagcheck.domain.model.QualityMetrics
import com.lagcheck.domain.model.QualityProfileId
import com.lagcheck.domain.model.WiFiLocalTelemetry
import com.lagcheck.domain.model.IgdbClassificationSignals
import com.lagcheck.domain.rules.AutomaticProfileClassifier
import com.lagcheck.domain.rules.CheckReading
import com.lagcheck.domain.rules.DeepCheckEvaluation
import com.lagcheck.domain.rules.DeepCheckEvaluator
import com.lagcheck.domain.rules.DeepCheckLoadImpactRuleV5
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReading
import com.lagcheck.domain.rules.DiagnosticsReadingResult
import com.lagcheck.domain.rules.DiagnosticsTargetValidationResult
import com.lagcheck.domain.rules.DiagnosticsTargetValidator
import com.lagcheck.domain.rules.EvidenceRecommendationEngine
import com.lagcheck.domain.rules.GameReadinessEvaluator
import com.lagcheck.domain.rules.ResultInterpreter
import com.lagcheck.domain.rules.SampleQualityEvaluator
import com.lagcheck.domain.rules.SpikePatternEvaluator
import com.lagcheck.domain.rules.StabilitySummaryEvaluator
import com.lagcheck.domain.rules.UseCaseEvaluator
import com.lagcheck.domain.rules.QualityEvaluator
import com.lagcheck.domain.rules.RootCauseEvaluator
import com.lagcheck.domain.rules.BufferbloatGrade
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** API de string única para Swift, JVM host e pacote JS. Regras ficam nos avaliadores do domínio. */
@kotlin.js.JsExport
object LagCheckEngine {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    }

    fun evaluate(requestJson: String): String = runCatching {
        val request = json.decodeFromString<EngineRequest>(requestJson)
        val source = request.source.toDomain()
        val profile = request.profile.toDomain()
        val rest = request.rest.map { it.toDomain() }
        // Só uma carga declarada como medida pode influenciar o resultado. Se ela não trouxe
        // probes, a tentativa é inconsistente e não pode virar um resultado completo de repouso.
        val load = if (request.loadTransfer == LoadTransfer.MEASURED) request.load?.map { it.toDomain() } ?: emptyList() else null
        // Telemetria medida (`gateway`) ou estado já classificado pelo próprio motor (`gatewayOutcome`).
        val gateway = if (source == MeasurementSource.APP_UDP) request.gateway?.toOutcome() ?: request.gatewayOutcome?.toDomain() ?: GatewayProbeOutcome.Unobservable else GatewayProbeOutcome.Unobservable
        val nat = request.nat?.toUseCaseNat()

        json.encodeToString(when (val deep = DeepCheckEvaluator.evaluate(rest, load, profile, source)) {
            is DeepCheckEvaluation.Inconclusive -> EngineResponse.inconclusive(
                reason = deep.reason.name,
                source = source,
                profile = profile,
                rest = deep.diagnostics.toDto(),
                load = load?.let { QualityEvaluator.evaluate(it, profile, source).metricsOrNull()?.toDto() },
                loadTransfer = request.loadTransfer.name,
                useCases = UseCaseEvaluator.evaluate(UseCaseEvaluator.Input(
                    deep.diagnostics.p50Milliseconds, deep.diagnostics.jitterMilliseconds, null, request.uploadMbps, nat
                )).toDto()
            )
            is DeepCheckEvaluation.Completed -> {
                val result = deep.result
                val assessment = GameReadinessEvaluator.evaluate(
                    qualityResult = result.restResult,
                    loadImpact = result.metrics.loadImpact,
                    profile = profile,
                    gatewayOutcome = gateway,
                    spikePattern = result.restResult.metrics.spikePattern,
                    serverArchitecture = request.serverArchitecture.toDomain(),
                    source = source
                )
                val interpretation = ResultInterpreter.interpret(
                    result.restResult, profile, result.metrics.loadImpact?.tier,
                    result.restResult.metrics.spikePattern, source
                )
                EngineResponse(
                    verdict = assessment.verdict.name,
                    headlineKey = assessment.headlineKey,
                    subtitleKey = assessment.subtitleKey,
                    score = assessment.score,
                    isEstimate = source == MeasurementSource.WEB_HTTPS,
                    rest = result.metrics.rest.toDto(),
                    load = result.metrics.load?.toDto(),
                    loadTransfer = request.loadTransfer.name,
                    loadImpact = result.metrics.loadImpact?.let {
                        LoadImpactDto(it.tier.name, it.increaseMilliseconds, it.deltaJitterMilliseconds, it.deltaLossPercentage, it.deltaSpikesCount, it.bufferbloatGrade.value)
                    },
                    spikePattern = result.metrics.rest.spikePattern.toName(),
                    primaryCause = interpretation.primaryCause.name,
                    secondaryCauses = interpretation.secondaryCauses.map { it.name },
                    findings = assessment.findings.map { FindingDto(it.kind.name, it.severity.name, it.labelKey, it.detail) },
                    recommendations = assessment.recommendations.map { it.key.name },
                    useCases = UseCaseEvaluator.evaluate(UseCaseEvaluator.Input(
                        result.metrics.rest.p50Milliseconds,
                        result.metrics.rest.jitterMilliseconds,
                        result.metrics.loadImpact?.increaseMilliseconds,
                        request.uploadMbps,
                        nat
                    )).toDto(),
                    ruleVersions = ruleVersions(profile)
                )
            }
        })
    }.getOrElse { error -> json.encodeToString(EngineError(error.message ?: "invalid_request")) }

    /** Classifica o roteador (primeiro salto) a partir da telemetria medida: entrada e saída em JSON. */
    fun gatewayOutcome(gatewayJson: String): String = runCatching {
        json.encodeToString(GatewayOutcomeDto.from(json.decodeFromString<Gateway>(gatewayJson).toOutcome()))
    }.getOrElse { error -> json.encodeToString(EngineError(error.message ?: "invalid_request")) }

    /** Isolamento de causa raiz (root-cause-v2): de quem é a culpa, sem acusar ninguém sem evidência (Decisão 50). */
    fun rootCause(requestJson: String): String = runCatching {
        val request = json.decodeFromString<RootCauseRequest>(requestJson)
        val report = RootCauseEvaluator.evaluate(
            gatewayOutcome = request.gateway.toDomain(),
            wanP50Milliseconds = request.wanP50Ms,
            wanJitterMilliseconds = request.wanJitterMs,
            wanPacketLossPercentage = request.wanLossPercentage,
            platformDegraded = request.platformDegraded,
            platformServiceName = request.platformServiceName,
            now = 0L
        )
        json.encodeToString(RootCauseResponse(report.primaryCulprit.rawValue, RootCauseEvaluator.VERSION))
    }.getOrElse { error -> json.encodeToString(EngineError(error.message ?: "invalid_request")) }

    /** Nota descritiva de bufferbloat (`bufferbloat-grade-v1`) para um aumento de P50 sob carga, em ms. */
    fun bufferbloatGrade(increaseMilliseconds: Double): String = BufferbloatGrade.fromIncrease(increaseMilliseconds).value

    fun readingDurationSeconds(): Double = CheckReading.DURATION_MILLIS / 1000.0

    fun checkReading(samplesJson: String, local: Boolean): String = runCatching {
        val values = json.decodeFromString<List<Double>>(samplesJson)
        json.encodeToString(CheckReading.evaluate(values, local))
    }.getOrDefault("null")

    /** Série de evolução da estabilidade e os 4 anéis de resumo (`stability-summary-v2`, Decisão 143). */
    fun stabilitySummary(requestJson: String): String = runCatching {
        val req = json.decodeFromString<StabilitySummaryRequestDto>(requestJson)
        val result = StabilitySummaryEvaluator.evaluate(
            StabilitySummaryEvaluator.Request(
                entries = req.entries.map { it.toDomain() },
                windowDays = req.windowDays,
                nowEpochMs = req.nowEpochMs,
                gameIdFilter = req.gameIdFilter,
                networkFilter = req.networkFilter,
                maxPoints = req.maxPoints
            )
        )
        json.encodeToString(result.toDto())
    }.getOrElse { error -> json.encodeToString(EngineError(error.message ?: "invalid_request")) }

    /**
     * Decisão 160 (só Android e iOS): classifica sinais do IGDB em perfil(is)
     * candidato(s) via `AutomaticProfileClassifier v1`. Usado pelo cliente
     * Swift via esta ponte JSON — o cliente Kotlin (Android) chama o
     * classificador direto, sem precisar desta função.
     */
    /** Catálogo remoto v2 (Decisão 177): resposta da rota → jogos prontos. String vazia = fora do contrato. */
    fun normalizeCatalogV2(pageJson: String): String = runCatching {
        json.encodeToString(CatalogPageV2.serializer(), RemoteCatalogV2.parse(pageJson))
    }.getOrDefault("")

    /** Regra `game-region-scope-4`. String vazia = pedido inválido. */
    fun decideRegion(requestJson: String): String = runCatching {
        val r = json.decodeFromString<RegionRequestDto>(requestJson)
        json.encodeToString(
            RegionDecisionV3.serializer(),
            RemoteRegionRule.decide(
                r.testChoice, r.settingsRegion, r.confirmed, r.suggested, r.remembered, r.available,
                if (r.lat != null && r.lon != null) RegionArea.near(r.lat, r.lon) else null
            )
        )
    }.getOrDefault("")

    /** Continentes do seletor para a lista JSON de regiões. String vazia = pedido inválido. */
    fun regionGroups(regionIdsJson: String, language: String): String = runCatching {
        json.encodeToString(
            ListSerializer(RegionGroup.serializer()),
            RegionArea.group(json.decodeFromString(ListSerializer(String.serializer()), regionIdsJson), language)
        )
    }.getOrDefault("")

    fun classifyIgdbSignals(signalsJson: String): String = runCatching {
        val dto = json.decodeFromString<IgdbSignalsDto>(signalsJson)
        json.encodeToString(ClassificationDto.from(AutomaticProfileClassifier.classify(dto.toDomain())))
    }.getOrElse { error -> json.encodeToString(EngineError(error.message ?: "invalid_request")) }

    /** Leitura neutra de diagnóstico (`diagnostics-reading-v1`, Decisão 178), sem score nem veredito. */
    fun diagnosticsReading(requestJson: String): String = runCatching {
        val req = json.decodeFromString<DiagnosticsReadingRequestDto>(requestJson)
        json.encodeToString(
            DiagnosticsReadingResult.serializer(),
            DiagnosticsReading.evaluate(req.protocol, req.samples.map { it.toDomain() })
        )
    }.getOrElse { error -> json.encodeToString(EngineError(error.message ?: "invalid_request")) }

    /** Validação e normalização de alvo de diagnóstico (IPv4, IPv6, hostname e porta). */
    fun validateDiagnosticsTarget(requestJson: String): String = runCatching {
        val req = json.decodeFromString<DiagnosticsTargetRequestDto>(requestJson)
        json.encodeToString(
            DiagnosticsTargetValidationResult.serializer(),
            DiagnosticsTargetValidator.validate(req.host, req.port, req.defaultPort)
        )
    }.getOrElse { error -> json.encodeToString(EngineError(error.message ?: "invalid_request")) }

    /**
     * `regional-selection-1` para quem não usa o motor nativo (o site): qual das regiões candidatas é a mais
     * próxima, a partir da pré-leitura. String vazia = nenhuma respondeu o bastante ou pedido inválido.
     */
    fun selectRegion(requestJson: String): String = runCatching {
        val r = json.decodeFromString<SelectRegionRequestDto>(requestJson)
        val candidates = r.candidates.map { SiteRegionCandidate(it) }
        val samples = r.samples.mapValues { (_, list) ->
            list.map { RegionalPreReadSample(it.outcome.toDomain(), it.rttMs) }
        }
        val decision = RegionalSelectionRule.select(RegionalSelectionSnapshot("web", "web", candidates), samples)
        (decision as? RegionalSelectionDecision.Selected)?.result?.selected?.regionId.orEmpty()
    }.getOrDefault("")

    /** `sample-quality-v3`: `true` quando a conexão já pode ser considerada morta e a fase deve parar. */
    fun shouldAbortSampling(samplesJson: String): Boolean = runCatching {
        SampleQualityEvaluator.assess(json.decodeFromString<List<Sample>>(samplesJson).map { it.toDomain() }).shouldAbort
    }.getOrDefault(false)

    fun policy(): String = json.encodeToString(EnginePolicy(
        plannedProbeCount = com.lagcheck.domain.model.ProbeAcceptancePolicy.PLANNED_PROBE_COUNT,
        sendIntervalMillis = com.lagcheck.domain.model.ProbeAcceptancePolicy.SEND_INTERVAL_MILLIS,
        sendWindowMillis = com.lagcheck.domain.model.ProbeAcceptancePolicy.SEND_WINDOW_MILLIS,
        timeoutMillis = com.lagcheck.domain.model.ProbeAcceptancePolicy.TIMEOUT_MILLIS,
        closureMillis = com.lagcheck.domain.model.ProbeAcceptancePolicy.CLOSURE_MILLIS,
        minimumValidResponses = com.lagcheck.domain.model.ProbeAcceptancePolicy.MINIMUM_VALID_RESPONSES,
        loadPortCount = com.lagcheck.domain.model.ProbeAcceptancePolicy.LOAD_PORT_COUNT,
        loadMinimumProbes = com.lagcheck.domain.model.ProbeAcceptancePolicy.LOAD_MINIMUM_PROBES,
        loadWindowMillis = com.lagcheck.domain.model.ProbeAcceptancePolicy.LOAD_WINDOW_MILLIS,
        loadWifiMaxBytes = com.lagcheck.domain.model.ProbeAcceptancePolicy.LOAD_WIFI_MAX_BYTES,
        loadCellularMaxBytes = com.lagcheck.domain.model.ProbeAcceptancePolicy.LOAD_CELLULAR_MAX_BYTES,
        ruleVersions = QualityProfileId.entries.associate { it.name to ruleVersions(it) },
        lossGuardrailPercentage = QualityProfileId.entries.associate { it.name to QualityEvaluator.causeGuardrails(it).lossGuardrailPercentage }
    ))

    internal fun ruleVersions(profile: QualityProfileId) = mapOf(
        "quality" to QualityEvaluator.ruleVersion(profile),
        "sampleQuality" to SampleQualityEvaluator.RULE_VERSION,
        "loadImpact" to DeepCheckLoadImpactRuleV5.VERSION,
        "loadTransfer" to LoadTransfer.VERSION,
        "recommendations" to EvidenceRecommendationEngine.VERSION,
        "rootCause" to RootCauseEvaluator.VERSION,
        "spikePattern" to SpikePatternEvaluator.VERSION,
        "readiness" to GameReadinessEvaluator.VERSION,
        "useCases" to UseCaseEvaluator.VERSION
    )
}

@Serializable
private data class EngineRequest(
    val source: Source,
    val profile: Profile,
    val rest: List<Sample>,
    val load: List<Sample>? = null,
    val loadTransfer: LoadTransfer = LoadTransfer.NOT_RUN,
    val gateway: Gateway? = null,
    val gatewayOutcome: GatewayOutcomeDto? = null,
    val wifiBand: String? = null,
    val nat: Nat? = null,
    val serverArchitecture: ServerArchitecture = ServerArchitecture.DEDICATED_SERVER,
    val gameId: String? = null,
    val uploadMbps: Double? = null
)

@Serializable private data class RegionRequestDto(
    val testChoice: String? = null,
    val settingsRegion: String? = null,
    val confirmed: List<String> = emptyList(),
    val suggested: List<String> = emptyList(),
    val remembered: String? = null,
    val available: List<String>,
    val lat: Double? = null,
    val lon: Double? = null
)

@Serializable private data class SelectRegionRequestDto(
    val candidates: List<String>,
    val samples: Map<String, List<Sample>>
)

private class SiteRegionCandidate(override val regionId: String) : RegionalSelectionCandidate<String> {
    override val priority = 0
    override val catalogVersion = "web"
    override val context = "web"
}

@Serializable private enum class Source { APP_UDP, WEB_HTTPS; fun toDomain() = MeasurementSource.valueOf(name) }
@Serializable private enum class Profile { BATTLE_ROYALE_COMPETITIVE, MOBILE_REALTIME, CASUAL_REALTIME; fun toDomain() = QualityProfileId.valueOf(name) }
@Serializable private enum class Outcome { RECEIVED, TIMEOUT, TRANSPORT_ERROR, INVALID_RESPONSE; fun toDomain() = ProbeOutcome.valueOf(name) }
/**
 * Estado factual da fase de carga. O limiar de bytes que torna a transferência suficiente é
 * responsabilidade do transporte; o motor apenas preserva a distinção para a apresentação.
 */
@Serializable private enum class LoadTransfer { MEASURED, INSUFFICIENT_TRANSFER, FAILED_NO_BYTES, NOT_RUN;
    companion object { const val VERSION = "load-transfer-v4" }
}
@Serializable private enum class ServerArchitecture { DEDICATED_SERVER, PEER_TO_PEER, HYBRID; fun toDomain() = GameServerArchitecture.valueOf(name) }
@Serializable private enum class NatOrigin { STUN_APP, BROWSER_ESTIMATE }

@Serializable private data class Sample(val sequence: Int, val outcome: Outcome, val rttMs: Double? = null, val arrivalIndex: Int? = null, val lane: Int? = null) {
    fun toDomain() = ProbeSample(sequence, rttMs, outcome.toDomain(), arrivalIndex, lane ?: 0)
}
@Serializable private data class Gateway(val rttMs: Double? = null, val jitterMs: Double? = null, val validResponses: Int = 0, val plannedResponses: Int = 0, val isWifi: Boolean = true) {
    fun toOutcome() = WiFiLocalTelemetry(rttMs, jitterMs, validSampleCount = validResponses, plannedSampleCount = plannedResponses, isWiFi = isWifi).gatewayOutcome
}
@Serializable private data class Nat(val type: NatType, val origin: NatOrigin) {
    fun toUseCaseNat() = UseCaseEvaluator.NatMeasurement(type, UseCaseEvaluator.NatSource.valueOf(origin.name))
}

@Serializable private data class MetricDto(val validResponseCount: Int, val timeoutCount: Int, val invalidResponseCount: Int, val p50Milliseconds: Double? = null, val p95Milliseconds: Double? = null, val p99Milliseconds: Double? = null, val jitterMilliseconds: Double? = null, val packetLossPercentage: Double, val spikeCount: Int, val severeSpikeCount: Int, val spikeRatePercentage: Double, val p95ToP50Ratio: Double? = null, val worstSpikeMilliseconds: Double? = null, val outOfOrderCount: Int, val outOfOrderRatePercentage: Double, val spikePattern: String)
private fun QualityMetrics.toDto() = MetricDto(validResponseCount, timeoutCount, invalidResponseCount, p50Milliseconds, p95Milliseconds, p99Milliseconds, jitterMilliseconds, packetLossPercentage, spikeCount, severeSpikeCount, spikeRatePercentage, p95ToP50Ratio, worstSpikeMilliseconds, outOfOrderCount, outOfOrderRatePercentage, spikePattern.toName())
private fun com.lagcheck.domain.model.SpikePattern.toName() = when (this) { com.lagcheck.domain.model.SpikePattern.None -> "NONE"; is com.lagcheck.domain.model.SpikePattern.Isolated -> "ISOLATED"; is com.lagcheck.domain.model.SpikePattern.Recurring -> "RECURRING" }
private fun com.lagcheck.domain.model.MeasurementEvaluation.metricsOrNull() = when (this) { is com.lagcheck.domain.model.MeasurementEvaluation.Completed -> result.metrics; is com.lagcheck.domain.model.MeasurementEvaluation.Inconclusive -> diagnostics }

@Serializable private data class LoadImpactDto(val tier: String, val deltaP50Milliseconds: Double, val deltaJitterMilliseconds: Double? = null, val deltaLossPercentage: Double? = null, val deltaSpikesCount: Int? = null, val bufferbloatGrade: String)
@Serializable private data class FindingDto(val kind: String, val severity: String, val key: String, val detail: String? = null)
@Serializable private data class UseCasesDto(val overallTone: String, val overallHeadlineKey: String, val overallSubtitleKey: String, val cases: List<UseCaseDto>)
@Serializable private data class UseCaseDto(val id: String, val status: String, val titleKey: String, val detailKey: String, val origin: String? = null)
private fun UseCaseEvaluator.Evaluation.toDto() = UseCasesDto(overallTone.name, overallHeadlineKey, overallSubtitleKey, cases.map { UseCaseDto(it.id, it.status.name, it.titleKey, it.detailKey, it.origin?.name) })

@Serializable private data class EngineResponse(val verdict: String, val headlineKey: String, val subtitleKey: String, val score: Int? = null, val isEstimate: Boolean, val rest: MetricDto, val load: MetricDto? = null, val loadTransfer: String, val loadImpact: LoadImpactDto? = null, val spikePattern: String, val primaryCause: String? = null, val secondaryCauses: List<String> = emptyList(), val findings: List<FindingDto> = emptyList(), val recommendations: List<String> = emptyList(), val useCases: UseCasesDto, val inconclusiveReason: String? = null, val ruleVersions: Map<String, String>) {
    companion object {
        fun inconclusive(reason: String, source: MeasurementSource, profile: QualityProfileId, rest: MetricDto, load: MetricDto?, loadTransfer: String, useCases: UseCasesDto) = EngineResponse(
            verdict = "INCONCLUSIVE",
            headlineKey = "game_readiness.verdict.inconclusive.headline",
            subtitleKey = "game_readiness.verdict.inconclusive.subtitle",
            score = null,
            isEstimate = source == MeasurementSource.WEB_HTTPS,
            rest = rest,
            load = load,
            loadTransfer = loadTransfer,
            spikePattern = rest.spikePattern,
            useCases = useCases,
            inconclusiveReason = reason,
            ruleVersions = LagCheckEngine.ruleVersions(profile)
        )
    }
}
@Serializable private data class EnginePolicy(val plannedProbeCount: Int, val sendIntervalMillis: Long, val sendWindowMillis: Long, val timeoutMillis: Long, val closureMillis: Long, val minimumValidResponses: Int, val loadPortCount: Int, val loadMinimumProbes: Int, val loadWindowMillis: Long, val loadWifiMaxBytes: Long, val loadCellularMaxBytes: Long, val ruleVersions: Map<String, Map<String, String>>, val lossGuardrailPercentage: Map<String, Double>)
@Serializable private data class EngineError(val error: String)
@Serializable private data class GatewayOutcomeDto(val kind: String, val rttMs: Double? = null, val lossPercentage: Double? = null) {
    fun toDomain(): GatewayProbeOutcome = when (kind) {
        "STABLE" -> GatewayProbeOutcome.Stable(requireNotNull(rttMs) { "gateway_rtt_required" })
        "DEGRADED" -> GatewayProbeOutcome.Degraded(requireNotNull(rttMs) { "gateway_rtt_required" }, lossPercentage ?: 0.0)
        else -> GatewayProbeOutcome.Unobservable
    }
    companion object {
        fun from(outcome: GatewayProbeOutcome) = when (outcome) {
            is GatewayProbeOutcome.Stable -> GatewayOutcomeDto("STABLE", outcome.rttMilliseconds, 0.0)
            is GatewayProbeOutcome.Degraded -> GatewayOutcomeDto("DEGRADED", outcome.rttMilliseconds, outcome.lossPercentage)
            is GatewayProbeOutcome.Unobservable -> GatewayOutcomeDto("UNOBSERVABLE")
        }
    }
}
@Serializable private data class RootCauseRequest(val gateway: GatewayOutcomeDto, val wanP50Ms: Double? = null, val wanJitterMs: Double? = null, val wanLossPercentage: Double, val platformDegraded: Boolean = false, val platformServiceName: String? = null)
@Serializable private data class RootCauseResponse(val culprit: String, val ruleVersion: String)

@Serializable
private data class DiagnosticsReadingRequestDto(
    val protocol: DiagnosticsProtocol,
    val samples: List<Sample>
)

@Serializable
private data class DiagnosticsTargetRequestDto(
    val host: String,
    val port: String? = null,
    val defaultPort: Int? = null
)

@Serializable
private data class IgdbSignalsDto(
    val genres: List<String> = emptyList(),
    val themes: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val gameModes: List<String> = emptyList(),
    val playerPerspectives: List<String> = emptyList(),
    val platforms: List<String> = emptyList(),
    val franchises: List<String> = emptyList(),
    val isBaseGame: Boolean,
    val onlineMax: Int? = null,
    val onlineCoop: Boolean? = null
) {
    fun toDomain() = IgdbClassificationSignals(
        genres = genres, themes = themes, keywords = keywords, gameModes = gameModes,
        playerPerspectives = playerPerspectives, platforms = platforms, franchises = franchises,
        isBaseGame = isBaseGame, onlineMax = onlineMax, onlineCoop = onlineCoop
    )
}

@Serializable
private data class ClassificationDto(
    val eligible: Boolean,
    val candidateProfiles: List<String>,
    val primaryProfile: String? = null,
    val confidence: Int,
    val classifierVersion: String,
    val evidenceDigest: String
) {
    companion object {
        fun from(c: com.lagcheck.domain.model.AutomaticProfileClassification) = ClassificationDto(
            eligible = c.eligible,
            candidateProfiles = c.candidateProfiles.map { it.name },
            primaryProfile = c.primaryProfile?.name,
            confidence = c.confidence,
            classifierVersion = c.classifierVersion,
            evidenceDigest = c.evidenceDigest
        )
    }
}

@Serializable
private data class StabilityEntryDto(
    val capturedAtEpochMs: Long,
    val pingMs: Double? = null,
    val jitterMs: Double? = null,
    val packetLossPercentage: Double? = null,
    val loadDeltaMs: Double? = null,
    val verdict: String,
    val validResponseCount: Int? = null,
    val gameId: String? = null,
    val gameTitle: String? = null,
    val platform: String? = null,
    val declaredExternalLink: String? = null,
    val networkType: String? = null,
    val regionId: String? = null,
    val ruleVersion: String? = null
) {
    fun toDomain() = StabilitySummaryEvaluator.EntryInput(
        capturedAtEpochMs = capturedAtEpochMs,
        pingMs = pingMs,
        jitterMs = jitterMs,
        packetLossPercentage = packetLossPercentage,
        loadDeltaMs = loadDeltaMs,
        verdict = verdict,
        validResponseCount = validResponseCount,
        gameId = gameId,
        gameTitle = gameTitle,
        platform = platform,
        declaredExternalLink = declaredExternalLink,
        networkType = networkType,
        regionId = regionId,
        ruleVersion = ruleVersion
    )
}

@Serializable
private data class StabilitySummaryRequestDto(
    val entries: List<StabilityEntryDto>,
    val windowDays: Int = 14,
    val nowEpochMs: Long,
    val gameIdFilter: String? = null,
    val networkFilter: String? = null,
    val maxPoints: Int = 30
)

@Serializable
private data class StabilityPointDto(
    val capturedAtEpochMs: Long,
    val pingMs: Double,
    val jitterMs: Double? = null,
    val packetLossPercentage: Double? = null,
    val loadDeltaMs: Double? = null,
    val verdict: String,
    val gameId: String? = null,
    val gameTitle: String? = null,
    val networkType: String? = null,
    val regionId: String? = null,
    val segmentIndex: Int,
    val connectToPrevious: Boolean
)

@Serializable
private data class StabilityRingDto(
    val value: Double? = null,
    val tone: String,
    val fillRatio: Double
)

@Serializable
private data class StabilityRingsDto(
    val ping: StabilityRingDto,
    val jitter: StabilityRingDto,
    val loss: StabilityRingDto,
    val load: StabilityRingDto
)

@Serializable
private data class StabilitySummaryResponseDto(
    val ruleVersion: String,
    val windowDays: Int,
    val points: List<StabilityPointDto>,
    val canDrawCurve: Boolean,
    val hasSummary: Boolean,
    val hasMixedContexts: Boolean,
    val availableNetworks: List<String>,
    val summaryNetworkType: String? = null,
    val summaryRegionId: String? = null,
    val totalComparableCount: Int,
    val readyCount: Int,
    val cautionCount: Int,
    val badCount: Int,
    val inconclusiveCount: Int,
    val stabilityPercentage: Int? = null,
    val stabilityTone: String,
    val headlineKey: String,
    val minPingMs: Double? = null,
    val avgPingMs: Double? = null,
    val maxPingMs: Double? = null,
    val rings: StabilityRingsDto? = null,
    val latest: StabilityPointDto? = null
)

private fun StabilitySummaryEvaluator.Point.toDto() = StabilityPointDto(
    capturedAtEpochMs = capturedAtEpochMs,
    pingMs = pingMs,
    jitterMs = jitterMs,
    packetLossPercentage = packetLossPercentage,
    loadDeltaMs = loadDeltaMs,
    verdict = verdict.name,
    gameId = gameId,
    gameTitle = gameTitle,
    networkType = networkType,
    regionId = regionId,
    segmentIndex = segmentIndex,
    connectToPrevious = connectToPrevious
)

private fun StabilitySummaryEvaluator.RingMetric.toDto() = StabilityRingDto(
    value = value,
    tone = tone.name,
    fillRatio = fillRatio
)

private fun StabilitySummaryEvaluator.Result.toDto() = StabilitySummaryResponseDto(
    ruleVersion = ruleVersion,
    windowDays = windowDays,
    points = points.map { it.toDto() },
    canDrawCurve = canDrawCurve,
    hasSummary = hasSummary,
    hasMixedContexts = hasMixedContexts,
    availableNetworks = availableNetworks,
    summaryNetworkType = summaryNetworkType,
    summaryRegionId = summaryRegionId,
    totalComparableCount = totalComparableCount,
    readyCount = readyCount,
    cautionCount = cautionCount,
    badCount = badCount,
    inconclusiveCount = inconclusiveCount,
    stabilityPercentage = stabilityPercentage,
    stabilityTone = stabilityTone.name,
    headlineKey = headlineKey,
    minPingMs = minPingMs,
    avgPingMs = avgPingMs,
    maxPingMs = maxPingMs,
    rings = rings?.let { StabilityRingsDto(it.ping.toDto(), it.jitter.toDto(), it.loss.toDto(), it.load.toDto()) },
    latest = latest?.toDto()
)
