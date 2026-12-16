package com.izzy.kart

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** External destinations only. The game never files reports or attaches logs. */
internal enum class CommunityLink(val address: String) {
    DISCORD("https://discord.gg/yxdYrFNqvN"),
    GITHUB("https://github.com/JPLuker/SpaghettiKartTour"),
    GITHUB_ISSUES("https://github.com/JPLuker/SpaghettiKartTour/issues"),
    DISCORD_ISSUES("https://discord.gg/9D2TJx49WU");

    fun intent(): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE)

    fun open(activity: Activity) {
        try {
            activity.startActivity(intent())
        } catch (_: ActivityNotFoundException) {
            // A stripped-down Android install may not have a browser or Discord.
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("Spaghetti Kart Tour link", address))
                Toast.makeText(activity, "No app could open the link. Link copied.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(activity, "No app could open this link.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
