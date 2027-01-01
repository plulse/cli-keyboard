package local.clikeyboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Icon
import android.icu.text.BreakIterator
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Size
import android.view.Gravity
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Toast
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.ImageViewStyle
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import java.io.File
import kotlin.concurrent.thread

/** The keyboard. It holds the word being typed, and passes everything else straight to the app. */
open class Keyboard : InputMethodService(), Hands {
    enum class Tab(val label: String, val sign: String = ">") { TYPE("en"), CLIP("clip"), TEXT("text"), EMOJI("emoji", "find>"), GIF("gif", "gif>"), NOTE("note", "note>"), CMD("cmd", "$") }

    private lateinit var store: Store
    private lateinit var face: Face
    private lateinit var cells: Cells
    private lateinit var fill: HorizontalScrollView
    private lateinit var fillRow: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private var seen = -1

    // What kind of box is being typed in.
    private var app = ""
    private var raw = false      // a terminal: keys go straight through
    private var plain = false    // passwords, addresses and the like: no suggestions
    private var secret = false   // nothing may be remembered
    private var careful = false  // terminal and code apps: suggest, but never change a word
    private var info: EditorInfo? = null

    // English: the taps of the word so far.
    private val taps = ArrayList<Tap>()
    private var prev: String? = null
    private var offer: Offer? = null
    private var asTyped = false
    private var undo: Triple<String, String, String>? = null
    /** The picture just put in. Del takes all of it out again, until something else is typed. */
    private var placed: String? = null
    // Japanese: the kana so far.
    private val kana = StringBuilder()
    private var cands = listOf<Cand>()
    /** True if Japanese was picked since the engine last saved. */
    private var picked = false
    private var pick = -1
    private var lastKey = ' '; private var lastTime = 0L
    private var japanese = false
    private var symbols = false
    private var full = false

    private var tab = Tab.TYPE
    /** What is typed for a tool rather than for the app. */
    private val own = StringBuilder()
    private var finding = false
    private val capturing get() = tab == Tab.NOTE || tab == Tab.CMD || finding

    private var shift = 0
    private var shiftTime = 0L
    private var ctrl = false

    override fun onCreate() {
        super.onCreate()
        store = Store.of(this)
        thread { Gifs.tidy(this); ready(this) ; main.post { if (::face.isInitialized) refresh() } }
        Fetch.closed = { here?.let(::comeBack) }
        val clips = getSystemService(ClipboardManager::class.java)
        clips.addPrimaryClipChangedListener(copied)
    }
    override fun onDestroy() { Fetch.closed = null; getSystemService(ClipboardManager::class.java).removePrimaryClipChangedListener(copied); store.save(); super.onDestroy() }
    private val copied = ClipboardManager.OnPrimaryClipChangedListener {
        val c = runCatching { getSystemService(ClipboardManager::class.java).primaryClip }.getOrNull() ?: return@OnPrimaryClipChangedListener
        if (secret || c.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true) return@OnPrimaryClipChangedListener
        if (c.itemCount > 0) c.getItemAt(0).text?.toString()?.let { t -> store.clip(t); if (t != given) { copy = true; copyTime = SystemClock.uptimeMillis(); furigana(0) { t } } }
        if (tab == Tab.CLIP) refresh()
    }

