package local.clikeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextUtils
import android.text.TextPaint
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.widget.OverScroller

/** A scrolling list of things to put in the text: candidates, emoji, clips. Tap to choose, hold for the second action. */
class Cells(c: Context) : View(c) {
    class Item(val text: String, val sub: String = "", val color: Int = Ink.GREEN)
    private class Spot(val i: Int, val x: Float, val y: Float, val w: Float, val size: Float = 0f)

    private var items = listOf<Item>(); private var across = 0; private var foot = listOf<String>()
    private var tap: (Int) -> Unit = {}; private var hold: (Int) -> Unit = {}; private var button: (String) -> Unit = {}
    private var spots = listOf<Spot>(); private var tall = 0f
    private val p = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val scroll = OverScroller(c)
    private var at = 0f
    private var pressed = -1
    private val u get() = minOf(width / 1080f, 3f * resources.displayMetrics.density / 2.625f)
    /** Every item is a picture of a few lines, with its name under it. */
    private var pictures = false
    private val row get() = (if (pictures) 286 else 124) * u
    private val footTall get() = if (foot.isEmpty()) 0f else 124 * u

    /** [across] cells to a row, or 0 to fit each to its text. */
    fun show(items: List<Item>, across: Int, foot: List<String> = emptyList(), keepPlace: Boolean = false, button: (String) -> Unit = {}, hold: (Int) -> Unit = {}, pictures: Boolean = false, tap: (Int) -> Unit) {
        this.pictures = pictures
        this.items = items; this.across = across; this.foot = foot; this.tap = tap; this.hold = hold; this.button = button
        scroll.forceFinished(true); if (!keepPlace) at = 0f
        place(); invalidate()
    }
    private fun size(t: String) = (if (across > 4) 62 else if (across == 1) 34 else 44) * u * if (across in 2..4 && t.length > 9) .75f else 1f

    private fun place() {
        if (width == 0) return
        p.typeface = Ink.font(context)
        val out = ArrayList<Spot>(items.size); var x = 0f; var y = 0f
        if (across > 0) { val w = width / across.toFloat(); items.indices.forEach { out += Spot(it, it % across * w, it / across * row, w, if (pictures) fit(items[it].text, w) else 0f) }; y = (items.size + across - 1) / across * row }
        else {
            var line = 0
            fun finish() { val spare = (width - x) / (out.size - line).coerceAtLeast(1); if (x > width * .6f) for (n in line until out.size) out[n] = out[n].let { Spot(it.i, it.x + spare * (n - line), it.y, it.w + spare) }; line = out.size; x = 0f; y += row }
            items.forEachIndexed { i, it -> p.textSize = size(it.text); val w = (p.measureText(it.text) + 60 * u).coerceIn(150 * u, width.toFloat()); if (x + w > width) finish(); out += Spot(i, x, y, w); x += w }
            if (items.isNotEmpty()) finish()
        }
        spots = out; tall = y; at = at.coerceIn(0f, most)
    }
    /** Pictures are in the phone's own font, as most of them are made for one, and it is what a chat app shows them in.
     *  This is the largest text size at which every line of a picture fits a cell [w] wide. */
    private fun fit(t: String, w: Float): Float {
        val lines = t.split('\n'); p.typeface = Typeface.DEFAULT; p.textSize = 100f
        return minOf(100 * (w - 36 * u) / lines.maxOf { p.measureText(it) }, 100 * (row - 62 * u) / (lines.size * p.fontSpacing), 52 * u)
    }
    /** All lines start at the same place, as they will in the text. */
    private fun picture(c: Canvas, s: Spot, y: Float) {
        val it = items[s.i]; val lines = it.text.split('\n')
        p.typeface = Typeface.DEFAULT; p.textSize = s.size; p.color = it.color; p.textAlign = Paint.Align.LEFT
        val x = s.x + (s.w - lines.maxOf { l -> p.measureText(l) }) / 2; val top = y + 14 * u + (row - 62 * u - lines.size * p.fontSpacing) / 2 - p.ascent()
        lines.forEachIndexed { i, l -> c.drawText(l, x, top + i * p.fontSpacing, p) }
        p.typeface = Ink.font(context); p.textSize = 24 * u; p.color = Ink.DIM; p.textAlign = Paint.Align.CENTER; c.drawText(it.sub, s.x + s.w / 2, y + row - 20 * u, p)
    }
    private val most get() = (tall - (height - footTall)).coerceAtLeast(0f)
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = place()

