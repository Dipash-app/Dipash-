package com.dipash.app

import com.dipash.app.core.data.metadata.PeopleOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleOrderTest {
    private data class P(val name: String, val role: String?, val photo: Boolean)

    @Test fun castCharactersNamedAfterJobsDontJumpAhead() {
        val cast = listOf(P("Liam", "Third Assistant Director", true), P("Lincoln", "Director of Photography", false),
            P("Joseph", "First Assistant Director", true), P("Tom", "Matt Hagen", true))
        assertEquals(listOf("Liam", "Joseph", "Tom", "Lincoln"), PeopleOrder.sorted(cast, false, { it.role }, { it.photo }).map { it.name })
    }

    @Test fun crewDirectorFirstAndPhotoLessLast() {
        val crew = listOf(P("Watkins", "Director", true), P("Hardy", "Director of Photography", false),
            P("Flanagan", "Screenplay", true), P("Amini", "Screenplay", true), P("Nolan", "Producer · Director", false))
        assertEquals(listOf("Watkins", "Flanagan", "Amini", "Hardy", "Nolan"), PeopleOrder.sorted(crew, true, { it.role }, { it.photo }).map { it.name })
    }

    @Test fun exactDirectorJob() {
        assertTrue(PeopleOrder.isDirector("Writer · Director"))
        assertFalse(PeopleOrder.isDirector("Director of Photography"))
        assertFalse(PeopleOrder.isDirector("Assistant Director"))
        assertFalse(PeopleOrder.isDirector(null))
    }
}
