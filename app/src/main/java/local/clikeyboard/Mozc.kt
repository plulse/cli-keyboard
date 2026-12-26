package local.clikeyboard

import android.content.Context
import android.util.Log
import com.google.android.apps.inputmethod.libs.mozc.session.MozcJni
import java.io.ByteArrayOutputStream
import java.io.File

/** Just enough of the protobuf format to talk to Mozc: whole numbers, text, nested messages and reading groups. */
internal class Msg {
    private val out = ByteArrayOutputStream()
    private fun varint(n: Long) { var v = n; while (v and 0x7fL.inv() != 0L) { out.write((v.toInt() and 0x7f) or 0x80); v = v ushr 7 }; out.write(v.toInt()) }
    fun put(field: Int, n: Long): Msg { varint(field.toLong() shl 3); varint(n); return this }
    fun put(field: Int, n: Int) = put(field, n.toLong())
    fun put(field: Int, on: Boolean) = put(field, if (on) 1L else 0L)
    fun put(field: Int, b: ByteArray): Msg { varint((field.toLong() shl 3) or 2); varint(b.size.toLong()); out.write(b, 0, b.size); return this }
    fun put(field: Int, s: String) = put(field, s.toByteArray())
    fun put(field: Int, m: Msg) = put(field, m.bytes())
    fun bytes(): ByteArray = out.toByteArray()

    companion object {
        /** Calls [each] for every field: its number, its whole number (or 0) and its bytes (or null). */
        fun read(b: ByteArray, each: (Int, Long, ByteArray?) -> Unit) {
            var i = 0
            fun varint(): Long { var v = 0L; var s = 0; while (true) { val x = b[i++].toInt(); v = v or ((x and 0x7f).toLong() shl s); if (x >= 0) return v; s += 7 } }
            var deep = 0; var start = 0
            while (i < b.size) {
                val from = i; val key = varint(); val field = (key ushr 3).toInt()
                // A group is an older kind of nested message, with a mark at each end instead of a length.
                when ((key and 7).toInt()) {
                    0 -> { val n = varint(); if (deep == 0) each(field, n, null) }
                    1 -> i += 8
                    2 -> { val n = varint().toInt(); if (deep == 0) each(field, 0, b.copyOfRange(i, i + n)); i += n }
                    3 -> if (deep++ == 0) start = i
                    4 -> if (--deep == 0) each(field, 0, b.copyOfRange(start, from))
                    5 -> i += 4
                    else -> return
                }
            }
        }
        fun bytes(b: ByteArray, field: Int): ByteArray? { var got: ByteArray? = null; read(b) { f, _, v -> if (f == field && v != null) got = v }; return got }
        fun number(b: ByteArray, field: Int): Long? { var got: Long? = null; read(b) { f, n, v -> if (f == field && v == null) got = n }; return got }
    }
}

/** The Mozc engine. [send] passes one command to it, and returns the command with its answer. */
class Mozc internal constructor(private val send: (ByteArray) -> ByteArray) : Engine {
    private var session = 0L
    /** The reading that Mozc has been given and not yet had an answer picked for. */
    private var given = ""

    private fun ask(type: Int, fill: Msg.() -> Unit = {}): ByteArray {
        val input = Msg().put(1, type); if (session != 0L) input.put(2, session); input.fill()
        return Msg.bytes(send(Msg().put(1, input).bytes()), 2) ?: ByteArray(0)
    }
    private fun command(type: Int, id: Int? = null) = ask(SEND_COMMAND) { put(4, Msg().put(1, type).also { if (id != null) it.put(2, id) }) }

    private fun start() {
        session = 0; session = Msg.number(ask(CREATE_SESSION), 1) ?: 0L
        // Choices while typing, for a phone: きよう also finds きょう, and long readings also offer their first part.
        ask(SET_REQUEST) { put(9, Msg().put(2, true).put(4, FLICK_TO_HIRAGANA).put(8, false).put(9, true).put(10, true).put(14, 1)) }
        // きよう for きょう has to be on in Mozc's own settings as well.
        val config = Msg.bytes(ask(GET_CONFIG), 9) ?: ByteArray(0)
        ask(SET_CONFIG) { put(5, config + Msg().put(65, true).bytes()) }
    }

