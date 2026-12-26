package local.clikeyboard

import java.text.Normalizer
import kotlin.math.abs

/** Turns text with kanji into its reading. The engine reads it, and this keeps everything but the kanji as it was written. No Android in this file. */
object Furigana {
    /** A piece of the text. [reading] is only there for kanji. */
    data class Piece(val text: String, val reading: String? = null)

    private fun han(c: Int) = Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN || c == '〆'.code
    fun has(s: String) = s.codePoints().anyMatch(::han)

    /** The pieces of [text]. [ask] gives the engine's reading of a short text in kana, cut between words, or null. */
    fun read(text: String, ask: (String) -> List<String>?): List<Piece> = sentences(text).flatMap { days(it) }.flatMap { if (it.reading == null && has(it.text)) sentence(it.text, ask) else listOf(it) }
    fun plain(l: List<Piece>) = l.joinToString("") { it.reading ?: it.text }

    /** The engine reads 26日 as 2 and 6日, so days of two numbers are read here. */
    private fun days(s: String): List<Piece> {
        val out = ArrayList<Piece>(); var at = 0
        for (m in day.findAll(s)) {
            if (m.range.first > at) out += Piece(s.substring(at, m.range.first))
            val n = m.groupValues[1]; out += Piece(m.value, odd[n.toInt()] ?: "${n}にち"); at = m.range.last + 1
        }
        if (at < s.length) out += Piece(s.substring(at))
        return out
    }
    private val day = Regex("(?<![0-9０-９.,])([0-9０-９]{2})日(?!本)")
    private val odd = mapOf(10 to "とおか", 14 to "じゅうよっか", 20 to "はつか", 24 to "にじゅうよっか")

    private fun sentence(s: String, ask: (String) -> List<String>?): List<Piece> {
        val r = ask(s) ?: return listOf(Piece(s))
        fit(s, r)?.let { return it }
        // The engine also reads foreign words and signs, such as "iPhone". Those stay as they are, so only the rest is asked about.
        val parts = foreign.split(s).filter { it.isNotEmpty() }
        if (parts.size > 1) return parts.flatMap { p -> if (has(p)) ask(p)?.let { fit(p, it) ?: listOf(Piece(p, it.joinToString(""))) } ?: listOf(Piece(p)) else listOf(Piece(p)) }
        return listOf(Piece(s, r.joinToString("")))
    }
    private val foreign = Regex("(?<=[^0-9０-９\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー〆])(?=[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}〆])|(?<=[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー〆])(?=[^0-9０-９\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー〆])")

    /** The engine gives up on long texts and on line breaks. */
    private fun sentences(text: String): List<String> {
        val out = ArrayList<String>(); val now = StringBuilder()
        fun end() { if (now.isNotEmpty()) out += now.toString(); now.clear() }
        for (c in text) {
            if (c.isISOControl()) { end(); out += c.toString(); continue }
            now.append(c)
            if (c in "。！？!?" || now.length >= 40 && c in "、, 　" || now.length >= 60 && c in 'ぁ'..'ん' || now.length >= 80 && !c.isHighSurrogate()) end()
        }
        end(); return out
    }

    /** One way of writing for all widths and both kinds of kana, to compare by. */
    private fun same(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase().map { if (it in 'ァ'..'ヶ') it - 0x60 else it }.joinToString("")

    /** Shares the reading out over the kanji, by matching the kana around them. Null if it doesn't match. */
    private fun fit(s: String, reading: List<String>): List<Piece>? = reading.map(::same).let { fit(split(s, false), it) ?: fit(split(s, true), it) }

    /** Kanji and what is between them, in turn. In 一ヶ月 the ヶ belongs to the kanji, and in 2人 the number may as well. */
    private fun split(s: String, numbers: Boolean): List<Piece> {
        val run = if (numbers) Regex("[0-9０-９]*[\\p{IsHan}〆][\\p{IsHan}〆ヶヵ0-9０-９]*") else Regex("[\\p{IsHan}〆](?:[ヶヵ]?[\\p{IsHan}〆])*|(?<=[0-9０-９])[ヶヵ][\\p{IsHan}]+")
        val out = ArrayList<Piece>(); var at = 0
        for (m in run.findAll(s)) { if (m.range.first > at) out += Piece(s.substring(at, m.range.first)); out += Piece(m.value, ""); at = m.range.last + 1 }
        if (at < s.length) out += Piece(s.substring(at))
        return out
    }
    private fun fit(l: List<Piece>, words: List<String>): List<Piece>? {
        val r = words.joinToString(""); val cuts = words.runningFold(0) { n, w -> n + w.length }
        // Of all the ways that match, take the one closest to two kana for each kanji, with few cuts between words inside one. So 母は元気 is はは, は, げんき.
        val known = HashMap<Pair<Int, Int>, Pair<Int, Int>?>()
        /** From piece [i] and place [at]: how far off the best way is, and where its first piece ends. */
        fun best(i: Int, at: Int): Pair<Int, Int>? = if (i == l.size) (if (at == r.length) 0 to at else null) else known.getOrPut(i to at) {
            val p = l[i]
            if (p.reading == null) { val t = same(p.text); if (r.startsWith(t, at)) best(i + 1, at + t.length)?.let { it.first to at + t.length } else null }
            else { val n = p.text.codePointCount(0, p.text.length) * 2; (at + 1..r.length).mapNotNull { e -> best(i + 1, e)?.let { it.first + abs(e - at - n) + cuts.count { c -> c > at && c < e } to e } }.minByOrNull { it.first } }
        }
        var at = 0
        return l.mapIndexed { i, p -> val e = (best(i, at) ?: return null).second; (if (p.reading == null) p else Piece(p.text, r.substring(at, e))).also { at = e } }
    }
}
