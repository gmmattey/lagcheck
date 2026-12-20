package com.lagcheck.network.transport

import kotlinx.coroutines.CompletableDeferred

/** Diz à sondagem quando o download está de fato ocupando a rede (Decisão 185). */
class LoadActivity {
    private val started = CompletableDeferred<Boolean>()

    @Volatile
    var isFinished: Boolean = false
        private set

    /** Primeiro byte recebido. */
    fun markStarted() { started.complete(true) }

    /** Download encerrado, com ou sem bytes. */
    fun markFinished() {
        isFinished = true
        started.complete(false)
    }

    /** Falso quando o download acabou sem receber nada. */
    suspend fun awaitStart(): Boolean = started.await()
}
