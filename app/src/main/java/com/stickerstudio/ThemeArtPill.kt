package com.stickerstudio

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Signature 60x28dp sky toggle pill wrapped in a generous 68x48dp touch target.
 * Reads animation progress inside Canvas / offset / graphicsLayer for zero per-frame recomposition.
 */
@Composable
fun ThemeArtPill(
    isDark: Boolean,
    onToggle: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptics = rememberAppHaptics()
    val travelPx = with(density) { 32.dp.toPx() }
    var pillCenter by remember { mutableStateOf(Offset.Zero) }

    val progress by
        animateFloatAsState(
            targetValue = if (isDark) 1f else 0f,
            animationSpec =
                spring(dampingRatio = 0.66f, stiffness = Spring.StiffnessMediumLow),
            label = "themePillProgress",
        )

    val interactionSource = remember { MutableInteractionSource() }
    val daySkyBrush = remember {
        Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF7DD3FC)))
    }
    val nightSkyBrush = remember {
        Brush.verticalGradient(listOf(Color(0xFF131A2D), Color(0xFF252D48)))
    }
    val glowColors = remember { listOf(Color.White.copy(alpha = 0.35f), Color.Transparent) }

    Box(
        modifier =
            modifier
                .width(68.dp)
                .height(48.dp)
                .semantics {
                    contentDescription =
                        if (isDark) "Switch to light mode" else "Switch to AMOLED dark mode"
                }
                .toggleable(
                    value = isDark,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Switch,
                ) {
                    haptics.toggle(!isDark)
                    onToggle(pillCenter)
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier =
                Modifier.width(60.dp)
                    .height(28.dp)
                    .tactileScale(interactionSource, pressedScale = 0.94f)
                    .onGloballyPositioned { coords ->
                        val pos = coords.positionInRoot()
                        pillCenter =
                            Offset(
                                pos.x + coords.size.width / 2f,
                                pos.y + coords.size.height / 2f,
                            )
                    }
                    .clip(RoundedCornerShape(999.dp))
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = progress.coerceIn(0f, 1f)
                val w = size.width
                val h = size.height

                val skyBrush =
                    when {
                        t <= 0.001f -> daySkyBrush
                        t >= 0.999f -> nightSkyBrush
                        else -> {
                            val topColor = lerpColor(Color(0xFF38BDF8), Color(0xFF131A2D), t)
                            val bottomColor = lerpColor(Color(0xFF7DD3FC), Color(0xFF252D48), t)
                            Brush.verticalGradient(listOf(topColor, bottomColor))
                        }
                    }
                drawRect(brush = skyBrush)

                val cloudAlpha = (1f - t).coerceIn(0f, 1f)
                if (cloudAlpha > 0.01f) {
                    val drift = t * h * 0.45f
                    drawCircle(
                        Color.White.copy(alpha = 0.55f * cloudAlpha),
                        h * 0.34f,
                        Offset(w * 0.68f, h * 0.78f + drift),
                    )
                    drawCircle(
                        Color.White.copy(alpha = 0.55f * cloudAlpha),
                        h * 0.28f,
                        Offset(w * 0.84f, h * 0.82f + drift),
                    )
                    drawCircle(
                        Color.White.copy(alpha = 0.92f * cloudAlpha),
                        h * 0.26f,
                        Offset(w * 0.62f, h * 0.92f + drift),
                    )
                    drawCircle(
                        Color.White.copy(alpha = 0.95f * cloudAlpha),
                        h * 0.30f,
                        Offset(w * 0.76f, h * 0.90f + drift),
                    )
                    drawCircle(
                        Color.White.copy(alpha = 0.90f * cloudAlpha),
                        h * 0.24f,
                        Offset(w * 0.90f, h * 0.92f + drift),
                    )
                }

                val starAlpha = t
                if (starAlpha > 0.01f) {
                    val starLift = (1f - t) * h * 0.3f
                    val starColor = Color(0xFFE2E8F0)
                    drawCircle(
                        starColor.copy(alpha = 0.95f * starAlpha),
                        h * 0.065f,
                        Offset(w * 0.20f, h * 0.28f - starLift),
                    )
                    drawCircle(
                        starColor.copy(alpha = 0.70f * starAlpha),
                        h * 0.045f,
                        Offset(w * 0.36f, h * 0.52f - starLift),
                    )
                    drawCircle(
                        starColor.copy(alpha = 0.85f * starAlpha),
                        h * 0.055f,
                        Offset(w * 0.24f, h * 0.72f - starLift),
                    )
                    drawCircle(
                        starColor.copy(alpha = 0.60f * starAlpha),
                        h * 0.040f,
                        Offset(w * 0.44f, h * 0.28f - starLift),
                    )
                    drawCircle(
                        starColor.copy(alpha = 0.75f * starAlpha),
                        h * 0.038f,
                        Offset(w * 0.48f, h * 0.68f - starLift),
                    )
                }

                val knobCenterX = 14.dp.toPx() + travelPx * t
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            colors = glowColors,
                            center = Offset(knobCenterX, h / 2f),
                            radius = h * 0.65f,
                        ),
                    radius = h * 0.65f,
                    center = Offset(knobCenterX, h / 2f),
                )
            }

            Box(
                modifier =
                    Modifier.align(Alignment.CenterStart)
                        .offset {
                            IntOffset((3.dp.toPx() + travelPx * progress).roundToInt(), 0)
                        }
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LightMode,
                    contentDescription = null,
                    tint = Color(0xFFF59E0B),
                    modifier =
                        Modifier.size(14.dp).graphicsLayer {
                            val s = (1f - progress).coerceIn(0f, 1f)
                            alpha = s
                            rotationZ = -90f * progress
                            scaleX = 0.6f + 0.4f * s
                            scaleY = 0.6f + 0.4f * s
                        },
                )
                Icon(
                    imageVector = Icons.Rounded.DarkMode,
                    contentDescription = null,
                    tint = Color(0xFF1E293B),
                    modifier =
                        Modifier.size(14.dp).graphicsLayer {
                            val s = progress.coerceIn(0f, 1f)
                            alpha = s
                            rotationZ = 90f * (1f - progress)
                            scaleX = 0.6f + 0.4f * s
                            scaleY = 0.6f + 0.4f * s
                        },
                )
            }
        }
    }
}

