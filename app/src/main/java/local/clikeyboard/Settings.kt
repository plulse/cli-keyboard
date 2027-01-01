package local.clikeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings as Phone
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** One page: turning the keyboard on, a box to try it in, and everything it remembers. */
class Settings : Activity() {
    private lateinit var store: Store
    private lateinit var page: LinearLayout
    private val d get() = resources.displayMetrics.density

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store.of(this)
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((16 * d).toInt(), (12 * d).toInt(), (16 * d).toInt(), (24 * d).toInt()) }
        val scroll = ScrollView(this).apply { setBackgroundColor(Ink.BLACK); addView(page) }
        scroll.setOnApplyWindowInsetsListener { v, i -> val s = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout()); v.setPadding(s.left, s.top, s.right, s.bottom); i }
        setContentView(scroll)
        draw()
    }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has && ::state.isInitialized) { state.text = status(); folder.text = folderLine() } }
    private lateinit var state: TextView
    private lateinit var folder: TextView
    private fun folderLine() = "folder: " + (Gifs.folder(this)?.let { DocumentsContract.getTreeDocumentId(it).substringAfter(':').ifEmpty { "chosen" } } ?: "none yet")

    private fun status(): String {
        val m = getSystemService(InputMethodManager::class.java)
        val on = m.enabledInputMethodList.any { it.packageName == packageName }
        val used = Phone.Secure.getString(contentResolver, Phone.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
        return if (!on) "Step 1 of 2: turn on CLI Keyboard" else if (!used) "Step 2 of 2: choose CLI Keyboard" else "CLI Keyboard is on"
    }

    private fun words(t: String, color: Int = Ink.GREEN, size: Float = 15f) = TextView(this).apply { text = t; setTextColor(color); textSize = size; typeface = Ink.font(this@Settings); setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt()) }
    private fun title(t: String) = page.addView(words("\n## $t", Ink.LIGHT, 17f))
    private fun button(t: String, run: () -> Unit) = page.addView(words("[ $t ]").apply { setPadding(0, (13 * d).toInt(), 0, (13 * d).toInt()); isClickable = true; isFocusable = true; setBackgroundResource(android.R.drawable.list_selector_background); setOnClickListener { run() } })
    private fun box(hint: String, id: Int = View.NO_ID, multi: Boolean = false) = EditText(this).apply {
        this.id = id; this.hint = hint; setTextColor(Ink.LIGHT); setHintTextColor(Ink.DIM); textSize = 16f; typeface = Ink.font(this@Settings); setTextCursorDrawable(android.graphics.drawable.GradientDrawable().apply { setColor(Ink.GREEN); setSize((2 * d).toInt(), 0) }); setBackgroundResource(R.drawable.chip); setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or if (multi) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
    }
    private fun say(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun draw() {
        page.removeAllViews()
        page.addView(words("CLI KEYBOARD ${packageManager.getPackageInfo(packageName, 0).versionName}", Ink.LIGHT, 20f))
        state = words(status(), Ink.WARN); page.addView(state)
        button("turn it on") { startActivity(Intent(Phone.ACTION_INPUT_METHOD_SETTINGS)) }
        button("choose it") { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
        page.addView(box("try it here", R.id.trial, true).apply { minLines = 2 })

        title("height")
        val at = words("${store.height}%")
        page.addView(at)
        page.addView(SeekBar(this).apply { min = 70; max = 140; progress = store.height
            val green = android.content.res.ColorStateList.valueOf(Ink.GREEN); progressTintList = green; thumbTintList = green
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, v: Int, person: Boolean) { store.height = v; at.text = "$v%" }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            }) })

        title("shortcuts")
        page.addView(words("Type the short form, then space.", Ink.DIM))
        for ((k, v) in store.shortcuts) button("$k = ${v.replace('\n', ' ').take(40)}") { editShortcut(k, v) }
        button("+ add") { editShortcut("", "") }

        title("gifs")
        page.addView(words("The GIFs in this folder show under gif in the emoji tab. Android doesn't allow the Download folder itself, but a folder inside it or in Pictures works.", Ink.DIM))
        folder = words(folderLine()); page.addView(folder)
        button("choose the folder") { startActivity(Fetch.folder(this)) }

        title("learned words")
        val known = store.words.filter { it.value >= 2 }
        page.addView(words(if (known.isEmpty()) "None yet. A new word is learned the second time you use it." else "Tap a word to forget it.", Ink.DIM))
        for (w in known.keys.take(300)) button(w) { ask("Forget \"$w\"?") { store.forget(w); draw() } }
        if (known.isNotEmpty() || store.pairs.isNotEmpty()) button("forget everything") { ask("Forget all learned words and word pairs?") { store.forgetAll(); draw() } }
        Keyboard.engine?.let { e -> button("forget Japanese choices") { ask("Forget which kanji you picked before?") { e.forgetAll() } } }

        title("backup")
        page.addView(words("Settings, shortcuts and learned words. Not the clipboard, your kanji choices or the GIF folder.", Ink.DIM))
        button("save to a file") { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE, "cli-keyboard-backup.json").addCategory(Intent.CATEGORY_OPENABLE), 1) }
        button("load from a file") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), 2) }

        title("swipes")
        page.addView(words("space, left or right: English / Japanese\nhold space, then slide: move the cursor\ndel, left: delete whole words\na key, down: its small symbol\nhold a letter: accents\ntab: take the dim text", Ink.DIM))
        title("furigana")
        page.addView(words("Select or copy text with kanji to see its reading in the top line, and tap it to copy it. In other apps, choose CLI furigana in the menu of selected text. Names are often wrong.", Ink.DIM))
        title("privacy")
        page.addView(words("This app has no permissions, so it can't use the internet. Nothing is learned in password or private boxes.", Ink.DIM))
        button("licences") { AlertDialog.Builder(this).setMessage(assets.open("licences.txt").bufferedReader().readText()).setPositiveButton("close", null).show() }
    }

    private fun ask(q: String, yes: () -> Unit) { AlertDialog.Builder(this).setMessage(q).setPositiveButton("yes") { _, _ -> yes() }.setNegativeButton("no", null).show() }
    private fun editShortcut(k: String, v: String) {
        val short = box("short form, such as ;addr").apply { setText(k); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        val long = box("what it becomes", multi = true).apply { setText(v) }
        val both = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val m = (16 * d).toInt(); setPadding(m, m, m, 0); addView(short); addView(long) }
        val b = AlertDialog.Builder(this).setView(both).setPositiveButton("save") { _, _ ->
            val s = short.text.toString().trim()
            if (s.length < 2 || s.any { it.isWhitespace() } || long.text.isEmpty()) say("The short form needs two or more characters and no spaces") else { store.shortcuts = store.shortcuts - k + (s to long.text.toString()); draw() }
        }.setNegativeButton("cancel", null)
        if (k.isNotEmpty()) b.setNeutralButton("delete") { _, _ -> store.shortcuts = store.shortcuts - k; draw() }
        b.show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val at = data?.data ?: return
        if (result != RESULT_OK) return
        if (request == 1) say(if (runCatching { contentResolver.openOutputStream(at, "wt")!!.use { it.write(store.backup().toByteArray()) } }.isSuccess) "Saved" else "Could not save")
        else { val ok = runCatching { contentResolver.openInputStream(at)!!.use { store.restore(it.bufferedReader().readText()) } }.getOrDefault(false); say(if (ok) "Loaded" else "That isn't a CLI Keyboard backup"); draw() }
    }
}
