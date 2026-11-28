package com.mccal.folio

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

/*
 * my-folio mod: app open and close motion that Folio itself can draw. Android keeps the real icon-to-window animation for
 * the phone's own launcher (it needs a system-only permission), so a third-party Home can only ask for a window animation
 * and hope the phone honours it; One UI often does not. What Folio can always do is move Home: when an app opens, Home
 * zooms toward the tapped icon and thins out behind the app's window, and when you come back, Home settles from that
 * icon into place on a soft spring, the way iOS Home answers an app closing.
 *
 * One graphics layer on Home, animated only during those few hundred milliseconds; at rest it is the identity transform.
 */
internal object ModLaunch {
    /** True from a tap that opens an app until Home is back in front. */
    var opening by mutableStateOf(false)
        private set
    /** Bumped each time Home comes back after being hidden. */
    var returns by mutableIntStateOf(0)
        private set
    /** Where the tapped icon is, as fractions of the window, so Home zooms toward it and comes back out of it. */
    var pivot by mutableStateOf(TransformOrigin.Center)
        private set
    private var hidden = false

    fun onLaunch(bounds: android.graphics.Rect?, windowWidth: Int, windowHeight: Int) {
        pivot = if (bounds == null || bounds.isEmpty || windowWidth <= 0 || windowHeight <= 0) TransformOrigin.Center
        else TransformOrigin((bounds.exactCenterX() / windowWidth).coerceIn(0f, 1f), (bounds.exactCenterY() / windowHeight).coerceIn(0f, 1f))
        opening = true
    }

    fun onHidden() { hidden = true }

    fun onShown() {
        if (hidden || opening) returns++
        hidden = false
        opening = false
    }

    /** Home came back to the front without being hidden (the app opened in a window, or did not open): just settle back. */
    fun cancel() { opening = false }
}

@Composable
internal fun Modifier.modLaunchMotion(): Modifier {
    if (LocalReduceMotion.current) return this
    // 0 is Home at rest, 1 is Home zoomed into the icon behind an opening app.
    val zoom = remember { Animatable(0f) }
    val opening = ModLaunch.opening
    LaunchedEffect(opening) {
        if (!opening) return@LaunchedEffect
        zoom.animateTo(1f, FolioMotion.spring(FolioMotion.Sheet))
        // Still in front well after the tap: the app did not take the screen (an error, a pop-up window). Come back.
        delay(900)
        if (FolioForeground.visible.value) ModLaunch.cancel()
    }
    LaunchedEffect(ModLaunch.returns, opening) {
        if (opening) return@LaunchedEffect
        // Coming back from an app that was not opened from here still gets a lighter settle.
        if (ModLaunch.returns > 0 && zoom.value < .45f) zoom.snapTo(.45f)
        zoom.animateTo(0f, FolioMotion.spring(FolioMotion.Appear))
    }
    return graphicsLayer {
        val p = zoom.value
        if (p != 0f) {
            val s = 1f + .1f * p
            scaleX = s; scaleY = s
            alpha = 1f - .8f * p
            transformOrigin = ModLaunch.pivot
            // Fade each draw rather than an offscreen copy of all of Home: cheaper, and the overlap is never visible this fast.
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
    }
}
