package com.mccal.folio

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * my-folio mod: the liquid glass pieces added on top of upstream Folio, kept in this one file (plus ModLaunchMotion.kt) so
 * that merging an upstream release only ever touches a few one-line hooks in upstream files. Everything here draws with
 * cached brushes and graphics-layer values only: no per-frame allocation, no recomposition while animating, no blur.
 */

/**
 * The glass of a Clear icon tile: a soft vertical body, a light bloom from the top-left, and a rim that catches light on
 * the top-left edge and fades out along the sides, instead of a flat 1dp outline all the way round.
 */
internal fun Modifier.liquidGlassTile(shape: Shape, onLight: Boolean): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val w = size.width; val h = size.height
    val ink = if (onLight) Color.Black else Color.White
    val body = Brush.verticalGradient(
        if (onLight) listOf(Color.Black.copy(alpha = .07f), Color.Black.copy(alpha = .12f))
        else listOf(Color.White.copy(alpha = .25f), Color.White.copy(alpha = .13f)))
    val bloom = Brush.radialGradient(listOf(Color.White.copy(alpha = if (onLight) .22f else .14f), Color.Transparent),
        center = Offset(w * .28f, h * .2f), radius = max(w, h) * .62f)
    val stroke = max(1f, w / 64f)
    // Light from the top-left: bright on that corner, gone by the middle of the sides, a faint bounce at bottom-right.
    val rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = if (onLight) .75f else .55f),
        .38f to Color.White.copy(alpha = 0f),
        .7f to Color.White.copy(alpha = 0f),
        1f to ink.copy(alpha = if (onLight) .1f else .2f),
        start = Offset(0f, 0f), end = Offset(w, h))
    // A thin inner shade along the bottom so the tile reads as thick glass rather than a flat sticker.
    val foot = Brush.verticalGradient(0f to Color.Transparent, .78f to Color.Transparent, 1f to Color.Black.copy(alpha = if (onLight) .06f else .12f))
    // Filled paths rather than clipped rects: no stencil clip per icon per frame. The icon is clipped to its shape by its
    // caller already, so the rim's outer half never shows.
    val rimStroke = Stroke(stroke * 2f)
    onDrawWithContent {
        drawPath(path, body)
        drawPath(path, bloom)
        drawPath(path, foot)
        drawContent()
        drawPath(path, rim, style = rimStroke)
    }
}

/**
 * White symbols for apps that have no monochrome layer: drawn out of the app's own coloured icon, so every app gets a
 * real Clear glyph instead of a washed-out grey copy of its icon. Runs off the main thread, once per app (cached).
 */
internal object ModGlyphs {
    private val cache = android.util.LruCache<String, Bitmap>(128)
    private val failed = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    fun cached(key: String): Bitmap? = cache.get(key)

    fun of(key: String, icon: Bitmap, size: Int = 192): Bitmap? {
        cache.get(key)?.let { return it }
        if (key in failed) return null
        val made = runCatching { synthesize(icon, size) }.getOrNull()
        if (made == null) failed.add(key) else cache.put(key, made)
        return made
    }

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** The colour most of [px] (only entries flagged in [use]) has, as a per-channel median. */
    private fun median(px: IntArray, use: BooleanArray): Int? {
        val hr = IntArray(256); val hg = IntArray(256); val hb = IntArray(256); var n = 0
        for (i in px.indices) if (use[i]) { val c = px[i]; hr[(c shr 16) and 255]++; hg[(c shr 8) and 255]++; hb[c and 255]++; n++ }
        if (n == 0) return null
        fun mid(h: IntArray): Int { var acc = 0; for (v in 0..255) { acc += h[v]; if (acc * 2 >= n) return v }; return 255 }
        return (mid(hr) shl 16) or (mid(hg) shl 8) or mid(hb)
    }

