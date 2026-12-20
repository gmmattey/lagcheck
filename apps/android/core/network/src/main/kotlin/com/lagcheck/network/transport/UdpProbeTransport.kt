package com.lagcheck.network.transport

import com.lagcheck.catalog.ProbeDestination
import com.lagcheck.catalog.ProbeProtocolKind
import com.lagcheck.domain.model.InconclusiveReason
import com.lagcheck.domain.model.ProbeAcceptancePolicy
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.ProbeSample
import com.lagcheck.domain.rules.SampleQualityEvaluator
import com.lagcheck.network.codec.PingBeaconCodec
import com.lagcheck.network.codec.PingBeaconPayload
import com.lagcheck.network.codec.PlayFabQosCodec
import com.lagcheck.network.codec.PlayFabQosPayload
import com.lagcheck.network.codec.SteamQueryA2sCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.UncheckedIOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** Plano de uma fase de medição. Os números de produto vêm de [ProbeAcceptancePolicy] (Decisão 184). */
data class ProbePlan(
    val count: Int = ProbeAcceptancePolicy.PLANNED_PROBE_COUNT,
    val intervalMillis: Long = ProbeAcceptancePolicy.SEND_INTERVAL_MILLIS,
    val closureMillis: Long = ProbeAcceptancePolicy.CLOSURE_MILLIS,
    val probeTimeoutMillis: Long = ProbeAcceptancePolicy.TIMEOUT_MILLIS,
    /** Aborta cedo conexão claramente morta (sample-quality-v1), sem fazer a pessoa esperar a janela inteira. */
    val abortOnPoorQuality: Boolean = true,
    /** Encerra a espera de fechamento assim que todos os probes planejados forem resolvidos (ex.: pré-leitura). */
    val earlyExitWhenAllResolved: Boolean = false
)

sealed class ProbeProgress {
    data class Sent(val sequence: Int, val plannedCount: Int) : ProbeProgress()
    data class Received(val sample: ProbeSample) : ProbeProgress()
}

class ProbeCollection(val samples: List<ProbeSample>, val abortReason: InconclusiveReason?) {
    val aborted: Boolean get() = abortReason != null
}

/**
 * Transporte UDP do Android. Mede somente o destino do catálogo assinado e nunca tenta outro protocolo
 * (sem fallback HTTP/ICMP). Cancelar a coroutine fecha o socket imediatamente.
 */
