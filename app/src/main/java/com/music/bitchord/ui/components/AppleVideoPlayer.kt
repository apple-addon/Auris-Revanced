package com.music.bitchord.ui.components

import com.music.bitchord.ui.videoKeyHeld
import com.music.bitchord.R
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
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
/** The quality last chosen in the menu: its height (0: Auto) and its label. */
private const val KEY_VIDEO_HEIGHT = "video_quality_height"
private const val KEY_VIDEO_LABEL = "video_quality_label"
/** The skip step, from Settings > Playback > Skip buttons (10 s by default). */
private val SEEK_STEP_MS: Long get() = com.music.bitchord.data.settings.AppSettings.seekStepSeconds.value * 1000L
private const val CONTROLS_HIDE_MS = 3_500L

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
    /** Reopen the title in another picture format, from this position. */
    onChangeFormat: ((String, Long) -> Unit)? = null,
    /** Opens the videos that go with this one; a music video only. */
    onMore: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val player = remember(playback.manifestURL, playback.licenseURL, playback.type, title, playback.drm) {
        VideoSession.obtain(
            key = listOf(playback.manifestURL, playback.licenseURL, playback.type, title, playback.drm).joinToString("|"),
            title = title,
            artist = artist,
            artworkUrl = playback.artworkURL,
            durationMs = playback.durationMs,
        ) {
            val carries = com.music.bitchord.data.apple.VideoLine.startsAt(INITIAL_BITRATE_ESTIMATE)
            val begins = com.music.bitchord.data.apple.HlsStart(
                carries,
                androidx.media3.common.util.Util.getCurrentDisplayModeSize(appContext).let { it.x to it.y },
                // Asked for lighter than usual: the best the line carries, not the best the viewer likes.
                if (playback.light > 0) null else rememberedQuality(appContext, carries),
            )
            com.music.bitchord.perf.Marks.say("video: player")
            ExoPlayer.Builder(appContext)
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
            .setMediaSourceFactory(videoSources(appContext, playback, begins))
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
                    }).also { VideoSession.meter = it },
            )
            // Start once half a second is buffered rather than Media3's
            // 2.5 s: the picture is the same rung either way, it only stops
            // waiting on more of it. A stall still waits for 2 s before it
            // carries on.
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        androidx.media3.exoplayer.DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
                        androidx.media3.exoplayer.DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
                        500,
                        2_000,
                    )
                    .build(),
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
                // Subtitles stay off until the viewer picks some (forced
                // narrative ones still play: Media3 selects those itself).
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setPreferredTextLanguage(null)
                    .setSelectUndeterminedTextLanguage(false)
                    .apply {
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
                playWhenReady = true
            }
        }
    }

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
    // A short label in the middle of the screen: "Zoom to fill", "1.5x", ...
    var flash by remember { mutableStateOf<String?>(null) }
    var flashTick by remember { mutableIntStateOf(0) }
    fun showFlash(text: String) { flash = text; flashTick++ }
    // Double-tap seeking: which side, and how far so far.
    var seekSide by remember { mutableIntStateOf(0) }
    var seekTotal by remember { mutableLongStateOf(0L) }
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

    DisposableEffect(player) {
        var triedAgainAt = -TRY_AGAIN_MS
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val drm = error.errorCode in PlaybackException.ERROR_CODE_DRM_UNSPECIFIED..PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED
                // Kept back for a while, not refused at this quality: a lower one would get the same answer.
                if (drm && error.videoKeyHeld() == null && onLicenceRefused?.invoke() == true) return
                // Dolby sound the phone names and cannot play after all: on in stereo.
                if (error.isDolbySound() && player.toStereo()) {
                    com.music.bitchord.perf.Marks.say("video: on in stereo, ${error.errorCodeName}")
                    return player.prepare()
                }
                // Anything that is neither a refusal nor the server's answer is tried once more before it is said.
                val now = android.os.SystemClock.elapsedRealtime()
                val answered = error.errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..2999
                if (!drm && !answered && now - triedAgainAt > TRY_AGAIN_MS) {
                    triedAgainAt = now
                    com.music.bitchord.perf.Marks.say("video: once more, ${error.errorCodeName}")
                    return player.prepare()
                }
                playbackError = error.plainWords(R.string.ui_this_title_could_not_be_played)
            }
            override fun onVideoSizeChanged(size: VideoSize) { videoSize = size }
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

    var qualityPicked by remember(player) { mutableStateOf(false) }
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

    // Quality: Auto until the user chooses one in the menu; then every title opens
    // on that choice (the same label, else the tallest at or below its height,
    // else the lowest), once per title, until Auto is chosen again.
    var qualityKeptFor by remember { mutableStateOf("") }
    LaunchedEffect(tracks) {
        val height = brightnessPrefs.getInt(KEY_VIDEO_HEIGHT, 0)
        val item = player.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()
        if (height <= 0 || item.isEmpty() || item == qualityKeptFor || playback.light > 0) return@LaunchedEffect
        val options = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { g to it } }
        if (options.isEmpty()) return@LaunchedEffect
        qualityKeptFor = item
        val label = brightnessPrefs.getString(KEY_VIDEO_LABEL, "").orEmpty()
        val (group, index) = options.firstOrNull { (g, i) -> label.isNotEmpty() && qualityLabel(g.getTrackFormat(i)) == label }
            ?: options.filter { (g, i) -> g.getTrackFormat(i).height in 1..height }
                .maxWithOrNull(compareBy({ it.first.getTrackFormat(it.second).height }, { it.first.getTrackFormat(it.second).bitrate }))
            ?: options.minByOrNull { (g, i) -> g.getTrackFormat(i).height }
            ?: return@LaunchedEffect
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
    }

    // ---- Controls auto-hide, flash labels, double-tap seek reset ---------
    LaunchedEffect(controlsVisible, interaction, playing, menu, scrubbing) {
        if (controlsVisible && playing && menu == null && !scrubbing) {
            delay(CONTROLS_HIDE_MS)
            controlsVisible = false
        }
    }
    LaunchedEffect(flashTick) { if (flash != null) { delay(900); flash = null } }
    LaunchedEffect(seekTick) { if (seekSide != 0) { delay(750); seekSide = 0; seekTotal = 0L } }

    // overlay = the double-tap's side panel. The ±10 buttons skip it: Apple's
    // only feedback for a press is the button's own arrow turning.
    fun seekBy(side: Int, overlay: Boolean = true) {
        val target = (player.currentPosition + side * SEEK_STEP_MS).coerceIn(0L, duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        player.jumpTo(target)
        position = target
        if (!overlay) return
        seekTotal = if (seekSide == side) seekTotal + SEEK_STEP_MS else SEEK_STEP_MS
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

        // Gestures: taps and double taps, then swipes and pinches.
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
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
                .pointerInput(Unit) {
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

        if (buffering && playbackError == null) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }

        // Double-tap seek feedback, on the side that was tapped.
        if (seekSide != 0) {
            Box(
                Modifier
                    .align(if (seekSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.36f)
                    .clip(
                        if (seekSide < 0) RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
                        else RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50),
                    )
                    .background(Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        if (seekSide < 0) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp),
                    )
                    Text(uiText("%1\$d seconds", (seekTotal / 1000).toInt()), color = Color.White, fontSize = 13.sp)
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
                    val textOn = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
                    if (tracks.groups.any { it.type == C.TRACK_TYPE_TEXT }) {
                        IconButton(onClick = { menu = "subs"; interaction++ }) {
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
                    IconButton(onClick = { menu = "main"; interaction++ }) {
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
                        SeekTenButton(forward = false, size = 54) { seekBy(-1, overlay = false); interaction++ }
                        val ended = player.playbackState == Player.STATE_ENDED
                        RoundButton(
                            when { ended -> Icons.Rounded.Replay; playing -> Icons.Rounded.Pause; else -> Icons.Rounded.PlayArrow },
                            if (playing) uiText("Pause") else uiText("Play"),
                            size = 72,
                        ) {
                            when {
                                ended -> { player.seekTo(0L); player.play() }
                                player.isPlaying -> player.pause()
                                else -> player.play()
                            }
                            interaction++
                        }
                        SeekTenButton(forward = true, size = 54) { seekBy(1, overlay = false); interaction++ }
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
                        TextButton(onClick = { menu = "speed"; interaction++ }) {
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
            SettingsPanel(
                page = page,
                landscape = landscape,
                formats = playback.videoFormats.takeIf { onChangeFormat != null && it.size > 1 }.orEmpty(),
                format = playback.videoFormat,
                onFormat = { picked ->
                    menu = null
                    if (picked != playback.videoFormat) {
                        showFlash(formatLabel(picked))
                        onChangeFormat?.invoke(picked, player.currentPosition)
                    }
                },
                tracks = tracks,
                speed = speed,
                fit = fit,
                onPage = { menu = it },
                onDismiss = { menu = null; interaction++ },
                onSpeed = {
                    speed = it
                    player.setPlaybackSpeed(it)
                    menu = null
                    showFlash(speedLabel(it))
                },
                onFit = { fit = it; menu = null; showFlash(it.label) },
                onQuality = { choice ->
                    qualityPicked = choice != null
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().apply {
                        if (choice == null) {
                            clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                            clearVideoSizeConstraints()
                            setMaxVideoBitrate(Int.MAX_VALUE)
                        } else {
                            setOverrideForType(TrackSelectionOverride(choice.group.mediaTrackGroup, choice.index))
                        }
                    }.build()
                    // Kept for the next titles (Auto: none kept).
                    val chosen = choice?.let { it.group.getTrackFormat(it.index) }
                    brightnessPrefs.edit()
                        .putInt(KEY_VIDEO_HEIGHT, chosen?.height?.coerceAtLeast(1) ?: 0)
                        .putString(KEY_VIDEO_LABEL, chosen?.let { qualityLabel(it) }.orEmpty())
                        .apply()
                    menu = null
                },
                onAudio = { choice ->
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setOverrideForType(TrackSelectionOverride(choice.group.mediaTrackGroup, choice.index))
                        .build()
                    menu = null
                },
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
                    menu = null
                },
            )
        }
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

/** The quality last chosen in the menu, looked for among a video's pictures; null while it is Auto. */
private fun rememberedQuality(
    context: android.content.Context,
    carries: Long,
): ((List<com.music.bitchord.data.apple.HlsStart.Variant>) -> com.music.bitchord.data.apple.HlsStart.Variant?)? {
    val prefs = context.getSharedPreferences("video_player", android.content.Context.MODE_PRIVATE)
    val height = prefs.getInt(KEY_VIDEO_HEIGHT, 0)
    if (height <= 0) return null
    val label = prefs.getString(KEY_VIDEO_LABEL, "").orEmpty().substringBefore("  ")
    return { all ->
        val named = all.filter {
            label.isNotEmpty() && qualityLabel(Format.Builder().setWidth(it.width).setHeight(it.height).build()) == label
        }
        named.filter { it.bandwidth <= carries * 7 / 10 }.maxByOrNull { it.bandwidth }
            ?: named.minByOrNull { it.bandwidth }
            ?: all.filter { it.height in 1..height }.maxWithOrNull(compareBy({ it.height }, { it.bandwidth }))
            ?: all.minByOrNull { it.height }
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
                    player.setVideoSurfaceView(surface)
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
            if (videoSize.width > 0 && videoSize.height > 0) {
                frame.setAspectRatio(videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height)
            }
            frame.resizeMode = resizeMode
        },
        modifier = modifier,
    )
}

@Composable
private fun SettingsPanel(
    page: String,
    landscape: Boolean,
    formats: List<String>,
    format: String,
    onFormat: (String) -> Unit,
    tracks: Tracks,
    speed: Float,
    fit: VideoFit,
    onPage: (String) -> Unit,
    onDismiss: () -> Unit,
    onSpeed: (Float) -> Unit,
    onFit: (VideoFit) -> Unit,
    onQuality: (TrackChoice?) -> Unit,
    onAudio: (TrackChoice) -> Unit,
    onSubtitle: (TrackChoice?) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val video = tracks.choices(C.TRACK_TYPE_VIDEO) { f -> qualityLabel(f) }
        .sortedByDescending { it.group.getTrackFormat(it.index).bitrate }
    val audio = tracks.choices(C.TRACK_TYPE_AUDIO) { f -> trackName(f, uiText(context, "Audio")) }
    val text = tracks.choices(C.TRACK_TYPE_TEXT) { f -> trackName(f, uiText(context, "Subtitles")) }
    val videoOverridden = tracks.groups.any { g -> g.type == C.TRACK_TYPE_VIDEO && g.isSelected && (0 until g.length).count { g.isTrackSelected(it) } == 1 } &&
        video.size > 1
    val textOn = text.any { it.selected }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(onClick = onDismiss),
        contentAlignment = if (landscape) Alignment.CenterEnd else Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .then(if (landscape) Modifier.width(340.dp).fillMaxHeight() else Modifier.fillMaxWidth().heightIn(max = 460.dp))
                .clip(if (landscape) RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp) else RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(Color(0xFF1C1C1E))
                .clickable(enabled = false) {}
                .safeDrawingPadding()
                .padding(vertical = 8.dp),
        ) {
            val title = when (page) {
                "quality" -> "Quality"
                "speed" -> "Playback speed"
                "audio" -> "Audio"
                "subs" -> "Subtitles"
                "fit" -> "Aspect ratio"
                "format" -> "Video format"
                else -> "Settings"
            }
            Text(uiText(title), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            LazyColumn {
                when (page) {
                    "main" -> {
                        item { MenuRow(Icons.Rounded.HighQuality, uiText("Quality"), if (videoOverridden) video.firstOrNull { it.selected }?.label?.substringBefore(' ') ?: uiText("Auto") else uiText("Auto")) { onPage("quality") } }
                        if (formats.isNotEmpty()) item { MenuRow(Icons.Rounded.HdrOn, uiText("Video format"), formatLabel(format)) { onPage("format") } }
                        item { MenuRow(Icons.Rounded.Speed, uiText("Playback speed"), speedLabel(speed)) { onPage("speed") } }
                        if (audio.isNotEmpty()) item { MenuRow(Icons.Rounded.Audiotrack, uiText("Audio"), audio.firstOrNull { it.selected }?.label ?: uiText("Default")) { onPage("audio") } }
                        if (text.isNotEmpty()) item { MenuRow(Icons.Rounded.Subtitles, uiText("Subtitles"), text.firstOrNull { it.selected }?.label ?: uiText("Off")) { onPage("subs") } }
                        item { MenuRow(Icons.Rounded.AspectRatio, uiText("Aspect ratio"), uiText(fit.label)) { onPage("fit") } }
                    }
                    "quality" -> {
                        item { ChoiceRow(uiText("Auto"), !videoOverridden) { onQuality(null) } }
                        items(video) { c -> ChoiceRow(c.label, videoOverridden && c.selected) { onQuality(c) } }
                    }
                    "speed" -> items(SPEEDS) { s -> ChoiceRow(if (s == 1f) uiText("Normal") else speedLabel(s), s == speed) { onSpeed(s) } }
                    "audio" -> items(audio) { c -> ChoiceRow(c.label, c.selected) { onAudio(c) } }
                    "subs" -> {
                        item { ChoiceRow(uiText("Off"), !textOn) { onSubtitle(null) } }
                        items(text) { c -> ChoiceRow(c.label, c.selected) { onSubtitle(c) } }
                    }
                    "fit" -> items(VideoFit.entries) { f -> ChoiceRow(uiText(f.label), f == fit) { onFit(f) } }
                    "format" -> items(formats) { f -> ChoiceRow(formatLabel(f), f == format) { onFormat(f) } }
                }
            }
        }
    }
}

private fun Tracks.choices(type: Int, label: (Format) -> String): List<TrackChoice> {
    val out = mutableListOf<TrackChoice>()
    val seen = mutableSetOf<String>()
    for (group in groups) {
        if (group.type != type) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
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
private fun MenuRow(icon: ImageVector, label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = Color.White, modifier = Modifier.weight(1f))
        Text(value, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
        Icon(com.music.bitchord.ui.icons.BitChordIcons.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.5f))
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
private fun RoundButton(icon: ImageVector, description: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size((size * 0.58f).dp))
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
    onClick: () -> Unit,
) {
    val turn = remember { androidx.compose.animation.core.Animatable(0f) }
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
        val icon = Modifier.size((size * iconFraction).dp)
        Icon(
            androidx.compose.ui.res.painterResource(
                if (forward) com.music.bitchord.R.drawable.apple_video_seek_forward_arrow
                else com.music.bitchord.R.drawable.apple_video_seek_back_arrow,
            ),
            contentDescription = null,
            tint = Color.White,
            modifier = icon.graphicsLayer { rotationZ = turn.value },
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
    "hevc" -> "SDR (HEVC)"
    "avc" -> "SDR (H.264)"
    else -> format.uppercase(Locale.US)
}

/**
 * A picture as people name it: by its 16:9 size class, so a 3840x1600
 * scope film is "4K", not "1600p"; then the bitrate, and HDR when it is.
 */
private fun qualityLabel(f: Format): String {
    if (f.width <= 0 && f.height <= 0) return "Video"
    val cls = maxOf(f.height, (f.width * 9f / 16f).roundToInt())
    val name = when {
        cls >= 2000 -> "4K"
        cls >= 1400 -> "1440p"
        cls >= 1000 -> "1080p"
        cls >= 700 -> "720p"
        cls >= 520 -> "540p"
        cls >= 460 -> "480p"
        else -> "${cls}p"
    }
    val hdr = when (f.colorInfo?.colorTransfer) {
        C.COLOR_TRANSFER_ST2084 -> if (f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION) "  Dolby Vision" else "  HDR"
        C.COLOR_TRANSFER_HLG -> "  HLG"
        else -> if (f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION) "  Dolby Vision" else ""
    }
    val rate = if (f.bitrate > 0) "  ·  ${"%.1f".format(Locale.US, f.bitrate / 1_000_000f)} Mbps" else ""
    return name + hdr + rate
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

