package com.example.ui.screens

import android.animation.ValueAnimator
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.animation.OvershootInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.cos
import kotlin.math.sin

private val SplashGradientTopLeft = Color(0xFF0A3FBF)
private val SplashGradientCenter = Color(0xFF04135E)
private val SplashGradientBottom = Color(0xFF010A33)
private val SplashRadialGlowColor = Color(0xFF3B82F6)
private val SplashOrbitCyan = Color(0xFF78DCFF)
private val SplashSubtitleBlue = Color(0xFF9FD0FF)
private val SplashTaglineIce = Color(0xFFC8E1FF)

@Composable
fun UjanSplashScreen(
    isAppReady: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val resources = context.resources

    val animationsDisabled = remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        val animatorsEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            true
        }
        scale == 0f || !animatorsEnabled
    }

    val logoBitmap = remember(resources) {
        ImageBitmap.imageResource(resources, R.drawable.ujan_logo_hd)
    }
    val logoPainter = remember(logoBitmap) {
        BitmapPainter(image = logoBitmap, filterQuality = FilterQuality.High)
    }
    val logoAspectRatio = remember(logoBitmap) {
        if (logoBitmap.height > 0) logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
        else 1043f / 798f
    }

    val splashAlpha = remember { Animatable(1f) }
    val logoEntryScale = remember(animationsDisabled) {
        Animatable(if (animationsDisabled) 1f else 0.6f)
    }
    val logoEntryAlpha = remember(animationsDisabled) {
        Animatable(if (animationsDisabled) 1f else 0f)
    }
    val logoRotationY = remember(animationsDisabled) {
        Animatable(if (animationsDisabled) 0f else 55f)
    }
    val logoBreathScale = remember { Animatable(1f) }
    val logoFloatOffsetDp = remember { Animatable(0f) }
    val logoShimmerProgress = remember { Animatable(-1f) }
    val brandAlpha = remember(animationsDisabled) {
        Animatable(if (animationsDisabled) 1f else 0f)
    }
    val brandSlideUpDp = remember(animationsDisabled) {
        Animatable(if (animationsDisabled) 0f else 18f)
    }
    val taglineAlpha = remember(animationsDisabled) {
        Animatable(if (animationsDisabled) 0.8f else 0f)
    }
    val loadingBarAlpha = remember(animationsDisabled) {
        Animatable(if (animationsDisabled) 1f else 0f)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "ujan_splash_infinite")
    val pulsingGlowAlpha by if (animationsDisabled) {
        remember { androidx.compose.runtime.mutableFloatStateOf(0.35f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.45f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "radial_glow_alpha"
        )
    }

    val orbitDegrees by if (animationsDisabled) {
        remember { androidx.compose.runtime.mutableFloatStateOf(35f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbit_rotation"
        )
    }

    val loadingShimmerFraction by if (animationsDisabled) {
        remember { androidx.compose.runtime.mutableFloatStateOf(0.5f) }
    } else {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "loading_bar_shimmer"
        )
    }

    val latestIsAppReady by rememberUpdatedState(isAppReady)
    val latestOnFinished by rememberUpdatedState(onFinished)

    LaunchedEffect(animationsDisabled) {
        if (animationsDisabled) {
            delay(800L)
            latestOnFinished()
            return@LaunchedEffect
        }

        val startTimeMs = SystemClock.elapsedRealtime()
        val overshootEasing = Easing { fraction ->
            OvershootInterpolator(1.25f).getInterpolation(fraction)
        }
        val easeOutEasing = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f)

        // 0ms: Logo 700ms spring/overshoot scale + alpha + 3D Y-axis flip-in
        launch {
            logoEntryScale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 700, easing = overshootEasing)
            )
        }
        launch {
            logoEntryAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
            )
        }
        launch {
            logoRotationY.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
            )
        }

        // Bottom bar fades in gently shortly after start
        launch {
            delay(250L)
            loadingBarAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 300, easing = easeOutEasing)
            )
        }

        // 450ms: "Ujan" + "B R O W S E R" fade in and slide up 18dp over 400ms ease-out
        launch {
            delay(450L)
            launch {
                brandAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 400, easing = easeOutEasing)
                )
            }
            launch {
                brandSlideUpDp.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 400, easing = easeOutEasing)
                )
            }
        }

        // 700ms: Entry finishes -> subtle breathing pulse (1.0 <-> 1.035, 1.8s) + floating (+/-6dp, 2.4s)
        launch {
            delay(700L)
            launch {
                logoBreathScale.animateTo(
                    targetValue = 1.035f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    )
                )
            }
            launch {
                logoFloatOffsetDp.animateTo(
                    targetValue = -6f,
                    animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing)
                )
                logoFloatOffsetDp.animateTo(
                    targetValue = 6f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    )
                )
            }
        }

        // 1000ms (300ms after 700ms entry): One diagonal white shimmer across the logo shape only
        launch {
            delay(1000L)
            logoShimmerProgress.snapTo(0f)
            logoShimmerProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing)
            )
            logoShimmerProgress.snapTo(-1f)
        }

        // 900ms: Tagline "Your window to the web" fades in to alpha 0.8
        launch {
            delay(900L)
            taglineAlpha.animateTo(
                targetValue = 0.8f,
                animationSpec = tween(durationMillis = 420, easing = easeOutEasing)
            )
        }

        // Minimum 1800ms display time, exit as soon as ready, max 3000ms total
        delay(1800L)
        val elapsedMs = SystemClock.elapsedRealtime() - startTimeMs
        val remainingMaxWaitMs = (3000L - elapsedMs).coerceAtLeast(0L)
        if (!latestIsAppReady && remainingMaxWaitMs > 0L) {
            withTimeoutOrNull(remainingMaxWaitMs) {
                snapshotFlow { latestIsAppReady }.first { it }
            }
        }

        splashAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
        )
        latestOnFinished()
    }

    val blockClicksInteraction = remember { MutableInteractionSource() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = splashAlpha.value }
            .clickable(
                interactionSource = blockClicksInteraction,
                indication = null,
                onClick = {}
            )
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to SplashGradientTopLeft,
                            0.48f to SplashGradientCenter,
                            1.0f to SplashGradientBottom
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width * 0.55f, size.height)
                    )
                )
            }
            .testTag("ujan_splash_screen")
    ) {
        val logoWidth = min(maxWidth * 0.62f, maxHeight * 0.36f).coerceAtLeast(160.dp)
        val glowSize = logoWidth * 1.65f
        val orbitWidth = logoWidth * 0.96f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(top = 12.dp)
            ) {
                // Soft radial blue glow (#3B82F6, alpha ~0.35 pulsing 0.25..0.45)
                Canvas(modifier = Modifier.size(glowSize)) {
                    val radius = size.minDimension / 2f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to SplashRadialGlowColor.copy(alpha = pulsingGlowAlpha),
                                0.42f to SplashRadialGlowColor.copy(alpha = pulsingGlowAlpha * 0.52f),
                                0.72f to SplashRadialGlowColor.copy(alpha = pulsingGlowAlpha * 0.16f),
                                1.0f to Color.Transparent
                            ),
                            center = center,
                            radius = radius
                        ),
                        radius = radius
                    )
                }

                // 3D Flip-in, Breathing & Floating HD Logo with SrcAtop Shimmer Sweep
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            cameraDistance = 14f * density
                            val combinedScale = logoEntryScale.value * logoBreathScale.value
                            scaleX = combinedScale
                            scaleY = combinedScale
                            rotationY = logoRotationY.value
                            translationY = logoFloatOffsetDp.value * density
                            alpha = logoEntryAlpha.value
                        }
                ) {
                    Image(
                        painter = logoPainter,
                        contentDescription = "Ujan Browser Logo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .width(logoWidth)
                            .aspectRatio(logoAspectRatio)
                            .graphicsLayer {
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                val progress = logoShimmerProgress.value
                                if (progress in 0f..1f) {
                                    val bandWidth = size.width * 0.44f
                                    val startX = -bandWidth + (size.width + bandWidth * 2f) * progress
                                    val sweepEndOffset = Offset(
                                        x = startX + bandWidth,
                                        y = size.height * 0.42f
                                    )
                                    drawRect(
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                Color.White.copy(alpha = 0.35f),
                                                Color.White.copy(alpha = 0.35f),
                                                Color.Transparent
                                            ),
                                            start = Offset(startX, 0f),
                                            end = sweepEndOffset
                                        ),
                                        blendMode = BlendMode.SrcAtop
                                    )
                                }
                            }
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Thin elliptical cyan dot orbit with fading trail
            EllipticalCyanOrbit(
                orbitDegrees = orbitDegrees,
                alpha = logoEntryAlpha.value,
                modifier = Modifier
                    .width(orbitWidth)
                    .height(34.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Brand Name & Subtitle (450ms fade in + 18dp slide-up over 400ms ease-out)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = brandAlpha.value
                    translationY = brandSlideUpDp.value * density
                }
            ) {
                Text(
                    text = "Ujan",
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 44.sp,
                    letterSpacing = 1.2.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "BROWSER",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    letterSpacing = 6.sp,
                    color = SplashSubtitleBlue,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 900ms tagline fade in
            Text(
                text = "Your window to the web",
                fontFamily = PlusJakartaSansFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                letterSpacing = 0.3.sp,
                color = SplashTaglineIce,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = taglineAlpha.value
                }
            )

            Spacer(modifier = Modifier.height(52.dp))
        }

        // Bottom 4dp x 140dp rounded loading bar with continuous cyan shimmer
        CyanShimmerLoadingBar(
            progressFraction = loadingShimmerFraction,
            animationsDisabled = animationsDisabled,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 36.dp)
                .graphicsLayer { alpha = loadingBarAlpha.value }
        )
    }
}

