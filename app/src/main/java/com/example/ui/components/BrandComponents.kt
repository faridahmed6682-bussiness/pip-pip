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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ChromeBlue
import com.example.ui.theme.ShieldRed

/**
 * Twin-pip orbital logo matching Pip Pip's custom icon aesthetic.
 */
@Composable
fun PipPipLogo(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    incognito: Boolean = false
) {
    val bgColor = if (incognito) Color(0xFF211C2E) else Color(0xFF16181D)
    val ringColor = if (incognito) Color(0xFF4A3D68) else Color(0xFF2C313C)
    val orbitColor = if (incognito) Color(0xFF6B5A91) else Color(0xFF4C5568)
    val primaryPip = if (incognito) Color(0xFFC4B5FD) else ChromeBlue
    val secondaryPip = Color(0xFFE8EAED)

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val s = w / 512f
        val center = Offset(w / 2f, w / 2f)

        drawCircle(color = bgColor, radius = 240f * s, center = center)
        drawCircle(
            color = ringColor,
            radius = 186f * s,
            center = center,
            style = Stroke(width = 22f * s)
        )

        rotate(degrees = -34f, pivot = center) {
            drawOval(
                color = orbitColor,
                topLeft = Offset(112f * s, 184f * s),
                size = Size(288f * s, 144f * s),
                style = Stroke(width = 18f * s)
            )
        }

        drawCircle(color = primaryPip, radius = 44f * s, center = Offset(196f * s, 212f * s))
        drawCircle(color = secondaryPip, radius = 44f * s, center = Offset(316f * s, 300f * s))
    }
}

/**
 * Draws the shield emblem used for content blocking status.
 */
@Composable
fun ShieldBadgeIcon(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    active: Boolean = true,
    label: String = "uO",
    tint: Color = ShieldRed
) {
    val fill = if (active) tint else Color(0xFF5F6368)
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.5f, h * 0.06f)
                lineTo(w * 0.90f, h * 0.22f)
                lineTo(w * 0.86f, h * 0.60f)
                quadraticTo(w * 0.78f, h * 0.84f, w * 0.5f, h * 0.95f)
                quadraticTo(w * 0.22f, h * 0.84f, w * 0.14f, h * 0.60f)
                lineTo(w * 0.10f, h * 0.22f)
                close()
            }
            drawPath(path = path, color = fill)
            drawPath(
                path = path,
                color = Color.White.copy(alpha = 0.28f),
                style = Stroke(width = w * 0.06f)
            )
        }
        Text(
            text = label,
            color = Color.White,
            fontSize = (size.value * 0.36f).sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Small square tab count indicator.
 */
@Composable
fun TabCountBadge(
    count: Int,
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Box(
        modifier = modifier
            .size(22.dp)
            .border(1.8.dp, borderColor, RoundedCornerShape(6.dp))
            .background(Color.Transparent, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (count > 99) ":D" else count.toString(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            ),
            color = borderColor
        )
    }
}
