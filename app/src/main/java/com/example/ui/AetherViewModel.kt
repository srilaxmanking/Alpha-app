package com.example.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AetherContainer
import com.example.ai.CloudStreamEvent
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.VoiceCommandEntity
import com.example.data.preferences.AetherPreferences
import com.example.device.PhoneActionsBridge
import com.example.engine.LocalAssistantResult
import com.example.overlay.FloatingAssistService
import com.example.reminder.PhoneAlarmBridge
import com.example.reminder.ReminderScheduler
import com.example.voice.AetherVoiceHelper
import com.example.voice.WakeListenService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

private const val TAG = "AetherViewModel"

sealed interface AiInteractionState {
    data object Idle : AiInteractionState
    data class Listening(val partialText: String, val voiceLevel: Float) : AiInteractionState
    data object ThinkingLocal : AiInteractionState
    data object ThinkingCloud : AiInteractionState
    data class StreamingCloud(val text: String) : AiInteractionState
    data class Error(val message: String, val retryPrompt: String? = null) : AiInteractionState
}

data class AetherUiState(
    val messages: List<ChatMessageEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val voiceCommands: List<VoiceCommandEntity> = emptyList(),
    val preferences: AetherPreferences = AetherPreferences(),
    val aiState: AiInteractionState = AiInteractionState.Idle,
    val isOnline: Boolean = true,
    val pendingOnlinePrompt: String? = null,
    val needsExactAlarmPrompt: Boolean = false,
    val needsContactsPrompt: Boolean = false,
    val needsCallPhonePrompt: Boolean = false
)

private data class PermissionPromptFlags(
    val exactAlarm: Boolean = false,
    val contacts: Boolean = false,
    val callPhone: Boolean = false
)

class AetherViewModel(application: Application) : AndroidViewModel(application) {

    private val container = AetherContainer.get(application)
    private val voiceHelper = AetherVoiceHelper(application).apply { initTts() }

    private val _aiState = MutableStateFlow<AiInteractionState>(AiInteractionState.Idle)
    private val _isOnline = MutableStateFlow(container.geminiCloudRepository.isNetworkAvailable())
    private val _pendingOnlinePrompt = MutableStateFlow<String?>(null)
    private val _permissionPrompts = MutableStateFlow(PermissionPromptFlags())

