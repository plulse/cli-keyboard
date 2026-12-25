package local.clikeyboard

import java.io.InputStream
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Where each letter sits on the English keys, in key widths. Row 2 lines up with row 1; row 3 is one key in. */
object Where {
    const val TALL = 132f / 108
    private val rows = listOf("qwertyuiop" to 0f, "asdfghjkl'" to 0f, "zxcvbnm" to 1f)
    private val xs = FloatArray(128) { -9f }
    private val ys = FloatArray(128) { -9f }
    init { rows.forEachIndexed { y, (s, x) -> s.forEachIndexed { i, c -> xs[c.code] = x + i + .5f; ys[c.code] = (y + .5f) * TALL } } }
    fun x(c: Char) = if (c.code < 128) xs[c.code] else -9f
    fun y(c: Char) = if (c.code < 128) ys[c.code] else -9f
    /** Squared distance from a touch to the middle of a key. */
    fun far(x: Float, y: Float, c: Char): Float { val dx = x - x(c); val dy = y - y(c); return dx * dx + dy * dy }
}

/** A typed letter and where the finger landed, in key widths from the top left of the letters. */
class Tap(val c: Char, val x: Float = Where.x(c.lowercaseChar()), val y: Float = Where.y(c.lowercaseChar()))

/** Words in a tree, so that all words close to what was typed are found in one walk. */
class Tree(words: List<Pair<String, Float>>) {
    val words = words.map { it.first }
    val often = FloatArray(words.size) { words[it].second }
    var kid = IntArray(1024); var next = IntArray(1024); var letter = CharArray(1024); var word = IntArray(1024) { -1 }; var best = FloatArray(1024)
    private var n = 1
    init { this.words.forEachIndexed { i, w -> add(w.lowercase(), i) } }

    private fun add(w: String, i: Int) {
        var at = 0
        best[0] = max(best[0], often[i])
        for (c in w) {
            var k = kid[at]
            while (k != 0 && letter[k] != c) k = next[k]
            if (k == 0) {
                if (n == kid.size) grow()
                k = n++
                letter[k] = c; next[k] = kid[at]; kid[at] = k
            }
            best[k] = max(best[k], often[i])
            at = k
        }
        if (word[at] < 0 || often[word[at]] < often[i]) word[at] = i
    }
    private fun grow() {
        val m = n * 2
        kid = kid.copyOf(m); next = next.copyOf(m); letter = letter.copyOf(m); best = best.copyOf(m)
        word = word.copyOf(m).also { it.fill(-1, n, m) }
    }
    /** The place in the tree for these letters, or -1. */
    fun node(w: String): Int {
        var at = 0
        for (c in w.lowercase()) {
            var k = kid[at]
            while (k != 0 && letter[k] != c) k = next[k]
            if (k == 0) return -1
            at = k
        }
        return at
    }
    /** The number of the word spelt with these letters, or -1. */
    fun find(w: String): Int = node(w).let { if (it < 0) -1 else word[it] }
}

/** What the prompt line offers for a word being typed. */
class Offer(
    /** What space will put in instead, or null to leave the word alone. */
    val fix: String?,
    /** The likeliest longer word that starts with what was typed. */
    val rest: String?,
    /** Other words, best first. */
    val others: List<String>,
)

/** English: spelling fixes, word endings and next words. Scores are powers of ten, like the word list's "zipf" numbers. */
class English(words: InputStream, pairs: InputStream) {
    private val main = Tree(words.bufferedReader().useLines { l -> l.map { val t = it.indexOf('\t'); it.substring(0, t) to it.substring(t + 1).toInt() / 100f }.toList() })
    private val after = HashMap<String, String>(40000).also { m -> pairs.bufferedReader().forEachLine { val t = it.indexOf('\t'); m[it.substring(0, t)] = it.substring(t + 1) } }
    @Volatile private var mine = Tree(emptyList())
    @Volatile private var myPairs: Map<String, Map<String, Int>> = emptyMap()

    /** Words and pairs learned from the person. A word counts once it has been used twice. */
    fun learned(words: Map<String, Int>, pairs: Map<String, Int>) {
        mine = Tree(words.filter { it.value >= 2 }.map { (w, n) -> w to min(5.5f, 3.6f + .8f * log10(n.toFloat())) })
        myPairs = pairs.entries.groupBy({ it.key.substringBefore(' ') }, { it.key.substringAfter(' ') to it.value }).mapValues { it.value.toMap() }
    }

    fun knows(w: String): Boolean = main.find(w) >= 0 || mine.find(w) >= 0
    private fun often(w: String): Float = max(main.find(w).let { if (it < 0) 0f else main.often[it] }, mine.find(w).let { if (it < 0) 0f else mine.often[it] })

