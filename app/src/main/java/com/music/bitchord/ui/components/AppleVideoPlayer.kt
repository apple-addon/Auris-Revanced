package com.music.bitchord.ui.components

import androidx.compose.foundation.systemGestureExclusion
import com.music.bitchord.ui.videoKeyHeld
import com.music.bitchord.R
import com.music.bitchord.data.apple.KeptChoices
import com.music.bitchord.data.apple.PictureSizes
import com.music.bitchord.data.apple.SoundFormat
import com.music.bitchord.data.apple.languageName
import com.music.bitchord.data.apple.yoursFirst
import com.music.bitchord.ui.plainWords
import com.music.bitchord.ui.player.PlaybackDirection
import com.music.bitchord.ui.uiText
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.provider.Settings
import android.view.Gravity
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.SubtitleView
import com.music.bitchord.data.apple.AppleTvPlayback
import com.music.bitchord.ui.player.SwipeLevelIndicator
import com.music.bitchord.ui.player.SwipeLevelKind
import com.music.bitchord.ui.player.VolumeSteps
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** How the picture fills the screen. */
private enum class VideoFit(val label: String, val mode: Int) {
    FIT("Fit to screen", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom to fill", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL),
}

private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
/** Starting bandwidth guess for video: enough for Apple's 4K rungs. */
private const val INITIAL_BITRATE_ESTIMATE = 30_000_000L
private const val KEY_LANDSCAPE_BRIGHTNESS = "landscape_brightness"
private const val KEY_PORTRAIT_BRIGHTNESS = "portrait_brightness"
/** The skip step, from Settings > Playback > Skip buttons (10 s by default). */
private val SEEK_STEP_MS: Long get() = com.music.bitchord.data.settings.AppSettings.seekStepSeconds.value * 1000L
private const val CONTROLS_HIDE_MS = 3_500L

/** So long an open menu keeps the next size at the film's side; it is taken from where it is after that. */
private const val MENU_FOLLOWED_MS = 20_000L

/** From the middle of the Play button to the middle of a ten-second one: half of 72, the gap of 36, half of 54. */
private const val TEN_FROM_MIDDLE = 99

/** A title that fails is tried again by itself at most this often. */
private const val TRY_AGAIN_MS = 60_000L

/** Whether it was the sound that failed, and Dolby's. */
private fun PlaybackException.isDolbySound(): Boolean {
    val format = (this as? androidx.media3.exoplayer.ExoPlaybackException)?.rendererFormat ?: return false
    return format.sampleMimeType in setOf(
        androidx.media3.common.MimeTypes.AUDIO_E_AC3_JOC, androidx.media3.common.MimeTypes.AUDIO_E_AC3, androidx.media3.common.MimeTypes.AUDIO_AC3,
    )
}

/** The same language in stereo; false when there is none. */
private fun ExoPlayer.toStereo(): Boolean {
    val sounds = currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val language = sounds.firstOrNull { it.isSelected }?.getTrackFormat(0)?.language
    val plain = sounds.firstOrNull { !it.isSelected && it.getTrackFormat(0).run { channelCount == 2 && this.language == language } } ?: return false
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setOverrideForType(TrackSelectionOverride(plain.mediaTrackGroup, 0))
        .build()
    return true
}

/**
 * To [target]: exactly, within what is loaded already; further away to the beginning of the nearest piece (4 to 6 s
 * long). To the exact second everything from the beginning of its piece had to be fetched and decoded first, in 4K 1 to
 * 3 s in front of a still picture.
 */
private fun ExoPlayer.jumpTo(target: Long) {
    com.music.bitchord.perf.Marks.say("video: jump")
    if (target in currentPosition..bufferedPosition) return seekTo(target)
    setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
    seekTo(target)
    setSeekParameters(null)
}

/** What the lightest picture in the list needs of the line, in bits a second; null while the list is not there. */
private fun Player.lightestNeeds(): Long? = currentTracks.groups
    .firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
    ?.let { group -> (0 until group.length).filter { group.isTrackSupported(it) }.map { group.getTrackFormat(it) } }
    ?.mapNotNull { com.music.bitchord.data.apple.LineWatch.needs(it.averageBitrate, it.peakBitrate) }
    ?.minOrNull()
private const val MIN_WINDOW_BRIGHTNESS = 0.02f

/** One choosable track inside a Media3 track group. */
private data class TrackChoice(val label: String, val group: Tracks.Group, val index: Int, val selected: Boolean)

/**
 * The full-screen player for Apple TV titles, music films and music videos.
 *
 * Plays the addon's HLS (and clear MP4 for Video Extras) through Media3 with
 * the phone's own Widevine CDM, as before; everything else is the player a
 * viewer expects: the picture at its real aspect (fit / zoom / stretch, or a
 * pinch), full-screen landscape and a rotate button, double-tap and +-10 s
 * seeking, brightness (left) and volume (right) swipes, quality, speed, audio
 * language and subtitles, and a touch lock.
 */
@Composable
fun AppleHlsVideoPlayer(
    playback: AppleTvPlayback,
    title: String,
    subtitle: String,
    errorTitle: String = title,
    onDismiss: () -> Unit,
    /** Close for good (the error screen's Close); [onDismiss] only steps down. */
    onClose: () -> Unit = onDismiss,
    /** The performer, for the player and the mini bar once stepped down. */
    artist: String = "",
    /**
     * Called when the licence server refuses a key (Apple's HD policy); true
     * if the title is being reopened at a lower quality instead.
     */
    onLicenceRefused: (() -> Boolean)? = null,
    /** The line does not carry the lightest picture there is: the title is reopened lighter from this position. */
    onTooHeavy: ((Long) -> Unit)? = null,
    /** The same title in another list: a picture format (null: as it is) and a size ("": Auto); null when it cannot be had. */
    onOther: (suspend (format: String?, size: String) -> AppleTvPlayback?)? = null,
    /** What [onOther] brought has taken over. */
    onChanged: (AppleTvPlayback) -> Unit = {},
    /** Opens the videos that go with this one; a music video only. */
    onMore: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val key = filmKey(playback, title)
    val opened = remember(key) {
        VideoSession.obtain(
            key = key,
            title = title,
            artist = artist,
            artworkUrl = playback.artworkURL,
            durationMs = playback.durationMs,
        ) { buildVideoPlayer(context, playback, title) }
    }
    // Another one takes over when the viewer changes the picture, see [changeFilm].
    val running by VideoSession.active.collectAsState()
    val player = running?.takeIf { it.key == key }?.player ?: opened

    // Read from the player: back from the mini bar or the player screen, it
    // is already running and will not announce its size or tracks again.
    var playing by remember { mutableStateOf(player.playWhenReady) }
    var buffering by remember { mutableStateOf(player.playbackState != Player.STATE_READY) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var buffered by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var videoSize by remember { mutableStateOf(player.videoSize) }
    var tracks by remember { mutableStateOf(player.currentTracks) }
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    var fit by remember { mutableStateOf(VideoFit.FIT) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<String?>(null) }
    /** The page the menu was opened with. */
    var menuRoot by remember { mutableStateOf("main") }
    // A short label in the middle of the screen: "Zoom to fill", "1.5x", ...
    var flash by remember { mutableStateOf<String?>(null) }
    var flashTick by remember { mutableIntStateOf(0) }
    fun showFlash(text: String) { flash = text; flashTick++ }
    // What the picture is being changed to, until it is: the film plays on meanwhile.
    val changes = rememberCoroutineScope()
    var changing by remember { mutableStateOf<FilmWish?>(null) }
    var changingFormat by remember { mutableStateOf<String?>(null) }
    var changeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // The next size, ready behind the film while the menu is open.
    var waiting by remember { mutableStateOf<FilmInWaiting?>(null) }
    fun change(wish: FilmWish, said: String, format: String? = null, ask: (suspend () -> AppleTvPlayback?)? = null, undo: () -> Unit = {}) {
        changeJob?.cancel()
        changing = wish
        changingFormat = format
        changeJob = changes.launch {
            val me = coroutineContext[kotlinx.coroutines.Job]
            try {
                val next = if (ask == null) playback else ask()
                val one = waiting?.takeIf { it.playback.manifestURL == next?.manifestURL && it.failed == null }
                if (one != null) waiting = null
                if (next != null && changeFilm(context, next, title, wish, one)) {
                    if (ask != null) onChanged(next)
                    showFlash(said)
                } else {
                    undo()
                    showFlash(uiText(context, "Not changed. It plays on as it was."))
                }
            } finally {
                if (changeJob === me) {
                    changing = null
                    changingFormat = null
                }
            }
        }
    }
    // Double-tap seeking: which side, and how far so far.
    var seekSide by remember { mutableIntStateOf(0) }
    var seekTick by remember { mutableIntStateOf(0) }
    // Swipe levels shown while a swipe is under way.
    var swipeLevel by remember { mutableStateOf<Pair<Boolean, Float>?>(null) }

    val subtitleView = remember {
        SubtitleView(context).apply {
            setUserDefaultStyle()
            setUserDefaultTextSize()
            setBottomPaddingFraction(0.08f)
        }
    }

    // When another sound was chosen: how long the picture stood for it.
    var soundAskedAt by remember { mutableLongStateOf(0L) }
    DisposableEffect(player) {
        // One that took over has announced all of this already.
        tracks = player.currentTracks
        videoSize = player.videoSize
        playing = player.isPlaying
        buffering = player.playbackState == Player.STATE_BUFFERING
        var triedAgainAt = -TRY_AGAIN_MS
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val drm = error.errorCode in PlaybackException.ERROR_CODE_DRM_UNSPECIFIED..PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED
                com.music.bitchord.perf.Marks.say("video: failed, ${error.errorCodeName}")
                if (com.music.bitchord.perf.Marks.asked("AppixTrace")) {
                    generateSequence(error.cause) { it.cause }.take(4).forEach { why ->
                        val at = why.stackTrace.take(14).joinToString(" < ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
                        com.music.bitchord.perf.Marks.say("video: because ${why.javaClass.name}: ${why.message?.take(160)} at $at")
                    }
                }
                // Kept back for a while, not refused at this quality: a lower one would get the same answer.
                if (drm && error.videoKeyHeld() == null && onLicenceRefused?.invoke() == true) return
                // Dolby sound the phone names and cannot play after all: on in stereo.
                if (error.isDolbySound() && player.toStereo()) {
                    com.music.bitchord.perf.Marks.say("video: on in stereo, ${error.errorCodeName}")
                    return player.prepare()
                }
                // Anything that is neither a refusal nor the server's answer is tried once more before it is said.
                val now = android.os.SystemClock.elapsedRealtime()
                // "Unspecified" is our own reading of the film's lists and pieces that failed, not an answer.
                val answered = error.errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED + 1..2999
                if (!drm && !answered && now - triedAgainAt > TRY_AGAIN_MS) {
                    triedAgainAt = now
                    com.music.bitchord.perf.Marks.say("video: once more, ${error.errorCodeName}")
                    return player.prepare()
                }
                playbackError = error.plainWords(R.string.ui_this_title_could_not_be_played)
            }
            override fun onVideoSizeChanged(size: VideoSize) { videoSize = size }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                com.music.bitchord.perf.Marks.say("video: ${if (playWhenReady) "goes on" else "paused"}, reason $reason")
            }
            private var stoodFrom = 0L
            override fun onPlaybackStateChanged(playbackState: Int) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (playbackState == Player.STATE_BUFFERING) stoodFrom = now
                if (playbackState != Player.STATE_READY || stoodFrom == 0L) return
                com.music.bitchord.perf.Marks.say("video: stood ${now - stoodFrom} ms, now ${player.bufferedPosition - player.currentPosition} ms ahead")
                stoodFrom = 0L
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying || soundAskedAt == 0L) return
                com.music.bitchord.perf.Marks.say("video: other sound after ${android.os.SystemClock.elapsedRealtime() - soundAskedAt} ms")
                soundAskedAt = 0L
            }
            override fun onTracksChanged(value: Tracks) { tracks = value }
            override fun onCues(cueGroup: CueGroup) { subtitleView.setCues(cueGroup.cues) }
            override fun onRenderedFirstFrame() {
                com.music.bitchord.data.TrackLog.d("BitChord", "TIMING video first frame")
                com.music.bitchord.perf.Marks.say("video: first picture")
            }
        }
        player.addListener(listener)
        onDispose {
            // Not released: the video goes on in the player and the mini bar
            // (VideoSession owns it and releases it when it really ends).
            player.removeListener(listener)
        }
    }
    LaunchedEffect(player) {
        while (isActive) {
            if (!scrubbing) position = player.currentPosition.coerceAtLeast(0L)
            buffered = player.bufferedPosition.coerceAtLeast(0L)
            duration = player.duration.takeIf { it > 0L } ?: (playback.durationMs.takeIf { it > 0 } ?: 0L)
            playing = player.isPlaying
            buffering = player.playbackState == Player.STATE_BUFFERING
            delay(250)
        }
    }

    var qualityPicked by remember(title) { mutableStateOf(false) }
    if (onTooHeavy != null) {
        LaunchedEffect(player) {
            val watch = com.music.bitchord.data.apple.LineWatch(com.music.bitchord.perf.Marks.asked("AppixStands"))
            while (isActive) {
                delay(500)
                val meter = VideoSession.meter ?: continue
                val brings = watch.look(
                    waits = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady && !qualityPicked &&
                        com.music.bitchord.data.settings.AppSettings.networkUp.value,
                    now = android.os.SystemClock.elapsedRealtime(),
                    bytes = meter.bytes.get(),
                    asked = meter.asked.get(),
                    needs = player.lightestNeeds(),
                ) ?: continue
                com.music.bitchord.perf.Marks.say("video: stands, the line brings ${brings / 1000} kbit/s")
                com.music.bitchord.data.apple.VideoLine.measured(brings.coerceAtLeast(1L))
                onTooHeavy(player.currentPosition.coerceAtLeast(0L))
                break
            }
        }
    }

    // A title that failed has nothing to step down to: Back closes it.
    androidx.activity.compose.BackHandler { if (playbackError != null) onClose() else onDismiss() }

    // ---- Window: immersive, awake, brightness; activity: orientation ------
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    KeepScreenOn(running = playbackError == null && (playing || buffering && player.playWhenReady))
    DisposableEffect(window, view) {
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    // Back to the phone's own setting, whatever the rotate button left: the
    // app never holds an orientation of its own (see the manifest). Only when it
    // closes: turning rebuilds the window, and its old copy took the turn back while
    // going (S24, 2026-12-25).
    DisposableEffect(activity) {
        onDispose {
            if (activity?.isChangingConfigurations != true) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    // No turn on its own: the screen stays as the phone holds it until the
    // rotate button asks for the other one. A fixed orientation, not a
    // SENSOR_ one: those follow the sensor even with the phone's rotation
    // locked, which looked like the app switching auto-rotate on. The
    // phone's own setting is back the moment the player closes (above).
    fun rotate() {
        activity?.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }

    // Paused with the app, not left playing behind another one. Turning is not leaving.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && activity?.isChangingConfigurations != true) player.pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // ---- Brightness and volume -------------------------------------------
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    // The player's step count (Audio settings > Advanced > Volume steps).
    val volumeSteps = remember { VolumeSteps.effective(maxVolume) }
    var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVolume.toFloat()) }
    var mutedFrom by remember { mutableFloatStateOf(-1f) }
    fun setVolume(level: Float) {
        volume = VolumeSteps.snap(level, volumeSteps)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volume * maxVolume).roundToInt(), 0)
    }
    // Brightness: upright and sideways each keep the level last set there, for
    // next time; one where it was never set follows the system's own brightness.
    val brightnessPrefs = remember { context.getSharedPreferences("video_player", Context.MODE_PRIVATE) }
    fun systemBrightness(): Float =
        (Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
            .let { ((it - MIN_WINDOW_BRIGHTNESS) / (1f - MIN_WINDOW_BRIGHTNESS)).coerceIn(0f, 1f) }
    var brightness by remember { mutableFloatStateOf(systemBrightness()) }
    fun applyWindowBrightness(level: Float?) {
        // 0 % is the dimmest readable screen, never a black one: a window
        // brightness of 0 switches some panels' backlight off.
        val applied = level?.let { MIN_WINDOW_BRIGHTNESS + (1f - MIN_WINDOW_BRIGHTNESS) * it }
            ?: android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = applied } }
    }
    fun setBrightness(level: Float) {
        brightness = level.coerceIn(0f, 1f)
        applyWindowBrightness(brightness)
        brightnessPrefs.edit().putFloat(if (landscape) KEY_LANDSCAPE_BRIGHTNESS else KEY_PORTRAIT_BRIGHTNESS, brightness).apply()
    }
    LaunchedEffect(landscape, window) {
        val saved = brightnessPrefs.getFloat(if (landscape) KEY_LANDSCAPE_BRIGHTNESS else KEY_PORTRAIT_BRIGHTNESS, -1f)
        if (saved >= 0f) {
            brightness = saved
            applyWindowBrightness(saved)
        } else {
            brightness = systemBrightness()
            applyWindowBrightness(null)
        }
    }

    // Leaving the player gives the phone its own brightness back; a turn of the
    // screen rebuilds the window and is not leaving it.
    DisposableEffect(window) {
        onDispose {
            if (activity?.isChangingConfigurations != true) {
                window?.let { w ->
                    w.attributes = w.attributes.apply {
                        screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                }
            }
        }
    }

    // The size and the kind of sound chosen in one title hold for the next ones, set once per title: its own size, else
    // the next smaller one. Not over a choice made in this title, which is still there when the page comes back.
    val kept = remember { KeptChoices(brightnessPrefs) }
    var keptFor by remember { mutableStateOf("") }
    LaunchedEffect(tracks) {
        val item = player.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()
        if (item.isEmpty() || item == keptFor || tracks.groups.isEmpty()) return@LaunchedEffect
        keptFor = item
        val chosen = player.trackSelectionParameters.overrides.values.map { it.type }
        val pictures = tracks.pictures()
        val size = kept.size.takeIf { it.isNotEmpty() && playback.light == 0 && C.TRACK_TYPE_VIDEO !in chosen }
            ?.let { PictureSizes.nearest(pictures.map { p -> p.size }, it) }?.let(pictures::only)
        val sounds = tracks.sounds("")
        val now = sounds.firstOrNull { it.selected }
        val sound = kept.sound?.takeIf { now != null && C.TRACK_TYPE_AUDIO !in chosen }
            ?.let { sounds.take(now!!.name, it) }?.takeIf { it.format != now!!.format }?.override
        if (size == null && sound == null) return@LaunchedEffect
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .apply { listOfNotNull(size, sound).forEach(::setOverrideForType) }
            .build()
    }

    // ---- Controls auto-hide, flash labels, double-tap seek reset ---------
    LaunchedEffect(controlsVisible, interaction, playing, menu, scrubbing) {
        if (controlsVisible && playing && menu == null && !scrubbing) {
            delay(CONTROLS_HIDE_MS)
            controlsVisible = false
        }
    }
    LaunchedEffect(flashTick) { if (flash != null) { delay(if (flash.orEmpty().length > 24) 2_800 else 900); flash = null } }
    LaunchedEffect(seekTick) { if (seekSide != 0) { delay(750); seekSide = 0 } }

    // overlay = the double tap's own feedback. The ±10 buttons skip it: Apple's
    // only one for a press is the button's own arrow turning.
    fun seekBy(side: Int, overlay: Boolean = true) {
        val target = (player.currentPosition + side * SEEK_STEP_MS).coerceIn(0L, duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        player.jumpTo(target)
        position = target
        if (!overlay) return
        seekSide = side
        seekTick++
    }

    val currentLocked = rememberUpdatedState(locked)
    val currentVolume = rememberUpdatedState(volume)
    val currentBrightness = rememberUpdatedState(brightness)

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {

        VideoSurface(
            player = player,
            videoSize = videoSize,
            resizeMode = fit.mode,
            subtitleView = subtitleView,
            modifier = Modifier.fillMaxSize(),
        )
        val trip = rememberStillTrip()
        StillPicture({ trip.value }) {
            // Where the picture stands on a full screen: whole, in the middle.
            val shape = videoSize.takeIf { it.width > 0 && it.height > 0 }?.let { it.width * it.pixelWidthHeightRatio / it.height } ?: (16f / 9f)
            val wide = minOf(constraints.maxWidth.toFloat(), constraints.maxHeight * shape)
            val high = wide / shape
            androidx.compose.ui.geometry.Rect(
                androidx.compose.ui.geometry.Offset((constraints.maxWidth - wide) / 2f, (constraints.maxHeight - high) / 2f),
                androidx.compose.ui.geometry.Size(wide, high),
            )
        }

        // Gestures: taps and double taps, then swipes and pinches.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(player) {
                    detectTapGestures(
                        onTap = { offset ->
                            val side = if (offset.x < size.width / 3f) -1 else if (offset.x > size.width * 2f / 3f) 1 else 0
                            when {
                                // Taps after a double tap keep seeking that way.
                                !currentLocked.value && seekSide != 0 && side == seekSide -> seekBy(side)
                                else -> { controlsVisible = !controlsVisible; interaction++ }
                            }
                        },
                        onDoubleTap = { offset ->
                            if (currentLocked.value) return@detectTapGestures
                            when {
                                offset.x < size.width / 3f -> seekBy(-1)
                                offset.x > size.width * 2f / 3f -> seekBy(1)
                                else -> if (player.isPlaying) player.pause() else player.play()
                            }
                        },
                    )
                }
                .pointerInput(player) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentLocked.value) return@awaitEachGesture
                        val leftSide = down.position.x < size.width / 2f
                        val startLevel = if (leftSide) currentBrightness.value else currentVolume.value
                        var mode = 0 // 0 undecided, 1 swipe, 2 pinch
                        var zoom = 1f
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                mode = 2
                                zoom *= event.calculateZoom()
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            if (mode == 2) continue
                            val change = pressed.first()
                            val dx = change.position.x - down.position.x
                            val dy = change.position.y - down.position.y
                            if (mode == 0 && abs(dy) > viewConfiguration.touchSlop && abs(dy) > abs(dx) * 1.4f) {
                                mode = 1
                            }
                            if (mode == 1) {
                                // A full-height swipe goes end to end.
                                val level = (startLevel - dy / (size.height * 0.7f)).coerceIn(0f, 1f)
                                if (leftSide) setBrightness(level) else setVolume(level)
                                swipeLevel = leftSide to if (leftSide) level else VolumeSteps.snap(level, volumeSteps)
                                change.consume()
                            }
                        }
                        swipeLevel = null
                        if (mode == 2) {
                            val next = when {
                                zoom > 1.08f -> VideoFit.ZOOM
                                zoom < 0.92f -> VideoFit.FIT
                                else -> null
                            }
                            if (next != null && next != fit) { fit = next; showFlash(next.label) }
                        }
                    }
                },
        )

        // The ring for a change of the picture only when it takes its time: most are there before one would see it.
        var changeTakesLong by remember { mutableStateOf(false) }
        LaunchedEffect(changing != null) {
            changeTakesLong = false
            if (changing != null) {
                delay(1_000)
                changeTakesLong = true
            }
        }
        if ((buffering || changeTakesLong) && playbackError == null) {
            VideoRing(Modifier.align(Alignment.Center))
        }

        // Double-tap seek with the buttons away: the ten-second button of that side shows at its own place, turns its arrow
        // once a tap and goes. Nothing else lights up (the user, 2026-12-30). With the buttons there, theirs turns.
        if (seekSide != 0 && !controlsVisible) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                val turn = remember(seekSide) { androidx.compose.animation.core.Animatable(0f) }
                LaunchedEffect(seekTick) { turn.animateTo(turn.value + 360f * seekSide, androidx.compose.animation.core.tween(500)) }
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .absoluteOffset(x = (TEN_FROM_MIDDLE * seekSide).dp)
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    SeekTenFace(forward = seekSide > 0, size = 54, iconFraction = 0.58f, turn = { turn.value })
                }
            }
        }

        swipeLevel?.let { (bright, level) ->
            SwipeLevelIndicator(
                kind = if (bright) SwipeLevelKind.BRIGHTNESS else SwipeLevelKind.VOLUME,
                level = level,
                steps = if (bright) 0 else volumeSteps,
                modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 14.dp),
            )
        }
        flash?.let { text ->
            Text(
                uiText(text),
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }

        // Locked: only the unlock button, shown while the controls would be.
        if (locked) {
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.CenterStart).safeDrawingPadding().padding(16.dp),
            ) {
                RoundButton(Icons.Rounded.Lock, uiText("Unlock"), size = 52) {
                    locked = false
                    controlsVisible = true
                    interaction++
                    showFlash(uiText(context, "Unlocked"))
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !locked && playbackError == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f)).safeDrawingPadding()) {
                // Top: back, title, captions, settings.
                Row(
                    Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { if (playbackError != null) onClose() else onDismiss() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = uiText("Close"), tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (subtitle.isNotBlank()) {
                            Text(subtitle, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    val textOn = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected && !it.getTrackFormat(0).isForced() }
                    if (tracks.groups.any { it.type == C.TRACK_TYPE_TEXT }) {
                        IconButton(onClick = { menuRoot = "subs"; menu = menuRoot; interaction++ }) {
                            Icon(
                                if (textOn) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                                contentDescription = uiText("Subtitles"),
                                tint = Color.White,
                            )
                        }
                    }
                    onMore?.let { more ->
                        IconButton(onClick = more) {
                            Icon(Icons.Rounded.VideoLibrary, contentDescription = uiText("More videos"), tint = Color.White)
                        }
                    }
                    IconButton(onClick = { menuRoot = "main"; menu = menuRoot; interaction++ }) {
                        Icon(Icons.Rounded.Settings, contentDescription = uiText("Settings"), tint = Color.White)
                    }
                }

                // Middle: back 10, play/pause, forward 10.
                PlaybackDirection {
                    Row(
                        Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(36.dp),
                    ) {
                        SeekTenButton(forward = false, size = 54, taps = if (seekSide < 0) seekTick else 0) { seekBy(-1, overlay = false); interaction++ }
                        val ended = player.playbackState == Player.STATE_ENDED
                        // Where the ring turns there is no button to read under it.
                        val rings = buffering && player.playWhenReady && !ended
                        RoundButton(
                            if (rings) null else when { ended -> Icons.Rounded.Replay; playing -> Icons.Rounded.Pause; else -> Icons.Rounded.PlayArrow },
                            if (playing || rings) uiText("Pause") else uiText("Play"),
                            size = 72,
                        ) {
                            when {
                                ended -> { player.seekTo(0L); player.play() }
                                player.isPlaying || rings -> player.pause()
                                else -> player.play()
                            }
                            interaction++
                        }
                        SeekTenButton(forward = true, size = 54, taps = if (seekSide > 0) seekTick else 0) { seekBy(1, overlay = false); interaction++ }
                    }
                }

                // Bottom: seek bar, times, and the tools row.
                Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 6.dp)) {
                    PlaybackDirection {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(videoTime(position), color = Color.White, fontSize = 12.sp)
                            Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                                // What is buffered, under the slider's own track.
                                Box(
                                    Modifier
                                        .fillMaxWidth(if (duration > 0) (buffered.toFloat() / duration).coerceIn(0f, 1f) else 0f)
                                        .height(4.dp)
                                        .align(Alignment.CenterStart)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color.White.copy(alpha = 0.45f)),
                                )
                                Slider(
                                    modifier = Modifier.systemGestureExclusion(),
                                    value = if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                                    onValueChange = { f ->
                                        scrubbing = true
                                        if (duration > 0L) position = (f * duration).toLong()
                                    },
                                    onValueChangeFinished = {
                                        if (duration > 0L) player.jumpTo(position)
                                        scrubbing = false
                                        interaction++
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = Color.White,
                                        activeTrackColor = Color.White,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                                    ),
                                )
                            }
                            Text(
                                if (duration > 0L) "-" + videoTime(duration - position) else "--:--",
                                color = Color.White,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ToolButton(Icons.Rounded.LockOpen, uiText("Lock")) {
                            locked = true
                            menu = null
                            showFlash(uiText(context, "Screen locked"))
                        }
                        ToolButton(if (volume <= 0f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp, uiText("Volume")) {
                            if (volume > 0f) {
                                mutedFrom = volume
                                setVolume(0f)
                                showFlash(uiText(context, "Muted"))
                            } else {
                                setVolume(if (mutedFrom > 0f) mutedFrom else 0.5f)
                                showFlash(uiText(context, "Volume %1\$d%%", (volume * 100).roundToInt()))
                            }
                            interaction++
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { menuRoot = "speed"; menu = menuRoot; interaction++ }) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(speedLabel(speed), color = Color.White, fontSize = 13.sp)
                        }
                        ToolButton(Icons.Rounded.AspectRatio, uiText("Aspect ratio")) {
                            fit = VideoFit.entries[(fit.ordinal + 1) % VideoFit.entries.size]
                            showFlash(fit.label)
                            interaction++
                        }
                        ToolButton(Icons.Rounded.ScreenRotation, uiText("Rotate")) { rotate(); interaction++ }
                    }
                }
            }
        }

        playbackError?.let { message ->
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)).padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(errorTitle, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(message, color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp)
                    Spacer(Modifier.height(18.dp))
                    Row {
                        TextButton(onClick = {
                            playbackError = null
                            player.prepare()
                            player.play()
                        }) { Text(uiText("Retry"), color = Color.White) }
                        TextButton(onClick = onClose) { Text(uiText("Close"), color = Color.White) }
                    }
                }
            }
        }

        menu?.let { page ->
            // Back goes one step: out of a page of the menu to its first one, then out of the menu; not out of the film.
            androidx.activity.compose.BackHandler { menu = menuRoot.takeIf { it != page } }
            // What plays now, looked at every second while the menu is open.
            var look by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) {
                while (isActive) {
                    delay(1_000)
                    look++
                }
            }
            val film = onOther != null &&
                (playback.licenseURL.isNotBlank() || playback.keysURL.isNotBlank() || playback.keys.isNotEmpty())
            val pictures = remember(tracks) { tracks.pictures() }
            val sizes = remember(pictures, film) { PictureSizes.offered(pictures.map { it.size }, playback.sizes, film) }
            val fixed = remember(look, tracks) {
                player.trackSelectionParameters.overrides.values.firstOrNull { it.type == C.TRACK_TYPE_VIDEO }
                    ?.let { o -> pictures.filter { it.group.mediaTrackGroup == o.mediaTrackGroup && it.index in o.trackIndices } }
                    .orEmpty()
            }
            val shown = remember(look, tracks) {
                player.videoFormat?.let { f -> pictures.firstOrNull { it.bitrate == f.bitrate && it.size == PictureSizes.of(f.width, f.height) } }
            }
            // What a tap may need is there before it: the next list of pictures, playing along unseen as long as the menu is
            // open, and the other formats of this sound.
            LaunchedEffect(sizes, playback, player) {
                if (!film) return@LaunchedEffect
                val here = pictures.map { it.size }
                val size = (if (playback.most > 0) "" else sizes.firstOrNull { it !in here }) ?: return@LaunchedEffect
                val next = onOther?.invoke(null, size) ?: return@LaunchedEffect
                // The film itself comes first on the line.
                while (player.isPlaying && player.bufferedPosition - player.currentPosition < 6_000L) delay(300)
                if (changing != null) return@LaunchedEffect
                // A few seconds of it: what the film itself takes in two or three.
                val one = FilmInWaiting(context, next, title, FilmWish(size.ifEmpty { null }))
                waiting = one
                try {
                    val from = android.os.SystemClock.elapsedRealtime()
                    // The smallest pictures are in a list of their own: its address only, by the time one would tap it.
                    val last = sizes.last().takeIf { it !in here && PictureSizes.most(it) != PictureSizes.most(size) }
                    var asked = false
                    while (waiting === one && one.failed == null) {
                        val open = android.os.SystemClock.elapsedRealtime() - from
                        if (open < MENU_FOLLOWED_MS) one.follow()
                        if (!asked && last != null && open > 1_500L) {
                            asked = true
                            changes.launch { onOther(null, last) }
                        }
                        delay(100)
                    }
                } finally {
                    // Not when it was taken for a change: that has let go of it here.
                    if (waiting === one) {
                        waiting = null
                        one.release()
                    }
                }
            }
            val fallback = uiText("Audio")
            val sounds = remember(tracks, fallback) { tracks.sounds(fallback) }
            LaunchedEffect(sounds, player) {
                val heard = sounds.firstOrNull { it.selected } ?: return@LaunchedEffect
                val lists = (player.currentManifest as? androidx.media3.exoplayer.hls.HlsManifest)?.multivariantPlaylist?.audios.orEmpty()
                sounds.filter { it.name == heard.name && !it.selected }
                    .mapNotNull { s -> lists.firstOrNull { it.format.id == s.track.id || it.name == s.track.label }?.url?.toString() }
                    .let { VideoSession.fairPlay?.warm(it) }
            }
            fun choose(override: TrackSelectionOverride?) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().apply {
                    if (override == null) {
                        clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                        clearVideoSizeConstraints()
                        setMaxVideoBitrate(Int.MAX_VALUE)
                    } else {
                        setOverrideForType(override)
                    }
                }.build()
                look++
            }
            SettingsPanel(
                page = page,
                landscape = landscape,
                formats = playback.videoFormats.filter { it != "avc" || "hevc" !in playback.videoFormats }
                    .takeIf { onOther != null && it.size > 1 }.orEmpty(),
                format = playback.videoFormat,
                changing = changing,
                changingFormat = changingFormat,
                onFormat = { picked ->
                    menu = menuRoot
                    if (formatLabel(picked) != formatLabel(playback.videoFormat)) {
                        change(FilmWish(kept.size.ifEmpty { null }), formatLabel(picked), picked, ask = { onOther?.invoke(picked, kept.size)?.copy(sizes = sizes) })
                    }
                },
                pictures = pictures,
                sizes = sizes,
                fixed = fixed,
                shown = shown,
                onSize = { size ->
                    val before = kept.size
                    val picked = qualityPicked
                    qualityPicked = size != null
                    kept.size = size.orEmpty()
                    val there = size?.let(pictures::only)
                    val wish = FilmWish(size)
                    val said = size ?: uiText(context, "Auto")
                    val undo = {
                        kept.size = before
                        qualityPicked = picked
                    }
                    when {
                        // Not in this list, or Auto in a list that was asked for small: the list that has it.
                        film && (if (size == null) playback.most > 0 else there == null) ->
                            change(wish, said, ask = { onOther?.invoke(null, size.orEmpty())?.copy(sizes = sizes) }, undo = undo)
                        // What plays already.
                        (there != null && player.plays(there)) || (there == null && fixed.isEmpty()) -> {
                            changeJob?.cancel()
                            choose(there)
                        }
                        else -> change(wish, said, undo = undo)
                    }
                },
                onRate = { picture ->
                    menu = menuRoot
                    qualityPicked = picture != null || fixed.isNotEmpty()
                    if (picture != null) kept.size = picture.size
                    val size = picture?.size ?: fixed.firstOrNull()?.size
                    val there = picture?.override ?: size?.let(pictures::only)
                    if (there != null && player.plays(there)) choose(there)
                    else change(FilmWish(size, picture?.bitrate ?: 0), picture?.rate ?: uiText(context, "Auto"))
                },
                sounds = sounds,
                soundRate = remember(look, tracks) { player.audioFormat?.bitrate ?: 0 },
                onSound = { sound, language ->
                    if (language) {
                        // Back to the film's own language: every film in its own again, not each one in this.
                        val own = sounds.any { it.name == sound.name && it.track.selectionFlags and C.SELECTION_FLAG_DEFAULT != 0 }
                        if (own) kept.keepLanguage("", 0) else kept.keepLanguage(sound.track.language.orEmpty(), sound.track.roleFlags)
                        menu = "main"
                    } else {
                        kept.sound = sound.format
                    }
                    soundAskedAt = android.os.SystemClock.elapsedRealtime()
                    choose(sound.override)
                },
                yours = remember(tracks) {
                    val phone = context.resources.configuration.locales.let { l -> (0 until l.size()).map { l[it] } } +
                        android.os.LocaleList.getDefault().let { l -> (0 until l.size()).map { l[it] } }
                    listOf(kept.language, kept.subtitles) + phone.map { it.toLanguageTag() } +
                        // And what is spoken where the phone is at home: Hindi for "English (India)".
                        phone.map { it.country }.filter { it.isNotEmpty() }.distinct().map {
                            android.icu.util.ULocale.addLikelySubtags(android.icu.util.ULocale("und_$it")).language
                        }
                },
                tracks = tracks,
                speed = speed,
                fit = fit,
                onPage = { menu = it },
                onBack = { menu = menuRoot }.takeIf { page != menuRoot },
                onDismiss = { menu = null; interaction++ },
                onSpeed = {
                    speed = it
                    player.setPlaybackSpeed(it)
                    menu = null
                    showFlash(speedLabel(it))
                },
                onFit = { fit = it; menu = null; showFlash(it.label) },
                onSubtitle = { choice ->
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().apply {
                        if (choice == null) {
                            setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        } else {
                            setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            setOverrideForType(TrackSelectionOverride(choice.group.mediaTrackGroup, choice.index))
                        }
                    }.build()
                    if (choice == null) subtitleView.setCues(emptyList())
                    val taken = choice?.group?.getTrackFormat(choice.index)
                    kept.keepSubtitles(taken?.language.orEmpty(), taken?.roleFlags ?: 0)
                    menu = null
                },
            )
        }
    }
}

