package local.clikeyboard

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Something the prompt line can put in the text. [used] is how many letters it covers of what was typed. [typed] is what the engine was given. */
class Cand(val text: String, val reading: String, val used: Int = reading.length, val id: Int = -1, val typed: String? = null)

/** Turns kana into kanji. */
interface Engine {
    fun convert(reading: String): List<Cand>
    /** The other way: a short text with kanji as kana, a few words at a time, or null. */
    fun reading(text: String): List<String>? = null
    fun chosen(c: Cand) {}
    fun save() {}
    fun forgetAll() {}
}

/** Kana rules: flicks, repeated taps, small and voiced kana, and the plain candidates that need no dictionary. */
object Kana {
    /** Tap, left, up, right, down. */
    val flick: Map<Char, String> = listOf("あいうえお", "かきくけこ", "さしすせそ", "たちつてと", "なにぬねの", "はひふへほ", "まみむめも", "や（ゆ）よ", "らりるれろ", "わをんー〜", "、。？！…").associateBy { it[0] }

    /** What repeated taps go through. */
    private val taps: Map<Char, String> = listOf("あいうえおぁぃぅぇぉ", "かきくけこ", "さしすせそ", "たちつてとっ", "なにぬねの", "はひふへほ", "まみむめも", "やゆよゃゅょ", "らりるれろ", "わをんゎー", "、。？！").associateBy { it[0] }
    fun again(key: Char, last: Char): Char { val s = taps[key] ?: return key; val i = s.indexOf(last); return if (i < 0) key else s[(i + 1) % s.length] }

    private val turns = listOf("あぁ", "いぃ", "うぅゔ", "えぇ", "おぉ", "かが", "きぎ", "くぐ", "けげ", "こご", "さざ", "しじ", "すず", "せぜ", "そぞ", "ただ", "ちぢ", "つっづ", "てで", "とど",
        "はばぱ", "ひびぴ", "ふぶぷ", "へべぺ", "ほぼぽ", "やゃ", "ゆゅ", "よょ", "わゎ")
    private val turn: Map<Char, Char> = turns.flatMap { s -> s.mapIndexed { i, c -> c to s[(i + 1) % s.length] } }.toMap()
    /** The 小゛゜ key: the next form of a kana, or the same kana if it has only one. */
    fun turn(c: Char): Char = turn[c] ?: c

    private val first: Map<Char, Char> = turns.flatMap { s -> s.map { it to s[0] } }.toMap()
    /** Without small and voiced kana: きょう as きよう, and がっこう as かつこう. */
    fun plain(s: String) = String(CharArray(s.length) { first[s[it]] ?: s[it] })

    fun katakana(s: String) = String(CharArray(s.length) { val c = s[it]; if (c in 'ぁ'..'ゖ') c + 0x60 else c })

    private const val FULL = "。「」、・ヲァィゥェォャュョッーアイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワン゛゜"
    private const val VOICED = "ガギグゲゴザジズゼゾダヂヅデドバビブベボヴ"
    private const val UNVOICED = "カキクケコサシスセソタチツテトハヒフヘホウ"
    /** Half-width katakana, letters, numbers and signs. */
    fun half(s: String): String = buildString {
        for (c in katakana(s)) {
            var k = c; var mark = ""
            VOICED.indexOf(c).let { if (it >= 0) { k = UNVOICED[it]; mark = "ﾞ" } }
            "パピプペポ".indexOf(c).let { if (it >= 0) { k = "ハヒフヘホ"[it]; mark = "ﾟ" } }
            val i = FULL.indexOf(k)
            append(when { i >= 0 -> '｡' + i; k in '！'..'～' -> k - 0xFEE0; k == '　' -> ' '; k == '〜' -> '~'; else -> k }).append(mark)
        }
    }
    /** Full-width letters, numbers and signs. */
    fun wide(s: String) = String(CharArray(s.length) { val c = s[it]; if (c in '!'..'~') c + 0xFEE0 else if (c == ' ') '　' else c })

    private val days = mapOf("きょう" to 0L, "ほんじつ" to 0L, "あした" to 1L, "あす" to 1L, "あさって" to 2L, "きのう" to -1L, "おととい" to -2L)
    /** Dates and times for words such as きょう and いま. */
    fun dates(reading: String, today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()): List<String> {
        if (reading == "いま" || reading == "じこく") return listOf("%d:%02d".format(now.hour, now.minute), "%d時%d分".format(now.hour, now.minute), "%s%d時%d分".format(if (now.hour < 12) "午前" else "午後", now.hour % 12, now.minute))
        val d = when (reading) {
            "ことし" -> return listOf("${today.year}年", era(today))
            "こんげつ" -> return listOf("${today.monthValue}月")
            else -> today.plusDays(days[reading] ?: return emptyList())
        }
        val day = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.JAPANESE)
        return listOf("${d.monthValue}月${d.dayOfMonth}日", "${d.monthValue}月${d.dayOfMonth}日($day)", "${d.year}年${d.monthValue}月${d.dayOfMonth}日", d.format(DateTimeFormatter.ofPattern("yyyy/MM/dd")), "${era(d)}${d.monthValue}月${d.dayOfMonth}日", "${day}曜日")
    }
    private fun era(d: LocalDate) = "令和${d.year - 2018}年"

    /** Everything on offer for a reading: the engine's choices, then dates, then the kana itself in each width. */
    fun candidates(reading: String, engine: Engine?): List<Cand> {
        if (reading.isEmpty()) return emptyList()
        val out = LinkedHashMap<String, Cand>()
        fun add(c: Cand) { out.putIfAbsent(c.text, c) }
        val smart = engine?.convert(reading).orEmpty()
        smart.take(3).forEach(::add)
        dates(reading).forEach { add(Cand(it, reading)) }
        smart.drop(3).forEach(::add)
        for (t in listOf(reading, katakana(reading), wide(reading), half(reading))) add(Cand(t, reading))
        return out.values.toList()
    }
}
