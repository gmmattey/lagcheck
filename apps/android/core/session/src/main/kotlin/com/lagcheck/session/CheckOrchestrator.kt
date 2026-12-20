package com.lagcheck.session

import com.lagcheck.catalog.ProbeDestination
import com.lagcheck.catalog.ResolvedMeasurementContext
import com.lagcheck.domain.model.GameReadinessAssessment
import com.lagcheck.domain.model.GatewayProbeOutcome
import com.lagcheck.domain.model.NatTopologySnapshot
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.model.WiFiBandDiagnosticResult
import com.lagcheck.domain.model.WiFiLocalTelemetry
import com.lagcheck.domain.rules.CheckReading
import com.lagcheck.domain.rules.CheckReadingResult
import com.lagcheck.domain.rules.GameArchitectureRegistry
import com.lagcheck.domain.rules.WiFiBandEvaluator
import com.lagcheck.network.local.GatewayProbeCapture
import com.lagcheck.network.local.GatewayProber
import com.lagcheck.network.local.StunTopologyProbe
import com.lagcheck.domain.model.InconclusiveReason
import com.lagcheck.domain.model.MeasurementConfidence
import com.lagcheck.domain.model.MeasurementEvaluation
import com.lagcheck.domain.model.ProbeAcceptancePolicy
import com.lagcheck.domain.model.ProbeSample
import com.lagcheck.domain.model.QualityMetrics
import com.lagcheck.domain.model.QualityProfileId
import com.lagcheck.domain.model.thinnedForDisplay
import com.lagcheck.domain.rules.DeepCheckEvaluation
import com.lagcheck.domain.rules.DeepCheckEvaluator
import com.lagcheck.domain.rules.DeepCheckLoadImpact
import com.lagcheck.domain.rules.GameReadinessEvaluator
import com.lagcheck.domain.rules.QualityEvaluator
import com.lagcheck.network.transport.LoadActivity
import com.lagcheck.network.transport.ProbeCollection
import com.lagcheck.network.transport.ProbePlan
import com.lagcheck.network.transport.ProbeProgress
import com.lagcheck.network.transport.UdpProbeTransport
import com.lagcheck.network.worker.HttpLoadTransport
import com.lagcheck.network.worker.LoadOutcome
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

fun interface ProbeCollector {
    suspend fun collect(destination: ProbeDestination, plan: ProbePlan, onProgress: (ProbeProgress) -> Unit): ProbeCollection
}

fun interface LoadTransfer {
    /** [onFirstByte] marca o início da rede ocupada (Decisão 185); [onFraction] move a barra da fase (Decisão 186). */
    suspend fun transfer(unmetered: Boolean, onFirstByte: () -> Unit, onFraction: (Float) -> Unit): LoadOutcome
}

fun LoadTransfer(block: suspend () -> LoadOutcome) = LoadTransfer { _, onFirstByte, _ -> onFirstByte(); block() }

/** Sondagem da fase de carga: só envia enquanto [LoadActivity] indica download em curso. */
fun interface LoadProbeCollector {
    suspend fun collect(
        destination: ProbeDestination,
        plan: ProbePlan,
        activity: LoadActivity,
        onProgress: (ProbeProgress) -> Unit
    ): ProbeCollection
}

enum class CheckPhase { REST, LOAD }

/** Estado factual da fase de download sob carga. */
enum class LoadTransferStatus {
    MEASURED,
    INSUFFICIENT_TRANSFER,
    FAILED_NO_BYTES,
    NOT_RUN
}

/** O que o aparelho sabe do ambiente local antes de medir. Tudo vem do sistema operacional, nada é suposto. */
data class CheckEnvironment(
    val isWiFi: Boolean = false,
    val gatewayAddress: String? = null,
    val localIp: String? = null,
    val wifiRadio: RadioTelemetrySnapshot.WifiDetails? = null,
    /** Wi-Fi ou cabo que gasta franquia (roteado do celular, por exemplo): a carga usa o teto de dados móveis. */
    val isMetered: Boolean = false,
    val isEthernet: Boolean = false
) {
    companion object { val NONE = CheckEnvironment() }
}

