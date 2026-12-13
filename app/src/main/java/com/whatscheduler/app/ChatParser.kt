package com.whatscheduler.app

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.regex.Pattern

data class ChatMessage(
    val timestamp: String,
    val sender: String,
    val message: String,
    val lineIndex: Int
)

data class SuggestedAppointment(
    val message: ChatMessage,
    val detectedMillis: Long?,
    val detectedLabel: String
)

object ChatParser {
    // Common WhatsApp export patterns
    private val linePatterns = listOf(
        // 12/31/24, 10:15 PM - Sender: Message  (US)
        Pattern.compile("^(\\d{1,2}/\\d{1,2}/\\d{2,4},\\s*\\d{1,2}:\\d{2}(?:\\s*[APap][Mm])?)\\s*-\\s*([^:]+):\\s(.*)$"),
        // [12/31/24, 10:15:32 PM] Sender: Message (iOS)
        Pattern.compile("^\\[(\\d{1,2}/\\d{1,2}/\\d{2,4},\\s*\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[APap][Mm])?)\\]\\s*([^:]+):\\s(.*)$"),
        // 31/12/2024, 22:15 - Sender: Message (24h)
        Pattern.compile("^(\\d{1,2}/\\d{1,2}/\\d{2,4},\\s*\\d{1,2}:\\d{2})\\s*-\\s*([^:]+):\\s(.*)$")
    )

