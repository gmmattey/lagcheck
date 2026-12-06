package com.lagcheck.android.data

import android.content.SharedPreferences
import com.google.common.truth.Truth.assertThat
import com.lagcheck.session.CheckMode
import org.junit.Test

class PreferencesRepositoryCheckModeTest {

    @Test
    fun defaultCheckModeIsCompleteAndPersistsUpdates() {
        val prefs = InMemorySharedPreferences()
        val repo1 = PreferencesRepository(prefs)
        assertThat(repo1.checkMode.value).isEqualTo(CheckMode.COMPLETE)

        repo1.setCheckMode(CheckMode.QUICK)
        assertThat(repo1.checkMode.value).isEqualTo(CheckMode.QUICK)

        val repo2 = PreferencesRepository(prefs)
        assertThat(repo2.checkMode.value).isEqualTo(CheckMode.QUICK)

        repo2.setCheckMode(CheckMode.COMPLETE)
        val repo3 = PreferencesRepository(prefs)
        assertThat(repo3.checkMode.value).isEqualTo(CheckMode.COMPLETE)
    }

    @Test
    fun invalidStoredModeFallsBackToComplete() {
        val prefs = InMemorySharedPreferences(mutableMapOf("pref_check_mode" to "UNKNOWN_VALUE"))
        val repo = PreferencesRepository(prefs)
        assertThat(repo.checkMode.value).isEqualTo(CheckMode.COMPLETE)
    }

    @Test
    fun welcomeIsOfferedOnceToNewAndReturningPlayersWithoutChangingTheirMode() {
        for (returning in listOf(false, true)) {
            val prefs = InMemorySharedPreferences()
            val before = PreferencesRepository(prefs)
            if (returning) before.setCheckMode(CheckMode.QUICK)
            val repo = PreferencesRepository(prefs)
            assertThat(repo.onboardingCompleted.value).isFalse()
            repo.completeGamingOnboarding()
            repo.completeGamingOnboarding()
            val reopened = PreferencesRepository(prefs)
            assertThat(reopened.onboardingCompleted.value).isTrue()
            assertThat(reopened.checkMode.value).isEqualTo(before.checkMode.value)
        }
    }

    private class InMemorySharedPreferences(
        private val data: MutableMap<String, Any?> = mutableMapOf()
    ) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? MutableSet<String>) ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = Editor(data)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private class Editor(private val target: MutableMap<String, Any?>) : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values
            }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) target.clear()
                pending.forEach { (k, v) ->
                    if (v == null) target.remove(k) else target[k] = v
                }
                pending.clear()
                clearAll = false
            }
        }
    }
}
