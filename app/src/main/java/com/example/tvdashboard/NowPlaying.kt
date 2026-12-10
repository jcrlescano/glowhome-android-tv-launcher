package com.example.tvdashboard

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService

/**
 * Android only tells an app what is playing elsewhere if the user gives it notification access, and that
 * access belongs to a service like this one. It does nothing with notifications.
 */
class NowPlayingService : NotificationListenerService()

/** Something paused or playing in another app. [progress] is 0 to 1, or null when the app does not share it. */
data class Playing(val app: String, val title: String, val playing: Boolean, val progress: Float?)

/** What is paused or playing now, or null while the user has not given notification access. */
fun Context.nowPlaying(): List<Playing>? {
    val sessions = try {
        getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(this, NowPlayingService::class.java))
    } catch (e: SecurityException) {
        return null
    }
    return sessions.mapNotNull { session ->
        val state = session.playbackState ?: return@mapNotNull null
        val playing = state.state == PlaybackState.STATE_PLAYING || state.state == PlaybackState.STATE_BUFFERING
        if (!playing && state.state != PlaybackState.STATE_PAUSED) return@mapNotNull null
        val title = session.metadata?.run {
            getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: getString(MediaMetadata.METADATA_KEY_TITLE)
        }
        if (title.isNullOrBlank()) return@mapNotNull null
        val length = session.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val since = if (state.state == PlaybackState.STATE_PLAYING) SystemClock.elapsedRealtime() - state.lastPositionUpdateTime else 0L
        val position = state.position + (since * state.playbackSpeed).toLong()
        // Rounded, so that the row only redraws when the bar visibly moves.
        val progress = if (length > 0 && state.position >= 0) (position * 100 / length).coerceIn(0, 100) / 100f else null
        Playing(session.packageName, title, playing, progress)
    }.distinctBy { it.app }
}
