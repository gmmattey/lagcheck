package com.lagcheck.enginehost

import kotlinx.coroutines.Job
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals

class SessionCoordinatorTest {
    private fun ActiveSessionCoordinator.acquire(id: String) =
        requireNotNull(tryAcquire(id, SessionKind.CHECK, Job(), AtomicReference(""), AtomicReference(null)))

    @Test
    fun `cancel right after completion is not reported as unknown session`() {
        val coordinator = ActiveSessionCoordinator()
        val entry = coordinator.acquire("s1")
        entry.tryBeginCompletion()
        coordinator.clear(entry)

        assertEquals(CancelAttempt.ALREADY_COMPLETING, coordinator.tryBeginCancel("s1", SessionKind.CHECK, "user_cancelled") {})
        assertEquals(CancelAttempt.NOT_FOUND, coordinator.tryBeginCancel("other", SessionKind.CHECK, "user_cancelled") {})
    }

    @Test
    fun `cancel after a failed session is still unknown`() {
        val coordinator = ActiveSessionCoordinator()
        val entry = coordinator.acquire("s1")
        entry.tryFail { coordinator.clear(entry) }

        assertEquals(CancelAttempt.NOT_FOUND, coordinator.tryBeginCancel("s1", SessionKind.CHECK, "user_cancelled") {})
    }
}