/** The player of a film or a music video; [behind]: one that gets ready behind the one that plays, see [changeFilm]. */
internal fun buildVideoPlayer(context: Context, playback: AppleTvPlayback, title: String, behind: FilmBehind? = null): ExoPlayer {
    val appContext = context.applicationContext
    val carries = com.music.bitchord.data.apple.VideoLine.startsAt(INITIAL_BITRATE_ESTIMATE)
    val kept = KeptChoices(appContext.getSharedPreferences(KeptChoices.FILE, Context.MODE_PRIVATE))
    // Behind a film that plays: in the language and the format that are heard now.
    val language = behind?.sound?.track?.language ?: kept.language
    val roles = behind?.sound?.track?.roleFlags ?: kept.languageRoles
    val sound = behind?.sound?.format ?: kept.sound
    val begins = com.music.bitchord.data.apple.HlsStart(
        carries,
        androidx.media3.common.util.Util.getCurrentDisplayModeSize(appContext).let { it.x to it.y },
        // Asked for lighter than usual: the best the line carries, not the best the viewer likes.
        wanted = when {
            behind != null -> wantedPicture(behind.wish, carries)
            playback.light > 0 -> null
            else -> wantedPicture(FilmWish(kept.size.ifEmpty { null }), carries)
        },
        heard = com.music.bitchord.data.apple.HlsStart.Heard(language, sound).takeIf { language.isNotEmpty() || sound != null },
    )
    com.music.bitchord.perf.Marks.say("video: player")
    return ExoPlayer.Builder(appContext)
    .setRenderersFactory(DefaultRenderersFactory(appContext).apply {
        setEnableDecoderFallback(true)
        // Windows' Android (WSA) advertises Media Foundation OMX codecs
        // (OMX.android.latte.*) beside AOSP software codecs; its OMX
        // decoders fail while feeding buffers. Prefer the software
        // codec there; every other device keeps Media3's choice.
        setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val candidates = MediaCodecSelector.DEFAULT.getDecoderInfos(
                mimeType, requiresSecureDecoder, requiresTunnelingDecoder,
            )
            if (mimeType.startsWith("video/") &&
                candidates.any { it.name.startsWith("OMX.android.latte.") } &&
                candidates.any { it.name.startsWith("c2.android.") }
            ) {
                candidates.filterNot { it.name.startsWith("OMX.android.latte.") }
            } else {
                candidates
            }
        }
    })
    .setMediaSourceFactory(videoSources(appContext, playback, begins, behind))
    // Media3 guesses ~1 Mbps for a fresh player, so a title opened on
    // the 480x270 rung — a smeared picture for the first segments
    // until the estimate caught up and it stepped to 1080. Start from
    // a fast-link guess instead: the first segment is the real
    // quality, and a slow link still steps down after it.
    .setBandwidthMeter(
        com.music.bitchord.playback.CountingBandwidthMeter(androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.Builder(context)
            .setInitialBitrateEstimate(carries)
            .build()
            .apply {
                addEventListener(android.os.Handler(android.os.Looper.getMainLooper())) { ms, bytes, estimate ->
                    // Small answers (lists, headers) say how long the way is, not how much it carries.
                    if (ms > 0 && bytes > 256 * 1024) com.music.bitchord.data.apple.VideoLine.measured(estimate)
                }
            }).also { if (behind == null) VideoSession.meter = it else behind.meter = it },
    )
    .setLoadControl(
        FilmLoad().also {
            it.aheadUs = if (behind != null) FilmLoad.WAITING_US else Long.MAX_VALUE
            if (behind == null) VideoSession.load = it else behind.load = it
        },
    )
    // Headphones pulled out: quiet, as with music, not on from the speaker.
    .setHandleAudioBecomingNoisy(true)
    .setSeekBackIncrementMs(SEEK_STEP_MS)
    .setSeekForwardIncrementMs(SEEK_STEP_MS)
    .build()
    .apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .setUsage(C.USAGE_MEDIA)
                .build(),
            true,
        )
        // Subtitles stay off until the viewer picks some, then the next films
        // have them too (forced narrative ones always play: Media3 selects those itself).
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setPreferredTextLanguage(kept.subtitles.ifEmpty { null })
            .setPreferredTextRoleFlags(kept.subtitleRoles)
            .setSelectUndeterminedTextLanguage(false)
            .apply {
                if (language.isNotEmpty()) {
                    setPreferredAudioLanguage(language)
                    setPreferredAudioRoleFlags(roles)
                }
                sound?.let { setPreferredAudioMimeTypes(*it.order.toTypedArray()) }
                // A quality chosen before is chosen from the first piece on, not after another one began.
                val chosen = playback.masterPlaylist.takeIf { it.isNotBlank() && begins.hasChoice }?.let(begins::pick)?.variant
                if (chosen != null && chosen.width > 0) {
                    setMaxVideoSize(chosen.width, chosen.height)
                    setMaxVideoBitrate(chosen.bandwidth.toInt())
                }
            }
            .build()
        setMediaItem(buildVideoItem(playback, title), playback.startPositionMs.coerceAtLeast(0L))
        prepare()
        playWhenReady = behind == null
    }
}

