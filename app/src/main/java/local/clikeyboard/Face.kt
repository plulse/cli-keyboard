package local.clikeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.min

object Ink {
    const val GREEN = 0xFF00EB46.toInt(); const val DIM = 0xFF00962D.toInt(); const val DARK = 0xFF005F1E.toInt(); const val FILL = 0xFF003B13.toInt()
    const val LIGHT = 0xFFC8FFD5.toInt(); const val WARN = 0xFFE6FF4D.toInt(); const val BLACK = 0xFF000000.toInt()
    private var regular: Typeface? = null; private var bold: Typeface? = null
    fun font(c: Context, heavy: Boolean = false): Typeface = (if (heavy) bold else regular) ?: c.resources.getFont(if (heavy) R.font.hack_bold else R.font.hack_regular).also { if (heavy) bold = it else regular = it }
}

/** What the drawn keyboard asks the service to do. */
interface Hands {
    fun letter(s: String, x: Float, y: Float)
    fun symbol(s: String)
    fun kana(key: Char, way: Int, flick: String)
    fun press(act: Do)
    fun cursor(steps: Int)
    fun deleteWords(n: Int)
    fun otherLanguage()
    fun tab(i: Int)
    fun pick(i: Int)
}

/** A piece of the prompt line that can be tapped. */
class Bit(val text: String, val color: Int, val pick: Int = NONE, val ruby: String = "", val wrap: Boolean = false) {
    companion object { const val NONE = -100; const val TYPED = -1; const val FIX = -2; const val REST = -3; const val MORE = -4; const val RESULT = -5; const val FIND = -6; const val COPY = -7; const val GIVE = -8 }
}

/** The prompt line, the keys and the status line, all drawn by hand. */
class Face(c: Context, private val hands: Hands) : View(c) {
    var layout = Layout.abc; private set
    var height100 = 100
    var shift = 0; var ctrl = false; var japanese = false
    var tabs = listOf<String>(); var tab = 0
    /** The prompt line: the sign before it, what sits on the left, and what sits on the right. */
    var sign = ">"; var left = listOf<Bit>(); var right = listOf<Bit>(); var caret = false
    /** The keys are covered by a list. */
    var covered = false

    private var u = 1f; private var v = 1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val spots = ArrayList<Pair<RectF, Int>>()
    /** The blinking cursor. It is a view of its own, so that a blink redraws only the cursor and not every key. */
    val cursor = View(c).apply { setBackgroundColor(Ink.GREEN); visibility = GONE }
    private var blinks = 0
    private val blinker = object : Runnable {
        override fun run() {
            // It stops blinking after a while, to save the battery.
            if (++blinks > 40) { cursor.alpha = 1f; return }
            cursor.alpha = 1f - cursor.alpha; postDelayed(this, 530)
        }
    }
    private fun wake() { blinks = 0; cursor.alpha = 1f; removeCallbacks(blinker); postDelayed(blinker, 530) }
    private fun caretAt(x: Float, w: Float) { cursor.visibility = VISIBLE; cursor.translationX = x; cursor.translationY = promptTall / 2f - 24 * u; cursor.scaleX = w; cursor.scaleY = 48 * u }

    val promptTall get() = (PROMPT * u).toInt()
    val keysTall get() = (ROW * v * layout.rows).toInt()

    fun show(l: Layout) { if (l !== layout) { val r = layout.rows; layout = l; fingers.clear(); if (r != l.rows) requestLayout() }; invalidate() }

    override fun onMeasure(w: Int, h: Int) { val wide = MeasureSpec.getSize(w); size(wide); setMeasuredDimension(wide, promptTall + keysTall + ((GAP + STATUS) * u).toInt()) }
    private fun size(wide: Int) {
        val tall = resources.displayMetrics.heightPixels
        // On a wide screen the keys get shorter, so that some of the app still shows.
        u = min(wide / 1080f, tall * .55f / (PROMPT + 4 * ROW + GAP + STATUS)); v = u * height100 / 100f
    }
    private val sx get() = width / 1080f