    fun parse(text: String): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        val lines = text.lines()
        var current: ChatMessage? = null
        for ((i, raw) in lines.withIndex()) {
            val line = raw.replace("\u200E", "").replace("\u200F", "").replace("\uFEFF", "").trimEnd()
            val matched = matchLine(line)
            if (matched != null) {
                current?.let { result.add(it) }
                current = matched.copy(lineIndex = i)
            } else if (current != null && line.isNotBlank()) {
                // continuation of previous message
                current = current!!.copy(message = current!!.message + "\n" + line)
            }
        }
        current?.let { result.add(it) }
        return result
    }

    private fun matchLine(line: String): ChatMessage? {
        for (p in linePatterns) {
            val m = p.matcher(line)
            if (m.matches()) {
                return ChatMessage(
                    timestamp = m.group(1)?.trim().orEmpty(),
                    sender = m.group(2)?.trim().orEmpty(),
                    message = m.group(3)?.trim().orEmpty(),
                    lineIndex = 0
                )
            }
        }
        return null
    }

    fun uniqueSenders(messages: List<ChatMessage>): List<String> {
        return messages.map { it.sender }.filter { it.isNotBlank() }.distinct().sorted()
    }

    fun filterBySenders(messages: List<ChatMessage>, selected: Set<String>): List<ChatMessage> {
        if (selected.isEmpty()) return messages
        return messages.filter { msg -> selected.any { sel -> msg.sender.contains(sel, ignoreCase = true) || sel.contains(msg.sender, ignoreCase = true) } }
    }

    fun suggestAppointments(messages: List<ChatMessage>): List<SuggestedAppointment> {
        return messages.map { msg ->
            val detected = detectDateTime(msg.message, msg.timestamp)
            SuggestedAppointment(msg, detected?.first, detected?.second ?: "")
        }
    }

    // Returns (epochMillis, label) or null
    fun detectDateTime(message: String, msgTimestamp: String): Pair<Long, String>? {
        val zone = ZoneId.systemDefault()
        val text = message.lowercase(Locale.getDefault())

        // 1) explicit date+time like 2024-05-10 14:30 or 10/05/2024 14:30
        val explicitPatterns = listOf(
            "d/M/yyyy HH:mm" to Pattern.compile("(\\d{1,2}/\\d{1,2}/\\d{4})\\s+(\\d{1,2}:\\d{2})"),
            "d/M/yy HH:mm" to Pattern.compile("(\\d{1,2}/\\d{1,2}/\\d{2})\\s+(\\d{1,2}:\\d{2})"),
            "yyyy-M-d HH:mm" to Pattern.compile("(\\d{4}-\\d{1,2}-\\d{1,2})\\s+(\\d{1,2}:\\d{2})")
        )
        for ((fmt, pat) in explicitPatterns) {
            val m = pat.matcher(message)
            if (m.find()) {
                try {
                    val dt = LocalDateTime.parse(m.group(1) + " " + m.group(2), DateTimeFormatter.ofPattern(fmt))
                    return dt.atZone(zone).toInstant().toEpochMilli() to dt.toString().replace('T', ' ')
                } catch (_: Exception) {}
            }
        }

        // 2) time only (e.g. "الساعة 5", "الساعة 5:30", "at 5pm", "5:30 pm", "الساعة 17:00")
        val time = detectTimeOfDay(text) ?: return null

        // 3) day of week in Arabic or English
        val dayOfWeek = detectDayOfWeek(text)
        val baseDate = parseMessageDate(msgTimestamp) ?: LocalDate.now()
        val targetDate = if (dayOfWeek != null) {
            // next occurrence of that day on/after baseDate
            var d = baseDate
            var guard = 0
            while (d.dayOfWeek.value % 7 != dayOfWeek % 7 && guard < 8) { d = d.plusDays(1); guard++ }
            d
        } else {
            // If message contains "بكرة"/"tomorrow"
            when {
                text.contains("بكره") || text.contains("بكرة") || text.contains("tomorrow") -> baseDate.plusDays(1)
                text.contains("بعد بكره") || text.contains("بعد بكرة") || text.contains("day after") -> baseDate.plusDays(2)
                else -> baseDate
            }
        }

        val dt = LocalDateTime.of(targetDate, time)
        return dt.atZone(zone).toInstant().toEpochMilli() to "${targetDate.dayOfWeek} ${time}"
    }

    private fun detectTimeOfDay(text: String): LocalTime? {
        // "5:30 pm" / "5 pm" / "at 5:30"
        val ampm = Pattern.compile("(?:الساعة\\s*)?(\\d{1,2})(?::(\\d{2}))?\\s*(صباحا|صباحاً|مساء|مساءً|م|am|pm)", Pattern.CASE_INSENSITIVE)
        val m1 = ampm.matcher(text)
        if (m1.find()) {
            var hour = m1.group(1)!!.toInt()
            val min = m1.group(2)?.toInt() ?: 0
            val marker = m1.group(3)!!.lowercase()
            val isPm = marker.contains("مسا") || marker == "pm" || marker == "م"
            val isAm = marker.contains("صبا") || marker == "am"
            if (isPm && hour < 12) hour += 12
            if (isAm && hour == 12) hour = 0
            if (hour in 0..23 && min in 0..59) return LocalTime.of(hour, min)
        }

        // "الساعة 17:00" or "الساعة 5"
        val ar = Pattern.compile("الساعة\\s*(\\d{1,2})(?::(\\d{2}))?")
        val m2 = ar.matcher(text)
        if (m2.find()) {
            val hour = m2.group(1)!!.toInt()
            val min = m2.group(2)?.toInt() ?: 0
            if (hour in 0..23 && min in 0..59) return LocalTime.of(hour, min)
        }

        // "at 14:00"
        val at24 = Pattern.compile("(?:at|@)\\s*(\\d{1,2}):(\\d{2})", Pattern.CASE_INSENSITIVE)
        val m3 = at24.matcher(text)
        if (m3.find()) {
            val hour = m3.group(1)!!.toInt()
            val min = m3.group(2)!!.toInt()
            if (hour in 0..23 && min in 0..59) return LocalTime.of(hour, min)
        }
        return null
    }

    // Returns day index where Monday=1..Sunday=7 (java.time DayOfWeek.value)
    private fun detectDayOfWeek(text: String): Int? {
        val map = listOf(
            "الاثنين" to 1, "الإثنين" to 1, "اتنين" to 1, "monday" to 1, "mon" to 1,
            "الثلاثاء" to 2, "التلات" to 2, "تلات" to 2, "tuesday" to 2, "tue" to 2,
            "الاربعاء" to 3, "الأربعاء" to 3, "الاربع" to 3, "الأربع" to 3, "wednesday" to 3, "wed" to 3,
            "الخميس" to 4, "thursday" to 4, "thu" to 4,
            "الجمعة" to 5, "جمعه" to 5, "friday" to 5, "fri" to 5,
            "السبت" to 6, "saturday" to 6, "sat" to 6,
            "الاحد" to 7, "الأحد" to 7, "حد" to 7, "sunday" to 7, "sun" to 7
        )
        for ((k, v) in map) {
            if (text.contains(k)) return v
        }
        return null
    }

    private fun parseMessageDate(ts: String): LocalDate? {
        val fmts = listOf("M/d/yy, h:mm a", "M/d/yyyy, h:mm a", "d/M/yy, h:mm a", "d/M/yyyy, h:mm a",
            "M/d/yy, HH:mm", "d/M/yyyy, HH:mm", "d/M/yy, HH:mm", "M/d/yyyy, HH:mm",
            "M/d/yy, h:mm:ss a", "d/M/yyyy, h:mm:ss a")
        for (f in fmts) {
            try {
                val dt = LocalDateTime.parse(ts.trim(), DateTimeFormatter.ofPattern(f, Locale.ENGLISH))
                return dt.toLocalDate()
            } catch (_: Exception) {}
        }
        // try date only
        val dateOnly = listOf("M/d/yy", "d/M/yyyy", "d/M/yy", "yyyy-M-d")
        for (f in dateOnly) {
            try {
                return LocalDate.parse(ts.trim().split(",")[0].trim(), DateTimeFormatter.ofPattern(f, Locale.ENGLISH))
            } catch (_: Exception) {}
        }
        return null
    }
}
