package com.dipash.app.core.design.components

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
            .then(if (filled) Modifier.background(c.primary) else Modifier.background(c.onBackground.copy(alpha = 0.06f)))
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