    val uiState: StateFlow<AetherUiState> = combine(
        combine(
            container.database.chatMessageDao().observeMessages(),
            container.database.reminderDao().observeAllReminders(),
            container.database.voiceCommandDao().observeAllCommands()
        ) { messages, reminders, commands ->
            Triple(messages, reminders, commands)
        },
        combine(
            container.preferencesRepository.preferencesFlow,
            _aiState,
            _isOnline,
            _pendingOnlinePrompt,
            _permissionPrompts
        ) { prefs, aiState, online, pendingOnline, prompts ->
            MetaUiState(prefs, aiState, online, pendingOnline, prompts)
        }
    ) { (messages, reminders, commands), meta ->
        AetherUiState(
            messages = messages,
            reminders = reminders,
            voiceCommands = commands,
            preferences = meta.prefs,
            aiState = meta.aiState,
            isOnline = meta.online,
            pendingOnlinePrompt = meta.pendingOnlinePrompt,
            needsExactAlarmPrompt = meta.prompts.exactAlarm,
            needsContactsPrompt = meta.prompts.contacts,
            needsCallPhonePrompt = meta.prompts.callPhone
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AetherUiState()
    )

    private data class MetaUiState(
        val prefs: AetherPreferences,
        val aiState: AiInteractionState,
        val online: Boolean,
        val pendingOnlinePrompt: String?,
        val prompts: PermissionPromptFlags
    )

    init {
        viewModelScope.launch {
            container.localEngine.seedDefaultCommandsIfNeeded()
            _isOnline.value = container.geminiCloudRepository.isNetworkAvailable()
        }
    }

    fun refreshConnectivity() {
        val app = getApplication<Application>()
        _isOnline.value = container.geminiCloudRepository.isNetworkAvailable()
        val current = _permissionPrompts.value
        _permissionPrompts.value = current.copy(
            exactAlarm = current.exactAlarm && !PhoneAlarmBridge.hasExactAlarmPermission(app),
            contacts = current.contacts && !PhoneActionsBridge.hasReadContactsPermission(app),
            callPhone = current.callPhone && !PhoneActionsBridge.hasCallPhonePermission(app)
        )
    }

    fun sendQuery(rawText: String, forceCloud: Boolean = false, fromVoice: Boolean = false) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        viewModelScope.launch {
            val prefs = uiState.value.preferences
            _pendingOnlinePrompt.value = null

            if (!forceCloud) {
                container.database.chatMessageDao().insert(
                    ChatMessageEntity(
                        role = "user",
                        text = text,
                        source = if (fromVoice) "VOICE_CMD" else "LOCAL"
                    )
                )

                _aiState.value = AiInteractionState.ThinkingLocal
                when (val localResult = container.localEngine.processInput(text)) {
                    is LocalAssistantResult.HandledLocally -> {
                        localResult.modeToggleCloud?.let {
                            container.preferencesRepository.setCloudBoostEnabled(it)
                        }
                        if (localResult.clearChat) {
                            container.database.chatMessageDao().clearAll()
                        }
                        _permissionPrompts.value = _permissionPrompts.value.copy(
                            exactAlarm = localResult.needsExactAlarmPermission || _permissionPrompts.value.exactAlarm,
                            contacts = localResult.needsContactsPermission || _permissionPrompts.value.contacts,
                            callPhone = localResult.needsCallPhonePermission || _permissionPrompts.value.callPhone
                        )
                        container.preferencesRepository.incrementLocalHandled()
                        container.database.chatMessageDao().insert(
                            ChatMessageEntity(
                                role = "assistant",
                                text = localResult.reply,
                                source = localResult.sourceTag
                            )
                        )
                        _aiState.value = AiInteractionState.Idle
                        if (fromVoice && prefs.voiceFeedbackEnabled) {
                            voiceHelper.speak(localResult.reply)
                        }
                        return@launch
                    }
                    is LocalAssistantResult.NeedsCloudBoost -> {
                        if (!prefs.cloudBoostEnabled) {
                            val msg = "I'm currently in Local Mode (no internet used). Tap \"Ask Gemini Online\" below if you want an online answer for this."
                            _pendingOnlinePrompt.value = localResult.promptToSend
                            container.preferencesRepository.incrementLocalHandled()
                            container.database.chatMessageDao().insert(
                                ChatMessageEntity(
                                    role = "assistant",
                                    text = msg,
                                    source = "LOCAL"
                                )
                            )
                            _aiState.value = AiInteractionState.Idle
                            if (fromVoice && prefs.voiceFeedbackEnabled) {
                                voiceHelper.speak(msg)
                            }
                            return@launch
                        }
                        handleCloudEscalation(
                            prompt = localResult.promptToSend,
                            prefs = prefs,
                            fromVoice = fromVoice
                        )
                        return@launch
                    }
                }
            } else {
                handleCloudEscalation(prompt = text, prefs = prefs, fromVoice = fromVoice)
            }
        }
    }

