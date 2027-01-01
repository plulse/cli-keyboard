package local.clikeyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.widget.Toast
import java.io.File
import kotlin.concurrent.thread

/** A page that is never seen. A keyboard can't be given an answer by another app, so this asks for it: which folder, or which GIF.
 *  It is not exported, so nothing else can hand the keyboard a GIF. */
class Fetch : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // Android saves a picture of an app when you leave it, and there is nothing to see here.
        setRecentsScreenshotEnabled(false)
        if (b != null) return // Android made the page again. The answer still comes.
        val folder = Gifs.folder(this)
        val ask = if (intent.action == SEARCH) Gifs.searchApp() else Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(DocumentsContract.EXTRA_INITIAL_URI, folder?.let { DocumentsContract.buildDocumentUriUsingTree(it, DocumentsContract.getTreeDocumentId(it)) } ?: PICTURES)
        try { startActivityForResult(ask, if (intent.action == SEARCH) 2 else 1) }
        catch (e: Exception) { say("It can't be opened"); finish() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val at = data?.data
        if (result != RESULT_OK || at == null) { finish(); return }
        if (request == 1) { keep(at); finish() } else take(at)
    }

    private fun keep(at: Uri) {
        val r = contentResolver
        if (runCatching { r.takePersistableUriPermission(at, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isFailure) { say("That folder can't be used"); return }
        Store.of(this).gifs = at.toString()
        for (p in r.persistedUriPermissions) if (p.uri != at) runCatching { r.releasePersistableUriPermission(p.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** The permission to read it ends with this page, so it is copied first. */
    private fun take(at: Uri) {
        val own = at.scheme == "content" && at.authority?.startsWith(Gifs.SEARCH) == true
        thread {
            val f = if (own) Gifs.copy(applicationContext, at) else null
            runOnUiThread {
                if (f == null) say("That isn't a GIF, or it is over 20 MB")
                else if (intent.getBooleanExtra(TAKES, false)) { found = f; foundTime = SystemClock.uptimeMillis() }
                else startActivity(Gifs.share(f))
                finish()
            }
        }
    }
    override fun onDestroy() { super.onDestroy(); if (isFinishing && open) { open = false; closed?.invoke() } }
    override fun finish() { super.finish(); open = false; closed?.invoke() }
    private fun say(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    companion object {
        private const val FOLDER = "folder"; private const val SEARCH = "search"; private const val TAKES = "takes"
        private val PICTURES = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Pictures")
        /** True from asking until there is an answer, or none. */
        var open = false
        /** Called when that ends. */
        var closed: (() -> Unit)? = null
        private var found: File? = null
        private var foundTime = 0L
        /** The GIF that was picked in CLI GIFs, for a minute. */
        val waiting: File? get() { if (SystemClock.uptimeMillis() - foundTime > 60_000) found = null; return found }
        fun done() { found = null }

        fun folder(c: Context): Intent = Intent(FOLDER, null, c, Fetch::class.java)
        /** [takes] is whether the box takes GIFs. If not, the GIF goes to Android's share menu. */
        fun search(c: Context, takes: Boolean): Intent = Intent(SEARCH, null, c, Fetch::class.java).putExtra(TAKES, takes)
    }
}
