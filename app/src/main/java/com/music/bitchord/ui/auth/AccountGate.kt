package com.music.bitchord.ui.auth

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import com.music.bitchord.words.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.R
import com.music.bitchord.auth.AppAuth
import com.music.bitchord.auth.LoginProvider
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.theme.SFProAndroidUi
import com.music.bitchord.ui.theme.SystemBarIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Blocks the app behind a Google or Discord account login.
 *
 * The gate wraps the whole app so no screen (and no playback UI) is drawn
 * until the website has confirmed who is signed in. Once signed in, the
 * content is shown; active subscriptions get their Apple Music addon added
 * by [AppAuth] and load Home normally, while accounts without one land on
 * the ordinary Apple addon prompt.
 */
@Composable
fun AccountGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val session by AppAuth.session.collectAsStateWithLifecycle()
    val pending by AppAuth.pendingLink.collectAsStateWithLifecycle()
    val busy by AppAuth.busy.collectAsStateWithLifecycle()
    val error by AppAuth.error.collectAsStateWithLifecycle()

    LaunchedEffect(pending) {
        pending?.let { AppAuth.completeLogin(context, it) }
    }

    if (session == null) {
        LoginGateScreen(
            busy = busy,
            error = error,
            onGoogle = { AppAuth.startLogin(context, LoginProvider.GOOGLE) },
            onDiscord = { AppAuth.startLogin(context, LoginProvider.DISCORD) },
        )
    } else {
        content()
    }
}

/**
 * The Ventura-style welcome screen: deep midnight-blue ambient canvas, a live
 * cursive greeting, and two squircle sign-in tiles. All auth behaviour stays in
 * [AppAuth]; this page only paints the state it is handed.
 */
