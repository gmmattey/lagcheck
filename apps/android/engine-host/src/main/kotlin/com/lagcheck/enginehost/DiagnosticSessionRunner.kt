package com.lagcheck.enginehost

import com.lagcheck.catalog.CatalogResolutionException
import com.lagcheck.catalog.GameContext
import com.lagcheck.catalog.Platform
import com.lagcheck.catalog.RemoteCatalogResolution
import com.lagcheck.catalog.RemoteCatalogResolver
import com.lagcheck.catalog.ResolvedMeasurementContext
import com.lagcheck.desktop.analytics.ProductAnalyticsEvent
import com.lagcheck.domain.catalog.RemoteRegionRule
import com.lagcheck.domain.model.GameReadinessAssessment
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.QualityProfileId
import com.lagcheck.domain.model.SpikePattern
import com.lagcheck.domain.presentation.ReadinessPresenter
import com.lagcheck.domain.presentation.UiStrings
import com.lagcheck.domain.rules.BufferbloatRuleV1
import com.lagcheck.domain.rules.CheckReadingResult
import com.lagcheck.domain.rules.DeepCheckLoadImpactRuleV5
import com.lagcheck.domain.rules.EvidenceRecommendationEngine
import com.lagcheck.domain.rules.GameReadinessEvaluator
import com.lagcheck.domain.rules.QualityEvaluator
import com.lagcheck.domain.rules.RegionalSelectionDecision
import com.lagcheck.domain.rules.RegionalSelectionRule
import com.lagcheck.domain.rules.RootCauseEvaluator
import com.lagcheck.domain.rules.SampleQualityEvaluator
import com.lagcheck.domain.rules.SpikePatternEvaluator
import com.lagcheck.domain.rules.UseCaseEvaluator
import com.lagcheck.engine.LagCheckEngine
import com.lagcheck.session.CheckEnvironment
import com.lagcheck.session.CheckMode
import com.lagcheck.session.CheckOrchestrator
import com.lagcheck.session.CheckPhase
import com.lagcheck.session.CheckProgress
import com.lagcheck.session.CheckResult
import com.lagcheck.session.LoadTransferStatus
import com.lagcheck.session.PlatformLabels
import com.lagcheck.session.QuickCheckOrchestrator
import com.lagcheck.session.RegionalPreReadCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