/**
 * Pictures, sound and licence over the app's own client. Android's knows neither the
 * phone's number nor our rescue of a stuck line: the server took the licence for one
 * from another device, and no video played on an account with three (2026-12-25).
 * On connections of its own, see [com.music.bitchord.data.apple.VideoLine].
 */
private fun videoSources(
    context: android.content.Context,
    playback: AppleTvPlayback,
    begins: com.music.bitchord.data.apple.HlsStart,
    behind: FilmBehind?,
): androidx.media3.exoplayer.source.MediaSource.Factory {
    val http = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(com.music.bitchord.data.apple.VideoLine.shared.client)
    val base = androidx.media3.datasource.DefaultDataSource.Factory(context, http)
    val source = if (playback.drm == "fairplay" && (playback.keys.isNotEmpty() || playback.keysURL.isNotBlank())) {
        val later = playback.keysURL.takeIf { it.isNotBlank() && playback.keys.isEmpty() }?.let { url ->
            { keyUri: String ->
                com.music.bitchord.data.apple.FairPlayKeysLater.ask(
                    com.music.bitchord.data.apple.VideoLine.shared.client, url, keyUri,
                )
            }
        }
        val fairPlay = com.music.bitchord.data.apple.FairPlaySession(playback.keys, later, begins, playback.startPositionMs)
        // The film's keys are the same in all its lists: one that is there is not asked for again.
        VideoSession.fairPlay?.let(fairPlay::share)
        if (behind == null) VideoSession.fairPlay = fairPlay else behind.fairPlay = fairPlay
        playback.masterPlaylist.takeIf { it.isNotBlank() }?.let { fairPlay.bring(playback.manifestURL, it.toByteArray(Charsets.UTF_8)) }
        com.music.bitchord.data.apple.FairPlayDataSource.Factory(base, fairPlay)
    } else {
        base
    }
    val drmProvider = if (com.music.bitchord.data.apple.VideoCapabilities.forceWidevineL3) {
        object : androidx.media3.exoplayer.drm.DrmSessionManagerProvider {
            override fun get(mediaItem: MediaItem): androidx.media3.exoplayer.drm.DrmSessionManager {
                val config = mediaItem.localConfiguration?.drmConfiguration
                    ?: return androidx.media3.exoplayer.drm.DrmSessionManager.DRM_UNSUPPORTED
                val callback = androidx.media3.exoplayer.drm.HttpMediaDrmCallback(
                    config.licenseUri?.toString(),
                    config.forceDefaultLicenseUri,
                    http,
                )
                val provider = androidx.media3.exoplayer.drm.ExoMediaDrm.Provider { uuid ->
                    androidx.media3.exoplayer.drm.FrameworkMediaDrm.newInstance(uuid).also { drm ->
                        runCatching { drm.setPropertyString("securityLevel", "L3") }
                            .onFailure { android.util.Log.w("BitChord", "video DRM L3 refused: $it") }
                    }
                }
                return androidx.media3.exoplayer.drm.DefaultDrmSessionManager.Builder()
                    .setUuidAndExoMediaDrmProvider(config.scheme, provider)
                    .setMultiSession(config.multiSession)
                    .setPlayClearSamplesWithoutKeys(config.playClearContentWithoutKey)
                    .build(callback)
            }
        }
    } else {
        androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider().apply { setDrmHttpDataSourceFactory(http) }
    }
    return androidx.media3.exoplayer.source.DefaultMediaSourceFactory(source)
        .setDrmSessionManagerProvider(drmProvider)
}

