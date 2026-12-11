package com.example.ui.screens

import android.animation.ValueAnimator
import android.os.Build
import android.provider.Settings
import android.view.animation.OvershootInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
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
import com.example.SplashTiming
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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
    skipMinimumWait: Boolean = false,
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
        if (logoBitmap.height > 0) {
            logoBitmap.width.toFloat() / logoBitmap.height.toFloat()
        } else {
            1f
        }
    }

    val master = remember { Animatable(0f) }
    val splashAlpha = remember { Animatable(1f) }
    var postMasterExtraMs by remember { mutableFloatStateOf(0f) }

    val overshootEasing = remember {
        Easing { fraction ->
            OvershootInterpolator(1.25f).getInterpolation(fraction)
        }
    }
    val easeOutEasing = remember { CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f) }

    val latestIsAppReady by rememberUpdatedState(isAppReady)
    val latestOnFinished by rememberUpdatedState(onFinished)
    val latestSkipMinimumWait by rememberUpdatedState(skipMinimumWait)

    LaunchedEffect(animationsDisabled) {
        if (animationsDisabled) {
            master.snapTo(1f)
            if (!latestIsAppReady) {
                val remainingToSystemRelease =
                    SplashTiming.remainingSystemSplashWaitMs(SplashTiming.elapsedSinceProcessStartMs())
                if (remainingToSystemRelease > 0L) {
                    withTimeoutOrNull(remainingToSystemRelease) {
                        snapshotFlow { latestIsAppReady }.first { it }
                    }
                }
            }
            withFrameNanos { }
            SplashTiming.log("first frame drawn")
            if (latestSkipMinimumWait) {
                if (!latestIsAppReady) {
                    withTimeoutOrNull(2000L) {
                        snapshotFlow { latestIsAppReady }.first { it }
                    }
                }
            } else {
                delay(SplashTiming.STATIC_ANIMATIONS_DISABLED_HOLD_MS)
            }
            SplashTiming.log("fade-out started")
            latestOnFinished()
            return@LaunchedEffect
        }

        // Wait until the system splash hands off (local ready or 2500ms since process start)
        // so the deterministic master animation never runs unseen underneath the system splash.
        if (!latestIsAppReady) {
            val remainingToSystemRelease =
                SplashTiming.remainingSystemSplashWaitMs(SplashTiming.elapsedSinceProcessStartMs())
            if (remainingToSystemRelease > 0L) {
                withTimeoutOrNull(remainingToSystemRelease) {
                    snapshotFlow { latestIsAppReady }.first { it }
                }
            }
        }

        // Start master clock on the FIRST FRAME actually drawn (not at composition time)
        withFrameNanos { }
        SplashTiming.log("first frame drawn")

        if (latestSkipMinimumWait) {
            // ACTION_VIEW external link launch: short fade only once ready
            master.snapTo(1f)
            if (!latestIsAppReady) {
                var waitedNs = 0L
                var lastNs = 0L
                val maxWaitNs = SplashTiming.EXTRA_READY_WAIT_MAX_MS * 1_000_000L
                while (!latestIsAppReady && waitedNs < maxWaitNs) {
                    withFrameNanos { frameNs ->
                        if (lastNs != 0L) {
                            waitedNs += (frameNs - lastNs).coerceAtLeast(0L)
                            postMasterExtraMs = waitedNs / 1_000_000f
                        }
                        lastNs = frameNs
                    }
                }
            }
        } else {
            master.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = SplashTiming.MASTER_DURATION_MS,
                    easing = LinearEasing
                )
            )
            SplashTiming.log("master clock finished")

            // Keep final frame fully visible for at least 1300ms (and wait up to +1500ms extra if not ready yet)
            var holdNs = 0L
            var lastNs = 0L
            while (!SplashTiming.shouldFinishPostMasterHold(holdNs / 1_000_000L, latestIsAppReady)) {
                withFrameNanos { frameNs ->
                    if (lastNs != 0L) {
                        holdNs += (frameNs - lastNs).coerceAtLeast(0L)
                        postMasterExtraMs = holdNs / 1_000_000f
                    }
                    lastNs = frameNs
                }
            }
            SplashTiming.log("post-master hold finished | ready=$latestIsAppReady")
        }

        SplashTiming.log("fade-out started")
        val baseExtraMs = postMasterExtraMs
        val fadeDurationMs = SplashTiming.FADE_OUT_DURATION_MS.toFloat()
        var fadeStartNs = 0L
        while (true) {
            var elapsedFadeMs = 0f
            withFrameNanos { frameNs ->
                if (fadeStartNs == 0L) {
                    fadeStartNs = frameNs
                }
                elapsedFadeMs = ((frameNs - fadeStartNs) / 1_000_000f).coerceAtLeast(0f)
                postMasterExtraMs = baseExtraMs + elapsedFadeMs
            }
            val fraction = (elapsedFadeMs / fadeDurationMs).coerceIn(0f, 1f)
            splashAlpha.snapTo(1f - FastOutSlowInEasing.transform(fraction))
            if (fraction >= 1f) break
        }
        latestOnFinished()
    }

    // All animation values derived deterministically from master.value (plus post-master live hold time)
    val t = if (animationsDisabled) 1f else master.value.coerceIn(0f, 1f)
    val masterDurationMs = SplashTiming.MASTER_DURATION_MS.toFloat()
    val continuousMs = if (animationsDisabled) 0f else (t * masterDurationMs) + postMasterExtraMs

    // Logo entry (scale 0.6f..1.0f with small overshoot, alpha 0f..1f, rotationY 55deg..0deg): master 0.00f..0.35f
    val logoEntryFraction = (t / 0.35f).coerceIn(0f, 1f)
    val logoEntryScale = if (animationsDisabled) {
        1f
    } else {
        0.6f + 0.4f * overshootEasing.transform(logoEntryFraction)
    }
    val logoEntryAlpha = if (animationsDisabled) {
        1f
    } else {
        FastOutSlowInEasing.transform((logoEntryFraction / 0.60f).coerceIn(0f, 1f))
    }
    val logoRotationY = if (animationsDisabled) {
        0f
    } else {
        55f * (1f - FastOutSlowInEasing.transform(logoEntryFraction))
    }

    // "Ujan" and "BROWSER" fade and slide up: master 0.22f..0.45f
    val brandEase = easeOutEasing.transform(((t - 0.22f) / 0.23f).coerceIn(0f, 1f))
    val brandAlpha = if (animationsDisabled) 1f else brandEase
    val brandSlideUpDp = if (animationsDisabled) 0f else 18f * (1f - brandEase)

    // Tagline fade: master 0.45f..0.65f
    val taglineEase = easeOutEasing.transform(((t - 0.45f) / 0.20f).coerceIn(0f, 1f))
    val taglineAlpha = if (animationsDisabled) 0.8f else 0.8f * taglineEase

    // Loading bar visible and shimmering from master 0.12f
    val loadingBarAlpha = if (animationsDisabled) {
        1f
    } else {
        easeOutEasing.transform(((t - 0.12f) / 0.15f).coerceIn(0f, 1f))
    }
    val loadingShimmerFraction = if (animationsDisabled) {
        0.5f
    } else {
        val barStartMs = 0.12f * masterDurationMs
        val phase = ((continuousMs - barStartMs).coerceAtLeast(0f) % 1150f) / 1150f
        FastOutSlowInEasing.transform(phase)
    }

    // One light sweep across the logo: master 0.50f..0.78f
    val logoShimmerProgress = if (!animationsDisabled && t in 0.50f..0.78f) {
        FastOutSlowInEasing.transform(((t - 0.50f) / 0.28f).coerceIn(0f, 1f))
    } else {
        -1f
    }

    // Continuous ambient motion driven from master time
    val pulsingGlowAlpha = if (animationsDisabled) {
        0.35f
    } else {
        0.35f - 0.10f * cos(Math.PI * continuousMs / 1600.0).toFloat()
    }
    val ambientMs = (continuousMs - 0.35f * masterDurationMs).coerceAtLeast(0f)
    val logoBreathScale = if (animationsDisabled || t < 0.35f) {
        1f
    } else {
        1f + 0.0175f * (1f - cos(Math.PI * ambientMs / 1800.0).toFloat())
    }
    val logoFloatOffsetDp = if (animationsDisabled || t < 0.35f) {
        0f
    } else {
        -6f * sin(Math.PI * ambientMs / 1200.0).toFloat()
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
        val logoWidth = min(maxWidth * 0.54f, maxHeight * 0.30f).coerceAtLeast(120.dp)
        val glowSize = logoWidth * 1.55f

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
                            val combinedScale = logoEntryScale * logoBreathScale
                            scaleX = combinedScale
                            scaleY = combinedScale
                            rotationY = logoRotationY
                            translationY = logoFloatOffsetDp * density
                            alpha = logoEntryAlpha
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
                                if (logoShimmerProgress in 0f..1f) {
                                    val bandWidth = size.width * 0.44f
                                    val startX = -bandWidth + (size.width + bandWidth * 2f) * logoShimmerProgress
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

            Spacer(modifier = Modifier.height(18.dp))

            // Brand Name & Subtitle (master 0.22f..0.45f fade in + 18dp slide-up)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = brandAlpha
                    translationY = brandSlideUpDp * density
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

            // Tagline fade in (master 0.45f..0.65f)
            Text(
                text = "Your window to the web",
                fontFamily = PlusJakartaSansFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                letterSpacing = 0.3.sp,
                color = SplashTaglineIce,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = taglineAlpha
                }
            )

            Spacer(modifier = Modifier.height(52.dp))
        }

        // Bottom 4dp x 140dp rounded loading bar with continuous cyan shimmer (visible from master 0.12f)
        CyanShimmerLoadingBar(
            progressFraction = loadingShimmerFraction,
            animationsDisabled = animationsDisabled,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 36.dp)
                .graphicsLayer { alpha = loadingBarAlpha }
        )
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
