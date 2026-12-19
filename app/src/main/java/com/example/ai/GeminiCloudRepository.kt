package com.example.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ReminderEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "GeminiCloudRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed interface CloudStreamEvent {
    data class Chunk(val accumulatedText: String) : CloudStreamEvent
    data class Complete(val fullText: String) : CloudStreamEvent
}

class GeminiCloudRepository(private val context: Context) {

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemContextText: String
    ): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
                maxOutputTokens = 2048
            },
            systemInstruction = content {
                text(systemContextText)
            }
        )

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun buildSystemPrompt(
        personalName: String,
        activeReminders: List<ReminderEntity>
    ): String {
        val formatter = SimpleDateFormat("EEE, MMM d h:mm a", Locale.getDefault())
        val reminderSummary = if (activeReminders.isEmpty()) {
            "None scheduled right now."
        } else {
            activeReminders.take(5).joinToString("; ") {
                "${it.title} (${it.category}, ${formatter.format(Date(it.triggerAtMillis))})"
            }
        }
        return """
            You are Alpha, a concise, private, power-efficient personal AI assistant on Android.
            Address the user warmly when appropriate (User name: $personalName).
            Keep responses crisp, practical, and easy to scan on a phone screen (no fluff).
            Active upcoming personal reminders: $reminderSummary
            Current device local time: ${formatter.format(Date())}.
            If the user asks to set a reminder and it reached cloud mode, remind them they can also say "Remind me to <task> in <N> minutes" offline anytime.
        """.trimIndent()
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    fun streamPersonalReply(
        prompt: String,
        personalName: String,
        recentHistory: List<ChatMessageEntity>,
        activeReminders: List<ReminderEntity>
    ): Flow<CloudStreamEvent> = flow {
        val systemText = buildSystemPrompt(personalName, activeReminders)
        val primaryModel = createModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemContextText = systemText
        )
        val fallbackModel = createModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemContextText = systemText
        )

        val historyContents = recentHistory
            .filter { it.source != "ERROR" && it.text.isNotBlank() }
            .takeLast(6)
            .map { msg ->
                val role = if (msg.role == "user") "user" else "model"
                content(role) { text(msg.text) }
            }

        suspend fun collectFromModel(model: GenerativeModel): String {
            val accumulated = StringBuilder()
            val chat = model.startChat(history = historyContents)
            chat.sendMessageStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(CloudStreamEvent.Chunk(accumulated.toString()))
                }
            }
            return accumulated.toString()
        }

        val fullText = try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                collectFromModel(primaryModel)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                collectFromModel(fallbackModel)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                collectFromModel(fallbackModel)
            }
        }

        if (fullText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }
        emit(CloudStreamEvent.Complete(fullText))
    }

    suspend fun generateQuickOneShot(
        prompt: String,
        personalName: String,
        activeReminders: List<ReminderEntity>
    ): String {
        val systemText = buildSystemPrompt(personalName, activeReminders)
        val primaryModel = createModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemContextText = systemText
        )
        val fallbackModel = createModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemContextText = systemText
        )

        val responseText = try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                primaryModel.generateContent(prompt).text.orEmpty()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "One-shot primary timed out; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                fallbackModel.generateContent(prompt).text.orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "One-shot primary hit transient error; falling back", e)
            withTimeout(FALLBACK_TIMEOUT_MS) {
                fallbackModel.generateContent(prompt).text.orEmpty()
            }
        }

        if (responseText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }
        return responseText
    }
}