/** Which picture of a list to begin with for [wish]; null: the player's own choice. */
private fun wantedPicture(
    wish: FilmWish,
    carries: Long,
): ((List<com.music.bitchord.data.apple.HlsStart.Variant>) -> com.music.bitchord.data.apple.HlsStart.Variant?)? {
    val wanted = wish.size ?: return null
    return { all ->
        val size = PictureSizes.nearest(all.map { PictureSizes.of(it.width, it.height) }, wanted)
        val named = all.filter { PictureSizes.of(it.width, it.height) == size }
        all.firstOrNull { wish.rate > 0 && it.bandwidth == wish.rate.toLong() }
            ?: named.filter { it.bandwidth <= carries * 7 / 10 }.maxByOrNull { it.bandwidth } ?: named.minByOrNull { it.bandwidth }
    }
}

private fun buildVideoItem(playback: AppleTvPlayback, title: String): MediaItem {
    // Video Extras are clear progressive MP4; everything else is Apple's HLS.
    val mime = if (playback.type.equals("mp4", ignoreCase = true)) MimeTypes.VIDEO_MP4 else MimeTypes.APPLICATION_M3U8
    val builder = MediaItem.Builder()
        .setUri(playback.manifestURL)
        .setMimeType(mime)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title.ifBlank { "Apple Music" }).build())
    if (playback.licenseURL.isNotBlank() && playback.drm == "widevine") {
        // Audio and video are encrypted under different KIDs. Multiple
        // sessions let Media3 request a license for each one.
        builder.setDrmConfiguration(
            MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                .setLicenseUri(playback.licenseURL)
                .setMultiSession(true)
                .build(),
        )
    }
    return builder.build()
}

