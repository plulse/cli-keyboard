package local.clikeyboard.helper

import android.app.Activity
import android.app.PendingIntent
import android.app.admin.DeviceAdminReceiver
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.Field
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.Presentations
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.autofill.inline.v1.InlineSuggestionUi

/** A box to type in and a login page. It shows what is in its boxes, so the test can read them. Nothing here is real. */
class Login : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // Android saves a picture of an app when you leave it, and that crashes emulator 37.3.
        setRecentsScreenshotEnabled(false)
        val got = TextView(this).apply { textSize = 18f }
        fun box(name: String, fill: String, kind: Int) = EditText(this).apply { hint = name; setAutofillHints(fill); inputType = InputType.TYPE_CLASS_TEXT or kind; minHeight = 160 }
        val user = box("user box", View.AUTOFILL_HINT_USERNAME, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val pass = box("pass box", View.AUTOFILL_HINT_PASSWORD, InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val plain = EditText(this).apply { hint = "plain box"; minHeight = 160; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
        // A chat app's box, which takes GIFs from a keyboard. It shows what it was given.
        val gif = EditText(this).apply { hint = "gif box"; id = 7; minHeight = 160; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO; inputType = InputType.TYPE_CLASS_TEXT }
        var n = 0
        gif.setOnReceiveContentListener(arrayOf("image/gif")) { _, c ->
            val at = c.clip.getItemAt(0).uri ?: return@setOnReceiveContentListener c
            Log.i("TRY", "box given")
            val size = runCatching { contentResolver.openInputStream(at)!!.use { it.readBytes() } }.getOrNull()
            gif.hint = "gif ${++n}: ${contentResolver.getType(at)} ${size?.size}"; null
        }
        val watch = object : TextWatcher {
            override fun afterTextChanged(s: Editable) { got.text = "got: ${user.text} / ${pass.text}" }
            override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
        }
        user.addTextChangedListener(watch); pass.addTextChangedListener(watch)
        setContentView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 200, 40, 0); addView(got); addView(plain); addView(user); addView(pass); addView(gif) })
    }
}

/** Android adds names of its own to these, such as passwordAuto for the same box. */
private val BOXES = setOf(View.AUTOFILL_HINT_USERNAME, View.AUTOFILL_HINT_PASSWORD)

/** A pretend password manager with one made-up login. */
class Fill : AutofillService() {
    override fun onFillRequest(request: FillRequest, cancel: CancellationSignal, callback: FillCallback) {
        val found = HashMap<String, AutofillId>()
        fun look(n: AssistStructure.ViewNode) { n.autofillHints?.forEach { h -> if (h in BOXES) n.autofillId?.let { found[h] = it } }; for (i in 0 until n.childCount) look(n.getChildAt(i)) }
        val page = request.fillContexts.last().structure
        for (i in 0 until page.windowNodeCount) look(page.getWindowNodeAt(i).rootViewNode)
        val spec = request.inlineSuggestionsRequest?.inlinePresentationSpecs?.firstOrNull()
        Log.i("KeyboardTest", "boxes ${found.keys}, the keyboard ${if (spec == null) "did not ask" else "asked"} for suggestions")
        if (found.isEmpty()) { callback.onSuccess(null); return }
        val tap = PendingIntent.getActivity(this, 0, Intent(this, Login::class.java), PendingIntent.FLAG_IMMUTABLE)
        val menu = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply { setTextViewText(android.R.id.text1, "in a menu") }
        val look = Presentations.Builder().setMenuPresentation(menu)
        if (spec != null) look.setInlinePresentation(InlinePresentation(InlineSuggestionUi.newContentBuilder(tap).setTitle("test-user").setSubtitle("made up").build().slice, spec, false))
        val set = Dataset.Builder(look.build())
        for ((hint, id) in found) set.setField(id, Field.Builder().setValue(AutofillValue.forText(if (hint == View.AUTOFILL_HINT_PASSWORD) "test-pass" else "test-user")).build())
        callback.onSuccess(FillResponse.Builder().addDataset(set.build()).build())
    }
    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) = callback.onSuccess()
}

/** Made the owner of the virtual phone, it forbids pictures of the screen. Android saves one of any app that is left, which crashes emulator 37.3, and Android's own folder picker can't turn that off for itself. */
class Owner : DeviceAdminReceiver() {
    override fun onEnabled(c: Context, i: Intent) { getManager(c).setScreenCaptureDisabled(getWho(c), true) }
}
