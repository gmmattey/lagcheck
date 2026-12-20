package com.lagcheck.network.diagnostics

import com.google.common.truth.Truth.assertThat
import com.lagcheck.catalog.GlobalProbeRegions
import com.lagcheck.catalog.ProbeDestination
import com.lagcheck.catalog.ProbeProtocolKind
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.rules.DiagnosticsHostKind
import com.lagcheck.domain.rules.DiagnosticsProtocol
import com.lagcheck.domain.rules.DiagnosticsReadingStatus
import com.lagcheck.domain.rules.DiagnosticsTarget
import com.lagcheck.network.local.GatewayExchange
import com.lagcheck.network.local.GatewayProber
import com.lagcheck.network.transport.LoopbackUdpServer
import com.lagcheck.network.transport.ProbePlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.UncheckedIOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class DiagnosticsProberTest {

    private val fastCustomConfig = CustomServerProbeConfig(
        handshakeAttempts = 2,
        handshakeTimeoutMillis = 100L,
        probeCount = 20,
        probeIntervalMillis = 10L,
        probeTimeoutMillis = 250L,
        udpClosureMillis = 1_500L
    )

    @Test
    fun `resolveTargetAddresses handles IPv4, IPv6, dual-stack hostname and DNS failure`() = runBlocking {
        val prober = DiagnosticsProber()

        val ipv4 = prober.resolveTargetAddresses(DiagnosticsTarget("127.0.0.1", 27015, DiagnosticsHostKind.IPV4))
        assertThat(ipv4).containsExactly(ResolvedIp("127.0.0.1", DiagnosticsHostKind.IPV4))

        val ipv6 = prober.resolveTargetAddresses(DiagnosticsTarget("::1", 27015, DiagnosticsHostKind.IPV6))
        assertThat(ipv6).hasSize(1)
        assertThat(ipv6.first().kind).isEqualTo(DiagnosticsHostKind.IPV6)

        val dualStackProber = DiagnosticsProber(
            dnsLookup = {
                listOf(
                    InetAddress.getByAddress("example.com", byteArrayOf(93.toByte(), 184.toByte(), 216.toByte(), 34)),
                    InetAddress.getByAddress(
                        "example.com",
                        byteArrayOf(0x26, 0x06, 0x28, 0x00, 0x02, 0x20, 0x00, 0x01, 0, 0, 0, 0, 0, 0, 0, 0x01)
                    )
                )
            }
        )
        val dual = dualStackProber.resolveTargetAddresses(
            DiagnosticsTarget("example.com", 27015, DiagnosticsHostKind.HOSTNAME)
        )
        assertThat(dual.map { it.kind }).containsExactly(
            DiagnosticsHostKind.IPV4,
            DiagnosticsHostKind.IPV6
        ).inOrder()

        val failingProber = DiagnosticsProber(
            dnsLookup = { throw UnknownHostException("missing") }
        )
        assertThat(
            failingProber.resolveTargetAddresses(DiagnosticsTarget("missing.invalid", 27015, DiagnosticsHostKind.HOSTNAME))
        ).isEmpty()
    }

    @Test
    fun `probeCustomServer measures UDP Steam A2S when server answers challenge and info`() = runBlocking {
        val token = 0x11223344L
        val infoResponse = byteArrayOf(-1, -1, -1, -1, 0x49, 0x11, 'L'.code.toByte(), 0, 0, 0, 0, 0, 0, 0)
        LoopbackUdpServer { req, _ ->
            if (req.size == 29) {
                listOf(infoResponse)
            } else {
                val t = token.toInt()
                listOf(
                    byteArrayOf(
                        -1, -1, -1, -1, 0x41,
                        t.toByte(), (t shr 8).toByte(), (t shr 16).toByte(), (t shr 24).toByte()
                    )
                )
            }
        }.use { server ->
            val stages = mutableListOf<Stage>()
            val prober = DiagnosticsProber(customConfig = fastCustomConfig)
            val target = DiagnosticsTarget("127.0.0.1", server.port, DiagnosticsHostKind.IPV4)
            val resolved = listOf(ResolvedIp("127.0.0.1", DiagnosticsHostKind.IPV4))

            val result = prober.probeCustomServer(
                target = target,
                resolvedIps = resolved,
                onStage = { stages += it }
            )

            assertThat(stages).containsExactly(Stage.UDP_STEAM_A2S)
            assertThat(result.stage).isEqualTo(Stage.UDP_STEAM_A2S)
            assertThat(result.reading.protocol).isEqualTo(DiagnosticsProtocol.UDP_STEAM_A2S)
            assertThat(result.reading.status).isEqualTo(DiagnosticsReadingStatus.COMPLETED)
            assertThat(result.reading.plannedCount).isEqualTo(20)
            assertThat(result.reading.validCount).isEqualTo(20)
            assertThat(result.reading.p50Ms).isNotNull()
            assertThat(result.reading.p95Ms).isNotNull()
            assertThat(result.usedIp).isEqualTo(resolved.first())
        }
    }

    @Test
    fun `probeCustomServer falls back explicitly to TCP Connect only when UDP has zero responses`() = runBlocking {
        val acceptedConnections = AtomicInteger(0)
        val tcpServer = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val running = AtomicBoolean(true)
        val acceptThread = thread(isDaemon = true, name = "loopback-tcp") {
            while (running.get()) {
                try {
                    val client = tcpServer.accept()
                    acceptedConnections.incrementAndGet()
                    client.close()
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }

        try {
            // Silent UDP server on a different port? Use the exact TCP server port (no UDP listener bound there).
            val stages = mutableListOf<Stage>()
            val prober = DiagnosticsProber(customConfig = fastCustomConfig)
            val target = DiagnosticsTarget("127.0.0.1", tcpServer.localPort, DiagnosticsHostKind.IPV4)
            val resolved = listOf(ResolvedIp("127.0.0.1", DiagnosticsHostKind.IPV4))

            val result = prober.probeCustomServer(
                target = target,
                resolvedIps = resolved,
                onStage = { stages += it }
            )

            assertThat(stages).containsExactly(Stage.UDP_STEAM_A2S, Stage.TCP_FALLBACK).inOrder()
            assertThat(result.stage).isEqualTo(Stage.TCP_FALLBACK)
            assertThat(result.reading.protocol).isEqualTo(DiagnosticsProtocol.TCP_CONNECT)
            assertThat(result.reading.status).isEqualTo(DiagnosticsReadingStatus.COMPLETED)
            assertThat(result.reading.plannedCount).isEqualTo(20)
            assertThat(result.reading.validCount).isEqualTo(20)
            assertThat(result.reading.p50Ms).isNotNull()
            assertThat(result.reading.p95Ms).isNotNull()
            assertThat(result.usedIp).isEqualTo(resolved.first())
            assertThat(acceptedConnections.get()).isEqualTo(20)
        } finally {
            running.set(false)
            runCatching { tcpServer.close() }
            acceptThread.join(500)
        }
    }

    @Test
    fun `probeCustomServer cancellation closes socket promptly`() = runBlocking {
        val createdSockets = java.util.Collections.synchronizedList(mutableListOf<java.net.Socket>())
        val prober = DiagnosticsProber(
            customConfig = fastCustomConfig.copy(handshakeAttempts = 1, handshakeTimeoutMillis = 50L, probeTimeoutMillis = 5_000L),
            tcpSocketFactory = {
                java.net.Socket().also { createdSockets += it }
            }
        )
        // Porta livre sem ouvinte UDP nem TCP: vai tentar UDP curto e cair em TCP; cancelamos durante a execução.
        val unusedPort = ServerSocket(0).use { it.localPort }
        val target = DiagnosticsTarget("192.0.2.1", unusedPort, DiagnosticsHostKind.IPV4)
        val resolved = listOf(ResolvedIp("192.0.2.1", DiagnosticsHostKind.IPV4))

        val job = async(start = CoroutineStart.DEFAULT) {
            prober.probeCustomServer(target, resolved)
        }
        delay(120L)
        job.cancelAndJoin()
        assertThat(job.isCancelled).isTrue()
        assertThat(createdSockets.all { it.isClosed }).isTrue()
    }

    @Test
    fun `probeLocalNetwork supports Wi-Fi and cellular and rejects Ethernet`() = runBlocking {
        val sequence = listOf(2.0, 4.0, null, 3.0, 5.0).iterator()
        val gatewayProber = GatewayProber(GatewayExchange { _, _ -> if (sequence.hasNext()) sequence.next() else null })
        val prober = DiagnosticsProber(gatewayProber = gatewayProber)

        val ethernet = prober.probeLocalNetwork(RadioTelemetrySnapshot.TransportType.ETHERNET, "192.168.1.1")
        assertThat(ethernet).isInstanceOf(LocalNetworkProbeResult.UnsupportedTransport::class.java)

        val other = prober.probeLocalNetwork(RadioTelemetrySnapshot.TransportType.OTHER, null)
        assertThat(other).isInstanceOf(LocalNetworkProbeResult.UnsupportedTransport::class.java)

        val cellular = prober.probeLocalNetwork(RadioTelemetrySnapshot.TransportType.CELLULAR, "192.168.1.1")
            as LocalNetworkProbeResult.Supported
        assertThat(cellular.isWiFi).isFalse()
        assertThat(cellular.reading.protocol).isEqualTo(DiagnosticsProtocol.UDP_DNS_LOCAL)
        assertThat(cellular.reading.status).isEqualTo(DiagnosticsReadingStatus.UNOBSERVABLE)

        val wifiNoGateway = prober.probeLocalNetwork(RadioTelemetrySnapshot.TransportType.WIFI, null)
            as LocalNetworkProbeResult.Supported
        assertThat(wifiNoGateway.reading.status).isEqualTo(DiagnosticsReadingStatus.UNOBSERVABLE)

        val wifiWithGateway = prober.probeLocalNetwork(RadioTelemetrySnapshot.TransportType.WIFI, "192.168.1.1")
            as LocalNetworkProbeResult.Supported
        assertThat(wifiWithGateway.reading.protocol).isEqualTo(DiagnosticsProtocol.UDP_DNS_LOCAL)
        assertThat(wifiWithGateway.reading.status).isEqualTo(DiagnosticsReadingStatus.COMPLETED)
        assertThat(wifiWithGateway.reading.plannedCount).isEqualTo(5)
        assertThat(wifiWithGateway.reading.validCount).isEqualTo(4)
        assertThat(wifiWithGateway.reading.failureCount).isEqualTo(1)
        assertThat(wifiWithGateway.reading.p50Ms).isEqualTo(3.5)
        assertThat(wifiWithGateway.reading.p95Ms).isNull() // < 10 amostras
        assertThat(wifiWithGateway.reading.packetLossPercentage).isWithin(0.01).of(20.0)
    }

    @Test
    fun `probeLocalNetwork probes Ethernet DNS only when allowEthernet is true and gateway is valid IPv4`() = runBlocking {
        val calls = AtomicInteger(0)
        val sequence = listOf(1.2, 2.4, null, 1.8, 2.0).iterator()
        val gatewayProber = GatewayProber(GatewayExchange { _, _ ->
            calls.incrementAndGet()
            if (sequence.hasNext()) sequence.next() else null
        })
        val prober = DiagnosticsProber(gatewayProber = gatewayProber)

        val defaultEthernet = prober.probeLocalNetwork(RadioTelemetrySnapshot.TransportType.ETHERNET, "192.168.1.1")
        assertThat(defaultEthernet).isInstanceOf(LocalNetworkProbeResult.UnsupportedTransport::class.java)
        assertThat(calls.get()).isEqualTo(0)

        val invalidGateway = prober.probeLocalNetwork(
            transportType = RadioTelemetrySnapshot.TransportType.ETHERNET,
            gatewayAddress = "fe80::1",
            allowEthernet = true
        ) as LocalNetworkProbeResult.Supported
        assertThat(invalidGateway.isWiFi).isFalse()
        assertThat(invalidGateway.gatewayAddress).isNull()
        assertThat(invalidGateway.reading.status).isEqualTo(DiagnosticsReadingStatus.UNOBSERVABLE)
        assertThat(calls.get()).isEqualTo(0)

        val nullGateway = prober.probeLocalNetwork(
            transportType = RadioTelemetrySnapshot.TransportType.ETHERNET,
            gatewayAddress = null,
            allowEthernet = true
        ) as LocalNetworkProbeResult.Supported
        assertThat(nullGateway.reading.status).isEqualTo(DiagnosticsReadingStatus.UNOBSERVABLE)
        assertThat(calls.get()).isEqualTo(0)

        val validEthernet = prober.probeLocalNetwork(
            transportType = RadioTelemetrySnapshot.TransportType.ETHERNET,
            gatewayAddress = " 192.168.1.1 ",
            allowEthernet = true
        ) as LocalNetworkProbeResult.Supported
        assertThat(calls.get()).isEqualTo(5)
        assertThat(validEthernet.isWiFi).isFalse()
        assertThat(validEthernet.gatewayAddress).isEqualTo("192.168.1.1")
        assertThat(validEthernet.reading.protocol).isEqualTo(DiagnosticsProtocol.UDP_DNS_LOCAL)
        assertThat(validEthernet.reading.status).isEqualTo(DiagnosticsReadingStatus.COMPLETED)
        assertThat(validEthernet.reading.plannedCount).isEqualTo(5)
        assertThat(validEthernet.reading.validCount).isEqualTo(4)
        assertThat(validEthernet.reading.p50Ms).isWithin(0.001).of(1.9)
        assertThat(validEthernet.reading.minMs).isWithin(0.001).of(1.2)
        assertThat(validEthernet.reading.maxMs).isWithin(0.001).of(2.4)
        assertThat(validEthernet.reading.jitterMs).isNotNull()
        assertThat(validEthernet.reading.packetLossPercentage).isWithin(0.01).of(20.0)

        val silentProber = DiagnosticsProber(gatewayProber = GatewayProber(GatewayExchange { _, _ -> null }))
        val silentEthernet = silentProber.probeLocalNetwork(
            transportType = RadioTelemetrySnapshot.TransportType.ETHERNET,
            gatewayAddress = "192.168.1.1",
            allowEthernet = true
        ) as LocalNetworkProbeResult.Supported
        assertThat(silentEthernet.isWiFi).isFalse()
        assertThat(silentEthernet.reading.status).isEqualTo(DiagnosticsReadingStatus.NO_RESPONSE)
        assertThat(silentEthernet.reading.p50Ms).isNull()
        assertThat(silentEthernet.reading.packetLossPercentage).isWithin(0.01).of(100.0)
    }

    @Test
    fun `internet presets enforce GlobalProbeRegions and probeInternetRegion evaluates GameLift UDP`() = runBlocking {
        for (regionId in DiagnosticsInternetPresets.FIXED_REGION_IDS) {
            assertThat(GlobalProbeRegions.allowedRegionIds).contains(regionId)
            val dest = DiagnosticsInternetPresets.destinationForRegion(regionId)
            assertThat(dest.host).isEqualTo("gamelift-ping.$regionId.api.aws")
            assertThat(dest.port).isEqualTo(7770)
            assertThat(dest.protocolKind).isEqualTo(ProbeProtocolKind.GAMELIFT_PING)
        }

        val plan = DiagnosticsInternetPresets.INTERNET_PROBE_PLAN
        assertThat(plan.count).isEqualTo(20)
        assertThat(plan.intervalMillis).isEqualTo(450L)
        assertThat(plan.closureMillis).isEqualTo(11_000L)
        assertThat(plan.probeTimeoutMillis).isEqualTo(2_000L)
        assertThat(plan.abortOnPoorQuality).isFalse()
        assertThat(plan.earlyExitWhenAllResolved).isTrue()

        LoopbackUdpServer { req, _ -> listOf(req) }.use { server ->
            val prober = DiagnosticsProber()
            val fastPlan = ProbePlan(
                count = 20,
                intervalMillis = 10L,
                closureMillis = 1_500L,
                probeTimeoutMillis = 250L,
                abortOnPoorQuality = false,
                earlyExitWhenAllResolved = true
            )
            val result = prober.probeInternetRegion(
                regionId = "sa-east-1",
                plan = fastPlan,
                destinationOverride = ProbeDestination("127.0.0.1", server.port, ProbeProtocolKind.GAMELIFT_PING)
            )
            assertThat(result.protocol).isEqualTo(DiagnosticsProtocol.UDP_GAMELIFT)
            assertThat(result.status).isEqualTo(DiagnosticsReadingStatus.COMPLETED)
            assertThat(result.plannedCount).isEqualTo(20)
            assertThat(result.validCount).isEqualTo(20)
            assertThat(result.p95Ms).isNotNull()
        }
    }

    @Test
    fun `probeCustomServer skips an address without route instead of failing`() = runBlocking {
        val prober = DiagnosticsProber(
            customConfig = fastCustomConfig.copy(probeCount = 2),
            udpSocketFactory = {
                object : DatagramSocket() {
                    override fun connect(address: InetAddress, port: Int) {
                        throw UncheckedIOException(NoRouteToHostException("No route to host"))
                    }
                }
            },
            tcpSocketFactory = {
                object : Socket() {
                    override fun connect(endpoint: SocketAddress, timeout: Int) {
                        throw NoRouteToHostException("No route to host")
                    }
                }
            }
        )
        val result = prober.probeCustomServer(
            target = DiagnosticsTarget("example.com", 443, DiagnosticsHostKind.HOSTNAME),
            resolvedIps = listOf(ResolvedIp("::1", DiagnosticsHostKind.IPV6), ResolvedIp("127.0.0.1", DiagnosticsHostKind.IPV4))
        )
        assertThat(result.reading.validCount).isEqualTo(0)
    }
}
