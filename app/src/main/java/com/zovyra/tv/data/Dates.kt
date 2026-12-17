package com.zovyra.tv.data

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale

/**
 * The dates a page prints, read back into a moment.
 *
 * Two shapes turn up: the machine one an episode page puts in its own metadata
 * («2026-12-15T00:00:11+00:00»), and the line a listing prints for a person
 * («الخميس 17 ديسمبر 2026 - 12:01 صباحا»). Anything else is 0, which means the
 * page did not say, and nothing is invented from it.
 */
object Dates {

    private val MONTHS = mapOf(
        "يناير" to 1, "فبراير" to 2, "مارس" to 3,
        "ابريل" to 4, "أبريل" to 4, "ابريل" to 4,
        "مايو" to 5, "يونيو" to 6, "يوليو" to 7,
        "اغسطس" to 8, "أغسطس" to 8, "اغسطس" to 8,
        "سبتمبر" to 9, "اكتوبر" to 10, "أكتوبر" to 10,
        "نوفمبر" to 11, "ديسمبر" to 12
    )

    private val MACHINE = Regex("""(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})""")
    private val ARABIC = Regex("""(\d{1,2})\s+(\S+)\s+(\d{4})""")
    private val NUMERIC = Regex("""(\d{1,2})-(\d{1,2})-(\d{4})""")
    private val CLOCK = Regex("""(\d{1,2}):(\d{2})\s*(صباحا|صباحاً|مساء|مساءاً|مساءً)""")

    fun parse(text: String): Long {
        if (text.isBlank()) return 0L
        MACHINE.find(text)?.let { m ->
            val g = m.groupValues
            return at(g[1].toInt(), g[2].toInt(), g[3].toInt(), g[4].toInt(), g[5].toInt())
        }
        val clock = CLOCK.find(text)
        var hour = clock?.groupValues?.get(1)?.toIntOrNull() ?: 12
        val minute = clock?.groupValues?.get(2)?.toIntOrNull() ?: 0
        if (clock != null) {
            val evening = clock.groupValues[3].startsWith("مساء")
            if (evening && hour < 12) hour += 12
            if (!evening && hour == 12) hour = 0
        }
        ARABIC.find(text)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val month = MONTHS[m.groupValues[2].trim()] ?: return@let
            val year = m.groupValues[3].toIntOrNull() ?: return@let
            return at(year, month, day, hour, minute)
        }
        NUMERIC.find(text)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val month = m.groupValues[2].toIntOrNull() ?: return@let
            val year = m.groupValues[3].toIntOrNull() ?: return@let
            return at(year, month, day, hour, minute)
        }
        return 0L
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        if (year !in 1900..2100 || month !in 1..12 || day !in 1..31) return 0L
        val c = GregorianCalendar.getInstance()
        c.clear()
        c.set(year, month - 1, day, hour.coerceIn(0, 23), minute.coerceIn(0, 59), 0)
        return c.timeInMillis
    }

    /** A short Arabic date, for the one place the app ever names a day. */
    fun short(millis: Long): String {
        if (millis <= 0L) return ""
        val c = Calendar.getInstance(Locale.ROOT)
        c.timeInMillis = millis
        return "${c.get(Calendar.DAY_OF_MONTH)}-${c.get(Calendar.MONTH) + 1}-${c.get(Calendar.YEAR)}"
    }
}
