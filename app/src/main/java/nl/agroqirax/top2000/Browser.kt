package nl.agroqirax.top2000

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri

/**
 * Opens [url] in the browser, never in this app: for links the app claims but can't show. A plain
 * link would come straight back here, so a bare "https://" link picks the app, as only browsers
 * open any website. Without a browser, whatever else opens the link is offered.
 */
fun Context.openInBrowser(url: String) {
    val newTask = if (this is Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK
    val view = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(newTask)
    val inBrowser = browserIntent(url).addFlags(newTask)
    try {
        startActivity(inBrowser)
    } catch (_: ActivityNotFoundException) {
        val others = Intent.createChooser(view, null)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, MainActivity::class.java)))
            .addFlags(newTask)
        try {
            startActivity(others)
        } catch (_: Exception) {
            // Nothing can show it.
        }
    }
}

/** Opens [url] in the browser, also when this app claims it: see [openInBrowser]. */
fun browserIntent(url: String): Intent = Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE).apply {
    selector = Intent(Intent.ACTION_VIEW, "https://".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
}

/**
 * Starts [intent], or says no app can open it: a TV in particular may lack a browser, a file
 * picker or some of the system's settings pages.
 */
fun Context.startOrSay(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
    }
}
