package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.InternalUrls
import com.example.ui.theme.AmethystGlow
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.MintGreen
import kotlin.math.cos
import kotlin.math.sin

/**
 * Polished rounded-square glassmorphic app/tool icons for the New Tab Quick Access grid
 * and Bookmark rows — custom crisp Canvas glyphs matching the obsidian/indigo showcase.
 */
@Composable
fun QuickAccessIconTile(
    url: String,
    badge: String,
    isDarkMode: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 54.dp
) {
    val tileBg = if (isDarkMode) {
        Brush.verticalGradient(listOf(Color(0xFF1D2336), Color(0xFF121624)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFECEFF8)))
    }
    val tileBorder = if (isDarkMode) {
        Brush.verticalGradient(listOf(Color(0xFF333D58), Color(0xFF1E2436)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFD5DCED), Color(0xFFC5CEE2)))
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(16.dp))
            .background(tileBg)
            .border(1.dp, tileBorder, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        when {
            url.contains("duckduckgo", ignoreCase = true) -> DuckDuckGoGlyph(size = 34.dp)
            url.contains("wikipedia", ignoreCase = true) -> Text(
                text = "W",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 27.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            url == InternalUrls.EXTENSIONS -> PuzzleGlyph(size = 28.dp)
            url.contains("chromewebstore", ignoreCase = true) -> WebStoreGlyph(size = 28.dp)
            url == InternalUrls.TASK_MANAGER -> CpuGaugeGlyph(size = 28.dp)
            url == InternalUrls.DEVTOOLS -> DevToolsGlyph(size = 28.dp)
            url == InternalUrls.FLAGS -> FlagsBeakerGlyph(size = 28.dp)
            url == InternalUrls.SETTINGS -> SettingsGearGlyph(size = 28.dp)
            else -> Text(
                text = badge.take(3),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = ElectricIndigo
            )
        }
    }
}

@Composable
fun DuckDuckGoGlyph(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val c = Offset(w / 2f, w / 2f)
        // Outer white ring + vibrant coral-orange circle
        drawCircle(Color.White, radius = w * 0.48f, center = c)
        drawCircle(
            brush = Brush.verticalGradient(listOf(Color(0xFFFF6B3D), Color(0xFFD8431F))),
            radius = w * 0.42f,
            center = c
        )
        // Duck head & neck
        drawCircle(Color.White, radius = w * 0.19f, center = Offset(w * 0.48f, w * 0.43f))
        drawOval(Color.White, Offset(w * 0.34f, w * 0.56f), Size(w * 0.28f, w * 0.25f))
        // Orange bill
        drawOval(Color(0xFFFFC107), Offset(w * 0.53f, w * 0.43f), Size(w * 0.22f, w * 0.12f))
        // Bowtie hint in green
        drawOval(Color(0xFF4CAF50), Offset(w * 0.40f, w * 0.65f), Size(w * 0.20f, w * 0.08f))
        // Eye
        drawCircle(Color(0xFF263238), radius = w * 0.036f, center = Offset(w * 0.53f, w * 0.39f))
    }
}

@Composable
private fun PuzzleGlyph(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val brush = Brush.linearGradient(listOf(Color(0xFF69C5FF), ElectricIndigo, AmethystGlow))
        val p = Path().apply {
            moveTo(s * 0.18f, s * 0.34f)
            lineTo(s * 0.38f, s * 0.34f)
            cubicTo(s * 0.38f, s * 0.15f, s * 0.62f, s * 0.15f, s * 0.62f, s * 0.34f)
            lineTo(s * 0.78f, s * 0.34f)
            lineTo(s * 0.78f, s * 0.50f)
            cubicTo(s * 0.94f, s * 0.50f, s * 0.94f, s * 0.70f, s * 0.78f, s * 0.70f)
            lineTo(s * 0.78f, s * 0.86f)
            lineTo(s * 0.18f, s * 0.86f)
            close()
        }
        drawPath(p, brush = brush)
    }
}

@Composable
private fun WebStoreGlyph(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        // Bag handle
        drawArc(
            color = Color(0xFFDDE3F2),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(s * 0.32f, s * 0.08f),
            size = Size(s * 0.36f, s * 0.28f),
            style = Stroke(width = s * 0.08f, cap = StrokeCap.Round)
        )
        // Bag body
        drawRoundRect(
            color = Color(0xFFE7ECF8),
            topLeft = Offset(s * 0.14f, s * 0.24f),
            size = Size(s * 0.72f, s * 0.64f),
            cornerRadius = CornerRadius(s * 0.12f, s * 0.12f)
        )
        // Colorful wheel badge inside bag
        val c = Offset(s * 0.50f, s * 0.59f)
        val r = s * 0.22f
        drawArc(Color(0xFFEA4335), 210f, 150f, true, Offset(c.x - r, c.y - r), Size(r * 2, r * 2))
        drawArc(Color(0xFFFBBC05), 0f, 120f, true, Offset(c.x - r, c.y - r), Size(r * 2, r * 2))
        drawArc(Color(0xFF34A853), 120f, 90f, true, Offset(c.x - r, c.y - r), Size(r * 2, r * 2))
        drawCircle(Color.White, r * 0.45f, c)
        drawCircle(Color(0xFF4285F4), r * 0.33f, c)
    }
}

