package com.lagcheck.android.analytics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProductAnalyticsEventTest {
    @Test
    fun `maps the canonical events without network identifiers`() {
        val events = listOf(
            ProductAnalyticsEvent.ScreenViewed("home"),
            ProductAnalyticsEvent.NavigationTabSelected("games"),
            ProductAnalyticsEvent.GameSelected("fortnite"),
            ProductAnalyticsEvent.GameSearchStarted(8),
            ProductAnalyticsEvent.FavoriteChanged("fortnite", true),
            ProductAnalyticsEvent.HistoryFilterChanged("period_days", "14"),
            ProductAnalyticsEvent.HistoryGroupToggled("fortnite", true),
            ProductAnalyticsEvent.HistoryCheckOpened("fortnite", "mobile", "ready"),
            ProductAnalyticsEvent.HistoryCleared(4),
            ProductAnalyticsEvent.LanguageChanged("pt_br"),
            ProductAnalyticsEvent.ReferenceRegionChanged("automatic"),
            ProductAnalyticsEvent.PreMatchReminderChanged("enabled", "fortnite"),
            ProductAnalyticsEvent.PreMatchReminderTriggered("fortnite"),
            ProductAnalyticsEvent.ReviewPromptRequested,
            ProductAnalyticsEvent.ReviewPromptLaunched,
            ProductAnalyticsEvent.WidgetOpened,
            ProductAnalyticsEvent.WidgetCheckStarted("fortnite", "mobile"),
            ProductAnalyticsEvent.MobileDataConsentShown("fortnite", "mobile"),
            ProductAnalyticsEvent.MobileDataConsentAction("fortnite", "mobile", "accepted"),
            ProductAnalyticsEvent.CheckSetupInconclusive("fortnite", "mobile", "catalog_unavailable"),
            ProductAnalyticsEvent.LagcheckStarted("fortnite", "mobile", "wifi", "sa-east-1"),
            ProductAnalyticsEvent.LagcheckCompleted("fortnite", "mobile", "wifi", "sa-east-1", "great", 12),
            ProductAnalyticsEvent.LagcheckInconclusive("fortnite", "mobile", "wifi", "sa-east-1", "insufficient_samples"),
            ProductAnalyticsEvent.LagcheckCancelled("fortnite", "mobile", "wifi", "sa-east-1", "background", "rest"),
            ProductAnalyticsEvent.ResultViewed("fortnite", "mobile", "ready"),
            ProductAnalyticsEvent.DetailsViewed("fortnite", "mobile", "ready"),
            ProductAnalyticsEvent.RecommendationsViewed("fortnite", "mobile", 2),
            ProductAnalyticsEvent.ResultShared("fortnite", "mobile", "discord"),
            ProductAnalyticsEvent.RetestStarted("fortnite", "mobile"),
            ProductAnalyticsEvent.DxCheckStarted("custom_ipv4", "udp_steam_a2s", "wifi"),
            ProductAnalyticsEvent.DxCheckCompleted("custom_hostname", "tcp_connect", "cellular", "completed"),
            ProductAnalyticsEvent.DxTargetSaved("custom_ipv6", "none", "other")
        ).map { it.toFirebasePayload() }

        assertThat(events.map { it.name }).containsExactly(
            "screen_view",
            "navigation_tab_selected",
            "game_selected",
            "game_search_started",
            "favorite_changed",
            "history_filter_changed",
            "history_group_toggled",
            "history_check_opened",
            "history_cleared",
            "language_changed",
            "reference_region_changed",
            "pre_match_reminder_changed",
            "pre_match_reminder_triggered",
            "review_prompt_requested",
            "review_prompt_launched",
            "widget_opened",
            "widget_check_started",
            "mobile_data_consent_shown",
            "mobile_data_consent_action",
            "check_setup_inconclusive",
            "lagcheck_started",
            "lagcheck_completed",
            "lagcheck_inconclusive",
            "lagcheck_cancelled",
            "result_viewed",
            "details_viewed",
            "recommendations_viewed",
            "result_shared",
            "retest_started",
            "dx_check_started",
            "dx_check_completed",
            "dx_target_saved"
        ).inOrder()
        assertThat(events.flatMap { it.parameters.keys })
            .containsNoneOf("ip", "host", "hostname", "port", "gateway", "ssid", "bssid", "mac", "server_address", "raw_samples")
        assertThat(events[3].parameters["query_length"]).isEqualTo(8L)
        assertThat(events[4].parameters["is_favorite"]).isEqualTo("true")
        assertThat(events[8].parameters["entry_count"]).isEqualTo(4L)
        assertThat(events[21].parameters["duration_seconds"]).isEqualTo(12L)
        assertThat(events[23].parameters["cancellation_stage"]).isEqualTo("rest")
        assertThat(events[26].parameters["recommendation_count"]).isEqualTo(2L)
        assertThat(events[27].parameters["share_channel"]).isEqualTo("discord")
        assertThat(events[29].parameters).containsExactly(
            "target_kind", "custom_ipv4",
            "protocol", "udp_steam_a2s",
            "network_type", "wifi"
        )
        assertThat(events[30].parameters).containsExactly(
            "target_kind", "custom_hostname",
            "protocol", "tcp_connect",
            "network_type", "cellular",
            "outcome_status", "completed"
        )
        assertThat(events[31].parameters).containsExactly(
            "target_kind", "custom_ipv6",
            "protocol", "none",
            "network_type", "other"
        )
    }

    @Test
    fun `dx analytics schema stays strictly categorical`() {
        assertThat(DxAnalyticsSchema.TARGET_KINDS).containsExactly(
            "my_network", "internet_reference", "custom_ipv4", "custom_ipv6", "custom_hostname"
        )
        assertThat(DxAnalyticsSchema.PROTOCOLS).containsExactly(
            "udp_gamelift", "udp_steam_a2s", "udp_dns_local", "tcp_connect", "none"
        )
        assertThat(DxAnalyticsSchema.NETWORK_TYPES).containsExactly("wifi", "cellular", "other")
        assertThat(DxAnalyticsSchema.OUTCOME_STATUSES).containsExactly(
            "completed", "insufficient_samples", "no_response", "unobservable", "cancelled", "dns_failed"
        )
    }

    @Test
    fun `noop tracker never forwards an event`() {
        NoopProductAnalyticsTracker.track(ProductAnalyticsEvent.GameSelected("fortnite"))
    }

    @Test
    fun `debug and owner excluded installs do not collect`() {
        assertThat(effectiveAnalyticsCollectionEnabled(buildAllowsCollection = false, ownerExcluded = false)).isFalse()
        assertThat(effectiveAnalyticsCollectionEnabled(buildAllowsCollection = true, ownerExcluded = true)).isFalse()
        assertThat(effectiveAnalyticsCollectionEnabled(buildAllowsCollection = true, ownerExcluded = false)).isTrue()
    }

    @Test
    fun `maps mobile platform to mobile and never leaks iphone`() {
        assertThat(analyticsGamePlatform("Mobile")).isEqualTo("mobile")
        assertThat(analyticsGamePlatform("android")).isEqualTo("mobile")
        assertThat(analyticsGamePlatform("PlayStation")).isEqualTo("playstation")
        assertThat(analyticsGamePlatform("Xbox")).isEqualTo("xbox")
        assertThat(analyticsGamePlatform("PC")).isEqualTo("pc")
        assertThat(analyticsGamePlatform("Switch")).isEqualTo("nintendo")
    }

    @Test
    fun `classifies Play installer separately from direct APK`() {
        assertThat(classifyInstallSource("com.android.vending")).isEqualTo("google_play")
        assertThat(classifyInstallSource(null)).isEqualTo("direct_apk")
        assertThat(classifyInstallSource("com.example.installer")).isEqualTo("direct_apk")
    }
}
