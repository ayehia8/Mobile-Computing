package com.example.scoresapp.agent

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val INPUT_PATTERNS = listOf(
    "yyyy-MM-dd'T'HH:mm",
    "yyyy-MM-dd HH:mm",
    "yyyy-MM-dd"
)

/** Parses a local date/time written by the model, for example 2026-12-11T20:00. */
internal fun parseKickoff(text: String): Long? {
    val cleaned = text.trim().replace("\"", "")
    if (cleaned.isEmpty()) return null
    cleaned.toLongOrNull()?.let { return it }
    for (pattern in INPUT_PATTERNS) {
        try {
            val formatter = SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
            val date = formatter.parse(cleaned) ?: continue
            return date.time
        } catch (_: ParseException) {
            // Try the next pattern.
        }
    }
    return null
}

/** Short local date/time used in tool results and in the prompt. */
internal fun formatPromptTime(epochMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).format(Date(epochMillis))
