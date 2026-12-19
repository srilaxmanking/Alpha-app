package com.example

import android.content.Context
import com.example.ai.GeminiCloudRepository
import com.example.data.local.AetherDatabase
import com.example.data.preferences.UserPreferencesRepository
import com.example.engine.LocalAssistantEngine

class AetherContainer private constructor(context: Context) {
    val appContext: Context = context.applicationContext
    val database: AetherDatabase = AetherDatabase.getInstance(appContext)
    val preferencesRepository: UserPreferencesRepository = UserPreferencesRepository(appContext)
    val localEngine: LocalAssistantEngine = LocalAssistantEngine(
        context = appContext,
        reminderDao = database.reminderDao(),
        voiceCommandDao = database.voiceCommandDao()
    )
    val geminiCloudRepository: GeminiCloudRepository = GeminiCloudRepository(appContext)

    companion object {
        @Volatile
        private var INSTANCE: AetherContainer? = null

        fun get(context: Context): AetherContainer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AetherContainer(context).also { INSTANCE = it }
            }
        }
    }
}
