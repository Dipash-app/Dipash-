package com.dipash.app

import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import java.io.File

/**
 * Owner's TV crash: the player couldn't open because R.drawable.player_action named a theme attribute in a selector
 * item, which can't be resolved when the drawable is inflated (Resources$NotFoundException).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "television-xhdpi")
class PlayerDrawablesTest {
    @Test fun playerActionInflatesOnTv() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        assertNotNull(ContextCompat.getDrawable(activity, R.drawable.player_action))
    }

    @Test fun noDrawableItemPointsAtAThemeAttribute() {
        val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
        val bad = res.walkTopDown().filter { it.isFile && it.extension == "xml" && it.parentFile.name.startsWith("drawable") }
            .filter { it.readText().contains("android:drawable=\"?") }.map { it.name }.toList()
        assertTrue("Theme attributes in drawable items: $bad", bad.isEmpty())
    }
}