    /** The word as it should be written: "sydney" gives "Sydney". */
    private fun proper(w: String): String? = mine.find(w).let { if (it >= 0) mine.words[it] else null } ?: main.find(w).let { if (it >= 0) main.words[it] else null }

    private fun followers(prev: String?): Map<String, Float> {
        val p = prev?.lowercase() ?: return emptyMap()
        val m = HashMap<String, Float>()
        after[p]?.split(' ')?.forEach { val t = it.lastIndexOf(':'); m[it.substring(0, t).lowercase()] = (it.substring(t + 1).toInt() - 100) / 25f }
        myPairs[p]?.let { mp -> val all = mp.values.sum() + 3f; mp.forEach { (w, n) -> m[w.lowercase()] = max(m[w.lowercase()] ?: -9f, log10(n / all)) } }
        return m
    }
    private fun score(w: String, zipf: Float, ctx: Map<String, Float>): Float {
        val p = ctx[w.lowercase()] ?: return zipf + (if (ctx.isEmpty()) 0f else -.2f)
        return 9 + log10(.6 * 10.0.pow(zipf - 9.0) + .4 * 10.0.pow(p.toDouble())).toFloat()
    }

    private class Hit(val word: String, val score: Float, val cost: Float)

    /** Walks a tree, keeping the cost of turning what was typed into each word. */
    private inner class Walk(val t: Tree, val taps: List<Tap>, val ctx: Map<String, Float>, val limit: Float) {
        val n = taps.size
        val c = CharArray(n) { taps[it].c.lowercaseChar() }
        val rows = Array(n + 8) { FloatArray(n + 1) }
        val path = CharArray(n + 8)
        val hits = ArrayList<Hit>()
        val ends = ArrayList<Pair<Int, Float>>()
        var floor = -9f

        fun run(): Walk { for (j in 1..n) rows[0][j] = rows[0][j - 1] + extra(j - 1); go(0, 0); return this }

        private fun extra(j: Int): Float = when {
            j > 0 && c[j] == c[j - 1] -> 1.1f
            c[j] == '\'' -> .8f
            j > 0 && Where.far(taps[j].x, taps[j].y, c[j - 1]) < 1.7f -> 1.7f
            else -> 2.2f
        }
        private fun missed(d: Int, want: Char): Float = when {
            want == '\'' -> .35f
            d > 1 && path[d - 2] == want -> 1f
            d == 1 -> 2.6f
            else -> 1.9f
        }
        private fun swap(j: Int, want: Char): Float {
            if (c[j] == want) return 0f
            val by = .45f + 1.15f * max(0f, Where.far(taps[j].x, taps[j].y, want) - Where.far(taps[j].x, taps[j].y, c[j]))
            val sound = if (want in "aeiou" && c[j] in "aeiou") 2.1f else 3.3f
            return min(by, sound) + if (j == 0) .4f else 0f
        }
        private fun go(at: Int, d: Int) {
            var k = t.kid[at]
            while (k != 0) {
                step(k, d + 1)
                k = t.next[k]
            }
        }
        private fun step(k: Int, d: Int) {
            if (d >= rows.size) return
            val want = t.letter[k]; path[d - 1] = want
            val up = rows[d - 1]; val row = rows[d]
            row[0] = up[0] + missed(d, want)
            var low = row[0]
            for (j in 1..n) {
                var v = min(up[j - 1] + swap(j - 1, want), min(up[j] + missed(d, want), row[j - 1] + extra(j - 1)))
                if (d > 1 && j > 1 && c[j - 1] == path[d - 2] && c[j - 2] == want && c[j - 1] != want) v = min(v, rows[d - 2][j - 2] + 1.2f)
                row[j] = v
                if (v < low) low = v
            }
            if (low > limit || t.best[k] + .8f - low < floor) return
            val w = t.word[k]
            if (row[n] <= limit) {
                if (w >= 0) keep(Hit(t.words[w], score(t.words[w], t.often[w], ctx) - row[n], row[n]))
                if (row[n] <= 1.7f) ends += k to row[n]
            }
            go(k, d)
        }
        private fun keep(h: Hit) {
            hits += h
            if (hits.size >= 24) { hits.sortByDescending { it.score }; while (hits.size > 8) hits.removeAt(hits.size - 1); floor = hits.last().score }
        }
    }

    /** Longer words from a place in the tree, likeliest first. */
    private fun longer(t: Tree, from: Int, cost: Float, ctx: Map<String, Float>, into: MutableList<Hit>) {
        val q = java.util.PriorityQueue<Pair<Int, Float>>(compareByDescending { it.second })
        q += from to t.best[from]
        var found = 0; var seen = 0
        while (q.isNotEmpty() && found < 12 && seen++ < 400) {
            val (at, _) = q.poll()!!
            var k = t.kid[at]
            while (k != 0) {
                q += k to t.best[k]
                val w = t.word[k]
                if (w >= 0) { into += Hit(t.words[w], score(t.words[w], t.often[w], ctx) - cost, cost); found++ }
                k = t.next[k]
            }
        }
    }

