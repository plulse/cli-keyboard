package local.clikeyboard

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** A GIF in the person's folder. */
class Gif(val at: Uri, file: String) { val name = file.replace(Regex("\\.gif$", RegexOption.IGNORE_CASE), "") }

/** The folder of GIFs the person chose, and the copies that are handed to other apps. How CLI GIFs joins in is in gifs.md. */
object Gifs {
    const val TYPE = "image/gif"
    const val SEARCH = "local.cligifs"
    private const val MOST = 20L * 1024 * 1024
    private const val KEPT = 10 * 60_000L

    fun folder(c: Context): Uri? = Store.of(c).gifs?.let(Uri::parse)

    /** What is in the folder, the newest first. Null if the folder is gone, or its permission is. */
    fun list(c: Context, tree: Uri): List<Gif>? = runCatching {
        val inside = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val found = ArrayList<Pair<Gif, Long>>()
        c.contentResolver.query(inside, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED), null, null, null)!!.use { q ->
            while (q.moveToNext()) {
                val name = q.getString(1) ?: ""
                if (q.getString(2) == TYPE) found += Gif(DocumentsContract.buildDocumentUriUsingTree(tree, q.getString(0)), name) to q.getLong(3)
            }
        }
        found.sortedByDescending { it.second }.map { it.first }
    }.getOrNull()

    /** GIFs whose names have every word of [q], or the start of it. Japanese has no spaces, so it can be anywhere. */
    fun find(all: List<Gif>, q: String): List<Gif> {
        val want = q.lowercase().split(' ', '　').filter { it.isNotEmpty() }
        return all.filter { g -> val name = g.name.lowercase(); val have = name.split(Regex("[^\\p{L}\\p{N}]+")); want.all { w -> have.any { it.startsWith(w) } || w.any { it > '\u2fff' } && w in name } }
    }

    fun searchApp() = Intent("$SEARCH.FIND").setPackage(SEARCH)
    fun canSearch(c: Context) = c.packageManager.resolveActivity(searchApp(), 0) != null

    internal fun dir(c: Context) = File(c.cacheDir, "gifs").apply { mkdirs() }
    /** Takes away the copies that were made a while ago. The app that got one has read it by then. */
    fun tidy(c: Context, age: Long = KEPT) { dir(c).listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() >= age) it.delete() } }
    /** Copies a GIF, so that the other app is given the copy and learns nothing about the folder. Null if it isn't a GIF, or is too large. */
    fun copy(c: Context, from: Uri): File? {
        tidy(c)
        val to = File(dir(c), "${java.util.UUID.randomUUID()}.gif")
        val ok = runCatching {
            c.contentResolver.openInputStream(from)!!.use { i -> to.outputStream().use { o ->
                val b = ByteArray(65536); var all = 0L
                while (true) { val n = i.read(b); if (n < 0) break; all += n; if (all > MOST) return@runCatching false; o.write(b, 0, n) }
            } }
            to.inputStream().use { String(it.readNBytes(6), Charsets.ISO_8859_1) } in setOf("GIF87a", "GIF89a")
        }.getOrDefault(false)
        if (!ok) { to.delete(); return null }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tidy(c) }, KEPT + 1000)
        return to
    }
    fun address(f: File): Uri = Uri.parse("content://local.clikeyboard.gifs/${f.name}")
    /** Android's share menu, for apps that take no GIFs from a keyboard. */
    fun share(f: File): Intent {
        val send = Intent(Intent.ACTION_SEND).setType(TYPE).putExtra(Intent.EXTRA_STREAM, address(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("GIF", address(f))
        return Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** Lets the one app that was given a copy read it. */
class GifFiles : ContentProvider() {
    private fun file(u: Uri): File {
        val name = u.pathSegments.singleOrNull()?.takeIf { Regex("[0-9a-f-]{36}\\.gif").matches(it) } ?: throw FileNotFoundException()
        return File(Gifs.dir(context!!), name).also { if (!it.exists()) throw FileNotFoundException() }
    }
    override fun onCreate() = true
    override fun getType(u: Uri) = Gifs.TYPE
    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor { if (mode != "r") throw SecurityException("read only"); return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY) }
    override fun query(u: Uri, want: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
        val f = file(u); val cols = want ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(cols).apply { addRow(cols.map { when (it) { OpenableColumns.DISPLAY_NAME -> "animation.gif"; OpenableColumns.SIZE -> f.length(); "mime_type" -> Gifs.TYPE; else -> null } }) }
    }
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
}