    internal fun synthesize(source: Bitmap, size: Int): Bitmap? {
        val s = 96 // work small: plenty for a glyph, and fast
        val src = Bitmap.createScaledBitmap(if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source, s, s, true)
        val px = IntArray(s * s); src.getPixels(px, 0, s, 0, 0, s, s)
        val c = (s - 1) / 2f
        // Background: what the band just inside the icon's edge looks like.
        val ring = BooleanArray(px.size); var ringOpaque = 0; var ringAll = 0
        for (y in 0 until s) for (x in 0 until s) {
            val r = sqrt((x - c) * (x - c) + (y - c) * (y - c)) / s
            if (r >= .33f && r <= .44f) { ringAll++; val i = y * s + x; if ((px[i] ushr 24) > 240) { ring[i] = true; ringOpaque++ } }
        }
        val alpha = FloatArray(px.size)
        if (ringAll > 0 && ringOpaque > ringAll * .6f) {
            val bg = median(px, ring) ?: return null
            val br = (bg shr 16) and 255; val bgG = (bg shr 8) and 255; val bb = bg and 255
            for (i in px.indices) {
                val p = px[i]; val a = (p ushr 24) / 255f
                if (a < .05f) continue
                val x = i % s; val y = i / s
                if (sqrt((x - c) * (x - c) + (y - c) * (y - c)) / s > .45f) continue // the mask's soft edge, never glyph
                val dr = ((p shr 16) and 255) - br; val dg = ((p shr 8) and 255) - bgG; val db = (p and 255) - bb
                val d = sqrt((dr * dr + dg * dg + db * db).toFloat()) / 441f
                alpha[i] = smooth(.1f, .26f, d) * a
            }
        } else {
            // Logo on a transparent background: its own shape is the glyph, unless one colour fills most of it (a badge),
            // in which case what differs from that colour is.
            val opaque = BooleanArray(px.size) { (px[it] ushr 24) > 200 }
            val count = opaque.count { it }
            if (count < 16) return null
            val fill = median(px, opaque)!!
            val fr = (fill shr 16) and 255; val fg = (fill shr 8) and 255; val fb = fill and 255
            var close = 0
            for (i in px.indices) if (opaque[i]) {
                val p = px[i]; val dr = ((p shr 16) and 255) - fr; val dg = ((p shr 8) and 255) - fg; val db = (p and 255) - fb
                if (dr * dr + dg * dg + db * db < 40 * 40) close++
            }
            val badge = close > count * .55f && count > s * s * .3f
            for (i in px.indices) {
                val p = px[i]; val a = (p ushr 24) / 255f
                if (!badge) { alpha[i] = a; continue }
                val dr = ((p shr 16) and 255) - fr; val dg = ((p shr 8) and 255) - fg; val db = (p and 255) - fb
                alpha[i] = smooth(.1f, .26f, sqrt((dr * dr + dg * dg + db * db).toFloat()) / 441f) * a
            }
        }
        // Where the glyph is; a "glyph" that covers most of the tile is a failed guess, so keep the old look for that app.
        var minX = s; var minY = s; var maxX = -1; var maxY = -1; var cover = 0f
        for (i in alpha.indices) if (alpha[i] > .25f) { val x = i % s; val y = i / s; minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y); cover += alpha[i] }
        if (maxX < 0 || cover < 6f || cover > s * s * .5f) return null
        // Frame it like a monochrome layer: centred, its longer side about half the tile.
        val gw = maxX - minX + 1; val gh = maxY - minY + 1
        val glyph = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888)
        val out = IntArray(gw * gh)
        for (y in 0 until gh) for (x in 0 until gw) {
            val a = (alpha[(y + minY) * s + x + minX] * 255f).toInt().coerceIn(0, 255)
            out[y * gw + x] = (a shl 24) or 0xFFFFFF
        }
        glyph.setPixels(out, 0, gw, 0, 0, gw, gh)
        val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val scale = size * .5f / max(gw, gh)
        val dw = gw * scale; val dh = gh * scale
        android.graphics.Canvas(result).drawBitmap(glyph, null,
            android.graphics.RectF((size - dw) / 2f, (size - dh) / 2f, (size + dw) / 2f, (size + dh) / 2f),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG))
        if (src !== source) src.recycle()
        glyph.recycle()
        return result
    }
}

/**
 * Liquid press: the surface squishes under the finger on a soft spring and, on release, overshoots a hair and settles,
 * like glass that gives a little. Reads the interaction source directly (no recomposition while pressed); scale is applied
 * in the graphics layer. Reduce Motion keeps the old behaviour (no extra motion).
 */