    private suspend fun handleCloudEscalation(
        prompt: String,
        prefs: AetherPreferences,
        fromVoice: Boolean
    ) {
        if (!container.geminiCloudRepository.isNetworkAvailable()) {
            val msg = "You're currently offline. Alarms, reminders, and local voice commands still work without internet."
            _aiState.value = AiInteractionState.Error(message = msg, retryPrompt = prompt)
            if (fromVoice && prefs.voiceFeedbackEnabled) voiceHelper.speak(msg)
            return
        }

        _aiState.value = AiInteractionState.ThinkingCloud
        try {
            val activeReminders = container.database.reminderDao().getActiveReminders()
            val recentHistory = container.database.chatMessageDao().getRecentMessages(limit = 8).reversed()
            var finalReply = ""

            container.geminiCloudRepository.streamPersonalReply(
                prompt = prompt,
                personalName = prefs.personalName,
                recentHistory = recentHistory,
                activeReminders = activeReminders
            ).collect { event ->
                when (event) {
                    is CloudStreamEvent.Chunk -> {
                        _aiState.value = AiInteractionState.StreamingCloud(event.accumulatedText)
                    }
                    is CloudStreamEvent.Complete -> {
                        finalReply = event.fullText
                    }
                }
            }

            if (finalReply.isNotBlank()) {
                container.preferencesRepository.incrementCloudHandled()
                container.database.chatMessageDao().insert(
                    ChatMessageEntity(
                        role = "assistant",
                        text = finalReply,
                        source = "GEMINI_CLOUD"
                    )
                )
                _aiState.value = AiInteractionState.Idle
                if (fromVoice && prefs.voiceFeedbackEnabled) {
                    voiceHelper.speak(finalReply)
                }
            } else {
                _aiState.value = AiInteractionState.Error("Gemini returned an empty response.", prompt)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Cloud AI timed out", e)
            _aiState.value = AiInteractionState.Error(
                message = "Online request timed out. Try again or stay in Local Mode.",
                retryPrompt = prompt
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloud AI failed", e)
            _aiState.value = AiInteractionState.Error(
                message = e.localizedMessage ?: "Cloud AI request failed.",
                retryPrompt = prompt
            )
        }
    }

    fun dismissError() {
        _aiState.value = AiInteractionState.Idle
    }

    fun dismissExactAlarmPrompt() {
        _permissionPrompts.value = _permissionPrompts.value.copy(exactAlarm = false)
    }

    fun dismissContactsPrompt() {
        _permissionPrompts.value = _permissionPrompts.value.copy(contacts = false)
    }

    fun dismissCallPhonePrompt() {
        _permissionPrompts.value = _permissionPrompts.value.copy(callPhone = false)
    }

    fun startVoicePushToTalk() {
        val app = getApplication<Application>()
        val prefs = uiState.value.preferences
        WakeListenService.pauseForPushToTalk(app)
        voiceHelper.stopSpeaking()
        _aiState.value = AiInteractionState.Listening(partialText = "", voiceLevel = 0.1f)
        voiceHelper.startListening(
            preferOffline = !prefs.cloudBoostEnabled,
            onReady = {
                _aiState.value = AiInteractionState.Listening("Listening…", 0.15f)
            },
            onRmsChanged = { level ->
                val current = _aiState.value
                if (current is AiInteractionState.Listening) {
                    _aiState.value = current.copy(voiceLevel = level)
                }
            },
            onPartial = { partial ->
                val current = _aiState.value
                val level = if (current is AiInteractionState.Listening) current.voiceLevel else 0.4f
                _aiState.value = AiInteractionState.Listening(partial, level)
            },
            onResult = { words ->
                _aiState.value = AiInteractionState.Idle
                WakeListenService.resumeAfterPushToTalk(app)
                sendQuery(words, fromVoice = true)
            },
            onError = { err ->
                WakeListenService.resumeAfterPushToTalk(app)
                _aiState.value = AiInteractionState.Error(err)
            }
        )
    }

    fun finishVoicePushToTalk() {
        voiceHelper.finishPushToTalk()
    }

    fun cancelVoiceListening() {
        voiceHelper.stopListening()
        WakeListenService.resumeAfterPushToTalk(getApplication())
        _aiState.value = AiInteractionState.Idle
    }

    fun addReminder(
        title: String,
        category: String,
        delayMinutes: Long,
        repeatDaily: Boolean,
        alsoSetInPhoneClock: Boolean = false
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        viewModelScope.launch {
            val triggerAt = System.currentTimeMillis() + delayMinutes.coerceAtLeast(1L) * 60_000L
            val entity = ReminderEntity(
                title = cleanTitle,
                category = category,
                triggerAtMillis = triggerAt,
                repeatDaily = repeatDaily
            )
            val id = container.database.reminderDao().insert(entity)
            ReminderScheduler.scheduleReminder(getApplication(), entity.copy(id = id))

            if (alsoSetInPhoneClock || category.equals("Alarm", ignoreCase = true)) {
                val cal = Calendar.getInstance().apply { timeInMillis = triggerAt }
                PhoneAlarmBridge.setPhoneAlarm(
                    context = getApplication(),
                    hour24 = cal.get(Calendar.HOUR_OF_DAY),
                    minute = cal.get(Calendar.MINUTE),
                    message = cleanTitle
                )
            }
            if (!PhoneAlarmBridge.hasExactAlarmPermission(getApplication())) {
                _permissionPrompts.value = _permissionPrompts.value.copy(exactAlarm = true)
            }
        }
    }

    fun openPhoneClockAlarms(): Boolean {
        return PhoneAlarmBridge.openPhoneAlarms(getApplication())
    }

    fun toggleReminderCompleted(reminder: ReminderEntity) {
        viewModelScope.launch {
            val next = !reminder.isCompleted
            container.database.reminderDao().setCompleted(reminder.id, next)
            if (next) {
                ReminderScheduler.cancelReminder(getApplication(), reminder.id)
            } else {
                ReminderScheduler.scheduleReminder(getApplication(), reminder.copy(isCompleted = false))
            }
        }
    }

    fun deleteReminder(reminder: ReminderEntity) {
        viewModelScope.launch {
            ReminderScheduler.cancelReminder(getApplication(), reminder.id)
            container.database.reminderDao().deleteById(reminder.id)
        }
    }

    fun clearCompletedReminders() {
        viewModelScope.launch {
            container.database.reminderDao().deleteCompleted()
        }
    }

    fun addCustomVoiceCommand(
        triggerPhrase: String,
        label: String,
        actionType: String,
        payload: String
    ) {
        val cleanPhrase = triggerPhrase.trim().lowercase()
        val cleanLabel = label.trim().ifBlank { cleanPhrase }
        if (cleanPhrase.isEmpty()) return
        viewModelScope.launch {
            container.database.voiceCommandDao().insert(
                VoiceCommandEntity(
                    triggerPhrase = cleanPhrase,
                    label = cleanLabel,
                    actionType = actionType,
                    payload = payload.trim(),
                    isBuiltIn = false
                )
            )
        }
    }

    fun deleteCustomVoiceCommand(cmd: VoiceCommandEntity) {
        if (cmd.isBuiltIn) return
        viewModelScope.launch {
            container.database.voiceCommandDao().deleteCustomById(cmd.id)
        }
    }

    fun runQuickCommand(cmd: VoiceCommandEntity) {
        sendQuery(cmd.triggerPhrase, fromVoice = false)
    }

    fun setCloudBoostEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setCloudBoostEnabled(enabled)
        }
    }

