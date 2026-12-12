package com.sky.wallapp

import org.junit.Assert.assertEquals
import org.junit.Test

class InterestsTest {

    private fun w(category: String, id: String) = Wallpaper(
        id = id, category = category, categoryName = category, title = null, search = null,
        image = "https://images.pexels.com/$id.jpeg", cloudinaryUrl = null
    )

    private val feed = listOf(
        w("cars", "c1"), w("nature", "n1"), w("cars", "c2"), w("space", "s1"),
        w("nature", "n2"), w("cars", "c3"), w("space", "s2"), w("nature", "n3")
    )

    @Test
    fun noPicksLeavesTheFeedAlone() {
        assertEquals(feed, Interests.mix(feed, emptySet()))
    }

    @Test
    fun twoPickedForEveryOtherKeepingEachGroupsOrder() {
        val keys = Interests.mix(feed, setOf("nature")).map { it.id }
        assertEquals(listOf("n1", "n2", "c1", "n3", "c2", "s1", "c3", "s2"), keys)
    }

    @Test
    fun nothingIsDroppedOrDuplicated() {
        val mixed = Interests.mix(feed, setOf("cars", "space"))
        assertEquals(feed.map { it.key }.sorted(), mixed.map { it.key }.sorted())
    }

    @Test
    fun picksWithNoWallpapersLeaveTheFeedAlone() {
        assertEquals(feed, Interests.mix(feed, setOf("anime")))
    }

    @Test
    fun everythingPickedLeavesTheFeedAlone() {
        assertEquals(feed, Interests.mix(feed, setOf("cars", "nature", "space")))
    }
}
