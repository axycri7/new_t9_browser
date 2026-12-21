package com.t9mini.browser

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.t9mini.browser.customtabs.CustomTabActivity
import com.t9mini.browser.data.BrowserPrefs
import com.t9mini.browser.util.IncomingIntentParser

/**
 * Transparent intent trampoline that routes:
 * - Android Custom Tabs requests (`EXTRA_SESSION`) to [CustomTabActivity] inside the caller's task
 *   so OAuth2 redirects (`FLAG_ACTIVITY_CLEAR_TOP`) and Back-to-cancel work like Chrome.
 * - Normal `VIEW` / `WEB_SEARCH` / `SEND` requests to [MainActivity] in a separate browser task.
 */
class IntentReceiverActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = BrowserPrefs(this)
        when (val target = IncomingIntentParser.parse(intent, prefs.searchEngine)) {
            is IncomingIntentParser.IncomingTarget.CustomTab -> {
                val customTabIntent = Intent(this, CustomTabActivity::class.java).apply {
                    data = Uri.parse(target.url)
                    intent?.extras?.let { putExtras(it) }
                    // IMPORTANT: Do NOT set FLAG_ACTIVITY_NEW_TASK so CustomTabActivity
                    // stays in the calling app's task for OAuth2 redirect handoff.
                }
                startActivity(customTabIntent)
            }
            is IncomingIntentParser.IncomingTarget.BrowserUrl -> {
                val browserIntent = Intent(this, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = Uri.parse(target.url)
                    putExtra(MainActivity.EXTRA_EXTERNAL_URL, target.url)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(browserIntent)
            }
            IncomingIntentParser.IncomingTarget.None -> Unit
        }
        finish()
    }
}