@Composable
private fun LoginGateScreen(
    busy: Boolean,
    error: String?,
    onGoogle: () -> Unit,
    onDiscord: () -> Unit,
) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val animate = !reduceAnimation
    val haptics = LocalHapticFeedback.current
    val googleDescription = stringResource(R.string.sign_in_with_google)
    val discordDescription = stringResource(R.string.sign_in_with_discord)

    // The app login screen is always obsidian, even when the app theme is
    // light, so the system bar glyphs stay light for its whole lifetime.
    SystemBarIcons(dark = false)

    // Which tile was tapped. It drives the in-tile spinner, the soft dimming
    // of the other tile, and the double-tap lock until the browser returns.
    val selectedProviderState = rememberSaveable { mutableStateOf<String?>(null) }
    val selectedProvider = LoginProvider.fromId(selectedProviderState.value)
    val scope = rememberCoroutineScope()
    val busyState = rememberUpdatedState(busy)

    LaunchedEffect(error) {
        if (!error.isNullOrBlank()) {
            delay(300)
            selectedProviderState.value = null
        }
    }

    // Returning from the Custom Tab without a callback (the user pressed
    // back) should release the tiles again; a deep-link exchange sets busy
    // right away and keeps the spinner on the tapped tile.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (selectedProviderState.value != null) {
            scope.launch {
                delay(550)
                if (!busyState.value) selectedProviderState.value = null
            }
        }
    }

    fun begin(provider: LoginProvider, action: () -> Unit) {
        if (busy || selectedProviderState.value != null) return
        selectedProviderState.value = provider.id
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        action()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WelcomeObsidian),
    ) {
        WelcomeAmbientBackground(
            animate = animate,
            modifier = Modifier.fillMaxSize(),
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            val compact = maxHeight < 560.dp
            val heroWidth = remember(maxWidth) {
                minOf(maxWidth * 0.68f, 300.dp)
            }
            // Greeting cycle: hello writes itself, holds, fades, then the
            // other greetings fade through in turn and the loop restarts.
            val greetingIndex = remember { mutableIntStateOf(0) }
            val strokeProgress = remember {
                Animatable(if (animate) 0f else 1f)
            }
            val greetingAlpha = remember { Animatable(1f) }
            val subtitleIn = remember { Animatable(if (animate) 0f else 1f) }
            val labelIn = remember { Animatable(if (animate) 0f else 1f) }
            val tilesIn = remember { Animatable(if (animate) 0f else 1f) }

            LaunchedEffect(animate) {
                if (!animate) {
                    greetingIndex.intValue = 0
                    strokeProgress.snapTo(1f)
                    greetingAlpha.snapTo(1f)
                    subtitleIn.snapTo(1f)
                    labelIn.snapTo(1f)
                    tilesIn.snapTo(1f)
                    return@LaunchedEffect
                }
                // The subtitle settles while hello is still being written,
                // then the label and tiles follow a beat later.
                launch {
                    delay(900)
                    subtitleIn.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(620, easing = FastOutSlowInEasing),
                    )
                }
                launch {
                    delay(1180)
                    labelIn.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(460, easing = FastOutSlowInEasing),
                    )
                }
                launch {
                    delay(1320)
                    tilesIn.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(520, easing = FastOutSlowInEasing),
                    )
                }
                while (isActive) {
                    greetingIndex.intValue = 0
                    greetingAlpha.snapTo(1f)
                    strokeProgress.snapTo(0f)
                    strokeProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(1700, easing = FastOutSlowInEasing),
                    )
                    delay(2_500)
                    greetingAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(320, easing = LinearEasing),
                    )
                    for (index in 1 until WelcomeGreetings.size) {
                        greetingIndex.intValue = index
                        greetingAlpha.snapTo(0f)
                        greetingAlpha.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(440, easing = FastOutSlowInEasing),
                        )
                        delay(2_100)
                        greetingAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(320, easing = LinearEasing),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(if (compact) 0.45f else 0.95f))

                WelcomeGreeting(
                    greetingIndex = greetingIndex.intValue,
                    strokeProgress = strokeProgress,
                    greetingAlpha = greetingAlpha,
                    heroWidth = heroWidth,
                )

                Spacer(Modifier.height(if (compact) 2.dp else 6.dp))

                Text(
                    text = stringResource(R.string.welcome_to_appix),
                    color = Color(0xFFF5F5F7).copy(alpha = 0.92f),
                    fontFamily = SFProAndroidUi,
                    fontWeight = FontWeight.Medium,
                    fontSize = 21.sp,
                    lineHeight = 26.sp,
                    letterSpacing = (-0.3).sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        alpha = subtitleIn.value
                        translationY = (1f - subtitleIn.value) * 10.dp.toPx()
                    },
                )

                Spacer(Modifier.height(if (compact) 26.dp else 42.dp))

                Text(
                    text = stringResource(R.string.login_to_continue),
                    color = Color.White.copy(alpha = 0.62f),
                    fontFamily = SFProAndroidUi,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    letterSpacing = 0.1.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        alpha = labelIn.value
                        translationY = (1f - labelIn.value) * 8.dp.toPx()
                    },
                )

                Spacer(Modifier.height(if (compact) 14.dp else 18.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.graphicsLayer {
                        alpha = tilesIn.value
                        translationY = (1f - tilesIn.value) * 12.dp.toPx()
                    },
                ) {
                    val locked = busy || selectedProvider != null
                    SignInTile(
                        description = googleDescription,
                        loading = selectedProvider == LoginProvider.GOOGLE,
                        dimmed = selectedProvider != null && selectedProvider != LoginProvider.GOOGLE,
                        enabled = !locked,
                        onClick = { begin(LoginProvider.GOOGLE, onGoogle) },
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_google_login),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.width(68.dp).height(23.dp),
                        )
                    }
                    SignInTile(
                        description = discordDescription,
                        loading = selectedProvider == LoginProvider.DISCORD,
                        dimmed = selectedProvider != null && selectedProvider != LoginProvider.DISCORD,
                        enabled = !locked,
                        onClick = { begin(LoginProvider.DISCORD, onDiscord) },
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_discord_login),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.width(84.dp).height(42.dp),
                        )
                    }
                }

                Spacer(Modifier.weight(if (compact) 0.65f else 0.85f))
            }

            if (!error.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                        .widthIn(max = 380.dp)
                        .clip(MattePopupShape)
                        .background(MattePopupPlate)
                        .border(
                            width = 0.5.dp,
                            color = MattePopupHairline,
                            shape = MattePopupShape,
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = error,
                        color = Color(0xFFF5F5F7).copy(alpha = 0.92f),
                        fontFamily = SFProAndroidUi,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Flowing dusk ambient canvas
// ---------------------------------------------------------------------------

private val WelcomeObsidian = Color(0xFF14051F)
private val WelcomeBaseTop = Color(0xFF1B072D)
private val WelcomeBaseMiddle = Color(0xFF241031)
private val WelcomeBaseBottom = Color(0xFF2B0718)
private val PurpleGlow = Color(0xFFA855F7)
private val HotPinkGlow = Color(0xFFFF2D87)
private val CoralGlow = Color(0xFFFF5E5B)
private val TangerineGlow = Color(0xFFFF9A3D)
private val GoldGlow = Color(0xFFFFD166)
private val OrchidGlow = Color(0xFFC026D3)
private val MidnightShadow = Color(0xFF0B0210)
private const val TWO_PI = (2.0 * PI).toFloat()
private const val GLOW_LAYER_SCALE = 1.72f

/**
 * Vibrant, continuously flowing dusk canvas: a vertical violet-to-wine floor,
 * one slow rotating colour ribbon, and six huge soft glows drifting on smooth
 * circular paths while their layers sway and breathe. The brushes are built
 * once per size via [drawWithCache]; per frame only layer transforms change,
 * so the Canvas draw lambda allocates nothing.
 */
@Composable
private fun WelcomeAmbientBackground(
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val drift: State<Float>? = if (animate) {
        val transition = rememberInfiniteTransition(label = "welcomeAmbient")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 22_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "welcomeAmbientDrift",
        )
    } else {
        null
    }
    val ribbonDrift: State<Float>? = if (animate) {
        val transition = rememberInfiniteTransition(label = "welcomeRibbon")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 40_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "welcomeRibbonDrift",
        )
    } else {
        null
    }

    Box(modifier.background(WelcomeObsidian)) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to WelcomeBaseTop,
                            0.48f to WelcomeBaseMiddle,
                            1f to WelcomeBaseBottom,
                        ),
                    )
                    onDrawBehind { drawRect(brush = brush) }
                },
        ) {}
        WelcomeFlowRibbon(ribbonDrift)
        AmbientGlow(
            color = PurpleGlow,
            alpha = 0.56f,
            centerX = 0.16f,
            centerY = 0.15f,
            radiusFactor = 0.82f,
            drift = drift,
            phase = 0f,
            driftX = 0.085f,
            driftY = 0.06f,
            swayDegrees = 10f,
        )
        AmbientGlow(
            color = HotPinkGlow,
            alpha = 0.56f,
            centerX = 0.84f,
            centerY = 0.24f,
            radiusFactor = 0.78f,
            drift = drift,
            phase = 0.22f,
            driftX = 0.08f,
            driftY = 0.07f,
            swayDegrees = 11f,
        )
        AmbientGlow(
            color = CoralGlow,
            alpha = 0.46f,
            centerX = 0.70f,
            centerY = 0.62f,
            radiusFactor = 0.78f,
            drift = drift,
            phase = 0.44f,
            driftX = 0.085f,
            driftY = 0.065f,
            swayDegrees = 9f,
        )
        AmbientGlow(
            color = TangerineGlow,
            alpha = 0.42f,
            centerX = 0.22f,
            centerY = 0.78f,
            radiusFactor = 0.74f,
            drift = drift,
            phase = 0.66f,
            driftX = 0.09f,
            driftY = 0.06f,
            swayDegrees = 10f,
        )
        AmbientGlow(
            color = GoldGlow,
            alpha = 0.32f,
            centerX = 0.52f,
            centerY = 0.96f,
            radiusFactor = 0.62f,
            drift = drift,
            phase = 0.86f,
            driftX = 0.07f,
            driftY = 0.05f,
            swayDegrees = 8f,
        )
        AmbientGlow(
            color = OrchidGlow,
            alpha = 0.42f,
            centerX = 0.46f,
            centerY = 0.46f,
            radiusFactor = 0.70f,
            drift = drift,
            phase = 0.55f,
            driftX = 0.095f,
            driftY = 0.07f,
            swayDegrees = 12f,
        )
        AmbientVignette()
    }
}

