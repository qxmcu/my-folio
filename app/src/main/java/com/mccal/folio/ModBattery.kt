package com.mccal.folio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/*
 * Tellerium: battery.
 *
 * An infinite Compose transition asks for a new frame on every vsync, so a little looping decoration (music bars, a wave, a
 * "searching" sweep) keeps the whole window, and on LTPO screens the panel itself, at 90 or 120 Hz for as long as it is
 * on screen, over other apps too when it is drawn in an overlay. These loops only need to look alive, so they advance a
 * handful of times a second instead: the window draws ~12 frames a second, the display can drop to its low refresh rate,
 * and the CPU and GPU sleep between frames.
 */
internal object ModBattery {
    /** Frames a second for decorative loops. Enough to read as motion, a tenth of a 120 Hz screen's work. */
    const val DECOR_FPS = 12
}

/**
 * A 0..1 phase that loops every [periodMs], stepped [fps] times a second. It waits for a real frame before each step,
 * so it stops by itself while the window isn't drawing (screen off, app in the background) and only runs while the
 * lifecycle is at least STARTED. With [reverse], it goes 0..1..0 like RepeatMode.Reverse (one way per [periodMs]).
 */
@Composable
internal fun rememberLowRateLoop(periodMs: Int, fps: Int = ModBattery.DECOR_FPS, reverse: Boolean = false): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(periodMs, fps, reverse, lifecycle) {
        val step = (1000L / fps.coerceIn(1, 60)).coerceAtLeast(16L)
        val period = periodMs.coerceAtLeast(1).toLong()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = withFrameMillis { it }
                if (reverse) {
                    val t = (now % (period * 2)).toFloat() / period
                    phase.floatValue = if (t <= 1f) t else 2f - t
                } else phase.floatValue = (now % period).toFloat() / period
                delay(step)
            }
        }
    }
    return phase
}
