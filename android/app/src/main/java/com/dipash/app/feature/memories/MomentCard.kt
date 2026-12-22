package com.dipash.app.feature.memories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dipash.app.core.design.SerifDisplay
import com.dipash.app.core.design.components.JournalKicker

/** The two shapes a moment card comes in: tall for stories and status, square for chats and feeds. */
enum class CardShape(val width: Dp, val height: Dp) { Tall(360.dp, 640.dp), Square(360.dp, 360.dp) }

/**
 * What a card shows. Only words the user chose to share: the line is left out when they say so, or when Safe Story
 * Mode would hide it. No link, file name, add-on or account detail is ever on a card.
 */
data class MomentCardData(
    val title: String,
    val year: String?,
    val episode: String?,
    val time: String,
    val line: String?,
    val note: String?,
)

/**
 * A shareable moment, drawn in the current theme's colours. [picture] is the scene's frame, else the poster; with
 * neither, the card is designed to stand alone (a large time and a rule), never an empty frame.
 */
@Composable
fun MomentCard(d: MomentCardData, shape: CardShape, modifier: Modifier = Modifier, picture: (@Composable (Modifier) -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val words = d.line?.takeIf { it.isNotBlank() }
    val tall = shape == CardShape.Tall
    Column(modifier.size(shape.width, shape.height).background(c.background).testTag("momentCard")) {
        if (picture != null) {
            Box(Modifier.fillMaxWidth().weight(if (tall) 1.5f else 0.55f)) {
                picture(Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to c.background)))
            }
        } else {
            // No picture: the time itself becomes the image.
            Column(Modifier.fillMaxWidth().weight(if (tall) 0.9f else 0.55f).padding(horizontal = 28.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom) {
                Box(Modifier.width(36.dp).height(2.dp).background(c.primary))
                Text(d.time, fontFamily = SerifDisplay, fontSize = if (tall) 84.sp else 64.sp, lineHeight = if (tall) 88.sp else 66.sp, color = c.onBackground, modifier = Modifier.padding(top = 10.dp))
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 28.dp).padding(top = 14.dp, bottom = 22.dp)) {
            Text("A MOMENT FROM", style = JournalKicker, color = c.primary)
            Text(d.title, fontFamily = SerifDisplay, fontSize = if (tall) 30.sp else 24.sp, lineHeight = if (tall) 34.sp else 28.sp, color = c.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            Text(listOfNotNull(d.year, d.episode, if (picture != null) "at ${d.time}" else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            if (words != null) {
                Text("\u201C$words\u201D", fontFamily = SerifDisplay, fontStyle = FontStyle.Italic, fontSize = if (tall) 24.sp else 19.sp, lineHeight = if (tall) 30.sp else 24.sp,
                    color = c.onBackground, maxLines = if (tall) 5 else 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (tall) 18.dp else 10.dp))
            }
            // The square card keeps to one: the line, or the note when there's no line.
            d.note?.takeIf { it.isNotBlank() && (tall || words == null) }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp)) }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(c.primary))
                Text("DIPASH", style = JournalKicker, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}