/**
 * One oversized square of multi-colour gradient turning slowly behind the
 * glows. Bigger than the screen's corner radius at every angle, so its edges
 * never enter the window.
 */
@Composable
private fun WelcomeFlowRibbon(drift: State<Float>?) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val side = maxOf(maxWidth, maxHeight) * 1.50f
        val layerModifier = Modifier.graphicsLayer {
            alpha = 0.24f
            if (drift != null) rotationZ = drift.value * 360f
        }
        Canvas(
            modifier = Modifier
                .requiredSize(side)
                .then(layerModifier)
                .drawWithCache {
                    val brush = Brush.linearGradient(
                        colors = listOf(
                            PurpleGlow,
                            HotPinkGlow,
                            TangerineGlow,
                            GoldGlow,
                            OrchidGlow,
                            PurpleGlow,
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                    )
                    onDrawBehind { drawRect(brush = brush) }
                },
        ) {}
    }
}

@Composable
private fun AmbientGlow(
    color: Color,
    alpha: Float,
    centerX: Float,
    centerY: Float,
    radiusFactor: Float,
    drift: State<Float>?,
    phase: Float,
    driftX: Float,
    driftY: Float,
    swayDegrees: Float,
) {
    val layerModifier = Modifier.graphicsLayer {
        if (drift == null) {
            scaleX = GLOW_LAYER_SCALE
            scaleY = GLOW_LAYER_SCALE
        } else {
            val angle = ((drift.value + phase) % 1f) * TWO_PI
            translationX = sin(angle) * driftX * size.width
            translationY = cos(angle) * driftY * size.height
            val breath = sin(angle * 2f + phase * TWO_PI)
            val scale = GLOW_LAYER_SCALE + 0.05f * breath
            scaleX = scale
            scaleY = scale
            rotationZ = sin(angle + phase * TWO_PI * 2f) * swayDegrees
        }
    }
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .then(layerModifier)
            .drawWithCache {
                // The layer is scaled up by GLOW_LAYER_SCALE around its centre,
                // so invert that here to put each glow at its intended screen position.
                val center = Offset(
                    size.width * (0.5f + (centerX - 0.5f) / GLOW_LAYER_SCALE),
                    size.height * (0.5f + (centerY - 0.5f) / GLOW_LAYER_SCALE),
                )
                val brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to color.copy(alpha = alpha),
                        0.38f to color.copy(alpha = alpha * 0.66f),
                        0.72f to color.copy(alpha = alpha * 0.22f),
                        1f to Color.Transparent,
                    ),
                    center = center,
                    radius = max(size.width, size.height) * (radiusFactor / GLOW_LAYER_SCALE),
                )
                onDrawBehind { drawRect(brush = brush) }
            },
    ) {}
}

