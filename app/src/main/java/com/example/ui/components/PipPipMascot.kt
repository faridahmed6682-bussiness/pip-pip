package com.example.ui.components

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.MascotAnimationMode
import kotlin.math.abs

enum class MascotMood {
    IDLE,
    FOCUSED,
    SLEEPING,
    YAWNING,
    SEARCHING_SIGNAL,
    SCRATCHING_HEAD,
    HOLDING_NOTEBOOK,
    WAVE_THUMBS_UP,
    INCOGNITO
}

/**
 * Resolves the active animation tier for the mascot:
 * pauses cleanly when the app is backgrounded/screen-off and honors Android's
 * system reduced-motion setting (animator_duration_scale == 0).
 */
@Composable
fun rememberEffectiveMascotAnimationMode(
    userMode: MascotAnimationMode
): MascotAnimationMode {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isPreview = LocalInspectionMode.current

    var isStarted by remember(lifecycleOwner) {
        mutableStateOf(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val systemReducedMotion = remember(context, isPreview) {
        if (isPreview) {
            false
        } else {
            runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                ) == 0f
            }.getOrDefault(false)
        }
    }

    return MascotAnimationMode.resolveEffective(
        userMode = userMode,
        isLifecycleStarted = isStarted,
        systemReducedMotion = systemReducedMotion
    )
}

/**
 * Lightweight pure-Canvas white cat mascot wearing pastel-gradient space goggles
 * and a planet collar badge. Zero videos, GIFs, or heavy bitmaps.
 */
@Composable
fun PipPipMascot(
    modifier: Modifier = Modifier,
    size: Dp = 112.dp,
    mood: MascotMood = MascotMood.IDLE,
    animationMode: MascotAnimationMode = MascotAnimationMode.ON,
    isDarkMode: Boolean = true,
    isIncognito: Boolean = false,
    lookOffset: Offset = Offset.Zero,
    contentDescriptionText: String = "Pip Pip cat mascot"
) {
    val effectiveMood = if (isIncognito && (mood == MascotMood.IDLE || mood == MascotMood.FOCUSED)) {
        MascotMood.INCOGNITO
    } else {
        mood
    }
    val effectiveAnim = rememberEffectiveMascotAnimationMode(animationMode)

    // Defer animation reads to the Canvas draw phase so ticks never trigger recomposition.
    val breathState: () -> Float
    val waveState: () -> Float
    val pulseState: () -> Float
    val blinkState: () -> Float

    if (effectiveAnim == MascotAnimationMode.OFF) {
        breathState = { 0f }
        waveState = { 0f }
        pulseState = { 0.5f }
        blinkState = { 1f }
    } else {
        val transition = rememberInfiniteTransition(label = "pip_pip_mascot")
        val breathDuration = if (effectiveAnim == MascotAnimationMode.REDUCED) 4200 else 2400
        val waveDuration = if (effectiveAnim == MascotAnimationMode.REDUCED) 2200 else 1100
        val pulseDuration = if (effectiveAnim == MascotAnimationMode.REDUCED) 3600 else 1800

        val b = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(breathDuration, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breath"
        )
        val w = transition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(waveDuration, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "wave"
        )
        val p = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(pulseDuration, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulse"
        )
        val bl = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "blink"
        )

        val reduced = effectiveAnim == MascotAnimationMode.REDUCED
        breathState = { if (reduced) b.value * 0.45f else b.value }
        waveState = { if (reduced) w.value * 0.35f else w.value }
        pulseState = { p.value }
        blinkState = {
            val bv = bl.value
            if (!reduced && bv in 0.92f..0.97f) {
                (abs(bv - 0.945f) / 0.025f).coerceIn(0.1f, 1f)
            } else {
                1f
            }
        }
    }

    val clampedLook = Offset(
        x = lookOffset.x.coerceIn(-1f, 1f),
        y = lookOffset.y.coerceIn(-1f, 1f)
    )

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDescriptionText }
    ) {
        val breath = breathState()
        val wavePhase = waveState()
        val pulsePhase = pulseState()
        val blinkOpen = blinkState()
        val w = this.size.width
        val h = this.size.height
        val s = minOf(w, h)
        val cx = w * 0.5f
        val floatY = -breath * s * 0.024f
        val cy = h * 0.52f + floatY

        drawAmbientBackdrop(
            cx = cx,
            cy = cy,
            s = s,
            isDarkMode = isDarkMode,
            isIncognito = isIncognito || effectiveMood == MascotMood.INCOGNITO,
            pulse = pulsePhase
        )

        // Subtle torso shoulders below head
        drawTorsoAndCollar(
            cx = cx,
            cy = cy,
            s = s,
            isDarkMode = isDarkMode,
            isIncognito = isIncognito || effectiveMood == MascotMood.INCOGNITO
        )

        // Ears behind head
        drawEars(
            cx = cx,
            cy = cy,
            s = s,
            perked = effectiveMood == MascotMood.FOCUSED || effectiveMood == MascotMood.SEARCHING_SIGNAL
        )

        // Fluffy round white head
        drawHead(cx = cx, cy = cy, s = s)

        // Rosy cheeks + whiskers
        drawCheeksAndWhiskers(cx = cx, cy = cy, s = s)

        // Eyes & expression
        drawEyesAndMouth(
            cx = cx,
            cy = cy,
            s = s,
            mood = effectiveMood,
            look = clampedLook,
            blinkOpen = blinkOpen,
            breath = breath
        )

        // Goggles or incognito stealth sunglasses
        if (effectiveMood == MascotMood.INCOGNITO || isIncognito) {
            drawStealthSunglasses(cx = cx, cy = cy, s = s, isDarkMode = isDarkMode, pulse = pulsePhase)
        } else {
            val gogglesLowered = effectiveMood == MascotMood.SEARCHING_SIGNAL
            drawPastelGoggles(
                cx = cx,
                cy = cy,
                s = s,
                isDarkMode = isDarkMode,
                lowered = gogglesLowered,
                pulse = pulsePhase
            )
        }

        // Mood-specific paws and lightweight animated props
        when (effectiveMood) {
            MascotMood.WAVE_THUMBS_UP -> drawWavingPaw(cx, cy, s, wavePhase, pulsePhase)
            MascotMood.HOLDING_NOTEBOOK -> drawNotebookAndPaws(cx, cy, s)
            MascotMood.SCRATCHING_HEAD -> drawScratchingPawAndQuestion(cx, cy, s, wavePhase)
            MascotMood.SLEEPING -> drawSleepZs(cx, cy, s, pulsePhase)
            MascotMood.SEARCHING_SIGNAL -> drawSignalArcs(cx, cy, s, pulsePhase)
            MascotMood.IDLE -> drawSmallPeekPaw(cx, cy, s, wavePhase * 0.45f)
            MascotMood.FOCUSED -> drawSmallPeekPaw(cx, cy, s, 0.25f)
            MascotMood.YAWNING -> drawSleepZs(cx, cy, s, pulsePhase * 0.6f)
            MascotMood.INCOGNITO -> drawSmallPeekPaw(cx, cy, s, 0f)
        }
    }
}