class UdpProbeTransport(
    private val nanoTime: () -> Long = System::nanoTime,
    private val random: SecureRandom = SecureRandom(),
    private val socketFactory: () -> DatagramSocket = { DatagramSocket() }
) {
    suspend fun collect(
        destination: ProbeDestination,
        plan: ProbePlan = ProbePlan(),
        /**
         * Presente só na fase de carga (Decisão 185): envia enquanto o download está ativo, por várias portas
         * em rotas GameLift. [onProgress] continua refletindo só a primeira porta, no ritmo do repouso.
         */
        load: LoadActivity? = null,
        onProgress: (ProbeProgress) -> Unit = {}
    ): ProbeCollection = withContext(Dispatchers.IO) {
        val ports = if (load != null && destination.protocolKind == ProbeProtocolKind.GAMELIFT_PING) {
            ProbeAcceptancePolicy.LOAD_PORT_COUNT
        } else 1
        val maximumCount = plan.count * ports
        val minimumCount = if (load != null) minOf(ProbeAcceptancePolicy.LOAD_MINIMUM_PROBES, maximumCount) else maximumCount
        val intervalNanos = plan.intervalMillis * 1_000_000L / ports
        val generated = generateProbes(maximumCount, destination.protocolKind)
        val ledger = ProbeLedger(generated.probes, plan.probeTimeoutMillis * 1_000_000L, generated.validator)

        val address = try {
            InetAddress.getByName(destination.host)
        } catch (e: IOException) {
            return@withContext allTransportErrors(plan.count)
        }

        val sockets = mutableListOf<DatagramSocket>()
        try {
            try {
                repeat(ports) {
                    val socket = socketFactory()
                    sockets += socket
                    socket.soTimeout = RECEIVE_POLL_MILLIS
                    socket.connect(address, destination.port)
                }
            } catch (_: IOException) {
                return@withContext allTransportErrors(plan.count)
            } catch (_: UncheckedIOException) {
                return@withContext allTransportErrors(plan.count)
            }

            // Sem o primeiro byte não há rede ocupada para medir.
            if (load != null && !load.awaitStart()) return@withContext ProbeCollection(emptyList(), null)

            val steamToken = AtomicLong(NO_TOKEN)
            val allResolvedSignal = if (plan.earlyExitWhenAllResolved) CompletableDeferred<Unit>() else null
            var sendingDone = false
            fun signalIfResolved() {
                // Na carga o total de envios só é conhecido no fim: antes disso, nada está "todo resolvido".
                if (allResolvedSignal != null && (load == null || sendingDone) && ledger.isAllResolved(onlySent = load != null)) {
                    allResolvedSignal.complete(Unit)
                }
            }
            coroutineScope {
                val receivers = sockets.map { socket ->
                    launch {
                        val buffer = ByteArray(2048)
                        val packet = DatagramPacket(buffer, buffer.size)
                        while (isActive) {
                            try {
                                packet.length = buffer.size
                                socket.receive(packet)
                            } catch (_: SocketTimeoutException) {
                                continue
                            } catch (_: SocketException) {
                                break // socket fechado pelo fluxo principal
                            }
                            val at = nanoTime()
                            val response = packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
                            if (destination.protocolKind == ProbeProtocolKind.STEAM_A2S && SteamQueryA2sCodec.isChallengeResponse(response)) {
                                SteamQueryA2sCodec.decodeChallenge(response)?.let { steamToken.set(it) }
                                continue
                            }
                            ledger.accept(response, at)?.let {
                                if (it.sequence % ports == 0) onProgress(ProbeProgress.Received(it.copy(sequence = it.sequence / ports)))
                                signalIfResolved()
                            }
                        }
                    }
                }

                // Steam A2S exige o challenge antes dos probes de medição.
                if (destination.protocolKind == ProbeProtocolKind.STEAM_A2S) {
                    val initial = SteamQueryA2sCodec.encodeInitialRequest()
                    runCatching { sockets.first().send(DatagramPacket(initial, initial.size)) }
                    repeat(6) {
                        if (steamToken.get() != NO_TOKEN) return@repeat
                        delay(50)
                    }
                }

                // t0 é obtido imediatamente antes do primeiro envio; os payloads já estão prontos.
                val start = nanoTime()
                var lastSentAt = start
                var abortReason: InconclusiveReason? = null
                for ((sequence, basePayload) in generated.probes) {
                    currentCoroutineContext().ensureActive()
                    delayUntil(start + sequence * intervalNanos)
                    if (load != null && sequence >= minimumCount && load.isFinished) break

                    val payload = if (destination.protocolKind == ProbeProtocolKind.STEAM_A2S && steamToken.get() != NO_TOKEN) {
                        SteamQueryA2sCodec.encodeAuthenticatedRequest(steamToken.get())
                    } else basePayload

                    lastSentAt = nanoTime()
                    ledger.register(sequence, payload, lastSentAt)
                    try {
                        sockets[sequence % ports].send(DatagramPacket(payload, payload.size))
                    } catch (_: IOException) {
                        ledger.markTransportError(sequence)
                        signalIfResolved()
                    } catch (_: UncheckedIOException) {
                        ledger.markTransportError(sequence)
                        signalIfResolved()
                    }
                    if (sequence % ports != 0) continue
                    onProgress(ProbeProgress.Sent(sequence / ports, plan.count))

                    // O vigia olha só a primeira porta: mesmo ritmo, e portanto mesmos limites, do repouso.
                    if (plan.abortOnPoorQuality) {
                        val assessment = SampleQualityEvaluator.assess(
                            ledger.snapshot(nanoTime()).filter { it.sequence % ports == 0 }
                        )
                        if (assessment.shouldAbort) { abortReason = assessment.abortReason; break }
                    }
                }

                if (abortReason == null) {
                    sendingDone = true
                    signalIfResolved()
                    val deadline = if (load != null) {
                        lastSentAt + plan.probeTimeoutMillis * 1_000_000L
                    } else start + plan.closureMillis * 1_000_000L
                    if (allResolvedSignal != null) {
                        val remainingMillis = (deadline - nanoTime()) / 1_000_000L
                        if (remainingMillis > 0) withTimeoutOrNull(remainingMillis) { allResolvedSignal.await() }
                    } else {
                        delayUntil(deadline)
                    }
                }
                receivers.forEach { it.cancel() }
                val samples = ledger.finish(onlySent = load != null)
                ProbeCollection(if (ports == 1) samples else samples.map { it.copy(lane = maxOf(0, it.sequence) % ports) }, abortReason)
            }
        } finally {
            sockets.forEach { it.close() } // também no cancelamento: nenhum socket vaza
        }
    }

    private suspend fun delayUntil(deadlineNanos: Long) {
        val remainingMillis = (deadlineNanos - nanoTime()) / 1_000_000L
        if (remainingMillis > 0) delay(remainingMillis)
    }

    private fun allTransportErrors(count: Int) =
        ProbeCollection(List(count) { ProbeSample(it, outcome = ProbeOutcome.TRANSPORT_ERROR) }, null)

    private class Generated(val probes: List<Pair<Int, ByteArray>>, val validator: (ByteArray, ByteArray) -> Boolean)

    private fun generateProbes(count: Int, kind: ProbeProtocolKind): Generated = when (kind) {
        ProbeProtocolKind.GAMELIFT_PING -> {
            val session = UUID.randomUUID()
            Generated(
                List(count) { it to PingBeaconCodec.encode(PingBeaconPayload(session, it.toLong(), random.nextLong())) },
                PingBeaconCodec::isExactEcho
            )
        }
        ProbeProtocolKind.PLAYFAB_QOS -> {
            val session = UUID.randomUUID()
            Generated(
                List(count) { it to PlayFabQosCodec.encode(PlayFabQosPayload(session, it.toLong(), random.nextLong())) },
                PlayFabQosCodec::isValidEcho
            )
        }
        ProbeProtocolKind.STEAM_A2S -> {
            val initial = SteamQueryA2sCodec.encodeInitialRequest()
            Generated(List(count) { it to initial }) { _, response -> SteamQueryA2sCodec.isValidInfoResponse(response) }
        }
    }

    private companion object {
        const val RECEIVE_POLL_MILLIS = 25
        const val NO_TOKEN = -1L
    }
}
