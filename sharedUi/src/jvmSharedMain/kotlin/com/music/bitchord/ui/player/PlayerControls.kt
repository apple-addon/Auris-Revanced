package com.music.bitchord.ui.player

import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import com.music.bitchord.data.model.ArtistCredit
import com.music.bitchord.data.model.CreditSegment
import com.music.bitchord.data.model.creditSegments
import com.music.bitchord.ui.motion.AppMotion
import com.music.bitchord.ui.motion.pressFeedback
import com.music.bitchord.ui.motion.rememberMotionMode
import com.music.bitchord.ui.motion.rememberDecorativeMotionEnabled
import com.music.bitchord.sharedui.resources.*

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.KnownAtmos
import com.music.bitchord.data.NerdStats
import com.music.bitchord.data.listentogether.PartyMember
import com.music.bitchord.data.settings.MixBlend
import com.music.bitchord.data.settings.AutomixPanelState
import com.music.bitchord.playback.smart.TransitionEqShape
import com.music.bitchord.data.settings.SmartTrackFacts
import com.music.bitchord.data.settings.TrackAnalysisState
import com.music.bitchord.data.settings.AudioQuality
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.isLiveRadio
import com.music.bitchord.data.model.isRadioEpisode
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * How long the shuffle glyph ignores further taps after one lands.
 *
 * Toggling shuffle replaces the upcoming stretch of the live queue. A second
 * tap while that command is crossing the session boundary could otherwise ask
 * to undo work that has not landed yet. One tap is all a toggle can usefully
 * mean in that window, so the rest are dropped rather than queued behind it.
 */
private const val SHUFFLE_TAP_WINDOW_MS = 400L
/**
 * The same gate for AutoPlay, held longer because its work is heavier: the
 * toggle crosses to the playback service, tears down the in-flight suggestion
 * load, and then either strips AutoPlay's tracks out of the queue or goes back
 * to the network for a fresh set of them.
 */
private const val AUTOPLAY_TAP_WINDOW_MS = 700L

/**
 * "Playing from …", "Played by …" or the radio station — what the player is
 * playing *out of*, in the words the caption uses.
 */
@Composable
internal fun playbackOriginText(song: Song, playedBy: String?): String =
    playedBy?.let {
        stringResource(Res.string.played_by, it)
    } ?: song.radioName?.let {
        stringResource(Res.string.playing_radio, it)
    } ?: stringResource(
        Res.string.playing_from,
        song.playbackSource ?: song.albumName ?: stringResource(Res.string.queue),
    )

/**
 * The small caption naming what the player is playing out of — see
 * [playbackOriginText]. Tappable, back to that place.
 */
@Composable
internal fun PlaybackOriginCaption(
    text: String,
    onClick: () -> Unit,
    textAlign: TextAlign,
    /** Inside the touch target, so it widens what a finger can hit. */
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val alphas = LocalPlayerAlphas.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            shadow = Shadow(
                color = LocalPlayerInkGlow.current.value,
                offset = Offset(0f, 1f),
                blurRadius = 4f,
            ),
        ),
        color = ink.copy(alpha = alphas.tertiary),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(contentPadding),
    )
}

/**
 * "PLAYING FROM / <source>" at the top of the portrait player: back since
 * 2026-12-14 (user), shown only when Settings > Now Playing > Hide Song
 * Status is off. The labels are the ones the removed strip used.
 */
@Composable
internal fun PlayerOriginCaption(
    song: Song,
    playedBy: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlaybackOriginCaptionStacked(
        label = if (playedBy != null) {
            stringResource(Res.string.played_by_label)
        } else {
            stringResource(Res.string.playing_from_label)
        },
        title = playedBy
            ?: song.radioName
            ?: song.playbackSource
            ?: song.albumName
            ?: stringResource(Res.string.queue),
        onClick = onClick,
        modifier = modifier,
    )
}

/**
 * The caption above the credits, stacked the way the reference player sets it:
 * a small uppercase line naming what the source is ("PLAYING FROM", "PLAYED
 * BY"), and the source itself in a line of its own beneath.
 *
 * Two lines rather than one sentence because the source is the thing a finger
 * reaches for — naming what kind of thing it is makes the line read as a
 * heading rather than as prose, and the name can then be as long as it needs
 * without the label competing with it.
 */
@Composable
internal fun PlaybackOriginCaptionStacked(
    /** The heading: "Playing from", "Played by". Upper-cased here. */
    label: String,
    /** The playlist, album, station or listener. */
    title: String,
    onClick: () -> Unit,
    textAlign: TextAlign = TextAlign.Center,
    modifier: Modifier = Modifier,
) {
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val alphas = LocalPlayerAlphas.current
    val glow = LocalPlayerInkGlow.current.value
    val shadow = remember(glow) {
        Shadow(color = glow, offset = Offset(0f, 1f), blurRadius = 4f)
    }
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = PLAYER_GUTTER, vertical = 2.dp),
        horizontalAlignment = if (textAlign == TextAlign.Center) {
            Alignment.CenterHorizontally
        } else {
            Alignment.Start
        },
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.6.sp,
                shadow = shadow,
            ),
            // The heading is a signpost, not a title: it holds well under the
            // name's strength, which is what makes the pair read in one look.
            color = ink.copy(alpha = alphas.tertiary * 0.82f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                shadow = shadow,
            ),
            color = ink.copy(alpha = minOf(1f, alphas.secondary + 0.25f)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
    }
}

/**
 * The seek bar, with elapsed and remaining either side under it and
 * [centerLabel] — the quality badge — between them.
 */
@Composable
internal fun PlayerScrubber(
    /**
     * Where the handle is, read in here so the playhead's tick recomposes the
     * bar and its two times rather than the player the bar sits in.
     */
    shown: () -> Float,
    durationMs: Long,
    /** A version switch's wait, drawn along the bar — see [ThinSlider.loading]. */
    loading: Boolean,
    /** An analysed Automix handoff, drawn as a travelling sheen. */
    mixing: Boolean,
    transitionWindow: ClosedFloatingPointRange<Float>?,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    /** Whether the Automix panel is up, so the handoff's slice can say so. */
    transitionWindowInflated: Boolean = false,
    /** Opens the Automix panel from a hold on the handoff itself. */
    onTransitionWindowLongPress: (() -> Unit)? = null,
    centerLabel: @Composable BoxScope.() -> Unit = {},
) {
    val shown = shown()
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val alphas = LocalPlayerAlphas.current
    // Held as a State and read only inside the bar's draw: the blend republishes
    // every fade tick, and collecting it by value here would recompose the
    // scrubber and its labels thirty times a second for a change only the
    // canvas needs.
    val mixBlend = PlayerSettings.smartMixBlend.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    // The effect's colour, and *only* its colour: the panel republishes its
    // whole state on every tick of the planner, and the bar has no business
    // recomposing for a new BPM. Mapped to nullable and de-duplicated, this
    // emits when the handoff changes colour and at no other time.
    val effectAccent by remember {
        PlayerSettings.automixPanel
            .map { state -> effectAccentOf(state) }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    // One clock for the bar and the "Mixing" label, so they breathe on the same beat.
    val mixPulse = rememberMixPulse({ mixBlend.value }, enabled = !reduceAnimation)
    Column(Modifier.fillMaxWidth()) {
        ThinSlider(
            value = shown,
            onValueChange = onScrub,
            onValueChangeFinished = onScrubFinished,
            loading = loading,
            mixing = mixing,
            mixPulse = mixPulse,
            transitionWindow = transitionWindow,
            transitionWindowInflated = transitionWindowInflated,
            transitionAccent = effectAccent,
            onTransitionWindowLongPress = onTransitionWindowLongPress,
            activeColor = (LocalPlayerSeekbar.current ?: ink).copy(alpha = alphas.primary * BAR_OPACITY),
            inactiveColor = (LocalPlayerSeekbar.current ?: ink).copy(alpha = alphas.track),
            markerColor = (LocalPlayerSeekbar.current ?: ink).copy(alpha = alphas.primary * BAR_OPACITY),
            // Smaller than the player's default box, so the times can sit just
            // under the bar instead of well under it. 12dp of bar + 16dp of
            // reach is a 28dp target along a bar the width of the screen.
            activeHeight = SEEK_ACTIVE_HEIGHT,
            touchPadding = SEEK_TOUCH_PADDING,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Below the slider's own touch box, not inside it. That box is
                // [activeHeight] + 16dp tall on this bar, so its bottom edge
                // sits eight dp under the drawn bar — and the times, pulled up
                // under the bar, sat in it. A tap on "0:16" landed on the
                // slider and started a scrub. Laid out after the slider instead
                // of over it, they are out of its reach.
                .padding(top = SCRUBBER_LABEL_GAP)
                // Taller than the times, so the quality badge sits a little
                // lower than them and its tap target can fill the slot
                // (see [PlaybackQualityLabel]). A minimum rather than a fixed
                // height, so a large font scale grows it instead of clipping.
                .heightIn(min = SCRUBBER_LABEL_SLOT),
        ) {
            // Centred in the slot, on the same line as the badge between
            // them, as Apple's player sets the times and its quality pill.
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.CenterStart),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val timeStyle = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    shadow = Shadow(LocalPlayerInkGlow.current.value, blurRadius = 9f),
                )
                Text(
                    text = formatTime((shown * durationMs).toLong()),
                    style = timeStyle,
                    color = ink.copy(alpha = alphas.secondary * TIME_LABEL_ALPHA),
                )
                Text(
                    text = "-" + formatTime(durationMs - (shown * durationMs).toLong()),
                    style = timeStyle,
                    color = ink.copy(alpha = alphas.secondary * TIME_LABEL_ALPHA),
                )
            }
            // Pinned to the box's own centre rather than squeezed into the gap
            // between the two timestamps: that gap's width changes by a digit's
            // worth every time a minute rolls over. Cross-faded with "Mixing"
            // for as long as a blend holds the bar.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = 1f - mixPulse.cover },
            ) {
                centerLabel()
            }
            val mixingShown by remember { derivedStateOf { mixPulse.cover > 0f } }
            if (mixingShown) {
                MixingLabel(mixPulse, Modifier.align(Alignment.Center))
            }
        }
    }
}

/**
 * A live station's bar in the scrubber's place, as Apple's live radio draws
 * it: the track fading in from both ends to the word LIVE. Nothing to seek,
 * no times and no quality line; the same height as [PlayerScrubber], so the
 * controls under it stay where they are.
 */
@Composable
internal fun LiveStreamBar(modifier: Modifier = Modifier) {
    val ink = LocalPlayerSeekbar.current ?: LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val alphas = LocalPlayerAlphas.current
    val track = ink.copy(alpha = alphas.track)
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SEEK_ACTIVE_HEIGHT + SEEK_TOUCH_PADDING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .height(LIVE_BAR_HEIGHT)
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(track, track.copy(alpha = 0f))),
                        RoundedCornerShape(LIVE_BAR_HEIGHT / 2),
                    ),
            )
            Text(
                text = "LIVE",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                ),
                color = ink.copy(alpha = alphas.secondary),
                modifier = Modifier.padding(horizontal = 14.dp),
            )
            Box(
                Modifier
                    .weight(1f)
                    .height(LIVE_BAR_HEIGHT)
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(track.copy(alpha = 0f), track)),
                        RoundedCornerShape(LIVE_BAR_HEIGHT / 2),
                    ),
            )
        }
        Spacer(Modifier.padding(top = SCRUBBER_LABEL_GAP).height(SCRUBBER_LABEL_SLOT))
    }
}

private val LIVE_BAR_HEIGHT = 6.dp

