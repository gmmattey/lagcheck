package com.lagcheck.android.data

import android.content.Context
import android.content.SharedPreferences
import com.lagcheck.domain.model.FavoriteGames
import com.lagcheck.session.CheckMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Repositório de preferências do usuário (Idioma, jogo ativo, plataforma, conexão).
 */
class PreferencesRepository internal constructor(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(
        context.getSharedPreferences("lagcheck_prefs", Context.MODE_PRIVATE)
    )

    private val _language = MutableStateFlow(
        prefs.getString("pref_language", "Português (Brasil)") ?: "Português (Brasil)"
    )
    val language: StateFlow<String> = _language.asStateFlow()

    private val _onboardingCompleted = MutableStateFlow(
        prefs.getBoolean("onboarding_gaming_v1", false)
    )
    val onboardingCompleted: StateFlow<Boolean> = _onboardingCompleted.asStateFlow()

    fun completeGamingOnboarding() {
        if (_onboardingCompleted.value) return
        _onboardingCompleted.value = true
        // Marcador de produto, intencionalmente sem vínculo com versão/build.
        prefs.edit().putBoolean("onboarding_gaming_v1", true).apply()
    }

    private val _selectedGameId = MutableStateFlow(
        prefs.getString("pref_game_id", "fortnite") ?: "fortnite"
    )
    val selectedGameId: StateFlow<String> = _selectedGameId.asStateFlow()

    private val _selectedPlatform = MutableStateFlow(
        prefs.getString("pref_platform", "PlayStation") ?: "PlayStation"
    )
    val selectedPlatform: StateFlow<String> = _selectedPlatform.asStateFlow()

    private val _selectedConnectionType = MutableStateFlow(
        prefs.getString("pref_conn_type", "Wi-Fi") ?: "Wi-Fi"
    )
    val selectedConnectionType: StateFlow<String> = _selectedConnectionType.asStateFlow()

    private val _favorites = MutableStateFlow(FavoriteGames.parse(prefs.getString("pref_favorites", null)))
    val favorites: StateFlow<FavoriteGames> = _favorites.asStateFlow()

    fun toggleFavorite(gameId: String): Boolean {
        val next = _favorites.value.toggle(gameId)
        if (next === _favorites.value) return false
        _favorites.value = next
        prefs.edit().putString("pref_favorites", next.serialize()).apply()
        return true
    }

    fun getGamerNick(): String = prefs.getString("pref_gamer_nick", "").orEmpty()

    fun setGamerNick(nick: String) {
        prefs.edit().putString("pref_gamer_nick", nick.trim().take(16)).apply()
    }

    fun setLanguage(lang: String) {
        _language.value = lang
        prefs.edit().putString("pref_language", lang).apply()
    }

    fun setSelectedGame(gameId: String) {
        _selectedGameId.value = gameId
        prefs.edit().putString("pref_game_id", gameId).apply()
    }

    /** Migra a identidade antiga `igdb-<slug>` sem descartar Acesso Rápido. */
    fun migrateGameIds(aliases: Map<String, String>) {
        if (aliases.isEmpty()) return
        val selected = aliases[_selectedGameId.value] ?: _selectedGameId.value
        val migratedFavoriteIds = _favorites.value.ids.map { aliases[it] ?: it }.distinct().take(FavoriteGames.MAX)
        val migratedFavorites = FavoriteGames.parse(migratedFavoriteIds.joinToString(","))
        if (selected != _selectedGameId.value) {
            _selectedGameId.value = selected
            prefs.edit().putString("pref_game_id", selected).apply()
        }
        if (migratedFavorites.serialize() != _favorites.value.serialize()) {
            _favorites.value = migratedFavorites
            prefs.edit().putString("pref_favorites", migratedFavorites.serialize()).apply()
        }
    }

    fun setSelectedPlatform(platform: String) {
        _selectedPlatform.value = platform
        prefs.edit().putString("pref_platform", platform).apply()
    }

    private val _manualRegionId = MutableStateFlow(
        prefs.getString("pref_manual_region_id", null)
    )
    val manualRegionId: StateFlow<String?> = _manualRegionId.asStateFlow()

    fun setManualRegionId(regionId: String?) {
        _manualRegionId.value = regionId
        prefs.edit().putString("pref_manual_region_id", regionId).apply()
    }

    /** Região escolhida no seletor, por jogo (Decisão 177). */
    fun rememberedRegion(gameId: String): String? = prefs.getString("pref_region_$gameId", null)

    fun setRememberedRegion(gameId: String, choiceId: String) {
        prefs.edit().putString("pref_region_$gameId", choiceId).apply()
    }

    private val _checkMode = MutableStateFlow(
        runCatching {
            CheckMode.valueOf(prefs.getString("pref_check_mode", CheckMode.COMPLETE.name) ?: CheckMode.COMPLETE.name)
        }.getOrDefault(CheckMode.COMPLETE)
    )
    val checkMode: StateFlow<CheckMode> = _checkMode.asStateFlow()

    fun setCheckMode(mode: CheckMode) {
        _checkMode.value = mode
        prefs.edit().putString("pref_check_mode", mode.name).apply()
    }
}
