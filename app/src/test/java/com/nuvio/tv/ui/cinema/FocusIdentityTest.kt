package com.nuvio.tv.ui.cinema

import com.nuvio.tv.ui.screens.home.HeroCarouselRow
import com.nuvio.tv.ui.screens.home.HeroPreview
import com.nuvio.tv.ui.screens.home.ModernCarouselItem
import com.nuvio.tv.ui.screens.home.ModernPayload
import com.nuvio.tv.ui.util.StableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FocusIdentityTest {
    private fun item(key: String, id: String, backdrop: String? = null) = ModernCarouselItem(
        key = key,
        title = id,
        subtitle = null,
        imageUrl = null,
        heroPreview = HeroPreview(
            title = id, logo = null, description = null, contentTypeText = null, yearText = null,
            imdbText = null, genres = StableList(emptyList()), poster = null, backdrop = backdrop, imageUrl = null
        ),
        payload = ModernPayload.Catalog("row::$id", id, "movie", "", id, null, "movie")
    )

    private fun row(vararg items: ModernCarouselItem) = HeroCarouselRow("row", "Row", 0, StableList(items.toList()))

    @Test
    fun `a real card replacing a placeholder is a new focus`() {
        val loading = row(item("row_0", "__placeholder_0"), item("row_1", "__placeholder_1"))
        val loaded = row(item("catalog_row_tt1_0", "tt1"), item("catalog_row_tt2_0", "tt2"))
        assertNotEquals(focusIdentity(loading to 0), focusIdentity(loaded to 0))
    }

    @Test
    fun `extra details and cards inserted in front are not a new focus`() {
        val before = row(item("a", "tt1"))
        val after = row(item("new", "tt0"), item("a", "tt1", backdrop = "https://example.com/b.jpg"))
        assertEquals(focusIdentity(before to 0), focusIdentity(after to 1))
    }

    @Test
    fun `the first card of an empty row is a new focus`() {
        assertNotEquals(focusIdentity(row() to 0), focusIdentity(row(item("a", "tt1")) to 0))
        assertNull(focusIdentity(null))
    }

    @Test
    fun `a screen reader hears the card, its row and its place`() {
        val loaded = row(item("a", "First"), item("b", "Second"))
        assertEquals("Second, Row, 2/2", cardDescription(loaded, 1))
        assertEquals("Row", cardDescription(row(item("row_0", "")), 0))
    }
}
