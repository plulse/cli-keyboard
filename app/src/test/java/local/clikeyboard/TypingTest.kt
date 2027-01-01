package local.clikeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Types on the real keyboard into a real text box, at the Flip 7's size. Pictures go to app/build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h960dp-420dpi")
class TypingTest {
    class Board : Keyboard() {
        var line: InputConnection? = null
        override fun getCurrentInputConnection(): InputConnection? = line
    }
    private lateinit var board: Board
    private lateinit var box: EditText
    private lateinit var view: View
    private lateinit var face: Face
    private lateinit var info: EditorInfo
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun start() {
        Store.reset(); Fetch.done(); Fetch.open = false; Keyboard.ready(app)
        Keyboard.english!!.learned(emptyMap(), emptyMap())
        board = Robolectric.buildService(Board::class.java).create().get()
        view = board.onCreateInputView()
        face = find(view)!!
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(view, android.view.ViewGroup.LayoutParams(-1, -2))
        open(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
    }
    private inline fun <reified T : View> find(v: View): T? { val q = ArrayDeque(listOf(v)); while (q.isNotEmpty()) { val x = q.removeFirst(); if (x is T) return x; if (x is ViewGroup) for (i in 0 until x.childCount) q += x.getChildAt(i) }; return null }
    private fun open(type: Int, name: String = "app.one", options: Int = 0) {
        box = object : EditText(app) { override fun onSelectionChanged(s: Int, e: Int) { super.onSelectionChanged(s, e) } }
        box.inputType = if (type == InputType.TYPE_NULL) InputType.TYPE_CLASS_TEXT else type
        info = EditorInfo(); board.line = box.onCreateInputConnection(info)!!
        info.packageName = name; info.inputType = type; info.imeOptions = options
        board.onStartInputView(info, false); lay()
    }
    private fun lay() { view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST)); view.layout(0, 0, 1080, view.measuredHeight) }
    private var clock = 1000L
    private fun send(a: Int, x: Float, y: Float) { val e = MotionEvent.obtain(clock, clock, a, x, y, 0); face.onTouchEvent(e); e.recycle() }
    private fun touch(x: Float, y: Float, dx: Float = 0f, dy: Float = 0f, hold: Long = 0) {
        send(MotionEvent.ACTION_DOWN, x, y); if (hold > 0) pass(hold)
        if (dx != 0f || dy != 0f) for (i in 1..4) send(MotionEvent.ACTION_MOVE, x + dx * i / 4, y + dy * i / 4)
        send(MotionEvent.ACTION_UP, x + dx, y + dy); pass(5); lay()
    }
    private fun pass(ms: Long) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }
    private fun key(label: String, dx: Float = 0f, dy: Float = 0f, hold: Long = 0) { val k = face.layout.keys.first { it.label == label }; touch(k.x + k.w / 2, 108 + (k.row + .5f) * 135, dx, dy, hold) }
    private fun type(s: String) = s.forEach { if (it == ' ') key("space") else key(it.toString()) }
    private fun tab(i: Int) = touch((i + .5f) * 1080 / 7, face.height - 40f)
    private val text get() = box.text.toString()
    private fun shot(name: String) { val b = Bitmap.createBitmap(1080, view.measuredHeight, Bitmap.Config.ARGB_8888); view.draw(Canvas(b)); File("build/shots").mkdirs(); File("build/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    @Test fun fixesOnSpaceAndCapitalises() { type("helko wprld "); assertEquals("Hello world ", text) }
    @Test fun backspacePutsMyWordBack() { type("so wprld "); key("del"); assertEquals("So wprld", text); type(" "); assertEquals("So wprld ", text); type("wprld "); assertEquals("So wprld wprld ", text) }
    @Test fun showsAndTakesTheDimText() { type("keybo"); shot("1-english"); key("tab"); assertEquals("Keyboard ", text) }
    @Test fun nothingUnderAndroidsOwnButtons() {
        val strip = (48 * app.resources.displayMetrics.density).toInt()
        for (reported in listOf(0, 46, strip + 20)) {
            val i = android.view.WindowInsets.Builder().setInsets(android.view.WindowInsets.Type.navigationBars(), android.graphics.Insets.of(0, 0, 0, reported)).build()
            view.dispatchApplyWindowInsets(i); lay()
            assertEquals("reported $reported", maxOf(strip, reported), view.height - face.height)
        }
    }
    @Test fun spaceShowsTheNextLanguage() {
        val k = face.layout.keys.first { it.label == "space" }; val y = 108 + (k.row + .5f) * 135
        send(MotionEvent.ACTION_DOWN, k.x + 100, y); send(MotionEvent.ACTION_MOVE, k.x + 250, y); shot("9-swiping"); assertTrue(face.layout === Layout.abc)
        send(MotionEvent.ACTION_UP, k.x + 250, y); assertTrue(face.layout === Layout.kana)
    }
    @Test fun passwordSuggestionsFitTheTopLine() {
        // Android sends a suggestion as a surface with its size set. This is the same kind of view.
        val chip = android.view.SurfaceView(app).apply { layoutParams = ViewGroup.LayoutParams(300, 100) }
        val tall = view.height; board.showFill(chip, 0); lay()
        val at = android.graphics.Rect(0, 0, chip.width, chip.height); (view as ViewGroup).offsetDescendantRectToMyCoords(chip, at)
        assertEquals("the keyboard must not grow", tall, view.height)
        assertEquals("the suggestion keeps its size", "300x100", "${at.width()}x${at.height()}")
        assertTrue("the suggestion is at $at, but the top line ends at ${face.promptTall}", at.top >= 0 && at.bottom <= face.promptTall)
    }
    @Test fun nextWord() { type("thank "); val b = text; key("tab"); assertEquals(b + "you ", text) }
    @Test fun missedSpace() { type("one ofthe "); assertEquals("One of the ", text) }
    @Test fun swipeDownForSymbols() { type("a "); key("q", dy = 90f); key("d", dy = 90f); key("m", dy = 90f); assertEquals("A 1$!", text) }
    @Test fun holdForAccents() { type("caf"); val k = face.layout.keys.first { it.label == "e" }; touch(k.x + 54, 108 + 60f, dx = 104f, hold = 400); type(" "); assertEquals("Café ", text) }
    @Test fun slidesTheCursorAndDeletesWords() {
        type("one two three "); key("space", dx = -34f * 6, hold = 400); type("x"); assertEquals("One two xthree ".length, text.length); assertTrue(text, text.contains("x") && !text.endsWith("x"))
        box.setText("one two three "); box.setSelection(14); key("del", dx = -170f); assertTrue(text, text.trim() == "one two" || text.trim() == "one")
    }
    @Test fun terminalGetsPlainKeys() { open(InputType.TYPE_NULL, "com.termux"); assertEquals(5, face.layout.rows); shot("2-terminal"); type("sl teh"); assertEquals("sl teh", text) }
    @Test fun codeAppsAreLeftAlone() { open(InputType.TYPE_CLASS_TEXT, "local.clilauncher"); type("teh "); assertEquals("teh ", text) }
    @Test fun passwordsAreNeverLearned() {
        open(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); type("zqxv zqxv "); open(InputType.TYPE_CLASS_TEXT, options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING); type("zqxv zqxv ")
        assertTrue(Store.of(app).words.isEmpty() && Store.of(app).pairs.isEmpty())
    }
    @Test fun learnsNewWords() { type("so plulse "); key("del"); type(" "); assertTrue(Store.of(app).words.toString(), Store.of(app).words.keys.any { it.equals("plulse", true) }) }
    @Test fun flickAndConvertWidths() {
        type("a "); box.setText(""); key("space", dx = 200f)
        key("な"); key("は", dx = -90f); key("か", dy = 90f); key("小゛゜"); shot("3-japanese")
        assertEquals("なひご", text); key("space"); key("space"); assertEquals("ナヒゴ", text); key("enter"); assertEquals("ナヒゴ", text)
    }
    @Test fun repeatedTapsChangeKana() { key("space", dx = 200f); key("か"); key("か"); key("か"); assertEquals("く", text); key("→"); key("か"); assertEquals("くか", text) }
    @Test fun datesInJapanese() { key("space", dx = 200f); key("か", dx = -90f); key("や", dy = 90f); key("小゛゜"); key("あ", dy = -90f); touch(1040f, 50f); shot("4-candidates"); assertEquals("きょう", text) }
    @Test fun remembersTheLanguageOfEachApp() { key("space", dx = 200f); open(InputType.TYPE_CLASS_TEXT, "app.two"); assertTrue(face.layout === Layout.abc); open(InputType.TYPE_CLASS_TEXT, "app.one"); assertTrue(face.layout === Layout.kana) }
    @Test fun unitsAndCommands() {
        assertEquals("en clip text emoji gif note cmd", face.tabs.joinToString(" ")); tab(6); key("q", dy = 90f); key("w", dy = 90f); type(" ft m"); shot("5-units"); key("enter"); assertEquals("3.6576 m", text)
        type("upper abc"); key("enter"); assertEquals("3.6576 mABC", text)
    }
    @Test fun steelAndBolts() {
        fun own(s: String) { board.tab(0); board.tab(6); s.forEach { board.symbol(it.toString()) }; lay() }
        own("bolt m12"); shot("10-bolt"); own("weight 310ub40.4 6m x4"); shot("11-section")
        own("bolt 1 1/2"); shot("18-inch-bolt"); own("tap 1 1/2"); shot("19-inch-tap")
        for (room in 300..900 step 10) face.lines("1 1/2-6 UNC: 34 mm drill, 1 1/2-12 UNF: 36 mm drill", 31f, room.toFloat()).let { l -> assertTrue("$l", l.none { it.startsWith("1/2") }) }
        own("310ub"); shot("12-hint"); key("enter"); assertEquals("a hint is not put in the text", "", text)
        own("tap m12"); key("enter"); assertEquals("M12 x 1.75: 10.2 mm drill", text)
        type("help"); shot("13-help")
    }
    @Test fun tasksFromTheNoteTab() {
        fun note(s: String): android.content.Intent { tab(5); s.forEach { board.symbol(it.toString()) }; lay(); if (s.startsWith("Task")) shot("14-task"); key("enter"); return shadowOf(app).nextStartedActivity }
        note("buy milk").let { assertEquals("local.clilauncher.ShareNote", it.component!!.className); assertEquals("buy milk", it.getStringExtra("android.intent.extra.TEXT")) }
        note("Task order plate fri 2pm").let { assertEquals("local.clilauncher.ShareTask", it.component!!.className); assertEquals("order plate fri 2pm", it.getStringExtra("android.intent.extra.TEXT")) }
        for (s in listOf("Task order plate for the new job fri 2pm", "task 新しい鋼板を注文する 新しい鋼板を注文する", "新しい鋼板を注文する 新しい鋼板を注文する 新しい", "ordering some more plate for the job")) {
            board.tab(5); s.forEach { board.symbol(it.toString()) }; shot("14-task"); touch(1000f, 50f); assertEquals("the button fits: $s", s.removePrefix("Task ").removePrefix("task "), shadowOf(app).nextStartedActivity?.getStringExtra("android.intent.extra.TEXT"))
        }
        note("tasks for today").let { assertEquals("local.clilauncher.ShareNote", it.component!!.className) }
    }
    private val clips get() = app.getSystemService(android.content.ClipboardManager::class.java)
    private fun copied() = clips.primaryClip?.getItemAt(0)?.text?.toString()
    private fun reads(vararg known: Pair<String, String>, run: () -> Unit) {
        val was = Keyboard.engine
        Keyboard.engine = object : Engine { override fun convert(reading: String) = emptyList<Cand>(); override fun reading(text: String) = known.toMap()[text]?.let(::listOf) }
        try { run() } finally { Keyboard.engine = was }
    }
    private fun select(from: Int, to: Int) { val a = box.selectionStart; val b = box.selectionEnd; box.setSelection(from, to); board.onUpdateSelection(a, b, from, to, -1, -1); settle() }
    /** The reading comes from another thread. */
    private fun settle() { repeat(10) { pass(100); Thread.sleep(20) }; lay() }
    private fun line() = (face.left + face.right).joinToString(" ") { it.text }

    @Test fun readingOfSelectedKanji() = reads("今日" to "きょう", "工場でギターを弾く。" to "こうじょうでぎたーをひく。") {
        box.setText("今日 工場でギターを弾く。"); select(0, 2); shot("15-furigana"); assertEquals("今日 [ きょう ]", line())
        select(3, 13); shot("16-furigana-long"); assertEquals("工場でギ… [ こうじょうでギターをひく。 ]", line())
        touch(900f, 50f); assertEquals("こうじょうでギターをひく。", copied()); assertEquals("reading copied", line()); settle(); assertEquals("reading copied", line())
        select(0, 2); assertTrue(line().contains("きょう")); select(2, 2); assertTrue("it goes with the selection", !line().contains("きょう"))
        assertEquals("the text is not changed", "今日 工場でギターを弾く。", text)
    }
    @Test fun readingOfCopiedKanji() = reads("今日" to "きょう") {
        clips.setPrimaryClip(android.content.ClipData.newPlainText("", "今日")); settle(); assertEquals("今日 [ きょう ]", line())
        open(InputType.TYPE_CLASS_TEXT, "app.two"); assertTrue("it stays for the next box", line().contains("きょう"))
        type("a"); assertTrue("typing puts it away", !line().contains("きょう"))
        clips.setPrimaryClip(android.content.ClipData.newPlainText("", "plain")); settle(); assertTrue(!line().contains("["))
    }
    @Test fun noReadingInPrivateBoxes() = reads("今日" to "きょう") {
        open(InputType.TYPE_CLASS_TEXT, options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING); box.setText("今日"); select(0, 2); assertTrue(line(), !line().contains("きょう"))
    }
    @Test fun readingInTheTextMenu() = reads("今日は良い天気です。" to "きょうはよいてんきです。") {
        val a = Robolectric.buildActivity(Reader::class.java, android.content.Intent().putExtra("android.intent.extra.PROCESS_TEXT", "今日は良い天気です。")).setup().get(); settle()
        val v = a.window.decorView; v.measure(View.MeasureSpec.makeMeasureSpec(990, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.AT_MOST)); v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File("build/shots").mkdirs(); File("build/shots/17-reader.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val all = ArrayList<android.widget.TextView>(); fun look(x: View) { if (x is android.widget.TextView) all += x; if (x is ViewGroup) for (i in 0 until x.childCount) look(x.getChildAt(i)) }; look(v)
        assertTrue(all.map { it.text.toString() }.toString(), all.any { it.text.toString() == "きょうはよいてんきです。" })
        all.first { it.text.toString() == "[ copy ]" }.performClick(); assertEquals("きょうはよいてんきです。", copied()); assertTrue(a.isFinishing)
    }

    @Test fun shortcuts() { Store.of(app).shortcuts = mapOf(";addr" to "1 Test St"); type("a "); key("n", dy = 90f); type("addr "); assertEquals("A 1 Test St ", text) }
    @Test fun emojiPanel() { tab(3); shot("6-emoji"); touch(300f, 50f); type("cat"); shot("7-emoji-find"); touch(1000f, 50f); assertTrue(text, text.isNotEmpty()) }
    private fun cells(x: Float, y: Float) { val c = find<Cells>(view)!!; for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(clock, clock, a, x, y, 0).let { c.onTouchEvent(it); it.recycle() }; pass(400); lay() }
    private fun foot(i: Int, of: Int) = cells((i + .5f) * 1080 / of, find<Cells>(view)!!.height - 60f)
    @Test fun pictures() {
        val first = Keyboard.pictures[0].second
        tab(3); foot(1, 6); shot("20-art"); assertEquals("tap to type, del takes it out", line())
        cells(100f, 100f); assertEquals("nothing is added to an empty box", first, text); foot(3, 5); assertEquals("del takes all of it out", "", text)
        box.setText("hi"); box.setSelection(2); cells(100f, 100f); assertEquals("it starts on its own line", "hi\n$first", text); foot(3, 5); assertEquals("hi", text)
        cells(100f, 100f); foot(2, 5); type("a"); key("del"); key("del"); assertTrue("after typing, del takes one thing", text.length > first.length - 5 && text != "hi\n$first")
        board.tab(3); foot(1, 5); shot("21-faces"); foot(0, 6); shot("6-emoji"); foot(1, 6)
        val c = find<Cells>(view)!!; repeat(5) { n ->
            var y = 600f; fun move(a: Int) { MotionEvent.obtain(clock, clock + 9000, a, 500f, y, 0).let { c.onTouchEvent(it); it.recycle() } }
            move(MotionEvent.ACTION_DOWN); repeat(6) { y -= 90; move(MotionEvent.ACTION_MOVE) }; move(MotionEvent.ACTION_CANCEL); lay(); shot("22-art-$n")
        }
        open(InputType.TYPE_NULL, "com.termux"); tab(3); cells(100f, 100f); assertEquals("a terminal would run every line", "", text)
    }
    /** Rows of the same number of emoji line up in any font. */
    @Test fun picturesHoldTogether() {
        val all = Keyboard.pictures.toMap(); assertEquals("names are different", Keyboard.pictures.size, all.size)
        for ((name, art) in all) {
            val lines = art.split('\n'); assertTrue(name, lines.size in 2..9 && lines.all { it.isNotBlank() && it == it.trimEnd() && it.length <= 30 })
            assertTrue("$name: chat apps cut off spaces at the start", !art[0].isWhitespace())
        }
        for (name in listOf("100", "hi", "ok", "no", "sad", "penguin", "beer")) {
            val art = all.getValue(name); val wide = art.split('\n').map { it.codePointCount(0, it.length) }
            assertTrue("$name: $wide", wide.toSet().size == 1 && wide[0] <= 9)
            assertTrue("$name has something that is not always an emoji", art.codePoints().allMatch { it == 10 || Character.isEmojiPresentation(it) })
        }
    }
    @Test fun clipPanel() { Store.of(app).clips = listOf("first", "second\nline"); tab(1); shot("8-clip") }
    @Test fun backupComesBack() { val s = Store.of(app); s.learn("hey", "plulse", true, 3); s.shortcuts = mapOf(";a" to "b"); val b = s.backup(); s.forgetAll(); s.shortcuts = emptyMap(); assertTrue(s.restore(b)); assertEquals(3, s.words["plulse"]); assertEquals("b", s.shortcuts[";a"]); assertTrue(!s.restore("{}")) }

    // GIFs.

    /** A pretend folder on the phone, and the pretend files of CLI GIFs. */
    class Files : android.content.ContentProvider() {
        override fun onCreate() = true
        override fun getType(u: android.net.Uri) = "image/gif"
        override fun query(u: android.net.Uri, want: Array<out String>?, s: String?, a: Array<out String>?, o: String?): android.database.Cursor {
            if (gone) throw SecurityException("no permission")
            return android.database.MatrixCursor(want!!).apply { files.forEachIndexed { i, f -> addRow(arrayOf<Any>("primary:G/$f", f, if (f.endsWith(".gif")) "image/gif" else "image/png", 1000L - i)) } }
        }
        override fun openFile(u: android.net.Uri, mode: String): android.os.ParcelFileDescriptor {
            val name = u.lastPathSegment!!.substringAfterLast('/')
            return android.os.ParcelFileDescriptor.open(if (name == "not.gif") File("build.gradle.kts") else File("src/test/resources/gifs/${name.replace("猫の線", "line")}"), android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        }
        override fun insert(u: android.net.Uri, v: android.content.ContentValues?): android.net.Uri? = null
        override fun update(u: android.net.Uri, v: android.content.ContentValues?, s: String?, a: Array<out String>?) = 0
        override fun delete(u: android.net.Uri, s: String?, a: Array<out String>?) = 0
        companion object { var files = listOf<String>(); var gone = false }
    }
    private val tree = "content://test.files/tree/primary%3AG"
    private val put = ArrayList<android.view.inputmethod.InputContentInfo>()
    private fun gifs(vararg names: String) { Files.files = names.toList(); Files.gone = false; Robolectric.buildContentProvider(Files::class.java).create("test.files"); Robolectric.buildContentProvider(GifFiles::class.java).create("local.clikeyboard.gifs"); Store.of(app).gifs = tree }
    /** A box that takes GIFs, as chat apps have. */
    private fun chat(name: String = "chat.app", field: Int = 7) {
        open(InputType.TYPE_CLASS_TEXT, name); info.fieldId = field; info.contentMimeTypes = arrayOf("image/*")
        board.line = object : android.view.inputmethod.InputConnectionWrapper(board.line, false) { override fun commitContent(c: android.view.inputmethod.InputContentInfo, flags: Int, o: android.os.Bundle?): Boolean { put += c; return true } }
        board.onStartInput(info, false); board.onStartInputView(info, false); lay()
    }
    private fun gifPage() { tab(0); tab(4); settle() }
    /** Each GIF is only read once it has to be drawn. */
    private fun moving(name: String) { view.draw(Canvas(Bitmap.createBitmap(1080, view.measuredHeight, Bitmap.Config.ARGB_8888))); settle(); shot(name) }
    private fun started(): android.content.Intent? = shadowOf(app).nextStartedActivity
    private fun bytes(u: android.net.Uri) = app.contentResolver.openInputStream(u)!!.use { it.readBytes() }

    @Test fun gifsFromTheFolder() {
        gifs("happy ball.gif", "photo.png", "Blue_spin.gif", "猫の線.gif"); chat(); gifPage(); moving("23-gifs")
        assertEquals("gif>", face.sign); assertEquals("tap here to search", line())
        val drawn = android.graphics.BitmapFactory.decodeFile("build/shots/23-gifs.png"); assertTrue("the GIFs are drawn", (0 until 360 step 2).any { x -> (110 until 340 step 2).any { y -> drawn.getPixel(x, y).let { it shr 16 and 255 > 200 && it and 255 < 60 } } })
        cells(100f, 100f); settle()
        val c = put.single(); assertEquals("image/gif", c.description.getMimeType(0))
        assertTrue("the app gets the GIF", bytes(c.contentUri).contentEquals(File("src/test/resources/gifs/happy ball.gif").readBytes()))
        assertTrue("its name and folder stay here: ${c.contentUri}", "ball" !in c.contentUri.toString() && "ball" !in c.description.label)
        touch(300f, 50f); assertEquals("[ 3 found ]", line().trim()); type("spin"); assertEquals("spin [ 1 found ]", line()); shot("24-gif-find"); key("enter"); settle(); moving("25-gifs-found")
        assertEquals("spin: 1 of 3", line()); cells(100f, 100f); settle()
        assertTrue(bytes(put.last().contentUri).contentEquals(File("src/test/resources/gifs/Blue_spin.gif").readBytes())); assertEquals("nothing is typed", "", text)
    }
    @Test fun gifsAreShared() {
        gifs("happy ball.gif"); gifPage(); assertEquals("tap here to search a tap opens share", line()); moving("26-gif-share"); cells(100f, 100f); settle()
        val i = started()!!; assertEquals("android.intent.action.CHOOSER", i.action); val to = i.getParcelableExtra("android.intent.extra.INTENT", android.content.Intent::class.java)!!
        assertEquals("image/gif", to.type); assertTrue(to.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0); assertTrue(bytes(to.clipData!!.getItemAt(0).uri).isNotEmpty())
    }
    @Test fun noGifFolder() {
        chat(); gifPage(); shot("27-no-folder"); cells(400f, 60f); assertEquals(Fetch::class.java.name, started()!!.component!!.className)
        val f = Robolectric.buildActivity(Fetch::class.java, Fetch.folder(app)).setup().get(); val ask = shadowOf(f).nextStartedActivityForResult; assertEquals("android.intent.action.OPEN_DOCUMENT_TREE", ask.intent.action)
        gifs("happy ball.gif"); Store.of(app).gifs = null
        shadowOf(f).receiveResult(ask.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(android.net.Uri.parse(tree))); assertTrue(f.isFinishing); assertEquals(tree, Store.of(app).gifs)
        board.onStartInput(info, false); board.onStartInputView(info, false); settle(); assertEquals("back on the gif page", "gif>", face.sign); assertEquals("tap here to search", line())
        Files.gone = true; gifPage(); assertEquals("your own GIFs, from a folder", line()); shot("28-folder-gone"); cells(400f, 60f); assertEquals(Fetch::class.java.name, started()!!.component!!.className)
    }

    /** Opens CLI GIFs from the keyboard, and has it pick [name]. */
    private fun online(name: String, meanwhile: () -> Unit = {}): Fetch {
        val r = android.content.pm.ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = "local.cligifs"; this.name = "Find" } }
        @Suppress("DEPRECATION") shadowOf(app.packageManager).addResolveInfoForIntent(Gifs.searchApp(), r)
        Robolectric.buildContentProvider(Files::class.java).create("local.cligifs.files")
        gifPage(); moving("29-online"); foot(0, 4); val i = started()!!; assertEquals(Fetch::class.java.name, i.component!!.className)
        val f = Robolectric.buildActivity(Fetch::class.java, i).setup().get(); val ask = shadowOf(f).nextStartedActivityForResult
        assertEquals("local.cligifs", ask.intent.`package`); assertTrue("nothing else is sent: ${ask.intent}", ask.intent.extras == null && ask.intent.clipData == null && ask.intent.data == null)
        board.onFinishInput(); meanwhile()
        shadowOf(f).receiveResult(ask.intent, android.app.Activity.RESULT_OK, android.content.Intent().setDataAndType(android.net.Uri.parse(name), "image/gif")); settle(); assertTrue(f.isFinishing)
        return f
    }
    @Test fun gifFromTheSearchApp() {
        gifs("happy ball.gif"); chat(); online("content://local.cligifs.files/Blue_spin.gif"); assertTrue("not before the box is back", put.isEmpty())
        board.onStartInput(info, false); board.onStartInputView(info, false); settle()
        assertTrue(bytes(put.single().contentUri).contentEquals(File("src/test/resources/gifs/Blue_spin.gif").readBytes()))
        board.onStartInput(info, false); settle(); assertEquals("only once", 1, put.size)
        gifPage(); assertEquals("it is not listed", "tap here to search", line())
    }
    @Test fun gifAfterTheBoxIsBack() {
        gifs("happy ball.gif"); chat(); val i = info
        online("content://local.cligifs.files/Blue_spin.gif") { board.onStartInput(i, false); board.onStartInputView(i, false); settle(); assertTrue(put.isEmpty()) }
        settle(); assertEquals(1, put.size); assertEquals("and it is not offered again", "", line().filter { it == '[' })
    }
    /** The box of a chat that refuses a GIF [times] times, each after [slow] ms. */
    private fun refuses(times: Int, slow: Long = 0) {
        var n = 0; val to = board.line!!
        board.line = object : android.view.inputmethod.InputConnectionWrapper(to, false) { override fun commitContent(c: android.view.inputmethod.InputContentInfo, flags: Int, o: android.os.Bundle?): Boolean { org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(slow)); asked++; return n++ >= times && super.commitContent(c, flags, o) } }
    }
    private var asked = 0
    private fun back(times: Int, slow: Long = 0) {
        gifs("happy ball.gif"); chat(); asked = 0
        online("content://local.cligifs.files/Blue_spin.gif"); while (started() != null) {}; refuses(times, slow); board.onStartInput(info, false); board.onStartInputView(info, false); repeat(20) { settle() }
        assertEquals("no share menu", null, started())
    }
    @Test fun gifForABoxThatIsNotReady() { back(3); assertEquals(1, put.size); assertEquals(4, asked); assertTrue("put the GIF in" !in line()) }
    @Test fun gifThatIsNeverTaken() {
        back(99); assertEquals(10, asked); assertTrue(line(), "put the GIF in" in line()); shot("31-gif-refused")
        touch(950f, 50f); assertEquals("a tap opens the share menu", "android.intent.action.CHOOSER", started()!!.action); assertTrue("put the GIF in" !in line())
    }
    @Test fun gifIsNotSentTwiceToASlowApp() { back(1, 2000); assertEquals(1, asked); assertTrue(line(), "put the GIF in" in line()) }
    @Test fun gifForAnotherBoxWaitsForATap() {
        gifs("happy ball.gif"); chat(); online("content://local.cligifs.files/Blue_spin.gif"); chat("other.app"); settle(); assertTrue(put.isEmpty()); assertTrue(line(), "put the GIF in" in line()); shot("30-gif-waits")
        touch(950f, 50f); assertEquals(1, put.size); assertTrue("put the GIF in" !in line())
        gifs("happy ball.gif"); chat(); online("content://local.cligifs.files/Blue_spin.gif"); pass(61_000); chat(); settle(); assertEquals("not after a minute", 1, put.size)
    }
    @Test fun onlyRealGifsFromTheSearchApp() {
        gifs("happy ball.gif"); chat(); online("content://local.cligifs.files/not.gif"); assertEquals(null, Fetch.waiting)
        online("content://test.files/Blue_spin.gif"); assertEquals("not another app's file", null, Fetch.waiting)
    }
    @Test fun copiesOfGifsGo() {
        gifs("happy ball.gif"); val at = android.net.Uri.parse("$tree/document/primary%3AG%2Fhappy%20ball.gif")
        val f = Gifs.copy(app, at)!!; Gifs.tidy(app); assertTrue(f.exists()); f.setLastModified(System.currentTimeMillis() - 700_000); Gifs.tidy(app); assertTrue(!f.exists())
        for (bad in listOf("content://local.clikeyboard.gifs/..%2F..%2Fshared_prefs%2Fkeyboard.xml", "content://local.clikeyboard.gifs/learned.json")) assertTrue(bad, runCatching { bytes(android.net.Uri.parse(bad)) }.isFailure)
    }
}