internal class DiagnosticSessionRunner(
    private val catalog: CatalogBridge,
    private val regionBridge: RegionBridge,
    private val preReadCoordinator: RegionalPreReadCoordinator,
    private val settings: SettingsBridge,
    private val orchestrator: CheckOrchestrator,
    private val quickOrchestrator: QuickCheckOrchestrator,
    private val analytics: AnalyticsBridge,
    private val historyV2: HistoryV2Store,
    private val scope: CoroutineScope,
    private val clockMillis: () -> Long,
    private val emit: (JsonObject) -> Unit,
    private val sessionCoordinator: ActiveSessionCoordinator = ActiveSessionCoordinator(),
) {
    private val v1History = CopyOnWriteArrayList<JsonObject>()
    private val lastTestedByGameId = ConcurrentHashMap<String, Long>()
    private val v1Engine = DiagnosticEngine(catalog, orchestrator)

    fun cancelAll() {
        sessionCoordinator.cancelAll()
    }

    fun clearLastTested() {
        lastTestedByGameId.clear()
    }

    fun lastTestedSnapshot(): Map<String, Long> {
        val merged = LinkedHashMap<String, Long>()
        for ((k, v) in historyV2.lastTestedByGameId()) {
            merged[k] = v
        }
        for ((k, v) in lastTestedByGameId) {
            val prev = merged[k]
            if (prev == null || v > prev) merged[k] = v
        }
        return merged
    }

    fun emitV1History(requestId: String?) {
        emit(HostJson.message("history.snapshot", requestId) {
            put("entries", JsonArray(v1History.toList()))
        })
    }

    fun emitHistoryStability(command: JsonObject, requestId: String?) {
        val requestObject = (command["request"] as? JsonObject) ?: command
        val summaryElement = HostJson.parse(LagCheckEngine.stabilitySummary(HostJson.encode(requestObject)))
        emit(HostJson.message("history.stability", requestId) {
            put("summary", summaryElement)
        })
    }

    fun start(command: JsonObject, requestId: String?, version: ProtocolVersion) {
        when (version) {
            ProtocolVersion.V1 -> startV1(command, requestId)
            ProtocolVersion.V2 -> startV2(command, requestId)
        }
    }

    fun cancel(command: JsonObject, requestId: String?, version: ProtocolVersion) {
        val sessionId = command.string("sessionId")
        if (version == ProtocolVersion.V2 && !sessionId.isValidId()) {
            emitError(requestId, sessionId, ErrorCodes.INVALID_SESSION_ID, "sessionId é obrigatório")
            return
        }
        val reason = if (version == ProtocolVersion.V2) {
            if (command.containsKey("reason") && !command.isExplicitNull("reason")) {
                val raw = command.strictString("reason")?.takeIf { it in VALID_CANCEL_REASONS }
                if (raw == null) {
                    emitError(requestId, sessionId, ErrorCodes.INVALID_REQUEST, "reason inválido")
                    return
                }
                raw
            } else {
                "user_cancelled"
            }
        } else {
            "cancelled"
        }

        if (sessionId == null) {
            emitError(requestId, null, ErrorCodes.SESSION_NOT_FOUND, "Nenhuma medição ativa com este sessionId")
            return
        }
        when (
            sessionCoordinator.tryBeginCancel(sessionId, SessionKind.CHECK, reason) {
                emit(HostJson.message("cancelled", requestId, sessionId) {
                    if (version == ProtocolVersion.V2) put("reason", reason)
                })
            }
        ) {
            CancelAttempt.CANCELLED -> Unit
            CancelAttempt.ALREADY_COMPLETING -> Unit
            CancelAttempt.NOT_FOUND ->
                emitError(requestId, sessionId, ErrorCodes.SESSION_NOT_FOUND, "Nenhuma medição ativa com este sessionId")
        }
    }

    private fun startV1(command: JsonObject, requestId: String?) {
        val sessionId = command.string("sessionId")
        if (!sessionId.isValidId()) {
            emitError(requestId, sessionId, ErrorCodes.INVALID_SESSION_ID, "sessionId é obrigatório")
            return
        }
        val validSessionId = requireNotNull(sessionId)
        if (sessionCoordinator.isBusy()) {
            emitError(requestId, validSessionId, ErrorCodes.SESSION_ACTIVE, "Já existe uma medição em andamento")
            return
        }
        val rawGameId = command.string("gameId")?.takeIf { it.isNotBlank() }
        val analyticsGameId = if (rawGameId == null || PlatformLabels.isGenericGameId(rawGameId)) {
            GameContext.GENERIC_GAMING_ID
        } else {
            rawGameId
        }
        val telemetry = AtomicReference(SessionTelemetry(analyticsGameId, "pc", "unknown", "unknown", System.nanoTime()))
        val started = AtomicBoolean(false)
        val cancelReason = AtomicReference("cancelled")
        val entryRef = AtomicReference<ActiveSessionCoordinator.ActiveEntry?>(null)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val entry = requireNotNull(entryRef.get())
            try {
                val result = v1Engine.run(
                    gameId = rawGameId,
                    onResolved = { resolved ->
                        val updated = SessionTelemetry(analyticsGameId, "pc", "unknown", resolved.regionId, System.nanoTime())
                        telemetry.set(updated)
                        val emitted = entry.emitIfRunning {
                            started.set(true)
                            emit(HostJson.message("started", requestId, validSessionId) { put("protocol", PROTOCOL_V1) })
                        }
                        if (!emitted) throw CancellationException("cancelled")
                        analytics.send(ProductAnalyticsEvent.LagcheckStarted(updated.gameId, "pc", "unknown", updated.regionId))
                    },
                    onProgress = { progress ->
                        entry.emitIfRunning { emitV1Progress(validSessionId, progress, telemetry.get().regionId) }
                    },
                )
                currentCoroutineContext().ensureActive()
                val currentTelemetry = telemetry.get()
                val abortReason = result.abortReason
                val isInconclusive = terminalKind(abortReason) == TerminalKind.INCONCLUSIVE || result.verdict == "inconclusive"
                val historyEntry = if (!isInconclusive) result.history(validSessionId, currentTelemetry.gameId) else null

                if (!entry.tryBeginCompletion()) {
                    throw CancellationException("cancelled")
                }
                if (historyEntry != null) v1History += historyEntry
                // Livre antes de entregar: o pedido seguinte chega logo após o resultado.
                sessionCoordinator.clear(entry)

                if (isInconclusive) {
                    trackOnce(currentTelemetry) {
                        ProductAnalyticsEvent.LagcheckInconclusive(
                            currentTelemetry.gameId, "pc", "unknown", result.regionId, abortReason ?: "verdict_inconclusive"
                        )
                    }
                    emitError(sessionId = validSessionId, code = ErrorCodes.INCONCLUSIVE_V1, message = "Medição inconclusiva")
                } else {
                    trackOnce(currentTelemetry) {
                        ProductAnalyticsEvent.LagcheckCompleted(
                            currentTelemetry.gameId, "pc", "unknown", result.regionId, result.verdict, currentTelemetry.durationSeconds()
                        )
                    }
                    emit(HostJson.message("result", sessionId = validSessionId) { result.putInto(this) })
                }
            } catch (_: CancellationException) {
                handleSessionCancelled(entry, telemetry, started, cancelReason)
            } catch (error: EngineFailure) {
                if (entry.tryFail { sessionCoordinator.clear(entry) }) {
                    emitError(sessionId = validSessionId, code = error.code, message = error.message)
                } else if (entry.isCancelled()) {
                    handleSessionCancelled(entry, telemetry, started, cancelReason)
                }
            } catch (_: Exception) {
                if (entry.tryFail { sessionCoordinator.clear(entry) }) {
                    emitError(sessionId = validSessionId, code = ErrorCodes.ENGINE_FAILURE, message = "O motor não concluiu a medição")
                } else if (entry.isCancelled()) {
                    handleSessionCancelled(entry, telemetry, started, cancelReason)
                }
            } finally {
                sessionCoordinator.clear(entry)
            }
        }
        launchSession(validSessionId, job, cancelReason, entryRef, requestId)
    }

    private fun startV2(command: JsonObject, requestId: String?) {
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

        val modeStr = command.strictString("mode")
        val mode = when (modeStr) {
            "complete" -> CheckMode.COMPLETE
            "quick" -> CheckMode.QUICK
            else -> {
                emitError(requestId, validSessionId, ErrorCodes.INVALID_REQUEST, "mode deve ser complete ou quick")
                return
            }
        }

        val parsedEnv = parseEnvironment(command.obj("environment"))
        if (parsedEnv == null) {
            emitError(requestId, validSessionId, ErrorCodes.INVALID_REQUEST, "environment inválido")
            return
        }
        val requiresMeteredConsent = parsedEnv.checkEnvironment.isMetered || parsedEnv.transportType == "cellular"
        if (requiresMeteredConsent && mode == CheckMode.COMPLETE && !parsedEnv.consentGiven) {
            emitError(requestId, validSessionId, ErrorCodes.METERED_CONSENT_REQUIRED, "Consentimento de dados limitado é obrigatório")
            return
        }

        if (command.containsKey("gameId") && !command.isExplicitNull("gameId") && command.strictString("gameId") == null) {
            emitError(requestId, validSessionId, ErrorCodes.INVALID_REQUEST, "gameId inválido")
            return
        }
        if (command.containsKey("regionChoice") && !command.isExplicitNull("regionChoice") && command.strictString("regionChoice") == null) {
            emitError(requestId, validSessionId, ErrorCodes.INVALID_REGION_CHOICE, "regionChoice inválido")
            return
        }
        if (command.containsKey("rememberChoice") && !command.isExplicitNull("rememberChoice") && command.strictBoolean("rememberChoice") == null) {
            emitError(requestId, validSessionId, ErrorCodes.INVALID_REQUEST, "rememberChoice inválido")
            return
        }

        val rawGameId = command.strictString("gameId")?.trim()?.takeIf { it.isNotEmpty() }
        val isGeneric = rawGameId == null || PlatformLabels.isGenericGameId(rawGameId)
        val canonicalGameId = if (isGeneric) GameContext.GENERIC_GAMING_ID else requireNotNull(rawGameId)

        val regionChoice = if (command.containsKey("regionChoice") && !command.isExplicitNull("regionChoice")) {
            val raw = command.strictString("regionChoice")?.trim()
            if (raw.isNullOrEmpty()) {
                emitError(requestId, validSessionId, ErrorCodes.INVALID_REGION_CHOICE, "regionChoice inválido")
                return
            }
            raw
        } else null
        val rememberChoice = command.strictBoolean("rememberChoice") ?: false

        val telemetry = AtomicReference(
            SessionTelemetry(canonicalGameId, "pc", parsedEnv.transportType, "unknown", System.nanoTime())
        )
        val started = AtomicBoolean(false)
        val cancelReason = AtomicReference("user_cancelled")
        val entryRef = AtomicReference<ActiveSessionCoordinator.ActiveEntry?>(null)

        val job = scope.launch(start = CoroutineStart.LAZY) {
            val entry = requireNotNull(entryRef.get())
            try {
                val state = catalog.currentOrAwait()
                    ?: throw EngineFailure(ErrorCodes.CATALOG_UNAVAILABLE, "Catálogo indisponível no momento. Verifique sua conexão e tente novamente.")
                if (state.cache.page.games.isEmpty()) {
                    throw EngineFailure(ErrorCodes.CATALOG_STALE_EMPTY, "Catálogo vazio no momento.")
                }

                val game = if (isGeneric) null else state.gamesById[canonicalGameId]
                if (!isGeneric && game == null) {
                    throw EngineFailure(ErrorCodes.UNSUPPORTED_GAME, "Jogo indisponível para medição")
                }

                val (platform, effectivePlatform) = if (game != null) {
                    preferredPlatformFor(game.platformKeys)
                } else {
                    Platform.PC to "pc"
                }
                val isEstimate = game != null && !game.platformKeys.any { it.equals("pc", ignoreCase = true) }
                val language = settings.language()
                val readinessLang = settings.readinessLanguage()
                val gameTitle = game?.name ?: UiStrings.translate("Conexão Geral", readinessLang)

                val effectiveRegionChoice: String? = when (regionChoice) {
                    null, RemoteRegionRule.AUTOMATIC -> null
                    RemoteRegionRule.SUGGESTED -> {
                        if (game == null || game.manualRegion || game.suggestedRegions.none { it in state.regionsById }) {
                            throw EngineFailure(ErrorCodes.INVALID_REGION_CHOICE, "Sugestão indisponível para este jogo")
                        }
                        RemoteRegionRule.SUGGESTED
                    }
                    else -> {
                        if (regionChoice !in state.regionsById) {
                            throw EngineFailure(ErrorCodes.INVALID_REGION_CHOICE, "Região inválida")
                        }
                        regionChoice
                    }
                }

                regionBridge.coordinator.onGameSelected(canonicalGameId)
                val decision = regionBridge.coordinator.decide(
                    payload = state.payload,
                    game = game,
                    gameId = canonicalGameId,
                    testChoiceOverride = effectiveRegionChoice,
                ) ?: throw EngineFailure(ErrorCodes.UNSUPPORTED_GAME, "Jogo indisponível para medição")

                if (decision.ask) {
                    throw EngineFailure(ErrorCodes.INVALID_REGION_CHOICE, "Escolha uma região antes de iniciar a medição")
                }
                if (decision.regionIds.isEmpty()) {
                    throw EngineFailure(ErrorCodes.NO_REGIONAL_CANDIDATES, "Nenhuma região candidata disponível")
                }

                val snapshot = regionBridge.coordinator.planRegional(
                    payload = state.payload,
                    decision = decision,
                    platformLabel = PlatformLabels.toLabel(platform),
                )?.takeIf { it.candidates.isNotEmpty() }
                    ?: throw EngineFailure(ErrorCodes.NO_REGIONAL_CANDIDATES, "Nenhuma região candidata disponível")

                if (rememberChoice && effectiveRegionChoice != null && !decision.isGeneric && decision.source == "test") {
                    regionBridge.coordinator.chooseRegion(decision.gameId, effectiveRegionChoice)
                }

                telemetry.set(
                    SessionTelemetry(canonicalGameId, effectivePlatform, parsedEnv.transportType, "unknown", System.nanoTime())
                )
                val emittedStarted = entry.emitIfRunning {
                    started.set(true)
                    emit(HostJson.message("started", requestId, validSessionId) {
                        put("protocol", PROTOCOL_V2)
                        put("mode", modeStr)
                        put("gameId", canonicalGameId)
                        put("effectivePlatform", effectivePlatform)
                        put("isEstimate", isEstimate)
                    })
                }
                if (!emittedStarted) throw CancellationException("cancelled")

                when (mode) {
                    CheckMode.COMPLETE -> runCompleteV2(
                        entry = entry,
                        sessionId = validSessionId,
                        state = state,
                        canonicalGameId = canonicalGameId,
                        gameTitle = gameTitle,
                        effectivePlatform = effectivePlatform,
                        isEstimate = isEstimate,
                        parsedEnv = parsedEnv,
                        decisionSource = decision.source,
                        snapshot = snapshot,
                        language = language,
                        readinessLang = readinessLang,
                        telemetry = telemetry,
                    )
                    CheckMode.QUICK -> runQuickV2(
                        entry = entry,
                        sessionId = validSessionId,
                        state = state,
                        canonicalGameId = canonicalGameId,
                        gameTitle = gameTitle,
                        effectivePlatform = effectivePlatform,
                        isEstimate = isEstimate,
                        parsedEnv = parsedEnv,
                        snapshot = snapshot,
                        language = language,
                        telemetry = telemetry,
                    )
                }
            } catch (_: CancellationException) {
                handleSessionCancelled(entry, telemetry, started, cancelReason)
            } catch (error: EngineFailure) {
                if (entry.tryFail { sessionCoordinator.clear(entry) }) {
                    emitError(sessionId = validSessionId, code = error.code, message = error.message)
                } else if (entry.isCancelled()) {
                    handleSessionCancelled(entry, telemetry, started, cancelReason)
                }
            } catch (_: Exception) {
                if (entry.tryFail { sessionCoordinator.clear(entry) }) {
                    emitError(sessionId = validSessionId, code = ErrorCodes.ENGINE_FAILURE, message = "O motor não concluiu a medição")
                } else if (entry.isCancelled()) {
                    handleSessionCancelled(entry, telemetry, started, cancelReason)
                }
            } finally {
                sessionCoordinator.clear(entry)
            }
        }

        launchSession(validSessionId, job, cancelReason, entryRef, requestId)
    }

    private suspend fun runCompleteV2(
        entry: ActiveSessionCoordinator.ActiveEntry,
        sessionId: String,
        state: CatalogBridge.CatalogState,
        canonicalGameId: String,
        gameTitle: String,
        effectivePlatform: String,
        isEstimate: Boolean,
        parsedEnv: ParsedEnvironment,
        decisionSource: String,
        snapshot: com.lagcheck.domain.rules.RegionalSelectionSnapshot<GameContext, com.lagcheck.session.ResolvedCandidate>,
        language: String,
        readinessLang: com.lagcheck.domain.presentation.ReadinessLanguage,
        telemetry: AtomicReference<SessionTelemetry>,
    ) {
        if (!entry.emitIfRunning { emitProgressComplete(sessionId = sessionId, phase = "preread", ratio = 0.02f) }) {
            throw CancellationException("cancelled")
        }

        val selection = preReadCoordinator.select(snapshot, manualRegionId = null)
        currentCoroutineContext().ensureActive()
        val resolvedContext = when (selection) {
            is RegionalSelectionDecision.Selected -> selection.result.selected.resolvedContext
            is RegionalSelectionDecision.Inconclusive ->
                throw EngineFailure(ErrorCodes.NO_VIABLE_ROUTE, "Nenhuma rota viável respondeu na pré-leitura")
        }

        val regionId = resolvedContext.regionId
        val regionLabel = catalog.regionLabelForId(regionId, language, state)
        val updatedTelemetry = telemetry.get().copy(regionId = regionId, startedAtNanos = System.nanoTime())
        telemetry.set(updatedTelemetry)
        if (!entry.isRunning()) throw CancellationException("cancelled")
        analytics.send(
            ProductAnalyticsEvent.LagcheckStarted(canonicalGameId, effectivePlatform, parsedEnv.transportType, regionId)
        )

        val progressLock = Any()
        var maxRatio = 0.04f
        if (parsedEnv.checkEnvironment.isWiFi) {
            entry.emitIfRunning {
                emitProgressComplete(
                    sessionId = sessionId,
                    phase = "local",
                    ratio = maxRatio,
                    regionId = regionId,
                    regionLabel = regionLabel,
                )
            }
        }

        val restRtts = mutableListOf<Double>()
        val loadRtts = mutableListOf<Double>()
        var restBaselineP50: Double? = null
        var restBaselineJitter: Double? = null

        val result = orchestrator.run(
            context = resolvedContext,
            env = parsedEnv.checkEnvironment,
            onLocalMeasured = { localReading ->
                val ratioToEmit = synchronized(progressLock) {
                    maxRatio = maxOf(maxRatio, 0.06f)
                    maxRatio
                }
                entry.emitIfRunning {
                    emitProgressComplete(
                        sessionId = sessionId,
                        phase = "local",
                        ratio = ratioToEmit,
                        regionId = regionId,
                        regionLabel = regionLabel,
                        localReading = localReading,
                    )
                }
            },
            onProgress = { progress ->
                when (progress.phase) {
                    CheckPhase.REST -> {
                        val (ratioToEmit, liveJitter) = synchronized(progressLock) {
                            progress.latestPingMs?.let { restRtts.add(it) }
                            val jitter = if (restRtts.size >= 2) averageAdjacentDiff(restRtts) else null
                            val scaled = (0.06f + 0.44f * (progress.ratio / 0.5f)).coerceIn(0.06f, 0.50f)
                            maxRatio = maxOf(maxRatio, scaled)
                            maxRatio to jitter
                        }
                        entry.emitIfRunning {
                            emitProgressComplete(
                                sessionId = sessionId,
                                phase = "rest",
                                ratio = ratioToEmit,
                                latestPingMs = progress.latestPingMs,
                                regionId = regionId,
                                regionLabel = regionLabel,
                                liveJitterMs = liveJitter,
                            )
                        }
                    }
                    CheckPhase.LOAD -> {
                        val (ratioToEmit, liveLoadDelta, baseP50, baseJitter) = synchronized(progressLock) {
                            if (restBaselineP50 == null && restRtts.isNotEmpty()) {
                                restBaselineP50 = medianOf(restRtts)
                                restBaselineJitter = if (restRtts.size >= 2) averageAdjacentDiff(restRtts) else 0.0
                            }
                            progress.latestPingMs?.let { loadRtts.add(it) }
                            val p50 = restBaselineP50
                            val delta = if (p50 != null && loadRtts.isNotEmpty()) medianOf(loadRtts) - p50 else null
                            val scaled = progress.ratio.coerceIn(0.50f, 1.0f)
                            maxRatio = maxOf(maxRatio, scaled)
                            LoadProgressSnapshot(maxRatio, delta, restBaselineP50, restBaselineJitter)
                        }
                        entry.emitIfRunning {
                            emitProgressComplete(
                                sessionId = sessionId,
                                phase = "load",
                                ratio = ratioToEmit,
                                latestPingMs = progress.latestPingMs,
                                regionId = regionId,
                                regionLabel = regionLabel,
                                liveLoadDeltaMs = liveLoadDelta,
                                restBaselineP50 = baseP50,
                                restBaselineJitter = baseJitter,
                            )
                        }
                    }
                }
            },
        )

        val capturedAt = clockMillis()
        currentCoroutineContext().ensureActive()
        val isInconclusive = result.assessment.verdict == GameReadinessVerdict.INCONCLUSIVE || result.abortReason != null
        val verdictWire = result.assessment.verdict.toV2Wire()

        val (resultJson, historyEntry) = buildCompleteResultArtifacts(
            sessionId = sessionId,
            result = result,
            canonicalGameId = canonicalGameId,
            gameTitle = gameTitle,
            effectivePlatform = effectivePlatform,
            isEstimate = isEstimate,
            observedTransport = parsedEnv.transportType,
            regionLabel = regionLabel,
            decisionSource = decisionSource,
            readinessLang = readinessLang,
            capturedAtEpochMs = capturedAt,
        )

        if (!entry.tryBeginCompletion()) {
            throw CancellationException("cancelled")
        }

        if (isInconclusive) {
            val reason = result.abortReason?.name?.lowercase()
                ?: when (result.loadTransfer) {
                    LoadTransferStatus.FAILED_NO_BYTES -> "failed_no_bytes"
                    LoadTransferStatus.INSUFFICIENT_TRANSFER -> "insufficient_transfer"
                    LoadTransferStatus.NOT_RUN -> "rest_aborted"
                    LoadTransferStatus.MEASURED -> "insufficient_udp_responses"
                }
            trackOnce(updatedTelemetry) {
                ProductAnalyticsEvent.LagcheckInconclusive(
                    canonicalGameId, effectivePlatform, parsedEnv.transportType, regionId, reason
                )
            }
        } else {
            lastTestedByGameId[canonicalGameId] = capturedAt
            trackOnce(updatedTelemetry) {
                ProductAnalyticsEvent.LagcheckCompleted(
                    canonicalGameId, effectivePlatform, parsedEnv.transportType, regionId, verdictWire, updatedTelemetry.durationSeconds()
                )
            }
        }

        historyV2.record(historyEntry)
        // Livre só depois de gravar e antes de entregar: o pedido seguinte chega logo após o resultado.
        sessionCoordinator.clear(entry)
        emit(resultJson)
    }

    private suspend fun runQuickV2(
        entry: ActiveSessionCoordinator.ActiveEntry,
        sessionId: String,
        state: CatalogBridge.CatalogState,
        canonicalGameId: String,
        gameTitle: String,
        effectivePlatform: String,
        isEstimate: Boolean,
        parsedEnv: ParsedEnvironment,
        snapshot: com.lagcheck.domain.rules.RegionalSelectionSnapshot<GameContext, com.lagcheck.session.ResolvedCandidate>,
        language: String,
        telemetry: AtomicReference<SessionTelemetry>,
    ) {
        if (!entry.emitIfRunning { emitProgressQuick(sessionId = sessionId, stage = "regional", ratio = 0.02f) }) {
            throw CancellationException("cancelled")
        }
        val quickResult = quickOrchestrator.run(
            env = parsedEnv.checkEnvironment,
            prepareRegional = {
                when (val selection = preReadCoordinator.select(snapshot, manualRegionId = null)) {
                    is RegionalSelectionDecision.Selected -> {
                        currentCoroutineContext().ensureActive()
                        if (!entry.isRunning()) throw CancellationException("cancelled")
                        val ctx = selection.result.selected.resolvedContext
                        val updated = telemetry.get().copy(regionId = ctx.regionId)
                        telemetry.set(updated)
                        analytics.send(
                            ProductAnalyticsEvent.LagcheckStarted(
                                canonicalGameId, effectivePlatform, parsedEnv.transportType, ctx.regionId
                            )
                        )
                        ctx
                    }
                    is RegionalSelectionDecision.Inconclusive ->
                        throw EngineFailure(ErrorCodes.NO_VIABLE_ROUTE, "Nenhuma rota viável respondeu na pré-leitura")
                }
            },
            onProgress = { qp ->
                val regionLabel = qp.regionId?.let { catalog.regionLabelForId(it, language, state) }
                entry.emitIfRunning {
                    emitProgressQuick(
                        sessionId = sessionId,
                        stage = qp.stage.name.lowercase(),
                        ratio = maxOf(0.02f, qp.ratio).coerceIn(0f, 1f),
                        latestPingMs = qp.latestPingMs,
                        regionId = qp.regionId,
                        regionLabel = regionLabel,
                        wifiReading = qp.wifiReading,
                    )
                }
            },
        )

        currentCoroutineContext().ensureActive()
        val measuredRegionId = quickResult.context?.regionId
        val measuredRegionLabel = measuredRegionId?.let { catalog.regionLabelForId(it, language, state) }
        val routeSufficient = quickResult.routeReading != null
        val currentTelemetry = telemetry.get()

        val resultJson = HostJson.message("result", sessionId = sessionId) {
            put("mode", "quick")
            put("status", if (routeSufficient) "completed" else "insufficient_samples")
            put("gameId", canonicalGameId)
            put("gameTitle", gameTitle)
            put("effectivePlatform", effectivePlatform)
            put("isEstimate", isEstimate)
            put("observedTransport", parsedEnv.transportType)
            measuredRegionId?.let { put("regionId", it) }
            measuredRegionLabel?.let { put("regionLabel", it) }
            put("timedOut", quickResult.timedOut)
            put("validRouteResponseCount", quickResult.validRouteResponseCount)
            put("routeReading", buildJsonObject {
                val route = quickResult.routeReading
                if (route != null) {
                    put("p50Ms", route.typical)
                    put("maxMs", route.peak)
                    quickResult.routeJitterMs?.let { put("jitterMs", it) }
                    put("validCount", quickResult.validRouteResponseCount)
                    put("plannedCount", quickResult.plannedRouteCount)
                    put("sufficient", true)
                } else {
                    put("validCount", quickResult.validRouteResponseCount)
                    put("plannedCount", quickResult.plannedRouteCount)
                    put("sufficient", false)
                }
            })
            if (parsedEnv.checkEnvironment.isWiFi) {
                put("wifiReading", buildJsonObject {
                    val wifi = quickResult.wifiReading
                    if (wifi != null) {
                        put("p50Ms", wifi.typical)
                        put("maxMs", wifi.peak)
                        quickResult.wifiJitterMs?.let { put("jitterMs", it) }
                        put("validCount", quickResult.wifiValidCount)
                        put("plannedCount", quickResult.wifiPlannedCount)
                        put("sufficient", true)
                    } else {
                        put("validCount", quickResult.wifiValidCount)
                        put("plannedCount", quickResult.wifiPlannedCount)
                        put("sufficient", false)
                    }
                })
            }
        }

        if (!entry.tryBeginCompletion()) {
            throw CancellationException("cancelled")
        }

        if (routeSufficient) {
            trackOnce(currentTelemetry) {
                ProductAnalyticsEvent.LagcheckCompleted(
                    canonicalGameId,
                    effectivePlatform,
                    parsedEnv.transportType,
                    measuredRegionId ?: "unknown",
                    "quick_reading",
                    currentTelemetry.durationSeconds(),
                )
            }
        } else {
            trackOnce(currentTelemetry) {
                ProductAnalyticsEvent.LagcheckInconclusive(
                    canonicalGameId,
                    effectivePlatform,
                    parsedEnv.transportType,
                    measuredRegionId ?: "unknown",
                    if (quickResult.timedOut) "quick_timeout" else "insufficient_udp_responses",
                )
            }
        }

        sessionCoordinator.clear(entry)
        emit(resultJson)
    }

    private fun buildCompleteResultArtifacts(
        sessionId: String,
        result: CheckResult,
        canonicalGameId: String,
        gameTitle: String,
        effectivePlatform: String,
        isEstimate: Boolean,
        observedTransport: String,
        regionLabel: String,
        decisionSource: String,
        readinessLang: com.lagcheck.domain.presentation.ReadinessLanguage,
        capturedAtEpochMs: Long,
    ): Pair<JsonObject, HistoryEntryV2> {
        val assessment = result.assessment
        val isInconclusive = assessment.verdict == GameReadinessVerdict.INCONCLUSIVE || result.abortReason != null
        val regionIsGameScope = result.context.regionScopeVersion != null
        val restMetrics = result.restMetrics
        val loadImpact = result.loadImpact
        val restValidCount = result.restSamples.count { it.isValidResponse }
        val loadStartIndex = if (result.loadMeasured && !isInconclusive) restValidCount else null
        val latencySeries = if (isInconclusive) emptyList() else result.latencySeries

        val evaluation = ReadinessPresenter.present(
            assessment = assessment,
            language = readinessLang,
            platform = effectivePlatform,
            connectionType = observedTransport,
            destinationName = regionLabel,
            latencySeries = latencySeries,
            regionLabel = regionLabel,
            regionIsGameScope = regionIsGameScope,
            loadStartIndex = loadStartIndex,
            timestamp = capturedAtEpochMs,
        )

        val plannedCount = result.restSamples.count { it.sequence >= 0 }
        val validResponseCount = restMetrics?.validResponseCount ?: restValidCount
        val timeoutCount = restMetrics?.timeoutCount ?: result.restSamples.count { it.outcome == ProbeOutcome.TIMEOUT }
        val invalidResponseCount = restMetrics?.invalidResponseCount ?: result.restSamples.count { it.outcome == ProbeOutcome.INVALID_RESPONSE }

        val inconclusiveReason = if (isInconclusive) {
            result.abortReason?.name ?: when (result.loadTransfer) {
                LoadTransferStatus.FAILED_NO_BYTES -> "FAILED_NO_BYTES"
                LoadTransferStatus.INSUFFICIENT_TRANSFER -> "INSUFFICIENT_TRANSFER"
                LoadTransferStatus.NOT_RUN -> "POOR_SAMPLE_QUALITY"
                LoadTransferStatus.MEASURED -> "INSUFFICIENT_UDP_RESPONSES"
            }
        } else null

        val spikePatternWire = if (!isInconclusive) {
            when (restMetrics?.spikePattern) {
                is SpikePattern.Isolated -> "ISOLATED"
                is SpikePattern.Recurring -> "RECURRING"
                else -> "NONE"
            }
        } else {
            "NONE"
        }

        val proves = ReadinessPresenter.whatItProves(
            language = readinessLang,
            loadMeasured = result.loadMeasured && !isInconclusive,
            isInconclusive = isInconclusive,
        )
        val doesNotProve = ReadinessPresenter.whatItDoesNotProve(
            language = readinessLang,
            isEstimate = isEstimate,
            loadMeasured = result.loadMeasured && !isInconclusive,
        )
        val ruleVersions = buildRuleVersions(result.context.profileId, result.context.regionScopeVersion)

        val verdictWire = assessment.verdict.toV2Wire()
        val scoreValue = if (!isInconclusive) assessment.score else null
        val pingValue = if (!isInconclusive) assessment.pingMs else null
        val jitterValue = if (!isInconclusive) assessment.jitterMs else null
        val lossValue = if (!isInconclusive) assessment.packetLossPercentage else null
        val worstSpikeValue = if (!isInconclusive) assessment.worstSpikeMs else null
        val p95Value = if (!isInconclusive) restMetrics?.p95Milliseconds else null
        val p99Value = if (!isInconclusive) restMetrics?.p99Milliseconds else null
        val loadDeltaValue = if (!isInconclusive && result.loadMeasured && loadImpact != null) loadImpact.increaseMilliseconds else null
        val bufferbloatValue = if (!isInconclusive && result.loadMeasured && loadImpact != null) loadImpact.bufferbloatGrade.value else null
        val historyFindings = evaluation.findings.map { f ->
            HistoryFindingV2(
                kind = f.kind.name,
                severity = f.severity.name,
                label = f.label,
                detail = f.detail,
            )
        }
        val historyRecommendations = evaluation.recommendations.map { r -> "${r.title}: ${r.instruction}" }

        val resultJson = HostJson.message("result", sessionId = sessionId) {
            put("mode", "complete")
            put("status", if (isInconclusive) "inconclusive" else "completed")
            put("verdict", verdictWire)
            scoreValue?.let { put("score", it) }
            put("headline", evaluation.headline)
            put("subtitle", evaluation.subtitle)
            put("primaryWeight", evaluation.primaryWeight)
            put("suitableUses", buildJsonArray { evaluation.suitableUses.forEach { add(JsonPrimitive(it)) } })

            put("gameId", canonicalGameId)
            put("gameTitle", gameTitle)
            put("effectivePlatform", effectivePlatform)
            put("isEstimate", isEstimate)
            put("observedTransport", observedTransport)

            put("regionId", result.context.regionId)
            put("regionLabel", regionLabel)
            put("regionSource", decisionSource)
            put("regionIsGameScope", regionIsGameScope)

            put("plannedCount", plannedCount)
            put("validResponseCount", validResponseCount)
            put("timeoutCount", timeoutCount)
            put("invalidResponseCount", invalidResponseCount)

            if (!isInconclusive) {
                pingValue?.let { put("pingMs", it) }
                jitterValue?.let { put("jitterMs", it) }
                lossValue?.let { put("packetLossPercentage", it) }
                worstSpikeValue?.let { put("worstSpikeMs", it) }
                p95Value?.let { put("p95Ms", it) }
                p99Value?.let { put("p99Ms", it) }
                put("outOfOrderCount", restMetrics?.outOfOrderCount ?: 0)
                put("outOfOrderRatePercentage", restMetrics?.outOfOrderRatePercentage ?: 0.0)
            } else {
                put("outOfOrderCount", 0)
                put("outOfOrderRatePercentage", 0.0)
            }
            put("spikePattern", spikePatternWire)

            put("loadMeasured", result.loadMeasured)
            put("loadTransfer", result.loadTransfer.name)
            if (!isInconclusive && result.loadMeasured && loadImpact != null) {
                put("loadDeltaMs", loadImpact.increaseMilliseconds)
                put("loadTier", loadImpact.tier.name)
                put("bufferbloatGrade", loadImpact.bufferbloatGrade.value)
                loadStartIndex?.let { put("loadStartIndex", it) }
            }

            put("latencySeries", buildJsonArray { latencySeries.forEach { add(JsonPrimitive(it)) } })
            put("findings", buildJsonArray {
                historyFindings.forEach { add(it.toJson()) }
            })
            put("recommendations", buildJsonArray {
                historyRecommendations.forEach { add(JsonPrimitive(it)) }
            })
            if (!isInconclusive) {
                assessment.primaryCause?.let { put("primaryCause", it.name) }
            }
            inconclusiveReason?.let { put("inconclusiveReason", it) }

            put("whatItProves", buildJsonArray { proves.forEach { add(JsonPrimitive(it)) } })
            put("whatItDoesNotProve", buildJsonArray { doesNotProve.forEach { add(JsonPrimitive(it)) } })
            put("ruleVersions", buildJsonObject {
                ruleVersions.forEach { (k, v) -> put(k, v) }
            })
            put("capturedAtEpochMs", capturedAtEpochMs)
        }

        val historyEntry = HistoryEntryV2(
            sessionId = sessionId,
            capturedAtEpochMs = capturedAtEpochMs,
            gameId = canonicalGameId,
            gameTitle = gameTitle,
            effectivePlatform = effectivePlatform,
            isEstimate = isEstimate,
            observedTransport = observedTransport,
            verdict = verdictWire,
            headline = evaluation.headline,
            subtitle = evaluation.subtitle,
            primaryWeight = evaluation.primaryWeight,
            score = scoreValue,
            pingMs = pingValue,
            jitterMs = jitterValue,
            packetLossPercentage = lossValue,
            worstSpikeMs = worstSpikeValue,
            p95Ms = p95Value,
            p99Ms = p99Value,
            validResponseCount = validResponseCount,
            plannedCount = plannedCount,
            regionId = result.context.regionId,
            regionLabel = regionLabel,
            regionSource = decisionSource,
            profileId = result.context.profileId.rawValue,
            loadMeasured = result.loadMeasured,
            loadTransfer = result.loadTransfer.name,
            loadDeltaMs = loadDeltaValue,
            bufferbloatGrade = bufferbloatValue,
            findings = historyFindings,
            recommendations = historyRecommendations,
            ruleVersions = ruleVersions,
        )

        return resultJson to historyEntry
    }

    private fun buildRuleVersions(profile: QualityProfileId, regionScopeVersion: String?): Map<String, String> = buildMap {
        put("quality", QualityEvaluator.ruleVersion(profile))
        put("sampleQuality", SampleQualityEvaluator.RULE_VERSION)
        put("loadImpact", DeepCheckLoadImpactRuleV5.VERSION)
        put("loadTransfer", "load-transfer-v4")
        put("recommendations", EvidenceRecommendationEngine.VERSION)
        put("rootCause", RootCauseEvaluator.VERSION)
        put("spikePattern", SpikePatternEvaluator.VERSION)
        put("readiness", GameReadinessEvaluator.VERSION)
        put("useCases", UseCaseEvaluator.VERSION)
        put("bufferbloat", BufferbloatRuleV1.VERSION)
        put("regionalSelection", RegionalSelectionRule.VERSION)
        regionScopeVersion?.let { put("regionScope", it) }
    }

    private fun launchSession(
        sessionId: String,
        job: Job,
        cancelReason: AtomicReference<String>,
        entryRef: AtomicReference<ActiveSessionCoordinator.ActiveEntry?>,
        requestId: String?,
    ) {
        val entry = sessionCoordinator.tryAcquire(sessionId, SessionKind.CHECK, job, cancelReason, entryRef)
        if (entry == null) {
            job.cancel()
            emitError(requestId, sessionId, ErrorCodes.SESSION_ACTIVE, "Já existe uma medição em andamento")
            return
        }
        // Job lazy cancelado antes de start() não entra no catch; este callback ainda entrega o terminal obrigatório.
        job.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                entry.forceCancelIfRunning()
                sessionCoordinator.clear(entry)
                entry.emitCancelledErrorOnce {
                    emitError(sessionId = sessionId, code = ErrorCodes.CANCELLED, message = "Medição cancelada")
                }
            }
        }
        job.start()
    }

    private fun handleSessionCancelled(
        entry: ActiveSessionCoordinator.ActiveEntry,
        telemetry: AtomicReference<SessionTelemetry>,
        started: AtomicBoolean,
        cancelReason: AtomicReference<String>,
    ) {
        entry.forceCancelIfRunning()
        sessionCoordinator.clear(entry)
        val currentTelemetry = telemetry.get()
        if (started.get()) {
            trackOnce(currentTelemetry) {
                ProductAnalyticsEvent.LagcheckCancelled(
                    currentTelemetry.gameId,
                    currentTelemetry.gamePlatform,
                    currentTelemetry.networkType,
                    currentTelemetry.regionId,
                    cancelReason.get(),
                )
            }
        }
        entry.emitCancelledErrorOnce {
            emitError(sessionId = entry.sessionId, code = ErrorCodes.CANCELLED, message = "Medição cancelada")
        }
    }

    private data class LoadProgressSnapshot(
        val ratio: Float,
        val liveLoadDeltaMs: Double?,
        val restBaselineP50: Double?,
        val restBaselineJitter: Double?,
    )

    private fun emitV1Progress(sessionId: String, progress: CheckProgress, regionId: String? = null) =
        emit(HostJson.message("progress", sessionId = sessionId) {
            put("phase", progress.phase.name.lowercase())
            put("ratio", progress.ratio)
            progress.latestPingMs?.let { put("latestPingMs", it) }
            // Região que a medição usa, conhecida antes do primeiro pacote: a interface a mostra no mapa.
            regionId?.takeIf { it != "unknown" }?.let { put("regionId", it) }
        })

    private fun emitProgressComplete(
        sessionId: String,
        phase: String,
        ratio: Float,
        latestPingMs: Double? = null,
        regionId: String? = null,
        regionLabel: String? = null,
        liveJitterMs: Double? = null,
        liveLoadDeltaMs: Double? = null,
        restBaselineP50: Double? = null,
        restBaselineJitter: Double? = null,
        localReading: CheckReadingResult? = null,
    ) = emit(HostJson.message("progress", sessionId = sessionId) {
        put("mode", "complete")
        put("phase", phase)
        put("ratio", ratio.coerceIn(0f, 1f))
        latestPingMs?.let { put("latestPingMs", it) }
        regionId?.takeIf { it != "unknown" }?.let { put("regionId", it) }
        regionLabel?.let { put("regionLabel", it) }
        liveJitterMs?.let { put("liveJitterMs", it) }
        liveLoadDeltaMs?.let { put("liveLoadDeltaMs", it) }
        if (restBaselineP50 != null && restBaselineJitter != null) {
            put("restBaseline", buildJsonObject {
                put("p50Ms", restBaselineP50)
                put("jitterMs", restBaselineJitter)
            })
        }
        localReading?.let { put("localReading", it.toJson()) }
    })

    private fun emitProgressQuick(
        sessionId: String,
        stage: String,
        ratio: Float,
        latestPingMs: Double? = null,
        regionId: String? = null,
        regionLabel: String? = null,
        wifiReading: CheckReadingResult? = null,
    ) = emit(HostJson.message("progress", sessionId = sessionId) {
        put("mode", "quick")
        put("stage", stage)
        put("ratio", ratio.coerceIn(0f, 1f))
        latestPingMs?.let { put("latestPingMs", it) }
        regionId?.takeIf { it != "unknown" }?.let { put("regionId", it) }
        regionLabel?.let { put("regionLabel", it) }
        wifiReading?.let { put("wifiReading", it.toJson()) }
    })

    private fun CheckReadingResult.toJson(): JsonObject = buildJsonObject {
        put("typical", typical)
        put("minimum", minimum)
        put("peak", peak)
        put("count", count)
    }

    private fun trackOnce(session: SessionTelemetry, event: () -> ProductAnalyticsEvent) {
        if (session.terminalSent.compareAndSet(false, true)) analytics.send(event())
    }

    private fun emitError(requestId: String? = null, sessionId: String? = null, code: String, message: String) =
        emit(HostJson.message("error", requestId, sessionId) {
            put("code", code)
            put("message", message)
        })

    private fun averageAdjacentDiff(values: List<Double>): Double {
        if (values.size <= 1) return 0.0
        var total = 0.0
        for (i in 1 until values.size) total += abs(values[i] - values[i - 1])
        return total / (values.size - 1)
    }

    private fun medianOf(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    private data class SessionTelemetry(
        val gameId: String,
        val gamePlatform: String,
        val networkType: String,
        val regionId: String,
        val startedAtNanos: Long,
        val terminalSent: AtomicBoolean = AtomicBoolean(false),
    ) {
        fun durationSeconds(): Long = ((System.nanoTime() - startedAtNanos) / 1_000_000_000).coerceAtLeast(0)
    }

    private companion object {
        const val PROTOCOL_V1 = "lagcheck-engine-v1"
        const val PROTOCOL_V2 = "lagcheck-engine-v2"
        val VALID_CANCEL_REASONS = setOf("user_cancelled", "network_changed", "power_suspended", "region_changed")
    }
}

