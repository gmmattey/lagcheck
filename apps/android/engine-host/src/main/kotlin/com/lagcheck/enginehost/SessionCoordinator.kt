package com.lagcheck.enginehost

import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicReference

internal enum class SessionKind {
    CHECK,
    DIAGNOSTICS
}

/**
 * Garante no máximo uma única sessão de medição ativa por vez no processo
 * (Check Completo/Rápido e Raio-X são mutuamente exclusivos).
 */
internal class ActiveSessionCoordinator {
    private val active = AtomicReference<ActiveEntry?>(null)

    fun isBusy(): Boolean = active.get() != null

    fun tryAcquire(
        sessionId: String,
        kind: SessionKind,
        job: Job,
        cancelReason: AtomicReference<String>,
    ): Boolean {
        val entry = ActiveEntry(sessionId, kind, job, cancelReason)
        return active.compareAndSet(null, entry)
    }

    fun cancel(sessionId: String, kind: SessionKind, reason: String): Boolean {
        val current = active.get()
        if (current == null || current.sessionId != sessionId || current.kind != kind) {
            return false
        }
        current.cancelReason.set(reason)
        current.job.cancel()
        return true
    }

    fun clear(sessionId: String) {
        val current = active.get()
        if (current?.sessionId == sessionId) {
            active.compareAndSet(current, null)
        }
    }

    fun cancelAll() {
        active.getAndSet(null)?.job?.cancel()
    }

    private data class ActiveEntry(
        val sessionId: String,
        val kind: SessionKind,
        val job: Job,
        val cancelReason: AtomicReference<String>,
    )
}