internal fun Modifier.liquidPress(source: InteractionSource, depth: Float = .93f): Modifier = composed {
    val reduce = modStill()
    val scale = remember { Animatable(1f) }
    LaunchedEffect(source, reduce) {
        if (reduce) return@LaunchedEffect
        source.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> launch { scale.animateTo(depth, FolioMotion.spring(.62f to 900f)) }
                is PressInteraction.Release, is PressInteraction.Cancel ->
                    launch { scale.animateTo(1f, FolioMotion.spring(.48f to 520f)) }
            }
        }
    }
    graphicsLayer { val v = scale.value; scaleX = v; scaleY = v }
}

/**
 * Liquid touch for surfaces that handle their own gestures (widgets, native views): watches the pointer without consuming
 * it, so a touch still reaches the widget, and gives the same soft squish while a finger is down. A finger that starts
 * moving (a swipe) lets the surface spring back and lean a little the way the finger goes, then settle on release.
 */
internal fun Modifier.liquidTouch(depth: Float = .97f, lean: Float = 6f, enabled: Boolean = true): Modifier = composed {
    val reduce = modStill()
    if (reduce) return@composed this
    // Tellerium: switched off by a flag rather than by leaving the chain, so a widget picked up mid-press eases back to
    // rest instead of snapping (and its hosted view isn't re-laid out by a changed modifier chain).
    val on = androidx.compose.runtime.rememberUpdatedState(enabled)
    val scale = remember { Animatable(1f) }
    // Lean is plain state while the finger moves (no coroutine per move event) and springs home on release.
    val shiftX = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val shiftY = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val press = FolioMotion.spring<Float>(.62f to 700f)
    val release = FolioMotion.spring<Float>(.5f to 420f)
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    this.pointerInput(Unit) {
        kotlinx.coroutines.coroutineScope {
            var settle: kotlinx.coroutines.Job? = null
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent(PointerEventPass.Initial)
                    val first = down.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                    if (!on.value) continue
                    val start = first.position
                    settle?.cancel()
                    settle = launch { scale.animateTo(depth, press) }
                    val limit = lean * density
                    val slop = viewConfiguration.touchSlop
                    var scrolling = false
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = ev.changes.firstOrNull { it.id == first.id } ?: break
                        if (!ch.pressed) break
                        // Picked up (a drag or edit started under the finger): let go and stop following it.
                        if (!on.value) break
                        val dx = ch.position.x - start.x; val dy = ch.position.y - start.y
                        // A finger that travels is a scroll or a swipe, not a press: let go of the squish at once so lists
                        // and pages move cleanly instead of carrying a pressed item along.
                        if (!scrolling && dx * dx + dy * dy > slop * slop) {
                            scrolling = true
                            settle?.cancel(); settle = launch { scale.animateTo(1f, release) }
                        }
                        if (limit <= 0f) continue
                        // Lean toward the finger, softly limited, so a swipe has some give without the widget sliding away.
                        shiftX.floatValue = limit * (dx / (kotlin.math.abs(dx) + limit * 6f))
                        shiftY.floatValue = limit * (dy / (kotlin.math.abs(dy) + limit * 6f))
                    }
                    settle?.cancel()
                    settle = launch {
                        launch { scale.animateTo(1f, release) }
                        val fx = shiftX.floatValue; val fy = shiftY.floatValue
                        androidx.compose.animation.core.animate(1f, 0f, animationSpec = release) { v, _ ->
                            shiftX.floatValue = fx * v; shiftY.floatValue = fy * v
                        }
                    }
                }
            }
        }
    }.graphicsLayer {
        val v = scale.value; scaleX = v; scaleY = v
        translationX = shiftX.floatValue; translationY = shiftY.floatValue
        transformOrigin = TransformOrigin.Center
    }
}

/**
 * Glossy liquid glass for Control Center tiles and modules: a top sheen, a bright rim on the upper edge that fades down
 * the sides, and a faint inner bottom glow, over whatever fill the tile already has. Off tiles get the full gloss; an
 * on (accent-filled) tile gets a lighter one so its colour stays true.
 */