@Composable
private fun AmbientVignette() {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val center = Offset(size.width * 0.5f, size.height * 0.44f)
                val brush = Brush.radialGradient(
                    0f to Color.Transparent,
                    0.62f to Color.Transparent,
                    0.86f to MidnightShadow.copy(alpha = 0.56f),
                    1f to WelcomeObsidian.copy(alpha = 0.86f),
                    center = center,
                    radius = max(size.width, size.height) * 0.74f,
                )
                onDrawBehind { drawRect(brush = brush) }
            },
    ) {}
}

// ---------------------------------------------------------------------------
// Live cursive greeting
// ---------------------------------------------------------------------------

private val WelcomeGreetings = listOf("hello", "नमस्ते", "hola", "bonjour", "ciao")

private const val HELLO_VIEWPORT_WIDTH = 320f
private const val HELLO_VIEWPORT_HEIGHT = 100.61f

@Composable
private fun WelcomeGreeting(
    greetingIndex: Int,
    strokeProgress: Animatable<Float, AnimationVector1D>,
    greetingAlpha: Animatable<Float, AnimationVector1D>,
    heroWidth: Dp,
) {
    val density = LocalDensity.current
    val heroHeight = heroWidth * (HELLO_VIEWPORT_HEIGHT / HELLO_VIEWPORT_WIDTH)
    val scale = with(density) { heroWidth.toPx() } / HELLO_VIEWPORT_WIDTH
    val helloPaths = remember(scale) { buildHelloStrokes(scale) }
    val helloMeasures = remember(helloPaths) {
        helloPaths.map { path -> PathMeasure().also { it.setPath(path, false) } }
    }
    val helloLengths = remember(helloMeasures) { helloMeasures.map { it.length } }
    val helloTotal = remember(helloLengths) { helloLengths.sum().coerceAtLeast(1f) }
    val helloTrims = remember(helloPaths) { List(helloPaths.size) { Path() } }
    // The official SF-Hello stroke is 60 units across a 2,564-unit padded
    // viewBox; every coordinate above is already scaled into the 320-wide
    // logical viewport, so the matching logical stroke is ~7.49 units.
    val helloStroke = remember(scale) {
        Stroke(
            width = 7.49f * scale,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }

    Box(
        modifier = Modifier
            .width(heroWidth)
            .height(heroHeight),
        contentAlignment = Alignment.Center,
    ) {
        if (greetingIndex == 0) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val progress = strokeProgress.value.coerceIn(0f, 1f)
                if (progress >= 0.999f) {
                    helloPaths.forEach { path ->
                        drawPath(
                            path = path,
                            color = Color.White,
                            alpha = greetingAlpha.value,
                            style = helloStroke,
                        )
                    }
                } else {
                    var written = helloTotal * progress
                    for (index in helloPaths.indices) {
                        val length = helloLengths[index]
                        val drawn = minOf(written, length)
                        if (drawn > 0f) {
                            val trim = helloTrims[index]
                            trim.reset()
                            helloMeasures[index].getSegment(0f, drawn, trim, true)
                            drawPath(
                                path = trim,
                                color = Color.White,
                                alpha = greetingAlpha.value,
                                style = helloStroke,
                            )
                        }
                        written -= length
                        if (written <= 0f) break
                    }
                }
            }
        } else {
            val text = WelcomeGreetings[greetingIndex]
            val fontSize = (heroWidth.value * 0.205f).coerceIn(46f, 64f).sp
            val devanagari = text.any { it.code in 0x0900..0x097F }
            Text(
                text = text,
                color = Color.White,
                fontFamily = if (devanagari) FontFamily.Serif else FontFamily.Cursive,
                fontStyle = if (devanagari) FontStyle.Normal else FontStyle.Italic,
                fontWeight = if (devanagari) FontWeight.Medium else FontWeight.Normal,
                fontSize = fontSize,
                lineHeight = fontSize,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer { alpha = greetingAlpha.value },
            )
        }
    }
}