/** Apenas adapta tipos estáveis do core para o contrato v1; score e veredito não são recalculados aqui. */
private class DiagnosticEngine(
    private val catalog: CatalogBridge,
    private val orchestrator: CheckOrchestrator,
) {
    suspend fun run(
        gameId: String?,
        onResolved: (ResolvedMeasurementContext) -> Unit,
        onProgress: (CheckProgress) -> Unit,
    ): EngineResult {
        val state = catalog.currentOrAwait()
            ?: throw EngineFailure(ErrorCodes.CATALOG_UNAVAILABLE, "Catálogo indisponível no momento. Verifique sua conexão e tente novamente.")
        val resolved = resolveContext(gameId, state)
        onResolved(resolved)
        return EngineResult(orchestrator.run(resolved, onProgress = onProgress))
    }

    private fun resolveContext(gameId: String?, state: CatalogBridge.CatalogState): ResolvedMeasurementContext {
        val isGeneric = gameId == null || PlatformLabels.isGenericGameId(gameId)
        val context = if (isGeneric) {
            GameContext.genericGaming(market = "BR", platform = Platform.PC)
        } else {
            val id = requireNotNull(gameId)
            val platform = state.gamesById[id]?.let { preferredPlatformFor(it.platformKeys).first } ?: Platform.PC
            GameContext(id, "BR", platform)
        }
        return try {
            (RemoteCatalogResolver.resolve(context, state.payload) as? RemoteCatalogResolution.Available)?.context
                ?: throw EngineFailure(ErrorCodes.UNSUPPORTED_GAME, "Jogo indisponível para medição")
        } catch (_: CatalogResolutionException) {
            throw EngineFailure(ErrorCodes.UNSUPPORTED_GAME, "Jogo indisponível para medição")
        }
    }
}

