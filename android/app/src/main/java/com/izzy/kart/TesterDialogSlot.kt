package com.izzy.kart

import android.app.Activity
import android.app.Dialog
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/** Both entry points in Settings share one modal slot. Called only on the UI thread. */
internal object TesterDialogSlot {
    private val dialogs = WeakHashMap<Activity, WeakReference<Dialog>>()

    fun replace(activity: Activity, next: Dialog) {
        val old = dialogs.put(activity, WeakReference(next))?.get()
        if (old !== next) old?.dismiss()
    }

    fun owns(activity: Activity, dialog: Dialog): Boolean = dialogs[activity]?.get() === dialog

    fun release(activity: Activity, dialog: Dialog) {
        if (owns(activity, dialog)) dialogs.remove(activity)
    }
}