/** Diagnósticos locais observáveis. Sem eles o Check roda só com a medição UDP. */
class LocalDiagnostics(
    private val gateway: GatewayProber = GatewayProber(),
    private val nat: StunTopologyProbe = StunTopologyProbe(),
    private val gatewaySamples: Int = 5,
    private val gatewayTimeoutMillis: Long = 300
) {
    suspend fun probeGateway(env: CheckEnvironment, samples: Int = gatewaySamples): WiFiLocalTelemetry =
        gateway.probe(env.gatewayAddress, env.isWiFi, samples, gatewayTimeoutMillis)

    suspend fun probeGatewayWithSamples(env: CheckEnvironment, samples: Int = gatewaySamples): GatewayProbeCapture =
        gateway.probeWithSamples(env.gatewayAddress, env.isWiFi, samples, gatewayTimeoutMillis)

    suspend fun probeNat(env: CheckEnvironment): NatTopologySnapshot = nat.probe(env.localIp)
}

data class CheckProgress(val phase: CheckPhase, val ratio: Float, val latestPingMs: Double?)

/** Resultado de uma sessão. `assessment` é inconclusivo quando não houve resposta UDP suficiente ou a conexão caiu. */
data class CheckResult(
    val context: ResolvedMeasurementContext,
    val assessment: GameReadinessAssessment,
    val restSamples: List<ProbeSample>,
    /** Nulo quando a carga não pôde ser medida; nesse caso a sessão não é um Check Completo. */
    val loadSamples: List<ProbeSample>?,
    val abortReason: InconclusiveReason?,
    /** Primeiro salto medido (para Cockpit e voz). Nulo se não sondado. */
    val localTelemetry: WiFiLocalTelemetry? = null,
    val wifiBand: WiFiBandDiagnosticResult? = null,
    val nat: NatTopologySnapshot? = null,
    val wifiReading: CheckReadingResult? = null,
    val loadTransfer: LoadTransferStatus = if (loadSamples != null) LoadTransferStatus.MEASURED else LoadTransferStatus.NOT_RUN,
    val restMetrics: QualityMetrics? = null,
    val loadImpact: DeepCheckLoadImpact? = null
) {
    val loadMeasured: Boolean get() = loadSamples != null

    /** Série de latência para o gráfico: repouso e depois carga, só respostas válidas. */
    val latencySeries: List<Double>
        get() = (restSamples + (loadSamples?.thinnedForDisplay() ?: emptyList())).filter { it.isValidResponse }.mapNotNull { it.roundTripMilliseconds }
}

/** Fase do Check: termina assim que todos os envios têm resposta (Decisão 184). */
private val CHECK_PLAN = ProbePlan(earlyExitWhenAllResolved = true)

/**
 * Uma sessão de medição: repouso (60 probes) e depois carga (envios só enquanto o download do Worker está ativo).
 * Mesma ordem e regras do Deep Check do iOS. Uma única sessão por vez fica a cargo de quem chama; cancelar a
 * coroutine descarta tudo (mudança de rede, background e cancelamento nunca geram resultado parcial).
 */