/** The seek bar's invisible reach above and below its drawn bar. See [ThinSlider]'s `touchPadding`. */
internal val SEEK_TOUCH_PADDING = 16.dp

/** The seek bar's height while held: [ThinSlider]'s default `activeHeight`. */
internal val SEEK_ACTIVE_HEIGHT = 12.dp

/** The space between the seek bar's touch box and the labels under it. */
internal val SCRUBBER_LABEL_GAP = 0.dp

/**
 * How tall the slot under the seek bar is, and so how tall the quality badge's
 * tap target is.
 *
 * The badge used to get only its glyph row, about 17dp, 2dp below a seek box
 * the width of the screen. A tap aimed at the word that landed a little high
 * started a scrub, and the scrub starts on the finger going down. 28dp gives
 * the badge a target as tall as the seek box above it.
 */
internal val SCRUBBER_LABEL_SLOT = 22.dp

/**
 * How much taller the scrubber is for [SCRUBBER_LABEL_SLOT] than it was when
 * the slot only wrapped the times (about 17dp). The portrait deck takes this
 * back out of the gap above the transport, so the buttons stay put.
 */
internal val SCRUBBER_SLOT_GROWTH = 11.dp

/**
 * What the times and badge gave back on 2026-12-12 to sit closer to the bar
 * (gap 2 -> 0 and slot 28 -> 22dp). The deck keeps its height: this goes to
 * the gaps round the transport, so the cover and credits do not move.
 */
internal val SCRUBBER_SLOT_SAVED = 8.dp

/** The quality badge's room under itself in its slot: (22 - ~16dp line) / 2. */
internal val QUALITY_BADGE_PAD_BELOW = 3.dp

/** The volume bar's drawn track below the top of its touch box: (3 + 22 - 2) / 2. */
internal val VOLUME_TRACK_INSET = 11.5.dp

/** Space either side of the quality badge's word, inside its tap target. */
internal val QUALITY_BADGE_TAP_PADDING = 16.dp

/** The colour the panel draws the handoff's effect in: violet for tone, amber for a filter ride. */
private val AUTOMIX_EQ_ACCENT = Color(0xFFC084FC)
private val AUTOMIX_FILTER_ACCENT = Color(0xFFF5A524)

/**
 * The effect colour for the transition window, or null when nothing is shaped.
 *
 * Null rather than a neutral colour, so the bar keeps its ordinary marker when
 * there is nothing to report. A flat tone shape with no filter ride is not an
 * effect: it is the track arriving as it was recorded.
 */
private fun effectAccentOf(state: AutomixPanelState): Color? {
    val eq = state.plan.eq.takeIf { it.isNotBlank() }
        ?.let { name -> TransitionEqShape.entries.firstOrNull { it.name == name } }
    if (eq != null && !eq.isFlat) return AUTOMIX_EQ_ACCENT
    if (state.plan.filterSweep > 0.0) return AUTOMIX_FILTER_ACCENT
    return null
}

/**
 * "Mixing", in the quality badge's place while an Automix blend runs, breathing on the same
 * beat as the bar above it. Its opacity is read in a graphics layer, so the pulse redraws the
 * label every frame without recomposing it. Plain text in the badge's own type, no icon.
 * The shadow is the theme's halo, not a fixed white haze: over bright artwork the ink is
 * dark and needs lifting, and a white glow around white ink would read as grey fog.
 */
@Composable
private fun MixingLabel(pulse: MixPulse, modifier: Modifier = Modifier) {
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val alphas = LocalPlayerAlphas.current
    Text(
        text = stringResource(Res.string.mixing),
        modifier = modifier.graphicsLayer { alpha = pulse.cover * pulse.alpha(1f, restShare = MIXING_LABEL_REST) },
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = (MaterialTheme.typography.labelMedium.fontSize.value + 1).sp,
            shadow = Shadow(LocalPlayerInkGlow.current.value, blurRadius = 9f),
        ),
        color = ink.copy(alpha = alphas.secondary),
        maxLines = 1,
    )
}

/** The label dips only to half between beats: text fading further stops reading as a word. */
private const val MIXING_LABEL_REST = 0.5f

/**
 * The bars are drawn at eighty per cent.
 *
 * Fully opaque, a filled track reads as a printed line rather than as a
 * level; Apple's own bars are not quite solid, and neither are these.
 *
 * The number is off the reference player's own screen: its seek bar's filled
 * part sits at 205 of 255 against the backdrop, which is four fifths of the
 * range, where this one was drawn a shade brighter.
 */
private const val BAR_OPACITY = 0.81f

/**
 * The volume bar, which the reference player draws at half strength.
 *
 * The volume row is a courtesy under the transport, and the reference player
 * treats it as one: its bar is a hairline at half the opacity of the seek
 * bar's, where this one was drawn as a second progress bar at nearly the
 * seek bar's own weight. It is the loudest-looking thing on the screen after
 * the artwork, and it is the one thing on it that has nothing to do with the
 * music.
 */
private const val VOLUME_BAR_OPACITY = 0.49f

/**
 * The elapsed and remaining times, which the reference player keeps quiet.
 *
 * Measured off its own screen: the two timestamps sit at about a third of the
 * range against the backdrop, well under the artist above them, so they read
 * as the quietest writing on the screen rather than as a second pair of
 * labels. These were drawn at nearly two thirds, which is why the bottom of
 * this screen looked busier than the reference one's.
 */
private const val TIME_LABEL_ALPHA = 0.5f

/**
 * The quality badge, which the reference player writes quietly.
 *
 * Measured off its own screen: the badge sits at about 0.57 of the range
 * against the backdrop — dimmer than the artist above it and far dimmer than
 * the timestamps beside it. This one was drawn at the full secondary strength,
 * which put the smallest word on the screen in the brightest ink.
 */
private const val QUALITY_BADGE_ALPHA = 0.82f

/**
 * Sends the per-song rendition switch to the app hosting the player.
 *
 * Null where the platform has no playback service to switch, in which case the
 * badge keeps its ordinary look.
 */
val LocalRenditionSwitch = compositionLocalOf<((Boolean) -> Unit)?> { null }

/** Opens the Audio Pipeline over the player: what a hold on the quality badge does. */
val LocalOpenAudioPipeline = compositionLocalOf<(() -> Unit)?> { null }

/**
 * The quality badge between the timestamps — "Lossless", "Hi-Res", a loading
 * shimmer while a lossless source is still being looked for.
 *
 * The badge is also the switch: a tap re-opens the track in the other
 * rendition it has, and the "›" after it says that there is one. The stats
 * that used to open on a tap of the badge open on a *hold* instead — see
 * [QUALITY_STATS_HOLD_MS] — because a tap that means two different things
 * means neither.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlaybackQualityLabel(
    song: Song,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    val wifiQuality by PlayerSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by PlayerSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val metered by PlayerSettings.meteredConnection.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    // Whether this playback session is even asking for a lossless stream — the
    // same computation SourceResolver.requestForNow() makes, mirrored here so
    // "Loading lossless" only appears when a lossless fetch is actually in
    // flight, not on every buffering YouTube track.
    val effectiveQuality = if (metered == true) cellularQuality else wifiQuality
    // Whether a module is still racing YouTube for this exact track — see
    // [NerdStats.racingLossless]. YouTube can win that race and already be
    // playing while the module lookup is still running detached, and the badge
    // should keep saying "loading" through that stretch rather than going
    // blank only to possibly say "loading" again a moment later.
    val racingLossless by NerdStats.racingLossless.collectAsStateWithLifecycle()
    // The rendition switch. The cue sits after the badge, because the badge
    // itself says what is playing and the cue says that there is another
    // answer to ask for — two different claims, and the cue only appears when
    // there is one.
    val switchRendition = LocalRenditionSwitch.current
    // A playing Atmos stream can always switch down to lossless; a lossless
    // stream offers the switch only when an Atmos mix is known to exist: from
    // the song's own data, or from anywhere else it was ever learnt.
    val knownAtmos by remember(song.videoId) {
        KnownAtmos.revision.map { KnownAtmos.isKnown(song.videoId) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(KnownAtmos.isKnown(song.videoId))
    val renditionSwitchable = switchRendition != null &&
        (nerdStats?.isDolbyAtmos == true ||
            ((song.atmosAvailable || knownAtmos) && nerdStats?.isLossless == true))
    // A tap switches the rendition (Dolby Atmos <-> lossless) where there is
    // another one; a hold opens the Audio Pipeline. No stats card any more.
    val openPipeline = LocalOpenAudioPipeline.current
    // The music plays on while the other rendition loads, so the badge itself
    // says the tap was taken: dimmed until it names the new one.
    var switching by remember(song.videoId, nerdStats?.isDolbyAtmos) { mutableStateOf(false) }
    LaunchedEffect(switching) {
        if (switching) {
            delay(SWITCHING_HINT_MS)
            switching = false
        }
    }
    val badgeAlpha by animateFloatAsState(if (switching) 0.45f else 1f, label = "rendition")
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier.graphicsLayer { alpha = badgeAlpha }.combinedClickable(
                enabled = renditionSwitchable || openPipeline != null,
                onClick = {
                    // The badge states what is playing; the tap asks for the
                    // other mix of the same recording, at the same position.
                    if (renditionSwitchable) {
                        switching = true
                        switchRendition?.invoke(nerdStats?.isDolbyAtmos != true)
                    }
                },
                onLongClick = openPipeline,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LosslessOrStats(
                isLoading = isLoading,
                stillRacing = song.videoId in racingLossless,
                losslessRequested = effectiveQuality == AudioQuality.LOSSLESS ||
                    effectiveQuality == AudioQuality.DOLBY,
                effectiveQuality = effectiveQuality,
                nerdStats = nerdStats,
                modifier = Modifier,
            )
            if (renditionSwitchable) {
                Text(
                    text = "\u203A",
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalPlayerAccent.current ?: LocalPlayerInk.current.value,
                    modifier = Modifier.padding(start = 3.dp),
                )
            }
        }
    }
}

/**
 * How long the quality badge has to be held for the stats to open.
 *
 * A second, so that a tap — which switches the rendition — is never mistaken
 * for a hold, and so that a hold is deliberate rather than a brush on the way
 * past the badge.
 */
private const val QUALITY_STATS_HOLD_MS = 1_000L

/** The longest the badge stays dimmed for a switch that never lands. */
private const val SWITCHING_HINT_MS = 11_000L

/**
 * The badge's two gestures: a tap switches the rendition, a hold opens the
 * stats.
 *
 * Written by hand rather than with `combinedClickable`, because the platform's
 * long-press threshold is half a second — too short to tell a hold from a
 * slow tap, and the badge now has two meanings to tell apart.
 */
@Composable
private fun Modifier.qualityBadgeGestures(
    onHold: () -> Unit,
    onTap: () -> Unit,
): Modifier {
    // The gestures are read through remembered state, so a recomposition
    // mid-gesture cannot leave the player answering an older question.
    val hold by rememberUpdatedState(onHold)
    val tap by rememberUpdatedState(onTap)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            // Wait for the finger to come up.  A timeout means it was held
            // for the whole second, which is the hold; an early release is a
            // tap.
            var released = false
            try {
                withTimeout(QUALITY_STATS_HOLD_MS) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.any { it.changedToUpIgnoreConsumed() }) {
                            released = true
                            break
                        }
                    }
                }
            } catch (timeout: TimeoutCancellationException) {
                released = false
            }
            if (released) tap() else hold()
        }
    }
}



/**
 * Stats for nerds, on the foot of the sleeve: the measured stream, and under
 * it what Automix's analysis is doing. Nothing at all while the setting is off.
 */
