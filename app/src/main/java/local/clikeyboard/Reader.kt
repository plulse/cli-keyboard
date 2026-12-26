package local.clikeyboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread

/** "CLI furigana" in the menu of selected text: the text with its reading over the kanji, and the reading to copy. */
class Reader : Activity() {
    private val d get() = resources.displayMetrics.density
    private lateinit var kanji: TextView
    private lateinit var below: TextView
    private lateinit var copy: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // No picture of the text among the recent apps.
        setRecentsScreenshotEnabled(false)
        fun words(size: Float, color: Int) = TextView(this).apply { textSize = size; setTextColor(color); typeface = Ink.font(this@Reader); setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt()) }
        fun button(t: String, run: () -> Unit) = words(16f, Ink.WARN).apply { text = t; setPadding(0, (14 * d).toInt(), (28 * d).toInt(), (14 * d).toInt()); setOnClickListener { run() } }
        kanji = words(22f, Ink.LIGHT); below = words(16f, Ink.GREEN)
        copy = button("[ copy ]") { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("furigana", below.text)); finish() }.apply { visibility = TextView.GONE }
        val m = (20 * d).toInt()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(m, m / 2, m, m / 2); setBackgroundResource(R.drawable.chip)
            addView(ScrollView(context).apply { addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(kanji); addView(below) }) }, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(LinearLayout(context).apply { addView(copy); addView(button("[ close ]") { finish() }) })
        })
        window.setLayout((resources.displayMetrics.widthPixels * .92f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        val s = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
        kanji.text = s
        if (!Furigana.has(s)) { below.text = "There is no kanji in it"; return }
        below.text = "reading…"
        thread {
            val e = Keyboard.kanji(this)
            val l = e?.let { runCatching { Furigana.read(s) { t -> if (isDestroyed) null else it.reading(t) } }.getOrNull() }
            runOnUiThread { if (!isDestroyed) show(l) }
        }
    }
    private fun show(l: List<Furigana.Piece>?) {
        if (l == null) { below.text = "The kanji engine doesn't work on this phone"; return }
        kanji.text = SpannableStringBuilder().apply { for (p in l) { val at = length; append(p.text); if (p.reading != null) setSpan(Ruby(p.reading), at, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } }
        below.text = Furigana.plain(l); copy.visibility = TextView.VISIBLE
    }
}

/** Draws text with its reading in small letters above it. */
class Ruby(private val reading: String) : ReplacementSpan() {
    private fun <T> small(p: Paint, run: () -> T): T { val s = p.textSize; val c = p.color; p.textSize = s * .5f; return try { run() } finally { p.textSize = s; p.color = c } }
    override fun getSize(p: Paint, t: CharSequence, from: Int, to: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) { p.getFontMetricsInt(fm); val more = (p.textSize * .6f).toInt(); fm.ascent -= more; fm.top = minOf(fm.top, fm.ascent) }
        return maxOf(p.measureText(t, from, to), small(p) { p.measureText(reading) }).toInt() + (p.textSize * .1f).toInt()
    }
    override fun draw(c: Canvas, t: CharSequence, from: Int, to: Int, x: Float, top: Int, y: Int, bottom: Int, p: Paint) {
        val w = getSize(p, t, from, to, null)
        c.drawText(t, from, to, x + (w - p.measureText(t, from, to)) / 2, y.toFloat(), p)
        val up = y - p.textSize * .98f
        small(p) { p.color = Ink.GREEN; c.drawText(reading, x + (w - p.measureText(reading)) / 2, up, p) }
    }
}