/**
 * The official Apple Hello script as two cubic strokes (5 + 29 cubics) in a
 * 320 × 100.61 logical viewport. The coordinates are the SF-Hello SVG paths
 * mapped into that viewport, including the stroke's round-cap padding, so the
 * Canvas simply draws each cubic path and reveals it with PathMeasure.
 */
private val HELLO_STROKES = arrayOf(
    floatArrayOf(
        3.74f, 83.77f, 17.60f, 76.07f, 30.22f, 66.16f, 44.55f, 49.31f, 54.30f, 37.80f, 59.54f, 24.66f,
        59.79f, 15.60f, 59.91f, 8.86f, 56.63f, 3.74f, 50.55f, 3.74f, 43.81f, 3.74f, 39.57f, 8.86f,
        36.95f, 20.59f, 34.08f, 33.49f, 31.96f, 48.29f, 26.59f, 95.74f,
    ),
    floatArrayOf(
        27.12f, 91.10f, 29.86f, 66.95f, 40.32f, 49.32f, 53.67f, 49.32f, 61.66f, 49.32f, 66.74f, 55.68f,
        65.29f, 64.79f, 64.48f, 70.16f, 63.54f, 75.65f, 62.45f, 82.01f, 61.17f, 90.00f, 64.82f, 96.24f,
        75.88f, 96.24f, 92.01f, 96.24f, 109.61f, 87.28f, 118.62f, 73.39f, 121.69f, 68.66f, 122.94f, 64.42f,
        123.06f, 60.30f, 123.19f, 52.81f, 118.94f, 47.19f, 111.46f, 47.19f, 101.97f, 47.19f, 94.73f, 57.93f,
        94.73f, 71.66f, 94.73f, 86.38f, 102.72f, 96.74f, 119.68f, 96.74f, 142.75f, 96.74f, 168.29f, 69.05f,
        180.03f, 38.16f, 183.35f, 29.43f, 184.59f, 21.33f, 184.59f, 15.67f, 184.59f, 8.96f, 182.47f, 3.80f,
        176.48f, 3.80f, 170.61f, 3.80f, 166.74f, 8.36f, 163.25f, 15.55f, 159.15f, 23.89f, 156.13f, 35.92f,
        154.89f, 49.52f, 151.77f, 83.64f, 158.76f, 96.24f, 175.37f, 96.24f, 195.52f, 96.24f, 217.93f, 68.17f,
        229.37f, 38.06f, 232.64f, 29.43f, 233.89f, 21.33f, 233.89f, 15.67f, 233.89f, 8.96f, 231.76f, 3.80f,
        225.77f, 3.80f, 219.91f, 3.80f, 216.04f, 8.36f, 212.55f, 15.55f, 208.45f, 23.89f, 205.42f, 35.92f,
        204.18f, 49.52f, 201.06f, 83.64f, 208.05f, 96.24f, 222.89f, 96.24f, 237.71f, 96.24f, 245.76f, 83.33f,
        250.58f, 69.61f, 255.35f, 56.06f, 261.22f, 47.69f, 273.45f, 47.69f, 283.56f, 47.69f, 291.55f, 55.18f,
        291.55f, 69.28f, 291.55f, 84.88f, 281.42f, 96.62f, 268.63f, 96.74f, 257.38f, 96.87f, 249.99f, 87.76f,
        250.73f, 74.03f, 251.61f, 58.80f, 260.84f, 47.69f, 272.95f, 47.69f, 279.94f, 47.69f, 285.81f, 50.80f,
        290.42f, 54.18f, 302.93f, 63.31f, 312.57f, 57.67f, 316.26f, 48.65f,
    ),
)