@Composable
internal fun SleeveNerdStats(
    song: Song,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val showNerdStats by PlayerSettings.showNerdStats.collectAsStateWithLifecycle()
    if (!showNerdStats) return
    // Its own switch rather than riding on [showNerdStats]: the measured line
    // above answers "what is playing", this one answers "what is the app doing
    // about the next song", and either is worth having without the other.
    val showNextStatus by PlayerSettings.showNextTrackStatus.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    val smartFadeOn by PlayerSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    val smartAnalysis by PlayerSettings.smartAnalysis.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    // The blend in flight, if there is one. Once there is, the indicator beats
    // on the blend's own grid; before that it beats on the tempo the analyser
    // measured for the track that is playing.
    val liveBlend by PlayerSettings.smartMixBlend.collectAsStateWithLifecycle()
    // A party doesn't mix, and doesn't analyse for one either — see
    // [com.music.bitchord.playback.CrossfadeController]. So the two flows above
    // simply stop moving there, and the stats line has to say why rather than
    // leave their last values on screen as if they still described something.
    //
    // Read off the party rather than published as a third flow: it is the same
    // fact the controller and the analyzer each read for themselves, and a
    // mirror of it could only ever disagree.
    val inParty by remember {
        PlayerPlatform.host.party.map { it.inParty }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = PlayerPlatform.host.party.value.inParty)
    // One clock for everything that beats with Automix, so the dot below and
    // the scrubber's fill never drift out of step with each other.
    val preview = rememberPreviewBlend(song.videoId, smartAnalysis.currentFacts.bpm)
    val automixLive = smartFadeOn && showNextStatus && !inParty && !song.isVideo && isPlaying
    val pulse = rememberMixPulse(
        { if (automixLive) (liveBlend ?: preview) else null },
        // Reduced motion keeps the indicator, and keeps it still: the dot is
        // drawn at a steady brightness instead of breathing on the beat.
        enabled = !reduceAnimation,
    )
    // A plain white line reads fine over the usual dark tile, but a light
    // stretch of an animated cover — sky, snow, a pale sleeve — washes it out
    // entirely. The shadow costs nothing on a dark background and is what
    // keeps it legible on a bright one.
    val nerdStyle = MaterialTheme.typography.labelSmall.copy(
        shadow = Shadow(
            color = Color.Black.copy(alpha = 0.55f),
            offset = Offset(0f, 1f),
            blurRadius = 4f,
        ),
    )
    // What the analyser found, and what it has planned to do with it. Both are
    // optional: a track nothing has looked at yet reports neither.
    val currentFacts = smartAnalysis.currentFacts
    val nextFacts = smartAnalysis.nextFacts
    val currentFactsText = factsText(currentFacts)
    val nextFactsText = factsText(nextFacts)
    val factsLine = when {
        currentFactsText != null && nextFactsText != null ->
            "$currentFactsText  →  $nextFactsText"
        currentFactsText != null -> currentFactsText
        nextFactsText != null -> stringResource(Res.string.automix_next_facts, nextFactsText)
        else -> null
    }
    val plannedBarsText = smartAnalysis.plannedBars.takeIf { it > 0 }
        ?.let { stringResource(Res.string.automix_planned_bars, it) }
    val plannedStyleText = smartAnalysis.style.takeIf { it.isNotBlank() }
        ?.let { plannedStyleLabel(it) }
    val plannedLine = when {
        plannedBarsText != null && plannedStyleText != null -> "$plannedBarsText · $plannedStyleText"
        else -> plannedBarsText ?: plannedStyleText
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        nerdStats?.describe()?.let { stats ->
            Text(
                text = stats,
                style = nerdStyle,
                color = ink.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        // Only when Automix is actually switched on: otherwise this would
        // report on analysis nothing is going to use, which is noise rather
        // than a stat.
        if (smartFadeOn && showNextStatus) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // The indicator: Automix is awake and working. Hidden where it
                // is not running at all — a party, or actual video playback.
                if (!inParty && !song.isVideo) {
                    AutomixBeatDot(pulse, ink)
                }
                Text(
                    // Both sides always named, even when they agree, so the line
                    // reads the same way every time and the eye can find the half
                    // it wants without re-parsing the sentence.
                    text = when {
                        // Ahead of the video case because it is the broader one:
                        // in a party nothing is analysed for any song, video or
                        // not, so naming the video limitation there would describe
                        // a rule that is not the one in force.
                        inParty -> stringResource(Res.string.automix_stopped_in_party)
                        // Actual video playback only. A music-video row converted
                        // to an audio-only stream is still video-origin but is
                        // audio now, and Automix runs on it.
                        song.isVideo ->
                            stringResource(Res.string.automix_not_supported_video)
                        else -> stringResource(
                            Res.string.automix_analysis_status,
                            smartAnalysis.current.localizedLabel(),
                            smartAnalysis.next.localizedLabel(),
                        )
                    },
                    style = nerdStyle,
                    // Dimmer than the measured line above it: that one describes
                    // the audio, this one describes the app, and the ranking
                    // should show.
                    color = ink.copy(alpha = 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            factsLine?.let { facts ->
                Text(
                    text = facts,
                    style = nerdStyle,
                    color = ink.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            plannedLine?.let { planned ->
                Text(
                    text = planned,
                    style = nerdStyle,
                    color = ink.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * The dot that says Automix is awake.
 *
 * It beats on the same clock as the scrubber's fill — the blend's own grid
 * once a blend is running, the analysed tempo of the playing track before
 * that — so what the listener sees is the tempo Automix is working to. The
 * brightness is read in a graphics layer, so the pulse redraws the dot every
 * frame without recomposing anything around it.
 */
@Composable
private fun AutomixBeatDot(pulse: MixPulse, ink: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(6.dp)
            .graphicsLayer { alpha = pulse.alpha(AUTOMIX_DOT_ALPHA, restShare = AUTOMIX_DOT_REST) }
            .clip(CircleShape)
            .background(ink.copy(alpha = 0.9f)),
    )
}

/** The dot's brightest point, on the beat. */
private const val AUTOMIX_DOT_ALPHA = 0.95f

/** How far it dips between beats: enough to read as a pulse, not enough to vanish. */
private const val AUTOMIX_DOT_REST = 0.35f

/**
 * A stand-in beat grid for the indicator, for the time before a blend exists.
 *
 * The real grid arrives with the blend. Until then the indicator beats on the
 * tempo the analyser measured for the track that is playing, so the tempo on
 * screen is the one Automix is working to rather than a decorative flicker.
 * A track whose tempo is not known yet gets a slow breath instead of a beat.
 */
@Composable
private fun rememberPreviewBlend(trackId: String, bpm: Double): MixBlend {
    // Re-taken per track: the new track's grid starts from now, which is as
    // close to its first beat as anything knows.
    val anchor = remember(trackId) { System.nanoTime() }
    val beatMs = remember(bpm) {
        if (bpm <= 0.0) 0f else (60_000.0 / bpm.coerceIn(40.0, 220.0)).toFloat()
    }
    return remember(trackId, beatMs) {
        MixBlend(beatMs = beatMs, beatAnchorNanos = anchor, playing = true)
    }
}

/**
 * The tempo and key of one side of the transition, or null when neither is
 * known.
 *
 * A tempo of zero is not a tempo of nought beats per minute: the analyser
 * simply has not found one, and printing a zero would be a claim it never
 * made.
 */
@Composable
private fun factsText(facts: SmartTrackFacts): String? {
    val bpmText = facts.bpm.takeIf { it > 0.0 }
        ?.let { stringResource(Res.string.automix_bpm, it.roundToInt()) }
    val keyText = facts.key.trim().takeIf { it.isNotEmpty() }
        ?.let { stringResource(Res.string.automix_key, it) }
    return listOfNotNull(bpmText, keyText).takeIf { it.isNotEmpty() }
        ?.joinToString(" · ")
}

/** How the next blend will be run, in words. */
@Composable
private fun plannedStyleLabel(style: String): String = when (style) {
    "DJ_BLEND" -> stringResource(Res.string.automix_style_dj_blend)
    "DJ_FILTER" -> stringResource(Res.string.automix_style_dj_filter)
    "GAPLESS" -> stringResource(Res.string.automix_style_gapless)
    "EQUAL_POWER" -> stringResource(Res.string.automix_style_equal_power)
    // Anything else is a style added after this was written: say its own
    // name rather than claiming a label it does not have.
    else -> style
}

/**
 * Previous, play/pause, next.
 *
 * [compact] is the landscape player on a phone, where the portrait player's
 * 100dp play target is a third of the window's height on its own.
 */
@Composable
internal fun TransportRow(
    isPlaying: Boolean,
    /** While the stream resolves and buffers, the play glyph would be a lie. */
    isLoading: Boolean,
    /**
     * Lit whenever back has something to do — a track to step to, or enough
     * elapsed to restart this one. Faded and inert, not removed, while a party
     * host holds the controls: the transport keeps its shape either way.
     */
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    compact: Boolean = false,
    /** Rounds the transport polygons; see [DEFAULT_TRANSPORT_SMOOTHNESS]. */
    smoothness: Float = DEFAULT_TRANSPORT_SMOOTHNESS,
    /**
     * The gap between the three buttons.
     *
     * The portrait player's own gap is the reference one, and the portrait
     * screen is narrow enough for it. A landscape phone is twice as wide and
     * the same gap leaves the three buttons bunched at one edge of the column,
     * so the caller widens it there.
     */
    spacing: Dp = TRANSPORT_SPACING,
    /**
     * What the row drives: a track (previous/next), a live station (one
     * stop/play button, as Apple's live radio has) or an episode/interview
     * (skip back and forward by [skipSeconds]; [onPrevious] and [onNext] are
     * those skips).
     */
    kind: TransportKind = TransportKind.TRACK,
    skipSeconds: Int = 10,
    modifier: Modifier = Modifier,
) {
    // The play glyph is back at the size it had before the transport was
    // copied out at 74dp: 38dp, with the 92dp touch box it always had. The
    // triangle is then 30.5 x 34.2dp — the reference player draws one 92px
    // across on the same screen, so this is the same picture at the size the
    // button is meant to be. A hit target is not a picture of one, and the
    // reach stays where it was.
    //
    // Everything else about the row is untouched: the skips at 53dp, the
    // SpaceAround spacing and the touch boxes.
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    // The reference player's own geometry, measured off its pause: an 87px
    // bar pair on the same 1080px-wide screen the skip pair sits 125px across
    // on. On this grid that is a 30dp play box — the pause spans 23.4 of the
    // 24 units, so 30dp draws 29dp of bar — and a 51dp skip at 0.80 of the
    // box's height. The touch boxes stay where they were: a hit target is not
    // a picture of one.
    val playSize = 30.dp
    val playTouch = if (compact) 76.dp else 92.dp
    val skipSize = if (compact) 44.dp else PLAYER_SKIP_ICON_SIZE
    Row(
        // The gap that puts the three buttons' centres 263px apart on a
        // 1080px screen, as the reference does: the boxes are 53dp and 92dp,
        // so 15dp between them lands the skips either side of the play button
        // rather than out at the edges the way SpaceAround spread them.
        modifier = modifier.wrapContentWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (kind == TransportKind.LIVE) {
            // A live station has nothing before or after it: one button,
            // stop while it plays and play while it is stopped.
            if (isLoading) {
                Box(Modifier.size(playTouch), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ink, strokeWidth = 3.dp, modifier = Modifier.size(playSize))
                }
            } else if (isPlaying) {
                StopGlyph(
                    size = playSize,
                    touchSize = playTouch,
                    contentDescription = stringResource(Res.string.pause),
                    onClick = onPlayPause,
                )
            } else {
                TransportGlyph(
                    shape = TransportShape.PLAY,
                    contentDescription = stringResource(Res.string.play),
                    size = playSize,
                    touchSize = playTouch,
                    smoothness = smoothness,
                    onClick = onPlayPause,
                    haptic = Haptic.Resume,
                )
            }
            return@Row
        }
        if (kind == TransportKind.EPISODE) {
            SkipSecondsGlyph(
                forward = false,
                seconds = skipSeconds,
                size = skipSize,
                touchSize = PLAYER_SKIP_TOUCH_SIZE,
                onClick = onPrevious,
                enabled = previousEnabled,
            )
        } else TransportGlyph(
            shape = TransportShape.PREVIOUS,
            contentDescription = stringResource(Res.string.widget_previous),
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            smoothness = smoothness,
            onClick = onPrevious,
            enabled = previousEnabled,
            haptic = Haptic.SkipPrevious,
        )
        if (isLoading) {
            // Same footprint as the play/pause target — a smaller box here
            // would shunt everything below it on every load.
            Box(Modifier.size(playTouch), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = ink,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(playSize),
                )
            }
        } else {
            TransportGlyph(
                shape = if (isPlaying) TransportShape.PAUSE else TransportShape.PLAY,
                contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                size = playSize,
                touchSize = playTouch,
                smoothness = smoothness,
                onClick = onPlayPause,
                haptic = if (isPlaying) Haptic.Pause else Haptic.Resume,
            )
        }
        if (kind == TransportKind.EPISODE) {
            SkipSecondsGlyph(
                forward = true,
                seconds = skipSeconds,
                size = skipSize,
                touchSize = PLAYER_SKIP_TOUCH_SIZE,
                onClick = onNext,
                enabled = nextEnabled,
            )
        } else TransportGlyph(
            shape = TransportShape.NEXT,
            contentDescription = stringResource(Res.string.widget_next),
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            smoothness = smoothness,
            onClick = onNext,
            enabled = nextEnabled,
            haptic = Haptic.SkipNext,
        )
    }
}

/** What [TransportRow] drives. */
enum class TransportKind { TRACK, LIVE, EPISODE }

/** Which [TransportKind] a row in the player is. */
internal fun Song.transportKind(): TransportKind = when {
    isLiveRadio -> TransportKind.LIVE
    isRadioEpisode -> TransportKind.EPISODE
    else -> TransportKind.TRACK
}

/** Apple's live-radio stop: a rounded square in the play button's place. */
@Composable
private fun StopGlyph(
    size: Dp,
    touchSize: Dp,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(touchSize)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.play(Haptic.Pause)
                onClick()
            }
            .clearAndSetSemantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .pressFeedback(interaction)
                .drawBehind {
                    val side = this.size.minDimension * 0.92f
                    drawRoundRect(
                        color = ink,
                        topLeft = androidx.compose.ui.geometry.Offset(
                            (this.size.width - side) / 2f,
                            (this.size.height - side) / 2f,
                        ),
                        size = androidx.compose.ui.geometry.Size(side, side),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(side * 0.16f),
                    )
                },
        )
    }
}

/**
 * Skip back or forward by [seconds]: a circular arrow with the number in it,
 * the way Apple's episode player draws its 30-second skips.
 */
@Composable
internal fun SkipSecondsGlyph(
    forward: Boolean,
    seconds: Int,
    size: Dp,
    touchSize: Dp,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color? = null,
) {
    val haptics = rememberHaptics()
    val ink = tint ?: LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val alpha by animateFloatAsState(if (enabled) 1f else 0.3f, label = "skipAlpha")
    val interaction = remember { MutableInteractionSource() }
    val label = if (forward) "Forward $seconds seconds" else "Back $seconds seconds"
    Box(
        modifier = Modifier
            .size(touchSize)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                haptics.play(if (forward) Haptic.SkipNext else Haptic.SkipPrevious)
                onClick()
            }
            .clearAndSetSemantics { this.contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val glyphSize = size * 0.86f
        Box(
            Modifier
                .size(glyphSize)
                .pressFeedback(interaction)
                .drawBehind { drawSkipArrow(ink.copy(alpha = alpha), forward) },
            contentAlignment = Alignment.Center,
        ) {
            val density = LocalDensity.current
            Text(
                text = seconds.toString(),
                color = ink.copy(alpha = alpha),
                fontWeight = FontWeight.SemiBold,
                fontSize = with(density) { (glyphSize * if (seconds >= 100) 0.27f else 0.34f).toSp() },
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.offset(y = glyphSize * 0.02f),
            )
        }
    }
}

/**
 * The circle of [SkipSecondsGlyph]: 300 degrees of arc, open at the top on
 * the side the arrow points to, the arrowhead at the top.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSkipArrow(color: Color, forward: Boolean) {
    val stroke = size.minDimension * 0.085f
    val radius = size.minDimension / 2f - stroke
    val cx = size.width / 2f
    val cy = size.height / 2f
    val top = androidx.compose.ui.geometry.Offset(cx - radius, cy - radius)
    val box = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
    // Clockwise from one o'clock round to twelve for forward; the mirror of
    // that for back.
    drawArc(
        color = color,
        startAngle = if (forward) -30f else -150f,
        sweepAngle = if (forward) 300f else -300f,
        useCenter = false,
        topLeft = top,
        size = box,
        style = androidx.compose.ui.graphics.drawscope.Stroke(
            width = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        ),
    )
    val head = stroke * 2.1f
    val dir = if (forward) 1f else -1f
    val tipX = cx + dir * head * 0.9f
    val tipY = cy - radius
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(tipX, tipY)
        lineTo(cx - dir * head * 0.2f, tipY - head * 0.85f)
        lineTo(cx - dir * head * 0.2f, tipY + head * 0.85f)
        close()
    }
    drawPath(path, color)
}

/** The volume bar between its two speaker glyphs. */
@Composable
internal fun VolumeRow(
    /**
     * Read inside the row, so the level's tween recomposes the row alone rather
     * than the whole player around it.
     */
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val alphas = LocalPlayerAlphas.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = PlayerIcons.VolumeLow.painter(),
            contentDescription = null,
            tint = ink.copy(alpha = alphas.tertiary),
            modifier = Modifier
                .size(VOLUME_ICON_SIZE),
        )
        Spacer(Modifier.width(10.dp))
        ThinSlider(
            value = value(),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            // Thinner than the seek bar, and thinner than it used to be: the
            // volume row is a courtesy under the transport, and at the seek
            // bar's weight it read as a second progress bar.
            idleHeight = VOLUME_IDLE_HEIGHT,
            activeHeight = VOLUME_ACTIVE_HEIGHT,
            activeColor = (LocalPlayerSeekbar.current ?: ink).copy(alpha = alphas.primary * VOLUME_BAR_OPACITY),
            inactiveColor = (LocalPlayerSeekbar.current ?: ink).copy(alpha = alphas.track),
            markerColor = (LocalPlayerSeekbar.current ?: ink).copy(alpha = alphas.primary * VOLUME_BAR_OPACITY),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        Icon(
            painter = PlayerIcons.VolumeHigh.painter(),
            contentDescription = null,
            tint = ink.copy(alpha = alphas.tertiary),
            modifier = Modifier
                .size(VOLUME_ICON_SIZE),
        )
    }
}

/**
 * The speakers either side of the volume bar.
 *
 * Eleven dp on the reference player's own row, measured against the 1080px
 * screen both players were shot on: the volume row is a courtesy under the
 * transport, not a second set of transport buttons, and at the size of the
 * row's glyphs it read as one.
 */
private val VOLUME_ICON_SIZE = 12.dp

/** The volume bar at rest, and while a finger is on it. */
private val VOLUME_IDLE_HEIGHT = 2.dp
private val VOLUME_ACTIVE_HEIGHT = 3.dp

/**
 * The green a route wears while the music is on it.
 *
 * Not the artwork ink: this is a state of the *device*, true whatever cover is
 * playing, and it has to read as the same green on every one of them.
 */
internal val CAST_CONNECTED_GREEN = Color(0xFF32D74B)

/**
 * Lyrics, AirPlay, and the queue — the row both layouts end on.
 *
 * Lyrics and queue are the two things that are true of the player in every
 * state, so they are simply always here. The centre glyph is AirPlay normally,
 * and the three playback modes while the queue is up, since that is when they
 * are what you are about to reach for.
 *
 * The queue's own glyph carries the mode, so the row says which of shuffle,
 * repeat and autoplay is on without a second row of controls over the artwork.
 * The centre keeps [outputActive]: a route connected is the one state the
 * AirPlay mark has, and it is green while it holds.
 */
@Composable
internal fun PlayerActionRow(
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onOpenOutput: () -> Unit,
    /** The sound is on a receiver rather than this device — see [CAST_CONNECTED_GREEN]. */
    outputActive: Boolean = false,
    /**
     * Where the platform has an equalizer, the output button becomes it: a
     * tap opens the equalizer and a hold opens the output drawer.
     */
    onOpenEqHub: (() -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Apple's spacing: the outer glyphs' centres sit 27 % of the screen's
        // width either side of its centre (249 / 540 / 830 px of 1080,
        // measured 2026-12-12), which on the player's row is
        // [BOTTOM_ACTION_HALF_SPAN] of its width. Ours sat at 200 / 878.
        val halfSpan = maxWidth * BOTTOM_ACTION_HALF_SPAN
        val edgeInset = (maxWidth / 2 - halfSpan - BOTTOM_ACTION_SIZE / 2).coerceAtLeast(0.dp)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = edgeInset),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomGlyph(
                icon = PlayerIcons.Lyrics,
                contentDescription = stringResource(if (lyricsOpen) Res.string.close_lyrics else Res.string.open_lyrics),
                // Lyrics and the queue are two things to show in one place, so
                // opening either closes the other; lit to say which is up.
                onClick = onToggleLyrics,
                highlighted = lyricsOpen,
            )
            // The centre stays itself with the queue open, as Apple's AirPlay
            // does: shuffle, repeat and autoplay are the queue's own pills,
            // at the head of the queue (see [QueueModePills]).
            if (onOpenEqHub != null) BottomGlyph(
                icon = PlayerIcons.EqHub,
                contentDescription = "Equalizer",
                onClick = onOpenEqHub,
                onLongClick = onOpenOutput,
                tint = if (outputActive) CAST_CONNECTED_GREEN else null,
            ) else BottomGlyph(
                icon = PlayerIcons.AirPlay,
                contentDescription = stringResource(Res.string.audio_output),
                onClick = onOpenOutput,
                // Green is a route, not a menu: while the sound is on
                // this device the mark stays in the row's own ink.
                tint = if (outputActive) CAST_CONNECTED_GREEN else null,
            )
            BottomGlyph(
                icon = PlayerIcons.Queue,
                contentDescription = stringResource(Res.string.up_next),
                onClick = onToggleQueue,
                highlighted = queueOpen,
                haptic = if (queueOpen) Haptic.Tap else Haptic.Expand,
            )
        }
    }
}

/** See [PlayerActionRow]: the outer glyphs' distance from the centre, per row width. */
private const val BOTTOM_ACTION_HALF_SPAN = 0.319f

/**
 * Shuffle, repeat and autoplay, as the three equal pills Apple puts at the
 * head of its queue. Lit is a light fill with a dark glyph; off is a
 * translucent pill with a white one.
 */
@Composable
internal fun QueueModePills(
    shuffleEnabled: Boolean,
    repeatMode: Int,
    autoplayEnabled: Boolean,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    locked: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(QUEUE_PILL_GAP)) {
        QueueModePill(
            icon = PlayerIcons.Shuffle,
            label = null,
            contentDescription = stringResource(if (shuffleEnabled) Res.string.shuffle_on else Res.string.shuffle_off),
            on = shuffleEnabled,
            enabled = !locked,
            haptic = if (shuffleEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
            onClick = onToggleShuffle,
            tapWindowMs = SHUFFLE_TAP_WINDOW_MS,
            modifier = Modifier.weight(1f),
        )
        QueueModePill(
            icon = if (repeatMode == RepeatModes.ONE) PlayerIcons.RepeatOne else PlayerIcons.Repeat,
            label = null,
            contentDescription = when (repeatMode) {
                RepeatModes.ONE -> stringResource(Res.string.repeat_one)
                RepeatModes.ALL -> stringResource(Res.string.repeat_all)
                else -> stringResource(Res.string.repeat_off)
            },
            on = repeatMode != RepeatModes.OFF,
            enabled = !locked,
            // Three states: leaving off rises, returning to off falls, and
            // the step between the two repeat modes is a selection.
            haptic = when (repeatMode) {
                RepeatModes.OFF -> Haptic.ToggleOn
                RepeatModes.ONE -> Haptic.ToggleOff
                else -> Haptic.Select
            },
            onClick = onCycleRepeat,
            modifier = Modifier.weight(1f),
        )
        QueueModePill(
            icon = PlayerIcons.Autoplay,
            label = null,
            contentDescription = stringResource(if (autoplayEnabled) Res.string.autoplay_on else Res.string.autoplay_off),
            on = autoplayEnabled,
            enabled = !locked,
            haptic = if (autoplayEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
            onClick = onToggleAutoplay,
            tapWindowMs = AUTOPLAY_TAP_WINDOW_MS,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun QueueModePill(
    icon: PlayerIcon,
    label: String?,
    contentDescription: String,
    on: Boolean,
    enabled: Boolean,
    haptic: Haptic,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Shortest gap between taps that both count; see [BottomGlyph]'s. */
    tapWindowMs: Long = 0L,
) {
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    val fill by animateColorAsState(
        if (on) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = QUEUE_PILL_OFF_ALPHA),
        label = "queuePillFill",
    )
    val ink by animateColorAsState(
        if (on) Color.Black.copy(alpha = 0.85f) else Color.White,
        label = "queuePillInk",
    )
    val haptics = rememberHaptics()
    Box(
        modifier = modifier
            .height(QUEUE_PILL_HEIGHT)
            .clip(RoundedCornerShape(percent = 50))
            .background(fill)
            .semantics { this.contentDescription = contentDescription }
            .clickable(enabled = enabled) {
                val now = uptimeMillis()
                if (now - lastTap.longValue >= tapWindowMs) {
                    lastTap.longValue = now
                    haptics.play(haptic)
                    onClick()
                }
            }
            .alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = icon.painter(),
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(QUEUE_PILL_ICON),
        )
        if (label != null) {
            Text(
                text = label,
                color = ink,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center).offset(x = 0.5.dp, y = 0.5.dp),
            )
        }
    }
}

private val QUEUE_PILL_HEIGHT = 34.dp
private val QUEUE_PILL_GAP = 8.dp
// Apple's glyphs sit inset in a 28-unit box: 30dp draws them about 19dp wide.
private val QUEUE_PILL_ICON = 30.dp
private const val QUEUE_PILL_OFF_ALPHA = 0.14f

/** Finite like-state pop; no work on first composition or unrelated updates. */
@Composable
internal fun Modifier.favoritePop(liked: Boolean): Modifier {
    val motionMode = rememberMotionMode()
    val scale = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(liked) }
    LaunchedEffect(liked, motionMode) {
        if (previous == liked) {
            if (motionMode == com.music.bitchord.data.settings.MotionMode.OFF) scale.snapTo(1f)
            return@LaunchedEffect
        }
        previous = liked
        if (motionMode == com.music.bitchord.data.settings.MotionMode.OFF) {
            scale.snapTo(1f)
        } else {
            scale.snapTo(0.82f)
            scale.animateTo(
                targetValue = 1f,
                animationSpec = AppMotion.spring(
                    motionMode,
                    dampingRatio = if (motionMode == com.music.bitchord.data.settings.MotionMode.FULL) 0.72f else 1f,
                    stiffness = 520f,
                ),
            )
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * The star and the menu beside the title, as Apple's player draws them: a
 * small disc behind each glyph.
 *
 * Off, the disc is a faint wash of the ink and the glyph is drawn on it in
 * full. On ([filled] — a favourite), the disc is solid ink and the glyph is
 * punched out of it, so the backdrop shows through the star. Measured off
 * Apple's player: 28dp discs, 16dp apart, the glyph a little over half the disc.
 */
@Composable
internal fun AppleCircleButton(
    icon: PlayerIcon,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    haptic: Haptic = Haptic.Tap,
    discSize: Dp = APPLE_CIRCLE_SIZE,
    glyphSize: Dp = APPLE_CIRCLE_GLYPH,
    touchSize: Dp = 40.dp,
) {
    val haptics = rememberHaptics()
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val fill by animateColorAsState(
        targetValue = if (filled) ink else ink.copy(alpha = APPLE_CIRCLE_ALPHA),
        animationSpec = tween(durationMillis = 180),
        label = "appleCircleFill",
    )
    val painter = icon.painter()
    val cutout = remember { androidx.compose.ui.graphics.Paint().apply { blendMode = BlendMode.DstOut } }
    Box(
        modifier = modifier
            .size(touchSize)
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptics.play(haptic)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(discSize)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawBehind {
                    drawCircle(fill)
                    val g = glyphSize.toPx()
                    val origin = Offset((size.width - g) / 2f, (size.height - g) / 2f)
                    if (filled) {
                        // The star is cut out of the disc, not painted on it.
                        drawContext.canvas.saveLayer(Rect(Offset.Zero, size), cutout)
                        translate(origin.x, origin.y) {
                            with(painter) { draw(Size(g, g), colorFilter = ColorFilter.tint(Color.Black)) }
                        }
                        drawContext.canvas.restore()
                    } else {
                        translate(origin.x, origin.y) {
                            with(painter) { draw(Size(g, g), colorFilter = ColorFilter.tint(ink)) }
                        }
                    }
                },
        )
    }
}

/** Apple's star and menu discs, measured off its player at 450 dpi. */
internal val APPLE_CIRCLE_SIZE = 28.dp
internal val APPLE_CIRCLE_GLYPH = 17.dp
internal const val APPLE_CIRCLE_ALPHA = 0.24f

/** The space between the star's disc and the menu's: 16dp, less the touch boxes' overlap. */
internal val APPLE_CIRCLE_GAP = 4.dp

/**
 * Reports where the button it is on sits, in window coordinates.
 *
 * The player's menu hangs off the button that opened it rather than rising
 * from the bottom of the screen, and the host that draws the menu lives in a
 * different module — the glass engine is the app's, not the player's — so the
 * player cannot draw the menu itself. It can say where the button is, and the
 * host does the rest.
 *
 * Window coordinates, not root coordinates: the player is drawn in the sheet's
 * own window, and the menu has to be drawn in that same window for the glass
 * to sample the artwork behind it.
 */
internal fun Modifier.reportMenuAnchor(onAnchor: ((IntRect) -> Unit)?): Modifier =
    if (onAnchor == null) {
        this
    } else {
        onGloballyPositioned {
            val bounds = it.boundsInWindow()
            onAnchor(
                IntRect(
                    left = bounds.left.roundToInt(),
                    top = bounds.top.roundToInt(),
                    right = bounds.right.roundToInt(),
                    bottom = bounds.bottom.roundToInt(),
                ),
            )
        }
    }

/**
 * Transport / bottom glyphs. The circular clip belongs on the touch target,
 * never on the [Icon] — clipping the icon itself shaves the corners off wide
 * glyphs like fast-forward and the queue list.
 */
@Composable
private fun TransportGlyph(
    icon: PlayerIcon? = null,
    shape: TransportShape? = null,
    contentDescription: String,
    size: androidx.compose.ui.unit.Dp,
    touchSize: androidx.compose.ui.unit.Dp = size,
    onClick: () -> Unit,
    enabled: Boolean = true,
    haptic: Haptic = Haptic.Tap,
    /** Vertical squash of the glyph alone; its width and touch box are untouched. */
    heightScale: Float = 1f,
    /** Corner softness for [shape]; ignored by icon glyphs. */
    smoothness: Float = DEFAULT_TRANSPORT_SMOOTHNESS,
) {
    val haptics = rememberHaptics()
    // The ink, like every other mark on the screen, unless the listener pinned
    // an accent colour for the transport.
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    // Faded rather than hidden: the row keeps its shape at the ends of a queue.
    val alpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.3f,
        label = "transportAlpha",
    )
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(touchSize)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
            ) {
                haptics.play(haptic)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        val glyphModifier = Modifier
            .size(size)
            .pressFeedback(interaction)
            .then(if (heightScale != 1f) Modifier.graphicsLayer { scaleY = heightScale } else Modifier)
        when {
            shape != null -> {
                // The play and pause glyphs are two different shapes, and this
                // is the button people press most. A hard swap between a
                // triangle and two bars reads as a glitch; one handing over to
                // the other, each growing into its place, reads as the same
                // button changing its mind.
                if (shape == TransportShape.PLAY || shape == TransportShape.PAUSE) {
                    val motionMode = rememberMotionMode()
                    val pause by animateFloatAsState(
                        targetValue = if (shape == TransportShape.PAUSE) 1f else 0f,
                        // A spring: tapped twice fast, the morph turns
                        // round where it is instead of jumping to restart.
                        animationSpec = com.music.bitchord.ui.motion.MotionSpec.lively(motionMode),
                        label = "transportShape",
                    )
                    Box(
                        modifier = glyphModifier.clearAndSetSemantics {
                            this.contentDescription = contentDescription
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        TransportShapeGlyph(
                            shape = TransportShape.PLAY,
                            tint = ink.copy(alpha = alpha),
                            contentDescription = null,
                            smoothness = smoothness,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // The outgoing glyph grows a little as it
                                    // goes, the incoming one shrinks into
                                    // place: the same movement in opposite
                                    // directions, which is what makes the two
                                    // read as one thing changing rather than
                                    // one thing being replaced.
                                    val s = 1f + 0.14f * pause
                                    scaleX = s
                                    scaleY = s
                                    this.alpha = (1f - pause).coerceIn(0f, 1f)
                                },
                        )
                        TransportShapeGlyph(
                            shape = TransportShape.PAUSE,
                            tint = ink.copy(alpha = alpha),
                            contentDescription = null,
                            smoothness = smoothness,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val s = 0.86f + 0.14f * pause
                                    scaleX = s
                                    scaleY = s
                                    this.alpha = pause.coerceIn(0f, 1f)
                                },
                        )
                    }
                } else {
                    TransportShapeGlyph(
                        shape = shape,
                        tint = ink.copy(alpha = alpha),
                        contentDescription = contentDescription,
                        smoothness = smoothness,
                        modifier = glyphModifier,
                    )
                }
            }
            icon != null -> Icon(
                painter = icon.painter(),
                contentDescription = contentDescription,
                tint = ink.copy(alpha = alpha),
                modifier = glyphModifier,
            )
        }
    }
}

