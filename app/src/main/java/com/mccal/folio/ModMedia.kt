package com.mccal.folio

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent

/*
 * Tellerium: play/pause/skip that always reach the player. The controller a tile holds can go stale when a music app
 * swaps its session (the tile still shows the song, but taps go nowhere). A media button press goes to that session
 * first and, if it isn't taken, to whatever Android says is playing now, the same way a headphone button does.
 */
internal object ModMedia {
    enum class Action(val key: Int) {
        PLAY_PAUSE(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), PLAY(KeyEvent.KEYCODE_MEDIA_PLAY), PAUSE(KeyEvent.KEYCODE_MEDIA_PAUSE),
        NEXT(KeyEvent.KEYCODE_MEDIA_NEXT), PREVIOUS(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    fun send(context: Context, media: IslandActivity.Media?, action: Action) {
        val controller = media?.let { runCatching { it.controller }.getOrNull() }
        val down = KeyEvent(KeyEvent.ACTION_DOWN, action.key)
        val up = KeyEvent(KeyEvent.ACTION_UP, action.key)
        val taken = controller != null && runCatching {
            controller.dispatchMediaButtonEvent(down) and controller.dispatchMediaButtonEvent(up)
        }.getOrDefault(false)
        if (taken) return
        // The tile's session didn't take it: the transport call, then the system's own route to the current player.
        val viaTransport = controller != null && runCatching {
            val t = controller.transportControls
            when (action) {
                Action.PLAY_PAUSE -> if (media.playing) t.pause() else t.play()
                Action.PLAY -> t.play()
                Action.PAUSE -> t.pause()
                Action.NEXT -> t.skipToNext()
                Action.PREVIOUS -> t.skipToPrevious()
            }
            controller.playbackState != null
        }.getOrDefault(false)
        if (viaTransport) return
        context.getSystemService(AudioManager::class.java)?.let { am ->
            runCatching { am.dispatchMediaKeyEvent(down); am.dispatchMediaKeyEvent(up) }
        }
    }
}
