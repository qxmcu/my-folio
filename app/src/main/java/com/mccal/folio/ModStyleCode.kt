package com.mccal.folio

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/*
 * Tellerium: style codes. One line of text that carries how your Tellerium looks (grid, sizes, spacing, icons, glass,
 * Control Center, clock, motion: every look and feel setting), and, if you choose, where your apps are (Home, dock,
 * folders, page order). Someone else pastes it into Settings › Backup › Style Code and their Tellerium takes the same look.
 *
 * Never in a code: widgets (they are bound to this phone), hidden apps, focus modes, layout history, the Market's
 * packages, or anything measured on this phone. An app the other phone doesn't have is left out of their layout, and an
 * app never lands under one of their widgets.
 */
internal object ModStyleCode {
    const val PREFIX = "TLR1:"
    /** The longest code accepted, so a pasted wall of text can't take the app down. */
    const val MAX_CODE_CHARS = 400_000

    /** Where apps are: shared only when "Include app layout" is on, and applied only when the person accepts it. */
    val LAYOUT_KEYS = setOf("pinned", "homeSlots", "leadingSlots", "dock", "folders", "folderColors", "folderSizes",
        "appNames", "appIconStyles", "iconActions", "iconStacks", "minPages", "hiddenPages")

    /** Never shared: bound to this phone or personal. */
    val PRIVATE_KEYS = setOf("schema", "widgets", "restores", "hiddenApps", "todayWidgets", "widgetStacks", "layoutHistory",
        "badgesSeen", "focusModes", "activeFocus", "searchCustomUrl", "messagesApp", "installedTweaks", "packagedEffects",
        "packagedEffectId", "homeFitCompact", "homeFitExpanded", "homeFitUpright", "systemWallpaper", "fullWidthRestore",
        "initialized")

    private val PRIVATE_WORDS = listOf("token", "secret", "password", "account", "contact", "email", "location", "code")

    internal fun isPrivate(key: String) = key in PRIVATE_KEYS || PRIVATE_WORDS.any { key.contains(it, ignoreCase = true) }

    /** What a code holds once read. */
    data class Payload(val name: String?, val style: JSONObject, val layout: JSONObject?)

    sealed class Read {
        data class Ok(val payload: Payload) : Read()
        data object NotACode : Read()
        data object Damaged : Read()
        data object TooLarge : Read()
    }

    /** The code for [state] (the saved Home state, as JSON), with the app layout only when [includeLayout]. */
    fun encode(state: JSONObject, includeLayout: Boolean, name: String? = null): String {
        val style = JSONObject(); val layout = JSONObject()
        state.keys().forEach { key ->
            if (isPrivate(key)) return@forEach
            if (key in LAYOUT_KEYS) { if (includeLayout) layout.put(key, state.get(key)) } else style.put(key, state.get(key))
        }
        val body = JSONObject().put("v", 1).put("style", style)
        name?.takeIf { it.isNotBlank() }?.let { body.put("name", it.take(60)) }
        if (includeLayout && layout.length() > 0) body.put("layout", layout)
        val bytes = ByteArrayOutputStream().use { out -> GZIPOutputStream(out).use { it.write(body.toString().toByteArray()) }; out.toByteArray() }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun decode(raw: String): Read {
        val text = raw.trim().filterNot { it.isWhitespace() }
        if (text.length > MAX_CODE_CHARS) return Read.TooLarge
        if (!text.startsWith(PREFIX)) return Read.NotACode
        return runCatching {
            val bytes = Base64.getUrlDecoder().decode(text.removePrefix(PREFIX))
            val json = GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
                val out = ByteArrayOutputStream(); val buffer = ByteArray(8 * 1024); var total = 0
                while (true) {
                    val n = input.read(buffer); if (n < 0) break
                    total += n; if (total > MAX_CODE_CHARS * 8) error("too large")
                    out.write(buffer, 0, n)
                }
                String(out.toByteArray())
            }
            val body = JSONObject(json)
            if (body.optInt("v") != 1) error("version")
            val style = body.getJSONObject("style")
            // A code is data from someone else: nothing private or layout-shaped is taken from its style part.
            val cleanStyle = JSONObject().also { c -> style.keys().forEach { k -> if (!isPrivate(k) && k !in LAYOUT_KEYS) c.put(k, style.get(k)) } }
            val layout = body.optJSONObject("layout")?.let { l -> JSONObject().also { c -> l.keys().forEach { k -> if (k in LAYOUT_KEYS) c.put(k, l.get(k)) } } }
            Read.Ok(Payload(body.optString("name").takeIf { it.isNotBlank() }, cleanStyle, layout?.takeIf { it.length() > 0 })) as Read
        }.getOrElse { if (it.message == "too large") Read.TooLarge else Read.Damaged }
    }