    fun setUseWallpaperDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setUseWallpaperDynamicColor(enabled)
        }
    }

    fun setVoiceFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setVoiceFeedbackEnabled(enabled)
            if (!enabled) voiceHelper.stopSpeaking()
        }
    }

    fun setPersonalName(name: String) {
        viewModelScope.launch {
            container.preferencesRepository.setPersonalName(name)
        }
    }

    fun setFloatingOrbEnabled(enabled: Boolean): Boolean {
        val app = getApplication<Application>()
        if (enabled && !Settings.canDrawOverlays(app)) {
            return false
        }
        viewModelScope.launch {
            container.preferencesRepository.setFloatingOrbEnabled(enabled)
        }
        if (enabled) {
            FloatingAssistService.start(app)
        } else {
            FloatingAssistService.stop(app)
        }
        return true
    }

    fun setWakeWordEnabled(enabled: Boolean): Boolean {
        val app = getApplication<Application>()
        if (enabled && ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return false
        }
        viewModelScope.launch {
            container.preferencesRepository.setWakeWordEnabled(enabled)
        }
        if (enabled) {
            WakeListenService.start(app)
        } else {
            WakeListenService.stop(app)
        }
        return true
    }

    fun clearChatHistory() {
        _pendingOnlinePrompt.value = null
        viewModelScope.launch {
            container.database.chatMessageDao().clearAll()
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceHelper.release()
    }
}
