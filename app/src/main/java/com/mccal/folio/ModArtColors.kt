package com.mccal.folio

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * Tellerium: the colors of a song's cover, for the waveform in the pill. Up to three clearly different, bright hues are
 * taken from a tiny copy of the cover (once per cover, off the main thread), and they ease into each other when the
 * song changes, so the wave always wears the colors of what is playing.
 */
internal object ModArtColors {
    /** Up to three vivid colors from [art], most colorful first, each a clearly different hue; empty for a grey cover. */
    fun palette(art: Bitmap): List<Int> {
        val small = runCatching { Bitmap.createScaledBitmap(art, 12, 12, true) }.getOrNull() ?: return emptyList()
        val hsv = FloatArray(3)
        val scored = (0 until small.width * small.height).map { i ->
            val c = small.getPixel(i % small.width, i / small.width)
            android.graphics.Color.colorToHSV(c, hsv)
            Triple(c, hsv[0], hsv[1] * (.35f + hsv[2]))
        }.filter { it.third > .12f }.sortedByDescending { it.third }
        val picked = mutableListOf<Pair<Int, Float>>()
        for ((c, hue, _) in scored) {
            if (picked.none { hueDistance(it.second, hue) < 35f }) picked += c to hue
            if (picked.size == 3) break
        }
        return picked.map { vividTint(it.first) }
    }

    internal fun hueDistance(a: Float, b: Float): Float { val d = kotlin.math.abs(a - b) % 360f; return if (d > 180f) 360f - d else d }
}

/** Three colors for [art] (repeating when it has fewer), easing over half a second when the cover changes; [fallback] without art. */
@Composable
internal fun rememberArtColors(art: Bitmap?, fallback: Color): List<Color> {
    val palette by produceState(emptyList<Int>(), art) {
        value = if (art == null) emptyList() else withContext(Dispatchers.Default) { ModArtColors.palette(art) }
    }
    val base = palette.map { Color(it) }.ifEmpty { listOf(fallback) }
    val spec = tween<Color>(500)
    val a by animateColorAsState(base[0], spec, label = "art color 1")
    val b by animateColorAsState(base.getOrElse(1) { base[0] }, spec, label = "art color 2")
    val c by animateColorAsState(base.getOrElse(2) { base.getOrElse(1) { base[0] } }, spec, label = "art color 3")
    return listOf(a, b, c)
}