private fun buildHelloStrokes(scale: Float): List<Path> = HELLO_STROKES.map { coords ->
    Path().apply {
        moveTo(coords[0] * scale, coords[1] * scale)
        var index = 2
        while (index + 5 < coords.size) {
            cubicTo(
                coords[index] * scale,
                coords[index + 1] * scale,
                coords[index + 2] * scale,
                coords[index + 3] * scale,
                coords[index + 4] * scale,
                coords[index + 5] * scale,
            )
            index += 6
        }
    }
}

// ---------------------------------------------------------------------------
// Matte popup sign-in buttons
// ---------------------------------------------------------------------------

// A matte graphite plate. The menus' 96% black disappeared whenever the moving
// background turned dark, which left the logos floating (2026-12-19, user).
private val MattePopupPlate = Color(0xFF26262A)
private val MattePopupHairline = Color.White.copy(alpha = 0.16f)
private val MattePopupShape = RoundedCornerShape(16.dp)

@Composable
private fun SignInTile(
    description: String,
    loading: Boolean,
    dimmed: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    logo: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale: State<Float> = animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "signInTilePress",
    )

    Box(
        modifier = Modifier
            .width(96.dp)
            .height(44.dp)
            .graphicsLayer {
                val scale = pressScale.value
                scaleX = scale
                scaleY = scale
                alpha = if (dimmed) 0.45f else 1f
            }
            .clip(MattePopupShape)
            .background(MattePopupPlate)
            .border(0.5.dp, MattePopupHairline, MattePopupShape)
            .semantics { contentDescription = description }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = Color.White,
                strokeWidth = 2.dp,
            )
        } else {
            logo()
        }
    }
}
