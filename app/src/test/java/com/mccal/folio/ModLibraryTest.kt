package com.mccal.folio

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tellerium: the App Library's folder and app orders, and how its dock follows the swipe. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModLibraryTest {
    private val icon: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private fun app(name: String) = AppEntry("com.example.$name/com.example.$name.Main", name, icon)
    private val a = app("a"); private val b = app("b"); private val c = app("c")
    private val auto = linkedMapOf(
        LibraryCategory.SUGGESTIONS to listOf(c, a),
        LibraryCategory.SOCIAL to listOf(a, b, c),
        LibraryCategory.GAMES to listOf(b),
        LibraryCategory.OTHER to listOf(c))

    @Test fun `no orders keeps the automatic layout`() {
        assertEquals(auto.toList(), ModLibrary.arrange(auto, emptyList(), emptyMap()).toList())
    }

    @Test fun `folders you placed come first, the rest stay as they were`() {
        val arranged = ModLibrary.arrange(auto, listOf("GAMES", "OTHER"), emptyMap())
        assertEquals(listOf(LibraryCategory.GAMES, LibraryCategory.OTHER, LibraryCategory.SUGGESTIONS, LibraryCategory.SOCIAL), arranged.keys.toList())
    }

    @Test fun `apps you placed come first in a folder, and suggestions keep their own order`() {
        val arranged = ModLibrary.arrange(auto, emptyList(), mapOf("SOCIAL" to listOf(c.id, a.id), "SUGGESTIONS" to listOf(a.id)))
        assertEquals(listOf(c, a, b), arranged.getValue(LibraryCategory.SOCIAL))
        assertEquals(listOf(c, a), arranged.getValue(LibraryCategory.SUGGESTIONS))
    }

    @Test fun `a saved app that is gone is simply skipped`() {
        val arranged = ModLibrary.arrange(auto, listOf("NOPE"), mapOf("SOCIAL" to listOf("gone/gone.Main", b.id)))
        assertEquals(listOf(b, a, c), arranged.getValue(LibraryCategory.SOCIAL))
        assertEquals(auto.keys.toList(), arranged.keys.toList())
    }

    @Test fun `moving stays inside the list`() {
        assertEquals(listOf(2, 1, 3), ModLibrary.moved(listOf(1, 2, 3), 1, -1))
        assertEquals(listOf(1, 3, 2), ModLibrary.moved(listOf(1, 2, 3), 1, 1))
        assertEquals(listOf(1, 2, 3), ModLibrary.moved(listOf(1, 2, 3), 0, -1))
        assertEquals(listOf(1, 2, 3), ModLibrary.moved(listOf(1, 2, 3), 2, 1))
    }

    @Test fun `the dock follows the swipe into the library`() {
        assertEquals(0f, libraryProgress(2, 0f, 3), 0f)
        assertEquals(1f, libraryProgress(3, 0f, 3), 0f)
        assertEquals(1f, libraryProgress(2, .8f, 3), 0f)
        val mid = libraryProgress(2, .4f, 3)
        assert(mid > .3f && mid < 1f)
    }

    @Test fun `cover hues wrap around the color wheel`() {
        assertEquals(20f, ModArtColors.hueDistance(350f, 10f), .001f)
        assertEquals(180f, ModArtColors.hueDistance(0f, 180f), .001f)
    }
}
