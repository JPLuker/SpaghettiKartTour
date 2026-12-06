package com.izzy.kart

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Settings > Tester access: enter, replace or remove the tester's GitHub
 * token (TesterToken). The field is masked and never prefilled; a saved
 * token is never shown again, not even in part.
 */
internal class TesterTokenDialog(private val activity: Activity, private val onChanged: () -> Unit = {}) {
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
        dialog = AlertDialog.Builder(activity)
            .setTitle("Tester access")
            .setView(body)
            .setPositiveButton("SAVE", null)
            .setNeutralButton("REMOVE", null)
            .setNegativeButton("Close", null)
            .create()
        dialog.setOnDismissListener { field.text.clear() }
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
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).visibility = if (saved) View.VISIBLE else View.GONE
    }

    private fun save() {
        val entered = field.text.toString().trim()
        field.text.clear()
        when {
            entered.isEmpty() -> refresh("Paste the token first.")
            !TesterToken.looksValid(entered) -> refresh("That isn't a fine-grained GitHub token (they start with github_pat_).")
            TesterToken.save(activity, entered) -> { refresh("Saved."); onChanged() }
            else -> refresh("This phone couldn't store it securely, so it wasn't saved.")
        }
    }

    private fun remove() {
        AlertDialog.Builder(activity)
            .setTitle("Remove the token?")
            .setMessage("It is deleted from this phone. It still works on GitHub until you revoke it there.")
            .setPositiveButton("REMOVE") { _, _ ->
                TesterToken.clear(activity)
                refresh("Removed from this phone.")
                onChanged()
            }
            .setNeutralButton("REMOVE AND OPEN GITHUB") { _, _ ->
                TesterToken.clear(activity)
                refresh("Removed from this phone. Revoke it on GitHub's token page.")
                onChanged()
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(TesterToken.TOKEN_SETTINGS_URL))) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
