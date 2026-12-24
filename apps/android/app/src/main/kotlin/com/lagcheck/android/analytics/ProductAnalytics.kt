package com.lagcheck.android.analytics

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics

/** Eventos comerciais canônicos. Não carregam dado de rede identificável. */
sealed interface ProductAnalyticsEvent {
    data class ScreenViewed(val screenName: String) : ProductAnalyticsEvent
    data class NavigationTabSelected(val tabName: String) : ProductAnalyticsEvent
    data class GameSelected(val gameId: String) : ProductAnalyticsEvent
    data class GameSearchStarted(val queryLength: Int) : ProductAnalyticsEvent
    data class FavoriteChanged(val gameId: String, val isFavorite: Boolean) : ProductAnalyticsEvent
    data class HistoryFilterChanged(val filterType: String, val filterValue: String) : ProductAnalyticsEvent
    data class HistoryGroupToggled(val gameId: String, val isExpanded: Boolean) : ProductAnalyticsEvent
    data class HistoryCheckOpened(val gameId: String, val gamePlatform: String, val resultClass: String) : ProductAnalyticsEvent
    data class HistoryCleared(val entryCount: Int) : ProductAnalyticsEvent
    data class LanguageChanged(val languageCode: String) : ProductAnalyticsEvent
    data class ReferenceRegionChanged(val regionId: String) : ProductAnalyticsEvent
    data class PreMatchReminderChanged(val action: String, val gameId: String) : ProductAnalyticsEvent
    data class PreMatchReminderTriggered(val gameId: String) : ProductAnalyticsEvent
    data object ReviewPromptRequested : ProductAnalyticsEvent
    data object ReviewPromptLaunched : ProductAnalyticsEvent
    data object WidgetOpened : ProductAnalyticsEvent
    data class WidgetCheckStarted(val gameId: String, val gamePlatform: String) : ProductAnalyticsEvent
    data class MobileDataConsentShown(val gameId: String, val gamePlatform: String) : ProductAnalyticsEvent
    data class MobileDataConsentAction(val gameId: String, val gamePlatform: String, val action: String) : ProductAnalyticsEvent
    data class CheckSetupInconclusive(
        val gameId: String,
        val gamePlatform: String,
        val reason: String,
        val entryOrigin: String? = null
    ) : ProductAnalyticsEvent
    data class LagcheckStarted(
        val gameId: String,
        val gamePlatform: String,
        val networkType: String,
        val regionId: String,
        val mode: String = "complete",
        val regionSelection: String? = null,
        val entryOrigin: String? = null
    ) : ProductAnalyticsEvent
    data class LagcheckCompleted(
        val gameId: String,
        val gamePlatform: String,
        val networkType: String,
        val regionId: String,
        val resultClass: String,
        val durationSeconds: Long
    ) : ProductAnalyticsEvent
    data class LagcheckInconclusive(
        val gameId: String,
        val gamePlatform: String,
        val networkType: String,
        val regionId: String,
        val reason: String
    ) : ProductAnalyticsEvent
    data class LagcheckCancelled(
        val gameId: String,
        val gamePlatform: String,
        val networkType: String,
        val regionId: String,
        val reason: String,
        val cancellationStage: String = "unknown"
    ) : ProductAnalyticsEvent
    data class ResultViewed(val gameId: String, val gamePlatform: String, val resultClass: String) : ProductAnalyticsEvent
    data class DetailsViewed(val gameId: String, val gamePlatform: String, val resultClass: String) : ProductAnalyticsEvent
    data class RecommendationsViewed(val gameId: String, val gamePlatform: String, val recommendationCount: Int) : ProductAnalyticsEvent
    data class ResultShared(
        val gameId: String,
        val gamePlatform: String,
        val shareChannel: String,
        val share: ShareParameters? = null
    ) : ProductAnalyticsEvent
    data class ShareFlow(
        val gameId: String,
        val gamePlatform: String,
        val share: ShareParameters,
        val shareChannel: String?,
        val stage: String,
        val status: String
    ) : ProductAnalyticsEvent
    data class RetestStarted(val gameId: String, val gamePlatform: String) : ProductAnalyticsEvent
    data class DxCheckStarted(
        val targetKind: String,
        val protocol: String,
        val networkType: String
    ) : ProductAnalyticsEvent
    data class DxCheckCompleted(
        val targetKind: String,
        val protocol: String,
        val networkType: String,
        val outcomeStatus: String
    ) : ProductAnalyticsEvent
    data class DxTargetSaved(
        val targetKind: String,
        val protocol: String,
        val networkType: String
    ) : ProductAnalyticsEvent
}

