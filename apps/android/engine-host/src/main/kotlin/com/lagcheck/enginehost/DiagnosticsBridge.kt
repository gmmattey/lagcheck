package com.lagcheck.enginehost

import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReading
import com.lagcheck.domain.rules.DiagnosticsReadingResult
import com.lagcheck.domain.rules.DiagnosticsTarget
import com.lagcheck.domain.rules.DiagnosticsTargetError
import com.lagcheck.domain.rules.DiagnosticsTargetValidator
import com.lagcheck.network.diagnostics.CustomServerProbeResult
import com.lagcheck.network.diagnostics.DiagnosticsInternetPresets
import com.lagcheck.network.diagnostics.DiagnosticsProber
import com.lagcheck.network.diagnostics.LocalNetworkProbeResult
import com.lagcheck.network.diagnostics.ResolvedIp
import com.lagcheck.network.diagnostics.Stage
import com.lagcheck.session.DiagnosticsInternetCoordinator
import com.lagcheck.session.InternetDiagnosticsResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal interface DiagnosticsGateway {
    suspend fun resolveTargetAddresses(target: DiagnosticsTarget): List<ResolvedIp>

    suspend fun probeCustomServer(
        target: DiagnosticsTarget,
        resolvedIps: List<ResolvedIp>,
        onStage: (Stage) -> Unit,
        onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
    ): CustomServerProbeResult

    suspend fun probeLocalNetwork(
        transportType: RadioTelemetrySnapshot.TransportType,
        gatewayAddress: String?,
        allowEthernet: Boolean,
    ): LocalNetworkProbeResult

    suspend fun probeInternet(
        selectedRegionOrClosest: String?,
        availableRegionIds: List<String>,
        onRegionResolved: (String) -> Unit,
        onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
    ): InternetDiagnosticsResult
}

internal class RealDiagnosticsGateway(
    private val prober: DiagnosticsProber,
    private val internetCoordinator: DiagnosticsInternetCoordinator,
) : DiagnosticsGateway {
    override suspend fun resolveTargetAddresses(target: DiagnosticsTarget): List<ResolvedIp> =
        prober.resolveTargetAddresses(target)

    override suspend fun probeCustomServer(
        target: DiagnosticsTarget,
        resolvedIps: List<ResolvedIp>,
        onStage: (Stage) -> Unit,
        onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
    ): CustomServerProbeResult = prober.probeCustomServer(
        target = target,
        resolvedIps = resolvedIps,
        onStage = onStage,
        onProgress = onProgress,
    )

    override suspend fun probeLocalNetwork(
        transportType: RadioTelemetrySnapshot.TransportType,
        gatewayAddress: String?,
        allowEthernet: Boolean,
    ): LocalNetworkProbeResult = prober.probeLocalNetwork(
        transportType = transportType,
        gatewayAddress = gatewayAddress,
        allowEthernet = allowEthernet,
    )

    override suspend fun probeInternet(
        selectedRegionOrClosest: String?,
        availableRegionIds: List<String>,
        onRegionResolved: (String) -> Unit,
        onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit,
    ): InternetDiagnosticsResult = internetCoordinator.probe(
        selectedRegionOrClosest = selectedRegionOrClosest,
        availableRegionIds = availableRegionIds,
        onRegionResolved = onRegionResolved,
        onProgress = onProgress,
    )
}

