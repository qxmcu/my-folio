package com.mccal.folio

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * my-folio mod: iOS-style app open and close, drawn by Folio itself.
 *
 * Android only lets the phone's own launcher animate an app's window out of an icon (it needs a system permission), and
 * the public ActivityOptions animations are ignored by many phones for any other Home. So Folio draws the transition:
 * a rounded window grows out of the exact rect of the tapped icon to the full screen, with the app's icon growing in
 * its middle the way the app's own splash screen shows it, while Home sinks back (0.95x) and dims. The app is started
 * as the window grows and fades in over it. Coming back, the window shrinks back into the icon and Home comes forward.
 *
 * Everything is drawn in one draw pass on Home's root and one graphics layer (scale), only while it moves.
 */
internal object ModLaunch {
    enum class Phase { IDLE, OPENING, CLOSING }

    var phase by mutableStateOf(Phase.IDLE)
        private set
    /** Bumped for each new launch, so the animation restarts even from mid-way. */
    var launches by mutableIntStateOf(0)
        private set
    var origin: Rect = Rect.Zero
        private set
    var icon: ImageBitmap? = null
        private set
    var fill: Color = Color(0xFF202024.toInt())
        private set
    /** The window over Home; dropped once the app has covered the screen, so Home's last frame is Home itself. */
    var cardShown by mutableStateOf(false)
        private set
    /** Whether the overlay can run (Home is composed and Reduce Motion is off); set from composition. */
    @Volatile var enabled = false

    private var pending: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private val fallback = Runnable { startPending() }
    private val stuck = Runnable { if (phase == Phase.OPENING && FolioForeground.visible.value) close() }
    private var opened = false

    /** Plays the opening and runs [start] (which starts the app) as the window grows. False: run [start] yourself. */
    fun begin(appIcon: Bitmap, bounds: android.graphics.Rect?, windowWidth: Int, windowHeight: Int, start: () -> Unit): Boolean {
        if (!enabled || windowWidth <= 0 || windowHeight <= 0) return false
        val side = minOf(windowWidth, windowHeight) * .16f
        origin = if (bounds == null || bounds.isEmpty) Rect(Offset(windowWidth / 2f, windowHeight / 2f), side / 2f)
        else Rect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
        icon = appIcon.asImageBitmap()
        fill = averageColor(appIcon)
        pending = start
        opened = false
        cardShown = true
        phase = Phase.OPENING
        launches++
        // If Home is not drawing (it should be), the app still starts.
        main.removeCallbacks(fallback); main.postDelayed(fallback, 220)
        main.removeCallbacks(stuck); main.postDelayed(stuck, 1500)
        return true
    }

    /** Called by the animation once the window has grown enough to take the app. */
    fun startPending() {
        main.removeCallbacks(fallback)
        val start = pending ?: return
        pending = null
        opened = true
        start()
    }

    /** The app did not open (an error): fold back at once. */
    fun cancel() { pending = null; close() }

    /** The app now covers the screen: drop the window, keep Home sunk back until it returns. */
    fun onHidden() { if (opened) cardShown = false }

    /** Home is in front again: shrink back into the icon if an app was opened from it. */
    fun onShown() {
        main.removeCallbacks(stuck)
        if (phase == Phase.OPENING && opened) close()
    }

    private fun close() { phase = Phase.CLOSING }

    internal fun settled() { if (phase == Phase.CLOSING) { phase = Phase.IDLE; cardShown = false } }

    private fun averageColor(b: Bitmap): Color = runCatching {
        val small = Bitmap.createScaledBitmap(if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b, 12, 12, true)
        var r = 0L; var g = 0L; var bl = 0L; var n = 0L
        for (y in 0 until 12) for (x in 0 until 12) {
            val c = small.getPixel(x, y)
            if ((c ushr 24) < 200) continue
            r += (c shr 16) and 255; g += (c shr 8) and 255; bl += c and 255; n++
        }
        if (n == 0L) Color(0xFF202024.toInt()) else Color((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
    }.getOrDefault(Color(0xFF202024.toInt()))
}

/**
 * Home's side of it: sinks back and dims while an app window is open over it, and draws that window. Put it on Home's
 * root; the window is drawn outside the scaled layer, so it is never scaled with Home.
 */
@Composable
internal fun Modifier.modLaunchMotion(): Modifier {
    val reduce = LocalReduceMotion.current
    SideEffect { ModLaunch.enabled = !reduce }
    if (reduce) return this
    // 0: icon at rest in its place. 1: the window fills the screen.
    val p = androidx.compose.runtime.remember { Animatable(0f) }
    val phase = ModLaunch.phase
    val launches = ModLaunch.launches
    LaunchedEffect(phase, launches) {
        when (phase) {
            ModLaunch.Phase.OPENING -> {
                p.snapTo(0f)
                kotlinx.coroutines.coroutineScope {
                    // Start the app a third of the way in, so it is drawing by the time the window is full.
                    launch { snapshotFlow { p.value }.first { it >= .35f }; ModLaunch.startPending() }
                    p.animateTo(1f, FolioMotion.spring(.9f to 420f))
                }
            }
            ModLaunch.Phase.CLOSING -> {
                if (p.value < .5f) p.snapTo(1f)
                p.animateTo(0f, FolioMotion.spring(.86f to 380f))
                ModLaunch.settled()
            }
            ModLaunch.Phase.IDLE -> if (p.value != 0f) p.snapTo(0f)
        }
    }
    val corner = 40.dp
    return drawWithContent {
        drawContent()
        val v = p.value
        if (v <= 0.001f || ModLaunch.phase == ModLaunch.Phase.IDLE) return@drawWithContent
        // Home dims under the window.
        drawRect(Color.Black, alpha = .3f * v.coerceIn(0f, 1f))
        if (!ModLaunch.cardShown) return@drawWithContent
        val o = ModLaunch.origin
        val left = o.left * (1f - v); val top = o.top * (1f - v)
        val right = o.right + (size.width - o.right) * v; val bottom = o.bottom + (size.height - o.bottom) * v
        val w = right - left; val h = bottom - top
        val r = o.width * .24f + (corner.toPx() - o.width * .24f) * v
        drawRoundRect(ModLaunch.fill, Offset(left, top), Size(w, h), CornerRadius(r, r))
        // The icon in the middle grows from its own size towards the size the app's splash screen shows it at.
        ModLaunch.icon?.let { img ->
            val target = minOf(160.dp.toPx(), size.minDimension * .42f)
            val s = o.width + (maxOf(target, o.width * 1.12f) - o.width) * v
            val cx = left + w / 2f; val cy = top + h / 2f
            drawImage(img, IntOffset.Zero, IntSize(img.width, img.height),
                IntOffset((cx - s / 2f).toInt(), (cy - s / 2f).toInt()), IntSize(s.toInt(), s.toInt()),
                filterQuality = FilterQuality.Medium)
        }
    }.graphicsLayer {
        val v = p.value
        if (v != 0f) {
            val s = 1f - .05f * v.coerceIn(0f, 1f)
            scaleX = s; scaleY = s
            transformOrigin = TransformOrigin.Center
        }
    }
}
