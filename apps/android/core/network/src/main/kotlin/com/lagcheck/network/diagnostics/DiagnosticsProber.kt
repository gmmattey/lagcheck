package com.lagcheck.network.diagnostics

import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.catalog.ProbeDestination
import com.lagcheck.catalog.ProbeProtocolKind
import com.lagcheck.domain.model.ProbeOutcome
import com.lagcheck.domain.model.ProbeSample
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.rules.DiagnosticsHostKind
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReading
import com.lagcheck.domain.rules.DiagnosticsReadingResult
import com.lagcheck.domain.rules.DiagnosticsTarget
import com.lagcheck.network.codec.SteamQueryA2sCodec
import com.lagcheck.network.local.GatewayProber
import com.lagcheck.network.transport.ProbePlan
import com.lagcheck.network.transport.ProbeProgress
import com.lagcheck.network.transport.UdpProbeTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.UncheckedIOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/** Endereço IP resolvido para um alvo de diagnóstico personalizado. */
data class ResolvedIp(
    val address: String,
    val kind: DiagnosticsHostKind
)

/** Etapas de sondagem de servidor personalizado (DX-01). */
enum class Stage {
    UDP_STEAM_A2S,
    TCP_FALLBACK
}

/** Resultado completo da sondagem de servidor personalizado (DX-01). */
data class CustomServerProbeResult(
    val reading: DiagnosticsReadingResult,
    val resolvedIps: List<ResolvedIp>,
    val usedIp: ResolvedIp?,
    val stage: Stage,
    val tcpAbortedAfter5Failures: Boolean = false
)

/** Parâmetros temporais de sondagem para servidor personalizado. */
data class CustomServerProbeConfig(
    val handshakeAttempts: Int = 3,
    val handshakeTimeoutMillis: Long = 450L,
    val probeCount: Int = 20,
    val probeIntervalMillis: Long = 450L,
    val probeTimeoutMillis: Long = 1_500L,
    val udpClosureMillis: Long = 11_000L
)

/** Resultado da leitura local observacional (DX-02). Ethernet só é sondada com opt-in (`allowEthernet = true`). */
sealed interface LocalNetworkProbeResult {
    data class Supported(
        val reading: DiagnosticsReadingResult,
        val gatewayAddress: String?,
        val isWiFi: Boolean
    ) : LocalNetworkProbeResult

    data class UnsupportedTransport(
        val transportType: RadioTelemetrySnapshot.TransportType
    ) : LocalNetworkProbeResult
}

/** Presets e plano oficial para DX-03 (Internet / AWS GameLift). */
object DiagnosticsInternetPresets {
    const val FALLBACK_REGION_ID = "sa-east-1"

    val FIXED_REGION_IDS: List<String> = listOf(
        "sa-east-1",
        "us-east-1",
        "eu-central-1",
        "ap-northeast-1"
    )

    val INTERNET_PROBE_PLAN = ProbePlan(
        count = 20,
        intervalMillis = 450L,
        closureMillis = 11_000L,
        probeTimeoutMillis = 2_000L,
        abortOnPoorQuality = false,
        earlyExitWhenAllResolved = true
    )

    fun destinationForRegion(regionId: String): ProbeDestination {
        require(regionId in GlobalProbeRegions.allowedRegionIds) {
            "Região GameLift não permitida: $regionId"
        }
        return ProbeDestination(
            host = "gamelift-ping.$regionId.api.aws",
            port = 7770,
            protocolKind = ProbeProtocolKind.GAMELIFT_PING
        )
    }
}

/**
 * Executor de medições neutras de rede para Diagnostics Core (Decisão 178):
 * - DX-01: resolução de IPs, handshake/sondagem Steam A2S UDP e fallback explícito para TCP Connect na mesma porta.
 * - DX-02: sonda observacional UDP DNS local (porta 53) em Wi-Fi; `UNOBSERVABLE` em Dados móveis ou sem gateway; nunca Ethernet.
 * - DX-03: presets regionais exclusivamente via `GlobalProbeRegions` (`gamelift-ping.<id>.api.aws:7770`).
 */