private fun lerpColor(start: Color, stop: Color, fraction: Float): Color =
    Color(
        red = start.red + (stop.red - start.red) * fraction,
        green = start.green + (stop.green - start.green) * fraction,
        blue = start.blue + (stop.blue - start.blue) * fraction,
        alpha = start.alpha + (stop.alpha - start.alpha) * fraction,
    )

/** Single-mount GPU snapshot radial reveal host (zero dual-mounting, zero idle recording). */
@Composable
fun RadialThemeRevealHost(
    isDark: Boolean,
    onFlipTheme: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (triggerReveal: (Offset) -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val graphicsLayer = rememberGraphicsLayer()
    val revealProgress = remember { Animatable(1f) }
    val clipOval = remember { Path() }
    var snapshotBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var revealOrigin by remember { mutableStateOf(Offset.Zero) }
    var maxRadius by remember { mutableFloatStateOf(0f) }
    var isRevealing by remember { mutableStateOf(false) }
    var captureRequested by remember { mutableStateOf(false) }

    val trigger: (Offset) -> Unit = { origin ->
        if (!isRevealing && !captureRequested) {
            scope.launch {
                captureRequested = true
                repeat(2) { withFrameNanos {} }
                if (graphicsLayer.size == IntSize.Zero) {
                    captureRequested = false
                    onFlipTheme(!isDark)
                    return@launch
                }
                val bmp = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
                captureRequested = false
                if (bmp == null) {
                    onFlipTheme(!isDark)
                    return@launch
                }
                val w = bmp.width.toFloat()
                val h = bmp.height.toFloat()
                val furthest =
                    maxOf(
                        hypot(origin.x, origin.y),
                        hypot(w - origin.x, origin.y),
                        hypot(origin.x, h - origin.y),
                        hypot(w - origin.x, h - origin.y),
                    )
                revealOrigin = origin
                maxRadius = furthest
                snapshotBitmap = bmp
                revealProgress.snapTo(0f)
                isRevealing = true
                onFlipTheme(!isDark)
                revealProgress.animateTo(
                    targetValue = 1f,
                    animationSpec =
                        tween(
                            durationMillis = 480,
                            easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
                        ),
                )
                isRevealing = false
                snapshotBitmap = null
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val bmp = snapshotBitmap
        if (isRevealing && bmp != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawImage(
                    image = bmp,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                )
            }
        }

        Box(
            modifier =
                Modifier.fillMaxSize().drawWithContent {
                    if (isRevealing && maxRadius > 0f) {
                        val r = maxRadius * revealProgress.value
                        clipOval.reset()
                        clipOval.addOval(
                            Rect(
                                left = revealOrigin.x - r,
                                top = revealOrigin.y - r,
                                right = revealOrigin.x + r,
                                bottom = revealOrigin.y + r,
                            )
                        )
                        clipPath(clipOval) { this@drawWithContent.drawContent() }
                    } else if (captureRequested) {
                        graphicsLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(graphicsLayer)
                    } else {
                        this@drawWithContent.drawContent()
                    }
                }
        ) {
            content(trigger)
        }
    }
}
