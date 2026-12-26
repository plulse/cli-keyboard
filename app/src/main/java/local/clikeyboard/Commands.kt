package local.clikeyboard

import java.time.LocalDate
import java.time.LocalTime
import java.util.Base64
import java.util.UUID

/** The command line in the keyboard: each command gives text to put in the app. */
object Commands {
    const val HELP = "sums, 12 ft m, 2400x1200x6, 200pfc 6m, tap m12, bolt m12, date, time, uuid, rand 100, upper, lower, title, rev, len, wide, half, kata, b64, unb64, hex, bin"

    /** The answer to a sum, a conversion, a weight or a thread, or null. */
    fun units(q: String): String? {
        val s = q.trim(); if (s.isEmpty()) return null
        val name = s.substringBefore(' ').lowercase(); val rest = s.substringAfter(' ', "")
        when (name) { "weight" -> return Plate.weigh(rest) ?: Sections.weigh(rest); "tap" -> return Bolts.tap(rest); "bolt" -> return Bolts.bolt(rest) }
        // A section that can't be read yet is not a size to convert.
        if (section.containsMatchIn(s)) return Sections.weigh(s)
        return Units.convert(s) ?: Sections.weigh(s) ?: Plate.weigh(s) ?: (if (Calc.looksLikeSum(s)) Calc.eval(s) else null) ?: Units.common(s).firstOrNull()?.substringAfter("= ")
    }

    private val section = Regex("\\d ?(?:ub|uc|pfc|shs|rhs|chs|ea|ua)(?![a-z])", RegexOption.IGNORE_CASE)
    /** An answer that only says what else to type, so it is shown but never put in the text. */
    fun isHint(a: String) = a.startsWith("There is no ") || " comes in " in a || " don't measure " in a

    fun run(q: String): String? {
        val s = q.trim(); if (s.isEmpty()) return null
        val name = s.substringBefore(' ').lowercase(); val rest = s.substringAfter(' ', "")
        if (rest.isEmpty()) when (name) {
            "help", "?" -> return HELP
            "date" -> return LocalDate.now().toString()
            "time" -> return LocalTime.now().let { "%d:%02d".format(it.hour, it.minute) }
            "uuid" -> return UUID.randomUUID().toString()
            "rand" -> return (1..100).random().toString()
        } else when (name) {
            "rand" -> rest.toIntOrNull()?.let { if (it > 0) return (1..it).random().toString() }
            "upper" -> return rest.uppercase()
            "lower" -> return rest.lowercase()
            "title" -> return rest.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            "rev" -> return rest.reversed()
            "len" -> return rest.length.toString()
            "wide" -> return Kana.wide(rest)
            "half" -> return Kana.half(rest)
            "kata" -> return Kana.katakana(rest)
            "b64" -> return Base64.getEncoder().encodeToString(rest.toByteArray())
            "unb64" -> return runCatching { String(Base64.getDecoder().decode(rest.trim())) }.getOrNull()
            "hex" -> rest.toLongOrNull()?.let { return "0x" + it.toString(16) }
            "bin" -> rest.toLongOrNull()?.let { return "0b" + it.toString(2) }
        }
        return units(s)
    }
}