private fun DrawScope.drawAmbientBackdrop(
    cx: Float,
    cy: Float,
    s: Float,
    isDarkMode: Boolean,
    isIncognito: Boolean,
    pulse: Float
) {
    val haloColor = when {
        isIncognito -> Color(0xFF9B72FF).copy(alpha = if (isDarkMode) 0.30f else 0.16f)
        isDarkMode -> Color(0xFF7CE7F2).copy(alpha = 0.22f)
        else -> Color(0xFFBCA6FF).copy(alpha = 0.18f)
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(haloColor, Color.Transparent),
            center = Offset(cx, cy * 0.96f),
            radius = s * 0.49f
        ),
        radius = s * 0.49f,
        center = Offset(cx, cy * 0.96f)
    )

    // Delicate orbital ring arc evoking the space companion theme
    if (isDarkMode) {
        rotate(degrees = -14f, pivot = Offset(cx, cy + s * 0.04f)) {
            drawArc(
                brush = Brush.linearGradient(
                    colors = if (isIncognito) {
                        listOf(Color.Transparent, Color(0xFFB388FF).copy(alpha = 0.45f), Color.Transparent)
                    } else {
                        listOf(
                            Color.Transparent,
                            Color(0xFF7CE7F2).copy(alpha = 0.42f),
                            Color(0xFFF5A9E1).copy(alpha = 0.38f),
                            Color.Transparent
                        )
                    }
                ),
                startAngle = 15f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(cx - s * 0.47f, cy - s * 0.16f),
                size = Size(s * 0.94f, s * 0.36f),
                style = Stroke(width = s * 0.024f, cap = StrokeCap.Round)
            )
        }
    }

    // Tiny corner star sparkle
    val starAlpha = 0.45f + 0.45f * kotlin.math.sin(pulse * Math.PI * 2).toFloat().let { abs(it) }
    drawSparkle(
        center = Offset(cx + s * 0.35f, cy - s * 0.30f),
        radius = s * 0.042f,
        color = Color(0xFFFFD86B).copy(alpha = starAlpha)
    )
    drawSparkle(
        center = Offset(cx - s * 0.36f, cy - s * 0.22f),
        radius = s * 0.026f,
        color = Color(0xFF7CE7F2).copy(alpha = starAlpha * 0.9f)
    )
}

