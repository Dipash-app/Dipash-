package com.dipash.app

import androidx.activity.ComponentActivity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.dipash.app.core.data.metadata.Tmdb
import com.dipash.app.core.player.AgePlate
import com.dipash.app.core.player.AgeRating
import com.dipash.app.core.player.ContentAdvice
import com.dipash.app.core.player.ContentAdvice.Item
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Per-category content advice in the player's start overlay (2.4.1). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w800dp-h360dp-land-xhdpi")
class ContentAdviceTest {

    @Test fun levelsComeOnlyFromTheBoardsWords() {
        assertEquals(listOf(Item("Violence", "Strong")), ContentAdvice.parse(listOf("Strong violence")))
        assertEquals(listOf(Item("Frightening", "Mild")), ContentAdvice.parse(listOf("mild threat")))
        assertEquals(listOf(Item("Violence", "Very strong")), ContentAdvice.parse(listOf("Very strong bloody violence")))
        assertEquals(listOf(Item("Violence", "Graphic")), ContentAdvice.parse(listOf("graphic violence")))
        assertEquals(listOf(Item("Sex & nudity", "Moderate")), ContentAdvice.parse(listOf("Moderate sex references")))
        // No level word, no level: nothing is guessed.
        assertEquals(listOf(Item("Language", null)), ContentAdvice.parse(listOf("Language")))
        assertEquals(listOf(Item("Violence", null)), ContentAdvice.parse(listOf("Violence")))
        // "strongly" isn't the word "strong".
        assertEquals(listOf(Item("Themes", null)), ContentAdvice.parse(listOf("Strongly adult themes")))
    }

    @Test fun categories() {
        assertEquals("Language", ContentAdvice.parse(listOf("Infrequent coarse language")).single().category)
        assertEquals("Language", ContentAdvice.parse(listOf("Profanity")).single().category)
        assertEquals("Sex & nudity", ContentAdvice.parse(listOf("Nudity")).single().category)
        assertEquals("Frightening", ContentAdvice.parse(listOf("Horror")).single().category)
        assertEquals("Drugs & alcohol", ContentAdvice.parse(listOf("Drug use")).single().category)
        assertEquals("Drugs & alcohol", ContentAdvice.parse(listOf("Alcohol and smoking")).single().category)
        assertEquals("Themes", ContentAdvice.parse(listOf("Suicide")).single().category)
        assertEquals("Themes", ContentAdvice.parse(listOf("Discrimination")).single().category)
        // Brazil's ClassInd, in Portuguese.
        assertEquals("Violence", ContentAdvice.parse(listOf("Violência")).single().category)
        assertEquals("Drugs & alcohol", ContentAdvice.parse(listOf("Drogas")).single().category)
        assertEquals("Language", ContentAdvice.parse(listOf("Linguagem imprópria")).single().category)
        assertEquals("Sex & nudity", ContentAdvice.parse(listOf("Nudez")).single().category)
        assertEquals("Frightening", ContentAdvice.parse(listOf("Medo")).single().category)
        // Anything else keeps the board's own words.
        assertEquals(listOf(Item("Dangerous behaviour", null)), ContentAdvice.parse(listOf("dangerous behaviour")))
        assertEquals(listOf(Item("Injury detail", "Strong")), ContentAdvice.parse(listOf("strong injury detail")))
        assertEquals(listOf(Item("Strong", null)), ContentAdvice.parse(listOf("Strong")))
        assertEquals(emptyList<Item>(), ContentAdvice.parse(listOf(" ", "")))
    }

    @Test fun oneLinePerCategoryStrongestFirst() {
        // The same category twice keeps the stronger level; a level beats none.
        assertEquals(listOf(Item("Violence", "Strong")), ContentAdvice.parse(listOf("Mild violence", "Strong violence", "Violence")))
        assertEquals(listOf(Item("Violence", "Mild")), ContentAdvice.parse(listOf("Violence", "Mild violence")))
        // Levels first, strongest first; then the rest in the board's order.
        assertEquals(
            listOf(Item("Frightening", "Intense"), Item("Language", "Strong"), Item("Violence", "Mild"), Item("Drugs & alcohol", null), Item("Sex & nudity", null)),
            ContentAdvice.parse(listOf("Drug use", "Mild violence", "Strong language", "Sexual content", "Intense horror")),
        )
        // At most five lines.
        val many = ContentAdvice.parse(listOf("Violence", "Language", "Sex", "Threat", "Drugs", "Themes", "Gambling"))
        assertEquals(5, many.size)
        assertEquals(listOf("Violence", "Language", "Sex & nudity", "Frightening", "Drugs & alcohol"), many.map { it.category })
    }