    /** Works out fixes and endings for the taps so far. [prev] is the word before. */
    fun offer(taps: List<Tap>, prev: String?): Offer {
        val typed = String(CharArray(taps.size) { taps[it].c })
        val none = Offer(null, null, emptyList())
        if (typed.isEmpty() || typed.length > 24 || typed.any { !it.isLetter() && it != '\'' }) return none
        val low = typed.lowercase()
        val shout = typed.length > 1 && typed == typed.uppercase()
        val ctx = followers(prev)
        val limit = when (typed.length) { 1 -> 0f; 2 -> 1.7f; 3 -> 2.6f; 4 -> 3.2f; in 5..7 -> 4.3f; else -> 5.6f }
        val hits = ArrayList<Hit>(); val ends = ArrayList<Hit>()
        for (t in listOf(main, mine)) {
            val w = Walk(t, taps, ctx, limit).run()
            hits += w.hits
            t.node(low).let { if (it > 0) longer(t, it, 0f, ctx, ends) }
            if (typed.length > 2) w.ends.filter { it.second > 0 }.sortedBy { it.second }.take(3).forEach { (k, cost) -> longer(t, k, cost + .8f, ctx, ends) }
        }
        hits.sortByDescending { it.score }; ends.sortByDescending { it.score }
        val like = { w: String -> dress(w, typed, shout) }
        var fix: String? = null
        val known = often(low)
        val best = hits.firstOrNull { !it.word.equals(typed, ignoreCase = true) }
        val always = ALWAYS[low]
        if (always != null && mine.find(low) < 0) fix = like(always)
        else if (known > 0) {
            val right = proper(low)!!
            if (!right.equals(low) && right != typed && !shout && typed.drop(1) == low.drop(1)) fix = if (right[0].isUpperCase()) right else like(right)
            else if (known < 2.6f && typed.length > 2 && mine.find(low) < 0 && best != null && best.score - known > 2.3f && best.cost < 2.3f && !shout) fix = like(best.word)
        } else if (!shout) {
            val two = split(low, ctx)
            if (two != null && two.score > max(.9f, best?.score ?: 0f)) fix = like(two.word)
            else if (best != null && best.score > .9f) fix = like(best.word)
        }
        val rest = ends.firstOrNull { it.cost == 0f && it.score > 2.2f }?.word?.let(like)
        val others = LinkedHashSet<String>()
        (hits.take(4) + ends.take(6)).sortedByDescending { it.score }.forEach { others += like(it.word) }
        others -= setOfNotNull(typed, fix, rest)
        return Offer(fix, rest, others.take(6))
    }

    /** "ofthe" is "of the". */
    private fun split(w: String, ctx: Map<String, Float>): Hit? {
        if (w.length < 4) return null
        var best: Hit? = null
        for (i in 1 until w.length) {
            val a = w.substring(0, i); val b = w.substring(i)
            if (b.length == 1 && b != "i" && b != "a" || b.startsWith('\'')) continue
            val za = often(a); val zb = often(b)
            if (za < 3.6f || zb < 3.6f) continue
            val pair = followers(a)[b]
            if (pair == null && (a.length < 2 || b.length < 2 || za < 4.5f || zb < 4.5f)) continue
            val s = score(a, za, ctx) + (pair ?: (zb - 10f)) - 1.5f
            if (best == null || s > best.score) best = Hit("${proper(a)} ${proper(b)}", s, 1.5f)
        }
        return best
    }

    private fun dress(w: String, typed: String, shout: Boolean): String = when {
        shout -> w.uppercase()
        typed[0].isUpperCase() -> w.replaceFirstChar { it.uppercase() }
        else -> w
    }

    /** Words likely to come after [prev]. */
    fun next(prev: String?): List<String> {
        if (prev == null) return listOf("I", "The", "It")
        val m = followers(prev)
        if (m.isEmpty()) return listOf("the", "and", "to")
        return m.entries.sortedByDescending { it.value }.take(6).map { proper(it.key) ?: it.key }
    }

    companion object {
        /** Real words, or near enough, that nearly always mean something else. */
        val ALWAYS = mapOf("cant" to "can't", "wont" to "won't", "dont" to "don't", "im" to "I'm", "ive" to "I've", "didnt" to "didn't", "doesnt" to "doesn't",
            "isnt" to "isn't", "wasnt" to "wasn't", "arent" to "aren't", "couldnt" to "couldn't", "wouldnt" to "wouldn't", "shouldnt" to "shouldn't", "havent" to "haven't",
            "hasnt" to "hasn't", "youre" to "you're", "theyre" to "they're", "thats" to "that's", "whats" to "what's", "i" to "I", "alot" to "a lot", "iam" to "I am", "teh" to "the")
    }
}