@Composable
private fun CpuGaugeGlyph(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val brush = Brush.linearGradient(listOf(MintGreen, ElectricIndigo, AmethystGlow))
        val stroke = Stroke(width = s * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Outer chip frame
        drawRoundRect(
            brush = brush,
            topLeft = Offset(s * 0.22f, s * 0.22f),
            size = Size(s * 0.56f, s * 0.56f),
            cornerRadius = CornerRadius(s * 0.10f, s * 0.10f),
            style = stroke
        )
        // Inner core
        drawRoundRect(
            brush = brush,
            topLeft = Offset(s * 0.38f, s * 0.38f),
            size = Size(s * 0.24f, s * 0.24f),
            cornerRadius = CornerRadius(s * 0.04f, s * 0.04f)
        )
        // Pins on all four sides
        listOf(0.36f, 0.50f, 0.64f).forEach { pos ->
            drawLine(brush, Offset(s * pos, s * 0.08f), Offset(s * pos, s * 0.22f), s * 0.065f, StrokeCap.Round)
            drawLine(brush, Offset(s * pos, s * 0.78f), Offset(s * pos, s * 0.92f), s * 0.065f, StrokeCap.Round)
            drawLine(brush, Offset(s * 0.08f, s * pos), Offset(s * 0.22f, s * pos), s * 0.065f, StrokeCap.Round)
            drawLine(brush, Offset(s * 0.78f, s * pos), Offset(s * 0.92f, s * pos), s * 0.065f, StrokeCap.Round)
        }
    }
}

@Composable
private fun DevToolsGlyph(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val brush = Brush.linearGradient(listOf(Color(0xFF5DE6FF), ElectricIndigo, AmethystGlow))
        val stroke = Stroke(width = s * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Window frame
        drawRoundRect(
            brush = brush,
            topLeft = Offset(s * 0.10f, s * 0.18f),
            size = Size(s * 0.80f, s * 0.64f),
            cornerRadius = CornerRadius(s * 0.10f, s * 0.10f),
            style = stroke
        )
        drawLine(brush, Offset(s * 0.10f, s * 0.34f), Offset(s * 0.90f, s * 0.34f), s * 0.055f)
        // </> glyphs
        val leftAngle = Path().apply {
            moveTo(s * 0.37f, s * 0.49f)
            lineTo(s * 0.27f, s * 0.59f)
            lineTo(s * 0.37f, s * 0.69f)
        }
        val rightAngle = Path().apply {
            moveTo(s * 0.63f, s * 0.49f)
            lineTo(s * 0.73f, s * 0.59f)
            lineTo(s * 0.63f, s * 0.69f)
        }
        drawPath(leftAngle, brush = brush, style = stroke)
        drawPath(rightAngle, brush = brush, style = stroke)
        drawLine(brush, Offset(s * 0.54f, s * 0.47f), Offset(s * 0.46f, s * 0.71f), s * 0.065f, StrokeCap.Round)
    }
}

@Composable
private fun FlagsBeakerGlyph(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val outlineBrush = Brush.verticalGradient(listOf(Color(0xFF9AC5FF), AmethystGlow))
        val fillBrush = Brush.verticalGradient(listOf(ElectricIndigo.copy(alpha = 0.85f), AmethystGlow))
        // Liquid inside flask
        val liquid = Path().apply {
            moveTo(s * 0.33f, s * 0.58f)
            lineTo(s * 0.67f, s * 0.58f)
            lineTo(s * 0.80f, s * 0.82f)
            lineTo(s * 0.20f, s * 0.82f)
            close()
        }
        drawPath(liquid, brush = fillBrush)
        // Flask outline
        val flask = Path().apply {
            moveTo(s * 0.38f, s * 0.16f)
            lineTo(s * 0.62f, s * 0.16f)
            lineTo(s * 0.58f, s * 0.16f)
            lineTo(s * 0.58f, s * 0.42f)
            lineTo(s * 0.82f, s * 0.84f)
            lineTo(s * 0.18f, s * 0.84f)
            lineTo(s * 0.42f, s * 0.42f)
            lineTo(s * 0.42f, s * 0.16f)
        }
        drawPath(flask, brush = outlineBrush, style = Stroke(width = s * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(outlineBrush, Offset(s * 0.36f, s * 0.16f), Offset(s * 0.64f, s * 0.16f), s * 0.075f, StrokeCap.Round)
    }
}

@Composable
private fun SettingsGearGlyph(size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val s = this.size.minDimension
        val c = Offset(s / 2f, s / 2f)
        val brush = Brush.linearGradient(listOf(Color(0xFFE7ECF8), Color(0xFFAAB4CE)))
        // 8 rounded gear teeth
        for (i in 0 until 8) {
            val angle = i * Math.PI / 4.0
            val tx = c.x + (s * 0.32f * cos(angle)).toFloat()
            val ty = c.y + (s * 0.32f * sin(angle)).toFloat()
            drawCircle(brush, radius = s * 0.11f, center = Offset(tx, ty))
        }
        drawCircle(brush, radius = s * 0.31f, center = c)
        drawCircle(Color(0xFF1A2033), radius = s * 0.14f, center = c)
    }
}
