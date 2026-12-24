package com.lagcheck.android.analytics

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareFlowTest {
    private var now = 0L
    private var ids = 0
    private val journey = AnalyticsJourney(nowMillis = { now }, newId = { "id${ids++}" })

    private fun send(event: ProductAnalyticsEvent) = journey.enrich(event.toFirebasePayload())?.parameters

    private fun start(selection: String? = null) = send(
        ProductAnalyticsEvent.LagcheckStarted("g", "android", "wifi", "r", "complete", selection, "home")
    )!!

    private fun completed() = ProductAnalyticsEvent.LagcheckCompleted("g", "android", "wifi", "r", "ready", 10L)
    private fun cancelled() = ProductAnalyticsEvent.LagcheckCancelled("g", "android", "wifi", "r", "region_changed", "load")
    private fun retest() = ProductAnalyticsEvent.RetestStarted("g", "android")

    @Test
    fun retestGetsNewAttemptAndEachHasOneOutcome() {
        val first = start("manual")
        val attempt = journey.currentCheck()
        val ended = send(cancelled())!!
        assertEquals("manual", ended["region_selection"])
        assertEquals("interrupted", ended["outcome"])
        assertNull(send(completed()))

        journey.resume(attempt)
        val again = send(retest())!!
        val second = start()
        assertEquals(first["attempt_id"], again["attempt_id"])
        assertNotEquals(first["attempt_id"], second["attempt_id"])
        assertNotNull(send(completed()))
        assertNull(send(cancelled()))
    }

    @Test
    fun setupInconclusiveDoesNotInheritPreviousAttempt() {
        start()
        val failed = send(ProductAnalyticsEvent.CheckSetupInconclusive("g", "android", "regional_selection_inconclusive", "retest"))!!
        assertNull(failed["attempt_id"])
        val viewed = send(ProductAnalyticsEvent.ResultViewed("g", "android", "inconclusive"))!!
        assertNull(viewed["attempt_id"])
        assertNull(viewed["test_mode"])
    }

    @Test
    fun resultKeepsItsAttemptAfterAnotherGameAndIdle() {
        val started = start()
        send(completed())
        val attempt = journey.currentCheck()
        send(ProductAnalyticsEvent.GameSelected("other"))
        now = 31 * 60 * 1000L

        journey.resume(attempt)
        val share = ShareAttempt(ShareOrigin.CARD_PREVIEW).events(ShareSignal.Opened, "g", "android").single()
        val shared = send(share)!!
        assertEquals(started["attempt_id"], shared["attempt_id"])
        assertNotEquals(started["journey_id"], shared["journey_id"])
        assertNull(send(cancelled()))
    }

    @Test
    fun resultSharedKeepsTriggerAndChannelAndOnlyFirstOutcomeCounts() {
        val share = ShareAttempt(ShareOrigin.RESULT_NETWORK, "whatsapp", id = "abc")
        val opened = share.events(ShareSignal.Opened, "g", "android").map { it.toFirebasePayload() }
        assertEquals(listOf("share_flow"), opened.map { it.name })
        assertEquals("not_observed", opened[0].parameters["share_status"])

        val delivered = share.events(ShareSignal.Delivered, "g", "android").single().toFirebasePayload()
        assertEquals("result_shared", delivered.name)
        assertEquals("whatsapp", delivered.parameters["share_channel"])
        assertEquals("message", delivered.parameters["share_channel_group"])
        assertEquals("abc", delivered.parameters["share_attempt_id"])

        assertEquals(1, share.events(ShareSignal.Finished(ShareStatus.CANCELLED), "g", "android").size)
        assertTrue(share.events(ShareSignal.Finished(ShareStatus.FAILED), "g", "android").isEmpty())
        assertTrue(ShareAttempt(ShareOrigin.DUEL_VERSUS).events(ShareSignal.Delivered, "g", "android").isEmpty())
    }

    @Test
    fun regionSelection() {
        fun classify(source: String, test: String? = null, settings: String? = null, remembered: String? = null) =
            regionSelectionOf(source, test, settings, remembered, listOf("br", "us"), listOf("br"))
        assertEquals("manual", classify("test", test = "us"))
        assertEquals("auto", classify("test", test = "suggested"))
        assertEquals("manual", classify("settings", settings = "br"))
        assertEquals("manual", classify("remembered", settings = "automatic", remembered = "us"))
        assertEquals("auto", classify("confirmed"))
        assertEquals("auto", classify("ask"))
        assertEquals("fallback", classify("remembered", settings = "eu", remembered = "us"))
        assertEquals("fallback", classify("nearby", remembered = "eu"))
    }

    @Test
    fun deniedConsentSendsNothing() {
        val sent = mutableListOf<ProductAnalyticsEvent>()
        val stored = Proxy.newProxyInstance(
            javaClass.classLoader, arrayOf(SharedPreferences::class.java)
        ) { _, _, _ -> false } as SharedPreferences
        val gated = CollectionGatedProductAnalyticsTracker(
            AnalyticsCollectionPreference(stored, buildAllowsCollection = false),
            ProductAnalyticsTracker { sent += it }
        )
        ShareAttempt(ShareOrigin.RESULT_PDF, "pdf").events(ShareSignal.Delivered, "g", "android").forEach(gated::track)
        assertTrue(sent.isEmpty())
    }
}
