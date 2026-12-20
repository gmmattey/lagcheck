package com.lagcheck.enginehost

import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal enum class SessionKind {
    CHECK,
    DIAGNOSTICS
}

internal enum class SessionTerminalState {
    RUNNING,
    COMPLETING,
    CANCELLED,
    FAILED
}

internal enum class CancelAttempt {
    CANCELLED,
    ALREADY_COMPLETING,
    NOT_FOUND
}

/**
 * Garante no máximo uma única sessão de medição ativa por vez no processo
 * (Check Completo/Rápido e Raio-X são mutuamente exclusivos) e torna o término
 * (concluir, cancelar ou falhar) uma decisão atômica única.
 */
internal class ActiveSessionCoordinator {
    private val active = AtomicReference<ActiveEntry?>(null)

    fun isBusy(): Boolean = active.get() != null

    fun tryAcquire(
        sessionId: String,
        kind: SessionKind,
        job: Job,
        cancelReason: AtomicReference<String>,
        entryRef: AtomicReference<ActiveEntry?>,
    ): ActiveEntry? {
        val entry = ActiveEntry(sessionId, kind, job, cancelReason)
        entryRef.set(entry)
        return if (active.compareAndSet(null, entry)) {
            entry
        } else {
            entryRef.compareAndSet(entry, null)
            null
        }
    }

    fun tryBeginCancel(
        sessionId: String,
        kind: SessionKind,
        reason: String,
        onCancelledAccepted: () -> Unit,
    ): CancelAttempt {
        val current = active.get()
        if (current == null || current.sessionId != sessionId || current.kind != kind) {
            return CancelAttempt.NOT_FOUND
        }
        val attempt = current.claimCancel(reason) {
            active.compareAndSet(current, null)
            onCancelledAccepted()
        }
        if (attempt == CancelAttempt.CANCELLED) {
            current.job.cancel()
        }
        return attempt
    }

    fun clear(entry: ActiveEntry) {
        active.compareAndSet(entry, null)
    }

    fun cancelAll(): Job? {
        val current = active.getAndSet(null) ?: return null
        current.forceCancelIfRunning()
        current.job.cancel()
        return current.job
    }

    internal class ActiveEntry(
        val sessionId: String,
        val kind: SessionKind,
        val job: Job,
        val cancelReason: AtomicReference<String>,
    ) {
        private val lock = Any()
        private var state = SessionTerminalState.RUNNING
        private val cancelledErrorEmitted = AtomicBoolean(false)

        fun isRunning(): Boolean = synchronized(lock) { state == SessionTerminalState.RUNNING }

        fun isCancelled(): Boolean = synchronized(lock) { state == SessionTerminalState.CANCELLED }

        fun emitIfRunning(block: () -> Unit): Boolean = synchronized(lock) {
            if (state != SessionTerminalState.RUNNING) return false
            block()
            true
        }

        fun claimCancel(reason: String, onClaimed: () -> Unit): CancelAttempt = synchronized(lock) {
            when (state) {
                SessionTerminalState.RUNNING -> {
                    state = SessionTerminalState.CANCELLED
                    cancelReason.set(reason)
                    onClaimed()
                    CancelAttempt.CANCELLED
                }
                SessionTerminalState.COMPLETING -> CancelAttempt.ALREADY_COMPLETING
                SessionTerminalState.CANCELLED, SessionTerminalState.FAILED -> CancelAttempt.NOT_FOUND
            }
        }

        fun forceCancelIfRunning(): Boolean = synchronized(lock) {
            if (state != SessionTerminalState.RUNNING) return false
            state = SessionTerminalState.CANCELLED
            true
        }

        fun tryBeginCompletion(): Boolean = synchronized(lock) {
            if (state != SessionTerminalState.RUNNING) return false
            state = SessionTerminalState.COMPLETING
            true
        }

        fun tryFail(onClaimed: () -> Unit): Boolean = synchronized(lock) {
            if (state != SessionTerminalState.RUNNING && state != SessionTerminalState.COMPLETING) return false
            state = SessionTerminalState.FAILED
            onClaimed()
            true
        }

        fun emitCancelledErrorOnce(emit: () -> Unit) {
            if (cancelledErrorEmitted.compareAndSet(false, true)) {
                emit()
            }
        }
    }
}