    @Test fun boards() {
        assertEquals("CBFC", ContentAdvice.board("IN"))
        assertEquals("BBFC", ContentAdvice.board("gb"))
        assertEquals("MPA", ContentAdvice.board("US", "R"))
        assertEquals("TV Parental Guidelines", ContentAdvice.board("US", "TV-MA"))
        assertEquals("ClassInd", ContentAdvice.board("BR"))
        assertEquals("FSK", ContentAdvice.board("DE"))
        assertNull(ContentAdvice.board("CA"))
        assertNull(ContentAdvice.board("XX"))
        assertNull(ContentAdvice.board(null))
    }

    @Test fun ratingCarriesItsCountry() {
        val text = AgeRating.encode("UA 16+", listOf("Violence", "~odd"), "IN")
        assertEquals("UA 16+|Violence|odd|~IN", text)
        val r = AgeRating.decode(text)!!
        assertEquals(AgeRating("UA 16+", listOf("Violence", "odd"), "IN", null), r)
        assertEquals("CBFC", r.board)
        assertNull(r.adviceSource)
        // Reasons borrowed from another board: said under the list.
        val b = AgeRating.decode(AgeRating.encode("TV-MA", listOf("Strong language"), "US", "GB"))!!
        assertEquals("US", b.country); assertEquals("GB", b.reasonsCountry)
        assertEquals("TV Parental Guidelines", b.board)
        assertEquals("Warnings from BBFC", b.adviceSource)
        assertEquals("TV-MA|Strong language|~US", AgeRating.encode("TV-MA", listOf("Strong language"), "US", "US"))
        // Values saved before 2.4.1 read as before.
        val old = AgeRating.decode("A|Violence|Drug / alcohol use")!!
        assertEquals(AgeRating("A", listOf("Violence", "Drug / alcohol use")), old)
        assertNull(old.board); assertNull(old.adviceSource)
        assertEquals("A|Violence", AgeRating.encode("A", listOf("Violence")))
        assertNull(AgeRating.decode("~IN"))
        assertNull(AgeRating.decode("|~IN"))
    }

    @Test fun tmdbSaysWhereBorrowedReasonsCameFrom() {
        // US TV rating with no reasons; GB gives some.
        val json = Json.parseToJsonElement(
            """{"content_ratings":{"results":[
                {"iso_3166_1":"US","rating":"TV-MA","descriptors":[]},
                {"iso_3166_1":"GB","rating":"15","descriptors":["Strong language","Violence"]}]}}"""
        ) as JsonObject
        val r = Tmdb.contentRating(json)!!
        val decoded = AgeRating.decode(r.encoded())!!
        assertEquals(r.code, decoded.code)
        if (r.country != "GB") assertEquals("Warnings from BBFC", decoded.adviceSource) else assertNull(decoded.adviceSource)
    }

    @Test fun plateOverVideo() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val root = FrameLayout(activity).apply { setBackgroundColor(0xFF2A3440.toInt()) }
        val plate = AgePlate.build(activity, null)
        val r = AgeRating("A", listOf("Strong language", "Moderate horror", "Mild violence", "Drug use"), "IN")
        AgePlate.bind(plate, r)
        plate.visibility = View.VISIBLE
        val d = activity.resources.displayMetrics.density
        root.addView(plate, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            topMargin = (28 * d).toInt(); marginStart = (36 * d).toInt()
        })
        activity.setContentView(root)
        assertEquals("Rated A, CBFC. Language, strong. Frightening, moderate. Violence, mild. Drugs & alcohol.", plate.contentDescription)
        assertEquals("A  ·  CBFC", AgePlate.codeLine(r, 13).toString())
        assertEquals("Language · Strong", AgePlate.adviceLine(ContentAdvice.Item("Language", "Strong")).toString())
        root.captureRoboImage("build/outputs/roborazzi/player_content_advice.png")
    }
}