/**
 * The skip glyphs' width and touch box, beside the larger play button, and
 * the vertical squash that keeps the pair low and long.
 */
private val PLAYER_SKIP_ICON_SIZE = 51.dp
private val PLAYER_SKIP_TOUCH_SIZE = 53.dp
private const val PLAYER_SKIP_HEIGHT_SCALE = 0.80f

/**
 * The gap between the transport buttons in the portrait player.
 *
 * Measured off the reference player: its three buttons' centres sit 263px
 * apart on a 1080px-wide screen, and the touch boxes are 53dp and 92dp, so
 * 15dp of gap lands the skips either side of the play button rather than out
 * at the edges the way SpaceAround spreads them.
 */
internal val TRANSPORT_SPACING = 15.dp

private val BOTTOM_ACTION_SIZE = 44.dp

/** What the lyrics and queue glyphs are drawn at inside [BOTTOM_ACTION_SIZE]. */
private val BOTTOM_ICON_SIZE = 29.dp

/**
 * The lit lyrics/queue tile, measured off Apple Music's as BitChord has it:
 * the glyph fills about three quarters of it, its corners about a fifth, and
 * it is white at a little over half strength so the artwork still colours it.
 * The glyph is cut out of the tile rather than drawn over it.
 */
private val BOTTOM_ACTIVE_TILE_SIZE = 35.dp
private val BOTTOM_ACTIVE_TILE_CORNER = 7.dp
private const val BOTTOM_ACTIVE_TILE_ALPHA = 0.62f

