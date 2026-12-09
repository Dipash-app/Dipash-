package com.dipash.app.core.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The start line outside the player, the same look as the player's own: white semibold words on a dark capsule,
 * cross-fading between steps and gone when [step] is null. The caller places it (lower centre).
 */
@Composable
fun StartLabel(step: StartStep?, kind: StartStep.Kind = StartStep.Kind.VIDEO, modifier: Modifier = Modifier) {
    val tv = com.dipash.app.core.design.components.LocalTv.current
    val context = LocalContext.current
    val still = remember { AgePlate.reduceMotion(context) }
    AnimatedContent(
        targetState = step?.text(kind),
        transitionSpec = {
            if (still) fadeIn(snap()) togetherWith fadeOut(snap())
            else fadeIn(tween(200)) togetherWith fadeOut(tween(200))
        },
        modifier = modifier,
        label = "startLabel",
    ) { text ->
        if (text != null) Box(
            Modifier
                .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(50))
                .padding(horizontal = if (tv) 20.dp else 16.dp, vertical = if (tv) 10.dp else 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(text, color = Color.White, fontSize = if (tv) 16.sp else 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