@Composable
private fun EllipticalCyanOrbit(
    orbitDegrees: Float,
    alpha: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.graphicsLayer { this.alpha = alpha }) {
        val rx = size.width * 0.44f
        val ry = size.height * 0.32f
        val cx = size.width / 2f
        val cy = size.height / 2f

        // Subtle thin elliptical guide line
        drawOval(
            color = SplashOrbitCyan.copy(alpha = 0.14f),
            topLeft = Offset(cx - rx, cy - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(width = 1.dp.toPx())
        )

        // Two opposing satellites (primary + secondary) with smooth fading trails
        val satellites = intArrayOf(0, 180)
        val trailCount = 14
        val baseDotRadius = 2.6.dp.toPx()

        for ((satIndex, phaseOffset) in satellites.withIndex()) {
            val scaleFactor = if (satIndex == 0) 1f else 0.78f
            for (step in trailCount downTo 0) {
                val angleDeg = orbitDegrees + phaseOffset - step * 4.8f
                val angleRad = Math.toRadians(angleDeg.toDouble())
                val x = cx + rx * cos(angleRad).toFloat()
                val y = cy + ry * sin(angleRad).toFloat()

                val depthBoost = 0.72f + 0.28f * ((sin(angleRad).toFloat() + 1f) * 0.5f)
                val decay = 1f - (step.toFloat() / (trailCount + 1))
                val dotAlpha = (decay * decay) * depthBoost * if (satIndex == 0) 0.95f else 0.7f
                val dotRadius = baseDotRadius * scaleFactor * (0.45f + 0.55f * decay) * depthBoost

                if (step <= 3) {
                    drawCircle(
                        color = SplashOrbitCyan.copy(alpha = dotAlpha * 0.28f),
                        radius = dotRadius * 2.5f,
                        center = Offset(x, y)
                    )
                }
                drawCircle(
                    color = SplashOrbitCyan.copy(alpha = dotAlpha),
                    radius = dotRadius,
                    center = Offset(x, y)
                )
            }
        }
    }
}

@Composable
private fun CyanShimmerLoadingBar(
    progressFraction: Float,
    animationsDisabled: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(140.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.14f))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (animationsDisabled) {
                drawRoundRect(
                    color = SplashOrbitCyan.copy(alpha = 0.85f),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                )
            } else {
                val shimmerWidth = size.width * 0.46f
                val travel = size.width + shimmerWidth
                val left = -shimmerWidth + travel * progressFraction
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            SplashOrbitCyan.copy(alpha = 0.65f),
                            Color.White.copy(alpha = 0.92f),
                            SplashOrbitCyan.copy(alpha = 0.65f),
                            Color.Transparent
                        ),
                        startX = left,
                        endX = left + shimmerWidth
                    )
                )
            }
        }
    }
}