/**
 * The picture at its real proportions (a SurfaceView in Media3's
 * AspectRatioFrameLayout) with the subtitle layer over it.
 */
@Composable
internal fun VideoSurface(
    player: Player,
    videoSize: VideoSize,
    resizeMode: Int,
    modifier: Modifier = Modifier,
    subtitleView: SubtitleView? = null,
) {
    AndroidView(
        factory = { ctx ->
            FrameLayout(ctx).apply {
                val frame = AspectRatioFrameLayout(ctx).apply {
                    val surface = SurfaceView(ctx)
                    addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    surface.tag = player
                    player.setVideoSurfaceView(surface)
                    VideoHandOver.surface = java.lang.ref.WeakReference(surface)
                }
                addView(frame, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
                subtitleView?.let {
                    (it.parent as? ViewGroup)?.removeView(it)
                    addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
                tag = frame
            }
        },
        update = { root ->
            val frame = root.tag as AspectRatioFrameLayout
            val surface = frame.getChildAt(0) as SurfaceView
            if (surface.tag !== player) {
                surface.tag = player
                player.setVideoSurfaceView(surface)
            }
            if (videoSize.width > 0 && videoSize.height > 0) {
                frame.setAspectRatio(videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height)
            }
            frame.resizeMode = resizeMode
        },
        modifier = modifier,
    )
}

/** One picture of a title's list. */
internal class FilmPicture(val size: String, val group: Tracks.Group, val index: Int) {
    val bitrate: Int get() = group.getTrackFormat(index).bitrate
    val rate: String get() = "%.1f Mbps".format(Locale.US, bitrate / 1_000_000f)
    val override get() = TrackSelectionOverride(group.mediaTrackGroup, index)
}

internal fun Tracks.pictures(): List<FilmPicture> = groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { g ->
    (0 until g.length).filter { g.isTrackSupported(it) }.map { i ->
        val f = g.getTrackFormat(i)
        FilmPicture(PictureSizes.of(f.width, f.height), g, i)
    }
}.filter { it.size.isNotEmpty() }

/** Every picture of this size, so that the player still takes the best of them the line carries. */
internal fun List<FilmPicture>.only(size: String): TrackSelectionOverride? = filter { it.size == size }
    .groupBy { it.group.mediaTrackGroup }.maxByOrNull { (_, same) -> same.maxOf { it.bitrate } }
    ?.let { (group, same) -> TrackSelectionOverride(group, same.map { it.index }) }

/** One sound: a language in one format. */
internal class FilmSound(val name: String, val format: SoundFormat, val track: Format, val selected: Boolean, val override: TrackSelectionOverride) {
    /** With a voice that tells the blind what is to be seen. */
    val described: Boolean get() = track.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0 || name.contains("Audio Description", ignoreCase = true)
}

internal fun Tracks.sounds(fallback: String): List<FilmSound> = groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { g ->
    (0 until g.length).filter { g.isTrackSupported(it) }.map { i ->
        val f = g.getTrackFormat(i)
        FilmSound(
            languageName(trackName(f, fallback)), SoundFormat.of(f.sampleMimeType, f.channelCount, f.label.orEmpty()), f,
            g.isTrackSelected(i), TrackSelectionOverride(g.mediaTrackGroup, i),
        )
    }
}.sortedWith(compareByDescending<FilmSound> { it.selected }.thenByDescending { it.track.bitrate }).distinctBy { it.name to it.format }

/** The language [name] in [wanted], or in what comes closest to it. */
internal fun List<FilmSound>.take(name: String, wanted: SoundFormat): FilmSound? {
    val there = filter { it.name == name }
    val format = SoundFormat.nearest(there.map { it.format }, wanted)
    return there.firstOrNull { it.format == format }
}

/**
 * Each thing by itself: the size and the sound's format are buttons side by side on the first page, the languages have a
 * page where each stands once and the viewer's own come first.
 */
@Composable
private fun SettingsPanel(
    page: String,
    landscape: Boolean,
    formats: List<String>,
    format: String,
    /** What the picture is being changed to; null when it is what it is to be. */
    changing: FilmWish?,
    changingFormat: String?,
    onFormat: (String) -> Unit,
    pictures: List<FilmPicture>,
    sizes: List<String>,
    /** The pictures the viewer keeps the player to; empty for Auto. */
    fixed: List<FilmPicture>,
    /** The one on the screen. */
    shown: FilmPicture?,
    onSize: (String?) -> Unit,
    onRate: (FilmPicture?) -> Unit,
    sounds: List<FilmSound>,
    soundRate: Int,
    onSound: (FilmSound, language: Boolean) -> Unit,
    /** The viewer's languages, the first one first. */
    yours: List<String>,
    tracks: Tracks,
    speed: Float,
    fit: VideoFit,
    onPage: (String) -> Unit,
    /** To the menu's first page; null on a page that was opened by itself. */
    onBack: (() -> Unit)?,
    onDismiss: () -> Unit,
    onSpeed: (Float) -> Unit,
    onFit: (VideoFit) -> Unit,
    onSubtitle: (TrackChoice?) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val text = tracks.choices(C.TRACK_TYPE_TEXT) { f -> trackName(f, uiText(context, "Subtitles")) }
    val size = fixed.firstOrNull()?.size
    val rates = pictures.filter { it.size == (size ?: shown?.size) && it.bitrate > 0 }
        .sortedByDescending { it.bitrate }.distinctBy { it.rate }
    val rate = fixed.singleOrNull()?.takeIf { rates.size > 1 }
    val sound = sounds.firstOrNull { it.selected }
    val formatsHere = sounds.filter { it.name == sound?.name }.sortedBy { it.format }
    val languages = sounds.sortedByDescending { it.selected }.distinctBy { it.name }

    // The picture stays as bright as it is: a choice is seen at once.
    Box(
        Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = onDismiss),
        contentAlignment = if (landscape) Alignment.CenterEnd else Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .then(if (landscape) Modifier.width(384.dp).fillMaxHeight() else Modifier.fillMaxWidth().heightIn(max = 520.dp))
                .clip(if (landscape) RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp) else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(Color(0xFF1C1C1E))
                .clickable(enabled = false) {}
                // Upright it stands at the bottom: the status bar's height has nothing to do there.
                .then(
                    if (landscape) Modifier.safeDrawingPadding()
                    else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
                )
                .padding(vertical = 8.dp),
        ) {
            val title = when (page) {
                "rate" -> "Bitrate"
                "speed" -> "Playback speed"
                "audio" -> "Audio language"
                "subs" -> "Subtitles"
                "fit" -> "Aspect ratio"
                "format" -> "Video format"
                else -> null
            }
            title?.let {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = if (onBack == null) 20.dp else 8.dp, end = 20.dp)) {
                    onBack?.let { back ->
                        IconButton(onClick = back) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = uiText("Settings"), tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                    Text(uiText(it), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(vertical = 10.dp))
                }
            }
            LazyColumn {
                when (page) {
                    "main" -> {
                        if (sizes.size > 1) item {
                            ChipLine(
                                Icons.Rounded.HighQuality, uiText("Quality"), shown?.size.takeIf { size == null },
                                listOf(uiText("Auto") to (size == null)) + sizes.map { it to (it == size) },
                                busy = changing?.takeIf { it.rate == 0 && changingFormat == null }?.let { sizes.indexOf(it.size) + 1 },
                            ) { onSize(sizes.getOrNull(it - 1)) }
                        }
                        if (formatsHere.size > 1) item {
                            ChipLine(
                                Icons.Rounded.Audiotrack, uiText("Audio format"), soundRate.takeIf { it >= 32_000 }?.let { "${it / 1000} kbps" },
                                formatsHere.map { uiText(it.format.title) to it.selected },
                            ) { onSound(formatsHere[it], false) }
                        }
                        if (languages.size > 1) item { MenuRow(Icons.Rounded.Language, uiText("Audio language"), sound?.name ?: uiText("Default")) { onPage("audio") } }
                        if (text.isNotEmpty()) item { MenuRow(Icons.Rounded.Subtitles, uiText("Subtitles"), text.firstOrNull { it.selected }?.label ?: uiText("Off")) { onPage("subs") } }
                        if (rates.size > 1) item {
                            MenuRow(Icons.Rounded.DataUsage, uiText("Bitrate"), rate?.rate ?: listOfNotNull(uiText("Auto"), shown?.rate).joinToString(" · "), busy = changing?.let { it.rate > 0 } == true) { onPage("rate") }
                        }
                        if (formats.isNotEmpty()) item { MenuRow(Icons.Rounded.HdrOn, uiText("Video format"), formatLabel(changingFormat ?: format), busy = changingFormat != null) { onPage("format") } }
                        item { MenuRow(Icons.Rounded.Speed, uiText("Playback speed"), speedLabel(speed)) { onPage("speed") } }
                        item { MenuRow(Icons.Rounded.AspectRatio, uiText("Aspect ratio"), uiText(fit.label)) { onPage("fit") } }
                    }
                    "rate" -> {
                        item { ChoiceRow(uiText("Auto"), rate == null) { onRate(null) } }
                        items(rates) { p -> ChoiceRow(p.rate, p.rate == rate?.rate) { onRate(p) } }
                    }
                    "speed" -> items(SPEEDS) { s -> ChoiceRow(if (s == 1f) uiText("Normal") else speedLabel(s), s == speed) { onSpeed(s) } }
                    "audio" -> {
                        val first = listOfNotNull(sound?.track?.language) + yours
                        // Every language has a second one for the blind: those at the end, or the list is twice as long.
                        val (mine, others) = yoursFirst(languages.filter { !it.described }, first, { it.track.language.orEmpty() }, { it.name })
                        val described = yoursFirst(languages.filter { it.described && !it.selected }, first, { it.track.language.orEmpty() }, { it.name })
                        val row: @Composable (FilmSound) -> Unit = { s ->
                            ChoiceRow(s.name, s.selected) { sounds.take(s.name, sound?.format ?: s.format)?.let { onSound(it, true) } }
                        }
                        items(languages.filter { it.described && it.selected } + mine) { row(it) }
                        if (mine.isNotEmpty() && others.isNotEmpty()) item { PartLine() }
                        items(others) { row(it) }
                        if (described.toList().any { it.isNotEmpty() }) item { PartLine() }
                        items(described.first + described.second) { row(it) }
                    }
                    "subs" -> {
                        val on = text.firstOrNull { it.selected }
                        fun tag(c: TrackChoice) = c.group.getTrackFormat(c.index).language.orEmpty()
                        val (mine, others) = yoursFirst(text, listOfNotNull(on?.let(::tag)) + yours, ::tag) { it.label }
                        item { ChoiceRow(uiText("Off"), on == null) { onSubtitle(null) } }
                        items(mine) { c -> ChoiceRow(c.label, c.selected) { onSubtitle(c) } }
                        if (mine.isNotEmpty() && others.isNotEmpty()) item { PartLine() }
                        items(others) { c -> ChoiceRow(c.label, c.selected) { onSubtitle(c) } }
                    }
                    "fit" -> items(VideoFit.entries) { f -> ChoiceRow(uiText(f.label), f == fit) { onFit(f) } }
                    "format" -> items(formats) { f -> ChoiceRow(formatLabel(f), formatLabel(f) == formatLabel(format)) { onFormat(f) } }
                }
            }
        }
    }
}