internal class DiagnosticsBridge(
    private val gateway: DiagnosticsGateway,
    private val store: DiagnosticsStore,
    private val catalog: CatalogBridge,
    private val settings: SettingsBridge,
    private val sessionCoordinator: ActiveSessionCoordinator,
    private val scope: CoroutineScope,
    private val emit: (JsonObject) -> Unit,
) {
    fun serverStart(command: JsonObject, requestId: String?) {
        val sessionId = command.strictString("sessionId")
        if (!sessionId.isValidId()) {
            emitError(requestId, sessionId, ErrorCodes.INVALID_SESSION_ID, "sessionId é obrigatório")
            return
        }
        val validSessionId = requireNotNull(sessionId)
        if (sessionCoordinator.isBusy()) {
            emitError(requestId, validSessionId, ErrorCodes.SESSION_ACTIVE, "Já existe uma medição em andamento")
            return
        }

        val target = when (val parsed = parseValidatedTarget(command, requestId, validSessionId)) {
            is TargetParseResult.Valid -> parsed.target
            is TargetParseResult.Invalid -> {
                emit(parsed.error)
                return
            }
        }
        val observedTransport = parseOptionalObservedTransport(command)
        if (observedTransport == null) {
            emitError(requestId, validSessionId, ErrorCodes.INVALID_REQUEST, "environment inválido")
            return
        }

        val terminalEmitted = AtomicBoolean(false)
        val cancelReason = AtomicReference("user_cancelled")
        lateinit var jobRef: Job

        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                emitStarted(requestId, validSessionId, tab = TAB_SERVER)
                emitProgress(
                    sessionId = validSessionId,
                    tab = TAB_SERVER,
                    stage = "resolving_dns",
                    completed = 0,
                    planned = SERVER_PLANNED_PROBES,
                    resolvedIps = emptyList(),
                )

                val resolvedIps = gateway.resolveTargetAddresses(target)
                currentCoroutineContext().ensureActive()

                if (resolvedIps.isEmpty()) {
                    val reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_STEAM_A2S, emptyList())
                    sessionCoordinator.clear(validSessionId)
                    terminalEmitted.set(true)
                    emitResult(
                        sessionId = validSessionId,
                        tab = TAB_SERVER,
                        target = target,
                        usedIp = null,
                        resolvedIps = emptyList(),
                        observedTransport = observedTransport,
                        tcpAbortedAfter5Failures = false,
                        reading = reading,
                    )
                    return@launch
                }

                val currentStage = AtomicReference("probing_udp_a2s")
                val probeResult = gateway.probeCustomServer(
                    target = target,
                    resolvedIps = resolvedIps,
                    onStage = { stage ->
                        if (jobRef.isActive && !terminalEmitted.get()) {
                            val stageWire = when (stage) {
                                Stage.UDP_STEAM_A2S -> "probing_udp_a2s"
                                Stage.TCP_FALLBACK -> "probing_tcp_connect"
                            }
                            currentStage.set(stageWire)
                            emitProgress(
                                sessionId = validSessionId,
                                tab = TAB_SERVER,
                                stage = stageWire,
                                completed = 0,
                                planned = SERVER_PLANNED_PROBES,
                                resolvedIps = resolvedIps,
                            )
                        }
                    },
                    onProgress = { completed, planned, latestPingMs ->
                        if (jobRef.isActive && !terminalEmitted.get()) {
                            emitProgress(
                                sessionId = validSessionId,
                                tab = TAB_SERVER,
                                stage = currentStage.get(),
                                completed = completed,
                                planned = planned,
                                latestPingMs = latestPingMs,
                                resolvedIps = resolvedIps,
                            )
                        }
                    },
                )
                currentCoroutineContext().ensureActive()

                store.recordHistory(
                    target = target,
                    reading = probeResult.reading,
                    usedIp = probeResult.usedIp?.address,
                    resolvedIps = probeResult.resolvedIps.map { it.address },
                    observedTransport = observedTransport,
                    tcpAbortedAfter5Failures = probeResult.tcpAbortedAfter5Failures,
                )

                sessionCoordinator.clear(validSessionId)
                terminalEmitted.set(true)
                emitResult(
                    sessionId = validSessionId,
                    tab = TAB_SERVER,
                    target = target,
                    usedIp = probeResult.usedIp,
                    resolvedIps = probeResult.resolvedIps,
                    observedTransport = observedTransport,
                    tcpAbortedAfter5Failures = probeResult.tcpAbortedAfter5Failures,
                    reading = probeResult.reading,
                )
            } catch (_: CancellationException) {
                sessionCoordinator.clear(validSessionId)
                terminalEmitted.set(true)
                emitError(sessionId = validSessionId, code = ErrorCodes.CANCELLED, message = "Medição cancelada")
            } catch (e: Exception) {
                System.err.println("diagnostics: ${e.javaClass.simpleName}")
                sessionCoordinator.clear(validSessionId)
                terminalEmitted.set(true)
                emitError(sessionId = validSessionId, code = ErrorCodes.ENGINE_FAILURE, message = "O motor não concluiu a medição")
            } finally {
                sessionCoordinator.clear(validSessionId)
            }
        }
        jobRef = job
        launchDiagnosticsSession(validSessionId, job, cancelReason, terminalEmitted, requestId)
    }

    fun localStart(command: JsonObject, requestId: String?) {
        val sessionId = command.strictString("sessionId")
        if (!sessionId.isValidId()) {
            emitError(requestId, sessionId, ErrorCodes.INVALID_SESSION_ID, "sessionId é obrigatório")
            return
        }
        val validSessionId = requireNotNull(sessionId)
        if (sessionCoordinator.isBusy()) {
            emitError(requestId, validSessionId, ErrorCodes.SESSION_ACTIVE, "Já existe uma medição em andamento")
            return
        }

        val parsedEnv = parseLocalEnvironment(command.obj("environment"))
        if (parsedEnv == null) {
            emitError(requestId, validSessionId, ErrorCodes.INVALID_REQUEST, "environment inválido")
            return
        }

        val terminalEmitted = AtomicBoolean(false)
        val cancelReason = AtomicReference("user_cancelled")

        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                emitStarted(requestId, validSessionId, tab = TAB_LOCAL)
                val supportsGatewayProbe =
                    (parsedEnv.radioTransport == RadioTelemetrySnapshot.TransportType.WIFI ||
                        parsedEnv.radioTransport == RadioTelemetrySnapshot.TransportType.ETHERNET) &&
                        isValidIpv4Literal(parsedEnv.gatewayAddress)
                val planned = if (supportsGatewayProbe) LOCAL_PLANNED_PROBES else 0

                emitProgress(
                    sessionId = validSessionId,
                    tab = TAB_LOCAL,
                    stage = "probing_gateway_dns",
                    completed = 0,
                    planned = planned,
                    resolvedIps = emptyList(),
                )

                val probeResult = gateway.probeLocalNetwork(
                    transportType = parsedEnv.radioTransport,
                    gatewayAddress = parsedEnv.gatewayAddress,
                    allowEthernet = true,
                )
                currentCoroutineContext().ensureActive()

                val reading = when (probeResult) {
                    is LocalNetworkProbeResult.Supported -> probeResult.reading
                    is LocalNetworkProbeResult.UnsupportedTransport ->
                        DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_DNS_LOCAL, emptyList())
                }

                sessionCoordinator.clear(validSessionId)
                terminalEmitted.set(true)
                emitResult(
                    sessionId = validSessionId,
                    tab = TAB_LOCAL,
                    resolvedIps = emptyList(),
                    observedTransport = parsedEnv.transportType,
                    tcpAbortedAfter5Failures = false,
                    reading = reading,
                )
            } catch (_: CancellationException) {
                sessionCoordinator.clear(validSessionId)
                terminalEmitted.set(true)
                emitError(sessionId = validSessionId, code = ErrorCodes.CANCELLED, message = "Medição cancelada")
            } catch (e: Exception) {
                System.err.println("diagnostics: ${e.javaClass.simpleName}")
                sessionCoordinator.clear(validSessionId)
                terminalEmitted.set(true)
                emitError(sessionId = validSessionId, code = ErrorCodes.ENGINE_FAILURE, message = "O motor não concluiu a medição")
            } finally {
                sessionCoordinator.clear(validSessionId)
            }
        }

        launchDiagnosticsSession(validSessionId, job, cancelReason, terminalEmitted, requestId)
    }

    fun internetStart(command: JsonObject, requestId: String?) {
        val sessionId = command.strictString("sessionId")
        if (!sessionId.isValidId()) {
            emitError(requestId, sessionId, ErrorCodes.INVALID_SESSION_ID, "sessionId é obrigatório")
            return
        }
        val validSessionId = requireNotNull(sessionId)
        if (sessionCoordinator.isBusy()) {
            emitError(requestId, validSessionId, ErrorCodes.SESSION_ACTIVE, "Já existe uma medição em andamento")
            return
        }

        if (!command.containsKey("regionId") || command.isExplicitNull("regionId") || command.strictString("regionId") == null) {
            emitError(requestId, validSessionId, ErrorCodes.INVALID_REQUEST, "regionId é obrigatório")
            return
        }
        val regionId = command.strictString("regionId")!!.trim()
        val isClosest = regionId == DiagnosticsInternetCoordinator.CLOSEST_OPTION_ID
        if (regionId.isEmpty() || (!isClosest && regionId !in GlobalProbeRegions.allowedRegionIds)) {
            emitError(requestId, validSessionId, ErrorCodes.INVALID_REGION_CHOICE, "Região inválida")
            return
        }

        val observedTransport = parseOptionalObservedTransport(command)
        if (observedTransport == null) {
            emitError(requestId, validSessionId, ErrorCodes.INVALID_REQUEST, "environment inválido")
            return
        }

        val terminalEmitted = AtomicBoolean(false)
        val cancelReason = AtomicReference("user_cancelled")
        lateinit var jobRef: Job

        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                emitStarted(requestId, validSessionId, tab = TAB_INTERNET)
                val language = settings.language()
                val catalogState = catalog.current()
                val availableRegionIds = catalogState?.payload?.regions
                    ?.map { it.id }
                    ?.filter { it in GlobalProbeRegions.allowedRegionIds }
                    ?.takeIf { it.isNotEmpty() }
                    ?: DiagnosticsInternetPresets.FIXED_REGION_IDS
                val plannedCount = DiagnosticsInternetPresets.INTERNET_PROBE_PLAN.count
                val activeRegionId = AtomicReference<String?>(if (isClosest) null else regionId)
                val initialRegionLabel = activeRegionId.get()?.let { catalog.regionLabelForId(it, language, catalogState) }

                emitProgress(
                    sessionId = validSessionId,
                    tab = TAB_INTERNET,
                    stage = if (isClosest) "selecting_region" else "probing_gamelift",
                    completed = 0,
                    planned = plannedCount,
                    resolvedIps = emptyList(),
                    regionId = activeRegionId.get(),
                    regionLabel = initialRegionLabel,
                )

                val result = gateway.probeInternet(
                    selectedRegionOrClosest = regionId,
                    availableRegionIds = availableRegionIds,
                    onRegionResolved = { resolvedId ->
                        activeRegionId.set(resolvedId)
                        if (jobRef.isActive && !terminalEmitted.get()) {
                            emitProgress(
                                sessionId = validSessionId,
                                tab = TAB_INTERNET,
                                stage = "probing_gamelift",
                                completed = 0,
                                planned = plannedCount,
                                resolvedIps = emptyList(),
                                regionId = resolvedId,
                                regionLabel = catalog.regionLabelForId(resolvedId, language, catalogState),
                            )
                        }
                    },
                    onProgress = { completed, planned, latestPingMs ->
                        if (jobRef.isActive && !terminalEmitted.get()) {
                            val currentRegion = activeRegionId.get()
                            emitProgress(
                                sessionId = validSessionId,
                                tab = TAB_INTERNET,
                                stage = "probing_gamelift",
                                completed = completed,
                                planned = planned,
                                latestPingMs = latestPingMs,
                                resolvedIps = emptyList(),
                                regionId = currentRegion,
                                regionLabel = currentRegion?.let { catalog.regionLabelForId(it, language, catalogState) },
                            )
                        }
                    },
                )
                currentCoroutineContext().ensureActive()

                val measuredLabel = catalog.regionLabelForId(result.regionId, language, catalogState)
                sessionCoordinator.clear(validSessionId)
                terminalEmitted.set(true)
                emitResult(
                    sessionId = validSessionId,
                    tab = TAB_INTERNET,
                    resolvedIps = emptyList(),
                    regionId = result.regionId,
                    regionLabel = measuredLabel,
                    observedTransport = observedTransport,
                    tcpAbortedAfter5Failures = false,
                    reading = result.reading,
                )
            } catch (_: CancellationException) {
                sessionCoordinator.clear(validSessionId)
                terminalEmitted.set(true)
                emitError(sessionId = validSessionId, code = ErrorCodes.CANCELLED, message = "Medição cancelada")
            } catch (e: Exception) {
                System.err.println("diagnostics: ${e.javaClass.simpleName}")
                sessionCoordinator.clear(validSessionId)
                terminalEmitted.set(true)
                emitError(sessionId = validSessionId, code = ErrorCodes.ENGINE_FAILURE, message = "O motor não concluiu a medição")
            } finally {
                sessionCoordinator.clear(validSessionId)
            }
        }
        jobRef = job
        launchDiagnosticsSession(validSessionId, job, cancelReason, terminalEmitted, requestId)
    }

    fun cancel(command: JsonObject, requestId: String?) {
        val sessionId = command.strictString("sessionId")
        if (!sessionId.isValidId()) {
            emitError(requestId, sessionId, ErrorCodes.INVALID_SESSION_ID, "sessionId é obrigatório")
            return
        }
        val reason = if (command.containsKey("reason") && !command.isExplicitNull("reason")) {
            val raw = command.strictString("reason")?.takeIf { it in VALID_CANCEL_REASONS }
            if (raw == null) {
                emitError(requestId, sessionId, ErrorCodes.INVALID_REQUEST, "reason inválido")
                return
            }
            raw
        } else {
            "user_cancelled"
        }

        val validSessionId = requireNotNull(sessionId)
        if (!sessionCoordinator.cancel(validSessionId, SessionKind.DIAGNOSTICS, reason)) {
            emitError(requestId, validSessionId, ErrorCodes.SESSION_NOT_FOUND, "Nenhuma medição ativa com este sessionId")
            return
        }
        emit(HostJson.message("diagnostics.cancelled", requestId, validSessionId) {
            put("reason", reason)
        })
    }

    fun targetsList(requestId: String?): JsonObject =
        targetsResponse(requestId, store.listTargets())

    fun targetsSave(command: JsonObject, requestId: String?): JsonObject {
        if (command.containsKey("label") && !command.isExplicitNull("label") && command.strictString("label") == null) {
            return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "label inválido")
        }
        val target = when (val parsed = parseValidatedTarget(command, requestId, sessionId = null)) {
            is TargetParseResult.Valid -> parsed.target
            is TargetParseResult.Invalid -> return parsed.error
        }
        val label = command.strictString("label")
        val updated = store.saveTarget(target, label)
        return targetsResponse(requestId, updated)
    }

    fun targetsRemove(command: JsonObject, requestId: String?): JsonObject {
        val targetKey = command.strictString("targetKey")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return errorJson(requestId, ErrorCodes.INVALID_REQUEST, "targetKey é obrigatório")
        val updated = store.removeTarget(targetKey)
        return targetsResponse(requestId, updated)
    }

    fun historyList(requestId: String?): JsonObject =
        historyResponse(requestId, store.listHistory())

    fun historyClear(requestId: String?): JsonObject =
        historyResponse(requestId, store.clearHistory())

    private sealed interface TargetParseResult {
        data class Valid(val target: DiagnosticsTarget) : TargetParseResult
        data class Invalid(val error: JsonObject) : TargetParseResult
    }

    private fun parseValidatedTarget(
        command: JsonObject,
        requestId: String?,
        sessionId: String?,
    ): TargetParseResult {
        if (command.containsKey("host") && !command.isExplicitNull("host") && command.strictString("host") == null) {
            return TargetParseResult.Invalid(errorJson(requestId, ErrorCodes.INVALID_TARGET, "Destino inválido", sessionId))
        }
        val rawHost = command.strictString("host") ?: ""
        val rawPort: String? = if (command.containsKey("port") && !command.isExplicitNull("port")) {
            val intPort = command.strictInt("port")
            val strPort = command.strictString("port")
            if (intPort == null && strPort == null) {
                return TargetParseResult.Invalid(errorJson(requestId, ErrorCodes.INVALID_TARGET, "Porta inválida", sessionId))
            }
            intPort?.toString() ?: strPort
        } else {
            null
        }

        val validation = DiagnosticsTargetValidator.validate(
            rawHost = rawHost,
            rawPort = rawPort,
            defaultPort = null,
        )
        val target = validation.target
        if (!validation.valid || target == null) {
            val message = when (validation.error) {
                DiagnosticsTargetError.EMPTY_HOST -> "Informe o endereço do servidor"
                DiagnosticsTargetError.UNSPECIFIED_HOST -> "Endereço não especificado não é permitido"
                DiagnosticsTargetError.INVALID_PORT -> "Porta inválida (use 1 a 65535)"
                else -> "Destino inválido"
            }
            return TargetParseResult.Invalid(errorJson(requestId, ErrorCodes.INVALID_TARGET, message, sessionId))
        }
        return TargetParseResult.Valid(target)
    }

    private fun launchDiagnosticsSession(
        sessionId: String,
        job: Job,
        cancelReason: AtomicReference<String>,
        terminalEmitted: AtomicBoolean,
        requestId: String?,
    ) {
        if (!sessionCoordinator.tryAcquire(sessionId, SessionKind.DIAGNOSTICS, job, cancelReason)) {
            job.cancel()
            emitError(requestId, sessionId, ErrorCodes.SESSION_ACTIVE, "Já existe uma medição em andamento")
            return
        }
        job.invokeOnCompletion { cause ->
            if (cause is CancellationException && terminalEmitted.compareAndSet(false, true)) {
                sessionCoordinator.clear(sessionId)
                emitError(sessionId = sessionId, code = ErrorCodes.CANCELLED, message = "Medição cancelada")
            }
        }
        job.start()
    }

    private fun emitStarted(requestId: String?, sessionId: String, tab: String) =
        emit(HostJson.message("diagnostics.started", requestId, sessionId) {
            put("protocol", PROTOCOL_V2)
            put("tab", tab)
        })

    private fun emitProgress(
        sessionId: String,
        tab: String,
        stage: String,
        completed: Int,
        planned: Int,
        latestPingMs: Double? = null,
        resolvedIps: List<ResolvedIp>,
        regionId: String? = null,
        regionLabel: String? = null,
    ) = emit(HostJson.message("diagnostics.progress", sessionId = sessionId) {
        put("tab", tab)
        put("stage", stage)
        put("completed", completed)
        put("planned", planned)
        latestPingMs?.let { put("latestPingMs", it) }
        put("resolvedIps", resolvedIpsJson(resolvedIps))
        regionId?.let { put("regionId", it) }
        regionLabel?.let { put("regionLabel", it) }
    })

    private fun emitResult(
        sessionId: String,
        tab: String,
        target: DiagnosticsTarget? = null,
        usedIp: ResolvedIp? = null,
        resolvedIps: List<ResolvedIp>,
        regionId: String? = null,
        regionLabel: String? = null,
        observedTransport: String,
        tcpAbortedAfter5Failures: Boolean,
        reading: DiagnosticsReadingResult,
    ) = emit(HostJson.message("diagnostics.result", sessionId = sessionId) {
        put("tab", tab)
        target?.let {
            put("targetKey", it.toTargetKey())
            put("host", it.host)
            put("port", it.port)
        }
        usedIp?.let { put("usedIp", it.toJson()) }
        put("resolvedIps", resolvedIpsJson(resolvedIps))
        regionId?.let { put("regionId", it) }
        regionLabel?.let { put("regionLabel", it) }
        put("observedTransport", observedTransport)
        put("tcpAbortedAfter5Failures", tcpAbortedAfter5Failures)
        put("reading", reading.toJson())
    })

    private fun targetsResponse(requestId: String?, list: List<SavedDiagnosticsTargetEntry>): JsonObject =
        HostJson.message("diagnostics.targets.list", requestId) {
            put("targets", buildJsonArray { list.forEach { add(it.toJson()) } })
        }

    private fun historyResponse(requestId: String?, list: List<DiagnosticsHistoryEntryV2>): JsonObject =
        HostJson.message("diagnostics.history.list", requestId) {
            put("entries", buildJsonArray { list.forEach { add(it.toJson()) } })
        }

    private fun resolvedIpsJson(ips: List<ResolvedIp>): JsonArray =
        buildJsonArray { ips.forEach { add(it.toJson()) } }

    private fun ResolvedIp.toJson(): JsonObject = buildJsonObject {
        put("address", address)
        put("kind", kind.name)
    }

    private fun DiagnosticsReadingResult.toJson(): JsonObject = buildJsonObject {
        put("ruleVersion", ruleVersion)
        put("protocol", protocol.name)
        put("status", status.name)
        put("plannedCount", plannedCount)
        put("validCount", validCount)
        put("failureCount", failureCount)
        put("timeoutCount", timeoutCount)
        put("transportErrorCount", transportErrorCount)
        put("invalidResponseCount", invalidResponseCount)
        p50Ms?.let { put("p50Ms", it) }
        p95Ms?.let { put("p95Ms", it) }
        minMs?.let { put("minMs", it) }
        maxMs?.let { put("maxMs", it) }
        jitterMs?.let { put("jitterMs", it) }
        packetLossPercentage?.let { put("packetLossPercentage", it) }
    }

    private fun isValidIpv4Literal(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        val parts = value.trim().split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() &&
                part.length <= 3 &&
                part.all { it in '0'..'9' } &&
                !(part.length > 1 && part[0] == '0') &&
                (part.toIntOrNull() in 0..255)
        }
    }

    private fun emitError(requestId: String? = null, sessionId: String? = null, code: String, message: String) =
        emit(errorJson(requestId, code, message, sessionId))

    private fun errorJson(requestId: String?, code: String, message: String, sessionId: String? = null): JsonObject =
        HostJson.message("error", requestId, sessionId) {
            put("code", code)
            put("message", message)
        }

    private companion object {
        const val PROTOCOL_V2 = "lagcheck-engine-v2"
        const val TAB_SERVER = "server"
        const val TAB_LOCAL = "local"
        const val TAB_INTERNET = "internet"
        const val SERVER_PLANNED_PROBES = 20
        const val LOCAL_PLANNED_PROBES = 5
        val VALID_CANCEL_REASONS = setOf("user_cancelled", "network_changed", "power_suspended", "region_changed")
    }
}
