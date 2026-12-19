package com.example.voice

import android.Manifest
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AetherContainer
import com.example.MainActivity
import com.example.R
import com.example.data.local.ChatMessageEntity
import com.example.engine.LocalAssistantResult
import com.example.reminder.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

class WakeListenService : Service() {

    companion object {
        const val ACTION_START = "com.example.wake.START"
        const val ACTION_STOP = "com.example.wake.STOP"
        const val ACTION_PAUSE_TEMP = "com.example.wake.PAUSE_TEMP"
        const val ACTION_RESUME = "com.example.wake.RESUME"

        const val EXTRA_WAKE_FROM_LOCKSCREEN = "extra_wake_from_lockscreen"
        const val EXTRA_WAKE_GREETING = "extra_wake_greeting"

        private const val NOTIFICATION_ID = 9002
        private val ALPHA_WAKE_REGEX = Regex("\\balpha\\b", RegexOption.IGNORE_CASE)

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var isPausedForPtt: Boolean = false

        fun start(context: Context) {
            val intent = Intent(context, WakeListenService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WakeListenService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun pauseForPushToTalk(context: Context) {
            isPausedForPtt = true
            if (isRunning) {
                context.startService(
                    Intent(context, WakeListenService::class.java).apply {
                        action = ACTION_PAUSE_TEMP
                    }
                )
            }
        }

        fun resumeAfterPushToTalk(context: Context) {
            isPausedForPtt = false
            if (isRunning) {
                context.startService(
                    Intent(context, WakeListenService::class.java).apply {
                        action = ACTION_RESUME
                    }
                )
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var container: AetherContainer
    private lateinit var voiceHelper: AetherVoiceHelper
    private var speechRecognizer: SpeechRecognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var awaitingFollowUpCommand = false

    override fun onCreate() {
        super.onCreate()
        container = AetherContainer.get(this)
        voiceHelper = AetherVoiceHelper(this).apply { initTts() }
        ReminderScheduler.ensureNotificationChannels(this)

        val powerManager = getSystemService(PowerManager::class.java)
        wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Alpha::WakeWordStandbyLock"
        )?.apply {
            setReferenceCounted(false)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    container.preferencesRepository.setWakeWordEnabled(false)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_PAUSE_TEMP -> {
                destroyRecognizer()
                return START_STICKY
            }
            ACTION_RESUME -> {
                scheduleNextStandbyListen(400L)
                return START_STICKY
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundMicNotification()
        isRunning = true
        wakeLock?.let {
            if (!it.isHeld) {
                it.acquire(60 * 60 * 1000L)
            }
        }
        scheduleNextStandbyListen(250L)
        return START_STICKY
    }

    private fun startForegroundMicNotification() {
        val openAppIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, WakeListenService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, ReminderScheduler.CHANNEL_WAKE_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("Alpha Wake Listening")
            .setContentText("Say \"Alpha\" anytime (even when locked). Ignores all other speech.")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Turn Off", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private val listenRunnable = Runnable {
        startWakeRecognizerCycle()
    }

    private fun scheduleNextStandbyListen(delayMs: Long) {
        mainHandler.removeCallbacks(listenRunnable)
        if (!isRunning || isPausedForPtt) return
        mainHandler.postDelayed(listenRunnable, delayMs)
    }

    private fun destroyRecognizer() {
        mainHandler.removeCallbacks(listenRunnable)
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    private fun startWakeRecognizerCycle() {
        if (!isRunning || isPausedForPtt) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return

        destroyRecognizer()

        val recognizer = SpeechRecognizer.createSpeechRecognizer(applicationContext)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                awaitingFollowUpCommand = false
                val delay = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 400L
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_CLIENT -> 1200L
                    else -> 1500L
                }
                scheduleNextStandbyListen(delay)
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull().orEmpty().trim()
                handleWakeTranscript(spoken)
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Keep wake standby offline to minimize battery & avoid background data
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }

        try {
            recognizer.startListening(intent)
        } catch (_: Exception) {
            scheduleNextStandbyListen(1500L)
        }
    }

    private fun handleWakeTranscript(transcript: String) {
        if (transcript.isBlank()) {
            awaitingFollowUpCommand = false
            scheduleNextStandbyListen(450L)
            return
        }

        // Strict "Alpha"-only gate: ignore anything unless user called "Alpha" (or immediate follow-up right after calling "Alpha")
        val containsAlpha = ALPHA_WAKE_REGEX.containsMatchIn(transcript)
        if (!containsAlpha && !awaitingFollowUpCommand) {
            // Silently ignore all other speech
            scheduleNextStandbyListen(350L)
            return
        }

        val commandAfterWake = if (containsAlpha) {
            extractCommandAfterAlpha(transcript)
        } else {
            transcript.trim()
        }

        awaitingFollowUpCommand = false

        if (commandAfterWake.isBlank()) {
            // User called "Alpha" alone -> wake screen & prompt for command
            wakeScreenToAlpha(greetingOnly = true)
            voiceHelper.speak("Yes, I'm listening.")
            awaitingFollowUpCommand = true
            scheduleNextStandbyListen(1300L)
            return
        }

        // User called "Alpha <command>" -> wake screen & execute immediately
        wakeScreenToAlpha(greetingOnly = false)
        executeWokenCommand(commandAfterWake)
    }

    private fun extractCommandAfterAlpha(transcript: String): String {
        val lower = transcript.lowercase(Locale.getDefault())
        val match = ALPHA_WAKE_REGEX.find(lower) ?: return transcript.trim()
        return transcript.substring(match.range.last + 1)
            .trim(',', '.', ' ', ':', '!')
    }

    private fun wakeScreenToAlpha(greetingOnly: Boolean) {
        val wakeIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_WAKE_FROM_LOCKSCREEN, true)
            putExtra(EXTRA_WAKE_GREETING, greetingOnly)
        }
        startActivity(wakeIntent)
    }

    private fun executeWokenCommand(command: String) {
        serviceScope.launch {
            val prefs = container.preferencesRepository.preferencesFlow.first()
            container.database.chatMessageDao().insert(
                ChatMessageEntity(role = "user", text = command, source = "VOICE_CMD")
            )

            when (val localResult = container.localEngine.processInput(command)) {
                is LocalAssistantResult.HandledLocally -> {
                    localResult.modeToggleCloud?.let {
                        container.preferencesRepository.setCloudBoostEnabled(it)
                    }
                    if (localResult.clearChat) {
                        container.database.chatMessageDao().clearAll()
                    }
                    container.preferencesRepository.incrementLocalHandled()
                    container.database.chatMessageDao().insert(
                        ChatMessageEntity(
                            role = "assistant",
                            text = localResult.reply,
                            source = localResult.sourceTag
                        )
                    )
                    voiceHelper.speak(localResult.reply)
                }
                is LocalAssistantResult.NeedsCloudBoost -> {
                    if (!prefs.cloudBoostEnabled) {
                        val msg = "Local Mode is on. Enable Hybrid Online in Alpha to answer this online."
                        container.database.chatMessageDao().insert(
                            ChatMessageEntity(role = "assistant", text = msg, source = "LOCAL")
                        )
                        voiceHelper.speak(msg)
                    } else if (!container.geminiCloudRepository.isNetworkAvailable()) {
                        val msg = "Offline right now. Local alarms and reminders still work."
                        container.database.chatMessageDao().insert(
                            ChatMessageEntity(role = "assistant", text = msg, source = "LOCAL")
                        )
                        voiceHelper.speak(msg)
                    } else {
                        try {
                            val activeReminders = container.database.reminderDao().getActiveReminders()
                            val reply = container.geminiCloudRepository.generateQuickOneShot(
                                prompt = localResult.promptToSend,
                                personalName = prefs.personalName,
                                activeReminders = activeReminders
                            )
                            container.preferencesRepository.incrementCloudHandled()
                            container.database.chatMessageDao().insert(
                                ChatMessageEntity(
                                    role = "assistant",
                                    text = reply,
                                    source = "GEMINI_CLOUD"
                                )
                            )
                            voiceHelper.speak(reply)
                        } catch (e: Exception) {
                            val err = e.localizedMessage ?: "Cloud request failed."
                            voiceHelper.speak(err)
                        }
                    }
                }
            }
            scheduleNextStandbyListen(2400L)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        destroyRecognizer()
        voiceHelper.release()
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