private fun DrawScope.drawTorsoAndCollar(
    cx: Float,
    cy: Float,
    s: Float,
    isDarkMode: Boolean,
    isIncognito: Boolean
) {
    val bodyTop = cy + s * 0.20f
    // Fluffy white chest
    drawOval(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFECEAF6)),
            startY = bodyTop,
            endY = bodyTop + s * 0.28f
        ),
        topLeft = Offset(cx - s * 0.24f, bodyTop),
        size = Size(s * 0.48f, s * 0.26f)
    )

    // Pastel cyan-lavender collar
    val collarColors = if (isIncognito) {
        listOf(Color(0xFF4A3D6E), Color(0xFF7E57C2), Color(0xFF4A3D6E))
    } else {
        listOf(Color(0xFF73E2EE), Color(0xFFAFA2F7), Color(0xFF81DDF2))
    }
    drawRoundRect(
        brush = Brush.horizontalGradient(collarColors),
        topLeft = Offset(cx - s * 0.19f, cy + s * 0.21f),
        size = Size(s * 0.38f, s * 0.072f),
        cornerRadius = CornerRadius(s * 0.04f, s * 0.04f)
    )

    // Subtle collar glow in dark mode
    if (isDarkMode) {
        drawRoundRect(
            color = (if (isIncognito) Color(0xFFB388FF) else Color(0xFF7CE7F2)).copy(alpha = 0.30f),
            topLeft = Offset(cx - s * 0.19f, cy + s * 0.21f),
            size = Size(s * 0.38f, s * 0.072f),
            cornerRadius = CornerRadius(s * 0.04f, s * 0.04f),
            style = Stroke(width = s * 0.015f)
        )
    }

    // Round planet collar badge
    val badgeCenter = Offset(cx, cy + s * 0.29f)
    val badgeR = s * 0.068f
    drawCircle(
        color = Color(0xFF4D4273),
        radius = badgeR + s * 0.008f,
        center = badgeCenter
    )
    drawCircle(
        brush = Brush.linearGradient(
            colors = if (isIncognito) {
                listOf(Color(0xFF9C7AFF), Color(0xFF53398D))
            } else {
                listOf(Color(0xFF8CF0F5), Color(0xFFB09DFF))
            }
        ),
        radius = badgeR,
        center = badgeCenter
    )
    // Mini planet inside badge
    drawCircle(
        color = Color(0xFF6B53A8).copy(alpha = 0.72f),
        radius = badgeR * 0.42f,
        center = badgeCenter
    )
    rotate(degrees = -22f, pivot = badgeCenter) {
        drawOval(
            color = Color.White.copy(alpha = 0.92f),
            topLeft = Offset(badgeCenter.x - badgeR * 0.72f, badgeCenter.y - badgeR * 0.22f),
            size = Size(badgeR * 1.44f, badgeR * 0.44f),
            style = Stroke(width = s * 0.012f)
        )
    }
}

private fun DrawScope.drawEars(cx: Float, cy: Float, s: Float, perked: Boolean) {
    val lift = if (perked) s * 0.025f else 0f
    // Left outer ear
    val leftOuter = Path().apply {
        moveTo(cx - s * 0.28f, cy - s * 0.10f)
        quadraticTo(cx - s * 0.34f, cy - s * 0.37f - lift, cx - s * 0.19f, cy - s * 0.36f - lift)
        quadraticTo(cx - s * 0.09f, cy - s * 0.31f, cx - s * 0.06f, cy - s * 0.22f)
        close()
    }
    drawPath(
        leftOuter,
        brush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFECEAF5)))
    )
    // Left inner pink ear
    val leftInner = Path().apply {
        moveTo(cx - s * 0.24f, cy - s * 0.15f)
        quadraticTo(cx - s * 0.27f, cy - s * 0.31f - lift * 0.7f, cx - s * 0.19f, cy - s * 0.30f - lift * 0.7f)
        quadraticTo(cx - s * 0.13f, cy - s * 0.26f, cx - s * 0.11f, cy - s * 0.21f)
        close()
    }
    drawPath(
        leftInner,
        brush = Brush.verticalGradient(listOf(Color(0xFFF6B7C9), Color(0xFFEFA1B8)))
    )

    // Right outer ear
    val rightOuter = Path().apply {
        moveTo(cx + s * 0.28f, cy - s * 0.10f)
        quadraticTo(cx + s * 0.34f, cy - s * 0.37f - lift, cx + s * 0.19f, cy - s * 0.36f - lift)
        quadraticTo(cx + s * 0.09f, cy - s * 0.31f, cx + s * 0.06f, cy - s * 0.22f)
        close()
    }
    drawPath(
        rightOuter,
        brush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFECEAF5)))
    )
    // Right inner pink ear
    val rightInner = Path().apply {
        moveTo(cx + s * 0.24f, cy - s * 0.15f)
        quadraticTo(cx + s * 0.27f, cy - s * 0.31f - lift * 0.7f, cx + s * 0.19f, cy - s * 0.30f - lift * 0.7f)
        quadraticTo(cx + s * 0.13f, cy - s * 0.26f, cx + s * 0.11f, cy - s * 0.21f)
        close()
    }
    drawPath(
        rightInner,
        brush = Brush.verticalGradient(listOf(Color(0xFFF6B7C9), Color(0xFFEFA1B8)))
    )
}

