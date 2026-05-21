package com.tabana.OrunmilaR2

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.tabana.OrunmilaR2.model.Episode
import com.tabana.OrunmilaR2.model.Podcast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PodcastMediaService : MediaLibraryService() {

    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaLibrarySession
    private lateinit var playbackManager: PlaybackManager
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // ── Shared state (read by MainActivity via companion) ─────────────────────

    companion object {
        private const val TAG = "OrunmilaR2_DEBUG"

        const val NOTIFICATION_CHANNEL_ID = "podcast_playback"
        const val NOTIFICATION_ID = 1

        // Custom session command actions
        const val CMD_SEARCH = "com.tabana.OrunmilaR2.CMD_SEARCH"
        const val CMD_LOAD_PODCAST = "com.tabana.OrunmilaR2.CMD_LOAD_PODCAST"
        const val CMD_PLAY_EPISODE = "com.tabana.OrunmilaR2.CMD_PLAY_EPISODE"
        const val CMD_SEEK_FORWARD = "com.tabana.OrunmilaR2.CMD_SEEK_FORWARD"
        const val CMD_SEEK_BACK = "com.tabana.OrunmilaR2.CMD_SEEK_BACK"
        const val CMD_GET_PLAYBACK_STATE = "com.tabana.OrunmilaR2.CMD_GET_PLAYBACK_STATE"

        // Bundle argument keys
        const val KEY_SEARCH_TERM = "search_term"
        const val KEY_PODCAST_UUID = "podcast_uuid"
        const val KEY_EPISODE_INDEX = "episode_index"
        const val KEY_SEEK_DELTA_MS = "seek_delta_ms"

        // Result bundle keys (returned in SessionResult extras)
        const val KEY_SEARCH_RESULTS_SIZE = "search_results_size"
        const val KEY_EPISODES_SIZE = "episodes_size"
        const val KEY_CURRENT_POSITION_MS = "current_position_ms"
        const val KEY_DURATION_MS = "duration_ms"
        const val KEY_IS_PLAYING = "is_playing"
        const val KEY_CURRENT_EPISODE_INDEX = "current_episode_index"

        // Mutable shared state; only written from Main thread via serviceScope.launch
        var currentEpisodes: List<Episode> = emptyList()
        var lastSearchResults: List<Podcast> = emptyList()
        var currentPodcastId: String? = null
        var currentPodcastName: String? = null
        var currentPodcastImageUrl: String? = null
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        buildPlayer()
        buildMediaSession()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession.release()
        player.release()
        super.onDestroy()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession =
        mediaSession

    // ── Player setup ──────────────────────────────────────────────────────────

    private fun buildPlayer() {
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .setUsage(C.USAGE_MEDIA)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                Log.d(TAG, "isPlaying=$isPlaying pos=${player.currentPosition}ms")
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = player.currentMediaItemIndex
                if (idx in currentEpisodes.indices) {
                    Log.d(TAG, "Transition → episode[$idx]: ${currentEpisodes[idx].name}")
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "ExoPlayer error: ${error.message}", error)
            }
        })

        playbackManager = PlaybackManager(player, object : PlaybackManager.CommandCallback {
            override fun onPlaybackStateChanged(isPlaying: Boolean) {}
            override fun onEpisodeChanged(index: Int) {}
            override fun onError(error: String) { Log.e(TAG, "PlaybackManager: $error") }
        })
    }

    private fun buildMediaSession() {
        val sessionActivityIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaLibrarySession.Builder(this, player, LibrarySessionCallback())
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    // ── Notification channel ──────────────────────────────────────────────────

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "Podcast Playback",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "Podcast playback controls" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    // ── Session callback ──────────────────────────────────────────────────────

    private inner class LibrarySessionCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_SEARCH, Bundle.EMPTY))
                .add(SessionCommand(CMD_LOAD_PODCAST, Bundle.EMPTY))
                .add(SessionCommand(CMD_PLAY_EPISODE, Bundle.EMPTY))
                .add(SessionCommand(CMD_SEEK_FORWARD, Bundle.EMPTY))
                .add(SessionCommand(CMD_SEEK_BACK, Bundle.EMPTY))
                .add(SessionCommand(CMD_GET_PLAYBACK_STATE, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> = when (customCommand.customAction) {
            CMD_SEARCH -> handleSearch(args)
            CMD_LOAD_PODCAST -> handleLoadPodcast(args)
            CMD_PLAY_EPISODE -> handlePlayEpisode(args)
            CMD_SEEK_FORWARD -> handleSeekForward(args)
            CMD_SEEK_BACK -> handleSeekBack(args)
            CMD_GET_PLAYBACK_STATE -> handleGetPlaybackState()
            else -> ok(SessionResult.RESULT_ERROR_NOT_SUPPORTED)
        }

        // ── Android Auto browse tree ──────────────────────────────────────────

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId("root")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setTitle("Orunmila")
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val items = when (parentId) {
                "root" -> buildAutoRootChildren()
                "current_podcast" -> buildAutoEpisodeItems()
                else -> ImmutableList.of()
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(items, params))
        }
    }

    // ── Command handlers ──────────────────────────────────────────────────────

    private fun handleSearch(args: Bundle): ListenableFuture<SessionResult> {
        val term = args.getString(KEY_SEARCH_TERM)
            ?: return ok(SessionResult.RESULT_ERROR_BAD_VALUE)

        serviceScope.launch {
            PodcastRepository.searchPodcasts(term)
                .onSuccess { results ->
                    lastSearchResults = results
                    Log.d(TAG, "Search '$term' → ${results.size} results")
                }
                .onFailure { Log.e(TAG, "Search failed", it) }
        }
        return ok(SessionResult.RESULT_SUCCESS)
    }

    private fun handleLoadPodcast(args: Bundle): ListenableFuture<SessionResult> {
        val uuid = args.getString(KEY_PODCAST_UUID)
            ?: return ok(SessionResult.RESULT_ERROR_BAD_VALUE)

        serviceScope.launch {
            PodcastRepository.getPodcastWithEpisodes(uuid)
                .onSuccess { (podcast, episodes) ->
                    applyPodcast(podcast, episodes)
                }
                .onFailure { Log.e(TAG, "Load podcast '$uuid' failed", it) }
        }
        return ok(SessionResult.RESULT_SUCCESS)
    }

    private fun handlePlayEpisode(args: Bundle): ListenableFuture<SessionResult> {
        val idx = args.getInt(KEY_EPISODE_INDEX, -1)
        if (idx < 0 || idx >= player.mediaItemCount) {
            return ok(SessionResult.RESULT_ERROR_BAD_VALUE)
        }
        player.seekToDefaultPosition(idx)
        player.play()
        return ok(SessionResult.RESULT_SUCCESS)
    }

    private fun handleSeekForward(args: Bundle): ListenableFuture<SessionResult> {
        val delta = args.getLong(KEY_SEEK_DELTA_MS, 30_000L)
        playbackManager.seekForward(delta)
        return ok(SessionResult.RESULT_SUCCESS)
    }

    private fun handleSeekBack(args: Bundle): ListenableFuture<SessionResult> {
        val delta = args.getLong(KEY_SEEK_DELTA_MS, 30_000L)
        playbackManager.seekBack(delta)
        return ok(SessionResult.RESULT_SUCCESS)
    }

    private fun handleGetPlaybackState(): ListenableFuture<SessionResult> {
        val extras = Bundle().apply {
            putLong(KEY_CURRENT_POSITION_MS, player.currentPosition)
            putLong(KEY_DURATION_MS, player.duration.coerceAtLeast(0L))
            putBoolean(KEY_IS_PLAYING, player.isPlaying)
            putInt(KEY_CURRENT_EPISODE_INDEX, player.currentMediaItemIndex)
            putInt(KEY_EPISODES_SIZE, currentEpisodes.size)
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, extras))
    }

    // ── Podcast loading ───────────────────────────────────────────────────────

    private fun applyPodcast(podcast: Podcast, episodes: List<Episode>) {
        currentPodcastId = podcast.uuid
        currentPodcastName = podcast.name
        currentPodcastImageUrl = podcast.imageUrl
        currentEpisodes = episodes

        val artUri = podcast.imageUrl?.let { Uri.parse(it) }
        val mediaItems = episodes.mapIndexed { idx, ep ->
            MediaItem.Builder()
                .setMediaId(ep.uuid)
                .setUri(ep.audioUrl)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(ep.name)
                        .setArtist(podcast.name)
                        .setDescription(ep.description)
                        .setArtworkUri(artUri)
                        .setTrackNumber(idx + 1)
                        .setIsBrowsable(false)
                        .setIsPlayable(true)
                        .build()
                )
                .build()
        }
        player.setMediaItems(mediaItems)
        player.prepare()
        Log.d(TAG, "Loaded '${podcast.name}' — ${episodes.size} episodes")
    }

    // ── Android Auto helpers ──────────────────────────────────────────────────

    private fun buildAutoRootChildren(): ImmutableList<MediaItem> {
        val hasEpisodes = currentEpisodes.isNotEmpty()
        val children = mutableListOf<MediaItem>()

        if (hasEpisodes) {
            children += MediaItem.Builder()
                .setMediaId("current_podcast")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(currentPodcastName ?: "Current Podcast")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setArtworkUri(currentPodcastImageUrl?.let { Uri.parse(it) })
                        .build()
                )
                .build()
        }
        return ImmutableList.copyOf(children)
    }

    private fun buildAutoEpisodeItems(): ImmutableList<MediaItem> =
        ImmutableList.copyOf(
            currentEpisodes.take(25).mapIndexed { idx, ep ->
                MediaItem.Builder()
                    .setMediaId(ep.uuid)
                    .setUri(ep.audioUrl)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(ep.name)
                            .setArtist(currentPodcastName)
                            .setTrackNumber(idx + 1)
                            .setIsBrowsable(false)
                            .setIsPlayable(true)
                            .build()
                    )
                    .build()
            }
        )

    // ── Utilities ─────────────────────────────────────────────────────────────

    private fun ok(code: Int, extras: Bundle = Bundle.EMPTY): ListenableFuture<SessionResult> =
        Futures.immediateFuture(SessionResult(code, extras))
}