/**
 * The line under the transport: normally the output, and the party's name
 * whenever there is one.
 *
 * A party overrides the output rather than sitting beside it because the two
 * are not the same kind of fact. "the owner's Phone" answers which speaker in
 * this room; once there are four devices playing the same song, the room is no
 * longer what the listener is checking. The tap follows the label — whichever
 * one is on screen is the thing it opens.
 */
@Composable
internal fun OutputCaption(
    accountName: String?,
    onOpenOutput: () -> Unit,
    /** Who's in it, before the settings page — see [ListenTogetherMembersSheet]. */
    onOpenMembers: () -> Unit,
) {
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val alphas = LocalPlayerAlphas.current
    val badge = rememberPartyBadge()
    val outputName = rememberAudioOutputName(accountName)
    val outputFormat by PlayerPlatform.host.outputFormat.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    // What the route is *capable* of, read off the negotiated AudioTrack —
    // the same figure the Audio Pipeline dialog states as fact, not what the
    // source merely claims.
    //
    // On its own this is a claim about the container, not about the music.
    // A float-capable route opens a float track for everything that plays
    // through it, so a 128kbps Opus scored exactly as high here as a studio
    // master and wore the same shine — which is what this used to do.
    val routeCarriesHiRes = outputFormat.carriesHiRes
    // So the stream has to be worth the container. Measured on the decoder's
    // own format rather than the source's advertised rung — the same figures
    // the Hi-Res Lossless badge below the seek bar reads, and for the same
    // reason: confirmed, not advertised.
    //
    // Both halves, because either alone says something the shine does not
    // mean. A hi-res file on the built-in speaker is capped at 16-bit before
    // it leaves the app, and a lossy stream stays lossy however wide the
    // track under it is. The shine means the device is receiving this music
    // at the quality it was sent in.
    val streamIsHiRes = nerdStats?.isHiRes == true
    val isHiResOutput = streamIsHiRes && routeCarriesHiRes
    // The host's first name, exactly as the output line already shortens the
    // account's — "the owner's Jam" alongside "the owner's Phone".
    val jamName = badge.hostFirstName
        ?.let { stringResource(Res.string.listen_together_jam, it) }
        ?: stringResource(Res.string.listen_together_jam_unnamed)
    val captionModifier = Modifier
        .fillMaxWidth(0.65f)
        .clickable { if (badge.inParty) onOpenMembers() else onOpenOutput() }
    if (!badge.inParty && isHiResOutput) {
        ShimmerText(
            text = outputName,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            ),
            modifier = captionModifier,
        )
    } else {
        Text(
            text = if (badge.inParty) jamName else outputName,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            // Text, so it takes the text role: the tertiary role is for icons
            // and only promises them 3:1 — see [inkHolds].
            color = ink.copy(alpha = alphas.secondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = captionModifier,
        )
    }
}