fun interface ProductAnalyticsTracker {
    fun track(event: ProductAnalyticsEvent)
}

object NoopProductAnalyticsTracker : ProductAnalyticsTracker {
    override fun track(event: ProductAnalyticsEvent) = Unit
}

/** Exclusão persistente e local, sem conta, rede ou identificação da pessoa. */
class AnalyticsCollectionPreference(
    private val preferences: SharedPreferences,
    private val buildAllowsCollection: Boolean
) {
    val isCollectionEnabled: Boolean
        get() = effectiveAnalyticsCollectionEnabled(
            buildAllowsCollection,
            preferences.getBoolean(OWNER_EXCLUDED_KEY, false)
        )

    fun setOwnerExcluded(excluded: Boolean) {
        preferences.edit().putBoolean(OWNER_EXCLUDED_KEY, excluded).apply()
    }

    companion object {
        private const val OWNER_EXCLUDED_KEY = "firebase_analytics_owner_excluded"

        fun from(context: Context, buildAllowsCollection: Boolean) = AnalyticsCollectionPreference(
            context.getSharedPreferences("lagcheck_analytics", Context.MODE_PRIVATE),
            buildAllowsCollection
        )
    }
}

internal fun effectiveAnalyticsCollectionEnabled(
    buildAllowsCollection: Boolean,
    ownerExcluded: Boolean
): Boolean = buildAllowsCollection && !ownerExcluded

class CollectionGatedProductAnalyticsTracker(
    private val preference: AnalyticsCollectionPreference,
    private val delegate: ProductAnalyticsTracker
) : ProductAnalyticsTracker {
    override fun track(event: ProductAnalyticsEvent) {
        if (preference.isCollectionEnabled) delegate.track(event)
    }
}

class FirebaseProductAnalyticsTracker(
    private val firebase: FirebaseAnalytics
) : ProductAnalyticsTracker {
    override fun track(event: ProductAnalyticsEvent) {
        val payload = AnalyticsJourney.shared.enrich(event.toFirebasePayload()) ?: return
        firebase.logEvent(payload.name, Bundle().apply {
            payload.parameters.forEach { (key, value) ->
                when (value) {
                    is String -> putString(key, value)
                    is Long -> putLong(key, value)
                }
            }
        })
    }
}

data class FirebaseAnalyticsPayload(val name: String, val parameters: Map<String, Any>)

