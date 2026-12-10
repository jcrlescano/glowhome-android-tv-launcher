package com.example.tvdashboard

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService

/**
 * Android only tells an app what is playing elsewhere if the user gives it notification access, and that
 * access belongs to a service like this one. It does nothing with notifications.
 *
 * It notes the title and position while a video plays, because many apps stop sharing them as soon as
 * the user leaves.
 */
class NowPlayingService : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())
    private var sessions = emptyList<MediaController>()
    private var waiting = false

    private val note = Runnable {
        waiting = false
        Store.get(this).recordWatched(sessions.mapNotNull { it.read() })
    }

    private val changes = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = noteSoon()

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            // A pause may be the last thing an app shares before it closes, so do not wait then.
            if (state?.state == PlaybackState.STATE_PAUSED) {
                main.removeCallbacks(note)
                note.run()
            } else {
                noteSoon()
            }
        }
    }

    private val sessionChanges = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }

    /** Some apps report many changes a second. */
    private fun noteSoon() {
        if (waiting) return
        waiting = true
        main.postDelayed(note, 1_500)
    }

    private fun follow(next: List<MediaController>) {
        sessions.forEach { it.unregisterCallback(changes) }
        sessions = next
        sessions.forEach { it.registerCallback(changes, main) }
        if (next.isNotEmpty()) noteSoon()
    }

    override fun onListenerConnected() {
        val manager = getSystemService(MediaSessionManager::class.java)
        val self = ComponentName(this, NowPlayingService::class.java)
        manager.removeOnActiveSessionsChangedListener(sessionChanges)
        manager.addOnActiveSessionsChangedListener(sessionChanges, self, main)
        follow(manager.getActiveSessions(self))
    }

    override fun onListenerDisconnected() = stop()

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    private fun stop() {
        getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionChanges)
        follow(emptyList())
        main.removeCallbacks(note)
        waiting = false
    }
}

/**
 * Something paused or playing in another app. [progress] is 0 to 1, or null when the app does not share it.
 * [art] is the app's own picture for it, at whatever size the app shares.
 */
class Playing(val app: String, val title: String, val playing: Boolean, val progress: Float?, val art: Bitmap?)

/** What is paused or playing now, or null while the user has not given notification access. */
fun Context.nowPlaying(): List<Playing>? = sessions()?.mapNotNull { it.read() }?.distinctBy { it.app }

private fun Context.sessions(): List<MediaController>? = try {
    getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(this, NowPlayingService::class.java))
} catch (e: SecurityException) {
    null
}

/** Presses play in [app] if it is paused on [title]. False while the app shares nothing yet. */
fun Context.continuePlaying(app: String, title: String): Boolean {
    val session = sessions()?.find { it.packageName == app } ?: return false
    val now = session.read() ?: return false
    if (!now.playing && now.title == title) session.transportControls.play()
    return true
}

private fun MediaController.read(): Playing? {
    val state = playbackState ?: return null
    val playing = state.state == PlaybackState.STATE_PLAYING || state.state == PlaybackState.STATE_BUFFERING
    if (!playing && state.state != PlaybackState.STATE_PAUSED) return null
    val data = metadata ?: return null
    val title = data.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: data.getString(MediaMetadata.METADATA_KEY_TITLE)
    if (title.isNullOrBlank()) return null
    val length = data.getLong(MediaMetadata.METADATA_KEY_DURATION)
    val since = if (state.state == PlaybackState.STATE_PLAYING) SystemClock.elapsedRealtime() - state.lastPositionUpdateTime else 0L
    val position = state.position + (since * state.playbackSpeed).toLong()
    // Rounded, so that the row only redraws when the bar visibly moves.
    val progress = if (length > 0 && state.position >= 0) (position * 100 / length).coerceIn(0, 100) / 100f else null
    val art = listOf(MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        .firstNotNullOfOrNull { data.getBitmap(it) }
    return Playing(packageName, title, playing, progress, art)
}