    /**
     * This phone's [current] saved state with [payload] laid over it. The style replaces this phone's look; the layout,
     * when [applyLayout], replaces where apps are, keeping only apps in [installed] (and folders that still hold one),
     * and moving any app that would land on a cell in [covered] (this phone's widgets) to the next free cell.
     */
    fun merge(current: JSONObject, payload: Payload, applyLayout: Boolean, installed: Set<String>, covered: Set<Int>): JSONObject {
        val merged = JSONObject(current.toString())
        payload.style.keys().forEach { merged.put(it, payload.style.get(it)) }
        val layout = payload.layout
        if (!applyLayout || layout == null) return merged
        // Folders first: the ids of the ones that survive are allowed in the slots below.
        val folderIds = mutableSetOf<String>()
        layout.optJSONArray("folders")?.let { folders ->
            val kept = JSONArray()
            for (i in 0 until folders.length()) {
                val f = folders.optJSONObject(i) ?: continue
                val apps = f.optJSONArray("apps") ?: continue
                val keptApps = JSONArray()
                for (a in 0 until apps.length()) apps.optString(a).takeIf { it in installed }?.let(keptApps::put)
                if (keptApps.length() == 0) continue
                kept.put(JSONObject(f.toString()).put("apps", keptApps))
                folderIds += f.optString("id")
            }
            merged.put("folders", kept)
        }
        fun allowed(id: String?) = id != null && id != "null" && (id in installed || id in folderIds)
        fun ids(key: String): List<String?>? = layout.optJSONArray(key)?.let { a -> (0 until a.length()).map { i -> if (a.isNull(i)) null else a.optString(i).takeIf(::allowed) } }
        ids("dock")?.let { merged.put("dock", JSONArray(it.map { v -> v ?: JSONObject.NULL })) }
        ids("leadingSlots")?.let { merged.put("leadingSlots", JSONArray(it.map { v -> v ?: JSONObject.NULL })) }
        ids("homeSlots")?.let { merged.put("homeSlots", JSONArray(placeAround(it, covered).map { v -> v ?: JSONObject.NULL })) }
        ids("pinned")?.let { merged.put("pinned", JSONArray(it.filterNotNull())) }
        for (key in listOf("folderColors", "folderSizes", "appNames", "appIconStyles", "iconActions", "iconStacks", "minPages", "hiddenPages"))
            if (layout.has(key)) merged.put(key, layout.get(key))
        return merged
    }

    /** [slots] with every app on a [covered] cell moved to the first free, uncovered cell after it. */
    internal fun placeAround(slots: List<String?>, covered: Set<Int>): List<String?> {
        val out = slots.map { null as String? }.toMutableList()
        val waiting = mutableListOf<String>()
        slots.forEachIndexed { i, id -> if (id != null) { if (i in covered) waiting += id else out[i] = id } }
        var cursor = 0
        for (id in waiting) {
            while (true) {
                while (out.size <= cursor) out += null
                if (out[cursor] == null && cursor !in covered) { out[cursor] = id; break }
                cursor++
            }
        }
        return out
    }
}