private fun DrawScope.drawHead(cx: Float, cy: Float, s: Float) {
    // Soft shadow under chin for depth
    drawOval(
        color = Color(0xFF282048).copy(alpha = 0.20f),
        topLeft = Offset(cx - s * 0.28f, cy + s * 0.06f),
        size = Size(s * 0.56f, s * 0.22f)
    )
    // Main fluffy white head
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFFBFBFF), Color(0xFFE6E4F2)),
            center = Offset(cx - s * 0.05f, cy - s * 0.08f),
            radius = s * 0.38f
        ),
        topLeft = Offset(cx - s * 0.32f, cy - s * 0.26f),
        size = Size(s * 0.64f, s * 0.50f)
    )
    // Subtle cheek fur tufts
    drawCircle(Color(0xFFFDFDFF), radius = s * 0.085f, center = Offset(cx - s * 0.26f, cy + s * 0.06f))
    drawCircle(Color(0xFFFDFDFF), radius = s * 0.085f, center = Offset(cx + s * 0.26f, cy + s * 0.06f))
}

private fun DrawScope.drawCheeksAndWhiskers(cx: Float, cy: Float, s: Float) {
    // Rosy pastel blushes
    drawOval(
        color = Color(0xFFFFB5C9).copy(alpha = 0.42f),
        topLeft = Offset(cx - s * 0.26f, cy + s * 0.05f),
        size = Size(s * 0.11f, s * 0.055f)
    )
    drawOval(
        color = Color(0xFFFFB5C9).copy(alpha = 0.42f),
        topLeft = Offset(cx + s * 0.15f, cy + s * 0.05f),
        size = Size(s * 0.11f, s * 0.055f)
    )

    // Delicate whiskers
    val whiskerColor = Color(0xFFD0CEE0)
    val stroke = Stroke(width = s * 0.011f, cap = StrokeCap.Round)
    drawLine(whiskerColor, Offset(cx - s * 0.20f, cy + s * 0.06f), Offset(cx - s * 0.37f, cy + s * 0.04f), stroke.width)
    drawLine(whiskerColor, Offset(cx - s * 0.20f, cy + s * 0.09f), Offset(cx - s * 0.36f, cy + s * 0.11f), stroke.width)
    drawLine(whiskerColor, Offset(cx + s * 0.20f, cy + s * 0.06f), Offset(cx + s * 0.37f, cy + s * 0.04f), stroke.width)
    drawLine(whiskerColor, Offset(cx + s * 0.20f, cy + s * 0.09f), Offset(cx + s * 0.36f, cy + s * 0.11f), stroke.width)
}