internal fun ProductAnalyticsEvent.toFirebasePayload(): FirebaseAnalyticsPayload {
    fun context(gameId: String, platform: String, network: String, region: String) = mapOf(
        "game_id" to gameId,
        "game_platform" to platform,
        "network_type" to network,
        "region_id" to region
    )

    fun optional(vararg pairs: Pair<String, String?>): Map<String, Any> =
        pairs.mapNotNull { (key, value) -> value?.let { key to it } }.toMap()
    fun share(value: ShareParameters?) = optional(
        "share_attempt_id" to value?.attemptId,
        "share_origin" to value?.origin,
        "share_channel_group" to value?.channelGroup
    )

    return when (this) {
        is ProductAnalyticsEvent.ScreenViewed -> FirebaseAnalyticsPayload("screen_view", mapOf("screen_name" to screenName))
        is ProductAnalyticsEvent.NavigationTabSelected -> FirebaseAnalyticsPayload("navigation_tab_selected", mapOf("tab_name" to tabName))
        is ProductAnalyticsEvent.GameSelected -> FirebaseAnalyticsPayload("game_selected", mapOf("game_id" to gameId))
        is ProductAnalyticsEvent.GameSearchStarted -> FirebaseAnalyticsPayload("game_search_started", mapOf(
            "query_length" to queryLength.coerceAtLeast(0).toLong()
        ))
        is ProductAnalyticsEvent.FavoriteChanged -> FirebaseAnalyticsPayload("favorite_changed", mapOf(
            "game_id" to gameId,
            "is_favorite" to isFavorite.toString()
        ))
        is ProductAnalyticsEvent.HistoryFilterChanged -> FirebaseAnalyticsPayload("history_filter_changed", mapOf(
            "filter_type" to filterType,
            "filter_value" to filterValue
        ))
        is ProductAnalyticsEvent.HistoryGroupToggled -> FirebaseAnalyticsPayload("history_group_toggled", mapOf(
            "game_id" to gameId,
            "is_expanded" to isExpanded.toString()
        ))
        is ProductAnalyticsEvent.HistoryCheckOpened -> FirebaseAnalyticsPayload("history_check_opened", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform,
            "result_class" to resultClass
        ))
        is ProductAnalyticsEvent.HistoryCleared -> FirebaseAnalyticsPayload("history_cleared", mapOf(
            "entry_count" to entryCount.coerceAtLeast(0).toLong()
        ))
        is ProductAnalyticsEvent.LanguageChanged -> FirebaseAnalyticsPayload("language_changed", mapOf("language_code" to languageCode))
        is ProductAnalyticsEvent.ReferenceRegionChanged -> FirebaseAnalyticsPayload("reference_region_changed", mapOf("region_id" to regionId))
        is ProductAnalyticsEvent.PreMatchReminderChanged -> FirebaseAnalyticsPayload("pre_match_reminder_changed", mapOf(
            "action" to action,
            "game_id" to gameId
        ))
        is ProductAnalyticsEvent.PreMatchReminderTriggered -> FirebaseAnalyticsPayload("pre_match_reminder_triggered", mapOf("game_id" to gameId))
        ProductAnalyticsEvent.ReviewPromptRequested -> FirebaseAnalyticsPayload("review_prompt_requested", emptyMap())
        ProductAnalyticsEvent.ReviewPromptLaunched -> FirebaseAnalyticsPayload("review_prompt_launched", emptyMap())
        ProductAnalyticsEvent.WidgetOpened -> FirebaseAnalyticsPayload("widget_opened", emptyMap())
        is ProductAnalyticsEvent.WidgetCheckStarted -> FirebaseAnalyticsPayload("widget_check_started", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform
        ))
        is ProductAnalyticsEvent.MobileDataConsentShown -> FirebaseAnalyticsPayload("mobile_data_consent_shown", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform
        ))
        is ProductAnalyticsEvent.MobileDataConsentAction -> FirebaseAnalyticsPayload("mobile_data_consent_action", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform,
            "action" to action
        ))
        is ProductAnalyticsEvent.CheckSetupInconclusive -> FirebaseAnalyticsPayload("check_setup_inconclusive", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform,
            "reason" to reason
        ) + optional("entry_origin" to entryOrigin))
        is ProductAnalyticsEvent.LagcheckStarted -> FirebaseAnalyticsPayload("lagcheck_started", context(gameId, gamePlatform, networkType, regionId) + mapOf("test_mode" to mode) +
            optional("region_selection" to regionSelection, "entry_origin" to entryOrigin))
        is ProductAnalyticsEvent.LagcheckCompleted -> FirebaseAnalyticsPayload("lagcheck_completed", context(gameId, gamePlatform, networkType, regionId) + mapOf(
            "result_class" to resultClass,
            "duration_seconds" to durationSeconds.coerceAtLeast(0)
        ))
        is ProductAnalyticsEvent.LagcheckInconclusive -> FirebaseAnalyticsPayload("lagcheck_inconclusive", context(gameId, gamePlatform, networkType, regionId) + mapOf(
            "inconclusive_reason" to reason
        ))
        is ProductAnalyticsEvent.LagcheckCancelled -> FirebaseAnalyticsPayload("lagcheck_cancelled", context(gameId, gamePlatform, networkType, regionId) + mapOf(
            "cancellation_reason" to reason,
            "cancellation_stage" to cancellationStage
        ))
        is ProductAnalyticsEvent.ResultViewed -> FirebaseAnalyticsPayload("result_viewed", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform,
            "result_class" to resultClass
        ))
        is ProductAnalyticsEvent.DetailsViewed -> FirebaseAnalyticsPayload("details_viewed", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform,
            "result_class" to resultClass
        ))
        is ProductAnalyticsEvent.RecommendationsViewed -> FirebaseAnalyticsPayload("recommendations_viewed", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform,
            "recommendation_count" to recommendationCount.toLong().coerceAtLeast(0)
        ))
        is ProductAnalyticsEvent.ResultShared -> FirebaseAnalyticsPayload("result_shared", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform,
            "share_channel" to shareChannel
        ) + share(share))
        is ProductAnalyticsEvent.ShareFlow -> FirebaseAnalyticsPayload("share_flow", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform,
            "share_stage" to stage,
            "share_status" to status
        ) + optional("share_channel" to shareChannel) + share(this.share))
        is ProductAnalyticsEvent.RetestStarted -> FirebaseAnalyticsPayload("retest_started", mapOf(
            "game_id" to gameId,
            "game_platform" to gamePlatform
        ))
        is ProductAnalyticsEvent.DxCheckStarted -> FirebaseAnalyticsPayload("dx_check_started", mapOf(
            "target_kind" to targetKind,
            "protocol" to protocol,
            "network_type" to networkType
        ))
        is ProductAnalyticsEvent.DxCheckCompleted -> FirebaseAnalyticsPayload("dx_check_completed", mapOf(
            "target_kind" to targetKind,
            "protocol" to protocol,
            "network_type" to networkType,
            "outcome_status" to outcomeStatus
        ))
        is ProductAnalyticsEvent.DxTargetSaved -> FirebaseAnalyticsPayload("dx_target_saved", mapOf(
            "target_kind" to targetKind,
            "protocol" to protocol,
            "network_type" to networkType
        ))
    }
}