    override fun onCreateInputView(): View {
        face = Face(this, this)
        cells = Cells(this).apply { visibility = View.GONE }
        fillRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        fill = HorizontalScrollView(this).apply { setBackgroundColor(Color.BLACK); isHorizontalScrollBarEnabled = false; addView(fillRow, ViewGroup.LayoutParams(-2, -1)); visibility = View.GONE }
        val box = object : FrameLayout(this) {
            override fun onMeasure(w: Int, h: Int) {
                super.onMeasure(w, h)
                // The strip is exactly as tall as the top line. Left to choose, it takes the whole screen and the keyboard grows with it.
                fill.measure(View.MeasureSpec.makeMeasureSpec(measuredWidth, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(face.promptTall, View.MeasureSpec.EXACTLY))
            }
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                super.onLayout(changed, l, t, r, b)
                fill.layout(0, 0, r - l, face.promptTall)
                face.cursor.layout(0, 0, 1, 1)
                cells.layout(0, face.promptTall, r - l, face.promptTall + face.keysTall)
            }
        }
        box.addView(face, FrameLayout.LayoutParams(-1, -2)); face.cursor.pivotX = 0f; face.cursor.pivotY = 0f; box.addView(face.cursor, FrameLayout.LayoutParams(1, 1)); box.addView(cells, FrameLayout.LayoutParams(-1, 1)); box.addView(fill, FrameLayout.LayoutParams(-1, 1))
        return FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK); addView(box, FrameLayout.LayoutParams(-1, -2))
            // Android draws its own buttons over the bottom of every keyboard, to switch and to hide it, and takes all taps there.
            // That strip is 48 dp tall, but with swipe navigation Android reports less.
            val strip = (48 * resources.displayMetrics.density).toInt()
            setPadding(0, 0, 0, strip)
            setOnApplyWindowInsetsListener { v, i -> val b = i.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()); v.setPadding(b.left, 0, b.right, maxOf(b.bottom, strip)); i }
        }
    }
    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(i: EditorInfo, again: Boolean) {
        super.onStartInputView(i, again)
        window.window?.navigationBarColor = Color.BLACK
        val same = again && info?.packageName == i.packageName && info?.fieldId == i.fieldId
        info = i
        reset()
        app = i.packageName ?: ""
        val kind = i.inputType and InputType.TYPE_MASK_CLASS; val sort = i.inputType and InputType.TYPE_MASK_VARIATION
        raw = i.inputType == InputType.TYPE_NULL
        val password = kind == InputType.TYPE_CLASS_TEXT && sort in setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) ||
            kind == InputType.TYPE_CLASS_NUMBER && sort == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val terminal = app in TERMINALS || raw
        plain = raw || password && app !in TERMINALS || kind != InputType.TYPE_CLASS_TEXT || sort in setOf(InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
        secret = password || i.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        careful = terminal || app in CODE || i.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
        isTerminal = terminal
        // What was copied a moment ago still counts in the next box.
        if (!same && !(copy && SystemClock.uptimeMillis() - copyTime < 60_000)) hush()
        if (!same) { tab = Tab.TYPE; own.clear(); finding = false; symbols = false; shift = 0; ctrl = false }
        if (!same && back?.let { it.isHere(i) && SystemClock.uptimeMillis() - it.time < 3000 } == true) showGifs()
        numbers = kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE || kind == InputType.TYPE_CLASS_DATETIME
        japanese = !password && store.japanese(app)
        face.height100 = store.height
        face.requestLayout()
        if (!again) clearFill()
        autoShift(); refresh()
    }
    private var isTerminal = false
    private var numbers = false

    override fun onFinishInputView(finishing: Boolean) {
        super.onFinishInputView(finishing); reset(); store.save(); clearFill()
        if (picked) { picked = false; val e = engine; thread { e?.save() } }
    }
    private fun reset() { taps.clear(); kana.clear(); cands = emptyList(); pick = -1; offer = null; prev = null; asTyped = false; undo = null; placed = null; full = false }

    /** If the person moves the cursor out of the word, the word is finished as it stands. */
    override fun onUpdateSelection(os: Int, oe: Int, ns: Int, ne: Int, cs: Int, ce: Int) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce)
        if (ns != ne) { if (!secret && !raw) { copy = false; furigana(150) { currentInputConnection?.getSelectedText(0)?.toString() } } }
        else if (!copy && (os != oe || reading != null)) { val had = reading != null; hush(); if (had) refresh() }
        if ((taps.isNotEmpty() || kana.isNotEmpty()) && !raw) {
            if (cs >= 0 && (ns != ce || ne != ce)) { currentInputConnection?.finishComposingText(); reset(); refresh() }
        } else if (!capturing) { val was = shift; autoShift(); if (taps.isEmpty() && kana.isEmpty()) { if (undo == null) prev = null; if (was != shift || prev == null) refresh() } }
    }

    // Furigana: the reading of kanji that was selected or copied.

    private var reading: String? = null
    private var readFrom = ""
    /** True if it was copied, so it stays when the selection goes. */
    private var copy = false
    private var copyTime = 0L
    /** The last reading that was put on the clipboard. */
    private var given = ""
    private var copiedIt = false
    @Volatile private var readTurn = 0

    /** Reads [get] away from the main thread, after [wait] ms without another change. */
    private fun furigana(wait: Long, get: () -> String?) {
        val turn = ++readTurn
        main.postDelayed({
            if (turn != readTurn) return@postDelayed
            val t = get()?.trim()?.takeIf { it.length <= 2000 && Furigana.has(it) }
            val e = engine
            if (t == null || e == null) { if (reading != null) { hush(); refresh() }; return@postDelayed }
            if (t == readFrom && reading != null) return@postDelayed
            thread {
                val r = runCatching { Furigana.plain(Furigana.read(t) { if (turn == readTurn) e.reading(it) else null }) }.getOrNull()
                main.post { if (turn == readTurn) { copiedIt = false; readFrom = t; reading = r?.takeIf { it != t }; refresh() } }
            }
        }, wait)
    }
    private fun hush() { readTurn++; reading = null; copiedIt = false; copy = false }
    private fun copyReading() {
        given = reading ?: return
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("furigana", given))
        hush(); copiedIt = true; refresh()
    }

    // Typing.

    override fun letter(s: String, x: Float, y: Float) {
        val c = s[0]; hush(); placed = null
        if (capturing) { own.append(s); afterLetter(); refresh(); return }
        if (ctrl) { sendCtrl(c); return }
        if (raw || plain) { currentInputConnection?.commitText(s, 1); afterLetter(); refresh(); return }
        if (c == '\'' && taps.isEmpty()) { symbol(s); return }
        undo = null
        if (taps.isEmpty()) begin()
        taps += Tap(c, x, y)
        currentInputConnection?.setComposingText(word(), 1)
        afterLetter(); refresh()
    }
    private fun word() = String(CharArray(taps.size) { taps[it].c })

    /** Starting to type in the middle of or straight after a word carries on with that word. */
    private fun begin() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(80, 0)?.toString() ?: ""
        val part = before.takeLastWhile { it.isLetter() && it < '\u0250' || it == '\'' }.trimStart('\'')
        asTyped = careful || ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true || part.isEmpty() && before.lastOrNull()?.let { it.isDigit() || it in "_/\\@#:-." } == true
        if (part.isNotEmpty() && part.length < 24) {
            ic.beginBatchEdit(); ic.deleteSurroundingText(part.length, 0); ic.setComposingText(part, 1); ic.endBatchEdit()
            part.forEach { taps += Tap(it) }
        }
        prev = before(before.dropLast(part.length))
    }
    /** The word before the cursor, or null at the start of a sentence. */
    private fun before(text: String): String? {
        val t = text.trimEnd(' ')
        if (t.length == text.length && text.isNotEmpty()) return null
        return t.takeLastWhile { it.isLetter() || it == '\'' }.trim('\'').ifEmpty { null }
    }
    private fun afterLetter() { if (shift == 1) shift = 0 }

    override fun symbol(s: String) {
        hush(); placed = null
        if (capturing) { own.append(s); refresh(); return }
        if (ctrl && s.length == 1) { sendCtrl(s[0]); return }
        val accent = s[0].isLetter()
        if (accent && !raw && !plain) { undo = null; if (taps.isEmpty()) begin(); taps += Tap(s[0]); asTyped = true; currentInputConnection?.setComposingText(word(), 1); afterLetter(); refresh(); return }
        if (kana.isNotEmpty()) commitKana()
        finishWord(s[0] in ".,!?;:", s)
        currentInputConnection?.commitText(s, 1)
        afterLetter(); autoShift(); refresh()
    }

    /** Ends the word: puts in the fix if there is one and [fixing], and remembers the word. */
    private fun finishWord(fixing: Boolean, then: String) {
        if (taps.isEmpty()) return
        val ic = currentInputConnection
        val typed = word()
        val fix = if (fixing && !asTyped) (offer ?: work())?.fix else null
        val last = fix ?: typed
        if (fix != null) ic?.commitText(fix, 1) else ic?.finishComposingText()
        remember(last, fix == null)
        undo = if (fix != null) Triple(typed, fix, then) else null
        taps.clear(); offer = null; asTyped = false
        prev = last.substringAfterLast(' ')
        if (then.isNotBlank()) prev = null
    }
    private fun remember(w: String, asWritten: Boolean, by: Int = 1) {
        if (secret || careful || w.any { !it.isLetter() && it != '\'' && it != ' ' }) return
        val en = english
        val one = w.substringAfterLast(' ')
        store.learn(prev, one, asWritten && en != null && !en.knows(one), by)
    }
    private fun work(): Offer? = english?.offer(taps, prev)

    override fun press(act: Do) {
        hush(); if (act != Do.DEL) placed = null
        when (act) {
            Do.SHIFT -> { val now = SystemClock.uptimeMillis(); shift = if (shift == 0) 1 else if (shift == 1 && now - shiftTime < 350) 2 else 0; shiftTime = now; refresh() }
            Do.SYM -> { symbols = true; refresh() }
            Do.ABC -> { symbols = false; refresh() }
            Do.CTRL -> { ctrl = !ctrl; refresh() }
            Do.EMOJI -> tab(Tab.EMOJI.ordinal)
            Do.ESC -> key(KeyEvent.KEYCODE_ESCAPE)
            Do.UP -> key(KeyEvent.KEYCODE_DPAD_UP)
            Do.DOWN -> key(KeyEvent.KEYCODE_DPAD_DOWN)
            Do.LEFT -> if (kana.isEmpty()) cursor(-1)
            Do.RIGHT -> if (kana.isEmpty()) cursor(1) else { lastKey = ' ' }
            Do.SPACE -> space()
            Do.ENTER -> enter()
            Do.TAB -> tabKey()
            Do.TURN -> turn()
            Do.DEL -> del()
            Do.TEXT, Do.KANA -> {}
        }
    }

    private fun space() {
        if (capturing) { own.append(' '); refresh(); return }
        if (ctrl) { sendCtrl(' '); return }
        if (kana.isNotEmpty()) { if (cands.isNotEmpty()) { pick = (pick + 1) % cands.size; showKana(); refresh() }; return }
        val ic = currentInputConnection ?: return
        if (raw) { ic.commitText(" ", 1); return }
        if (japanese && !symbols && !plain) { ic.commitText("　", 1); return }
        if (shortcut()) return
        finishWord(true, " ")
        ic.commitText(" ", 1)
        autoShift(); refresh()
    }
    /** ";addr" and a space becomes the address. */
    private fun shortcut(): Boolean {
        val all = store.shortcuts; if (all.isEmpty() || secret && plain) return false
        val ic = currentInputConnection ?: return false
        val last = ic.getTextBeforeCursor(40, 0)?.toString()?.takeLastWhile { !it.isWhitespace() } ?: return false
        val to = all[last] ?: return false
        ic.beginBatchEdit(); ic.finishComposingText(); ic.deleteSurroundingText(last.length, 0); ic.commitText("$to ", 1); ic.endBatchEdit()
        reset(); autoShift(); refresh()
        return true
    }

    private fun enter() {
        if (capturing) { useOwn(); return }
        if (kana.isNotEmpty()) { commitKana(); refresh(); return }
        val i = info; val ic = currentInputConnection ?: return
        finishWord(false, "\n"); prev = null
        val action = (i?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        when {
            raw -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            i?.actionLabel != null -> ic.performEditorAction(i.actionId)
            i != null && i.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED -> ic.performEditorAction(action)
            i != null && i.inputType and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0 -> ic.commitText("\n", 1)
            else -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        autoShift(); refresh()
    }

    /** Tab takes the dim text. With nothing on offer it is an ordinary tab. */
    private fun tabKey() {
        if (capturing) { useOwn(); return }
        if (kana.isNotEmpty()) { pick(0); return }
        val o = offer
        if (taps.isNotEmpty() && !raw) { (if (asTyped) o?.rest ?: o?.fix else o?.fix ?: o?.rest)?.let { choose(it); return } }
        else if (!raw && !plain && !careful && !japanese) nexts().firstOrNull()?.let { choose(it); return }
        finishWord(false, "\t")
        if (raw || isTerminal) key(KeyEvent.KEYCODE_TAB) else currentInputConnection?.commitText("\t", 1)
        refresh()
    }
    /** Puts in a suggested word and a space. */
    private fun choose(w: String) {
        val ic = currentInputConnection ?: return
        if (taps.isEmpty()) { val b = ic.getTextBeforeCursor(1, 0)?.lastOrNull(); prev = before(ic.getTextBeforeCursor(80, 0)?.toString() ?: ""); if (b != null && !b.isWhitespace() && b !in "([{\"") ic.commitText(" ", 1) }
        ic.commitText("$w ", 1)
        remember(w, true)
        taps.clear(); offer = null; undo = null; prev = w.substringAfterLast(' '); asTyped = false
        autoShift(); refresh()
    }

    private fun del() {
        if (capturing) { if (own.isNotEmpty()) own.setLength(own.length - Character.charCount(own.codePointBefore(own.length))); refresh(); return }
        val ic = currentInputConnection ?: return
        placed?.let { p ->
            placed = null
            if (ic.getSelectedText(0).isNullOrEmpty() && ic.getTextBeforeCursor(p.length, 0)?.toString() == p) { ic.deleteSurroundingText(p.length, 0); prev = null; autoShift(); refresh(); return }
        }
        undo?.let { (typed, fix, then) ->
            undo = null
            if (ic.getTextBeforeCursor(fix.length + then.length, 0)?.toString() == fix + then) {
                ic.beginBatchEdit(); ic.deleteSurroundingText(fix.length + then.length, 0); ic.setComposingText(typed, 1); ic.endBatchEdit()
                typed.forEach { taps += Tap(it) }; asTyped = true
                prev = null; remember(typed, true, 2); refresh(); return
            }
        }
        if (taps.isNotEmpty()) {
            taps.removeAt(taps.size - 1)
            if (taps.isEmpty()) { ic.commitText("", 1); asTyped = false; autoShift() } else ic.setComposingText(word(), 1)
            refresh(); return
        }
        if (kana.isNotEmpty()) {
            if (pick >= 0) pick = -1 else kana.setLength(kana.length - 1)
            lastKey = ' '; newKana(); return
        }
        if (raw) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); return }
        if (!ic.getSelectedText(0).isNullOrEmpty()) ic.commitText("", 1)
        else {
            val b = ic.getTextBeforeCursor(32, 0)?.toString().orEmpty()
            if (b.isEmpty()) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            else { val it = BreakIterator.getCharacterInstance(); it.setText(b); it.last(); ic.deleteSurroundingText(b.length - it.previous(), 0) }
        }
        prev = null; autoShift(); refresh()
    }
    override fun deleteWords(n: Int) {
        hush(); placed = null
        if (capturing) { repeat(n) { own.setLength(own.trimEnd().dropLastWhile { it != ' ' }.length) }; refresh(); return }
        val ic = currentInputConnection ?: return
        undo = null
        repeat(n) {
            if (kana.isNotEmpty()) { ic.commitText("", 1); reset() }
            else if (taps.isNotEmpty()) { ic.commitText("", 1); taps.clear(); offer = null; asTyped = false }
            else if (raw) sendCtrl('w')
            else { val b = ic.getTextBeforeCursor(200, 0)?.toString().orEmpty(); val space = b.trimEnd(); val it = BreakIterator.getWordInstance(); it.setText(space); it.last(); val cut = it.previous().let { c -> if (c < 0) 0 else c }; ic.deleteSurroundingText(b.length - cut, 0) }
        }
        prev = null; autoShift(); refresh()
    }
    override fun cursor(steps: Int) {
        hush()
        if (capturing) return
        val ic = currentInputConnection ?: return
        if (kana.isNotEmpty()) commitKana()
        if (taps.isNotEmpty()) { ic.finishComposingText(); taps.clear(); offer = null }
        val at = if (raw || isTerminal) null else ic.getExtractedText(ExtractedTextRequest(), 0)?.takeIf { it.text != null && it.selectionEnd in 0..it.text.length }
        if (at != null) {
            var i = at.selectionEnd; val t = at.text
            repeat(kotlin.math.abs(steps)) { i = if (steps < 0) (if (i > 0) Character.offsetByCodePoints(t, i, -1) else 0) else if (i < t.length) Character.offsetByCodePoints(t, i, 1) else i }
            ic.setSelection(at.startOffset + i, at.startOffset + i)
        } else repeat(kotlin.math.abs(steps)) { sendDownUpKeyEvents(if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT) }
        prev = null; undo = null; refresh()
    }
    private fun key(code: Int) { if (capturing) return; currentInputConnection?.finishComposingText(); reset(); sendDownUpKeyEvents(code); refresh() }
    private fun sendCtrl(c: Char) {
        ctrl = false
        val ic = currentInputConnection ?: return
        ic.finishComposingText(); reset()
        val code = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(charArrayOf(c.lowercaseChar()))?.firstOrNull()?.keyCode ?: return
        val t = SystemClock.uptimeMillis(); val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        for (a in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) ic.sendKeyEvent(KeyEvent(t, t, a, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE))
        refresh()
    }

    private fun autoShift() {
        if (shift == 2) return
        val i = info; val ic = currentInputConnection
        shift = if (i == null || ic == null || plain || careful || japanese || capturing || taps.isNotEmpty() || i.inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) 0
            else if (ic.getCursorCapsMode(i.inputType or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0) 1 else 0
    }

    // Japanese.

    override fun kana(key: Char, way: Int, flick: String) {
        hush()
        if (key !in Kana.flick) { val s = if (way == Face.TAP) key else flick.getOrNull(way - 1) ?: return; numberKey(s); return }
        val now = SystemClock.uptimeMillis()
        if (capturing) { own.append(if (way == Face.TAP) key else flick[way - 1]); refresh(); return }
        if (pick >= 0) commitKana()
        if (way == Face.TAP && key == lastKey && now - lastTime < 900 && kana.isNotEmpty()) kana.setCharAt(kana.length - 1, Kana.again(key, kana.last()))
        else kana.append(if (way == Face.TAP) key else flick.getOrNull(way - 1) ?: key)
        lastKey = if (way == Face.TAP) key else ' '; lastTime = now
        newKana()
    }
    /** Numbers typed in Japanese are offered in both widths; anywhere else they go straight in. */
    private fun numberKey(c: Char) {
        if (capturing) { own.append(c); refresh(); return }
        if (japanese && !plain && (c.isDigit() || kana.isNotEmpty())) { if (pick >= 0) commitKana(); kana.append(c); lastKey = ' '; newKana() }
        else { currentInputConnection?.commitText(c.toString(), 1); refresh() }
    }
    private fun turn() {
        if (capturing) { if (own.isNotEmpty()) own.setCharAt(own.length - 1, Kana.turn(own.last())); refresh(); return }
        if (kana.isEmpty()) return
        pick = -1; kana.setCharAt(kana.length - 1, Kana.turn(kana.last())); lastKey = ' '; newKana()
    }
    private fun newKana() { pick = -1; cands = Kana.candidates(kana.toString(), engine); if (kana.isEmpty()) full = false; showKana(); refresh() }
    private fun showKana() {
        if (raw) return
        val c = cands.getOrNull(pick)
        currentInputConnection?.setComposingText(if (c == null) kana else c.text + kana.substring(c.used.coerceAtMost(kana.length)), 1)
    }
    /** Puts in the chosen candidate, or the kana as typed. If it covers only the start of the kana, the rest stays to be converted. */
    private fun commitKana(which: Int = pick) {
        val c = cands.getOrNull(which); val ic = currentInputConnection
        ic?.commitText(c?.text ?: kana.toString(), 1)
        if (c != null && !secret) { engine?.chosen(c); picked = true }
        val rest = if (c != null) kana.substring(c.used.coerceAtMost(kana.length)) else ""
        kana.clear(); kana.append(rest); pick = -1; lastKey = ' '
        cands = Kana.candidates(rest, engine); full = full && rest.isNotEmpty()
        if (rest.isNotEmpty()) showKana()
    }

    override fun otherLanguage() {
        if (kana.isNotEmpty()) commitKana()
        currentInputConnection?.finishComposingText(); taps.clear(); offer = null
        japanese = !japanese; symbols = false; shift = 0
        if (app.isNotEmpty() && !secret) store.japanese(app, japanese)
        autoShift(); refresh()
    }

    // The tools.

    override fun tab(i: Int) {
        val t = Tab.entries[i]
        if (kana.isNotEmpty()) commitKana()
        currentInputConnection?.finishComposingText(); taps.clear(); offer = null
        if (t != tab) { own.clear(); finding = false; symbols = false }
        else if (t == Tab.EMOJI || t == Tab.GIF) { finding = false; own.clear() }
        tab = t; full = false; shift = 0
        if (t == Tab.GIF) openGifs()
        if (t == Tab.TYPE) autoShift()
        refresh()
    }
    private fun answer(): String? = if (tab != Tab.CMD) null else lastRun.let { (q, a) -> if (q == own.toString()) a else Commands.run(own.toString()).also { lastRun = own.toString() to it } }
    private var lastRun: Pair<String, String?> = "" to null
    private fun useOwn() {
        when (tab) {
            Tab.CMD -> { val a = answer()?.takeIf { !Commands.isHint(it) } ?: return; currentInputConnection?.commitText(a, 1); own.clear() }
            Tab.NOTE -> { if (own.isNotBlank()) saveNote(own.toString().trim()); return }
            Tab.EMOJI -> { emoji?.find(own.toString())?.firstOrNull()?.let(::putEmoji); own.clear(); finding = false }
            Tab.GIF -> { gifWant = own.toString().trim(); own.clear(); finding = false }
            else -> {}
        }
        refresh()
    }
    /** What "task order plate fri 2pm" should become. The launcher finds the time in it. */
    private fun task(s: String) = Regex("task[\\s　]+(\\S.*)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).matchEntire(s.trim())?.groupValues?.get(1)
    private fun saveNote(s: String) {
        val task = task(s)
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, task ?: s).setComponent(ComponentName("local.clilauncher", "local.clilauncher." + if (task != null) "ShareTask" else "ShareNote")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(i) }.isSuccess) { own.clear(); tab = Tab.TYPE; refresh() } else Toast.makeText(this, "CLI Launcher isn't installed", Toast.LENGTH_SHORT).show()
    }
    private fun putEmoji(e: String) { placed = null; currentInputConnection?.commitText(e, 1); if (e.length < 12 && e !in Emoji.KAOMOJI && !secret) store.emoji = listOf(e) + (store.emoji - e) }
    /** Puts in a picture. It starts on a line of its own, or its first row would sit further along than the rest. */
    private fun putPicture(p: String) {
        if (isTerminal) { Toast.makeText(this, "Not in a terminal: it would run every line", Toast.LENGTH_SHORT).show(); return }
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(1, 0)
        val all = if (before.isNullOrEmpty() || before.last() == '\n') p else "\n" + p
        ic.commitText(all, 1); placed = all; undo = null
    }
    /** What the emoji tab shows. */
    private enum class Page(val label: String) { EMOJI("emoji"), FACES("(^_^)"), ART("art") }
    private var page = Page.EMOJI

    // GIFs from the person's own folder, and from CLI GIFs. How the two apps talk is in gifs.md.

    private var gifs: List<Gif>? = null
    private var gifsRead = false
    private var gifTurn = 0
    /** Shows only the GIFs with this in their name. */
    private var gifWant = ""
    private var sending = false
    /** The box that was left to choose a folder or a GIF. */
    private class Left(private val app: String?, private val field: Int) { val time = SystemClock.uptimeMillis(); fun isHere(i: EditorInfo) = i.packageName == app && i.fieldId == field }
    private var left: Left? = null
    /** How often the GIF from CLI GIFs was refused by that box. */
    private var tries = 0

    /** Reads the folder again, as there may be new ones in it. */
    private fun openGifs() {
        gifWant = ""; val turn = ++gifTurn; val at = Gifs.folder(this)
        if (at == null) { gifs = null; gifsRead = true; return }
        gifsRead = false
        thread { val l = Gifs.list(this, at); main.post { if (turn == gifTurn) { gifs = l; gifsRead = true; refresh() } } }
    }
    private fun takesGifs(i: EditorInfo?) = i?.contentMimeTypes?.any { ClipDescription.compareMimeTypes(Gifs.TYPE, it) } == true
    private fun leave(i: Intent) { left = info?.let { Left(it.packageName, it.fieldId) }; tries = 0; Fetch.open = true; startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    /** Android's own page for choosing a folder. */
    private fun chooseFolder() = leave(Fetch.folder(this))
    private fun sendGif(g: Gif) {
        val box = info ?: return
        if (sending) return
        sending = true; val from = Left(box.packageName, box.fieldId)
        thread {
            val f = Gifs.copy(this, g.at)
            main.post { sending = false; if (f == null) Toast.makeText(this, "That GIF can't be read, or it is over 20 MB", Toast.LENGTH_SHORT).show() else if (info?.let(from::isHere) == true) give(f, box) }
        }
    }
    /** Whether the app took the GIF. */
    private fun put(f: File, box: EditorInfo): Boolean {
        placed = null; undo = null
        val c = InputContentInfo(Gifs.address(f), ClipDescription("GIF", arrayOf(Gifs.TYPE)))
        return takesGifs(box) && currentInputConnection?.commitContent(c, InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null) == true
    }
    /** Hands the GIF to the app, or opens Android's share menu if the app takes none from a keyboard. */
    private fun give(f: File, box: EditorInfo) { if (!put(f, box)) startActivity(Gifs.share(f)) }
    override fun onStartInput(i: EditorInfo, again: Boolean) { super.onStartInput(i, again); inputTurn++; here = i; android.util.Log.i("TRY", "t$inputTurn start ${i.packageName}"); comeBack(i) }
    /** The box that has the keyboard, shown or not. */
    private var here: EditorInfo? = null
    /** Back from choosing: the keyboard shows again with the GIFs, or puts in the GIF from CLI GIFs.
     *  Android may start the box again before or after Fetch has its answer, so both of them come here. */
    private fun comeBack(i: EditorInfo) {
        if (Fetch.open || left?.isHere(i) != true) return
        // The app gets a moment to settle first.
        val turn = inputTurn
        main.postDelayed({
            if (turn != inputTurn || Fetch.open || left == null) return@postDelayed
            val f = Fetch.waiting?.takeIf { takesGifs(i) }
            if (f != null) {
                val start = SystemClock.uptimeMillis()
                val ok = put(f, i); android.util.Log.i("TRY", "attempt ${tries + 1} $ok after ${SystemClock.uptimeMillis() - start} ms")
                if (ok) Fetch.done()
                // An app that has just come back often starts its box twice, and the first one is dead before Android says so. So this tries again.
                // After a slow no the GIF may still arrive, so it isn't sent twice. Then, and if it never works, the top line offers it.
                else if (++tries < 10 && SystemClock.uptimeMillis() - start < 1000) { comeBack(i); return@postDelayed }
                tab = Tab.TYPE
            } else { back = Left(i.packageName, i.fieldId); showGifs() }
            left = null; requestShowSelf(0); refresh()
        }, 200)
    }
    private fun showGifs() { tab = Tab.GIF; openGifs() }
    /** The box to show the GIFs in, if the keyboard has to come up again for it. */
    private var back: Left? = null
    override fun onFinishInput() { inputTurn++; here = null; super.onFinishInput() }
    private var inputTurn = 0

    override fun pick(i: Int) {
        when {
            i == Bit.MORE -> { full = !full; refresh() }
            i == Bit.RESULT -> useOwn()
            i == Bit.COPY -> copyReading()
            i == Bit.GIVE -> { val f = Fetch.waiting; val b = info; left = null; Fetch.done(); if (f != null && b != null) give(f, b); refresh() }
            i == Bit.FIND -> { finding = true; refresh() }
            finding && tab == Tab.GIF -> {}
            finding -> { emoji?.find(own.toString())?.getOrNull(i)?.let { putEmoji(it) } }
            tab != Tab.TYPE -> {}
            kana.isNotEmpty() -> if (i >= 0) { commitKana(i); refresh() }
            i == Bit.TYPED -> { val w = word(); currentInputConnection?.commitText("$w ", 1); remember(w, true, 2); taps.clear(); offer = null; asTyped = false; prev = w; autoShift(); refresh() }
            i == Bit.FIX -> offer?.fix?.let(::choose)
            i == Bit.REST -> offer?.rest?.let(::choose)
            i >= 0 -> (if (taps.isEmpty()) nexts().getOrNull(i) else offer?.others?.getOrNull(i))?.let(::choose)
        }
    }
    private fun nexts(): List<String> {
        val ic = currentInputConnection ?: return emptyList()
        val b = ic.getTextBeforeCursor(80, 0)?.toString() ?: ""
        val last = b.trimEnd().lastOrNull()
        val start = last == null || last in ".!?" || b.trimEnd(' ').endsWith('\n')
        return english?.next(if (start) null else before("$b "))?.map { w -> if (shift > 0 || start) w.replaceFirstChar { it.uppercase() } else w } ?: emptyList()
    }

    /** Draws everything from the state above. */
    private fun refresh() {
        if (!::face.isInitialized) return
        if (seen != store.version) { english?.let { it.learned(store.words, store.pairs); seen = store.version } }
        val f = face
        f.shift = shift; f.ctrl = ctrl; f.japanese = japanese; f.tab = tab.ordinal
        f.tabs = Tab.entries.map { if (it == Tab.TYPE) (if (japanese) "ja" else "en") else it.label }
        val left = ArrayList<Bit>(); val right = ArrayList<Bit>()
        f.sign = if (tab == Tab.EMOJI && !finding && page == Page.ART) "art>" else tab.sign; f.caret = tab == Tab.TYPE || capturing
        when {
            tab == Tab.CLIP -> left += Bit("tap to paste, hold to delete", Ink.DIM)
            tab == Tab.TEXT -> left += Bit("your shortcuts", Ink.DIM)
            tab == Tab.EMOJI && !finding && page == Page.ART -> left += Bit("tap to type, del takes it out", Ink.DIM)
            tab == Tab.GIF && !finding -> {
                val n = gifs?.size ?: 0
                if (n > 0) left += Bit(if (gifWant.isEmpty()) "tap here to search" else "${gifWant.take(14)}: ${Gifs.find(gifs!!, gifWant).size} of $n", Ink.DIM, Bit.FIND)
                else if (gifsRead && gifs == null) left += Bit("your own GIFs, from a folder", Ink.DIM)
                if (n > 0 && !takesGifs(info)) right += Bit("a tap opens share", Ink.WARN)
            }
            tab == Tab.EMOJI && !finding -> left += Bit("tap here to search", Ink.DIM, Bit.FIND)
            capturing -> {
                val a = answer()
                left += Bit(own.toString().let { if (tab == Tab.NOTE) end(it, if (task(it) != null) 20 else 24) else if (a != null && it.length + a.length > 34 && it.length > 10) "…" + it.takeLast(9) else it.takeLast(24) }, Ink.LIGHT, Bit.TYPED)
                if (tab == Tab.GIF) right += Bit("[ ${Gifs.find(gifs.orEmpty(), own.toString()).size} found ]", Ink.WARN, Bit.RESULT)
                else if (tab == Tab.EMOJI) emoji?.find(own.toString())?.take(12)?.forEachIndexed { i, e -> right += Bit(e, Ink.GREEN, i) }
                else if (tab == Tab.NOTE) { if (own.isNotBlank()) right += Bit(if (task(own.toString()) != null) "[ save task ]" else "[ save ]", Ink.WARN, Bit.RESULT) }
                else if (a != null) right += if (Commands.isHint(a)) Bit(a, Ink.DIM, wrap = true) else Bit("[ $a ]", Ink.WARN, Bit.RESULT, wrap = true)
            }
            kana.isNotEmpty() -> {
                left += Bit(kana.toString().let { if (it.length > 7) "…" + it.takeLast(6) else it }, Ink.LIGHT, Bit.TYPED)
                cands.forEachIndexed { i, c -> if (i < 12) right += Bit(c.text, if (i == pick || pick < 0 && i == 0) Ink.LIGHT else Ink.GREEN, i, ruby(c)) }
                right += Bit(if (full) "▲" else "▼", Ink.GREEN, Bit.MORE)
            }
            taps.isNotEmpty() && !plain -> {
                val typed = word(); val o = work(); offer = o
                left += Bit(typed, Ink.LIGHT, Bit.TYPED)
                if (o != null) {
                    val fix = if (asTyped) null else o.fix
                    if (fix != null) { left += Bit(" → ", Ink.DIM); left += Bit(fix, Ink.GREEN, Bit.FIX) } else if (o.rest != null) left += Bit(o.rest.substring(typed.length.coerceAtMost(o.rest.length)), Ink.DIM, Bit.REST)
                    o.others.forEachIndexed { i, w -> right += Bit(w, Ink.DIM, i) }
                }
            }
            tab == Tab.TYPE && Fetch.waiting != null && takesGifs(info) -> right += Bit("[ put the GIF in ]", Ink.WARN, Bit.GIVE)
            reading != null && !secret -> {
                val one = readFrom.replace('\n', ' ')
                left += Bit(if (one.length > 8) one.take(4) + "…" else one, Ink.DIM)
                right += Bit("[ ${reading!!.replace('\n', ' ')} ]", Ink.WARN, Bit.COPY, wrap = true)
            }
            copiedIt -> left += Bit("reading copied", Ink.DIM)
            !plain && !careful && !japanese -> nexts().take(4).forEachIndexed { i, w -> right += Bit(w, Ink.DIM, i) }
        }
        f.left = left; f.right = right
        val terminal = isTerminal && !capturing
        f.show(when {
            numbers && !capturing && !symbols -> Layout.pad
            japanese && tab == Tab.TYPE -> if (symbols) Layout.pad else Layout.kana
            symbols -> if (terminal) Layout.symTerm else Layout.sym
            else -> if (terminal) Layout.abcTerm else Layout.abc
        })
        panel()
    }
    /** The end of [s] in the room of [n] letters, so that the button after it still fits. A Japanese one counts as two. */
    private fun end(s: String, n: Int): String { var room = n; val t = s.takeLastWhile { c -> room -= if (c < '\u1100') 1 else 2; room >= 0 }; return if (t.length == s.length) s else "…" + t.drop(1).trimStart { it.isLowSurrogate() } }
    private fun ruby(c: Cand) = if (c.text.any { it in '\u4e00'..'\u9fff' || it == '々' }) c.reading else ""

    private fun panel() {
        val bottom = listOf("abc", "del", "enter")
        val press: (String) -> Unit = { b -> when (b) { "del" -> del(); "enter" -> enter(); "abc" -> tab(0); "find" -> { finding = true; refresh() }; 
            "online" -> leave(Fetch.search(this, takesGifs(info)))
            "clear all" -> { store.clips = emptyList(); refresh() }; "edit" -> startActivity(Intent(this, Settings::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); else -> Page.entries.firstOrNull { it.label == b }?.let { page = it; refresh() } } }
        // A list keeps its place until another one is shown.
        val now = listOf(tab, page, gifWant); val was = cells.visibility == View.VISIBLE && shown == now
        shown = now
        when {
            full && kana.isNotEmpty() -> cells.show(cands.map { Cells.Item(it.text, ruby(it)) }, 0) { i -> commitKana(i); refresh() }
            tab == Tab.CLIP -> { val l = store.clips; cells.show(l.map { Cells.Item(it) }, 1, listOf("clear all") + bottom, was, press, { i -> store.clips = store.clips - l[i]; refresh() }) { i -> currentInputConnection?.commitText(l[i], 1) } }
            tab == Tab.TEXT -> { val l = store.shortcuts.entries.toList(); cells.show(l.map { Cells.Item(it.value, it.key) }, 1, listOf("edit") + bottom, was, press) { i -> currentInputConnection?.commitText(l[i].value, 1) } }
            tab == Tab.EMOJI && !finding -> {
                val others = Page.entries.filter { it != page }.map { it.label }
                when (page) {
                    Page.EMOJI -> { val l = shownEmoji(was); cells.show(l.map { Cells.Item(it) }, 8, others + "find" + bottom, was, press) { i -> putEmoji(l[i]) } }
                    Page.FACES -> cells.show(Emoji.KAOMOJI.map { Cells.Item(it) }, 3, others + "find" + bottom, was, press) { i -> putEmoji(Emoji.KAOMOJI[i]) }
                    Page.ART -> cells.show(pictures.map { Cells.Item(it.second, it.first) }, 4, others + bottom, was, press, pictures = true) { i -> putPicture(pictures[i].second) }
                }
            }
            tab == Tab.GIF && !finding -> {
                val foot = (if (app != Gifs.SEARCH && Gifs.canSearch(this)) listOf("online") else emptyList()) + bottom
                val l = gifs?.let { Gifs.find(it, gifWant) }
                if (gifsRead && l == null) cells.show(listOf(Cells.Item(if (Gifs.folder(this) == null) "[ choose the folder with your GIFs ]" else "[ the folder is gone: choose another ]", color = Ink.WARN)), 1, foot, was, press) { chooseFolder() }
                else cells.show(l.orEmpty().map { Cells.Item(it.name, gif = it.at) }, 3, foot, was, press, pictures = true, empty = if (!gifsRead) "reading the folder…" else if (gifWant.isEmpty()) "no GIFs in the folder yet" else "no GIF with that in its name") { i -> sendGif(l!![i]) }
            }
            else -> { cells.visibility = View.GONE; face.covered = false; return }
        }
        cells.visibility = View.VISIBLE; face.covered = true
    }
    private var shown = listOf<Any>()
    private var emojiList = listOf<String>()
    private fun shownEmoji(keep: Boolean): List<String> { if (!keep || emojiList.isEmpty()) emojiList = store.emoji.take(24).let { r -> r + (emoji?.list ?: emptyList()) }; return emojiList }

    // Password managers. They draw the suggestions themselves, and the keyboard never sees what is in them.

    override fun onCreateInlineSuggestionsRequest(extras: Bundle): InlineSuggestionsRequest {
        val d = resources.displayMetrics.density
        val blank = Icon.createWithResource(this, R.drawable.chip)
        // It has to fit in the top line, however large the person has made everything on the phone.
        chipTall = minOf((38 * d).toInt(), (if (::face.isInitialized) face.promptTall else Face.PROMPT.toInt()) - 8)
        val style = InlineSuggestionUi.newStyleBuilder()
            .setSingleIconChipStyle(ViewStyle.Builder().setBackground(blank).setPadding(0, 0, 0, 0).build())
            .setChipStyle(ViewStyle.Builder().setBackground(blank).setPadding((12 * d).toInt(), 0, (12 * d).toInt(), 0).build())
            .setStartIconStyle(ImageViewStyle.Builder().setLayoutMargin(0, 0, 0, 0).build())
            .setTitleStyle(TextViewStyle.Builder().setTextColor(Ink.GREEN).setTextSize(14f).setTypeface("monospace", 0).setLayoutMargin((6 * d).toInt(), 0, (4 * d).toInt(), 0).build())
            .setSubtitleStyle(TextViewStyle.Builder().setTextColor(Ink.DIM).setTextSize(12f).setTypeface("monospace", 0).setLayoutMargin(0, 0, (4 * d).toInt(), 0).build())
            .setEndIconStyle(ImageViewStyle.Builder().setLayoutMargin(0, 0, 0, 0).build()).build()
        val spec = InlinePresentationSpec.Builder(Size((60 * d).toInt(), chipTall), Size((280 * d).toInt(), chipTall)).setStyle(UiVersions.newStylesBuilder().addStyle(style).build()).build()
        return InlineSuggestionsRequest.Builder(listOf(spec)).setMaxSuggestionCount(6).build()
    }
    override fun onInlineSuggestionsResponse(r: InlineSuggestionsResponse): Boolean {
        clearFill()
        if (r.inlineSuggestions.isEmpty()) return true
        val turn = ++fillTurn
        r.inlineSuggestions.forEachIndexed { i, s ->
            s.inflate(this, Size(ViewGroup.LayoutParams.WRAP_CONTENT, chipTall), mainExecutor) { v ->
                if (v == null || turn != fillTurn || !::fill.isInitialized) return@inflate
                showFill(v, i)
            }
        }
        return true
    }
    /** Puts one suggestion in the top line. It comes with its size set. It has none of its own, so without that it is 0 wide and as tall as the screen. */
    internal fun showFill(v: View, i: Int) {
        fillRow.addView(v, i.coerceAtMost(fillRow.childCount), LinearLayout.LayoutParams(v.layoutParams.width, v.layoutParams.height).apply { marginStart = (6 * resources.displayMetrics.density).toInt() })
        fill.visibility = View.VISIBLE
    }
    private var fillTurn = 0
    /** How tall the suggestions were asked to be. */
    private var chipTall = 0
    private fun clearFill() { fillTurn++; if (::fill.isInitialized) { fillRow.removeAllViews(); fill.visibility = View.GONE } }

    companion object {
        val TERMINALS = setOf("com.termux", "org.connectbot", "com.sonelli.juicessh", "com.server.auditor.ssh.client", "org.connectbot.debug", "jackpal.androidterm", "yarolegovich.materialterminal", "com.offsec.nhterm", "com.android.virtualization.terminal")
        val CODE = setOf("local.clilauncher", "com.foxdebug.acode", "com.foxdebug.acodefree", "io.spck", "com.rhmsoft.edit", "com.aor.droidedit", "com.termux.styling", "io.github.rosemoe.sora.app", "com.itsaky.androidide")
        @Volatile var english: English? = null
        @Volatile var emoji: Emoji? = null
        @Volatile var pictures = listOf<Pair<String, String>>()
        @Volatile var engine: Engine? = null
        private var tried = false
        @Synchronized fun ready(c: android.content.Context) {
            if (english == null) english = English(c.assets.open("en.txt"), c.assets.open("en2.txt"))
            if (emoji == null) emoji = android.graphics.Paint().let { p -> Emoji(c.assets.open("emoji.txt"), p::hasGlyph) }
            if (pictures.isEmpty()) pictures = Emoji.pictures(c.assets.open("pictures.txt"))
            kanji(c)
        }
        /** Loads only the kanji engine, or waits for it. */
        fun kanji(c: android.content.Context): Engine? = synchronized(Mozc::class.java) { if (engine == null && !tried) { tried = true; engine = Mozc.load(c.applicationContext) }; engine }
    }
}