    @Synchronized override fun convert(reading: String): List<Cand> {
        if (reading.isEmpty()) return emptyList()
        if (session == 0L) start()
        var got = type(reading)
        // Mozc closes a session that has not been used for a long time.
        if (got.isEmpty()) { start(); got = type(reading) }
        return got
    }
    private fun type(reading: String): List<Cand> {
        command(RESET_CONTEXT)
        val out = ask(SEND_KEY) { put(3, Msg().put(5, reading).put(6, AS_IS).put(7, HIRAGANA).put(9, true)) }
        given = reading
        val list = ArrayList<Cand>()
        Msg.read(Msg.bytes(out, 14) ?: return list) { f, _, b ->
            if (f == 2 && b != null) {
                val text = Msg.bytes(b, 4)?.decodeToString().orEmpty(); val key = Msg.bytes(b, 3)?.decodeToString() ?: reading
                val part = key.length < reading.length && Kana.plain(reading).startsWith(Kana.plain(key))
                if (text.isNotEmpty()) list += Cand(text, key, if (part) key.length else reading.length, Msg.number(b, 1)?.toInt() ?: -1, reading)
            }
        }
        return list
    }

    @Synchronized override fun reading(text: String): List<String>? {
        if (session == 0L) start()
        return read(text) ?: run { start(); read(text) }
    }
    private fun read(text: String): List<String>? {
        command(RESET_CONTEXT); given = ""
        val out = ask(SEND_COMMAND) { put(4, Msg().put(1, CONVERT_REVERSE).put(4, text)) }
        val all = ArrayList<String>()
        Msg.read(Msg.bytes(out, 5) ?: return null) { f, _, b -> if (f == 2 && b != null) (Msg.bytes(b, 6) ?: Msg.bytes(b, 4))?.let { all += it.decodeToString() } }
        command(RESET_CONTEXT)
        return all.ifEmpty { null }
    }

    /** Tells Mozc what was picked, so it comes first next time. */
    @Synchronized override fun chosen(c: Cand) {
        val from = c.typed ?: return
        if (from != given && type(from).none { it.id == c.id && it.text == c.text }) return
        command(SUBMIT_CANDIDATE, c.id); given = ""
        command(RESET_CONTEXT)
    }
    /** Writes what was learned to the phone's storage. */
    @Synchronized override fun save() { if (session != 0L) ask(SYNC_DATA) }
    @Synchronized override fun forgetAll() { if (session == 0L) start(); ask(CLEAR_USER_HISTORY); ask(CLEAR_USER_PREDICTION); ask(SYNC_DATA) }

    companion object {
        private const val CREATE_SESSION = 1; private const val SEND_KEY = 3; private const val SEND_COMMAND = 5; private const val GET_CONFIG = 6; private const val SET_CONFIG = 7; private const val SYNC_DATA = 8
        private const val CLEAR_USER_HISTORY = 11; private const val CLEAR_USER_PREDICTION = 12; private const val SET_REQUEST = 17
        private const val SUBMIT_CANDIDATE = 7; private const val CONVERT_REVERSE = 8; private const val RESET_CONTEXT = 10
        private const val FLICK_TO_HIRAGANA = 13; private const val AS_IS = 1; private const val HIRAGANA = 1

        /** Loads Mozc. It takes a moment, so don't call it from the main thread. Returns null if this phone can't run it. */
        fun load(c: Context): Mozc? = try {
            System.loadLibrary("mozc")
            val home = File(c.filesDir, "mozc").apply { mkdirs() }
            // Mozc reads its dictionary straight from a file, so it can't stay inside the APK.
            val info = c.packageManager.getPackageInfo(c.packageName, 0)
            val data = File(c.noBackupFilesDir, "mozc-${info.longVersionCode}-${info.lastUpdateTime}.data")
            if (!data.exists()) {
                c.noBackupFilesDir.listFiles { f -> f.name.startsWith("mozc-") }?.forEach { it.delete() }
                val part = File(data.path + ".part")
                c.assets.open("mozc.data").use { from -> part.outputStream().use { from.copyTo(it) } }
                check(part.renameTo(data))
            }
            check(MozcJni.initialize() && MozcJni.onPostLoad(home.path, data.path) && MozcJni.getDataVersion().isNotEmpty())
            Mozc(MozcJni::evalCommand).also { it.convert("あ") }
        } catch (e: Throwable) { Log.w("CLIKeyboard", "No kanji: Mozc did not load", e); null }
    }
}
