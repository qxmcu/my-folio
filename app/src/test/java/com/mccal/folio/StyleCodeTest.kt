package com.mccal.folio

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tellerium style codes: what goes in a code, what never does, and how a code lands on another phone. */
class StyleCodeTest {
    private fun state() = JSONObject()
        .put("schema", 9).put("iconStyle", "GLASS").put("labelSize", 1.2).put("ccLook", "LIQUID")
        .put("compact", JSONObject().put("iconSize", 60).put("rowGap", 12))
        .put("homeSlots", JSONArray(listOf("a/a.Main", null, "folder-1", "b/b.Main")))
        .put("dock", JSONArray(listOf("c/c.Main", "gone/gone.Main")))
        .put("pinned", JSONArray(listOf("a/a.Main", "b/b.Main", "gone/gone.Main")))
        .put("folders", JSONArray().put(JSONObject().put("id", "folder-1").put("title", "Work").put("apps", JSONArray(listOf("b/b.Main", "gone/gone.Main"))))
            .put(JSONObject().put("id", "folder-2").put("title", "Old").put("apps", JSONArray(listOf("gone/gone.Main")))))
        .put("widgets", JSONArray().put(JSONObject().put("slot", 0).put("id", 41)))
        .put("hiddenApps", JSONArray(listOf("secret/secret.Main")))
        .put("focusModes", JSONArray())
        .put("layoutHistory", JSONArray())

    @Test fun `a code round-trips the look and leaves private things out`() {
        val code = ModStyleCode.encode(state(), includeLayout = false, name = "Mine")
        assertTrue(code.startsWith(ModStyleCode.PREFIX))
        val read = ModStyleCode.decode(code) as ModStyleCode.Read.Ok
        assertEquals("Mine", read.payload.name)
        assertEquals("GLASS", read.payload.style.getString("iconStyle"))
        assertEquals(60, read.payload.style.getJSONObject("compact").getInt("iconSize"))
        for (key in listOf("schema", "widgets", "hiddenApps", "focusModes", "layoutHistory", "homeSlots", "dock", "folders"))
            assertFalse("$key must not be in the style", read.payload.style.has(key))
        assertNull("no layout unless asked", read.payload.layout)
    }

    @Test fun `the app layout is only in a code when asked for`() {
        val read = ModStyleCode.decode(ModStyleCode.encode(state(), includeLayout = true)) as ModStyleCode.Read.Ok
        val layout = read.payload.layout!!
        assertTrue(layout.has("homeSlots") && layout.has("dock") && layout.has("folders"))
        assertFalse(layout.has("widgets"))
    }

    @Test fun `codes that are not codes are told apart from damaged ones`() {
        assertEquals(ModStyleCode.Read.NotACode, ModStyleCode.decode("hello"))
        assertEquals(ModStyleCode.Read.Damaged, ModStyleCode.decode(ModStyleCode.PREFIX + "not-base64-gzip"))
        assertEquals(ModStyleCode.Read.TooLarge, ModStyleCode.decode(ModStyleCode.PREFIX + "A".repeat(ModStyleCode.MAX_CODE_CHARS)))
        // Whitespace from chat apps wrapping the line is ignored.
        val code = ModStyleCode.encode(state(), includeLayout = false)
        assertTrue(ModStyleCode.decode(code.chunked(40).joinToString("\n ")) is ModStyleCode.Read.Ok)
    }

    @Test fun `a code's style part cannot smuggle in private or layout keys`() {
        val body = JSONObject().put("v", 1).put("style", JSONObject().put("iconStyle", "X").put("hiddenApps", JSONArray()).put("dock", JSONArray()))
        val bytes = java.io.ByteArrayOutputStream().use { out -> java.util.zip.GZIPOutputStream(out).use { it.write(body.toString().toByteArray()) }; out.toByteArray() }
        val read = ModStyleCode.decode(ModStyleCode.PREFIX + java.util.Base64.getUrlEncoder().encodeToString(bytes)) as ModStyleCode.Read.Ok
        assertEquals(setOf("iconStyle"), read.payload.style.keys().asSequence().toSet())
    }

    @Test fun `style alone keeps this phone's apps, widgets and hidden apps`() {
        val mine = JSONObject().put("iconStyle", "PLAIN").put("homeSlots", JSONArray(listOf("z/z.Main"))).put("widgets", JSONArray().put(1))
            .put("hiddenApps", JSONArray(listOf("mine/mine.Main")))
        val payload = (ModStyleCode.decode(ModStyleCode.encode(state(), includeLayout = true)) as ModStyleCode.Read.Ok).payload
        val merged = ModStyleCode.merge(mine, payload, applyLayout = false, installed = setOf("a/a.Main"), covered = emptySet())
        assertEquals("GLASS", merged.getString("iconStyle"))
        assertEquals("z/z.Main", merged.getJSONArray("homeSlots").getString(0))
        assertEquals(1, merged.getJSONArray("widgets").length())
        assertEquals("mine/mine.Main", merged.getJSONArray("hiddenApps").getString(0))
    }

    @Test fun `with the layout, missing apps and empty folders drop out and widgets are stepped around`() {
        val payload = (ModStyleCode.decode(ModStyleCode.encode(state(), includeLayout = true)) as ModStyleCode.Read.Ok).payload
        val installed = setOf("a/a.Main", "b/b.Main", "c/c.Main")
        // This phone has a widget over cells 0 and 1.
        val merged = ModStyleCode.merge(JSONObject(), payload, applyLayout = true, installed = installed, covered = setOf(0, 1))
        val slots = merged.getJSONArray("homeSlots")
        assertTrue(slots.isNull(0) && slots.isNull(1))
        assertEquals("folder-1", slots.getString(2))
        assertEquals("b/b.Main", slots.getString(3))
        assertEquals("the app from a covered cell moves to the next free one", "a/a.Main", slots.getString(4))
        val dock = merged.getJSONArray("dock")
        assertEquals("c/c.Main", dock.getString(0)); assertTrue(dock.isNull(1))
        assertEquals(listOf("a/a.Main", "b/b.Main"), (0 until merged.getJSONArray("pinned").length()).map { merged.getJSONArray("pinned").getString(it) })
        val folders = merged.getJSONArray("folders")
        assertEquals("a folder with no app left is dropped", 1, folders.length())
        assertEquals(1, folders.getJSONObject(0).getJSONArray("apps").length())
    }

    @Test fun `apps on covered cells move to free cells in order`() {
        assertEquals(listOf(null, null, "x", "y"), ModStyleCode.placeAround(listOf("x", "y", null, null), setOf(0, 1)))
        assertEquals(listOf("a", null, "b"), ModStyleCode.placeAround(listOf("a", "b"), setOf(1)))
    }
}