internal fun Modifier.glossyGlass(shape: Shape, strength: Float = 1f): Modifier = drawWithCache {
    val outline: Outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val w = size.width; val h = size.height
    val sheen = Brush.verticalGradient(0f to Color.White.copy(alpha = .16f * strength), .45f to Color.White.copy(alpha = .03f * strength),
        1f to Color.Transparent)
    val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = .1f * strength), Color.Transparent),
        center = Offset(w * .5f, h * 1.05f), radius = max(w, h) * .7f)
    val rim = Brush.verticalGradient(0f to Color.White.copy(alpha = .6f * strength), .35f to Color.White.copy(alpha = .12f * strength),
        .75f to Color.White.copy(alpha = .04f * strength), 1f to Color.White.copy(alpha = .22f * strength))
    val rimStroke = Stroke(max(1f, 1.1.dp.toPx()) * 2f)
    onDrawWithContent {
        drawContent()
        drawPath(path, sheen)
        drawPath(path, glow)
        drawPath(path, rim, style = rimStroke)
    }
}

/**
 * Home pages give a little while they move: a page that is part-way through a swipe sits back a few percent and comes
 * forward as it settles, so a swipe has depth instead of sliding a flat sheet. Read inside the graphics layer, so a swipe
 * only redraws one layer per page and never recomposes. Nothing changes at rest or under Reduce Motion.
 */
internal fun Modifier.swipeGive(pager: androidx.compose.foundation.pager.PagerState, page: Int, reduce: Boolean): Modifier =
    if (reduce) this else graphicsLayer {
        val away = kotlin.math.abs((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
        // Deepest half-way, back to full size at either end: 4 * away * (1 - away) peaks at 1 when away is .5.
        val s = 1f - .02f * 4f * away * (1f - away)
        scaleX = s; scaleY = s
    }

/** How much gloss a Control Center look gets: Liquid the most, Clear a softer coat, Frosted and Solid none (unchanged). */
internal fun ccGlossStrength(look: CcLook, on: Boolean = false): Float = when (look) {
    CcLook.LIQUID -> if (on) .55f else 1f
    CcLook.CLEAR -> if (on) .35f else .6f
    else -> 0f
}

internal fun Modifier.ccGloss(look: CcLook, shape: Shape, on: Boolean = false): Modifier {
    val strength = ccGlossStrength(look, on)
    return if (strength <= 0f) this else glossyGlass(shape, strength)
}

/** A control that is on: its accent, except Liquid, which lights the tile up white like iOS and puts the colour in the symbol. */
internal fun ccOnFill(look: CcLook, accent: Color): Color = if (look == CcLook.LIQUID) Color.White.copy(alpha = .94f) else accent

internal fun ccOnInk(look: CcLook, accent: Color, otherwise: Color): Color = when {
    look != CcLook.LIQUID -> otherwise
    // A white or very light accent would vanish on the white tile: use near-black then.
    accent.red + accent.green + accent.blue > 2.4f -> Color.Black.copy(alpha = .86f)
    else -> accent
}

/**
 * Tellerium: an app name under an icon that never ends in "..." against the edge. It is a touch smaller (11sp), centred
 * when it fits, and when it doesn't it starts at the left and fades out over its last few dp instead. The offscreen
 * layer the fade needs exists only for a name that is actually too long.
 */
@Composable
internal fun FadingLabel(text: String, color: Color, modifier: Modifier = Modifier) {
    val overflowState = androidx.compose.runtime.remember(text) { androidx.compose.runtime.mutableStateOf(false) }
    val overflows = overflowState.value
    androidx.compose.material3.Text(text, color = color, fontSize = 11.sp, letterSpacing = (-.1).sp, maxLines = 1, softWrap = false,
        overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
        textAlign = if (overflows) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.Center,
        onTextLayout = { overflowState.value = it.hasVisualOverflow },
        modifier = modifier.fillMaxWidth().then(if (!overflows) Modifier else Modifier
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithCache {
                val fade = 12.dp.toPx().coerceAtMost(size.width / 3f)
                val brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = size.width - fade, endX = size.width)
                onDrawWithContent { drawContent(); drawRect(brush, blendMode = androidx.compose.ui.graphics.BlendMode.DstOut) }
            }))
}

private val Int.sp get() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)
private val Double.sp get() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)