/** Between the viewer's own languages and the others. */
@Composable
private fun PartLine() = Box(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.14f)))

/** A few choices side by side, one tap each; [now] says what plays. The menu stays open: the next one is often wanted too. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChipLine(
    icon: ImageVector,
    label: String,
    now: String?,
    choices: List<Pair<String, Boolean>>,
    /** The one that was tapped and is on its way. */
    busy: Int? = null,
    onPick: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(16.dp))
            Text(label, color = Color.White, modifier = Modifier.weight(1f))
            if (now != null) Text(now, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1)
        }
        androidx.compose.foundation.layout.FlowRow(
            Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            choices.forEachIndexed { at, (name, selected) ->
                Box(
                    Modifier
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(19.dp))
                        .background(if (selected) Color.White else Color.White.copy(alpha = 0.12f))
                        .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton) { onPick(at) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // Over the words, so that the row does not move.
                    if (at == busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    Text(
                        name, modifier = Modifier.alpha(if (at == busy) 0.35f else 1f), color = if (selected) Color.Black else Color.White, fontSize = 14.sp, maxLines = 1,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/** Signs and foreign lines only: they come with the sound by themselves and are nothing to switch on or off. */
private fun Format.isForced() = selectionFlags and C.SELECTION_FLAG_FORCED != 0 || label.orEmpty().contains("(forced)", ignoreCase = true)

private fun Tracks.choices(type: Int, label: (Format) -> String): List<TrackChoice> {
    val out = mutableListOf<TrackChoice>()
    val seen = mutableSetOf<String>()
    for (group in groups) {
        if (group.type != type) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i) || (type == C.TRACK_TYPE_TEXT && group.getTrackFormat(i).isForced())) continue
            val name = label(group.getTrackFormat(i))
            if (!seen.add(name) && !group.isTrackSelected(i)) continue
            out += TrackChoice(name, group, i, group.isTrackSelected(i))
        }
    }
    return out
}

private fun trackName(format: Format, fallback: String): String {
    val label = format.label?.trim().orEmpty()
    if (label.isNotEmpty()) return label
    val language = format.language
    if (!language.isNullOrBlank() && language != "und") {
        val locale = Locale.forLanguageTag(language)
        return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
    }
    return fallback
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, value: String, busy: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = Color.White, modifier = Modifier.weight(1f))
        Text(value, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
        if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.padding(4.dp).size(16.dp))
        else Icon(com.music.bitchord.ui.icons.BitChordIcons.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.5f))
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp)) {
            if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White)
        }
        Spacer(Modifier.width(16.dp))
        Text(label, color = Color.White, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun RoundButton(icon: ImageVector?, description: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size((size * 0.58f).dp))
    }
}

