package local.clikeyboard

/** What a key does. */
enum class Do { TEXT, KANA, TURN, SHIFT, DEL, SYM, ABC, TAB, SPACE, ENTER, LEFT, RIGHT, UP, DOWN, ESC, CTRL, EMOJI }

/** A key. [x] and [w] are in pixels of a 1080 wide screen. [flick] is left, up, right, down; English keys only use down. */
class Key(val act: Do, val label: String, val w: Float, val flick: String = "", val small: String = "") {
    var x = 0f; var row = 0
    val control get() = act != Do.TEXT && act != Do.KANA
    /** The symbol for a swipe down. */
    val below: String get() = small
}

class Layout(rows: List<List<Key>>) {
    val rows = rows.size
    val keys: List<Key> = rows.flatMapIndexed { r, ks -> var x = 0f; ks.onEach { it.x = x; it.row = r; x += it.w } }.also { ks -> check(ks.groupBy { it.row }.values.all { r -> kotlin.math.abs(r.sumOf { it.w.toDouble() } - 1080) < .5 }) }

    companion object {
        private fun letters(s: String, small: String = "") = s.mapIndexed { i, c -> Key(Do.TEXT, c.toString(), 108f, small = small.getOrNull(i)?.toString() ?: "") }
        private fun k(act: Do, label: String, w: Int) = Key(act, label, w.toFloat())
        private fun bottom(left: Key) = listOf(left, k(Do.TAB, "tab", 108), k(Do.SPACE, "space", 432)) + letters(",.") + k(Do.ENTER, "enter", 162)

        val terminal = listOf(k(Do.ESC, "esc", 108), k(Do.TAB, "tab", 108), k(Do.CTRL, "ctrl", 108)) + letters("|/-") + listOf(k(Do.LEFT, "←", 108), k(Do.DOWN, "↓", 108), k(Do.UP, "↑", 108), k(Do.RIGHT, "→", 108))
        private val abcRows = listOf(letters("qwertyuiop", "1234567890"), letters("asdfghjkl'", "@#$&*()\"/?"),
            listOf(k(Do.SHIFT, "shift", 108)) + letters("zxcvbnm", "-_+=:;!") + k(Do.DEL, "del", 216), bottom(k(Do.SYM, "sym", 162)))
        private val symRows = listOf(letters("1234567890", "~`|•√π÷×¶∆"), letters("@#$&*()\"/?", "£€¥%^°{}\\§"),
            listOf(k(Do.SHIFT, "shift", 108)) + letters("-_+=:;!", "–<≤≥>©™") + k(Do.DEL, "del", 216), bottom(k(Do.ABC, "abc", 162)))
        val abc = Layout(abcRows); val sym = Layout(symRows.map { r -> r.map { if (it.act == Do.SHIFT) Key(Do.TEXT, "'", 108f, small = "`") else it } })
        val abcTerm = Layout(listOf(copy(terminal)) + abcRows.map(::copy)); val symTerm = Layout(listOf(copy(terminal)) + sym.let { s -> (0 until 4).map { r -> copy(s.keys.filter { it.row == r }) } })
        private fun copy(r: List<Key>) = r.map { Key(it.act, it.label, it.w, it.flick, it.small) }

        private fun kana(c: Char) = Key(Do.KANA, c.toString(), 216f, Kana.flick.getValue(c).drop(1))
        private fun num(c: Char, f: String) = Key(Do.KANA, c.toString(), 216f, f)
        val kana = Layout(listOf(
            listOf(k(Do.EMOJI, "emoji", 216), kana('あ'), kana('か'), kana('さ'), k(Do.DEL, "del", 216)),
            listOf(k(Do.LEFT, "←", 216), kana('た'), kana('な'), kana('は'), k(Do.RIGHT, "→", 216)),
            listOf(k(Do.SYM, "sym", 216), kana('ま'), kana('や'), kana('ら'), k(Do.SPACE, "space", 216)),
            listOf(k(Do.TAB, "tab", 216), k(Do.TURN, "小゛゜", 216), kana('わ'), kana('、'), k(Do.ENTER, "enter", 216))))
        /** Numbers, for the Japanese sym key and for number boxes. */
        val pad = Layout(listOf(
            listOf(k(Do.EMOJI, "emoji", 216), num('1', "@#/&"), num('2', "¥$€%"), num('3', "「」『』"), k(Do.DEL, "del", 216)),
            listOf(k(Do.LEFT, "←", 216), num('4', "○*・※"), num('5', "+×÷="), num('6', "<＝>~"), k(Do.RIGHT, "→", 216)),
            listOf(k(Do.ABC, "back", 216), num('7', "【】〔〕"), num('8', "〒々〆℃"), num('9', "^|\\_"), k(Do.SPACE, "space", 216)),
            listOf(k(Do.TAB, "tab", 216), num('-', "(:)/"), num('0', "~…〜^"), num('.', ",?!;"), k(Do.ENTER, "enter", 216))))
        /** Held letters. */
        val accents = mapOf('a' to "àáâäãåæā", 'e' to "èéêëē", 'i' to "ìíîïī", 'o' to "òóôöõøœō", 'u' to "ùúûüū", 'c' to "çć", 'n' to "ñń", 's' to "ßś", 'y' to "ýÿ", 'z' to "žź")
    }
}
