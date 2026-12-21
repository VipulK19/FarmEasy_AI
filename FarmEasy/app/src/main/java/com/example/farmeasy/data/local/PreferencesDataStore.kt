package com.example.farmeasy.data.local

import android.content.Context
import android.content.SharedPreferences
import com.example.farmeasy.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class PreferencesDataStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("farmeasy_prefs", Context.MODE_PRIVATE)

    init { prefs.edit().remove("groq_api_key").apply() }

    private val _prefsFlow = MutableStateFlow(readPreferences())
    val preferencesFlow: Flow<UserPreferences> = _prefsFlow

    private fun readPreferences(): UserPreferences {
        return UserPreferences(
            isDarkMode = prefs.getBoolean("dark_mode", false),
            selectedLanguage = prefs.getString("app_language", "English") ?: "English",
            chatLanguage = prefs.getString("chat_language", null) ?: prefs.getString("language", null) ?: "English",
            voiceLanguage = prefs.getString("voice_language", null) ?: prefs.getString("language", null) ?: "English",
            isVoiceEnabled = prefs.getBoolean("voice_enabled", true),
            isDemoModeActive = prefs.getBoolean("demo_mode", true),
            supabaseUrl = prefs.getString("supabase_url", "") ?: "",
            supabaseAnonKey = prefs.getString("supabase_anon_key", "") ?: "",
            groqApiKey = ""
        )
    }

    private fun updateAndEmit(updater: (UserPreferences) -> UserPreferences) {
        val current = _prefsFlow.value
        val updated = updater(current)
        prefs.edit().apply {
            putBoolean("dark_mode", updated.isDarkMode)
            putString("app_language", updated.selectedLanguage)
            putString("chat_language", updated.chatLanguage)
            putString("voice_language", updated.voiceLanguage)
            remove("language")
            putBoolean("voice_enabled", updated.isVoiceEnabled)
            putBoolean("demo_mode", updated.isDemoModeActive)
            putString("supabase_url", updated.supabaseUrl)
            putString("supabase_anon_key", updated.supabaseAnonKey)
            remove("groq_api_key")
            apply()
        }
        _prefsFlow.value = updated
    }

    fun setDarkMode(isDark: Boolean) = updateAndEmit { it.copy(isDarkMode = isDark) }
    fun setLanguage(language: String) = updateAndEmit { it.copy(selectedLanguage = language) }
    fun setChatLanguage(language: String) = updateAndEmit { it.copy(chatLanguage = language) }
    fun setVoiceLanguage(language: String) = updateAndEmit { it.copy(voiceLanguage = language) }
    fun setVoiceEnabled(enabled: Boolean) = updateAndEmit { it.copy(isVoiceEnabled = enabled) }
    fun setDemoMode(isDemo: Boolean) = updateAndEmit { it.copy(isDemoModeActive = isDemo) }
    fun setSupabaseConfig(url: String, anonKey: String) = updateAndEmit {
        it.copy(supabaseUrl = url, supabaseAnonKey = anonKey)
    }
    fun setGroqApiKey(key: String) = updateAndEmit { it.copy(groqApiKey = key) }
}
