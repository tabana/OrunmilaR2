package com.tabana.OrunmilaR2

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.SeekBar
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.google.common.util.concurrent.FutureCallback
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.MoreExecutors
import com.tabana.OrunmilaR2.databinding.ActivityMainBinding
import com.tabana.OrunmilaR2.model.Episode
import com.tabana.OrunmilaR2.model.Podcast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    // ── View binding ──────────────────────────────────────────────────────────

    private lateinit var binding: ActivityMainBinding

    // ── Media ─────────────────────────────────────────────────────────────────

    private var mediaController: MediaController? = null

    // ── Coroutines ────────────────────────────────────────────────────────────

    private val activityScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var searchDebounceJob: Job? = null

    // ── Progress polling ──────────────────────────────────────────────────────

    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressRunnable = object : Runnable {
        override fun run() {
            updateSeekBar()
            progressHandler.postDelayed(this, PROGRESS_POLL_MS)
        }
    }

    // ── Voice recognition ─────────────────────────────────────────────────────

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
    }

    // ── Text-to-speech ────────────────────────────────────────────────────────

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    // ── Adapters ──────────────────────────────────────────────────────────────

    private lateinit var episodesAdapter: EpisodesAdapter
    private lateinit var disambiguationAdapter: DisambiguationAdapter

    // ── App state ─────────────────────────────────────────────────────────────

    private lateinit var prefs: AppPreferences
    private var isSeekBarTracking = false

    // ── Companion ─────────────────────────────────────────────────────────────

    companion object {
        private const val TAG = "OrunmilaR2_DEBUG"
        private const val PROGRESS_POLL_MS = 500L
        private const val SEARCH_DEBOUNCE_MS = 600L
        private const val RC_RECORD_AUDIO = 1001

        // Voice command patterns (priority-ordered)
        private val CMD_PLAY_PATTERN = Regex(
            """(?:play|start|listen to|open|put on|play podcast)\s+(.+)""",
            RegexOption.IGNORE_CASE
        )
        private val CMD_SEARCH_PATTERN = Regex(
            """(?:search|find|look for|look up)\s+(?:for\s+)?(.+)""",
            RegexOption.IGNORE_CASE
        )
        private val CMD_PAUSE_PATTERN = Regex(
            """^(?:pause|stop|hold on|mute)$""",
            RegexOption.IGNORE_CASE
        )
        private val CMD_RESUME_PATTERN = Regex(
            """^(?:resume|continue|play|unpause|go)$""",
            RegexOption.IGNORE_CASE
        )
        private val CMD_NEXT_PATTERN = Regex(
            """^(?:next|next episode|skip|skip episode|forward episode)$""",
            RegexOption.IGNORE_CASE
        )
        private val CMD_PREV_PATTERN = Regex(
            """^(?:previous|previous episode|go back|last episode|back)$""",
            RegexOption.IGNORE_CASE
        )
        private val CMD_REWIND_PATTERN = Regex(
            """^(?:rewind|go back \d+|rewind \d+|rewind \d+ seconds)$""",
            RegexOption.IGNORE_CASE
        )
        private val CMD_FORWARD_PATTERN = Regex(
            """^(?:fast forward|forward|skip ahead|skip forward \d+|forward \d+|forward \d+ seconds)$""",
            RegexOption.IGNORE_CASE
        )
        private val CMD_WHAT_PLAYING_PATTERN = Regex(
            """^(?:what(?:'s| is) (?:playing|this|on)|what am i (?:listening to|watching)|current (?:episode|podcast)|now playing)$""",
            RegexOption.IGNORE_CASE
        )
        private val CMD_STOP_LISTENING_PATTERN = Regex(
            """^(?:stop listening|cancel|never mind|exit voice)$""",
            RegexOption.IGNORE_CASE
        )
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = AppPreferences(this)

        setSupportActionBar(binding.toolbar)

        setupAdapters()
        setupSearch()
        setupPlaybackControls()
        setupVoiceFab()
        setupTts()
    }

    override fun onStart() {
        super.onStart()
        connectMediaController()
    }

    override fun onResume() {
        super.onResume()
        progressHandler.post(progressRunnable)
    }

    override fun onPause() {
        super.onPause()
        progressHandler.removeCallbacks(progressRunnable)
        persistPlaybackPosition()
    }

    override fun onStop() {
        super.onStop()
        mediaController?.release()
        mediaController = null
    }

    override fun onDestroy() {
        stopVoiceListening()
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        activityScope.cancel()
        super.onDestroy()
    }

    // ── MediaController ───────────────────────────────────────────────────────

    private fun connectMediaController() {
        val sessionToken = androidx.media3.session.SessionToken(
            this,
            ComponentName(this, PodcastMediaService::class.java)
        )
        val controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        Futures.addCallback(
            controllerFuture,
            object : FutureCallback<MediaController> {
                override fun onSuccess(controller: MediaController) {
                    mediaController = controller
                    controller.addListener(playerListener)
                    Log.d(TAG, "MediaController connected")
                    onControllerReady(controller)
                }

                override fun onFailure(t: Throwable) {
                    Log.e(TAG, "MediaController connection failed", t)
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    private fun onControllerReady(controller: MediaController) {
        syncUiFromController(controller)
        // Restore last playback session if nothing is active
        if (!controller.isPlaying && controller.mediaItemCount == 0) {
            restoreLastPlayback()
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlayPauseButton(isPlaying)
        }

        override fun onMediaItemTransition(
            mediaItem: androidx.media3.common.MediaItem?,
            reason: Int
        ) {
            updateNowPlayingInfo()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> showLoading()
                Player.STATE_READY -> {
                    hideLoading()
                    updateNowPlayingInfo()
                    showNowPlayingCard()
                }
                Player.STATE_ENDED -> {
                    updatePlayPauseButton(false)
                    persistPlaybackPosition()
                }
                Player.STATE_IDLE -> hideLoading()
            }
        }
    }

    // ── Setup helpers ─────────────────────────────────────────────────────────

    private fun setupAdapters() {
        episodesAdapter = EpisodesAdapter { episode, index ->
            onEpisodeSelected(episode, index)
        }
        binding.rvEpisodes.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = episodesAdapter
            setHasFixedSize(false)
        }

        disambiguationAdapter = DisambiguationAdapter { podcast ->
            onPodcastSelected(podcast)
        }
        binding.rvDisambiguation.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = disambiguationAdapter
        }
    }

    private fun setupSearch() {
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString()?.trim() ?: return
                searchDebounceJob?.cancel()
                if (query.length < 2) {
                    hideDisambiguation()
                    return
                }
                searchDebounceJob = activityScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    executeSearch(query)
                }
            }
        })

        binding.etSearch.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val query = v.text?.toString()?.trim() ?: ""
                if (query.isNotEmpty()) {
                    searchDebounceJob?.cancel()
                    activityScope.launch { executeSearch(query) }
                }
                hideKeyboard()
                true
            } else false
        }
    }

    private fun setupPlaybackControls() {
        binding.btnPlayPause.setOnClickListener {
            val ctrl = mediaController ?: return@setOnClickListener
            if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
        }

        binding.btnRewind.setOnClickListener {
            sendCustomCommand(PodcastMediaService.CMD_SEEK_BACK, Bundle.EMPTY)
        }

        binding.btnFastForward.setOnClickListener {
            sendCustomCommand(PodcastMediaService.CMD_SEEK_FORWARD, Bundle.EMPTY)
        }

        binding.btnSkipPrev.setOnClickListener {
            mediaController?.seekToPreviousMediaItem()
        }

        binding.btnSkipNext.setOnClickListener {
            mediaController?.seekToNextMediaItem()
        }

        binding.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(sb: SeekBar?) { isSeekBarTracking = true }
            override fun onStopTrackingTouch(sb: SeekBar?) {
                isSeekBarTracking = false
                val ctrl = mediaController ?: return
                val dur = ctrl.duration.coerceAtLeast(0L)
                if (dur > 0) {
                    val target = ((sb?.progress ?: 0) / 1000.0 * dur).toLong()
                    ctrl.seekTo(target)
                }
            }
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val ctrl = mediaController ?: return
                    val dur = ctrl.duration.coerceAtLeast(0L)
                    if (dur > 0) {
                        val posMs = (progress / 1000.0 * dur).toLong()
                        binding.tvPosition.text = formatMs(posMs)
                    }
                }
            }
        })
    }

    private fun setupVoiceFab() {
        binding.fabVoice.setOnClickListener {
            if (isListening) {
                stopVoiceListening()
            } else {
                requestMicAndListen()
            }
        }
    }

    private fun setupTts() {
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale.getDefault()
        }
    }

    // ── Search flow ───────────────────────────────────────────────────────────

    private suspend fun executeSearch(term: String) {
        showLoading()
        setVoiceStatus("Searching for "$term"…")

        // Dispatch to service; result lands in companion object after network call
        sendCustomCommandAndWait(PodcastMediaService.CMD_SEARCH, Bundle().apply {
            putString(PodcastMediaService.KEY_SEARCH_TERM, term)
        })

        // Poll for results (service sets lastSearchResults on Dispatchers.Main)
        var results: List<Podcast> = emptyList()
        repeat(10) {
            delay(300)
            results = PodcastMediaService.lastSearchResults
            if (results.isNotEmpty()) return@repeat
        }

        hideLoading()
        clearVoiceStatus()

        when {
            results.isEmpty() -> {
                setVoiceStatus("No podcasts found for "$term"")
                speak("Sorry, I couldn't find any podcasts matching $term")
            }
            results.size == 1 -> {
                setVoiceStatus("Loading ${results.first().name}…")
                onPodcastSelected(results.first())
            }
            else -> showDisambiguation(results)
        }
    }

    // ── Podcast / episode selection ───────────────────────────────────────────

    private fun onPodcastSelected(podcast: Podcast) {
        hideDisambiguation()
        hideKeyboard()
        showLoading()
        setVoiceStatus("Loading ${podcast.name}…")

        val args = Bundle().apply {
            putString(PodcastMediaService.KEY_PODCAST_UUID, podcast.uuid)
        }
        sendCustomCommand(PodcastMediaService.CMD_LOAD_PODCAST, args)

        // Update prefs and artwork speculatively; episode list arrives async
        prefs.lastPodcastUuid = podcast.uuid
        prefs.lastPodcastName = podcast.name
        prefs.lastPodcastImageUrl = podcast.imageUrl

        // Wait for service to load episodes, then refresh UI
        activityScope.launch {
            var loaded = false
            repeat(15) {
                delay(400)
                if (PodcastMediaService.currentPodcastId == podcast.uuid &&
                    PodcastMediaService.currentEpisodes.isNotEmpty()
                ) {
                    loaded = true
                    return@repeat
                }
            }
            hideLoading()
            clearVoiceStatus()
            if (loaded) {
                val episodes = PodcastMediaService.currentEpisodes
                episodesAdapter.submitEpisodes(podcast.name, episodes)
                speak("Loaded ${podcast.name}. ${episodes.size} episodes available.")
                updatePodcastArtwork(podcast.imageUrl)
            } else {
                setVoiceStatus("Failed to load ${podcast.name}")
                speak("Sorry, I couldn't load that podcast.")
            }
        }
    }

    private fun onEpisodeSelected(episode: Episode, index: Int) {
        val args = Bundle().apply { putInt(PodcastMediaService.KEY_EPISODE_INDEX, index) }
        sendCustomCommand(PodcastMediaService.CMD_PLAY_EPISODE, args)

        prefs.lastEpisodeUuid = episode.uuid
        prefs.lastEpisodeName = episode.name
        prefs.lastEpisodeIndex = index
        prefs.lastPositionMs = 0L

        speak("Playing ${episode.name}")
    }

    // ── Playback state restore ────────────────────────────────────────────────

    private fun restoreLastPlayback() {
        val uuid = prefs.lastPodcastUuid ?: return
        val podcastName = prefs.lastPodcastName ?: return
        Log.d(TAG, "Restoring last podcast: $podcastName ($uuid)")

        val args = Bundle().apply { putString(PodcastMediaService.KEY_PODCAST_UUID, uuid) }
        sendCustomCommand(PodcastMediaService.CMD_LOAD_PODCAST, args)

        activityScope.launch {
            repeat(15) {
                delay(400)
                if (PodcastMediaService.currentPodcastId == uuid &&
                    PodcastMediaService.currentEpisodes.isNotEmpty()
                ) {
                    val episodes = PodcastMediaService.currentEpisodes
                    episodesAdapter.submitEpisodes(podcastName, episodes)

                    val epIdx = prefs.lastEpisodeIndex
                    val pos = prefs.lastPositionMs
                    if (epIdx in episodes.indices) {
                        val playArgs = Bundle().apply {
                            putInt(PodcastMediaService.KEY_EPISODE_INDEX, epIdx)
                        }
                        sendCustomCommand(PodcastMediaService.CMD_PLAY_EPISODE, playArgs)
                        if (pos > 0L) {
                            delay(500)
                            mediaController?.seekTo(pos)
                        }
                    }
                    updatePodcastArtwork(prefs.lastPodcastImageUrl)
                    return@launch
                }
            }
        }
    }

    private fun persistPlaybackPosition() {
        val ctrl = mediaController ?: return
        val pos = ctrl.currentPosition
        if (pos > 0) {
            prefs.lastPositionMs = pos
            prefs.lastEpisodeIndex = ctrl.currentMediaItemIndex
        }
    }

    // ── Voice recognition ─────────────────────────────────────────────────────

    private fun requestMicAndListen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startVoiceListening()
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.RECORD_AUDIO),
                RC_RECORD_AUDIO
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == RC_RECORD_AUDIO &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        ) {
            startVoiceListening()
        }
    }

    private fun startVoiceListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setVoiceStatus("Voice recognition not available on this device")
            return
        }

        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
            sr.setRecognitionListener(recognitionListener)
        }

        isListening = true
        binding.fabVoice.setImageResource(R.drawable.ic_mic_active)
        setVoiceStatus("Listening…")
        speak("I'm listening")
        speechRecognizer?.startListening(speechIntent)
        Log.d(TAG, "Voice listening started")
    }

    private fun stopVoiceListening() {
        isListening = false
        speechRecognizer?.stopListening()
        binding.fabVoice.setImageResource(R.drawable.ic_mic)
        clearVoiceStatus()
        Log.d(TAG, "Voice listening stopped")
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            setVoiceStatus("Ready — speak now")
        }

        override fun onBeginningOfSpeech() {
            setVoiceStatus("Listening…")
        }

        override fun onRmsChanged(rmsdB: Float) {}

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            setVoiceStatus("Processing…")
        }

        override fun onError(error: Int) {
            isListening = false
            binding.fabVoice.setImageResource(R.drawable.ic_mic)
            val msg = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that — try again"
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
                SpeechRecognizer.ERROR_NETWORK -> "Network error"
                SpeechRecognizer.ERROR_AUDIO -> "Audio error"
                else -> "Voice error ($error)"
            }
            setVoiceStatus(msg)
            Log.d(TAG, "SpeechRecognizer error: $error — $msg")
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            binding.fabVoice.setImageResource(R.drawable.ic_mic)
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (matches.isNullOrEmpty()) {
                setVoiceStatus("Didn't hear anything")
                return
            }
            val best = matches.first()
            Log.d(TAG, "Voice result: $best")
            setVoiceStatus("You said: "$best"")
            activityScope.launch { parseAndExecuteVoiceCommand(best) }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (!partial.isNullOrEmpty()) setVoiceStatus("Hearing: "$partial"…")
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    // ── Voice command parsing ─────────────────────────────────────────────────

    private suspend fun parseAndExecuteVoiceCommand(text: String) {
        val trimmed = text.trim()

        when {
            CMD_STOP_LISTENING_PATTERN.matches(trimmed) -> {
                speak("Ok, stopping voice control")
                clearVoiceStatus()
                return
            }

            CMD_PAUSE_PATTERN.matches(trimmed) -> {
                mediaController?.pause()
                speak("Paused")
                clearVoiceStatus()
                return
            }

            CMD_RESUME_PATTERN.matches(trimmed) -> {
                mediaController?.play()
                speak("Resuming")
                clearVoiceStatus()
                return
            }

            CMD_NEXT_PATTERN.matches(trimmed) -> {
                mediaController?.seekToNextMediaItem()
                speak("Next episode")
                clearVoiceStatus()
                return
            }

            CMD_PREV_PATTERN.matches(trimmed) -> {
                mediaController?.seekToPreviousMediaItem()
                speak("Previous episode")
                clearVoiceStatus()
                return
            }

            CMD_REWIND_PATTERN.matches(trimmed) -> {
                sendCustomCommand(PodcastMediaService.CMD_SEEK_BACK, Bundle.EMPTY)
                speak("Rewinding 30 seconds")
                clearVoiceStatus()
                return
            }

            CMD_FORWARD_PATTERN.matches(trimmed) -> {
                sendCustomCommand(PodcastMediaService.CMD_SEEK_FORWARD, Bundle.EMPTY)
                speak("Fast forwarding 30 seconds")
                clearVoiceStatus()
                return
            }

            CMD_WHAT_PLAYING_PATTERN.matches(trimmed) -> {
                speakNowPlaying()
                return
            }

            CMD_PLAY_PATTERN.matches(trimmed) -> {
                val podcastName = CMD_PLAY_PATTERN.find(trimmed)!!.groupValues[1]
                speak("Searching for $podcastName")
                executeSearch(podcastName)
                return
            }

            CMD_SEARCH_PATTERN.matches(trimmed) -> {
                val searchTerm = CMD_SEARCH_PATTERN.find(trimmed)!!.groupValues[1]
                speak("Searching for $searchTerm")
                executeSearch(searchTerm)
                return
            }

            else -> {
                // Treat unrecognized input as a search
                speak("Searching for $trimmed")
                executeSearch(trimmed)
            }
        }
    }

    private fun speakNowPlaying() {
        val ctrl = mediaController
        val episodes = PodcastMediaService.currentEpisodes
        val idx = ctrl?.currentMediaItemIndex ?: -1

        if (ctrl == null || episodes.isEmpty() || idx !in episodes.indices) {
            speak("Nothing is playing right now")
            setVoiceStatus("Nothing playing")
            return
        }

        val ep = episodes[idx]
        val podcast = PodcastMediaService.currentPodcastName ?: "Unknown podcast"
        val pos = formatMs(ctrl.currentPosition)
        val dur = ctrl.duration.takeIf { it > 0 }?.let { formatMs(it) }

        val msg = buildString {
            append("You're listening to ${ep.name} from $podcast")
            if (dur != null) append(", $pos of $dur")
        }
        speak(msg)
        setVoiceStatus(msg)
    }

    // ── UI helpers ────────────────────────────────────────────────────────────

    private fun showDisambiguation(podcasts: List<Podcast>) {
        disambiguationAdapter.submitList(podcasts)
        binding.rvDisambiguation.visibility = View.VISIBLE
        setVoiceStatus("${podcasts.size} results — pick one:")
        speak("I found ${podcasts.size} podcasts. Which one did you mean?")
    }

    private fun hideDisambiguation() {
        binding.rvDisambiguation.visibility = View.GONE
        disambiguationAdapter.submitList(emptyList())
    }

    private fun showNowPlayingCard() {
        binding.cardNowPlaying.visibility = View.VISIBLE
    }

    private fun showLoading() {
        binding.progressBar.visibility = View.VISIBLE
    }

    private fun hideLoading() {
        binding.progressBar.visibility = View.GONE
    }

    private fun setVoiceStatus(msg: String) {
        binding.tvVoiceStatus.text = msg
        binding.tvVoiceStatus.visibility = View.VISIBLE
    }

    private fun clearVoiceStatus() {
        binding.tvVoiceStatus.visibility = View.GONE
        binding.tvVoiceStatus.text = ""
    }

    private fun updatePlayPauseButton(isPlaying: Boolean) {
        binding.btnPlayPause.setImageResource(
            if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play
        )
    }

    private fun updateNowPlayingInfo() {
        val ctrl = mediaController ?: return
        val episodes = PodcastMediaService.currentEpisodes
        val idx = ctrl.currentMediaItemIndex

        val episodeName = if (idx in episodes.indices) episodes[idx].name
        else ctrl.mediaMetadata.title?.toString() ?: ""
        val podcastName = PodcastMediaService.currentPodcastName ?: ""

        binding.tvPodcastTitle.text = podcastName
        binding.tvEpisodeTitle.text = episodeName
        updatePlayPauseButton(ctrl.isPlaying)

        if (episodeName.isNotEmpty() || podcastName.isNotEmpty()) showNowPlayingCard()
    }

    private fun updatePodcastArtwork(imageUrl: String?) {
        if (imageUrl.isNullOrEmpty()) return
        Glide.with(this)
            .load(imageUrl)
            .placeholder(R.drawable.ic_launcher_foreground)
            .centerCrop()
            .into(binding.ivArtwork)
    }

    private fun updateSeekBar() {
        if (isSeekBarTracking) return
        val ctrl = mediaController ?: return
        val pos = ctrl.currentPosition
        val dur = ctrl.duration.coerceAtLeast(0L)

        if (dur > 0) {
            val progress = ((pos.toDouble() / dur) * 1000).toInt()
            binding.seekBar.progress = progress
        }
        binding.tvPosition.text = formatMs(pos)
        binding.tvDuration.text = if (dur > 0) formatMs(dur) else ""
    }

    private fun syncUiFromController(ctrl: MediaController) {
        updatePlayPauseButton(ctrl.isPlaying)
        if (ctrl.mediaItemCount > 0) {
            updateNowPlayingInfo()
            showNowPlayingCard()
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        imm.hideSoftInputFromWindow(binding.root.windowToken, 0)
    }

    // ── MediaController command helpers ───────────────────────────────────────

    private fun sendCustomCommand(action: String, args: Bundle) {
        val ctrl = mediaController ?: run {
            Log.w(TAG, "sendCustomCommand: no controller yet for $action")
            return
        }
        val cmd = SessionCommand(action, Bundle.EMPTY)
        ctrl.sendCustomCommand(cmd, args)
    }

    private suspend fun sendCustomCommandAndWait(action: String, args: Bundle): SessionResult? {
        val ctrl = mediaController ?: return null
        return withContext(Dispatchers.Main) {
            val cmd = SessionCommand(action, Bundle.EMPTY)
            val future = ctrl.sendCustomCommand(cmd, args)
            try {
                future.get()
            } catch (e: Exception) {
                Log.e(TAG, "Command $action failed", e)
                null
            }
        }
    }

    // ── TTS ───────────────────────────────────────────────────────────────────

    private fun speak(text: String) {
        if (!ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "orunmila_${System.currentTimeMillis()}")
    }

    // ── Formatting ────────────────────────────────────────────────────────────

    private fun formatMs(ms: Long): String {
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