    override fun onAttachedToWindow() { super.onAttachedToWindow(); wake() }
    override fun onDetachedFromWindow() { removeCallbacks(blinker); timers.forEach(::removeCallbacks); timers.clear(); super.onDetachedFromWindow() }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, heavy: Boolean = false, align: Paint.Align = Paint.Align.CENTER) {
        p.typeface = Ink.font(context, heavy); p.textSize = size; p.color = color; p.textAlign = align; p.style = Paint.Style.FILL
        c.drawText(s, x, y - (p.ascent() + p.descent()) / 2, p)
    }
    private fun fill(c: Canvas, r: RectF, color: Int) { p.style = Paint.Style.FILL; p.color = color; c.drawRect(r, p) }
    private fun line(c: Canvas, r: RectF, color: Int, w: Float = 2 * u) { p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = color; c.drawRect(r.left + w / 2, r.top + w / 2, r.right - w / 2, r.bottom - w / 2, p) }

    private fun place(k: Key): RectF { box.set(k.x * sx + 5 * u, promptTall + k.row * ROW * v + 5 * v, (k.x + k.w) * sx - 5 * u, promptTall + (k.row + 1) * ROW * v - 5 * v); return box }

    override fun onDraw(c: Canvas) {
        c.drawColor(Ink.BLACK)
        prompt(c)
        if (!covered) { for (k in layout.keys) key(c, k); popups(c) }
        status(c)
    }

    private fun wide(b: Bit, size: Float): Float { p.typeface = Ink.font(context); p.textSize = size; return p.measureText(b.text) }
    private val fraction = Regex("(?<=\\d) (?=\\d+/\\d)")
    /** Breaks at a space if there is one in the second half of the line, and anywhere if not, as Japanese does. */
    internal fun lines(s: String, size: Float, room: Float): List<String> {
        p.typeface = Ink.font(context); p.textSize = size
        // 1 1/2 stays together, because 1/2 alone is another size.
        val out = ArrayList<String>(); var rest = s.replace(fraction, "\u00a0")
        while (rest.isNotEmpty()) {
            var n = p.breakText(rest, true, room, null).coerceAtLeast(1)
            if (n < rest.length) { val at = rest.lastIndexOf(' ', n); if (at > n / 2) n = at else if (rest[n - 1].isHighSurrogate() && n > 1) n-- }
            out += rest.take(n).trimEnd(); rest = rest.drop(n).trimStart(' ')
        }
        return out
    }
    private fun prompt(c: Canvas) {
        spots.clear()
        val mid = promptTall / 2f; val size = 40 * u
        var x = 28 * u
        text(c, sign, x, mid, size, Ink.GREEN, align = Paint.Align.LEFT)
        x += Bit(sign, 0).let { wide(it, size) } + 24 * u
        for (b in left) {
            val w = wide(b, size); if (x + w > width) break
            text(c, b.text, x, mid, size, b.color, align = Paint.Align.LEFT)
            if (b.pick != Bit.NONE) spots += RectF(x - 8 * u, 0f, x + w + 8 * u, promptTall.toFloat()) to b.pick
            x += w
            if (caret && b.pick == Bit.TYPED) { caretAt(x + 3 * u, 4 * u); x += 10 * u }
        }
        if (!caret) cursor.visibility = GONE else if (left.none { it.pick == Bit.TYPED }) caretAt(x, 22 * u)
        // The right side fits as many as it can, in order, pushed to the edge.
        val room = width - 28 * u - (x + 40 * u)
        right.singleOrNull()?.takeIf { it.wrap && wide(it, size) > room }?.let { b ->
            // Too long for one line, so it gets two or three smaller ones.
            val left = x + 40 * u; val s = if (lines(b.text, 31 * u, room).size <= 2) 31 * u else 25 * u
            val all = lines(b.text, s, room); val n = all.size.coerceAtMost(3); val step = s * 1.2f
            for (i in 0 until n) text(c, if (i == n - 1 && all.size > n) all[i].dropLast(1) + "…" else all[i], left, mid + (i - (n - 1) / 2f) * step, s, b.color, align = Paint.Align.LEFT)
            spots += RectF(left - 20 * u, 0f, width.toFloat(), promptTall.toFloat()) to b.pick
            return
        }
        val more = right.lastOrNull { it.pick == Bit.MORE }
        val fit = ArrayList<Pair<Bit, Float>>(); var used = if (more != null) wide(more, size) + 36 * u else 0f
        for (b in right) { if (b === more) continue; val w = wide(b, size); if (used + w > room) break; fit += b to w; used += w + 40 * u }
        if (more != null) fit += more to wide(more, size)
        var rx = width - 28 * u - fit.sumOf { it.second.toDouble() }.toFloat() - 40 * u * (fit.size - 1).coerceAtLeast(0)
        for ((b, w) in fit) {
            text(c, b.text, rx, if (b.ruby.isEmpty()) mid else mid + 12 * u, size, b.color, align = Paint.Align.LEFT)
            if (b.ruby.isNotEmpty()) { p.textSize = 21 * u; val rw = p.measureText(b.ruby); text(c, b.ruby, rx + w / 2, mid - 28 * u, 21 * u * min(1f, (w + 36 * u) / rw), Ink.DIM) }
            spots += RectF(rx - 20 * u, 0f, rx + w + 20 * u, promptTall.toFloat()) to b.pick
            rx += w + 40 * u
        }
    }

    private fun key(c: Canvas, k: Key) {
        val r = place(k)
        val finger = fingers.values.firstOrNull { it.key === k }
        val down = finger != null || k.act == Do.SHIFT && shift > 0 || k.act == Do.CTRL && ctrl
        val edge = 9 * v
        if (down) { r.top += 7 * v; fill(c, r, Ink.GREEN); line(c, r, Ink.LIGHT) }
        else {
            if (k.control) fill(c, r, Ink.FILL)
            line(c, r, if (k.control) Ink.GREEN else Ink.DIM)
            box.top = box.bottom - edge; fill(c, box, if (k.control) Ink.GREEN else Ink.DIM); place(k)
        }
        val x = r.centerX(); val y = if (down) r.centerY() else r.centerY() - edge / 2
        val label = if (k.act == Do.TEXT && shift > 0 && k.label[0].isLetter()) k.label.uppercase() else if (k.act == Do.SHIFT && shift == 2) "CAPS" else k.label
        val scale = min(v, sx).coerceAtLeast(min(u, sx) * .8f)
        when (k.act) {
            Do.TEXT -> {
                text(c, label, x, y + 6 * v, 48 * scale, if (down) Ink.BLACK else Ink.GREEN)
                if (k.small.isNotEmpty()) text(c, k.small, r.right - 17 * u, r.top + 20 * v, 24 * scale, if (down) Ink.DARK else Ink.DIM)
            }
            Do.KANA -> {
                text(c, label, x, y, 46 * scale, if (down) Ink.BLACK else Ink.GREEN)
                val dim = if (down) Ink.DARK else Ink.DIM; val s = 24 * scale
                k.flick.forEachIndexed { i, f -> when (i) {
                    0 -> text(c, f.toString(), r.left + 24 * u, y, s, dim); 1 -> text(c, f.toString(), x, r.top + 18 * v, s, dim)
                    2 -> text(c, f.toString(), r.right - 24 * u, y, s, dim); else -> text(c, f.toString(), x, y + 43 * v, s, dim) } }
            }
            Do.SPACE -> {
                val ja = japanese; val lit = if (down) Ink.BLACK else Ink.LIGHT; val dim = if (down) Ink.DARK else Ink.DIM
                val swiping = finger != null && !finger.sliding && finger.way != TAP
                // While swiping, the key names the language that comes next.
                text(c, if (!swiping) label else if (ja) "English" else "日本語", x, y, 31 * scale, lit, heavy = true)
                if (!swiping) {
                    text(c, "‹", r.left + 22 * u, y, 38 * scale, dim); text(c, "›", r.right - 22 * u, y, 38 * scale, dim)
                    text(c, if (ja) "en" else "ja", r.right - 24 * u, r.top + 20 * v, 24 * scale, dim)
                }
            }
            else -> text(c, label, x, y, (if (k.w < 120) 26 else 31) * scale, if (down) Ink.BLACK else Ink.LIGHT, heavy = true)
        }
    }

    private fun status(c: Canvas) {
        val top = height - STATUS * u; val w = width / tabs.size.coerceAtLeast(1).toFloat()
        box.set(0f, top, width.toFloat(), height.toFloat()); fill(c, box, Ink.GREEN)
        tabs.forEachIndexed { i, t ->
            box.set(i * w, top, (i + 1) * w, height.toFloat())
            if (i == tab) { box.inset(4 * u, 4 * u); fill(c, box, Ink.BLACK) }
            text(c, t, (i + .5f) * w, top + STATUS * u / 2, 31 * u, if (i == tab) Ink.GREEN else Ink.BLACK, heavy = true)
        }
    }

    private fun bubble(c: Canvas, s: String, x: Float, y: Float, w: Float, on: Boolean) {
        val h = 120 * v
        box.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
        box.offset((-box.left).coerceAtLeast(0f) - (box.right - width).coerceAtLeast(0f), (-box.top).coerceAtLeast(0f))
        fill(c, box, if (on) Ink.GREEN else Ink.BLACK); line(c, box, Ink.LIGHT, 3 * u)
        text(c, s, box.centerX(), box.centerY(), 56 * min(u, v.coerceAtLeast(u * .8f)), if (on) Ink.BLACK else Ink.LIGHT)
    }
    private fun popups(c: Canvas) {
        for (f in fingers.values) {
            val k = f.key; val r = place(k); val x = r.centerX(); val y = r.centerY()
            if (f.accents.isNotEmpty()) {
                val w = 104 * sx; val start = accentStart(f)
                f.accents.forEachIndexed { i, a -> bubble(c, cap(a.toString()), start + (i + .5f) * w, y - ROW * v, w, i == f.accent) }
            } else if (k.act == Do.TEXT) bubble(c, if (f.way == DOWN && k.small.isNotEmpty()) k.small else cap(k.label), x, y - ROW * v, 120 * u, false)
            else if (k.act == Do.KANA) {
                if (f.way == TAP && SystemClock.uptimeMillis() - f.since < 160) continue
                val dx = 196 * sx; val dy = ROW * v
                if (f.way == TAP) k.flick.forEachIndexed { i, s -> bubble(c, s.toString(), x + dx * (if (i == 0) -1 else if (i == 2) 1 else 0), y + dy * (if (i == 1) -1 else if (i == 3) 1 else 0), 150 * u, false) }
                else k.flick.getOrNull(f.way - 1)?.let { s -> bubble(c, s.toString(), x + dx * (if (f.way == LEFT) -1 else if (f.way == RIGHT) 1 else 0), y + dy * (if (f.way == UP) -1 else if (f.way == DOWN) 1 else 0), 150 * u, true) }
            }
        }
    }
    private fun cap(s: String) = if (shift > 0) s.uppercase().let { if (it.length > 1) s else it } else s
    private fun accentStart(f: Finger): Float { val w = 104 * sx * f.accents.length; return (f.key.x * sx).coerceAtMost(width - w).coerceAtLeast(0f) }

    // Touch. Each finger holds a key until it lifts, so fast typing with two thumbs works.
    private class Finger(val key: Key, val x: Float, val y: Float) {
        val since = SystemClock.uptimeMillis(); var way = TAP; var accents = ""; var accent = 0; var sliding = false; var moved = 0; var repeated = false; var done = false; var timer: Runnable? = null
    }
    private val fingers = LinkedHashMap<Int, Finger>()
    private val timers = HashSet<Runnable>()
    private fun after(ms: Long, f: Finger, run: () -> Unit) { val r = object : Runnable { override fun run() { timers.remove(this); run() } }; f.timer = r; timers += r; postDelayed(r, ms) }
    private fun stop(f: Finger) { f.timer?.let { removeCallbacks(it); timers.remove(it) }; f.timer = null }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex; val id = e.getPointerId(i)
        if (e.actionMasked == MotionEvent.ACTION_DOWN) wake()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> touch(id, e.getX(i), e.getY(i))
            MotionEvent.ACTION_MOVE -> for (n in 0 until e.pointerCount) fingers[e.getPointerId(n)]?.let { move(it, e.getX(n), e.getY(n)) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> fingers[id]?.let { move(it, e.getX(i), e.getY(i)); lift(id) }
            MotionEvent.ACTION_CANCEL -> { fingers.values.forEach(::stop); fingers.clear() }
        }
        invalidate()
        return true
    }

    private fun touch(id: Int, x: Float, y: Float) {
        // A new finger finishes whatever the others were typing, so letters come out in the order they were pressed.
        for (other in fingers.keys.toList()) if (!fingers.getValue(other).sliding) lift(other)
        if (y < promptTall) { spots.minByOrNull { (r, _) -> if (x < r.left) r.left - x else if (x > r.right) x - r.right else 0f }?.takeIf { (r, _) -> x > r.left - 40 * u && x < r.right + 40 * u }?.let { hands.pick(it.second) }; return }
        if (y > height - STATUS * u) { hands.tab((x * tabs.size / width).toInt().coerceIn(0, tabs.size - 1)); return }
        if (covered) return
        val row = ((y - promptTall) / (ROW * v)).toInt().coerceIn(0, layout.rows - 1)
        val k = layout.keys.filter { it.row == row }.let { r -> r.firstOrNull { x < (it.x + it.w) * sx } ?: r.last() }
        val f = Finger(k, x, y); fingers[id] = f
        when (k.act) {
            Do.DEL -> { hands.press(Do.DEL); after(420, f) { repeat(f) } }
            Do.LEFT, Do.RIGHT, Do.UP, Do.DOWN -> { hands.press(k.act); after(420, f) { repeat(f) } }
            Do.SPACE -> after(280, f) { f.sliding = true; invalidate() }
            Do.KANA -> after(170, f) { invalidate() }
            Do.TEXT -> Layout.accents[k.label[0]]?.let { a -> after(330, f) { if (f.way == TAP) { f.accents = a; f.accent = ((f.x - accentStart(f)) / (104 * sx)).toInt().coerceIn(0, a.length - 1); invalidate() } } }
            else -> {}
        }
    }
    private fun repeat(f: Finger) { f.repeated = true; hands.press(f.key.act); after(55, f) { repeat(f) } }

    private fun move(f: Finger, x: Float, y: Float) {
        val dx = x - f.x; val dy = y - f.y; val far = 45 * u
        when (f.key.act) {
            Do.KANA -> f.way = if (abs(dx) < far && abs(dy) < far * .9f) TAP else if (abs(dx) > abs(dy)) (if (dx < 0) LEFT else RIGHT) else if (dy < 0) UP else DOWN
            Do.TEXT -> if (f.accents.isNotEmpty()) f.accent = ((x - accentStart(f)) / (104 * sx)).toInt().coerceIn(0, f.accents.length - 1)
                else f.way = if (dy > 52 * v && dy > abs(dx) * 1.1f) DOWN else TAP
            Do.SPACE -> if (f.sliding) { val n = (dx / (34 * u)).toInt(); if (n != f.moved) { hands.cursor(n - f.moved); f.moved = n } } else if (abs(dx) > 70 * u) { stop(f) ; f.way = if (dx < 0) LEFT else RIGHT }
            Do.DEL -> { val n = (-dx / (80 * u)).toInt().coerceAtLeast(0); if (n > f.moved && !f.repeated) { stop(f); hands.deleteWords(n - f.moved); f.moved = n } }
            else -> {}
        }
    }

    private fun lift(id: Int) {
        val f = fingers.remove(id) ?: return
        stop(f)
        val k = f.key
        when (k.act) {
            Do.TEXT -> when {
                f.accents.isNotEmpty() -> hands.symbol(cap(f.accents[f.accent].toString()))
                f.way == DOWN && k.small.isNotEmpty() -> hands.symbol(k.small)
                k.label[0].isLetter() || k.label == "'" -> {
                    val top = if (layout.rows == 5) 1 else 0
                    hands.letter(cap(k.label), f.x / sx / 108, ((f.y - promptTall) / v - top * ROW) / ROW * Where.TALL)
                }
                else -> hands.symbol(k.label)
            }
            Do.KANA -> hands.kana(k.label[0], f.way, k.flick)
            Do.SPACE -> if (f.sliding) {} else if (f.way != TAP) hands.otherLanguage() else hands.press(Do.SPACE)
            Do.DEL, Do.LEFT, Do.RIGHT, Do.UP, Do.DOWN -> {}
            else -> hands.press(k.act)
        }
        postInvalidateOnAnimation()
    }

    companion object {
        const val PROMPT = 108f; const val ROW = 135f; const val GAP = 8f; const val STATUS = 96f
        const val TAP = 0; const val LEFT = 1; const val UP = 2; const val RIGHT = 3; const val DOWN = 4
    }
}