private fun DrawScope.drawEyesAndMouth(
    cx: Float,
    cy: Float,
    s: Float,
    mood: MascotMood,
    look: Offset,
    blinkOpen: Float,
    breath: Float
) {
    val eyeY = cy + s * 0.005f
    val eyeSep = s * 0.145f
    val leftEyeCenter = Offset(cx - eyeSep, eyeY)
    val rightEyeCenter = Offset(cx + eyeSep, eyeY)

    if (mood == MascotMood.SLEEPING || mood == MascotMood.YAWNING) {
        // Cozy curved closed eyes
        val eyeStroke = Stroke(width = s * 0.025f, cap = StrokeCap.Round)
        listOf(leftEyeCenter, rightEyeCenter).forEach { c ->
            val p = Path().apply {
                moveTo(c.x - s * 0.06f, c.y + s * 0.005f)
                quadraticTo(c.x, c.y + s * 0.045f, c.x + s * 0.06f, c.y + s * 0.005f)
            }
            drawPath(p, color = Color(0xFF43302A), style = eyeStroke)
        }
    } else if (mood != MascotMood.INCOGNITO) {
        val eyeR = s * 0.072f
        val lookShift = Offset(look.x * s * 0.022f, look.y * s * 0.015f)
        listOf(leftEyeCenter, rightEyeCenter).forEach { center ->
            withTransform({
                scale(scaleX = 1f, scaleY = blinkOpen, pivot = center)
            }) {
                // Warm amber-brown outer iris ring
                drawCircle(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF3E2921), Color(0xFF8C5D32), Color(0xFFD5A052))
                    ),
                    radius = eyeR,
                    center = center + lookShift * 0.45f
                )
                // Deep dark pupil
                drawCircle(
                    color = Color(0xFF1F1616),
                    radius = eyeR * 0.72f,
                    center = center + lookShift
                )
                // Primary bright sparkle highlight
                drawCircle(
                    color = Color.White,
                    radius = eyeR * 0.28f,
                    center = center + lookShift + Offset(-eyeR * 0.28f, -eyeR * 0.28f)
                )
                // Secondary tiny lower sparkle
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = eyeR * 0.13f,
                    center = center + lookShift + Offset(eyeR * 0.24f, eyeR * 0.28f)
                )
            }
        }
    }

    // Pink cute nose
    val noseY = cy + s * 0.065f
    val nosePath = Path().apply {
        moveTo(cx - s * 0.026f, noseY - s * 0.01f)
        quadraticTo(cx, noseY - s * 0.022f, cx + s * 0.026f, noseY - s * 0.01f)
        quadraticTo(cx + s * 0.014f, noseY + s * 0.020f, cx, noseY + s * 0.022f)
        quadraticTo(cx - s * 0.014f, noseY + s * 0.020f, cx - s * 0.026f, noseY - s * 0.01f)
        close()
    }
    drawPath(nosePath, color = Color(0xFFF38DA6))

    // Mouth based on mood
    when (mood) {
        MascotMood.YAWNING -> {
            val yawnH = s * (0.055f + breath * 0.028f)
            drawOval(
                color = Color(0xFFC25C72),
                topLeft = Offset(cx - s * 0.036f, noseY + s * 0.030f),
                size = Size(s * 0.072f, yawnH)
            )
            drawOval(
                color = Color(0xFFF38DA6),
                topLeft = Offset(cx - s * 0.022f, noseY + s * 0.030f + yawnH * 0.55f),
                size = Size(s * 0.044f, yawnH * 0.35f)
            )
        }
        MascotMood.SCRATCHING_HEAD -> {
            val m = Path().apply {
                moveTo(cx - s * 0.045f, noseY + s * 0.052f)
                quadraticTo(cx - s * 0.015f, noseY + s * 0.040f, cx + s * 0.015f, noseY + s * 0.058f)
                quadraticTo(cx + s * 0.036f, noseY + s * 0.048f, cx + s * 0.048f, noseY + s * 0.052f)
            }
            drawPath(m, color = Color(0xFF5A3B3D), style = Stroke(width = s * 0.016f, cap = StrokeCap.Round))
        }
        else -> {
            // Happy tiny cat smile with pink tongue peek for idle/wave/focused
            val showTongue = mood == MascotMood.WAVE_THUMBS_UP || mood == MascotMood.IDLE || mood == MascotMood.FOCUSED
            if (showTongue) {
                drawOval(
                    color = Color(0xFFD96F86),
                    topLeft = Offset(cx - s * 0.032f, noseY + s * 0.036f),
                    size = Size(s * 0.064f, s * 0.048f)
                )
            }
            val smile = Path().apply {
                moveTo(cx - s * 0.068f, noseY + s * 0.034f)
                quadraticTo(cx - s * 0.030f, noseY + s * 0.068f, cx, noseY + s * 0.032f)
                quadraticTo(cx + s * 0.030f, noseY + s * 0.068f, cx + s * 0.068f, noseY + s * 0.034f)
            }
            drawPath(
                smile,
                color = Color(0xFF573B3D),
                style = Stroke(width = s * 0.017f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

private fun DrawScope.drawPastelGoggles(
    cx: Float,
    cy: Float,
    s: Float,
    isDarkMode: Boolean,
    lowered: Boolean,
    pulse: Float
) {
    val goggleY = if (lowered) cy - s * 0.095f else cy - s * 0.245f
    val goggleW = s * 0.50f
    val goggleH = s * 0.165f
    val left = cx - goggleW / 2f

    // Strap sides hugging head
    drawLine(
        color = Color(0xFF69C5DA),
        start = Offset(cx - s * 0.31f, goggleY + goggleH * 0.56f),
        end = Offset(left + s * 0.015f, goggleY + goggleH * 0.52f),
        strokeWidth = s * 0.040f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color(0xFFAA96F0),
        start = Offset(cx + s * 0.31f, goggleY + goggleH * 0.56f),
        end = Offset(left + goggleW - s * 0.015f, goggleY + goggleH * 0.52f),
        strokeWidth = s * 0.040f,
        cap = StrokeCap.Round
    )

    // Subtle neon glow halo around goggles when Dark Mode is active
    if (isDarkMode) {
        val glowAlpha = 0.24f + 0.14f * abs(kotlin.math.sin(pulse * Math.PI * 2).toFloat())
        drawRoundRect(
            brush = Brush.horizontalGradient(
                listOf(
                    Color(0xFF4BE7FF).copy(alpha = glowAlpha),
                    Color(0xFFC29BFF).copy(alpha = glowAlpha),
                    Color(0xFFFF9DE2).copy(alpha = glowAlpha)
                )
            ),
            topLeft = Offset(left - s * 0.022f, goggleY - s * 0.020f),
            size = Size(goggleW + s * 0.044f, goggleH + s * 0.040f),
            cornerRadius = CornerRadius(goggleH * 0.52f, goggleH * 0.52f)
        )
    }

    // Outer pastel frame
    drawRoundRect(
        brush = Brush.horizontalGradient(
            colors = listOf(Color(0xFF7BE7F2), Color(0xFFBDA6FF), Color(0xFFF3B3E3))
        ),
        topLeft = Offset(left, goggleY),
        size = Size(goggleW, goggleH),
        cornerRadius = CornerRadius(goggleH * 0.48f, goggleH * 0.48f)
    )

    // Inner iridescent visor glass
    val pad = s * 0.020f
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color(0xFF9BF2FA).copy(alpha = 0.88f),
                Color(0xFFD9C4FF).copy(alpha = 0.85f),
                Color(0xFFFFC8EC).copy(alpha = 0.88f)
            ),
            start = Offset(left, goggleY),
            end = Offset(left + goggleW, goggleY + goggleH)
        ),
        topLeft = Offset(left + pad, goggleY + pad),
        size = Size(goggleW - pad * 2f, goggleH - pad * 2f),
        cornerRadius = CornerRadius(goggleH * 0.40f, goggleH * 0.40f)
    )

    // Crisp lens reflection stripe
    drawLine(
        color = Color.White.copy(alpha = 0.72f),
        start = Offset(left + s * 0.075f, goggleY + goggleH * 0.28f),
        end = Offset(left + s * 0.21f, goggleY + goggleH * 0.28f),
        strokeWidth = s * 0.022f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color.White.copy(alpha = 0.55f),
        start = Offset(left + s * 0.29f, goggleY + goggleH * 0.28f),
        end = Offset(left + s * 0.37f, goggleY + goggleH * 0.28f),
        strokeWidth = s * 0.018f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawStealthSunglasses(
    cx: Float,
    cy: Float,
    s: Float,
    isDarkMode: Boolean,
    pulse: Float
) {
    val y = cy - s * 0.068f
    val lensW = s * 0.21f
    val lensH = s * 0.135f
    val bridge = s * 0.036f
    val leftX = cx - bridge / 2f - lensW
    val rightX = cx + bridge / 2f

    // Stealth temples
    drawLine(
        Color(0xFF28233B),
        Offset(cx - s * 0.31f, y + s * 0.025f),
        Offset(leftX, y + s * 0.035f),
        strokeWidth = s * 0.024f,
        cap = StrokeCap.Round
    )
    drawLine(
        Color(0xFF28233B),
        Offset(cx + s * 0.31f, y + s * 0.025f),
        Offset(rightX + lensW, y + s * 0.035f),
        strokeWidth = s * 0.024f,
        cap = StrokeCap.Round
    )

    // Subtle violet stealth glow in dark mode
    if (isDarkMode) {
        val alpha = 0.28f + 0.12f * abs(kotlin.math.sin(pulse * Math.PI * 2).toFloat())
        drawRoundRect(
            color = Color(0xFFB388FF).copy(alpha = alpha),
            topLeft = Offset(leftX - s * 0.015f, y - s * 0.015f),
            size = Size(lensW * 2 + bridge + s * 0.03f, lensH + s * 0.03f),
            cornerRadius = CornerRadius(s * 0.06f, s * 0.06f)
        )
    }

    // Bridge
    drawLine(
        Color(0xFF3E355C),
        Offset(cx - bridge / 2f, y + lensH * 0.30f),
        Offset(cx + bridge / 2f, y + lensH * 0.30f),
        strokeWidth = s * 0.028f,
        cap = StrokeCap.Round
    )

    // Left & Right sleek dark sunglasses lenses
    listOf(leftX, rightX).forEach { lx ->
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(Color(0xFF171422), Color(0xFF2B2244), Color(0xFF433368))
            ),
            topLeft = Offset(lx, y),
            size = Size(lensW, lensH),
            cornerRadius = CornerRadius(s * 0.055f, s * 0.055f)
        )
        drawRoundRect(
            color = Color(0xFFB388FF).copy(alpha = 0.55f),
            topLeft = Offset(lx, y),
            size = Size(lensW, lensH),
            cornerRadius = CornerRadius(s * 0.055f, s * 0.055f),
            style = Stroke(width = s * 0.012f)
        )
        // Diagonal glossy reflection
        drawLine(
            color = Color(0xFFD5BFFF).copy(alpha = 0.45f),
            start = Offset(lx + s * 0.038f, y + lensH * 0.24f),
            end = Offset(lx + s * 0.095f, y + lensH * 0.72f),
            strokeWidth = s * 0.020f,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawWavingPaw(
    cx: Float,
    cy: Float,
    s: Float,
    wavePhase: Float,
    pulse: Float
) {
    val pivot = Offset(cx + s * 0.22f, cy + s * 0.25f)
    rotate(degrees = wavePhase * 14f, pivot = pivot) {
        // Fluffy raised arm
        drawOval(
            color = Color(0xFFFDFDFF),
            topLeft = Offset(cx + s * 0.20f, cy + s * 0.04f),
            size = Size(s * 0.16f, s * 0.24f)
        )
        // Pink paw pad
        drawOval(
            color = Color(0xFFF5A7B8),
            topLeft = Offset(cx + s * 0.246f, cy + s * 0.105f),
            size = Size(s * 0.068f, s * 0.050f)
        )
        // Cute toe beans
        drawCircle(Color(0xFFF5A7B8), s * 0.015f, Offset(cx + s * 0.246f, cy + s * 0.078f))
        drawCircle(Color(0xFFF5A7B8), s * 0.016f, Offset(cx + s * 0.280f, cy + s * 0.068f))
        drawCircle(Color(0xFFF5A7B8), s * 0.015f, Offset(cx + s * 0.314f, cy + s * 0.080f))
    }

    // Celebratory sparkles
    val sparkleScale = 0.65f + 0.35f * abs(kotlin.math.sin(pulse * Math.PI * 2).toFloat())
    drawSparkle(Offset(cx + s * 0.40f, cy - s * 0.06f), s * 0.042f * sparkleScale, Color(0xFF7CE7F2))
    drawSparkle(Offset(cx - s * 0.37f, cy + s * 0.08f), s * 0.032f * sparkleScale, Color(0xFFFFD86B))
}

private fun DrawScope.drawSmallPeekPaw(cx: Float, cy: Float, s: Float, tilt: Float) {
    val pivot = Offset(cx + s * 0.21f, cy + s * 0.30f)
    rotate(degrees = tilt * 10f, pivot = pivot) {
        drawOval(
            color = Color(0xFFFFFFFF),
            topLeft = Offset(cx + s * 0.18f, cy + s * 0.16f),
            size = Size(s * 0.135f, s * 0.18f)
        )
        drawOval(
            color = Color(0xFFF5B0C0),
            topLeft = Offset(cx + s * 0.218f, cy + s * 0.205f),
            size = Size(s * 0.056f, s * 0.040f)
        )
        drawCircle(Color(0xFFF5B0C0), s * 0.012f, Offset(cx + s * 0.218f, cy + s * 0.185f))
        drawCircle(Color(0xFFF5B0C0), s * 0.013f, Offset(cx + s * 0.246f, cy + s * 0.177f))
        drawCircle(Color(0xFFF5B0C0), s * 0.012f, Offset(cx + s * 0.274f, cy + s * 0.186f))
    }
}

private fun DrawScope.drawNotebookAndPaws(cx: Float, cy: Float, s: Float) {
    val nbW = s * 0.36f
    val nbH = s * 0.20f
    val nbLeft = cx - nbW / 2f
    val nbTop = cy + s * 0.18f

    // Notebook cover
    drawRoundRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFF9EB4FF), Color(0xFFD0A9F5))),
        topLeft = Offset(nbLeft - s * 0.016f, nbTop - s * 0.012f),
        size = Size(nbW + s * 0.032f, nbH + s * 0.024f),
        cornerRadius = CornerRadius(s * 0.03f, s * 0.03f)
    )
    // Open cream pages
    drawRoundRect(
        color = Color(0xFFFFFBF4),
        topLeft = Offset(nbLeft, nbTop),
        size = Size(nbW, nbH),
        cornerRadius = CornerRadius(s * 0.02f, s * 0.02f)
    )
    // Center crease
    drawLine(
        color = Color(0xFFD6CEE6),
        start = Offset(cx, nbTop + s * 0.01f),
        end = Offset(cx, nbTop + nbH - s * 0.01f),
        strokeWidth = s * 0.012f
    )
    // Tiny notebook lines
    val lineColor = Color(0xFFB5B0CF)
    for (i in 0..2) {
        val ly = nbTop + s * (0.048f + i * 0.042f)
        drawLine(lineColor, Offset(nbLeft + s * 0.028f, ly), Offset(cx - s * 0.022f, ly), s * 0.011f, StrokeCap.Round)
        drawLine(lineColor, Offset(cx + s * 0.022f, ly), Offset(nbLeft + nbW - s * 0.028f, ly), s * 0.011f, StrokeCap.Round)
    }
    // Paws holding sides of notebook
    drawOval(Color.White, Offset(nbLeft - s * 0.055f, nbTop + s * 0.055f), Size(s * 0.088f, s * 0.085f))
    drawOval(Color.White, Offset(nbLeft + nbW - s * 0.033f, nbTop + s * 0.055f), Size(s * 0.088f, s * 0.085f))
}