class DiagnosticsProber(
    private val udpTransport: UdpProbeTransport = UdpProbeTransport(),
    private val gatewayProber: GatewayProber = GatewayProber(),
    private val customConfig: CustomServerProbeConfig = CustomServerProbeConfig(),
    private val nanoTime: () -> Long = System::nanoTime,
    private val tcpSocketFactory: () -> Socket = { Socket() },
    private val udpSocketFactory: () -> DatagramSocket = { DatagramSocket() },
    private val dnsLookup: suspend (DiagnosticsTarget) -> List<InetAddress> = { target ->
        withContext(Dispatchers.IO) {
            when (target.kind) {
                DiagnosticsHostKind.IPV4,
                DiagnosticsHostKind.IPV6 -> listOf(InetAddress.getByName(target.host))
                DiagnosticsHostKind.HOSTNAME -> InetAddress.getAllByName(target.host).toList()
            }
        }
    }
) {
    /**
     * Resolve o destino validado sem varredura de portas.
     * Literais IPv4/IPv6 usam `InetAddress.getByName`; hostnames usam `InetAddress.getAllByName`
     * preservando endereços IPv4 e IPv6.
     */
    suspend fun resolveTargetAddresses(target: DiagnosticsTarget): List<ResolvedIp> = withContext(Dispatchers.IO) {
        try {
            dnsLookup(target)
                .mapNotNull { address ->
                    val raw = address.hostAddress ?: return@mapNotNull null
                    val kind = if (address is Inet6Address) DiagnosticsHostKind.IPV6 else DiagnosticsHostKind.IPV4
                    ResolvedIp(address = raw, kind = kind)
                }
                .distinctBy { it.address }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    /**
     * Sondagem de servidor personalizado (DX-01):
     * 1. Tenta handshake curto Steam A2S UDP na porta exata; se responder `'A'` ou `'I'`, coleta sondas `UDP_STEAM_A2S`.
     * 2. Somente se não houver nenhuma resposta UDP, muda explicitamente para `Stage.TCP_FALLBACK` e coleta sondas `TCP_CONNECT`.
     */
    suspend fun probeCustomServer(
        target: DiagnosticsTarget,
        resolvedIps: List<ResolvedIp>,
        onStage: (Stage) -> Unit = {},
        onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit = { _, _, _ -> }
    ): CustomServerProbeResult = withContext(Dispatchers.IO) {
        if (resolvedIps.isEmpty()) {
            return@withContext CustomServerProbeResult(
                reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_STEAM_A2S, emptyList()),
                resolvedIps = emptyList(),
                usedIp = null,
                stage = Stage.UDP_STEAM_A2S
            )
        }

        onStage(Stage.UDP_STEAM_A2S)
        val udpResponder = findSteamA2sResponder(resolvedIps, target.port)
        if (udpResponder != null) {
            val plan = ProbePlan(
                count = customConfig.probeCount,
                intervalMillis = customConfig.probeIntervalMillis,
                closureMillis = customConfig.udpClosureMillis,
                probeTimeoutMillis = customConfig.probeTimeoutMillis,
                abortOnPoorQuality = false,
                earlyExitWhenAllResolved = true
            )
            val destination = ProbeDestination(
                host = udpResponder.address,
                port = target.port,
                protocolKind = ProbeProtocolKind.STEAM_A2S
            )
            var latestPing: Double? = null
            var completed = 0
            val collection = udpTransport.collect(destination, plan) { progress ->
                when (progress) {
                    is ProbeProgress.Sent -> {
                        onProgress(completed, plan.count, latestPing)
                    }
                    is ProbeProgress.Received -> {
                        completed += 1
                        latestPing = progress.sample.roundTripMilliseconds
                        onProgress(completed, plan.count, latestPing)
                    }
                }
            }
            val reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_STEAM_A2S, collection.samples)
            return@withContext CustomServerProbeResult(
                reading = reading,
                resolvedIps = resolvedIps,
                usedIp = udpResponder,
                stage = Stage.UDP_STEAM_A2S
            )
        }

        currentCoroutineContext().ensureActive()
        onStage(Stage.TCP_FALLBACK)
        val tcpCollection = collectTcpConnectSamples(
            resolvedIps = resolvedIps,
            port = target.port,
            count = customConfig.probeCount,
            intervalMillis = customConfig.probeIntervalMillis,
            timeoutMillis = customConfig.probeTimeoutMillis,
            onProgress = onProgress
        )
        val reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.TCP_CONNECT, tcpCollection.samples)
        CustomServerProbeResult(
            reading = reading,
            resolvedIps = resolvedIps,
            usedIp = tcpCollection.activeIp,
            stage = Stage.TCP_FALLBACK,
            tcpAbortedAfter5Failures = tcpCollection.abortedAfter5Failures
        )
    }

    /**
     * Helper de rede local (DX-02):
     * Aceita `WIFI` ou `CELLULAR` por padrão (`allowEthernet = false`, preservando o mobile).
     * Em `ETHERNET` com `allowEthernet = true` e gateway IPv4 válido, sonda 5x DNS UDP/53 (`isWiFi = false`, sem
     * inferir Wi-Fi/rádio nem culpar roteador).
     * Em `CELLULAR` ou sem gateway IPv4 devolve `UNOBSERVABLE` (`emptyList()`).
     */
    suspend fun probeLocalNetwork(
        transportType: RadioTelemetrySnapshot.TransportType,
        gatewayAddress: String?,
        sampleCount: Int = 5,
        timeoutPerSampleMillis: Long = 500L,
        allowEthernet: Boolean = false
    ): LocalNetworkProbeResult = withContext(Dispatchers.IO) {
        when (transportType) {
            RadioTelemetrySnapshot.TransportType.WIFI -> probeGatewayDns(
                gatewayAddress = gatewayAddress,
                isWiFi = true,
                sampleCount = sampleCount,
                timeoutPerSampleMillis = timeoutPerSampleMillis,
                allowEthernet = false
            )
            RadioTelemetrySnapshot.TransportType.ETHERNET -> {
                if (!allowEthernet) {
                    LocalNetworkProbeResult.UnsupportedTransport(transportType)
                } else {
                    probeGatewayDns(
                        gatewayAddress = gatewayAddress,
                        isWiFi = false,
                        sampleCount = sampleCount,
                        timeoutPerSampleMillis = timeoutPerSampleMillis,
                        allowEthernet = true
                    )
                }
            }
            RadioTelemetrySnapshot.TransportType.CELLULAR -> {
                LocalNetworkProbeResult.Supported(
                    reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_DNS_LOCAL, emptyList()),
                    gatewayAddress = null,
                    isWiFi = false
                )
            }
            RadioTelemetrySnapshot.TransportType.OTHER -> {
                LocalNetworkProbeResult.UnsupportedTransport(transportType)
            }
        }
    }

    private suspend fun probeGatewayDns(
        gatewayAddress: String?,
        isWiFi: Boolean,
        sampleCount: Int,
        timeoutPerSampleMillis: Long,
        allowEthernet: Boolean
    ): LocalNetworkProbeResult.Supported {
        val validGateway = gatewayAddress?.trim()?.takeIf(::isValidIpv4Literal)
        if (validGateway == null) {
            return LocalNetworkProbeResult.Supported(
                reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_DNS_LOCAL, emptyList()),
                gatewayAddress = null,
                isWiFi = isWiFi
            )
        }

        val capture = gatewayProber.probeWithSamples(
            gatewayAddress = validGateway,
            isWiFi = isWiFi,
            sampleCount = sampleCount,
            timeoutPerSampleMillis = timeoutPerSampleMillis,
            allowEthernet = allowEthernet
        )
        val planned = capture.telemetry.plannedSampleCount.coerceAtLeast(capture.samplesMs.size)
        val samples = buildList(planned) {
            capture.samplesMs.forEachIndexed { index, rtt ->
                add(
                    ProbeSample(
                        sequence = index,
                        roundTripMilliseconds = rtt,
                        outcome = ProbeOutcome.RECEIVED,
                        arrivalIndex = index
                    )
                )
            }
            for (seq in capture.samplesMs.size until planned) {
                add(ProbeSample(sequence = seq, outcome = ProbeOutcome.TIMEOUT))
            }
        }
        return LocalNetworkProbeResult.Supported(
            reading = DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_DNS_LOCAL, samples),
            gatewayAddress = validGateway,
            isWiFi = isWiFi
        )
    }

    /**
     * Sondagem de preset de Internet (DX-03) usando exclusivamente `GlobalProbeRegions` e `UdpProbeTransport`.
     */
    suspend fun probeInternetRegion(
        regionId: String,
        plan: ProbePlan = DiagnosticsInternetPresets.INTERNET_PROBE_PLAN,
        destinationOverride: ProbeDestination? = null,
        onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit = { _, _, _ -> }
    ): DiagnosticsReadingResult {
        val destination = destinationOverride ?: DiagnosticsInternetPresets.destinationForRegion(regionId)
        var completed = 0
        var latestPing: Double? = null
        val collection = udpTransport.collect(destination, plan) { progress ->
            when (progress) {
                is ProbeProgress.Sent -> onProgress(completed, plan.count, latestPing)
                is ProbeProgress.Received -> {
                    completed += 1
                    latestPing = progress.sample.roundTripMilliseconds
                    onProgress(completed, plan.count, latestPing)
                }
            }
        }
        return DiagnosticsReading.evaluate(DiagnosticsProtocol.UDP_GAMELIFT, collection.samples)
    }

    private suspend fun findSteamA2sResponder(resolvedIps: List<ResolvedIp>, port: Int): ResolvedIp? {
        val initialRequest = SteamQueryA2sCodec.encodeInitialRequest()
        val buffer = ByteArray(2048)

        for (ip in resolvedIps) {
            currentCoroutineContext().ensureActive()
            val socket = udpSocketFactory()
            val handle = currentCoroutineContext()[Job]?.invokeOnCompletion {
                runCatching { socket.close() }
            }
            try {
                val inetAddr = InetAddress.getByName(ip.address)
                socket.connect(inetAddr, port)
                for (attempt in 0 until customConfig.handshakeAttempts) {
                    currentCoroutineContext().ensureActive()
                    try {
                        socket.send(DatagramPacket(initialRequest, initialRequest.size))
                    } catch (e: IOException) {
                        currentCoroutineContext().ensureActive()
                        break
                    }
                    val deadline = nanoTime() + customConfig.handshakeTimeoutMillis * 1_000_000L
                    val response = receiveUdpSlice(socket, buffer, deadline)
                    if (response != null && (
                            SteamQueryA2sCodec.isChallengeResponse(response) ||
                                SteamQueryA2sCodec.isValidInfoResponse(response)
                            )
                    ) {
                        return ip
                    }
                    if (attempt < customConfig.handshakeAttempts - 1) {
                        currentCoroutineContext().ensureActive()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
            } catch (_: UncheckedIOException) {
                // `DatagramSocket.connect` embrulha "sem rota" (ex.: IPv6 indisponível): tenta o próximo endereço.
                currentCoroutineContext().ensureActive()
            } catch (_: SecurityException) {
                currentCoroutineContext().ensureActive()
            } finally {
                handle?.dispose()
                runCatching { socket.close() }
            }
        }
        return null
    }

    private suspend fun receiveUdpSlice(
        socket: DatagramSocket,
        buffer: ByteArray,
        deadlineNanos: Long
    ): ByteArray? {
        val packet = DatagramPacket(buffer, buffer.size)
        while (true) {
            currentCoroutineContext().ensureActive()
            val remainingMillis = (deadlineNanos - nanoTime()) / 1_000_000L
            if (remainingMillis <= 0L) return null
            socket.soTimeout = minOf(remainingMillis, UDP_RECEIVE_SLICE_MILLIS).toInt().coerceAtLeast(1)
            try {
                packet.length = buffer.size
                socket.receive(packet)
                return packet.data.copyOfRange(packet.offset, packet.offset + packet.length)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                return null
            }
        }
    }

    private val TCP_GIVE_UP_AFTER = 5

    private data class TcpConnectCollection(
        val samples: List<ProbeSample>,
        val activeIp: ResolvedIp,
        val abortedAfter5Failures: Boolean
    )

    private suspend fun collectTcpConnectSamples(
        resolvedIps: List<ResolvedIp>,
        port: Int,
        count: Int,
        intervalMillis: Long,
        timeoutMillis: Long,
        onProgress: (completed: Int, planned: Int, latestPingMs: Double?) -> Unit
    ): TcpConnectCollection {
        val samples = ArrayList<ProbeSample>(count)
        var arrivalIndex = 0
        var activeIp = resolvedIps.first()
        var abortedAfter5Failures = false
        val loopStart = nanoTime()

        for (index in 0 until count) {
            currentCoroutineContext().ensureActive()
            if (index > 0) {
                val targetTime = loopStart + index * intervalMillis * 1_000_000L
                val remainingMs = (targetTime - nanoTime()) / 1_000_000L
                if (remainingMs > 0L) delay(remainingMs)
            }

            val sample: ProbeSample
            if (index == 0 && resolvedIps.size > 1) {
                var chosenSample: ProbeSample? = null
                for (candidate in resolvedIps) {
                    val attemptSample = probeSingleTcpConnect(
                        address = candidate.address,
                        port = port,
                        sequence = index,
                        timeoutMillis = timeoutMillis,
                        arrivalIndexProvider = { arrivalIndex }
                    )
                    if (attemptSample.outcome == ProbeOutcome.RECEIVED) {
                        arrivalIndex += 1
                        activeIp = candidate
                        chosenSample = attemptSample
                        break
                    } else if (chosenSample == null) {
                        chosenSample = attemptSample
                    }
                }
                sample = chosenSample ?: ProbeSample(sequence = index, outcome = ProbeOutcome.TRANSPORT_ERROR)
            } else {
                val attemptSample = probeSingleTcpConnect(
                    address = activeIp.address,
                    port = port,
                    sequence = index,
                    timeoutMillis = timeoutMillis,
                    arrivalIndexProvider = { arrivalIndex }
                )
                if (attemptSample.outcome == ProbeOutcome.RECEIVED) {
                    arrivalIndex += 1
                }
                sample = attemptSample
            }

            samples += sample
            onProgress(index + 1, count, sample.roundTripMilliseconds)
            // Nada respondeu nas primeiras tentativas: não insiste até o fim.
            if (index + 1 >= TCP_GIVE_UP_AFTER && arrivalIndex == 0) {
                abortedAfter5Failures = true
                break
            }
        }

        return TcpConnectCollection(
            samples = samples,
            activeIp = activeIp,
            abortedAfter5Failures = abortedAfter5Failures
        )
    }

    private suspend fun probeSingleTcpConnect(
        address: String,
        port: Int,
        sequence: Int,
        timeoutMillis: Long,
        arrivalIndexProvider: () -> Int
    ): ProbeSample {
        val socket = tcpSocketFactory()
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            runCatching { socket.close() }
        }
        return try {
            val inetAddr = InetAddress.getByName(address)
            val start = nanoTime()
            socket.connect(InetSocketAddress(inetAddr, port), timeoutMillis.toInt().coerceAtLeast(1))
            val rttMs = (nanoTime() - start) / 1_000_000.0
            ProbeSample(
                sequence = sequence,
                roundTripMilliseconds = rttMs,
                outcome = ProbeOutcome.RECEIVED,
                arrivalIndex = arrivalIndexProvider()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: SocketTimeoutException) {
            currentCoroutineContext().ensureActive()
            ProbeSample(sequence = sequence, outcome = ProbeOutcome.TIMEOUT)
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            ProbeSample(sequence = sequence, outcome = ProbeOutcome.TRANSPORT_ERROR)
        } catch (_: SecurityException) {
            currentCoroutineContext().ensureActive()
            ProbeSample(sequence = sequence, outcome = ProbeOutcome.TRANSPORT_ERROR)
        } finally {
            handle?.dispose()
            runCatching { socket.close() }
        }
    }

    private fun isValidIpv4Literal(value: String): Boolean {
        val parts = value.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() &&
                part.length <= 3 &&
                part.all { it in '0'..'9' } &&
                !(part.length > 1 && part[0] == '0') &&
                (part.toIntOrNull() in 0..255)
        }
    }

    private companion object {
        const val UDP_RECEIVE_SLICE_MILLIS = 25L
    }
}
