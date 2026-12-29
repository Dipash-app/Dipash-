package com.dipash.app.core.design.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dipash.app.core.data.settings.AppSettings
import com.dipash.app.core.data.settings.JournalPalette
import com.dipash.app.core.design.Accent
import com.dipash.app.core.design.Look
import com.dipash.app.core.design.ThemeDice

/**
 * The theme dice's behaviour, shared by Settings → Appearance and Home: a tap rolls a random readable look (with the
 * Journal on, it switches to "Your theme", so the roll shows) and names it with Undo; Undo or a long-press brings back
 * the look, accent and Journal colours from before. The message goes after 6 s. Made by [rememberThemeDice].
 */
@Stable
class ThemeDiceControl internal constructor() {
    /** The roll's name, or "Back to your previous look"; null when nothing is said. */
    var message by mutableStateOf<String?>(null)
        private set
    /** Whether the message offers Undo (after a roll, not after going back). */
    var undoable by mutableStateOf(false)
        private set
    /** Counts rolls (the button's short turn) and messages (each one stays its full 6 s). */
    internal var rolls by mutableIntStateOf(0)
    internal var said by mutableIntStateOf(0)

    internal var settings: AppSettings = AppSettings()
    internal var systemDark = false
    internal var onLook: (Look, Accent?) -> Unit = { _, _ -> }
    internal var onRestoreLook: (Look, Accent, JournalPalette?) -> Unit = { _, _, _ -> }

    fun roll() {
        val s = settings
        val roll = ThemeDice.roll(s.look, s.accent, systemDark, journal = s.journalPalette.takeIf { s.journal })
        onLook(roll.look, roll.accent)
        say(roll.name, undo = true)
        rolls++
    }

    fun back() {
        val saved = ThemeDice.previous ?: return
        onRestoreLook(saved.look, saved.accent, saved.journal)
        say("Back to your previous look", undo = false)
    }

    fun dismiss() { message = null }

    private fun say(text: String, undo: Boolean) { message = text; undoable = undo; said++ }
}

/**
 * The dice for the screen showing it. [onLook] applies a roll as a user's choice (SettingsRepository.rollLook);
 * [onRestoreLook] puts back the look, accent and, when it was saved, the Journal palette (SettingsRepository.restoreLook).
 */
@Composable
fun rememberThemeDice(
    settings: AppSettings,
    systemDark: Boolean,
    onLook: (Look, Accent?) -> Unit,
    onRestoreLook: (Look, Accent, JournalPalette?) -> Unit,
): ThemeDiceControl {
    val dice = remember { ThemeDiceControl() }
    // Read at the tap, so the roll always starts from the look on screen now.
    dice.settings = settings; dice.systemDark = systemDark
    SideEffect { dice.onLook = onLook; dice.onRestoreLook = onRestoreLook }
    LaunchedEffect(dice.said) { if (dice.message != null) { kotlinx.coroutines.delay(6_000); dice.dismiss() } }
    return dice
}

/**
 * The dice as a 48 dp button: a tap rolls, a long-press goes back. [backdrop]: a soft disc behind the die where it sits
 * over a picture. One quick turn on a roll, none with the system's animations off; nothing moves while idle.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ThemeDiceButton(dice: ThemeDiceControl, tint: Color, modifier: Modifier = Modifier, backdrop: Color? = null, iconSize: androidx.compose.ui.unit.Dp = 22.dp) {
    val context = LocalContext.current
    val still = remember {
        runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(dice.rolls) { if (dice.rolls > 0 && !still) { turn.snapTo(0f); turn.animateTo(1f, tween(320)) } }
    Box(
        modifier.size(48.dp).clip(CircleShape)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = "Roll a random theme", onLongClickLabel = "Back to the previous theme",
                onLongClick = dice::back, onClick = dice::roll,
            )
            .semantics { contentDescription = "Theme dice" },
        contentAlignment = Alignment.Center,
    ) {
        if (backdrop != null) Box(Modifier.size(iconSize + 14.dp).clip(CircleShape).background(backdrop))
        DiceIcon(tint, Modifier.size(iconSize).graphicsLayer { rotationZ = turn.value * 180f })
    }
}

/**
 * What the dice did, with Undo after a roll. [floating]: raised over the page (Home), and read out when it appears;
 * otherwise a plain strip in the list (Settings).
 */
@Composable
fun ThemeDiceMessage(dice: ThemeDiceControl, modifier: Modifier = Modifier, floating: Boolean = false) {
    val m = dice.message ?: return
    val c = MaterialTheme.colorScheme
    Surface(
        modifier.testTag("themeDiceMessage").then(if (floating) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
        shape = MaterialTheme.shapes.small,
        color = c.surfaceVariant,
        shadowElevation = if (floating) 6.dp else 0.dp,
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(m, style = MaterialTheme.typography.bodyMedium, color = c.onSurface, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
            if (dice.undoable) TextButton(onClick = dice::back, modifier = Modifier.testTag("themeDiceUndo")) { Text("Undo") }
        }
    }
}

/** A die showing five, drawn in [color]. */
@Composable
fun DiceIcon(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.minDimension
        drawRoundRect(color, cornerRadius = CornerRadius(w * 0.22f), style = Stroke(w * 0.09f))
        val r = w * 0.085f
        listOf(0.3f to 0.3f, 0.7f to 0.3f, 0.5f to 0.5f, 0.3f to 0.7f, 0.7f to 0.7f).forEach { (x, y) ->
            drawCircle(color, r, Offset(w * x, w * y))
        }
    }
}