private fun DrawScope.drawScratchingPawAndQuestion(cx: Float, cy: Float, s: Float, wavePhase: Float) {
    val tapY = wavePhase * s * 0.022f
    // Paw reaching up beside right ear
    drawOval(
        color = Color(0xFFFFFFFF),
        topLeft = Offset(cx + s * 0.21f, cy - s * 0.22f + tapY),
        size = Size(s * 0.135f, s * 0.175f)
    )
    drawCircle(Color(0xFFF5A7B8), s * 0.022f, Offset(cx + s * 0.275f, cy - s * 0.17f + tapY))

    // Cute bobbing question mark stroke
    val qx = cx + s * 0.37f
    val qy = cy - s * 0.30f - tapY * 0.7f
    val qPath = Path().apply {
        moveTo(qx - s * 0.028f, qy)
        cubicTo(qx - s * 0.028f, qy - s * 0.055f, qx + s * 0.045f, qy - s * 0.055f, qx + s * 0.040f, qy - s * 0.008f)
        cubicTo(qx + s * 0.036f, qy + s * 0.020f, qx + s * 0.005f, qy + s * 0.022f, qx + s * 0.005f, qy + s * 0.050f)
    }
    drawPath(qPath, color = Color(0xFFBCA6FF), style = Stroke(width = s * 0.022f, cap = StrokeCap.Round))
    drawCircle(Color(0xFF7CE7F2), s * 0.015f, Offset(qx + s * 0.005f, qy + s * 0.085f))
}