/** The three fields of a party [OutputCaption] draws. */
internal data class PartyBadge(
    val inParty: Boolean,
    val members: Int,
    val hostFirstName: String?,
)

private fun PartyUi.badge(): PartyBadge = PartyBadge(
    inParty = inParty,
    members = members.size,
    hostFirstName = members.firstOrNull(PartyMember::isHost)
        ?.displayName
        ?.trim()
        ?.split(Regex("\\s+"))
        ?.firstOrNull()
        ?.takeIf { it.isNotBlank() },
)

/**
 * Whether the host has taken control of the party this device is listening in.
 *
 * Same `distinctUntilChanged` treatment as [rememberPartyBadge], and for the
 * same reason: this answer changes about twice a party, while the state it is
 * read from is replaced every few seconds.
 *
 * @see ListenTogether.State.controlsLocked
 */
@Composable
internal fun rememberControlsLocked(): Boolean {
    val locked = remember {
        PlayerPlatform.host.party.map { it.controlsLocked }.distinctUntilChanged()
    }
    return locked
        .collectAsStateWithLifecycle(initialValue = PlayerPlatform.host.party.value.controlsLocked)
        .value
}

/**
 * [PartyBadge] as it changes, and only when it actually does.
 *
 * `distinctUntilChanged` is the point of this: the party's own state is
 * replaced on every heartbeat and every position report, none of which move any
 * of these three fields.
 */
@Composable
internal fun rememberPartyBadge(): PartyBadge {
    val badges = remember {
        PlayerPlatform.host.party.map { it.badge() }.distinctUntilChanged()
    }
    return badges
        .collectAsStateWithLifecycle(initialValue = PlayerPlatform.host.party.value.badge())
        .value
}

