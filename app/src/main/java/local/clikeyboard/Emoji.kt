package local.clikeyboard

import java.io.InputStream

/** Emoji with their names, from emoji.txt: the emoji, a tab, then words to search for. */
class Emoji(from: InputStream, canDraw: (String) -> Boolean = { true }) {
    private val all = from.bufferedReader().useLines { l -> l.map { it.substringBefore('\t') to it.substringAfter('\t') }.filter { canDraw(it.first) }.toList() }
    val list = all.map { it.first }
    /** Emoji whose names have every word, or the start of it. Better matches come first. */
    fun find(q: String): List<String> {
        val want = q.lowercase().split(' ').filter { it.isNotEmpty() }
        if (want.isEmpty()) return emptyList()
        return all.mapNotNull { (e, names) ->
            val have = names.split(' ')
            var score = 0
            for (w in want) score += when { have[0] == w -> 0; w in have -> 1 + have.indexOf(w).coerceAtMost(20); have.any { it.startsWith(w) } -> 40; w.any { it > '\u2fff' } && w in names -> 30; else -> return@mapNotNull null }
            e to score
        }.sortedBy { it.second }.map { it.first }
    }
    companion object {
        /** The pictures of pictures.txt, each with its name. A blank line ends one.
         *  Chat apps cut off spaces at the start of a message, so a first line that starts with some gets a character of no width before them. */
        fun pictures(from: InputStream): List<Pair<String, String>> = from.bufferedReader().use { it.readText() }.trim('\n').split("\n\n").map { it.substringBefore('\n').removePrefix("# ") to it.substringAfter('\n').let { p -> if (p[0].isWhitespace()) "\u200b" + p else p } }
        val KAOMOJI = listOf("(^_^)", "(^^)", "(^o^)", "(≧▽≦)", "(*^▽^*)", "ヽ(´▽`)/", "\\(^o^)/", "(´∀｀)", "( ´ ▽ ` )", "(◕‿◕)", "(｡•̀ᴗ-)✧", "(^_-)", "(・∀・)", "(*´ω｀*)", "(´・ω・`)", "( ˘ω˘ )", "(；ω；)", "(T_T)", "(;_;)", "(╥﹏╥)",
            "orz", "m(_ _)m", "(>_<)", "(-_-)", "(-_-;)", "(^_^;)", "(；・∀・)", "(°_°)", "(・_・)", "(o_O)", "(⊙_⊙)", "Σ(ﾟДﾟ)", "(#ﾟДﾟ)", "(╬ Ò﹏Ó)", "(╯°□°)╯︵ ┻━┻", "┬─┬ノ( º _ ºノ)", "¯\\_(ツ)_/¯", "(ง'̀-'́)ง", "(ᵔᴥᵔ)", "ʕ•ᴥ•ʔ", "(=^・ω・^=)", "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧", "(⌐■_■)", "(・・?", "( ・∇・)", "(´-ω-`)", "_(:3」∠)_", "♪(´▽｀)", "(*_*)", "(+_+)", "zzz(-_-)")
    }
}
