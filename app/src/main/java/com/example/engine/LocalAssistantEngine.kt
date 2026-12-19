package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import com.example.data.local.ReminderDao
import com.example.data.local.ReminderEntity
import com.example.data.local.VoiceCommandDao
import com.example.data.local.VoiceCommandEntity
import com.example.device.CallLaunchResult
import com.example.device.ContactMatchResult
import com.example.device.PhoneActionsBridge
import com.example.reminder.PhoneAlarmBridge
import com.example.reminder.ReminderScheduler
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

sealed interface LocalAssistantResult {
    data class HandledLocally(
        val reply: String,
        val sourceTag: String = "LOCAL",
        val createdReminder: ReminderEntity? = null,
        val modeToggleCloud: Boolean? = null,
        val clearChat: Boolean = false,
        val needsExactAlarmPermission: Boolean = false,
        val needsContactsPermission: Boolean = false,
        val needsCallPhonePermission: Boolean = false
    ) : LocalAssistantResult

    data class NeedsCloudBoost(
        val promptToSend: String,
        val reason: String
    ) : LocalAssistantResult
}

class LocalAssistantEngine(
    private val context: Context,
    private val reminderDao: ReminderDao,
    private val voiceCommandDao: VoiceCommandDao
) {

    suspend fun seedDefaultCommandsIfNeeded() {
        val existingPhrases = voiceCommandDao.getAllCommands()
            .map { it.triggerPhrase.lowercase(Locale.getDefault()) }
            .toSet()

        val defaults = listOf(
            VoiceCommandEntity(
                triggerPhrase = "remind water",
                label = "Hydration Reminder (30m)",
                actionType = "QUICK_REMINDER",
                payload = "Drink a glass of water|Health|30",
                isBuiltIn = true
            ),
            VoiceCommandEntity(
                triggerPhrase = "focus 25",
                label = "25m Focus Timer",
                actionType = "QUICK_TIMER",
                payload = "Focus session|1500",
                isBuiltIn = true
            ),
            VoiceCommandEntity(
                triggerPhrase = "open camera",
                label = "Open Camera App",
                actionType = "OPEN_APP",
                payload = "camera",
                isBuiltIn = true
            ),
            VoiceCommandEntity(
                triggerPhrase = "open dialer",
                label = "Open Phone Dialer",
                actionType = "CALL_TARGET",
                payload = "",
                isBuiltIn = true
            ),
            VoiceCommandEntity(
                triggerPhrase = "next reminder",
                label = "Next Scheduled Need",
                actionType = "NEXT_REMINDER",
                payload = "",
                isBuiltIn = true
            ),
            VoiceCommandEntity(
                triggerPhrase = "show alarms",
                label = "Open Phone Alarm App",
                actionType = "OPEN_ALARMS",
                payload = "",
                isBuiltIn = true
            ),
            VoiceCommandEntity(
                triggerPhrase = "battery",
                label = "Battery & Power Status",
                actionType = "DEVICE_STATUS",
                payload = "battery",
                isBuiltIn = true
            ),
            VoiceCommandEntity(
                triggerPhrase = "time now",
                label = "Current Time & Date",
                actionType = "DEVICE_STATUS",
                payload = "time",
                isBuiltIn = true
            ),
            VoiceCommandEntity(
                triggerPhrase = "local mode",
                label = "Switch to Local Offline",
                actionType = "MODE_ECO",
                payload = "",
                isBuiltIn = true
            ),
            VoiceCommandEntity(
                triggerPhrase = "online mode",
                label = "Enable Hybrid Gemini",
                actionType = "MODE_HYBRID",
                payload = "",
                isBuiltIn = true
            )
        )

        val missing = defaults.filter { it.triggerPhrase.lowercase(Locale.getDefault()) !in existingPhrases }
        if (missing.isNotEmpty()) {
            voiceCommandDao.insertAll(missing)
        }
    }

    suspend fun processInput(rawInput: String): LocalAssistantResult {
        val cleaned = rawInput.trim()
        if (cleaned.isEmpty()) {
            return LocalAssistantResult.HandledLocally(
                reply = "Tap the mic to talk or type a message. Alpha runs locally to save battery."
            )
        }

        val normalized = cleaned.lowercase(Locale.getDefault())
            .replace(Regex("[^a-z0-9\\s:+\\-*/().]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        // 1. Direct short-word voice command match
        val commands = voiceCommandDao.getAllCommands()
        val matchedCommand = commands.firstOrNull { cmd ->
            val phrase = cmd.triggerPhrase.lowercase(Locale.getDefault()).trim()
            normalized == phrase ||
                (normalized.split(" ").size <= 4 && normalized.contains(phrase))
        }
        if (matchedCommand != null) {
            voiceCommandDao.incrementUsage(matchedCommand.id)
            return executeVoiceCommand(matchedCommand)
        }

        // 2. Local / Online mode switches
        if (normalized in setOf(
                "eco", "eco mode", "local", "local mode", "local only",
                "offline", "offline mode", "save power", "use local", "turn off internet"
            )
        ) {
            return LocalAssistantResult.HandledLocally(
                reply = "Local Mode is on. Alpha will handle everything on your device without using internet.",
                modeToggleCloud = false
            )
        }
        if (normalized in setOf(
                "hybrid mode", "cloud mode", "online mode", "enable cloud",
                "use internet", "enable online", "turn on internet"
            )
        ) {
            return LocalAssistantResult.HandledLocally(
                reply = "Hybrid Online Mode enabled. Alpha still handles alarms, reminders, and shortcuts locally, and uses Gemini online only for open questions.",
                modeToggleCloud = true
            )
        }

        // 3. Open local phone settings & alarm app commands
        if (normalized.contains("show alarm") || normalized.contains("open alarm") || normalized.contains("open clock")) {
            val opened = PhoneAlarmBridge.openPhoneAlarms(context)
            return LocalAssistantResult.HandledLocally(
                reply = if (opened) {
                    "Opened your phone's Clock & Alarms app."
                } else {
                    "Could not find a Clock app on this device, so your alarms are managed in Alpha's Needs tab."
                }
            )
        }
        if (normalized.contains("wifi settings") || normalized == "open wifi" || normalized == "wifi") {
            val opened = PhoneAlarmBridge.openSystemSettings(context, Settings.ACTION_WIFI_SETTINGS)
            return LocalAssistantResult.HandledLocally(
                if (opened) "Opened phone Wi-Fi settings locally." else "Unable to open Wi-Fi settings."
            )
        }
        if (normalized.contains("bluetooth settings") || normalized == "open bluetooth" || normalized == "bluetooth") {
            val opened = PhoneAlarmBridge.openSystemSettings(context, Settings.ACTION_BLUETOOTH_SETTINGS)
            return LocalAssistantResult.HandledLocally(
                if (opened) "Opened phone Bluetooth settings locally." else "Unable to open Bluetooth settings."
            )
        }
        if (normalized.contains("sound settings") || normalized.contains("volume settings")) {
            val opened = PhoneAlarmBridge.openSystemSettings(context, Settings.ACTION_SOUND_SETTINGS)
            return LocalAssistantResult.HandledLocally(
                if (opened) "Opened phone Sound settings locally." else "Unable to open Sound settings."
            )
        }
        if (normalized.contains("battery settings") || normalized.contains("power settings")) {
            val opened = PhoneAlarmBridge.openSystemSettings(context, Settings.ACTION_BATTERY_SAVER_SETTINGS)
            return LocalAssistantResult.HandledLocally(
                if (opened) "Opened phone Battery Saver settings locally." else "Unable to open Battery settings."
            )
        }
        if (normalized == "open settings" || normalized == "local settings" || normalized == "phone settings") {
            val opened = PhoneAlarmBridge.openSystemSettings(context, Settings.ACTION_SETTINGS)
            return LocalAssistantResult.HandledLocally(
                if (opened) "Opened phone Settings locally." else "Unable to open device Settings."
            )
        }

        // 4. Native Phone Timer creation (100% local)
        if (normalized.contains("timer") || normalized.contains("countdown")) {
            val seconds = parseDurationSeconds(normalized)
            val launched = PhoneAlarmBridge.setPhoneTimer(
                context = context,
                durationSeconds = seconds,
                message = "Alpha Timer"
            )
            val minsLabel = if (seconds >= 60) "${seconds / 60} min" else "$seconds sec"
            return LocalAssistantResult.HandledLocally(
                reply = if (launched) {
                    "Setting a $minsLabel timer in your phone's Clock app."
                } else {
                    // Fallback to local reminder notification
                    val entity = ReminderEntity(
                        title = "Timer ($minsLabel)",
                        category = "Alarm",
                        triggerAtMillis = System.currentTimeMillis() + seconds * 1_000L
                    )
                    val id = reminderDao.insert(entity)
                    ReminderScheduler.scheduleReminder(context, entity.copy(id = id))
                    "No native timer handler found; scheduled a local $minsLabel alert in Alpha."
                }
            )
        }

        // 5. Native Phone Alarm + Local Reminder creation (100% local!)
        if (isAlarmIntent(normalized)) {
            val parsed = parseReminderFromText(cleaned, defaultCategory = "Alarm")
            val cal = Calendar.getInstance().apply { timeInMillis = parsed.triggerAtMillis }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val minute = cal.get(Calendar.MINUTE)

            val insertedId = reminderDao.insert(parsed)
            val saved = parsed.copy(id = insertedId)
            ReminderScheduler.scheduleReminder(context, saved)

            val launchedPhoneClock = PhoneAlarmBridge.setPhoneAlarm(
                context = context,
                hour24 = hour,
                minute = minute,
                message = saved.title
            )
            val missingExactPerm = !PhoneAlarmBridge.hasExactAlarmPermission(context)
            val timeText = formatTime(saved.triggerAtMillis)

            val replyText = buildString {
                if (launchedPhoneClock) {
                    append("Sent alarm \"${saved.title}\" for $timeText to your phone's Clock app and saved it in Needs.")
                } else {
                    append("Alarm \"${saved.title}\" scheduled locally for $timeText.")
                }
                if (missingExactPerm) {
                    append("\nTip: Grant Alarms & Reminders permission so local alerts fire on time.")
                }
            }
            return LocalAssistantResult.HandledLocally(
                reply = replyText,
                createdReminder = saved,
                needsExactAlarmPermission = missingExactPerm
            )
        }

        // 6. Natural language reminder creation (100% local!)
        if (isReminderIntent(normalized)) {
            val parsed = parseReminderFromText(cleaned, defaultCategory = null)
            val insertedId = reminderDao.insert(parsed)
            val saved = parsed.copy(id = insertedId)
            ReminderScheduler.scheduleReminder(context, saved)

            val missingExactPerm = !PhoneAlarmBridge.hasExactAlarmPermission(context)
            val timeText = formatTime(saved.triggerAtMillis)
            val repeatSuffix = if (saved.repeatDaily) " (repeats daily)" else ""
            val permNote = if (missingExactPerm) {
                "\nGrant Alarms & Reminders permission in Personal or Needs so alerts fire accurately."
            } else {
                ""
            }
            return LocalAssistantResult.HandledLocally(
                reply = "Saved locally: \"${saved.title}\" (${saved.category}) for $timeText$repeatSuffix.$permNote",
                createdReminder = saved,
                needsExactAlarmPermission = missingExactPerm
            )
        }

        // 6b. Calling contacts or phone numbers (100% local!)
        if (normalized == "open dialer" || normalized == "make a call" || normalized == "call someone") {
            return handleCallIntent(rawTarget = "", isDialOnly = true)
        }
        val callMatch = extractCallTarget(cleaned)
        if (callMatch != null) {
            return handleCallIntent(rawTarget = callMatch.first, isDialOnly = callMatch.second)
        }

        // 6c. Opening installed apps (100% local!)
        if (normalized in setOf("list apps", "installed apps", "my apps", "show apps", "what apps do i have")) {
            val apps = PhoneActionsBridge.listLaunchableApps(context)
            return if (apps.isEmpty()) {
                LocalAssistantResult.HandledLocally("No launchable apps were found.")
            } else {
                val preview = apps.take(15).joinToString(", ") { it.label }
                val suffix = if (apps.size > 15) " (and ${apps.size - 15} more)" else ""
                LocalAssistantResult.HandledLocally("Installed apps (${apps.size}): $preview$suffix.\nSay \"Open <app name>\" to launch one.")
            }
        }
        val appTarget = extractOpenAppTarget(cleaned)
        if (appTarget != null) {
            return handleOpenAppIntent(appTarget)
        }

        // 7. Listing or completing reminders (offline)
        if (normalized.contains("reminder") ||
            normalized.contains("my needs") ||
            normalized.contains("what do i need") ||
            normalized == "needs"
        ) {
            val active = reminderDao.getActiveReminders()
            return if (active.isEmpty()) {
                LocalAssistantResult.HandledLocally(
                    reply = "You have no pending reminders or alarms. Try \"Set alarm for 7:00 AM\" or \"Remind me to stretch in 20 minutes\"."
                )
            } else {
                val lines = active.take(6).mapIndexed { index, r ->
                    "${index + 1}. ${r.title} (${r.category} • ${formatTime(r.triggerAtMillis)})"
                }.joinToString("\n")
                LocalAssistantResult.HandledLocally(
                    reply = "Upcoming (${active.size}):\n$lines"
                )
            }
        }

        if (normalized.startsWith("mark done") || normalized == "done" || normalized == "complete reminder") {
            val active = reminderDao.getActiveReminders()
            val first = active.firstOrNull()
            return if (first != null) {
                reminderDao.setCompleted(first.id, true)
                ReminderScheduler.cancelReminder(context, first.id)
                LocalAssistantResult.HandledLocally("Marked \"${first.title}\" as completed.")
            } else {
                LocalAssistantResult.HandledLocally("No active reminders left to complete.")
            }
        }

        // 8. Device telemetry & clock offline
        if (normalized.contains("battery") || normalized.contains("power level") || normalized.contains("charge")) {
            return LocalAssistantResult.HandledLocally(readBatteryStatus())
        }
        if (normalized == "time" || normalized.contains("what time") || normalized.contains("current time") ||
            normalized == "date" || normalized == "what day is it" || normalized == "today"
        ) {
            val now = SimpleDateFormat("EEEE, MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date())
            return LocalAssistantResult.HandledLocally("Local time: $now")
        }

        // 9. Offline quick arithmetic evaluator
        val mathCandidate = extractMathExpression(normalized)
        if (mathCandidate != null) {
            val evaluated = evaluateSimpleMath(mathCandidate)
            if (evaluated != null) {
                return LocalAssistantResult.HandledLocally("$mathCandidate = $evaluated")
            }
        }

        // 10. Greeting offline
        if (normalized in setOf("hi", "hello", "hey", "hey alpha", "hi alpha", "good morning", "good evening", "help")) {
            val activeCount = reminderDao.getActiveReminders().size
            val reminderNote = if (activeCount > 0) " You have $activeCount upcoming item${if (activeCount == 1) "" else "s"}." else ""
            return LocalAssistantResult.HandledLocally(
                reply = "Hi! I'm Alpha, running locally to save battery.$reminderNote Ask me to set an alarm, create a reminder, open apps, call someone, or check battery and time."
            )
        }

        // 11. Escalate only if open-ended knowledge is requested
        return LocalAssistantResult.NeedsCloudBoost(
            promptToSend = cleaned,
            reason = "Requires online Gemini knowledge"
        )
    }

    private fun extractOpenAppTarget(raw: String): String? {
        val regex = Regex("(?i)^(?:please\\s+)?(?:open|launch|start)\\s+(?:the\\s+)?(.+?)(?:\\s+app)?[.!?]*$")
        val match = regex.find(raw.trim()) ?: return null
        return match.groupValues[1].trim().ifEmpty { null }
    }

    private fun extractCallTarget(raw: String): Pair<String, Boolean>? {
        val trimmed = raw.trim()
        val dialRegex = Regex("(?i)^(?:please\\s+)?dial\\s+(.+?)(?:\\s+(?:please|now))?[.!?]*$")
        dialRegex.find(trimmed)?.let {
            return it.groupValues[1].trim() to true
        }
        val callRegex = Regex("(?i)^(?:please\\s+)?(?:make a call to|call|phone|ring)\\s+(.+?)(?:\\s+(?:please|now|on phone))?[.!?]*$")
        callRegex.find(trimmed)?.let {
            return it.groupValues[1].trim() to false
        }
        return null
    }

    private fun handleOpenAppIntent(appQuery: String, sourceTag: String = "LOCAL"): LocalAssistantResult.HandledLocally {
        val lower = appQuery.lowercase(Locale.getDefault()).trim()
        if (lower == "phone" || lower == "dialer") {
            val app = PhoneActionsBridge.findBestMatchingApp(context, appQuery)
            if (app != null && PhoneActionsBridge.launchApp(context, app.packageName)) {
                return LocalAssistantResult.HandledLocally("Opening ${app.label}.", sourceTag = sourceTag)
            }
            val openedDialer = PhoneActionsBridge.openPhoneDialer(context)
            return LocalAssistantResult.HandledLocally(
                reply = if (openedDialer) "Opened Phone dialer." else "Could not open Phone app.",
                sourceTag = sourceTag
            )
        }

        val matched = PhoneActionsBridge.findBestMatchingApp(context, appQuery)
        if (matched != null) {
            val launched = PhoneActionsBridge.launchApp(context, matched.packageName)
            return LocalAssistantResult.HandledLocally(
                reply = if (launched) "Opening ${matched.label}." else "Found ${matched.label}, but Android prevented launching it.",
                sourceTag = sourceTag
            )
        }
        return LocalAssistantResult.HandledLocally(
            reply = "I couldn't find an installed app matching \"$appQuery\". Try \"List apps\" to see available app names.",
            sourceTag = sourceTag
        )
    }

    private fun handleCallIntent(
        rawTarget: String,
        isDialOnly: Boolean,
        sourceTag: String = "LOCAL"
    ): LocalAssistantResult.HandledLocally {
        val target = rawTarget.trim()
        if (target.isEmpty()) {
            val opened = PhoneActionsBridge.openPhoneDialer(context)
            return LocalAssistantResult.HandledLocally(
                reply = if (opened) "Opened your phone dialer." else "No dialer app found on this device.",
                sourceTag = sourceTag
            )
        }

        if (PhoneActionsBridge.looksLikePhoneNumber(target)) {
            return executeCallForNumber(
                displayLabel = target,
                phoneNumber = target,
                isDialOnly = isDialOnly,
                sourceTag = sourceTag
            )
        }

        return when (val contactResult = PhoneActionsBridge.findContactPhoneNumber(context, target)) {
            is ContactMatchResult.PermissionRequired -> {
                LocalAssistantResult.HandledLocally(
                    reply = "I need Contacts permission to look up \"$target\" locally. Tap Allow Contacts below, or say a phone number like \"Call 555-0199\".",
                    sourceTag = sourceTag,
                    needsContactsPermission = true
                )
            }
            is ContactMatchResult.Found -> {
                executeCallForNumber(
                    displayLabel = contactResult.candidate.displayName,
                    phoneNumber = contactResult.candidate.phoneNumber,
                    isDialOnly = isDialOnly,
                    sourceTag = sourceTag
                )
            }
            is ContactMatchResult.MultipleMatches -> {
                val options = contactResult.candidates.joinToString("\n") {
                    "• ${it.displayName} (${it.phoneNumber})"
                }
                LocalAssistantResult.HandledLocally(
                    reply = "Multiple contacts match \"$target\":\n$options\nSay the full contact name to call.",
                    sourceTag = sourceTag
                )
            }
            is ContactMatchResult.NotFound -> {
                LocalAssistantResult.HandledLocally(
                    reply = "I couldn't find \"$target\" in your contacts. Check the name or say their phone number.",
                    sourceTag = sourceTag
                )
            }
        }
    }

    private fun executeCallForNumber(
        displayLabel: String,
        phoneNumber: String,
        isDialOnly: Boolean,
        sourceTag: String
    ): LocalAssistantResult.HandledLocally {
        return when (val result = PhoneActionsBridge.placePhoneCall(context, phoneNumber, preferDirectCall = !isDialOnly)) {
            is CallLaunchResult.DirectCallStarted -> LocalAssistantResult.HandledLocally(
                reply = "Calling $displayLabel (${result.number})…",
                sourceTag = sourceTag
            )
            is CallLaunchResult.DialerOpened -> {
                val permNote = if (result.missingCallPermission) {
                    "\nAllow Phone Call permission if you want Alpha to place calls directly without tapping Call."
                } else {
                    ""
                }
                LocalAssistantResult.HandledLocally(
                    reply = "Opened dialer for $displayLabel (${result.number}).$permNote",
                    sourceTag = sourceTag,
                    needsCallPhonePermission = result.missingCallPermission
                )
            }
            is CallLaunchResult.Failed -> LocalAssistantResult.HandledLocally(
                reply = "Couldn't open the phone dialer on this device.",
                sourceTag = sourceTag
            )
        }
    }

    private fun isAlarmIntent(normalized: String): Boolean {
        return normalized.contains("alarm") ||
            normalized.contains("wake me") ||
            normalized.contains("wake up at")
    }

    private fun isReminderIntent(normalized: String): Boolean {
        val triggers = listOf(
            "remind", "remember to", "dont forget", "don t forget",
            "add reminder", "set reminder", "schedule "
        )
        return triggers.any { it in normalized } &&
            !normalized.contains("my reminder") &&
            !normalized.contains("show reminder") &&
            !normalized.contains("list reminder") &&
            !normalized.contains("next reminder") &&
            !normalized.contains("complete reminder")
    }

    private fun parseDurationSeconds(normalized: String): Int {
        val regex = Regex("(\\d+)\\s*(sec|second|seconds|min|minute|minutes|hr|hour|hours)")
        val match = regex.find(normalized)
        if (match != null) {
            val value = match.groupValues[1].toIntOrNull() ?: 5
            val unit = match.groupValues[2]
            return when {
                unit.startsWith("sec") -> value
                unit.startsWith("hr") || unit.startsWith("hour") -> value * 3600
                else -> value * 60
            }
        }
        val bareNum = Regex("\\b(\\d+)\\b").find(normalized)?.groupValues?.get(1)?.toIntOrNull()
        return (bareNum ?: 5) * 60
    }

    private suspend fun executeVoiceCommand(cmd: VoiceCommandEntity): LocalAssistantResult {
        return when (cmd.actionType) {
            "QUICK_REMINDER" -> {
                val parts = cmd.payload.split("|")
                val title = parts.getOrNull(0)?.ifBlank { cmd.label } ?: cmd.label
                val category = parts.getOrNull(1)?.ifBlank { "Personal" } ?: "Personal"
                val minutes = parts.getOrNull(2)?.toLongOrNull() ?: 15L
                val triggerAt = System.currentTimeMillis() + minutes * 60_000L
                val entity = ReminderEntity(
                    title = title,
                    category = category,
                    triggerAtMillis = triggerAt
                )
                val id = reminderDao.insert(entity)
                val saved = entity.copy(id = id)
                ReminderScheduler.scheduleReminder(context, saved)
                LocalAssistantResult.HandledLocally(
                    reply = "Reminder \"$title\" set for ${formatTime(triggerAt)}.",
                    sourceTag = "VOICE_CMD",
                    createdReminder = saved,
                    needsExactAlarmPermission = !PhoneAlarmBridge.hasExactAlarmPermission(context)
                )
            }
            "QUICK_TIMER" -> {
                val parts = cmd.payload.split("|")
                val title = parts.getOrNull(0)?.ifBlank { cmd.label } ?: cmd.label
                val seconds = parts.getOrNull(1)?.toIntOrNull() ?: 300
                val opened = PhoneAlarmBridge.setPhoneTimer(context, seconds, title)
                LocalAssistantResult.HandledLocally(
                    reply = if (opened) {
                        "Started ${seconds / 60}m timer \"$title\" in your phone's Clock app."
                    } else {
                        "Clock timer unavailable; saved a ${seconds / 60}m local reminder instead."
                    },
                    sourceTag = "VOICE_CMD"
                )
            }
            "OPEN_ALARMS" -> {
                val opened = PhoneAlarmBridge.openPhoneAlarms(context)
                LocalAssistantResult.HandledLocally(
                    reply = if (opened) "Opened your phone's Alarms app." else "Phone Clock app not found.",
                    sourceTag = "VOICE_CMD"
                )
            }
            "OPEN_APP" -> {
                handleOpenAppIntent(cmd.payload.ifBlank { cmd.triggerPhrase }, sourceTag = "VOICE_CMD")
            }
            "CALL_TARGET" -> {
                handleCallIntent(rawTarget = cmd.payload, isDialOnly = false, sourceTag = "VOICE_CMD")
            }
            "NEXT_REMINDER" -> {
                val next = reminderDao.getActiveReminders().firstOrNull()
                val msg = if (next == null) {
                    "No upcoming reminders or alarms."
                } else {
                    "Next up: \"${next.title}\" (${next.category}) at ${formatTime(next.triggerAtMillis)}."
                }
                LocalAssistantResult.HandledLocally(reply = msg, sourceTag = "VOICE_CMD")
            }
            "DEVICE_STATUS" -> {
                val msg = if (cmd.payload == "time") {
                    "It is ${SimpleDateFormat("h:mm a, EEE MMM d", Locale.getDefault()).format(Date())}."
                } else {
                    readBatteryStatus()
                }
                LocalAssistantResult.HandledLocally(reply = msg, sourceTag = "VOICE_CMD")
            }
            "MODE_ECO" -> LocalAssistantResult.HandledLocally(
                reply = "Local Mode active — zero internet used.",
                sourceTag = "VOICE_CMD",
                modeToggleCloud = false
            )
            "MODE_HYBRID" -> LocalAssistantResult.HandledLocally(
                reply = "Hybrid Online Mode active — Gemini available for open questions.",
                sourceTag = "VOICE_CMD",
                modeToggleCloud = true
            )
            "CLEAR_CHAT" -> LocalAssistantResult.HandledLocally(
                reply = "Local chat cleared.",
                sourceTag = "VOICE_CMD",
                clearChat = true
            )
            "CUSTOM_PROMPT" -> LocalAssistantResult.NeedsCloudBoost(
                promptToSend = cmd.payload.ifBlank { cmd.label },
                reason = "Voice shortcut \"${cmd.triggerPhrase}\""
            )
            else -> LocalAssistantResult.HandledLocally(
                reply = "Ran shortcut: ${cmd.label}",
                sourceTag = "VOICE_CMD"
            )
        }
    }

    private fun readBatteryStatus(): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt() else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return if (pct >= 0) {
            "Battery is at $pct%${if (charging) " (charging)" else ""}. Alpha local core uses minimal power."
        } else {
            "Battery level unavailable."
        }
    }

    fun parseReminderFromText(raw: String, defaultCategory: String? = null): ReminderEntity {
        val lower = raw.lowercase(Locale.getDefault())
        val repeatDaily = lower.contains("every day") || lower.contains("daily")
        val now = System.currentTimeMillis()
        var triggerAt = now + 30 * 60_000L

        val inRegex = Regex("in\\s+(\\d+)\\s*(min|minute|minutes|hr|hour|hours|sec|second|seconds)")
        val inMatch = inRegex.find(lower)
        if (inMatch != null) {
            val amount = inMatch.groupValues[1].toLongOrNull() ?: 15L
            val unit = inMatch.groupValues[2]
            triggerAt = when {
                unit.startsWith("sec") -> now + amount * 1_000L
                unit.startsWith("hr") || unit.startsWith("hour") -> now + amount * 3_600_000L
                else -> now + amount * 60_000L
            }
        } else {
            // Match "at 7:30 am", "for 7 am", "at 19:00", "7:30 pm"
            val atRegex = Regex("(?:at|for)?\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b|(?:at|for)\\s+(\\d{1,2})(?::(\\d{2}))?\\b")
            val atMatch = atRegex.find(lower)
            if (atMatch != null) {
                val hourRaw = atMatch.groupValues[1].ifEmpty { atMatch.groupValues[4] }
                val minRaw = atMatch.groupValues[2].ifEmpty { atMatch.groupValues[5] }
                val amPm = atMatch.groupValues[3]
                var hour = hourRaw.toIntOrNull() ?: 9
                val minute = minRaw.toIntOrNull() ?: 0
                if (amPm == "pm" && hour < 12) hour += 12
                if (amPm == "am" && hour == 12) hour = 0

                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
                    set(Calendar.MINUTE, minute.coerceIn(0, 59))
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (lower.contains("tomorrow") || cal.timeInMillis <= now) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                triggerAt = cal.timeInMillis
            } else if (lower.contains("tomorrow")) {
                val cal = Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 8)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                }
                triggerAt = cal.timeInMillis
            }
        }

        var title = raw
            .replace(Regex("(?i)^(please\\s+)?(remind me to|remind me|remember to|don't forget to|dont forget to|set an alarm for|set alarm for|set an alarm|set alarm|wake me up at|wake me at|set a reminder to|set a reminder for|set reminder to|set reminder for|add reminder to|add reminder|schedule)\\s*"), "")
            .replace(Regex("(?i)\\s*in\\s+\\d+\\s*(min|minute|minutes|hr|hour|hours|sec|second|seconds)\\b"), "")
            .replace(Regex("(?i)\\s*(?:at|for)?\\s*\\d{1,2}(:\\d{2})?\\s*(am|pm)\\b"), "")
            .replace(Regex("(?i)\\s*(?:at|for)\\s+\\d{1,2}(:\\d{2})?\\b"), "")
            .replace(Regex("(?i)\\b(tomorrow|every day|daily)\\b"), "")
            .trim()
            .trim(',', '.', ' ')

        if (title.isBlank()) {
            title = if (defaultCategory == "Alarm") "Alpha Alarm" else "Personal reminder"
        } else {
            title = title.replaceFirstChar { it.uppercaseChar() }
        }

        val category = defaultCategory ?: inferCategory(title)
        return ReminderEntity(
            title = title,
            category = category,
            triggerAtMillis = triggerAt,
            repeatDaily = repeatDaily
        )
    }

    private fun inferCategory(title: String): String {
        val l = title.lowercase(Locale.getDefault())
        return when {
            listOf("water", "med", "pill", "doctor", "walk", "gym", "workout", "sleep", "stretch", "vitamin").any { it in l } -> "Health"
            listOf("meeting", "call", "email", "report", "standup", "code", "deploy", "review", "work", "focus").any { it in l } -> "Work"
            listOf("buy", "grocer", "milk", "pick up", "package", "laundry", "clean", "shop").any { it in l } -> "Errands"
            listOf("bill", "pay", "rent", "bank", "tax", "transfer", "invoice").any { it in l } -> "Finance"
            else -> "Personal"
        }
    }

    private fun formatTime(millis: Long): String {
        val formatter = SimpleDateFormat("h:mm a, MMM d", Locale.getDefault())
        return formatter.format(Date(millis))
    }

    private fun extractMathExpression(text: String): String? {
        val stripped = text
            .replace("what is", "")
            .replace("calculate", "")
            .replace("compute", "")
            .replace("plus", "+")
            .replace("minus", "-")
            .replace("times", "*")
            .replace("divided by", "/")
            .trim()
        val regex = Regex("^[0-9.+\\-*/()\\s]+$")
        return if (regex.matches(stripped) && stripped.any { it in setOf('+', '-', '*', '/') }) {
            stripped
        } else {
            null
        }
    }

    private fun evaluateSimpleMath(expr: String): String? {
        return try {
            val result = object : Any() {
                var pos = -1
                var ch = 0
                fun nextChar() {
                    ch = if (++pos < expr.length) expr[pos].code else -1
                }
                fun eat(charToEat: Int): Boolean {
                    while (ch == ' '.code) nextChar()
                    if (ch == charToEat) {
                        nextChar()
                        return true
                    }
                    return false
                }
                fun parse(): Double {
                    nextChar()
                    val x = parseExpression()
                    if (pos < expr.length) throw IllegalArgumentException("Unexpected char")
                    return x
                }
                fun parseExpression(): Double {
                    var x = parseTerm()
                    while (true) {
                        when {
                            eat('+'.code) -> x += parseTerm()
                            eat('-'.code) -> x -= parseTerm()
                            else -> return x
                        }
                    }
                }
                fun parseTerm(): Double {
                    var x = parseFactor()
                    while (true) {
                        when {
                            eat('*'.code) -> x *= parseFactor()
                            eat('/'.code) -> x /= parseFactor()
                            else -> return x
                        }
                    }
                }
                fun parseFactor(): Double {
                    if (eat('+'.code)) return parseFactor()
                    if (eat('-'.code)) return -parseFactor()
                    val startPos = pos
                    val x: Double
                    if (eat('('.code)) {
                        x = parseExpression()
                        eat(')'.code)
                    } else if (ch in '0'.code..'9'.code || ch == '.'.code) {
                        while (ch in '0'.code..'9'.code || ch == '.'.code) nextChar()
                        x = expr.substring(startPos, pos).toDouble()
                    } else {
                        throw IllegalArgumentException("Unexpected")
                    }
                    return x
                }
            }.parse()

            if (result.isNaN() || result.isInfinite()) null
            else if (result % 1.0 == 0.0) result.toLong().toString()
            else String.format(Locale.US, "%.4f", result).trimEnd('0').trimEnd('.')
        } catch (_: Exception) {
            null
        }
    }
}