/** Valores estritamente categóricos permitidos pelos eventos DX (Decisão 178). */
internal object DxAnalyticsSchema {
    val TARGET_KINDS = setOf("my_network", "internet_reference", "custom_ipv4", "custom_ipv6", "custom_hostname")
    val PROTOCOLS = setOf("udp_gamelift", "udp_steam_a2s", "udp_dns_local", "tcp_connect", "none")
    val NETWORK_TYPES = setOf("wifi", "cellular", "other")
    val OUTCOME_STATUSES = setOf("completed", "insufficient_samples", "no_response", "unobservable", "cancelled", "dns_failed")
}

/**
 * Mapeia o contexto de plataforma do pedido para o parâmetro `game_platform` do Firebase Analytics Android.
 * Diferencia plataforma do jogo (`mobile`, `playstation`, `xbox`, `pc`, `nintendo`) do SO do aparelho.
 */
internal fun analyticsGamePlatform(platform: String): String = when (com.lagcheck.session.PlatformLabels.toPlatform(platform)) {
    com.lagcheck.catalog.Platform.MOBILE -> "mobile"
    com.lagcheck.catalog.Platform.PLAYSTATION -> "playstation"
    com.lagcheck.catalog.Platform.XBOX -> "xbox"
    com.lagcheck.catalog.Platform.PC -> "pc"
    com.lagcheck.catalog.Platform.NINTENDO -> "nintendo"
}

object FirebaseAnalyticsRuntime {
    fun configure(context: Context, enabled: Boolean, environment: String): FirebaseAnalytics {
        return FirebaseAnalytics.getInstance(context).also {
            it.setAnalyticsCollectionEnabled(enabled)
            if (enabled) it.setLagCheckUserProperties(context, environment)
        }
    }

    fun setCollectionEnabled(context: Context, enabled: Boolean, environment: String) {
        FirebaseAnalytics.getInstance(context).also {
            it.setAnalyticsCollectionEnabled(enabled)
            if (enabled) it.setLagCheckUserProperties(context, environment)
        }
    }

    /** Entry point para processos Android sem ViewModel, como o receiver do lembrete. */
    fun track(
        context: Context,
        buildAllowsCollection: Boolean,
        environment: String,
        event: ProductAnalyticsEvent
    ) {
        if (!buildAllowsCollection) return
        val preference = AnalyticsCollectionPreference.from(context, buildAllowsCollection)
        val firebase = configure(context, preference.isCollectionEnabled, environment)
        CollectionGatedProductAnalyticsTracker(preference, FirebaseProductAnalyticsTracker(firebase)).track(event)
    }
}

internal fun classifyInstallSource(installerPackage: String?): String = when (installerPackage) {
    "com.android.vending" -> "google_play"
    null -> "direct_apk"
    else -> "direct_apk"
}

private fun FirebaseAnalytics.setLagCheckUserProperties(context: Context, environment: String) {
    // O variant identifica o artefato; a origem vem do PackageManager em cada abertura
    // e separa Play de APK direto mesmo quando ambos usam o variant production.
    setUserProperty("environment", environment)
    detectBuildNumber(context)?.let { setUserProperty("app_build", it) }
    setUserProperty("app_platform", "android")
    setUserProperty("install_source", detectInstallSource(context))
}

private fun detectBuildNumber(context: Context): String? = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
        info.longVersionCode.toString()
    } else {
        @Suppress("DEPRECATION")
        info.versionCode.toString()
    }
} catch (_: Exception) {
    null
}

private fun detectInstallSource(context: Context): String = try {
    val installer = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
        context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getInstallerPackageName(context.packageName)
    }
    classifyInstallSource(installer)
} catch (_: Exception) {
    "unknown"
}
