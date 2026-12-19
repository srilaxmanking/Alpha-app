package com.example.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.util.Locale

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class ContactCandidate(
    val displayName: String,
    val phoneNumber: String
)

sealed interface ContactMatchResult {
    data object PermissionRequired : ContactMatchResult
    data class Found(val candidate: ContactCandidate) : ContactMatchResult
    data class MultipleMatches(val candidates: List<ContactCandidate>) : ContactMatchResult
    data object NotFound : ContactMatchResult
}

sealed interface CallLaunchResult {
    data class DirectCallStarted(val number: String) : CallLaunchResult
    data class DialerOpened(val number: String, val missingCallPermission: Boolean) : CallLaunchResult
    data object Failed : CallLaunchResult
}

object PhoneActionsBridge {

    private val APP_ALIASES: Map<String, List<String>> = mapOf(
        "browser" to listOf("chrome", "browser", "firefox", "edge", "samsung internet", "brave"),
        "internet" to listOf("chrome", "browser", "samsung internet"),
        "photos" to listOf("photos", "google photos", "gallery"),
        "gallery" to listOf("gallery", "photos", "google photos"),
        "messages" to listOf("messages", "messaging", "sms"),
        "text" to listOf("messages", "messaging"),
        "sms" to listOf("messages", "messaging"),
        "mail" to listOf("gmail", "mail", "outlook", "email"),
        "email" to listOf("gmail", "email", "outlook", "mail"),
        "music" to listOf("yt music", "youtube music", "spotify", "music", "apple music"),
        "maps" to listOf("maps", "google maps", "waze"),
        "phone" to listOf("phone", "dialer", "call"),
        "dialer" to listOf("phone", "dialer"),
        "play store" to listOf("google play store", "play store"),
        "store" to listOf("google play store", "play store"),
        "notes" to listOf("keep notes", "notes", "samsung notes", "google keep"),
        "calc" to listOf("calculator"),
        "yt" to listOf("youtube")
    )

    fun hasReadContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasCallPhonePermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun listLaunchableApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        val seenPackages = HashSet<String>()
        val results = mutableListOf<InstalledAppInfo>()
        for (info in resolveInfos) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == context.packageName) continue
            if (!seenPackages.add(pkg)) continue
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            if (label.isNotEmpty()) {
                results.add(InstalledAppInfo(label = label, packageName = pkg))
            }
        }
        return results.sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    fun findBestMatchingApp(context: Context, rawQuery: String): InstalledAppInfo? {
        val query = normalizeText(rawQuery)
        if (query.isEmpty()) return null

        val apps = listLaunchableApps(context)
        if (apps.isEmpty()) return null

        val candidateTerms = buildList {
            add(query)
            APP_ALIASES[query]?.forEach { add(it) }
        }

        var bestApp: InstalledAppInfo? = null
        var bestScore = 0

        for (app in apps) {
            val label = normalizeText(app.label)
            for ((idx, term) in candidateTerms.withIndex()) {
                val baseBonus = if (idx == 0) 20 else 0
                val score = when {
                    label == term -> 100 + baseBonus
                    label.startsWith(term) -> 85 + baseBonus
                    label.split(" ").any { it == term } -> 75 + baseBonus
                    label.contains(term) -> 60 + baseBonus
                    term.contains(label) && label.length >= 3 -> 50 + baseBonus
                    else -> 0
                }
                if (score > bestScore) {
                    bestScore = score
                    bestApp = app
                }
            }
        }

        return if (bestScore >= 50) bestApp else null
    }

    fun launchApp(context: Context, packageName: String): Boolean {
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return false
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun findContactPhoneNumber(context: Context, rawNameQuery: String): ContactMatchResult {
        if (!hasReadContactsPermission(context)) {
            return ContactMatchResult.PermissionRequired
        }

        val query = normalizeText(rawNameQuery)
        if (query.isEmpty()) return ContactMatchResult.NotFound

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY
        )

        val scoredMatches = linkedMapOf<String, Pair<Int, ContactCandidate>>()

        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC, ${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (nameCol < 0 || numberCol < 0) return@use

                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(nameCol)?.trim().orEmpty()
                    val number = cursor.getString(numberCol)?.trim().orEmpty()
                    if (displayName.isEmpty() || number.isEmpty()) continue

                    val normName = normalizeText(displayName)
                    val score = when {
                        normName == query -> 100
                        normName.startsWith(query) -> 85
                        normName.split(" ").any { it == query } -> 75
                        normName.contains(query) -> 60
                        else -> 0
                    }
                    if (score > 0) {
                        val key = normName
                        val existing = scoredMatches[key]
                        if (existing == null || score > existing.first) {
                            scoredMatches[key] = score to ContactCandidate(displayName, number)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            return ContactMatchResult.NotFound
        }

        if (scoredMatches.isEmpty()) return ContactMatchResult.NotFound

        val sorted = scoredMatches.values.sortedByDescending { it.first }
        val topScore = sorted.first().first
        val topMatches = sorted.filter { it.first == topScore }.map { it.second }

        return if (topMatches.size == 1 || topScore == 100) {
            ContactMatchResult.Found(topMatches.first())
        } else {
            ContactMatchResult.MultipleMatches(topMatches.take(4))
        }
    }

    fun placePhoneCall(
        context: Context,
        rawNumber: String,
        preferDirectCall: Boolean
    ): CallLaunchResult {
        val sanitized = sanitizePhoneNumber(rawNumber)
        if (sanitized.isEmpty()) return CallLaunchResult.Failed

        val uri = Uri.parse("tel:${Uri.encode(sanitized)}")
        if (preferDirectCall && hasCallPhonePermission(context)) {
            val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            if (launchIntentSafely(context, callIntent)) {
                return CallLaunchResult.DirectCallStarted(sanitized)
            }
        }

        val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return if (launchIntentSafely(context, dialIntent)) {
            CallLaunchResult.DialerOpened(
                number = sanitized,
                missingCallPermission = preferDirectCall && !hasCallPhonePermission(context)
            )
        } else {
            CallLaunchResult.Failed
        }
    }

    fun openPhoneDialer(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_DIAL).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return launchIntentSafely(context, intent)
    }

    fun looksLikePhoneNumber(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return false
        val digits = trimmed.count { it.isDigit() }
        val invalidChars = trimmed.count { !it.isDigit() && it !in setOf('+', '-', ' ', '(', ')', '*', '#') }
        return digits >= 3 && invalidChars == 0
    }

    private fun sanitizePhoneNumber(input: String): String {
        val trimmed = input.trim()
        val builder = StringBuilder()
        trimmed.forEachIndexed { index, ch ->
            when {
                ch.isDigit() || ch == '*' || ch == '#' -> builder.append(ch)
                ch == '+' && index == 0 -> builder.append(ch)
            }
        }
        return builder.toString()
    }

    private fun normalizeText(input: String): String {
        return input.lowercase(Locale.getDefault())
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun launchIntentSafely(context: Context, intent: Intent): Boolean {
        return try {
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