private data class EngineResult(private val check: CheckResult) {
    val abortReason: String? get() = check.abortReason?.name?.lowercase()
    val regionId: String get() = check.context.regionId
    val verdict: String get() = check.assessment.verdict.rawValue

    fun putInto(target: JsonObjectBuilder) {
        val assessment = check.assessment
        target.put("status", "completed")
        target.put("verdict", assessment.verdict.rawValue)
        assessment.score?.let { target.put("score", it) }
        assessment.pingMs?.let { target.put("pingMs", it) }
        assessment.jitterMs?.let { target.put("jitterMs", it) }
        assessment.packetLossPercentage?.let { target.put("packetLossPercentage", it) }
        assessment.worstSpikeMs?.let { target.put("worstSpikeMs", it) }
        target.put("loadMeasured", check.loadMeasured)
        target.put("regionId", check.context.regionId)
        target.put("profileId", check.context.profileId.rawValue)
        check.abortReason?.let { target.put("abortReason", it.name) }
        target.put("latencySeries", buildJsonArray { check.latencySeries.forEach { add(JsonPrimitive(it)) } })
    }

    fun history(sessionId: String, gameId: String? = null): JsonObject = buildJsonObject {
        put("sessionId", sessionId)
        if (!gameId.isNullOrBlank()) put("gameId", gameId)
        put("verdict", check.assessment.verdict.rawValue)
        check.assessment.score?.let { put("score", it) }
        check.assessment.pingMs?.let { put("pingMs", it) }
        check.assessment.jitterMs?.let { put("jitterMs", it) }
        check.assessment.packetLossPercentage?.let { put("packetLossPercentage", it) }
        put("regionId", check.context.regionId)
        put("profileId", check.context.profileId.rawValue)
        put("loadMeasured", check.loadMeasured)
    }
}

private class EngineFailure(val code: String, override val message: String) : RuntimeException(message)