private fun DrawScope.drawSleepZs(cx: Float, cy: Float, s: Float, pulse: Float) {
    val rise = pulse * s * 0.09f
    val alpha = (1f - pulse * 0.6f).coerceIn(0.25f, 0.9f)
    drawZ(Offset(cx + s * 0.26f, cy - s * 0.20f - rise), s * 0.065f, Color(0xFFBCA6FF).copy(alpha = alpha))
    drawZ(Offset(cx + s * 0.36f, cy - s * 0.31f - rise * 0.7f), s * 0.048f, Color(0xFF7CE7F2).copy(alpha = alpha * 0.85f))
}

private fun DrawScope.drawZ(origin: Offset, size: Float, color: Color) {
    val path = Path().apply {
        moveTo(origin.x, origin.y)
        lineTo(origin.x + size, origin.y)
        lineTo(origin.x, origin.y + size)
        lineTo(origin.x + size, origin.y + size)
    }
    drawPath(path, color = color, style = Stroke(width = size * 0.22f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawSignalArcs(cx: Float, cy: Float, s: Float, pulse: Float) {
    val origin = Offset(cx + s * 0.24f, cy - s * 0.24f)
    for (i in 1..3) {
        val phase = (pulse + i * 0.25f) % 1f
        val r = s * (0.06f + i * 0.055f)
        val alpha = (1f - phase).coerceIn(0.18f, 0.92f)
        drawArc(
            color = if (i % 2 == 0) Color(0xFFBCA6FF).copy(alpha = alpha) else Color(0xFF7CE7F2).copy(alpha = alpha),
            startAngle = -85f,
            sweepAngle = 70f,
            useCenter = false,
            topLeft = Offset(origin.x - r, origin.y - r),
            size = Size(r * 2, r * 2),
            style = Stroke(width = s * 0.018f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawSparkle(center: Offset, radius: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x, center.y, center.x + radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y + radius)
        quadraticTo(center.x, center.y, center.x - radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y - radius)
        close()
    }
    drawPath(path, color = color)
}