@Composable
private fun BottomGlyph(
    icon: PlayerIcon?,
    contentDescription: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    haptic: Haptic = Haptic.Tap,
    label: String? = null,
    /**
     * Draws the glyph in this colour rather than the row's ink. Used for the
     * one state that is not about strength: a connected output route.
     */
    tint: Color? = null,
    /**
     * Shortest gap between taps that both reach [onClick]. A tap inside the
     * window of the last one is dropped whole — haptic included, so a swallowed
     * tap doesn't buzz as though something happened. The default lets every tap
     * through: only the glyphs whose work is too heavy to repeat at finger speed
     * ask for a window.
     */
    tapWindowMs: Long = 0L,
    /** A hold's own action; the glyph then answers press-and-hold as well as a tap. */
    onLongClick: (() -> Unit)? = null,
) {
    val haptics = rememberHaptics()
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    // The main player's own opacity scale, so the bottom row is part of the
    // same picture as the rest of the player rather than a second one with
    // its own idea of how strong a glyph is. The reference player's bottom
    // icons measure 0.67 of the ink, and the role that draws the lyrics, the
    // queue and the AirPlay icon is 0.65 — the same strength, named once.
    val alphas = LocalPlayerAlphas.current
    // Read only from the click handler, never during composition, so writing it
    // costs no recomposition. Starts a full window in the past so the first tap
    // is never the one that gets swallowed.
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    // The lit tile is the player's ink, like the glyph beside it: a white tile
    // on a bright cover was the one thing in the row that ignored the scheme
    // the rest of the player follows.
    val tileColor = ink.copy(alpha = BOTTOM_ACTIVE_TILE_ALPHA)
    Box(
        modifier = Modifier
            .size(BOTTOM_ACTION_SIZE)
            // Lit, BitChord's way: a rounded square tile with the glyph cut out
            // of it, the artwork showing through. The glyph is drawn first and
            // the tile over it with SrcOut, which keeps the tile only where the
            // glyph is not. Offscreen only while lit, so an unlit glyph costs
            // no extra layer.
            .then(
                if (highlighted) {
                    Modifier
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val side = BOTTOM_ACTIVE_TILE_SIZE.toPx()
                            val corner = BOTTOM_ACTIVE_TILE_CORNER.toPx()
                            drawRoundRect(
                                color = tileColor,
                                topLeft = Offset((size.width - side) / 2f, (size.height - side) / 2f),
                                size = Size(side, side),
                                cornerRadius = CornerRadius(corner, corner),
                                blendMode = BlendMode.SrcOut,
                            )
                        }
                } else {
                    Modifier
                },
            )
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onLongClick?.let { hold -> { haptics.play(Haptic.Expand); hold() } },
            ) {
                val now = uptimeMillis()
                if (now - lastTap.longValue >= tapWindowMs) {
                    lastTap.longValue = now
                    haptics.play(haptic)
                    onClick()
                }
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        // Not while lit: the tile's cut-out needs the glyph drawn plainly in the
        // layer above, which is blended as a whole.
        val tintColor = tint ?: if (highlighted) ink else ink.copy(alpha = alphas.tertiary)
        if (icon != null) {
            Icon(
                painter = icon.painter(),
                contentDescription = null,
                tint = tintColor,
                modifier = Modifier
                    .size(BOTTOM_ICON_SIZE),
            )
        } else if (label != null) {
            Text(
                text = label,
                color = tintColor,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** A credit that links somewhere, when [browseId] is known. */
internal fun Modifier.opensPage(browseId: String?, onOpen: (String) -> Unit): Modifier =
    if (browseId == null) {
        this
    } else {
        clip(LinkPressShape).clickable { onOpen(browseId) }
    }

/**
 * The press shape of anything in the player that links somewhere.
 *
 * Shared with [opensPage] so a credited name inside the artist line and a whole
 * title row above it answer a finger the same way, rather than one drawing a
 * rounded ripple and the other a square one.
 */
private val LinkPressShape = RoundedCornerShape(6.dp)

/** How fast the title/artist marquee crawls — unhurried, not a ticker. */
private const val MARQUEE_DP_PER_SEC = 26f

/** Clear air between the tail of the line and the copy chasing it round. */
private val MARQUEE_GAP = 48.dp

/** How long a line sits back at its start before the next pass — the "5 seconds" rest. */
private const val MARQUEE_REST_MS = 5_000L

/** Artist's head start is ceded to the title when both are scrolling, so they don't start as one block. */
internal const val MARQUEE_ARTIST_STAGGER_MS = 3_000L

/**
 * A single line of text that scrolls in place, only when it is too long for
 * [modifier]'s width to show in full.
 *
 * Idle text never animates — the scroll only kicks in once measurement proves
 * an ellipsis would otherwise be needed. When it does, the line is drawn twice
 * with [MARQUEE_GAP] between the copies and the pair is crawled leftwards by
 * exactly one copy-plus-gap: the trailing copy chases the leading one in from
 * the right and lands precisely where it started, so the offset reset at the
 * end of the pass falls under a copy already in position and cannot be seen.
 * The line therefore only ever travels one way — right to left, round and back
 * to its resting place — rather than bouncing back the way it came.
 *
 * A pass is: wait [startDelayMillis] (used to stagger the artist line behind
 * the title), crawl one full loop, then rest [MARQUEE_REST_MS] at the start
 * before going again. [onOverflowChange] reports whether this line is scrolling
 * at all, so a sibling line can decide whether it needs to stagger behind it.
 *
 * With [enabled] false the line is a plain ellipsised one — no copies, no
 * animation, nothing left running off screen.
 */
@Composable
internal fun MarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    startDelayMillis: Long = 0L,
    /** Stands still after the line while it scrolls: the explicit E. */
    trailing: (@Composable () -> Unit)? = null,
    onOverflowChange: (Boolean) -> Unit = {},
    /** Right-to-left text (Urdu, Arabic, …) aligns to the end instead of the start. */
    rtl: Boolean = false,
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val textAlign = if (rtl) TextAlign.End else TextAlign.Start
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (rtl) Arrangement.End else Arrangement.Start,
    ) {
        if (trailing != null && rtl) {
            trailing()
            Spacer(Modifier.width(6.dp))
        }
        if (!enabled) {
            Text(
                text = text,
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = textAlign,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (trailing != null && !rtl) {
                Spacer(Modifier.width(6.dp))
                trailing()
            }
            return@Row
        }
        BoxWithConstraints(
            modifier = Modifier.weight(1f, fill = false).clipToBounds(),
            contentAlignment = if (rtl) Alignment.TopEnd else Alignment.TopStart,
        ) {
            val maxWidthPx = constraints.maxWidth
            val layout = remember(text, style, maxWidthPx) {
                textMeasurer.measure(text = text, style = style, maxLines = 1, softWrap = false)
            }
            val overflowing = layout.size.width > maxWidthPx
            LaunchedEffect(overflowing) { onOverflowChange(overflowing) }

            // One whole copy plus the gap behind it: that is the distance at
            // which the second copy is sitting exactly where the first was.
            val travelPx = if (overflowing) {
                layout.size.width + with(density) { MARQUEE_GAP.roundToPx() }
            } else {
                0
            }

            val offsetX = remember { Animatable(0f) }
            val motionEnabled = rememberDecorativeMotionEnabled()
            var previousText by remember { mutableStateOf(text) }
            var previousTravel by remember { mutableStateOf(travelPx) }
            LaunchedEffect(text, travelPx, startDelayMillis, motionEnabled) {
                if (previousText != text || previousTravel != travelPx) {
                    previousText = text
                    previousTravel = travelPx
                    offsetX.snapTo(0f)
                }
                if (!motionEnabled || travelPx <= 0) return@LaunchedEffect
                val pxPerMs = with(density) { MARQUEE_DP_PER_SEC.dp.toPx() } / 1000f
                val scrollMs = (travelPx / pxPerMs).roundToInt().coerceAtLeast(400)
                delay(startDelayMillis)
                while (true) {
                    offsetX.animateTo(-travelPx.toFloat(), tween(scrollMs, easing = LinearEasing))
                    // Invisible: the trailing copy has arrived at the leading
                    // one's starting mark, so the line is already back where
                    // this puts it.
                    offsetX.snapTo(0f)
                    delay(MARQUEE_REST_MS)
                }
            }

            Row(
                // Measured unbounded so the copies actually lay out at their
                // full width, wider than the clipped box around them — bounded,
                // the text is truncated during its own measurement and sliding
                // it sideways just moves an already-cut string.
                modifier = Modifier
                    .wrapContentWidth(align = if (rtl) Alignment.End else Alignment.Start, unbounded = true)
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MarqueeLine(text = text, style = style, color = color, rtl = rtl)
            if (overflowing) {
                Spacer(Modifier.width(MARQUEE_GAP))
                MarqueeLine(text = text, style = style, color = color, rtl = rtl)
                }
            }
        }
        if (trailing != null && !rtl) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

/** One copy of a marquee's line, laid out at its full width rather than clipped. */
@Composable
private fun MarqueeLine(text: String, style: TextStyle, color: Color, rtl: Boolean = false) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        textAlign = if (rtl) TextAlign.End else TextAlign.Start,
    )
}

/**
 * The artist line: [MarqueeText] again, with every credited name in it tappable.
 *
 * ## Why not a scrolling row of links
 *
 * It was tried, and it is the obvious thing to reach for. It cannot be made to
 * work: a scroll state has to mutate to move the text, and every mutation
 * cancels whatever the finger was doing. With the crawl advancing the row every
 * frame, a tap that landed was a tap on whatever name the crawl had moved a name
 * into the finger's place — tapping "Blacha 2115" opened "Bedoes 2115". The
 * crawl also ran a scroll mutation per frame, which is what stopped a drag from
 * ever holding the row still.
 *
 * [MarqueeText] has neither problem, because it never scrolls anything. It
 * measures the string, draws it twice, and slides the pair with an
 * `Animatable` — no scroll state, no pointer interaction, and a tap lands on the
 * name that is under it. So this is that component, unchanged in every respect
 * that can be seen: same measurement, same clip, same two copies with the same
 * gap, same travel, same pace, same rest, same stagger, same ellipsis-free
 * clipping.
 *
 * The only difference is inside the copies, where the single line of text is now
 * the stretches [creditSegments] cut it into. The stretches are laid out back to
 * back with no gap of their own, so the line measures and draws the same; only
 * the stretches that are credited carry a tap target, and a credit with no
 * channel behind it carries none.
 */
@Composable
internal fun ArtistCreditsMarquee(
    /** The credit line as the source spelled it — this is what gets drawn. */
    text: String,
    credits: List<ArtistCredit>,
    style: TextStyle,
    color: Color,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    startDelayMillis: Long = 0L,
    /** Right-to-left text (Urdu, Arabic, …) aligns to the end instead of the start. */
    rtl: Boolean = false,
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val segments = remember(text, credits) { creditSegments(text, credits) }

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (rtl) Arrangement.End else Arrangement.Start) {
        if (!enabled) {
            CreditLine(segments = segments, style = style, color = color, onOpenArtist = onOpenArtist, rtl = rtl)
            return@Row
        }
        BoxWithConstraints(
            modifier = Modifier.weight(1f, fill = false).clipToBounds(),
            contentAlignment = if (rtl) Alignment.TopEnd else Alignment.TopStart,
        ) {
            val maxWidthPx = constraints.maxWidth
            // Measured as one string, exactly as the single-line version measured
            // it, so the line starts crawling at the same moment and travels the
            // same distance.
            val layout = remember(text, style, maxWidthPx) {
                textMeasurer.measure(text = text, style = style, maxLines = 1, softWrap = false)
            }
            val overflowing = layout.size.width > maxWidthPx
            val travelPx = if (overflowing) {
                layout.size.width + with(density) { MARQUEE_GAP.roundToPx() }
            } else {
                0
            }

            val offsetX = remember { Animatable(0f) }
            val motionEnabled = rememberDecorativeMotionEnabled()
            var previousText by remember { mutableStateOf(text) }
            var previousTravel by remember { mutableStateOf(travelPx) }
            LaunchedEffect(text, travelPx, startDelayMillis, motionEnabled) {
                if (previousText != text || previousTravel != travelPx) {
                    previousText = text
                    previousTravel = travelPx
                    offsetX.snapTo(0f)
                }
                if (!motionEnabled || travelPx <= 0) return@LaunchedEffect
                val pxPerMs = with(density) { MARQUEE_DP_PER_SEC.dp.toPx() } / 1000f
                val scrollMs = (travelPx / pxPerMs).roundToInt().coerceAtLeast(400)
                delay(startDelayMillis)
                while (true) {
                    offsetX.animateTo(-travelPx.toFloat(), tween(scrollMs, easing = LinearEasing))
                    // Invisible, for the reason the single-line version's is: the
                    // trailing copy has arrived where the leading one started.
                    offsetX.snapTo(0f)
                    delay(MARQUEE_REST_MS)
                }
            }

            Row(
                modifier = Modifier
                    .wrapContentWidth(align = if (rtl) Alignment.End else Alignment.Start, unbounded = true)
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CreditLine(segments = segments, style = style, color = color, onOpenArtist = onOpenArtist, rtl = rtl)
            if (overflowing) {
                Spacer(Modifier.width(MARQUEE_GAP))
                CreditLine(segments = segments, style = style, color = color, onOpenArtist = onOpenArtist, rtl = rtl)
                }
            }
        }
    }
}

/**
 * One copy of the credit line: its stretches laid end to end, each credited one
 * tappable.
 *
 * No padding and no gap around a name, because any air of the project's own
 * would be air the single-line version never had — a name's tap target is its
 * glyphs, which is what the title above it does too.
 */
@Composable
private fun CreditLine(
    segments: List<CreditSegment>,
    style: TextStyle,
    color: Color,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    rtl: Boolean = false,
) {
    val textAlign = if (rtl) TextAlign.End else TextAlign.Start
    segments.forEach { segment ->
        val credit = segment.credit
        Text(
            text = segment.text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = textAlign,
            modifier = if (credit == null) {
                Modifier
            } else {
                Modifier
                    .clip(LinkPressShape)
                    .clickable { onOpenArtist(credit.browseId, credit.name) }
            },
        )
    }
}

/** The small "E" pill for explicit tracks, kept outside the scrolling text. */
@Composable
internal fun ExplicitBadge(color: Color) {
    // Apple's player draws the same filled grey E as its lists.
    // 16dp: the height the outlined E it replaced took, so the title row
    // keeps its size.
    com.music.bitchord.ui.components.ExplicitMark(color, Modifier.size(16.dp))
}

/**
 * Measure a child wider than its slot by [gutter] on each side and place it back
 * over that margin, still reporting the original width to the parent.
 *
 * The lists are the only things in the player you can scroll, and the side
 * padding left a strip of bare sheet down each edge. A finger that drifted into
 * one scrolled nothing and closed the player instead. Matching content padding
 * puts every row back exactly where it was drawn, so this is invisible.
 */
internal fun Modifier.bleedHorizontally(gutter: Dp): Modifier = layout { measurable, constraints ->
    val extra = gutter.roundToPx() * 2
    val widened = if (constraints.hasBoundedWidth) {
        constraints.copy(
            minWidth = constraints.minWidth + extra,
            maxWidth = constraints.maxWidth + extra,
        )
    } else {
        constraints
    }
    val placeable = measurable.measure(widened)
    val width = (placeable.width - extra).coerceAtLeast(0)
    layout(width, placeable.height) {
        placeable.place(-(placeable.width - width) / 2, 0)
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val minutes = TimeUnit.MILLISECONDS.toMinutes(ms)
    val seconds = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}

/**
 * The gap between the two timestamps under the seek bar: just the "Lossless"
 * badge when one applies, and nothing otherwise. The stats line that used to
 * fall back to lives inside the sleeve now (see the bottom-centre overlay on
 * the artwork Box above), so there is no tap here to swap it in — the two say
 * the same thing at different resolutions, both read off the stream being
 * decoded rather than off what a source offered to send.
 */
@Composable
private fun LosslessOrStats(
    isLoading: Boolean,
    stillRacing: Boolean,
    losslessRequested: Boolean,
    effectiveQuality: AudioQuality,
    nerdStats: NerdStats.Snapshot?,
    modifier: Modifier = Modifier,
) {
    // Three switches, because the three read as three different claims: "we
    // are still looking", "this is lossless", "this is beyond CD". Someone
    // decluttering the player may want to keep the last and drop the first.
    // A hidden lossless badge hides its Hi-Res wording with it — the finer
    // label lives inside that badge, not beside it.
    val showUpgrade by PlayerSettings.showUpgradeBadge.collectAsStateWithLifecycle()
    val showLossless by PlayerSettings.showLosslessBadge.collectAsStateWithLifecycle()
    val showHiRes by PlayerSettings.showHiResBadge.collectAsStateWithLifecycle()
    when {
        // Dolby Atmos first, ahead of everything else the badge can say.
        //
        // It is the one answer that is *about this stream* rather than about
        // the search for a better one: an immersive mix is neither lossless
        // nor "still being looked for", and a track that is playing one said
        // so the moment the source named it. Read after the "upgrading" label,
        // it was hidden behind that label for as long as the lookup took —
        // which is how an Atmos track spent its opening seconds reading as a
        // plain lossy one, and how a phone that could not decode it kept
        // saying nothing at all.
        // Drawn as Apple's player draws it: the solid double-D, "Dolby" bold
        // and "Atmos" regular, in the caption colour and with no shimmer.
        nerdStats?.isDolbyAtmos == true -> {
            val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
            com.music.bitchord.ui.components.AppleAudioBadge(
                kind = com.music.bitchord.ui.components.AppleAudioBadgeKind.DOLBY_ATMOS,
                color = ink,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = (MaterialTheme.typography.labelMedium.fontSize.value + 1).sp,
                ),
                modifier = modifier,
            )
        }
        // Still resolving — either the player itself is buffering, or a
        // module is still racing YouTube for this track in the background
        // (see [NerdStats.racingLossless]) even though YouTube already won
        // and is audible. Either way nothing measured yet to confirm with,
        // so this is a statement of intent, not a result — no shimmer, so
        // it never reads as "confirmed" before it is.
        // [stillRacing] on its own, not gated on the lossless preference: a
        // module outranks YouTube on the strength of the source order alone,
        // so the lookup runs — and can come back lossless — with that switch
        // off. Gating this on it left the badge blank through the wait and
        // then jumped straight to "Hi-Res Lossless".
        // The [isLoading] half is gated on `nerdStats == null` rather than
        // `nerdStats?.isLossless != true`: `isLoading` is just
        // `STATE_BUFFERING`, which a seek trips for a track whose quality
        // question was already settled — swallowing back into cache still
        // rebuffers. Gating on `!= true` read that rebuffer as "resolving"
        // again and flashed "Upgrading Quality" over a track already known
        // to be, say, Hi-Quality with no lossless copy anywhere. Once
        // [nerdStats] exists there is something measured to show instead, so
        // only a genuinely unmeasured track — or a real race via
        // [stillRacing] — earns this label.
        (stillRacing && nerdStats?.isLossless != true) ||
            (isLoading && losslessRequested && nerdStats == null) -> if (showUpgrade) LosslessLabel(
            // What is already true, ahead of what is still being looked for.
            // A race running over an addon's 320kbps AAC and one running over
            // YouTube's 160kbps Opus were both drawn as a bare "Upgrading
            // Quality", which reads as "this is not good yet" — wrong on the
            // first, where the track is already at the top of what lossy gets
            // and the search is only chasing a lossless copy that may not
            // exist. Naming the floor first makes the label describe a track
            // rather than a wait.
            //
            // Decided on [NerdStats.Snapshot.isHiQuality] rather than on which
            // source won, for the reason that property already gives: a
            // 320kbps stream is a 320kbps stream wherever it came from. It is
            // read off the stream rather than off what the module offered, so
            // an addon's AAC qualifies once its container has stated its rate;
            // YouTube's Opus sits under the threshold and keeps the plain
            // label it had.
            text = if (nerdStats?.isHiQuality == true) {
                stringResource(Res.string.high_quality_upgrading)
            } else {
                stringResource(Res.string.upgrading_quality)
            },
            // Apple's lossless glyph — upstream v1.8.1's — not the headphones
            // this defaulted to: the wait is FOR lossless, and the badge that
            // ends the wait already shows this glyph.
            iconPainter = painterResource(Res.drawable.ic_lossless),
            animated = false,
            modifier = modifier,
        )
        showLossless && nerdStats?.isLossless == true -> LosslessLabel(
            // Same line Tidal, Deezer and Apple Music draw it at — see
            // [NerdStats.Snapshot.isHiRes]. The Hi-Res wording is a switch of
            // its own: turning it off keeps the badge and drops the claim.
            text = stringResource(
                if (nerdStats.isHiRes && showHiRes) Res.string.hi_res_lossless else Res.string.lossless,
            ),
            // Apple's lossless glyph, as upstream v1.8.1 draws it here.
            iconPainter = painterResource(Res.drawable.ic_lossless),
            // Shimmer is reserved for the thing that was asked for and
            // confirmed. It is what makes the badge read as an achievement
            // rather than a label, which only one of these two is.
            animated = true,
            modifier = modifier,
        )
        // Lossy, but the good end of lossy — a module's 320kbps tier, which
        // for a great many tracks is the best copy that exists anywhere the
        // app can reach. See [NerdStats.Snapshot.isHiQuality].
        nerdStats?.isHiQuality == true -> LosslessLabel(
            text = stringResource(Res.string.high_quality),
            animated = false,
            modifier = modifier,
        )
        effectiveQuality == AudioQuality.LOW && nerdStats?.isLowQuality == true -> LosslessLabel(
            text = stringResource(Res.string.data_saver),
            animated = false,
            modifier = modifier,
        )
        effectiveQuality == AudioQuality.MEDIUM && nerdStats?.isMediumQuality == true -> LosslessLabel(
            text = stringResource(Res.string.medium_quality),
            animated = false,
            modifier = modifier,
        )
        else -> {}
    }
}

/** A quality glyph ahead of the status label. */
@Composable
private fun LosslessLabel(
    text: String,
    animated: Boolean,
    modifier: Modifier = Modifier,
    icon: PlayerIcon? = PlayerIcons.Output,
    iconPainter: Painter? = null,
) {
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    val alphas = LocalPlayerAlphas.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The logo reads as strongly as the name beside it.
        val tint = if (iconPainter != null) ink else ink.copy(alpha = alphas.secondary * QUALITY_BADGE_ALPHA)
        if (iconPainter != null) {
            Icon(
                painter = iconPainter,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(width = 18.dp, height = 9.6.dp),
            )
        } else if (icon != null) {
            Icon(
                painter = icon.painter(),
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .size(12.5.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        if (animated) {
            ShimmerText(text = text)
        } else {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = (MaterialTheme.typography.labelMedium.fontSize.value + 1).sp,
                ),
                color = ink.copy(alpha = alphas.secondary * QUALITY_BADGE_ALPHA),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * "Lossless", with a highlight band sweeping left to right across it every
 * three seconds — confirmed, not just claimed, so it's worth the shine.
 *
 * The band's width is measured off the text itself via [onSizeChanged]
 * rather than assumed, so the sweep always clears the word fully at both
 * ends instead of being sized for whatever length happened to be typical.
 *
 * [style] and [baseAlpha] default to the quality badge's own look; the output
 * caption under the transport passes its own so the same sweep can run across
 * a differently-sized, centred line without the badge's styling leaking in.
 */
@Composable
private fun ShimmerText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.SemiBold,
        // One size for the badge whichever way it is drawn: this default is the
        // quality badge's own look, and the plain labels beside it are asked
        // for the same +2. They drifted apart when only one of the two was
        // raised, which left "Lossless" the small one.
        fontSize = (MaterialTheme.typography.labelMedium.fontSize.value + 1).sp,
    ),
    baseAlpha: Float = LocalPlayerAlphas.current.secondary,
) {
    val ink = LocalPlayerAccent.current ?: LocalPlayerInk.current.value
    // Under "reduce animation" the band parks mid-word rather than sweeping:
    // the badge still reads as special, but a lossless track no longer keeps
    // an offscreen text layer redrawing for as long as it plays.
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    // The band sweeps across the word and then comes to rest.
    //
    // It used to sweep forever, which meant a lossless track kept an
    // offscreen composited text layer redrawing at display refresh rate for
    // as long as the player was open — for a badge that reads the same
    // whether it is sweeping or not. It sweeps twice now and then parks in
    // the middle, which is the look "reduce animation" has always parked it
    // in, and the redrawing stops with it: nothing here wakes the display
    // again until the track changes.
    val progress = remember { Animatable(0.5f) }
    LaunchedEffect(text, reduceAnimation) {
        if (reduceAnimation) {
            progress.snapTo(0.5f)
            return@LaunchedEffect
        }
        repeat(SHIMMER_SWEEPS) {
            progress.animateTo(1f, tween(SHIMMER_SWEEP_MS, easing = LinearEasing))
            progress.animateTo(0f, tween(SHIMMER_SWEEP_MS, easing = LinearEasing))
        }
        progress.animateTo(0.5f, tween(SHIMMER_SETTLE_MS, easing = FastOutSlowInEasing))
    }
    val baseColor = ink.copy(alpha = baseAlpha)
    // The glyphs are laid out and drawn once, in plain white, and the moving
    // band is painted over them in the draw phase with SrcIn — which keeps the
    // glyphs' coverage and takes the gradient's colour, the same pixels a
    // brush in the text style draws. As a brush the band was part of the
    // style, so every frame of the sweep recomposed the text for the whole
    // length of a lossless track.
    Text(
        text = text,
        style = style,
        color = ink,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val width = size.width
                val band = width * 0.6f
                val center = -band + progress.value * (width + 2 * band)
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(0f to baseColor, 0.5f to ink, 1f to baseColor),
                        start = Offset(center - band, 0f),
                        end = Offset(center + band, 0f),
                    ),
                    blendMode = BlendMode.SrcIn,
                )
            },
    )
}

