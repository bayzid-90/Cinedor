package com.example

import com.example.data.model.MediaItem
import com.example.data.remote.TitleEdits
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The rating the admin sets for a title wins on every phone; empty or wrong ones change nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RatingEditTest {
    @After fun reset() { TitleEdits.update(null) }
    private fun film(name: String, rating: String = "7.1") = MediaItem(id = "1", title = name, rating = rating)

    @Test fun adminRatingWins() {
        TitleEdits.update(JSONObject("""{"dark":{"rating":"9.2"},"avatar":{"title":"Avatar Blue","rating":"8"}}"""))
        assertEquals("9.2", TitleEdits.apply(film("Dark (2017)"))?.rating)
        assertEquals("8.0", TitleEdits.apply(film("Avatar", ""))?.rating)
        // Also when the title already shows its new name.
        assertEquals("8.0", TitleEdits.rating("Avatar Blue"))
        assertEquals("7.1", TitleEdits.apply(film("Loki"))?.rating)
        assertEquals("", TitleEdits.rating("Loki"))
    }

    @Test fun badRatingsAreIgnored() {
        TitleEdits.update(JSONObject("""{"dark":{"rating":"99"},"loki":{"title":"Loki 2"}}"""))
        assertEquals("7.1", TitleEdits.apply(film("Dark"))?.rating)
        assertEquals("7.1", TitleEdits.apply(film("Loki"))?.rating)
        listOf("", "abc", "0", "11", "-3", "8.5.1").forEach { assertEquals(it, "", TitleEdits.cleanRating(it)) }
        assertEquals("8.5", TitleEdits.cleanRating("8,5"))
        assertEquals("8.5", TitleEdits.cleanRating("৮.৫"))
        assertEquals("10.0", TitleEdits.cleanRating(" 10 "))
    }
}
