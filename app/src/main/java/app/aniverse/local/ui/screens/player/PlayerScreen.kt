package app.aniverse.local.ui.screens.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.net.Uri
import android.util.TypedValue
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import app.aniverse.local.domain.VideoSelector
import app.aniverse.local.domain.model.AudioLanguage
import app.aniverse.local.domain.model.Episode
import app.aniverse.local.domain.model.PlaybackThresholds
import app.aniverse.local.domain.model.PlayerQualityMode
import app.aniverse.local.domain.model.PreferredAudio
import app.aniverse.local.domain.model.Series
import app.aniverse.local.domain.model.Settings
import app.aniverse.local.domain.model.SubtitleSize
import app.aniverse.local.domain.repository.DownloadRepository
import app.aniverse.local.domain.repository.LibraryRepository
import app.aniverse.local.domain.repository.PlayableSubtitle
import app.aniverse.local.domain.repository.PlayableVideo
import app.aniverse.local.domain.repository.PlayerSource
import app.aniverse.local.domain.repository.ProgressRepository
import app.aniverse.local.domain.repository.SettingsRepository
import app.aniverse.local.domain.repository.SkipMarker
import app.aniverse.local.ui.components.ErrorState
import app.aniverse.local.ui.components.LoadingState
import app.aniverse.local.ui.components.formatDuration
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** A ready-to-play selection: either a local file or one streamed video with headers. */
data class Playback(
    val url: String,
    val headers: Map<String, String>,
    val subtitles: List<PlayableSubtitle>,
    val quality: String,
    val local: Boolean,
    val markers: List<SkipMarker> = emptyList(),
) {
    val cleartext: Boolean get() = url.startsWith("http://")
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val source: PlayerSource,
    private val progressRepository: ProgressRepository,
    private val libraryRepository: LibraryRepository,
    private val downloadRepository: DownloadRepository,
    private val settingsRepository: SettingsRepository,
    private val http: PlayerHttpClient,
) : ViewModel() {

    val httpClient get() = http.client

    data class State(
        val loading: Boolean = true,
        val series: Series? = null,
        val episode: Episode? = null,
        val queue: List<Episode> = emptyList(),
        val playback: Playback? = null,
        val videos: List<PlayableVideo> = emptyList(),
        val startPositionMs: Long = 0L,
        val settings: Settings = Settings(),
        val error: String? = null,
        val retryable: Boolean = false,
        /** Bumped whenever the player must load a new media item. */
        val requestId: Long = 0L,
        val audioChoice: AudioLanguage? = null,
        val subtitlesOff: Boolean = false,
    ) {
        val next: Episode?
            get() {
                val index = queue.indexOfFirst { it.id == episode?.id }
                return if (index >= 0) queue.getOrNull(index + 1) else null
            }

        /** Only variants the source actually offered; UNKNOWN is not a choice. */
        val availableAudio: List<AudioLanguage>
            get() = videos.mapNotNull { video ->
                video.audio.language.takeIf { it != AudioLanguage.UNKNOWN }
            }.distinct()
    }

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    private var episodeId: Long = 0L
    private var lastSavedMs: Long = 0L
    private var watchedRecorded = false

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _state.update { it.copy(settings = settings) }
            }
        }
    }

    fun load(episodeId: Long) {
        this.episodeId = episodeId
        watchedRecorded = false
        lastSavedMs = 0L
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, playback = null) }
            val context = source.context(episodeId)
            if (context == null) {
                _state.update {
                    it.copy(loading = false, error = "This episode is not stored on this device yet.", retryable = false)
                }
                return@launch
            }
            val localFile = runCatching { downloadRepository.localFile(episodeId) }.getOrNull()
            if (localFile != null) {
                _state.update {
                    it.copy(
                        loading = false,
                        series = context.series,
                        episode = context.episode,
                        queue = context.queue,
                        playback = Playback(localFile, emptyMap(), emptyList(), "Downloaded", local = true),
                        startPositionMs = context.episode.positionMs,
                        requestId = it.requestId + 1,
                        error = null,
                    )
                }
                return@launch
            }
            val result = source.videos(context)
            val videos = result.getOrElse { error ->
                _state.update {
                    it.copy(
                        loading = false,
                        series = context.series,
                        episode = context.episode,
                        queue = context.queue,
                        error = error.message ?: "Couldn't resolve a video for this episode",
                        retryable = true,
                    )
                }
                return@launch
            }
            val settings = _state.value.settings
            val remembered = runCatching { source.preferredAudio(context.series.id) }.getOrNull()
            val wanted = remembered ?: settings.preferredAudio.toLanguage()
            val chosen = VideoSelector.select(videos, settings.toPreferences(wanted))
            if (chosen == null) {
                _state.update {
                    it.copy(
                        loading = false,
                        series = context.series,
                        episode = context.episode,
                        queue = context.queue,
                        videos = videos,
                        error = "This source returned no playable video.",
                        retryable = true,
                    )
                }
                return@launch
            }
            _state.update {
                it.copy(
                    loading = false,
                    series = context.series,
                    episode = context.episode,
                    queue = context.queue,
                    videos = videos,
                    playback = chosen.toPlayback(),
                    audioChoice = wanted,
                    startPositionMs = context.episode.positionMs,
                    requestId = it.requestId + 1,
                    error = null,
                )
            }
            if (wanted != null && chosen.audio.language == AudioLanguage.UNKNOWN) {
                // Keep the preference; the next episode may have tagged variants.
            }
        }
    }

    fun retry() {
        if (episodeId != 0L) load(episodeId)
    }

    /** Switches the Sub/Dub variant without losing the playback position. */
    fun selectVariant(language: AudioLanguage, positionMs: Long) {
        val current = _state.value
        val video = VideoSelector.select(current.videos, current.settings.toPreferences(language)) ?: return
        _state.update {
            it.copy(
                playback = video.toPlayback(),
                startPositionMs = positionMs.coerceAtLeast(0L),
                requestId = it.requestId + 1,
                audioChoice = language,
                error = null,
            )
        }
        val seriesId = current.series?.id ?: return
        viewModelScope.launch { source.rememberPreferredAudio(seriesId, language) }
    }

    /** Manual quality pick; keeps the current audio variant. */
    fun selectQuality(video: PlayableVideo, positionMs: Long) {
        _state.update {
            it.copy(
                playback = video.toPlayback(),
                startPositionMs = positionMs.coerceAtLeast(0L),
                requestId = it.requestId + 1,
            )
        }
        viewModelScope.launch {
            settingsRepository.edit { settings ->
                settings.copy(playerQualityMode = PlayerQualityMode.MANUAL, playerPreferredQuality = video.quality)
            }
        }
    }

    fun setSubtitleLanguage(language: String?) {
        _state.update { it.copy(subtitlesOff = false) }
        viewModelScope.launch {
            settingsRepository.edit { settings ->
                settings.copy(preferredSubtitleLanguage = language, autoSubtitleWhenForeign = language != null)
            }
        }
    }

    fun toggleSubtitles(enabled: Boolean) {
        _state.update { it.copy(subtitlesOff = !enabled) }
    }

    fun onProgress(positionMs: Long, durationMs: Long, force: Boolean = false) {
        val current = _state.value
        val episode = current.episode ?: return
        if (durationMs <= 0L) return
        if (!force && positionMs - lastSavedMs < PlaybackThresholds.PROGRESS_SAVE_INTERVAL_MS) return
        lastSavedMs = positionMs
        viewModelScope.launch {
            progressRepository.save(episode.seriesId, episode.id, positionMs, durationMs)
            if (!watchedRecorded && PlaybackThresholds.isWatched(positionMs, durationMs)) {
                watchedRecorded = true
                libraryRepository.markWatched(episode.id, true)
            }
        }
    }

    fun onStopped(positionMs: Long, durationMs: Long) {
        onProgress(positionMs, durationMs, force = true)
    }

    fun setSpeed(speed: Float) {
        viewModelScope.launch { settingsRepository.edit { it.copy(playerSpeed = speed) } }
    }

    private fun PlayableVideo.toPlayback() = Playback(
        url = url,
        headers = headers,
        subtitles = subtitles,
        quality = quality,
        local = false,
        markers = timestamps,
    )

    private fun Settings.toPreferences(audio: AudioLanguage?): VideoSelector.Preferences =
        VideoSelector.Preferences(
            audio = audio,
            manualQuality = playerQualityMode == PlayerQualityMode.MANUAL,
            preferredQuality = playerPreferredQuality,
        )

    private fun PreferredAudio.toLanguage(): AudioLanguage? = when (this) {
        PreferredAudio.SUB -> AudioLanguage.SUB
        PreferredAudio.DUB -> AudioLanguage.DUB
        else -> null
    }
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    episodeId: Long,
    onBack: () -> Unit,
    onPlayEpisode: (Long) -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }

    LaunchedEffect(episodeId) { viewModel.load(episodeId) }

    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val mediaCache = remember {
        SimpleCache(
            File(context.cacheDir, "media_cache"),
            LeastRecentlyUsedCacheEvictor(200L * 1024L * 1024L),
            StandaloneDatabaseProvider(context),
        )
    }
    DisposableEffect(mediaCache) { onDispose { mediaCache.release() } }

    val httpFactory = remember(viewModel) { OkHttpDataSource.Factory(viewModel.httpClient) }
    val exoPlayer = remember(mediaCache, httpFactory) {
        val upstream = DefaultDataSource.Factory(context, httpFactory)
        val cacheFactory = CacheDataSource.Factory()
            .setCache(mediaCache)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheFactory))
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30_000, 120_000, 1_000, 2_000)
                    .build(),
            )
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true,
                )
                setHandleAudioBecomingNoisy(true)
            }
    }

    var playbackError by remember { mutableStateOf<String?>(null) }
    var controlsVisible by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var qualityMenu by remember { mutableStateOf(false) }
    var subtitleMenu by remember { mutableStateOf(false) }
    var boosted by remember { mutableStateOf(false) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var volumeHint by remember { mutableFloatStateOf(0f) }
    var volumeHintVisible by remember { mutableStateOf(false) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    playbackError = null
                }
                if (playbackState == Player.STATE_ENDED) {
                    ended = true
                    viewModel.onStopped(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                playbackError = error.errorCodeName ?: error.message ?: "Playback failed"
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            viewModel.onStopped(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(state.requestId) {
        val ready = state.playback ?: return@LaunchedEffect
        httpFactory.setDefaultRequestProperties(ready.headers)
        exoPlayer.setMediaItem(ready.toMediaItem(), state.startPositionMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        ended = false
        playbackError = null
    }

    LaunchedEffect(state.settings.playerSpeed, boosted) {
        exoPlayer.setPlaybackSpeed(if (boosted) 2f else state.settings.playerSpeed)
    }

    LaunchedEffect(state.settings.preferredSubtitleLanguage, state.subtitlesOff, state.requestId) {
        val language = state.settings.preferredSubtitleLanguage
        val disabled = state.subtitlesOff || (language == null && !state.settings.autoSubtitleWhenForeign)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, disabled)
            .setSelectUndeterminedTextLanguage(!disabled && language == null)
            .apply { if (!disabled && language != null) setPreferredTextLanguage(language) }
            .build()
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            positionMs = exoPlayer.currentPosition
            if (durationMs <= 0L) durationMs = exoPlayer.duration.coerceAtLeast(0L)
            viewModel.onProgress(positionMs, durationMs)
            delay(1_000L)
        }
    }

    LaunchedEffect(controlsVisible, playing) {
        if (controlsVisible && playing) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(boosted) {
        if (boosted) {
            delay(4_000L)
            boosted = false
        }
    }

    LaunchedEffect(volumeHintVisible) {
        if (volumeHintVisible) {
            delay(900L)
            volumeHintVisible = false
        }
    }

    LaunchedEffect(ended, state.next) {
        val next = state.next
        if (ended && next != null) {
            var remaining = (PlaybackThresholds.NEXT_EPISODE_COUNTDOWN_MS / 1_000L).toInt()
            countdown = remaining
            while (remaining > 0) {
                delay(1_000L)
                remaining -= 1
                countdown = remaining
                if (countdown == null) return@LaunchedEffect
            }
            onPlayEpisode(next.id)
        } else if (!ended) {
            countdown = null
        }
    }

    BackHandler {
        viewModel.onStopped(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
        onBack()
    }

    val marker = remember(positionMs, state.playback) {
        state.playback?.markers?.firstOrNull { it.isIntro && positionMs in it.startMs until it.endMs }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            state.loading -> LoadingState(label = "Preparing video")
            state.error != null && state.playback == null -> ErrorState(
                message = state.error ?: "",
                onRetry = { if (state.retryable) viewModel.retry() else onBack() },
            )
            else -> {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                            subtitleView?.setStyle(
                                CaptionStyleCompat(
                                    Color.White,
                                    if (state.settings.subtitleBackground) Color.Black.copy(alpha = 0.55f) else Color.Transparent,
                                    Color.Transparent,
                                    CaptionStyleCompat.EDGE_TYPE_NONE,
                                    Color.White,
                                    null,
                                ),
                            )
                            subtitleView?.setFixedTextSize(
                                TypedValue.COMPLEX_UNIT_SP,
                                when (state.settings.subtitleSize) {
                                    SubtitleSize.SMALL -> 14f
                                    SubtitleSize.LARGE -> 22f
                                    else -> 18f
                                },
                            )
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                if (!locked) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(state.requestId) {
                                detectTapGestures(
                                    onTap = { controlsVisible = !controlsVisible },
                                    onDoubleTap = { offset ->
                                        val forward = offset.x > size.width / 2
                                        val step = if (forward) PlaybackThresholds.SEEK_STEP_MS else -PlaybackThresholds.SEEK_STEP_MS
                                        val target = (exoPlayer.currentPosition + step)
                                            .coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
                                        exoPlayer.seekTo(target)
                                    },
                                    onLongPress = { boosted = true },
                                )
                            },
                    )
                    EdgeSwipe(
                        alignment = Alignment.CenterStart,
                        onDelta = { fraction ->
                            val window = activity?.window
                            if (window != null) {
                                val current = window.attributes.screenBrightness
                                    .takeIf { it >= 0f } ?: 0.5f
                                window.attributes = window.attributes.apply {
                                    screenBrightness = (current + fraction).coerceIn(0.05f, 1f)
                                }
                                volumeHint = (current + fraction).coerceIn(0f, 1f)
                                volumeHintVisible = true
                            }
                        },
                    )
                    EdgeSwipe(
                        alignment = Alignment.CenterEnd,
                        onDelta = { fraction ->
                            val manager = audioManager ?: return@EdgeSwipe
                            val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            val next = (current + fraction * max).toInt().coerceIn(0, max)
                            manager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                            volumeHint = if (max > 0) next.toFloat() / max else 0f
                            volumeHintVisible = true
                        },
                    )
                }

                if (volumeHintVisible) {
                    Text(
                        text = "${(volumeHint * 100).toInt()}%",
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 24.dp)
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                if (marker != null) {
                    Button(
                        onClick = { exoPlayer.seekTo(marker.endMs) },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
                    ) { Text("Skip ${marker.name}") }
                }

                if (playbackError != null) {
                    Text(
                        text = playbackError ?: "",
                        color = Color(0xFFFFD8A8),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 64.dp),
                    )
                }

                if (locked) {
                    IconButton(
                        onClick = { locked = false },
                        modifier = Modifier.align(Alignment.CenterEnd).padding(16.dp),
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = "Unlock controls", tint = Color.White)
                    }
                }

                if (controlsVisible && !locked) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                viewModel.onStopped(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
                                onBack()
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(state.series?.title.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium)
                                Text(state.episode?.name.orEmpty(), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { locked = true; controlsVisible = false }) {
                                Icon(Icons.Default.LockOpen, contentDescription = "Lock controls", tint = Color.White)
                            }
                            if (activity != null) {
                                IconButton(onClick = { activity.enterPictureInPictureMode() }) {
                                    Icon(Icons.Default.PictureInPicture, contentDescription = "Picture in picture", tint = Color.White)
                                }
                            }
                            TextButton(onClick = { speedMenu = true }) {
                                Text("${if (boosted) 2f else state.settings.playerSpeed}x", color = Color.White)
                            }
                        }
                        if (state.availableAudio.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                state.availableAudio.forEach { language ->
                                    TextButton(onClick = {
                                        viewModel.selectVariant(language, exoPlayer.currentPosition)
                                    }) {
                                        Text(
                                            text = language.label(),
                                            color = if (language == state.audioChoice) MaterialTheme.colorScheme.primary else Color.White,
                                        )
                                    }
                                }
                            }
                        }
                        if (state.playback?.cleartext == true) {
                            Text(
                                "This stream is plain http. Anyone on your network could see it.",
                                color = Color(0xFFFFD8A8),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (countdown != null && state.next != null) {
                            Column(
                                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("Next episode in ${countdown}s", color = Color.White)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { countdown = null }) { Text("Cancel") }
                                    Button(onClick = { state.next?.let { onPlayEpisode(it.id) } }) { Text("Play now") }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(formatDuration(positionMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                                onValueChange = { fraction ->
                                    if (durationMs > 0L) exoPlayer.seekTo((fraction * durationMs).toLong())
                                },
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            )
                            Text(formatDuration(durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = {
                                exoPlayer.seekTo((positionMs - PlaybackThresholds.SEEK_STEP_MS).coerceAtLeast(0L))
                            }) { Text("-10s", color = Color.White) }
                            IconButton(onClick = { if (playing) exoPlayer.pause() else exoPlayer.play() }) {
                                Icon(
                                    if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (playing) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                            TextButton(onClick = { exoPlayer.seekTo(positionMs + PlaybackThresholds.SEEK_STEP_MS) }) {
                                Text("+10s", color = Color.White)
                            }
                            if (state.videos.size > 1) {
                                TextButton(onClick = { qualityMenu = true }) {
                                    Text(state.playback?.quality ?: "Auto", color = Color.White)
                                }
                            }
                            TextButton(onClick = { subtitleMenu = true }) {
                                Text("CC", color = Color.White)
                            }
                            if (state.next != null) {
                                IconButton(onClick = { state.next?.let { onPlayEpisode(it.id) } }) {
                                    Icon(Icons.Default.SkipNext, contentDescription = "Next episode", tint = Color.White)
                                }
                            }
                        }
                    }
                }

                DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                        DropdownMenuItem(
                            text = { Text("${speed}x") },
                            onClick = { speedMenu = false; viewModel.setSpeed(speed) },
                        )
                    }
                }
                DropdownMenu(expanded = qualityMenu, onDismissRequest = { qualityMenu = false }) {
                    state.videos.forEach { video ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (video.audio.language == AudioLanguage.UNKNOWN) video.quality
                                    else "${video.quality} · ${video.audio.language.label()}",
                                )
                            },
                            onClick = {
                                qualityMenu = false
                                viewModel.selectQuality(video, exoPlayer.currentPosition)
                            },
                        )
                    }
                }
                DropdownMenu(expanded = subtitleMenu, onDismissRequest = { subtitleMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Off") },
                        onClick = { subtitleMenu = false; viewModel.toggleSubtitles(false) },
                    )
                    state.playback?.subtitles?.forEach { subtitle ->
                        DropdownMenuItem(
                            text = { Text(subtitle.label) },
                            onClick = { subtitleMenu = false; viewModel.setSubtitleLanguage(subtitle.lang) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EdgeSwipe(alignment: Alignment, onDelta: (Float) -> Unit) {
    Box(
        Modifier
            .fillMaxHeight()
            .width(40.dp)
            .align(alignment)
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    onDelta(-dragAmount / 400f)
                }
            },
    )
}

private val SkipMarker.isIntro: Boolean
    get() = kind.contains("opening", true) || kind.contains("intro", true) || name.contains("intro", true)

private fun AudioLanguage.label(): String = when (this) {
    AudioLanguage.SUB -> "Sub"
    AudioLanguage.DUB -> "Dub"
    AudioLanguage.RAW -> "Raw"
    AudioLanguage.UNKNOWN -> "Unknown"
}

private fun Playback.toMediaItem(): MediaItem {
    val builder = MediaItem.Builder().setUri(Uri.parse(url))
    if (subtitles.isNotEmpty()) {
        builder.setSubtitleConfigurations(
            subtitles.map { subtitle ->
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.url))
                    .setMimeType(mimeTypeFor(subtitle.url))
                    .setLanguage(subtitle.lang)
                    .setLabel(subtitle.label)
                    .setSelectionFlags(if (subtitle.embedded) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            },
        )
    }
    return builder.build()
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

private fun mimeTypeFor(url: String): String = when {
    url.endsWith(".vtt", true) -> "text/vtt"
    url.endsWith(".srt", true) -> "application/x-subrip"
    url.endsWith(".ssa", true) || url.endsWith(".ass", true) -> "text/x-ssa"
    else -> "text/vtt"
}
