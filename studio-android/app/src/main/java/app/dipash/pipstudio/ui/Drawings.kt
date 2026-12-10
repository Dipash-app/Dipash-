package app.dipash.pipstudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import app.dipash.pipstudio.draw.EpisodeData
import app.dipash.pipstudio.draw.EpisodeFrame
import app.dipash.pipstudio.draw.Ink
import app.dipash.pipstudio.draw.Pose
import app.dipash.pipstudio.draw.Puppet
import app.dipash.pipstudio.draw.Stage
import app.dipash.pipstudio.model.CharacterLook
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Scene
import app.dipash.pipstudio.model.Viseme
import kotlin.math.min

/** A character drawn to fit the box, feet on the bottom. */
@Composable
fun PuppetView(look: CharacterLook, pose: Pose, expression: Expression, modifier: Modifier, viseme: Viseme = Viseme.X, blinkK: Float = 1f) {
    val ink = remember { Ink(android.graphics.Canvas()) }
    Canvas(modifier) {
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            ink.canvas = nc
            val k = min(size.width / Puppet.BOX_W, size.height / Puppet.BOX_H)
            val save = nc.save()
            nc.translate(size.width / 2 - Puppet.BOX_W * k / 2, size.height - Puppet.BOX_H * k)
            nc.scale(k, k)
            Puppet.draw(ink, look, pose, expression, viseme, blinkK)
            nc.restoreToCount(save)
        }
    }
}

/** A whole video frame (or a frozen scene) scaled to the box. */
@Composable
fun FrameView(data: EpisodeData, t: Double, modifier: Modifier, scene: Scene? = null) {
    val ink = remember { Ink(android.graphics.Canvas()) }
    Canvas(modifier) {
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            ink.canvas = nc
            val k = min(size.width / data.width, size.height / data.height)
            val save = nc.save()
            nc.clipRect(0f, 0f, size.width, size.height)
            nc.translate(size.width / 2 - data.width * k / 2, size.height / 2 - data.height * k / 2)
            nc.scale(k, k)
            nc.clipRect(0f, 0f, data.width.toFloat(), data.height.toFloat())
            if (scene != null) { nc.drawColor(app.dipash.pipstudio.draw.PAPER); Stage.draw(ink, data, scene, scene.start, still = true) }
            else EpisodeFrame.draw(ink, data, t)
            nc.restoreToCount(save)
        }
    }
}