/**
 * Apple's VideoSeek10SecondsButton: the arrow and the "10" are separate
 * drawables, and a press turns only the arrow one full circle (forward
 * clockwise, back anticlockwise) over a 500 ms tween, added to wherever it
 * already is, so quick presses keep it spinning (`animateRotation`).
 */
@Composable
internal fun SeekTenButton(
    forward: Boolean,
    size: Int,
    background: Color = Color.Black.copy(alpha = 0.35f),
    iconFraction: Float = 0.58f,
    /** Grows with every double tap on its side of the picture: the arrow turns for those as well. */
    taps: Int = 0,
    onClick: () -> Unit,
) {
    val turn = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(taps) {
        if (taps > 0) turn.animateTo(turn.value + if (forward) 360f else -360f, androidx.compose.animation.core.tween(500))
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(background)
            .clickable {
                onClick()
                scope.launch {
                    turn.animateTo(
                        turn.value + if (forward) 360f else -360f,
                        androidx.compose.animation.core.tween(500),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        SeekTenFace(forward, size, iconFraction) { turn.value }
    }
}

/** The arrow, turned by [turn], and the number that stands still in it. */
@Composable
private fun SeekTenFace(forward: Boolean, size: Int, iconFraction: Float, turn: () -> Float) {
    Box(contentAlignment = Alignment.Center) {
        val icon = Modifier.size((size * iconFraction).dp)
        Icon(
            androidx.compose.ui.res.painterResource(
                if (forward) com.music.bitchord.R.drawable.apple_video_seek_forward_arrow
                else com.music.bitchord.R.drawable.apple_video_seek_back_arrow,
            ),
            contentDescription = null,
            tint = Color.White,
            modifier = icon.graphicsLayer { rotationZ = turn() },
        )
        val seconds by com.music.bitchord.data.settings.AppSettings.seekStepSeconds.collectAsState()
        if (seconds == 10) {
            // Apple's own "10", drawn to sit inside its arrow.
            Icon(
                androidx.compose.ui.res.painterResource(com.music.bitchord.R.drawable.apple_video_seek_10_text),
                contentDescription = if (forward) uiText("Forward %1\$d seconds", 10) else uiText("Back %1\$d seconds", 10),
                tint = Color.White,
                modifier = icon,
            )
        } else {
            val spoken = if (forward) uiText("Forward %1\$d seconds", seconds) else uiText("Back %1\$d seconds", seconds)
            Text(
                text = seconds.toString(),
                color = Color.White,
                fontSize = (size * iconFraction * if (seconds >= 100) 0.27f else 0.33f).sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = spoken },
            )
        }
    }
}

@Composable
private fun ToolButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = description, tint = Color.White)
    }
}

private fun formatLabel(format: String): String = when (format) {
    "dv" -> "Dolby Vision"
    "hdr10" -> "HDR10"
    "hevc", "avc" -> "SDR"
    else -> format.uppercase(Locale.US)
}

private fun speedLabel(speed: Float): String =
    (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().trimEnd('0')) + "x"

private fun videoTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.US, h, m, s) else "%d:%02d".format(Locale.US, m, s)
}

