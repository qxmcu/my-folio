package com.mccal.folio

import android.content.Context
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * Tellerium: play/pause/skip that always reach the player.
 *
 * Play/pause used to go out as a PLAY_PAUSE media key (down and up). Some players toggle on both halves of that key, so a
 * pause paused and resumed again at once; Media3 players hold a lone PLAY_PAUSE back waiting for a double press. So a
 * tap now asks the player for exactly what it should do: pause() while it plays, play() while it doesn't, read from the
 * player's live state on a fresh controller (the one a tile holds can go stale when an app swaps its session). If the
 * state hasn't moved a moment later, a single media key through the system goes as a last resort.
 */
internal object ModMedia {
    enum class Action(val key: Int) {
        PLAY_PAUSE(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), PLAY(KeyEvent.KEYCODE_MEDIA_PLAY), PAUSE(KeyEvent.KEYCODE_MEDIA_PAUSE),
        NEXT(KeyEvent.KEYCODE_MEDIA_NEXT), PREVIOUS(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    private val main by lazy { Handler(Looper.getMainLooper()) }

    /**
     * What the buttons show right after a tap, before the player reports back (null: follow the player). Keyed by package,
     * so the icon flips the moment you tap instead of a beat later.
     */
    private val optimistic = MutableStateFlow<Pair<String, Boolean>?>(null)
    val pending: StateFlow<Pair<String, Boolean>?> = optimistic.asStateFlow()

    /** Whether [media] should be drawn as playing: the tap's intent for a moment, then the player's own state. */
    fun shownPlaying(media: IslandActivity.Media, pending: Pair<String, Boolean>?): Boolean =
        pending?.takeIf { it.first == media.packageName }?.second ?: media.playing

    /** The player's state says it is playing (or about to). */
    internal fun isPlayingState(state: Int?): Boolean = state == PlaybackState.STATE_PLAYING ||
        state == PlaybackState.STATE_BUFFERING || state == PlaybackState.STATE_CONNECTING ||
        state == PlaybackState.STATE_FAST_FORWARDING || state == PlaybackState.STATE_REWINDING ||
        state == PlaybackState.STATE_SKIPPING_TO_NEXT || state == PlaybackState.STATE_SKIPPING_TO_PREVIOUS

    /** What a play/pause tap should ask for: pause while playing, play otherwise. */
    internal fun toggleFor(playingNow: Boolean): Action = if (playingNow) Action.PAUSE else Action.PLAY

    fun send(context: Context, media: IslandActivity.Media?, action: Action) {
        val app = context.applicationContext
        // Next and previous go the way they did when they worked (6.12): a media key to the tile's session, then the
        // transport call, then the system. Some players ignore a transport skip without saying so, so it can't go first.
        if (action == Action.NEXT || action == Action.PREVIOUS) { skip(app, media, action); return }
        val controller = freshController(app, media) ?: media?.let { runCatching { it.controller }.getOrNull() }
        if (controller == null) { systemKey(app, action); return }
        val liveState = runCatching { controller.playbackState?.state }.getOrNull()
        val resolved = if (action == Action.PLAY_PAUSE) toggleFor(liveState?.let(::isPlayingState) ?: (media?.playing == true)) else action
        if (media != null && (resolved == Action.PLAY || resolved == Action.PAUSE)) {
            optimistic.value = media.packageName to (resolved == Action.PLAY)
            main.removeCallbacksAndMessages(optimistic)
            main.postAtTime({ optimistic.value = null }, optimistic, android.os.SystemClock.uptimeMillis() + 1_500)
        }
        val sent = runCatching {
            val t = controller.transportControls
            when (resolved) {
                Action.PLAY -> t.play()
                Action.PAUSE -> t.pause()
                Action.NEXT -> t.skipToNext()
                Action.PREVIOUS -> t.skipToPrevious()
                Action.PLAY_PAUSE -> Unit
            }
        }.isSuccess
        if (!sent) { controllerKey(controller, resolved) || systemKey(app, resolved); return }
        // Play and pause are checked: a player that ignored the transport call gets one key, the system's way.
        if (resolved == Action.PLAY || resolved == Action.PAUSE) main.postDelayed({
            val now = runCatching { controller.playbackState?.state }.getOrNull()
            val moved = now?.let(::isPlayingState) == (resolved == Action.PLAY)
            if (!moved) controllerKey(controller, resolved) || systemKey(app, resolved)
        }, 600)
    }

    private fun skip(app: Context, media: IslandActivity.Media?, action: Action) {
        val controller = media?.let { runCatching { it.controller }.getOrNull() } ?: freshController(app, media)
        if (controller != null && controllerKey(controller, action)) return
        val viaTransport = controller != null && runCatching {
            val t = controller.transportControls
            if (action == Action.NEXT) t.skipToNext() else t.skipToPrevious()
            controller.playbackState != null
        }.getOrDefault(false)
        if (!viaTransport) systemKey(app, action)
    }

    /**
     * The session the app has now, from the system's list (needs the notification listener, which the island uses): the
     * very session the tile shows when it is still there, else the app's session that is playing, else its first.
     */
    private fun freshController(context: Context, media: IslandActivity.Media?): MediaController? {
        val pkg = media?.packageName ?: return null
        return runCatching {
            val all = context.getSystemService(MediaSessionManager::class.java)
                ?.getActiveSessions(IslandListenerService.component(context)).orEmpty().filter { it.packageName == pkg }
            all.firstOrNull { it.sessionToken == media.token }
                ?: all.firstOrNull { isPlayingState(it.playbackState?.state) }
                ?: all.firstOrNull()
        }.getOrNull()
    }

    private fun controllerKey(controller: MediaController, action: Action): Boolean = runCatching {
        controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, action.key)) and
            controller.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, action.key))
    }.getOrDefault(false)

    private fun systemKey(context: Context, action: Action): Boolean {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        return runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, action.key))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, action.key))
        }.isSuccess
    }
}
