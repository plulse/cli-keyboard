package local.cligifs

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.widget.Button
import java.io.File

/** Stands in for CLI GIFs in the keyboard's test. It has one GIF, and answers as gifs.md says. */
class Find : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setRecentsScreenshotEnabled(false)
        val typed = android.widget.EditText(this)
        setContentView(android.widget.LinearLayout(this).apply { orientation = 1; setPadding(0, 200, 0, 0); addView(typed); addView(Button(this@Find).apply {
            text = "pick for $callingPackage"
            setOnClickListener {
                if (callingPackage == "local.clikeyboard") setResult(RESULT_OK, Intent().setDataAndType(Uri.parse("content://local.cligifs.files/one.gif"), "image/gif").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                finish()
            }
        }) })
        window.setSoftInputMode(5); typed.requestFocus()
    }
}

class Files : ContentProvider() {
    override fun onCreate() = true
    override fun getType(u: Uri) = "image/gif"
    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor {
        val f = File(context!!.cacheDir, "one.gif").apply { writeBytes(Base64.decode("R0lGODlhAQABAIAAAAD/AP///yH5BAAAAAAALAAAAAABAAEAAAICRAEAOw==", 0)) }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
}