/** How many times the lossless badge sweeps before it comes to rest. */
private const val SHIMMER_SWEEPS = 2

/** How long one half of a sweep takes — across the word, and back. */
private const val SHIMMER_SWEEP_MS = 1_200

/** How long the badge takes to park in the middle once it has swept. */
private const val SHIMMER_SETTLE_MS = 600

/**
 * "FLAC · 24-bit · 96.0 kHz · 4608 kbps · Stereo" — whichever of those the
 * player has actually reported. A figure it hasn't is dropped rather than
 * filled in, so a short line means little was known, never that something was
 * invented.
 *
 * Bitrate is stated for a lossless stream too, and is the rate its samples
 * decode to — 1411 for 16-bit/44.1kHz, 4608 for 24-bit/96kHz. It is the same
 * figure Tidal, Deezer and Apple Music print next to a lossless track, and the
 * one a listener can carry from track to track; a FLAC's compressed rate
 * cannot, because it says more about how compressible that recording was than
 * about the copy being played.
 */
@Composable
private fun NerdStats.Snapshot.describe(): String? {
    val parts = buildList {
        codecLabel(mimeType)?.let(::add)
        bitDepth?.let { add(stringResource(Res.string.bit_depth, it)) }
        sampleRateHz?.let { add(NerdStats.megahertzLabel(it) ?: "%.1f kHz".format(Locale.ROOT, it / 1000f)) }
        // See [NerdStats.Snapshot.displayBitrateKbps]: PCM rate for
        // lossless, nothing when unknown, encoded rate otherwise.
        displayBitrateKbps()?.let { add("$it kbps") }
        channels?.let {
            add(
                when (it) {
                    1 -> stringResource(Res.string.mono)
                    2 -> stringResource(Res.string.stereo)
                    else -> stringResource(Res.string.channel_count, it)
                },
            )
        }
    }
    return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
}

/** The codec under its usual name rather than its MIME type. */
private fun codecLabel(mimeType: String?): String? = when {
    mimeType == null -> null
    mimeType.endsWith("opus") -> "Opus"
    mimeType.endsWith("mp4a-latm") -> "AAC"
    mimeType.endsWith("vorbis") -> "Vorbis"
    mimeType.endsWith("mpeg") -> "MP3"
    mimeType.endsWith("flac") -> "FLAC"
    mimeType.endsWith("alac") -> "ALAC"
    else -> mimeType.substringAfter('/').uppercase(Locale.ROOT)
}

/** Wording for the stats line; see [TrackAnalysisState]. */
@Composable
private fun TrackAnalysisState.localizedLabel(): String = when (this) {
    TrackAnalysisState.ANALYSED -> stringResource(Res.string.analysis_complete)
    TrackAnalysisState.REFINING -> stringResource(Res.string.analysis_refining)
    TrackAnalysisState.ANALYSING -> stringResource(Res.string.analysis_in_progress)
    TrackAnalysisState.WAITING -> stringResource(Res.string.waiting)
    TrackAnalysisState.FAILED -> stringResource(Res.string.failed)
}
