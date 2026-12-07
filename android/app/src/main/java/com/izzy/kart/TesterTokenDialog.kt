package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView

/**
 * Settings > Tester access: enter, replace or remove the tester's GitHub
 * token (TesterToken). The field is masked and never prefilled; a saved
 * token is never shown again, not even in part.
 */
internal class TesterTokenDialog(
    private val activity: Activity,
    private val onSavedAndClosed: () -> Unit = {},
) {
    private var savedHere = false
    private var confirmRemove = false
    private val density = activity.resources.displayMetrics.density
    private val status = TextView(activity)
    internal val field = EditText(activity).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        hint = "github_pat_…"
        isSingleLine = true
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        setSaveEnabled(false)
    }
    internal lateinit var dialog: AlertDialog
        private set

    fun show() {
        val pad = (20 * density).toInt()
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(status)
            addView(field)
        }
        dialog = AlertDialog.Builder(activity, R.style.TourDialog)
            .setTitle("Tester access")
            .setView(ScrollView(activity).apply { addView(body) })
            .setPositiveButton("SAVE", null)
            .setNeutralButton("REMOVE", null)
            .setNegativeButton("Close", null)
            .create()
        dialog.setOnDismissListener {
            field.text.clear()
            val wasCurrent = TesterDialogSlot.owns(activity, dialog)
            TesterDialogSlot.release(activity, dialog)
            if (wasCurrent && savedHere) onSavedAndClosed()
        }
        TesterDialogSlot.replace(activity, dialog)
        dialog.show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener { save() }
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener { remove() }
        refresh(null)
    }

    private fun refresh(note: String?) {
        val saved = TesterToken.saved(activity)
        status.text = (note?.let { "$it\n\n" } ?: "") + if (saved) {
            "A token is saved on this phone, encrypted. Enter a new one to replace it, or remove it. To stop it " +
                "working everywhere, revoke it on GitHub."
        } else {
            "Tester builds read their updates from a private GitHub repository with your own token. Make a " +
                "fine-grained token on GitHub with read-only Contents access to ${GitHubAccess.OWNER}/" +
                "${GitHubAccess.REPO} and nothing else, then paste it here. It stays on this phone, encrypted."
        }
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).apply {
            visibility = if (saved) View.VISIBLE else View.GONE
            text = if (confirmRemove) "Confirm remove" else "Remove"
        }
    }

    private fun save() {
        confirmRemove = false
        val entered = field.text.toString().trim()
        field.text.clear()
        when {
            entered.isEmpty() -> refresh("Paste the token first.")
            !TesterToken.looksValid(entered) -> refresh("That isn't a fine-grained GitHub token (they start with github_pat_).")
            TesterToken.save(activity, entered) -> { savedHere = true; dialog.dismiss() }
            else -> refresh("This phone couldn't store it securely, so it wasn't saved.")
        }
    }

    private fun remove() {
        if (!confirmRemove) {
            confirmRemove = true
            refresh("Remove this phone’s token? It will still work on GitHub until you revoke it there.")
            return
        }
        TesterToken.clear(activity)
        savedHere = false
        confirmRemove = false
        refresh("Removed from this phone.")
    }
}