    override fun onDraw(c: Canvas) {
        c.drawColor(Ink.BLACK)
        val end = height - footTall
        c.save(); c.clipRect(0f, 0f, width.toFloat(), end)
        for (s in spots) {
            val y = s.y - at; if (y + row < 0 || y > end) continue
            val it = items[s.i]
            p.style = Paint.Style.STROKE; p.strokeWidth = 2 * u; p.color = Ink.DARK
            c.drawRect(s.x + 4 * u, y + 4 * u, s.x + s.w - 4 * u, y + row - 4 * u, p)
            p.style = Paint.Style.FILL; p.typeface = Ink.font(context)
            if (s.i == pressed) { p.color = Ink.DARK; c.drawRect(s.x + 4 * u, y + 4 * u, s.x + s.w - 4 * u, y + row - 4 * u, p) }
            if (pictures) { picture(c, s, y); continue }
            p.textSize = size(it.text); p.color = it.color
            val t = TextUtils.ellipsize(it.text.replace('\n', '⏎'), p, s.w - 30 * u, TextUtils.TruncateAt.END).toString()
            val mid = y + row / 2 + if (it.sub.isEmpty()) 0f else 14 * u
            if (across == 1) { p.textAlign = Paint.Align.LEFT; c.drawText(t, s.x + 28 * u, mid - (p.ascent() + p.descent()) / 2, p) } else { p.textAlign = Paint.Align.CENTER; c.drawText(t, s.x + s.w / 2, mid - (p.ascent() + p.descent()) / 2, p) }
            if (it.sub.isNotEmpty()) { p.textSize = 22 * u; p.color = Ink.DIM; val x = if (across == 1) s.x + 28 * u else s.x + s.w / 2; c.drawText(TextUtils.ellipsize(it.sub, p, s.w - 30 * u, TextUtils.TruncateAt.END).toString(), x, y + 34 * u, p) }
        }
        if (items.isEmpty()) { p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 34 * u; p.color = Ink.DIM; c.drawText("nothing here yet", width / 2f, end / 2, p) }
        c.restore()
        val w = width / foot.size.coerceAtLeast(1).toFloat()
        foot.forEachIndexed { i, f ->
            p.style = Paint.Style.FILL; p.color = Ink.FILL; c.drawRect(i * w + 5 * u, end + 5 * u, (i + 1) * w - 5 * u, height - 5 * u, p)
            p.color = Ink.GREEN; c.drawRect(i * w + 5 * u, height - 13 * u, (i + 1) * w - 5 * u, height - 5 * u, p)
            p.color = Ink.LIGHT; p.typeface = Ink.font(context, true); p.textSize = 31 * u; p.textAlign = Paint.Align.CENTER; c.drawText(f, (i + .5f) * w, end + footTall / 2 - (p.ascent() + p.descent()) / 2 - 4 * u, p)
        }
    }

    private fun under(x: Float, y: Float) = if (y > height - footTall) -1 else spots.firstOrNull { x >= it.x && x < it.x + it.w && y + at >= it.y && y + at < it.y + row }?.i ?: -1
    private val gestures = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { scroll.forceFinished(true); pressed = under(e.x, e.y); invalidate(); return true }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (e.y > height - footTall) button(foot[(e.x * foot.size / width).toInt().coerceIn(0, foot.size - 1)]) else under(e.x, e.y).let { if (it >= 0) tap(it) }
            return true
        }
        override fun onLongPress(e: MotionEvent) { under(e.x, e.y).let { if (it >= 0) hold(it) } }
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { pressed = -1; at = (at + dy).coerceIn(0f, most); invalidate(); return true }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean { scroll.fling(0, at.toInt(), 0, -vy.toInt(), 0, 0, 0, most.toInt()); postInvalidateOnAnimation(); return true }
    })
    override fun computeScroll() { if (scroll.computeScrollOffset()) { at = scroll.currY.toFloat().coerceIn(0f, most); postInvalidateOnAnimation() } }
    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean { gestures.onTouchEvent(e); if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { pressed = -1; invalidate() }; return true }
}
