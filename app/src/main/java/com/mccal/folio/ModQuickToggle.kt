package com.mccal.folio

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo

/*
 * my-folio mod: Wi-Fi, mobile data and airplane mode toggled in place from Control Center.
 *
 * Android gives a third-party app no API to switch these (only system apps and root can). What a non-root app can do,
 * through the accessibility service Folio already has, is press the phone's own Quick Settings tile: open the system
 * Quick Settings, find the tile by its name, tap it, close the shade again. It takes a moment and the shade shows briefly,
 * but nothing opens Settings. If the service is off or the tile is not on the first page, the caller falls back.
 */
internal object ModQuickToggle {
    enum class Tile(val names: List<String>) {
        WIFI(listOf("wi-fi", "wi‑fi", "wifi", "wlan", "internet")),
        MOBILE_DATA(listOf("mobile data", "cellular data", "cellular", "mobile network", "data")),
        AIRPLANE(listOf("airplane mode", "aeroplane mode", "flight mode", "airplane", "aeroplane")),
    }

    private val main = Handler(Looper.getMainLooper())

    /** Starts the toggle; false when there is no service to do it, so the caller opens its fallback at once. */
    fun toggle(tile: Tile, onFailed: () -> Unit): Boolean {
        val service = SystemShadeAccessibilityService.instanceOrNull() ?: return false
        // Off unless Toggle in Control Center is on (Settings › General).
        if (!ModShell.inPlace(service)) return false
        if (!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)) return false
        attempt(service, tile, tries = 0, onFailed)
        return true
    }

    private fun attempt(service: AccessibilityService, tile: Tile, tries: Int, onFailed: () -> Unit) {
        main.postDelayed({
            val node = find(service, tile)
            if (node != null) {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                main.postDelayed({ close(service) }, 260)
            } else if (tries < 4) attempt(service, tile, tries + 1, onFailed)
            else { close(service); onFailed() }
        }, if (tries == 0) 320L else 140L)
    }

    private fun close(service: AccessibilityService) {
        if (!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE))
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    private fun find(service: AccessibilityService, tile: Tile): AccessibilityNodeInfo? {
        val roots = runCatching { service.windows.mapNotNull { it.root } }.getOrDefault(emptyList()) +
            listOfNotNull(runCatching { service.rootInActiveWindow }.getOrNull())
        for (root in roots) {
            if (root.packageName?.toString()?.contains("systemui", ignoreCase = true) != true) continue
            // Most specific name first: "internet" or "data" only when nothing better is there.
            for (name in tile.names) {
                val hit = walk(root) { n -> labelOf(n).let { it == name || it.startsWith("$name,") || it.startsWith("$name ") } }
                if (hit != null) return clickable(hit)
            }
        }
        return null
    }

    private fun labelOf(n: AccessibilityNodeInfo) =
        (n.contentDescription ?: n.text)?.toString()?.trim()?.lowercase().orEmpty()

    private fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var cur: AccessibilityNodeInfo? = n
        var depth = 0
        while (cur != null && depth < 5) { if (cur.isClickable) return cur; cur = cur.parent; depth++ }
        return n
    }

    private fun walk(n: AccessibilityNodeInfo, depth: Int = 0, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (depth > 30) return null
        if (match(n)) return n
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            walk(c, depth + 1, match)?.let { return it }
        }
        return null
    }
}
