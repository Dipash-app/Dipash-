package com.dipash.app.feature.addons

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dipash.app.container
import com.dipash.app.core.data.addons.InstallLink
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.design.DipashTheme

/**
 * Opened by an add-on page's Install button (stremio:// or dipash:// links, see [InstallLink]): a see-through screen
 * with only the "Add this add-on?" dialog, over the page that opened it. Nothing is added without a tap on Add.
 */
class InstallLinkActivity : ComponentActivity() {
    private val link = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        take(intent)
        if (link.value == null) {
            Toast.makeText(this, "That link isn't an add-on Dipash can add", Toast.LENGTH_LONG).show()
            finish(); return
        }
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
            DipashTheme(settings.themeMode, settings.accent, look = settings.look) {
                link.value?.let { url ->
                    InstallLinkDialog(url) { msg ->
                        msg?.let { Toast.makeText(applicationContext, it, Toast.LENGTH_LONG).show() }
                        finish()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) InstallLink.manifestUrl(intent.dataString)?.let { link.value = it }
    }
}
