package com.dipash.app.core.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import kotlinx.coroutines.launch
import java.util.UUID

/** True on a television (leanback). Set once at the root from the device's UI mode. */
val LocalTv = staticCompositionLocalOf { false }

/** Width of every focus ring, so a remote user always sees the same gold outline. */
val FocusRingWidth: Dp = 2.5.dp

/**
 * The app-wide indication: the normal touch ripple, plus a gold ring while the item has
 * remote or keyboard focus. Provided as LocalIndication in the theme, so every plain
 * clickable (settings rows, chips, list rows) shows where the remote is.
 */
data class FocusRingIndication(val ring: Color, val radius: Dp = 14.dp) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource) = FocusRingNode(interactionSource, ring, radius)
}

class FocusRingNode(
    private val source: InteractionSource,
    private val ring: Color,
    private val radius: Dp,
) : DelegatingNode(), DrawModifierNode {
    private var focused = false

    init {
        delegate(ripple().create(source))
    }

    override fun onAttach() {
        coroutineScope.launch {
            var count = 0
            source.interactions.collect {
                when (it) {
                    is FocusInteraction.Focus -> count++
                    is FocusInteraction.Unfocus -> count = (count - 1).coerceAtLeast(0)
                }
                val now = count > 0
                if (now != focused) { focused = now; invalidateDraw() }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (!focused) return
        val w = FocusRingWidth.toPx()
        val r = minOf(radius.toPx(), size.minDimension / 2f)
        // Fill a little so the focused row reads even where the ring is near the screen edge.
        drawRoundRect(ring.copy(alpha = 0.12f), cornerRadius = CornerRadius(r, r))
        drawRoundRect(
            ring,
            topLeft = Offset(w / 2, w / 2),
            size = Size(size.width - w, size.height - w),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(w),
        )
    }
}

/**
 * Gold ring and a slight grow while this element (or the clickable inside it) has focus.
 * For Material buttons and anything drawn with its own indication.
 */
@Composable
fun Modifier.focusRing(shape: Shape = RoundedCornerShape(50), grow: Float = 1.05f): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) grow else 1f, label = "focusScale")
    val ring = MaterialTheme.colorScheme.primary
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .onFocusChanged { focused = it.hasFocus }
        .then(if (focused) Modifier.border(FocusRingWidth, ring, shape) else Modifier)
}

/** The remote's Menu key does the long-press action (holding OK does it too). */
fun Modifier.menuKey(onMenu: (() -> Unit)?): Modifier =
    if (onMenu == null) this
    else onPreviewKeyEvent {
        if (it.key == Key.Menu && it.type == KeyEventType.KeyUp) { onMenu(); true } else it.key == Key.Menu
    }

/**
 * Where the remote was on one screen. Kept in the screen's saved state, so coming Back to a
 * screen puts the focus on the card you opened instead of nowhere.
 */
class FocusMemory(var last: String? = null) {
    /** Once anything on this visit took focus, nothing may grab it back (e.g. a card scrolling into view). */
    var settled = false
}

val LocalFocusMemory = compositionLocalOf<FocusMemory?> { null }

/** One memory per screen; call in each navigation destination. */
@Composable
fun rememberFocusMemory(): FocusMemory {
    return rememberSaveable(saver = androidx.compose.runtime.saveable.Saver({ it.last ?: "" }, { FocusMemory(it.ifEmpty { null }) })) { FocusMemory() }
}

/**
 * Records this element as the screen's focus while focused, and takes the focus back when the
 * screen is shown again after Back. Only on TV, where something must always be focused.
 */
@Composable
fun Modifier.focusMemory(): Modifier {
    val memory = LocalFocusMemory.current ?: return this
    if (!LocalTv.current) return this
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!memory.settled && memory.last == id) { memory.settled = true; runCatching { requester.requestFocus() } }
    }
    return focusRequester(requester).onFocusChanged {
        if (it.hasFocus) { memory.last = id; memory.settled = true }
    }
}

/**
 * Where the remote starts on a screen the first time: Watch now on Home, Play on a title,
 * the first row in Settings. Skipped when coming Back (the remembered card wins).
 */
@Composable
fun Modifier.initialFocus(enabled: Boolean = true): Modifier {
    if (!LocalTv.current || !enabled) return this
    val memory = LocalFocusMemory.current
    val requester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (memory == null || (!memory.settled && memory.last == null)) {
            memory?.settled = true
            runCatching { requester.requestFocus() }
        }
    }
    return focusRequester(requester)
}

/** A row or block the remote enters as one: coming back into it returns to the item you left. */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.focusRow(): Modifier = focusRestorer().focusGroup()

/**
 * For sliders: Left and Right step the value, Up and Down always leave the slider, so the
 * remote is never trapped on it. Shows the focus ring too.
 */
@Composable
fun Modifier.sliderKeys(value: Float, range: ClosedFloatingPointRange<Float>, step: Float, onChange: (Float) -> Unit): Modifier {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    return focusRing(RoundedCornerShape(12.dp), grow = 1f).onPreviewKeyEvent {
        val down = it.type == KeyEventType.KeyDown
        when (it.key) {
            Key.DirectionUp -> { if (down) focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Up); true }
            Key.DirectionDown -> { if (down) focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down); true }
            Key.DirectionLeft -> { if (down) onChange((value - step).coerceIn(range)); true }
            Key.DirectionRight -> { if (down) onChange((value + step).coerceIn(range)); true }
            else -> false
        }
    }
}

/**
 * TV keyboards often cover the whole screen, so the button under a text field is hard to find. On a TV the
 * keyboard's action key does the job instead: [ImeAction.Next] moves to the next field, Done submits.
 * Phones and tablets keep their keyboard exactly as it was.
 */
@Composable
fun androidx.compose.foundation.text.KeyboardOptions.tvAction(action: androidx.compose.ui.text.input.ImeAction): androidx.compose.foundation.text.KeyboardOptions =
    if (LocalTv.current) copy(imeAction = action) else this

/** On a TV, the keyboard's Done key runs [onSubmit] (only when [enabled]); elsewhere the keyboard behaves as before. */
@Composable
fun tvSubmit(enabled: Boolean = true, onSubmit: () -> Unit): androidx.compose.foundation.text.KeyboardActions =
    if (LocalTv.current) androidx.compose.foundation.text.KeyboardActions(onDone = { if (enabled) onSubmit() })
    else androidx.compose.foundation.text.KeyboardActions.Default