class CheckOrchestrator(
    private val probes: ProbeCollector,
    private val load: LoadTransfer,
    private val restPlan: ProbePlan = CHECK_PLAN,
    private val loadPlan: ProbePlan = CHECK_PLAN,
    private val local: LocalDiagnostics? = null,
    private val loadProbes: LoadProbeCollector = LoadProbeCollector { d, p, _, cb -> probes.collect(d, p, cb) }
) {
    constructor(
        probes: ProbeCollector,
        load: suspend () -> LoadOutcome,
        restPlan: ProbePlan = CHECK_PLAN,
        loadPlan: ProbePlan = CHECK_PLAN,
        local: LocalDiagnostics? = null
    ) : this(probes, LoadTransfer(load), restPlan, loadPlan, local)

    constructor(transport: UdpProbeTransport, loadTransport: HttpLoadTransport, local: LocalDiagnostics? = null) : this(
        { d, p, cb -> transport.collect(d, p, onProgress = cb) },
        { unmetered, onFirstByte, onFraction -> loadTransport.transfer(unmetered, onFirstByte, onFraction) },
        local = local,
        loadProbes = { d, p, activity, cb -> transport.collect(d, p, activity, cb) }
    )

    suspend fun run(
        context: ResolvedMeasurementContext,
        env: CheckEnvironment = CheckEnvironment.NONE,
        onLocalMeasured: (CheckReadingResult?) -> Unit = {},
        onProgress: (CheckProgress) -> Unit = {}
    ): CheckResult {
        // Primeiro salto antes do repouso, só em Wi-Fi: não disputa banda com as fases de medição.
        val gatewayCapture = if (env.isWiFi) local?.probeGatewayWithSamples(env) else null
        val gatewayTelemetry = gatewayCapture?.telemetry
        val wifiReading = gatewayCapture?.samplesMs?.let { CheckReading.evaluate(it, local = true) }
        if (env.isWiFi) onLocalMeasured(wifiReading)
        val wifiBand = if (env.isWiFi && (gatewayTelemetry != null || env.wifiRadio != null)) {
            WiFiBandEvaluator.evaluate(gatewayTelemetry ?: WiFiLocalTelemetry(isWiFi = true), env.wifiRadio)
        } else null

        val rest = probes.collect(context.destination, restPlan) { event -> onProgress(progress(CheckPhase.REST, event, restPlan.count)) }
        if (rest.aborted) {
            return inconclusive(
                context = context,
                rest = rest.samples,
                load = null,
                reason = rest.abortReason,
                gateway = gatewayTelemetry,
                wifiBand = wifiBand,
                wifiReading = wifiReading,
                loadTransfer = LoadTransferStatus.NOT_RUN,
                restMetrics = diagnosticsOf(rest.samples, context.profileId)
            )
        }

        val (loadCollection, loadOutcome) = coroutineScope {
            val activity = LoadActivity()
            // Sob carga a barra segue o download (tempo ou volume), não a contagem de envios.
            val loadFraction = AtomicReference(0f)
            val transfer = async {
                try {
                    load.transfer(!env.isMetered && (env.isWiFi || env.isEthernet), activity::markStarted) { fraction ->
                        loadFraction.set(fraction)
                        onProgress(CheckProgress(CheckPhase.LOAD, loadRatio(fraction), null))
                    }
                } finally {
                    activity.markFinished()
                }
            }
            val collected = loadProbes.collect(context.destination, loadPlan, activity) { event ->
                val latest = (event as? ProbeProgress.Received)?.sample?.roundTripMilliseconds
                onProgress(CheckProgress(CheckPhase.LOAD, loadRatio(loadFraction.get()), latest))
            }
            if (collected.aborted) transfer.cancel()
            collected to (if (collected.aborted) LoadOutcome.Unavailable else transfer.await())
        }
        // Conexão que morre sob carga cancela a sessão inteira, como no iOS: nada de "pronto" sobre uma rota que caiu.
        if (loadCollection.aborted) {
            return inconclusive(
                context = context,
                rest = rest.samples,
                load = loadCollection.samples,
                reason = InconclusiveReason.POOR_SAMPLE_QUALITY,
                gateway = gatewayTelemetry,
                wifiBand = wifiBand,
                wifiReading = wifiReading,
                loadTransfer = LoadTransferStatus.FAILED_NO_BYTES,
                restMetrics = diagnosticsOf(rest.samples, context.profileId)
            )
        }

        // Repouso bom não é um Check Completo. Sem bytes de carga não houve estresse para sustentar
        // qualquer conclusão de Ranked, mesmo que o contrato legado do motor ainda aceite o repouso.
        if (loadOutcome !is LoadOutcome.Completed || loadOutcome.bytesTransferred <= 0L) {
            return incompleteLoad(
                context = context,
                rest = rest.samples,
                gateway = gatewayTelemetry,
                wifiBand = wifiBand,
                wifiReading = wifiReading,
                restMetrics = diagnosticsOf(rest.samples, context.profileId)
            )
        }

        if (loadCollection.samples.count { it.isValidResponse } < ProbeAcceptancePolicy.MINIMUM_VALID_RESPONSES) {
            return inconclusive(
                context = context,
                rest = rest.samples,
                load = loadCollection.samples,
                reason = InconclusiveReason.POOR_SAMPLE_QUALITY,
                gateway = gatewayTelemetry,
                wifiBand = wifiBand,
                wifiReading = wifiReading,
                loadTransfer = LoadTransferStatus.INSUFFICIENT_TRANSFER,
                restMetrics = diagnosticsOf(rest.samples, context.profileId)
            )
        }

        // A barra fecha antes de o resultado entrar.
        onProgress(CheckProgress(CheckPhase.LOAD, 1f, null))

        val usableLoad = loadCollection.samples

        // Arquitetura ainda contextualiza o jogo no motor. A coleta STUN disponível não prova topologia:
        // não a envia ao veredito nem oferece UPnP com base nela.
        val architecture = GameArchitectureRegistry.serverArchitecture(context.context.gameId)

        // Uma resposta DNS do gateway pode ser encaminhada; ela fica na telemetria factual e não atribui causa,
        // rebaixa o veredito ou recomenda aproximar-se do roteador.
        // Decisão 160: jogo achado via IGDB com classificação ambígua carrega mais de um
        // perfil candidato — o Check roda contra todos e vale o mais rigoroso. Jogo do
        // catálogo curado ou Check Geral (`candidateProfileIds == null`) continua no
        // caminho de sempre, perfil único.
        val candidateProfileIds = context.candidateProfileIds
        val assessment: GameReadinessAssessment
        val restMetrics: QualityMetrics
        val loadImpact: DeepCheckLoadImpact?
        if (candidateProfileIds != null) {
            assessment = GameReadinessEvaluator.evaluateConservative(
                restSamples = rest.samples,
                loadSamples = usableLoad,
                candidateProfiles = candidateProfileIds,
                confidence = MeasurementConfidence.HIGH,
                gatewayOutcome = GatewayProbeOutcome.Unobservable,
                serverArchitecture = architecture,
                natSnapshot = null,
                wifiBand = wifiBand
            )
            val matchingDeep = candidateProfileIds.firstNotNullOfOrNull { profile ->
                val deep = (DeepCheckEvaluator.evaluate(rest.samples, usableLoad, profile) as? DeepCheckEvaluation.Completed)?.result
                    ?: return@firstNotNullOfOrNull null
                val candidateAssessment = GameReadinessEvaluator.evaluate(
                    qualityResult = deep.restResult,
                    loadImpact = deep.metrics.loadImpact,
                    profile = profile,
                    confidence = MeasurementConfidence.HIGH,
                    gatewayOutcome = GatewayProbeOutcome.Unobservable,
                    serverArchitecture = architecture,
                    natSnapshot = null,
                    wifiBand = wifiBand
                )
                deep.takeIf { candidateAssessment.verdict == assessment.verdict }
            } ?: (DeepCheckEvaluator.evaluate(rest.samples, usableLoad, context.profileId) as? DeepCheckEvaluation.Completed)?.result
            restMetrics = matchingDeep?.restResult?.metrics ?: diagnosticsOf(rest.samples, context.profileId)
            loadImpact = matchingDeep?.metrics?.loadImpact
        } else {
            when (val deep = DeepCheckEvaluator.evaluate(rest.samples, usableLoad, context.profileId)) {
                is DeepCheckEvaluation.Inconclusive -> {
                    assessment = GameReadinessAssessment.INCONCLUSIVE
                    restMetrics = deep.diagnostics
                    loadImpact = null
                }
                is DeepCheckEvaluation.Completed -> {
                    assessment = GameReadinessEvaluator.evaluate(
                        qualityResult = deep.result.restResult,
                        loadImpact = deep.result.metrics.loadImpact,
                        profile = context.profileId,
                        confidence = MeasurementConfidence.HIGH,
                        gatewayOutcome = GatewayProbeOutcome.Unobservable,
                        serverArchitecture = architecture,
                        natSnapshot = null,
                        wifiBand = wifiBand
                    )
                    restMetrics = deep.result.restResult.metrics
                    loadImpact = deep.result.metrics.loadImpact
                }
            }
        }
        return CheckResult(
            context = context,
            assessment = assessment,
            restSamples = rest.samples,
            loadSamples = usableLoad,
            abortReason = null,
            localTelemetry = gatewayTelemetry,
            wifiBand = wifiBand,
            nat = null,
            wifiReading = wifiReading,
            loadTransfer = LoadTransferStatus.MEASURED,
            restMetrics = restMetrics,
            loadImpact = loadImpact
        )
    }

    private fun diagnosticsOf(samples: List<ProbeSample>, profile: QualityProfileId): QualityMetrics =
        when (val evaluation = QualityEvaluator.evaluate(samples, profile)) {
            is MeasurementEvaluation.Completed -> evaluation.result.metrics
            is MeasurementEvaluation.Inconclusive -> evaluation.diagnostics
        }

    private fun inconclusive(
        context: ResolvedMeasurementContext,
        rest: List<ProbeSample>,
        load: List<ProbeSample>?,
        reason: InconclusiveReason?,
        gateway: WiFiLocalTelemetry?,
        wifiBand: WiFiBandDiagnosticResult?,
        wifiReading: CheckReadingResult?,
        loadTransfer: LoadTransferStatus,
        restMetrics: QualityMetrics
    ) = CheckResult(
        context = context,
        assessment = GameReadinessAssessment.INCONCLUSIVE,
        restSamples = rest,
        loadSamples = load,
        abortReason = reason,
        localTelemetry = gateway,
        wifiBand = wifiBand,
        nat = null,
        wifiReading = wifiReading,
        loadTransfer = loadTransfer,
        restMetrics = restMetrics,
        loadImpact = null
    )

    /** A carga não transferiu dados: guarda o repouso como observação, mas não produz Check Completo. */
    private fun incompleteLoad(
        context: ResolvedMeasurementContext,
        rest: List<ProbeSample>,
        gateway: WiFiLocalTelemetry?,
        wifiBand: WiFiBandDiagnosticResult?,
        wifiReading: CheckReadingResult?,
        restMetrics: QualityMetrics
    ) = CheckResult(
        context = context,
        assessment = GameReadinessAssessment.INCONCLUSIVE,
        restSamples = rest,
        loadSamples = null,
        abortReason = null,
        localTelemetry = gateway,
        wifiBand = wifiBand,
        nat = null,
        wifiReading = wifiReading,
        loadTransfer = LoadTransferStatus.FAILED_NO_BYTES,
        restMetrics = restMetrics,
        loadImpact = null
    )

    /** Para em 98%: os 100% são o resultado na tela. */
    private fun loadRatio(fraction: Float) = 0.5f + 0.48f * fraction

    private fun progress(phase: CheckPhase, event: ProbeProgress, planned: Int): CheckProgress {
        val base = if (phase == CheckPhase.REST) 0f else 0.5f
        return when (event) {
            is ProbeProgress.Sent -> CheckProgress(phase, base + 0.5f * (event.sequence + 1) / planned, null)
            is ProbeProgress.Received -> CheckProgress(phase, base + 0.5f * (event.sample.sequence + 1) / planned, event.sample.roundTripMilliseconds)
        }
    }
}
