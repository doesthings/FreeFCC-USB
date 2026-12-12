package com.freefcc.n1

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast

/** Small helpers for handing off to other apps. None of them need network access. */
object Launchers {

    /** DJI flight apps, most common first. Must match the <queries> block in the manifest. */
    private val DJI_APPS = listOf(
        "dji.go.v5",          // DJI Fly
        "dji.pilot",
        "dji.go.v4",
        "com.dji.industry.pilot",
        "com.dji.industry.pilot.pe",
        "dji.prof.args.pad",
        "com.dji.vision",
        "dji.pilot.pad"
    )

    const val REPO_URL = "https://github.com/doesthings/FreeFCC-USB"
    const val ISSUES_URL = "$REPO_URL/issues/new/choose"

    /** Opens the first installed DJI app. Returns false if none is installed. */
    fun openDjiApp(context: Context): Boolean {
        val pm = context.packageManager
        for (pkg in DJI_APPS) {
            val intent = pm.getLaunchIntentForPackage(pkg) ?: continue
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
        return false
    }

    fun openUrl(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, url, Toast.LENGTH_LONG).show()
        }
    }

    fun copyText(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        // Android 13+ shows its own "copied" confirmation.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareText(context: Context, subject: String, text: String) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, "Share report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
