package com.dipash.app.core.design.components

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.model.Title
import com.dipash.app.core.model.TitleType

/*
 * Small pieces shared by the Cinema Journal screens (Settings → Appearance; phones and tablets only): the brass
 * small-caps kicker, the square-cornered buttons, a section heading and a title's one-line meta.
 */

/** Small capitals with wide spacing, for kickers ("THE FEATURE PRESENTATION") and meta lines. */
val JournalKicker = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.SemiBold)

/** Side margin of the journal pages. */
val JournalEdge: Dp = 22.dp

/** A flat button with barely rounded corners: brass when [filled], a faint wash otherwise. */
@Composable
fun JournalButton(text: String, filled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.clip(RoundedCornerShape(2.dp))
            .then(if (filled) Modifier.background(LocalButtonBrass.current ?: c.primary) else Modifier.background(c.onBackground.copy(alpha = 0.06f)))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(text, style = JournalKicker.copy(fontWeight = FontWeight.Bold), color = if (filled) c.onPrimary else c.onBackground)
    }
}

/** A section's heading: a thin rule, a small brass kicker, a serif line and an optional plain line under it. */
@Composable
fun JournalHeading(kicker: String, title: String, sub: String? = null, modifier: Modifier = Modifier, edge: Dp = JournalEdge) {
    val c = MaterialTheme.colorScheme
    Column(modifier.padding(start = edge, end = edge, bottom = 14.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 14.dp), color = c.outline, thickness = 0.5.dp)
        Text(kicker.uppercase(), style = JournalKicker, color = c.primary)
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.onBackground, modifier = Modifier.padding(top = 6.dp))
        sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
    }
}

/** "2019 · DRAMA · CRIME · SERIES": the year, two genres, and whether it's a series. */
fun journalMeta(t: Title): String? = listOfNotNull(
    t.year?.take(4), t.genres.take(2).joinToString(" · ").ifBlank { null }, if (t.type == TitleType.Series) "SERIES" else null,
).joinToString(" · ").uppercase().ifBlank { null }

/**
 * A "more" link in the journal: warm brass words and a small arrow, no fill and no outline, so it never reads as a
 * button. → goes to another page; ↓ / ↑ open and close text in place.
 */
@Composable
fun JournalLink(text: String, arrow: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Row(
        modifier.clip(RoundedCornerShape(2.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.3.sp, fontWeight = FontWeight.Medium)
        Text(text, style = style, color = c.primary)
        Text(arrow, style = style, color = c.primary, modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * Text that shows its first [lines] lines and expands in place ("Show complete synopsis ↓", then "Show less ↑").
 * The link appears only when the text really is cut off.
 */
@Composable
fun JournalExpandableText(
    text: String,
    key: String,
    lines: Int,
    style: TextStyle,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    more: String = "Show complete synopsis",
) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(key) { androidx.compose.runtime.mutableStateOf(false) }
    var cut by androidx.compose.runtime.remember(text) { androidx.compose.runtime.mutableStateOf(false) }
    Column(modifier.animateContentSize()) {
        Text(
            text, style = style, color = color, maxLines = if (open) Int.MAX_VALUE else lines,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow },
        )
        if (cut || open) JournalLink(if (open) "Show less" else more, if (open) "↑" else "↓", Modifier.padding(top = 2.dp).testTag("journalExpand")) { open = !open }
    }
}

/**
 * Fades a picture itself out toward its bottom edge (an alpha mask, not a colour laid over it), so whatever is behind
 * the page, such as the artwork glow, shows through with no seam. [stops] are (position, opacity) pairs.
 */
fun androidx.compose.ui.Modifier.fadeToBottom(vararg stops: Pair<Float, Float>): androidx.compose.ui.Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(*stops.map { (p, a) -> p to androidx.compose.ui.graphics.Color.Black.copy(alpha = a) }.toTypedArray()),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
    }
