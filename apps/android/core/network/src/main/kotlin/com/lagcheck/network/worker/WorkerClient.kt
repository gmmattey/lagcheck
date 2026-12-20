package com.lagcheck.network.worker

import com.lagcheck.domain.model.ProbeAcceptancePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

sealed class LoadOutcome {
    data class Completed(val bytesTransferred: Long) : LoadOutcome()
    data object Unavailable : LoadOutcome()
}

/**
 * Carga de download contínua do Deep Check (`GET /v1/load`, load-transfer-v4).
 * Encerra por volume ou por tempo, o que ocorrer primeiro.
 */
class HttpLoadTransport(
    private val url: String = WorkerEndpoints().loadUrl,
    private val maximumBytes: Long = 10L * 1024 * 1024,
    private val maximumDurationMillis: Long = ProbeAcceptancePolicy.LOAD_WINDOW_MILLIS,
    private val wifiMaximumBytes: Long = ProbeAcceptancePolicy.LOAD_WIFI_MAX_BYTES,
    private val cellularMaximumBytes: Long = ProbeAcceptancePolicy.LOAD_CELLULAR_MAX_BYTES
) {
    suspend fun transfer(): LoadOutcome = transfer(unmetered = true)

    /** [onFraction] vai de 0 a 1 pelo que estiver mais adiantado, prazo ou teto de dados: é a barra da fase. */
    suspend fun transfer(
        unmetered: Boolean,
        onFirstByte: () -> Unit = {},
        onFraction: (Float) -> Unit = {}
    ): LoadOutcome = withContext(Dispatchers.IO) {
        val concurrency = if (unmetered) 2 else 1
        val totalMaxBytes = if (unmetered) wifiMaximumBytes else cellularMaximumBytes
        val maxRequests = ((totalMaxBytes + maximumBytes - 1) / maximumBytes).toInt()

        val totalBytes = AtomicLong(0L)
        val requestCount = AtomicInteger(0)
        val activeConnections = ConcurrentHashMap.newKeySet<HttpURLConnection>()

        try {
            coroutineScope {
                val workers = List(concurrency) {
                    launch {
                        while (isActive) {
                            if (requestCount.getAndIncrement() >= maxRequests) break
                            if (totalBytes.get() >= totalMaxBytes) break

                            val conn = try {
                                (URL(url).openConnection() as HttpURLConnection).apply {
                                    requestMethod = "GET"
                                    useCaches = false
                                    setRequestProperty("Cache-Control", "no-store")
                                    connectTimeout = 5_000
                                    readTimeout = 5_000
                                }
                            } catch (_: Exception) {
                                break
                            }

                            activeConnections.add(conn)
                            val received = try {
                                downloadSingle(conn, totalBytes, maximumBytes, totalMaxBytes, onFirstByte) { isActive }
                            } finally {
                                activeConnections.remove(conn)
                                runCatching { conn.disconnect() }
                            }
                            // Pedido sem nenhum byte: não insiste contra um servidor que está recusando.
                            if (received == 0L) break
                        }
                    }
                }

                // `read` bloqueia a thread: só fechar a conexão para o download. O `finally` roda no prazo
                // e também quando a sessão é cancelada (botão, segundo plano, troca de rede).
                val deadlineGuard = launch {
                    try {
                        delay(maximumDurationMillis)
                    } finally {
                        workers.forEach { it.cancel() }
                        activeConnections.forEach { runCatching { it.disconnect() } }
                    }
                }

                val startedAt = System.nanoTime()
                val meter = launch {
                    while (isActive) {
                        val byTime = (System.nanoTime() - startedAt) / 1_000_000f / maximumDurationMillis
                        val byBytes = totalBytes.get().toFloat() / totalMaxBytes
                        onFraction(maxOf(byTime, byBytes).coerceIn(0f, 1f))
                        delay(100)
                    }
                }

                workers.joinAll()
                deadlineGuard.cancel()
                meter.cancel()
                if (totalBytes.get() > 0L) onFraction(1f)
            }
        } catch (e: CancellationException) {
            activeConnections.forEach { runCatching { it.disconnect() } }
            throw e
        } catch (_: Exception) {
        } finally {
            activeConnections.forEach { runCatching { it.disconnect() } }
        }

        val transferred = totalBytes.get()
        if (transferred > 0L) LoadOutcome.Completed(transferred) else LoadOutcome.Unavailable
    }

    private fun downloadSingle(
        connection: HttpURLConnection,
        totalBytes: AtomicLong,
        singleMaxBytes: Long,
        totalMaxBytes: Long,
        onFirstByte: () -> Unit,
        stillWanted: () -> Boolean
    ): Long {
        var currentTaskBytes = 0L
        try {
            if (connection.responseCode !in 200..299) return 0L
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (stillWanted()) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    currentTaskBytes += n
                    if (totalBytes.getAndAdd(n.toLong()) == 0L && n > 0) onFirstByte()
                    if (currentTaskBytes >= singleMaxBytes || totalBytes.get() >= totalMaxBytes) break
                }
            }
        } catch (_: IOException) {
        }
        return currentTaskBytes
    }
}
