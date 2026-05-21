package com.tabana.OrunmilaR2

import androidx.media3.exoplayer.ExoPlayer

/**
 * Thin wrapper around ExoPlayer that exposes podcast-centric playback operations.
 * All calls are safe to make from the main thread; ExoPlayer's internal threading
 * handles the rest.
 */
class PlaybackManager(
    private val player: ExoPlayer,
    val commandCallback: CommandCallback
) {

    interface CommandCallback {
        fun onPlaybackStateChanged(isPlaying: Boolean)
        fun onEpisodeChanged(index: Int)
        fun onError(error: String)
    }

    fun play() = player.play()

    fun pause() = player.pause()

    fun togglePlayPause() {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekForward(deltaMs: Long = 30_000L) {
        val target = (player.currentPosition + deltaMs)
            .coerceAtMost(player.duration.coerceAtLeast(0L))
        player.seekTo(target)
    }

    fun seekBack(deltaMs: Long = 30_000L) {
        val target = (player.currentPosition - deltaMs).coerceAtLeast(0L)
        player.seekTo(target)
    }

    fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    fun seekToFraction(fraction: Float) {
        val dur = player.duration
        if (dur > 0) player.seekTo((dur * fraction).toLong())
    }

    fun skipToNext() {
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
    }

    fun skipToPrevious() {
        if (player.currentPosition > 5_000L) {
            player.seekTo(0L)
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        }
    }

    fun skipToIndex(index: Int) {
        if (index in 0 until player.mediaItemCount) {
            player.seekToDefaultPosition(index)
            player.play()
        }
    }

    val isPlaying: Boolean get() = player.isPlaying
    val currentPosition: Long get() = player.currentPosition
    val duration: Long get() = player.duration.coerceAtLeast(0L)
    val currentIndex: Int get() = player.currentMediaItemIndex
    val mediaItemCount: Int get() = player.mediaItemCount
}
