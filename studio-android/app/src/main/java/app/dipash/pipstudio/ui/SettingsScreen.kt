package app.dipash.pipstudio.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.dipash.pipstudio.youtube.YouTube
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.Locale

@Composable
fun SettingsScreen(studio: app.dipash.pipstudio.Studio, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var channel by remember { mutableStateOf<String?>(null) }
    var ytError by remember { mutableStateOf<String?>(null) }
    var voices by remember { mutableStateOf<String?>(null) }
    val sha1 = remember { signingSha1(context) }

    fun check(token: String) = scope.launch {
        runCatching { YouTube.channelTitle(token) }.onSuccess { channel = it ?: "Signed in, but this Google account has no YouTube channel yet." }
            .onFailure { ytError = it.message }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) runCatching { YouTube.fromResult(context, res.data) }.onSuccess { check(it) }.onFailure { ytError = it.message }
        else ytError = "Google sign-in was cancelled."
    }

    // which voices the phone has for caption sync (checked once when this screen opens)
    DisposableEffect(Unit) {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(context) { status ->
            val t = tts
            voices = if (status != TextToSpeech.SUCCESS || t == null) "No text-to-speech engine found."
            else listOf("English" to Locale.US, "Hindi" to Locale.forLanguageTag("hi-IN")).joinToString("\n") { (name, loc) ->
                val a = t.isLanguageAvailable(loc)
                val offline = t.voices?.any {
                    it.locale.language == loc.language && !it.isNetworkConnectionRequired &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
                } == true
                "$name: " + when {
                    a < TextToSpeech.LANG_AVAILABLE -> "not installed"
                    offline -> "ready (works offline)"
                    else -> "available online only"
                }
            } + "\nEngine: ${t.defaultEngine}"
        }
        onDispose { tts?.shutdown() }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextHi) }
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }
        Card(title = "Your channel") {
            val brand by studio.store.brand.collectAsState()
            var name by remember(brand) { mutableStateOf(brand.name) }
            var tagline by remember(brand) { mutableStateOf(brand.tagline) }
            Hint("Used on the end card. A hyphen splits the name into the orange part and the dark part, like Sci-Loops.")
            androidx.compose.material3.OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("Channel name") }, singleLine = true)
            androidx.compose.material3.OutlinedTextField(tagline, { tagline = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Tagline") }, singleLine = true)
            SecondaryButton("Save", Modifier.fillMaxWidth(), enabled = name.isNotBlank() && (name != brand.name || tagline != brand.tagline)) {
                studio.store.saveBrand(app.dipash.pipstudio.model.Brand(name.trim(), tagline.trim()))
            }
        }
        Card(title = "Media sources (Faceless videos)") { MediaKeys(studio) }
        Card(title = "AI scene director") {
            Hint("Plans scenes from your script and prompts on the phone itself; nothing is sent anywhere.")
            AiStatus()
            GemmaSetup()
        }
        Card(title = "Caption sync voice") {
            Hint("Pip Studio reads your script with the phone's own voice to find where each word is in your recording. Nothing is sent anywhere.")
            Text(voices ?: "Checking…", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Voice settings", Modifier.weight(1f)) { open(context, Intent("com.android.settings.TTS_SETTINGS")) }
                SecondaryButton("Install voices", Modifier.weight(1f)) { open(context, Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
            }
        }
        Card(title = "YouTube") {
            Hint("One-time setup in Google Cloud (free):")
            Text("1. console.cloud.google.com → create a project.\n" +
                "2. APIs & Services → Library → enable \"YouTube Data API v3\".\n" +
                "3. OAuth consent screen → External, add your Google account as a test user.\n" +
                "4. Credentials → Create OAuth client ID → Android, with:", style = MaterialTheme.typography.bodyMedium)
            SelectionContainer {
                Column {
                    Text("Package name: ${context.packageName}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    Text("SHA-1: ${sha1 ?: "unknown"}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
            SecondaryButton("Copy SHA-1", Modifier.fillMaxWidth(), enabled = sha1 != null) {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("SHA-1", sha1))
            }
            Hint("Uploads from projects Google hasn't audited are private until you change them in YouTube Studio.", Coral)
            PrimaryButton("Sign in and check", Modifier.fillMaxWidth()) {
                ytError = null; channel = null
                scope.launch {
                    runCatching { YouTube.authorize(context) }.onSuccess { a ->
                        when (a) {
                            is YouTube.Auth.Token -> check(a.accessToken)
                            is YouTube.Auth.NeedsUser -> consent.launch(IntentSenderRequest.Builder(a.intent.intentSender).build())
                        }
                    }.onFailure { ytError = it.message }
                }
            }
            channel?.let { Hint("Connected: $it", Good) }
            ytError?.let { Hint(it, Bad) }
            Hint("To sign out or remove access: Google Account → Security → Third-party apps.")
        }
        Card(title = "About") {
            Hint("Pip Studio ${versionName(context)}. Everything is made on this phone: caption sync, animation, video and thumbnails. " +
                "Only YouTube uploads use the internet.")
        }
        Gap(40)
    }
}

private fun open(context: Context, intent: Intent) {
    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) { }
}

private fun versionName(context: Context) = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""

/** SHA-1 of the certificate this app is signed with: what Google Cloud asks for. */
@Suppress("DEPRECATION")
private fun signingSha1(context: Context): String? = runCatching {
    val pm = context.packageManager
    val sig = if (Build.VERSION.SDK_INT >= 28) {
        pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo!!.apkContentsSigners.first()
    } else pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures!!.first()
    MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }
}.getOrNull()
