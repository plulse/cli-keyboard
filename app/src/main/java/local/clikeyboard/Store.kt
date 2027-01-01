package local.clikeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Everything the keyboard remembers. It is all in this app's private folder. */
class Store private constructor(c: Context) {
    private val prefs = c.getSharedPreferences("keyboard", Context.MODE_PRIVATE)
    private val file = File(c.filesDir, "learned.json")
    /** How often each new word, and each pair of words, was used. */
    val words = sortedMapOf<String, Int>()
    val pairs = HashMap<String, Int>()
    private var dirty = false
    /** Goes up whenever the learned words change, so the keyboard knows to read them again. */
    var version = 0; private set

    init {
        if (file.exists()) runCatching { JSONObject(file.readText()) }.getOrNull()?.let { read(it) }
    }
    private fun read(j: JSONObject) {
        j.optJSONObject("words")?.let { o -> o.keys().forEach { words[it] = o.getInt(it) } }
        j.optJSONObject("pairs")?.let { o -> o.keys().forEach { pairs[it] = o.getInt(it) } }
    }

    fun learn(prev: String?, word: String, isNew: Boolean, by: Int = 1) {
        if (isNew && word.length in 2..24) { words[word] = (words[word] ?: 0) + by; changed() }
        if (prev != null) { val k = prev.lowercase() + " " + word; pairs[k] = (pairs[k] ?: 0) + 1; changed() }
        if (pairs.size > 6000) pairs.entries.removeIf { it.value == 1 }
        if (words.size > 6000) words.entries.removeIf { it.value == 1 }
    }
    fun forget(word: String) { words.remove(word); pairs.keys.removeIf { word in it.split(' ') }; changed(); save() }
    fun forgetAll() { words.clear(); pairs.clear(); changed(); save() }
    private fun changed() { dirty = true; version++ }
    fun save() {
        if (!dirty) return
        val new = File(file.path + ".new")
        new.writeText(JSONObject().put("words", JSONObject(words as Map<*, *>)).put("pairs", JSONObject(pairs as Map<*, *>)).toString())
        new.renameTo(file); dirty = false
    }

    /** Key height, in percent. */
    var height: Int
        get() = prefs.getInt("height", 100)
        set(v) = prefs.edit().putInt("height", v.coerceIn(70, 140)).apply()

    /** The address of the folder with the person's GIFs. It is not in a backup, as Android's permission for it can't be. */
    var gifs: String?
        get() = prefs.getString("gifs", null)
        set(v) = prefs.edit().putString("gifs", v).apply()

    fun japanese(app: String): Boolean = app in prefs.getStringSet("japanese", emptySet())!!
    fun japanese(app: String, on: Boolean) { val s = prefs.getStringSet("japanese", emptySet())!!.toMutableSet(); if (if (on) s.add(app) else s.remove(app)) prefs.edit().putStringSet("japanese", s).apply() }

    private fun list(name: String): List<String> = JSONArray(prefs.getString(name, "[]")).let { a -> List(a.length()) { a.getString(it) } }
    private fun list(name: String, v: List<String>) = prefs.edit().putString(name, JSONArray(v).toString()).apply()

    var clips: List<String>
        get() = list("clips")
        set(v) = list("clips", v.take(30))
    fun clip(s: String) { if (s.isNotBlank() && s.length <= 20000) clips = listOf(s) + (clips - s) }
    var emoji: List<String>
        get() = list("emoji")
        set(v) = list("emoji", v.take(40))
    /** Shortcuts such as ;addr, and what they turn into. */
    var shortcuts: Map<String, String>
        get() = JSONObject(prefs.getString("shortcuts", "{}")!!).let { o -> o.keys().asSequence().associateWith { o.getString(it) }.toSortedMap() }
        set(v) = prefs.edit().putString("shortcuts", JSONObject(v).toString()).apply()

    /** Settings, shortcuts and learned words. The clipboard is left out on purpose. */
    fun backup(): String = JSONObject().put("app", "CLI Keyboard").put("format", 1).put("height", height).put("shortcuts", JSONObject(shortcuts))
        .put("words", JSONObject(words as Map<*, *>)).put("pairs", JSONObject(pairs as Map<*, *>)).toString(1)
    /** Puts a backup back. Returns false, changing nothing, if it is not one. */
    fun restore(text: String): Boolean {
        val j = runCatching { JSONObject(text) }.getOrNull() ?: return false
        if (j.optString("app") != "CLI Keyboard") return false
        return runCatching {
            val w = j.getJSONObject("words"); val p = j.getJSONObject("pairs"); val s = j.getJSONObject("shortcuts")
            val nw = w.keys().asSequence().associateWith { w.getInt(it) }; val np = p.keys().asSequence().associateWith { p.getInt(it) }; val ns = s.keys().asSequence().associateWith { s.getString(it) }
            words.clear(); words.putAll(nw); pairs.clear(); pairs.putAll(np); shortcuts = ns; height = j.optInt("height", 100)
            changed(); save()
        }.isSuccess
    }

    companion object {
        @Volatile private var one: Store? = null
        fun of(c: Context): Store = one ?: synchronized(this) { one ?: Store(c.applicationContext).also { one = it } }
        internal fun reset() { one = null }
    }
}
