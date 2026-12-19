package com.example.overlay

import android.Manifest
import android.animation.ValueAnimator
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.AetherContainer
import com.example.MainActivity
import com.example.R
import com.example.data.local.ChatMessageEntity
import com.example.engine.LocalAssistantResult
import com.example.reminder.ReminderScheduler
import com.example.voice.AetherVoiceHelper
import com.example.voice.WakeListenService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingAssistService : Service() {

    companion object {
        const val ACTION_START = "com.example.overlay.START"
        const val ACTION_STOP = "com.example.overlay.STOP"
        private const val NOTIFICATION_ID = 9001

        fun start(context: Context) {
            val intent = Intent(context, FloatingAssistService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingAssistService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var windowManager: WindowManager
    private lateinit var container: AetherContainer
    private lateinit var voiceHelper: AetherVoiceHelper

    private var rootContainer: FrameLayout? = null
    private var orbView: FloatingCyanOrbView? = null
    private var panelContainer: LinearLayout? = null
    private var statusBadge: TextView? = null
    private var transcriptText: TextView? = null
    private var responseText: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    private var isExpanded = false
    private var isPttHolding = false

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WindowManager::class.java)
        container = AetherContainer.get(this)
        voiceHelper = AetherVoiceHelper(this).apply { initTts() }
        ReminderScheduler.ensureNotificationChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            serviceScope.launch {
                container.preferencesRepository.setFloatingOrbEnabled(false)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        startForegroundNotification()

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (rootContainer == null) {
            attachFloatingOverlay()
        }
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingAssistService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, ReminderScheduler.CHANNEL_OVERLAY_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle("Alpha Push-to-Talk Active")
            .setContentText("Hold or tap the floating mic button anywhere on your phone.")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Hide Button", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    private fun attachFloatingOverlay() {
        val wmParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(240)
        }
        params = wmParams

        val root = FrameLayout(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }

        // Pure pitch-black high-contrast floating card (no bluish tint)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#F7080808"))
                setStroke(dp(1), Color.parseColor("#4400E5FF"))
            }
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val badge = TextView(this).apply {
            text = "Alpha • Local"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 12f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusBadge = badge

        val openBtn = TextView(this).apply {
            text = "Open"
            setTextColor(Color.parseColor("#FFFFFF"))
            textSize = 12f
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener {
                startActivity(
                    Intent(this@FloatingAssistService, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                )
                collapsePanel()
            }
        }

        val closeBtn = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#A3A3A3"))
            textSize = 14f
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener { collapsePanel() }
        }

        headerRow.addView(badge)
        headerRow.addView(openBtn)
        headerRow.addView(closeBtn)

        val transcript = TextView(this).apply {
            text = "Hold button to speak…"
            setTextColor(Color.parseColor("#A3A3A3"))
            textSize = 12.5f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, dp(4))
        }
        transcriptText = transcript

        val reply = TextView(this).apply {
            text = "Try \"set alarm for 7 am\", \"remind water\", or \"battery\"."
            setTextColor(Color.parseColor("#FFFFFF"))
            textSize = 13.5f
            maxLines = 6
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, dp(4))
        }
        responseText = reply

        card.addView(headerRow)
        card.addView(transcript)
        card.addView(reply)
        panelContainer = card

        val orb = FloatingCyanOrbView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56)).apply {
                topMargin = dp(8)
                gravity = Gravity.END
            }
        }
        orbView = orb

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        orb.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = wmParams.x
                    initialY = wmParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    val stamp = System.currentTimeMillis()
                    currentDownStamp = stamp
                    orb.postDelayed({
                        if (!moved && currentDownStamp == stamp) {
                            beginPushToTalk()
                        }
                    }, 220L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > dp(8) || abs(dy) > dp(8)) {
                        moved = true
                        if (!isPttHolding) {
                            wmParams.x = initialX + dx
                            wmParams.y = initialY + dy
                            windowManager.updateViewLayout(root, wmParams)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    currentDownStamp = 0L
                    if (isPttHolding) {
                        endPushToTalk()
                    } else if (!moved) {
                        if (!isExpanded) {
                            beginPushToTalk()
                        } else {
                            collapsePanel()
                        }
                    } else {
                        snapOrbToEdge()
                    }
                    true
                }
                else -> false
            }
        }

        val cardLp = LinearLayout.LayoutParams(dp(264), LinearLayout.LayoutParams.WRAP_CONTENT)
        column.addView(card, cardLp)
        column.addView(orb)
        root.addView(column)

        rootContainer = root
        windowManager.addView(root, wmParams)
    }

    private var currentDownStamp = 0L

    private fun snapOrbToEdge() {
        val lp = params ?: return
        val root = rootContainer ?: return
        val screenWidth = resources.displayMetrics.widthPixels
        lp.x = if (lp.x + root.width / 2 < screenWidth / 2) dp(12) else screenWidth - root.width - dp(12)
        windowManager.updateViewLayout(root, lp)
    }

    private fun expandPanel() {
        isExpanded = true
        panelContainer?.visibility = View.VISIBLE
    }

    private fun collapsePanel() {
        isExpanded = false
        isPttHolding = false
        voiceHelper.stopListening()
        orbView?.setActive(false, 0f)
        panelContainer?.visibility = View.GONE
    }

    private fun beginPushToTalk() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            expandPanel()
            statusBadge?.text = "Microphone Required"
            transcriptText?.text = "Tap Open to allow Microphone"
            responseText?.text = "Alpha needs Microphone permission for Push-to-Talk."
            return
        }

        isPttHolding = true
        WakeListenService.pauseForPushToTalk(this)
        expandPanel()
        orbView?.setActive(true, 0.25f)

        serviceScope.launch {
            val prefs = container.preferencesRepository.preferencesFlow.first()
            statusBadge?.text = if (prefs.cloudBoostEnabled) "Listening • Hybrid" else "Listening • Local"
            transcriptText?.text = "Listening… speak now"

            voiceHelper.startListening(
                preferOffline = !prefs.cloudBoostEnabled,
                onReady = {
                    transcriptText?.text = "Listening… speak a command or ask"
                },
                onRmsChanged = { level ->
                    orbView?.setActive(true, level)
                },
                onPartial = { partial ->
                    transcriptText?.text = "\"$partial\""
                },
                onResult = { finalWords ->
                    isPttHolding = false
                    orbView?.setActive(false, 0f)
                    WakeListenService.resumeAfterPushToTalk(this@FloatingAssistService)
                    handleSpokenQuery(finalWords)
                },
                onError = { err ->
                    isPttHolding = false
                    orbView?.setActive(false, 0f)
                    WakeListenService.resumeAfterPushToTalk(this@FloatingAssistService)
                    statusBadge?.text = "Alpha Ready"
                    transcriptText?.text = err
                }
            )
        }
    }

    private fun endPushToTalk() {
        isPttHolding = false
        voiceHelper.finishPushToTalk()
        orbView?.setActive(false, 0f)
        WakeListenService.resumeAfterPushToTalk(this)
    }

    private fun handleSpokenQuery(query: String) {
        transcriptText?.text = "\"$query\""
        statusBadge?.text = "Processing locally…"
        responseText?.text = "Checking on-device actions…"

        serviceScope.launch {
            val prefs = container.preferencesRepository.preferencesFlow.first()
            container.database.chatMessageDao().insert(
                ChatMessageEntity(role = "user", text = query, source = "VOICE_CMD")
            )

            when (val localResult = container.localEngine.processInput(query)) {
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
                    statusBadge?.text = "Alpha • Local"
                    responseText?.text = localResult.reply
                    if (prefs.voiceFeedbackEnabled) voiceHelper.speak(localResult.reply)
                }
                is LocalAssistantResult.NeedsCloudBoost -> {
                    if (!prefs.cloudBoostEnabled) {
                        val msg = "Local Mode is on (offline). Enable Hybrid Online in Alpha or tap Open to ask Gemini."
                        statusBadge?.text = "Local Mode"
                        responseText?.text = msg
                        if (prefs.voiceFeedbackEnabled) voiceHelper.speak(msg)
                    } else if (!container.geminiCloudRepository.isNetworkAvailable()) {
                        val msg = "Offline. Local alarms, reminders, and shortcuts are still available."
                        statusBadge?.text = "Offline"
                        responseText?.text = msg
                        if (prefs.voiceFeedbackEnabled) voiceHelper.speak(msg)
                    } else {
                        statusBadge?.text = "Gemini • Online"
                        responseText?.text = "Thinking…"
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
                            statusBadge?.text = "Alpha • Gemini"
                            responseText?.text = reply
                            if (prefs.voiceFeedbackEnabled) voiceHelper.speak(reply)
                        } catch (e: Exception) {
                            val err = e.localizedMessage ?: "Cloud request failed."
                            statusBadge?.text = "Cloud Error"
                            responseText?.text = err
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceHelper.release()
        rootContainer?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        rootContainer = null
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

private class FloatingCyanOrbView(context: Context) : View(context) {
    private var active = false
    private var voiceLevel = 0f
    private var pulsePhase = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = LinearInterpolator()
        addUpdateListener {
            pulsePhase = it.animatedValue as Float
            invalidate()
        }
    }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val micPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    init {
        animator.start()
    }

    fun setActive(isActive: Boolean, level: Float) {
        active = isActive
        voiceLevel = level.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = minOf(cx, cy)

        // Pure black button with crisp cyan/white border
        corePaint.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            Color.parseColor(if (active) "#0F262A" else "#050505"),
            Color.parseColor(if (active) "#14343B" else "#121212"),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, maxR * 0.84f, corePaint)

        ringPaint.color = if (active) Color.parseColor("#00E5FF") else Color.parseColor("#FFFFFF")
        ringPaint.strokeWidth = maxR * (if (active) 0.11f else 0.07f)
        canvas.drawCircle(cx, cy, maxR * 0.84f, ringPaint)

        val strokeW = maxR * 0.085f
        micPaint.strokeWidth = strokeW
        val micW = maxR * 0.24f
        val micH = maxR * 0.36f
        canvas.drawRoundRect(
            cx - micW / 2f,
            cy - micH * 0.65f,
            cx + micW / 2f,
            cy + micH * 0.35f,
            micW / 2f,
            micW / 2f,
            micPaint
        )
        canvas.drawArc(
            cx - micW * 0.9f,
            cy - micH * 0.35f,
            cx + micW * 0.9f,
            cy + micH * 0.65f,
            0f,
            180f,
            false,
            micPaint
        )
        canvas.drawLine(cx, cy + micH * 0.65f, cx, cy + micH * 0.95f, micPaint)
    }
}
