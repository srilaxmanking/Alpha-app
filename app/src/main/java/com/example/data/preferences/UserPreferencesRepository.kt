package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aetherDataStore: DataStore<Preferences> by preferencesDataStore(name = "aether_prefs")

data class AetherPreferences(
    val cloudBoostEnabled: Boolean = false,
    val useWallpaperDynamicColor: Boolean = false,
    val voiceFeedbackEnabled: Boolean = true,
    val floatingOrbEnabled: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val personalName: String = "Personal",
    val localHandledCount: Int = 0,
    val cloudHandledCount: Int = 0
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val CLOUD_BOOST = booleanPreferencesKey("cloud_boost_enabled")
        val DYNAMIC_COLOR = booleanPreferencesKey("wallpaper_dynamic_color")
        val VOICE_FEEDBACK = booleanPreferencesKey("voice_feedback_enabled")
        val FLOATING_ORB = booleanPreferencesKey("floating_orb_enabled")
        val WAKE_WORD = booleanPreferencesKey("wake_word_alpha_enabled")
        val PERSONAL_NAME = stringPreferencesKey("personal_name")
        val LOCAL_COUNT = intPreferencesKey("local_handled_count")
        val CLOUD_COUNT = intPreferencesKey("cloud_handled_count")
    }

    val preferencesFlow: Flow<AetherPreferences> = context.aetherDataStore.data.map { prefs ->
        AetherPreferences(
            cloudBoostEnabled = prefs[Keys.CLOUD_BOOST] ?: false,
            useWallpaperDynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            voiceFeedbackEnabled = prefs[Keys.VOICE_FEEDBACK] ?: true,
            floatingOrbEnabled = prefs[Keys.FLOATING_ORB] ?: false,
            wakeWordEnabled = prefs[Keys.WAKE_WORD] ?: false,
            personalName = prefs[Keys.PERSONAL_NAME] ?: "Personal",
            localHandledCount = prefs[Keys.LOCAL_COUNT] ?: 0,
            cloudHandledCount = prefs[Keys.CLOUD_COUNT] ?: 0
        )
    }

    suspend fun setCloudBoostEnabled(enabled: Boolean) {
        context.aetherDataStore.edit { it[Keys.CLOUD_BOOST] = enabled }
    }

    suspend fun setUseWallpaperDynamicColor(enabled: Boolean) {
        context.aetherDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setVoiceFeedbackEnabled(enabled: Boolean) {
        context.aetherDataStore.edit { it[Keys.VOICE_FEEDBACK] = enabled }
    }

    suspend fun setFloatingOrbEnabled(enabled: Boolean) {
        context.aetherDataStore.edit { it[Keys.FLOATING_ORB] = enabled }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.aetherDataStore.edit { it[Keys.WAKE_WORD] = enabled }
    }

    suspend fun setPersonalName(name: String) {
        val cleaned = name.trim().ifBlank { "Personal" }
        context.aetherDataStore.edit { it[Keys.PERSONAL_NAME] = cleaned }
    }

    suspend fun incrementLocalHandled() {
        context.aetherDataStore.edit { prefs ->
            prefs[Keys.LOCAL_COUNT] = (prefs[Keys.LOCAL_COUNT] ?: 0) + 1
        }
    }

    suspend fun incrementCloudHandled() {
        context.aetherDataStore.edit { prefs ->
            prefs[Keys.CLOUD_COUNT] = (prefs[Keys.CLOUD_COUNT] ?: 0) + 1
        }
    }
}
