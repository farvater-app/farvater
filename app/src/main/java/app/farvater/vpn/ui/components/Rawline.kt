// SPDX-License-Identifier: GPL-3.0-only
// Adapted 2026-12-24 from RawlineMobile's MobileGlass, MobilePalette and MobileOrbArtwork.
// Upstream authors and revision are listed in docs/ui-performance.md.
package app.farvater.vpn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.farvater.vpn.ui.theme.Ios
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun Modifier.rawlinePlate(radius: Dp = 20.dp, highlight: Color? = null): Modifier {
    val dark = Ios.colors.dark
    val shape = RoundedCornerShape(radius)
    val body = remember(dark, highlight) {
        val colors = when {
            highlight != null -> listOf(
                highlight.copy(alpha = (if (dark) 44f else 36f) / 255),
                highlight.copy(alpha = (if (dark) 26f else 20f) / 255),
            )
            dark -> listOf(Color(0x0FFFFFFF), Color(0x09FFFFFF))
            else -> listOf(Color(0xCDFFFFFF), Color(0xA0F8F8FA))
        }
        Brush.verticalGradient(colors)
    }
    val rim = remember(dark, highlight) {
        val line = highlight ?: if (dark) Color.White else Color.Black
        val top = if (highlight != null) 90f else if (dark) 30f else 20f
        val bottom = if (highlight != null) 50f else if (dark) 14f else 12f
        Brush.verticalGradient(listOf(line.copy(alpha = top / 255), line.copy(alpha = bottom / 255)))
    }
    return background(body, shape).border(0.75.dp, rim, shape)
}

@Composable
internal fun RawlineOrb(diameter: Dp, mode: ConnectMode, pulse: () -> Float, spin: () -> Float) {
    val c = Ios.colors
    val active = mode == ConnectMode.Connected
    val busy = mode == ConnectMode.Connecting || mode == ConnectMode.Searching
    val ink = if (mode == ConnectMode.Error) c.red else c.label
    Spacer(Modifier.size(diameter).drawWithCache {
        val origin = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension * 0.32f
        val amplitude = if (active) 1f else if (busy) 0.6f else 0.3f
        val edge = Path().apply {
            for (i in 0..144) {
                val theta = i * PI / 72
                val swell = 1 + amplitude * (0.06 * sin(8 * theta) + 0.02 * sin(3 * theta))
                val x = origin.x + (r * swell * cos(theta)).toFloat()
                val y = origin.y + (r * swell * sin(theta)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        val body = Brush.linearGradient(
            if (c.dark) listOf(Color(0x3CFFFFFF), Color(0x10FFFFFF))
            else listOf(Color(0xEBFFFFFF), Color(0x78E8E8F0)),
            origin - Offset(r, r), origin + Offset(r, r),
        )
        val rim = Brush.verticalGradient(
            if (c.dark) listOf(Color(0xBEFFFFFF), Color(0x2EFFFFFF))
            else listOf(Color(0x22000000), Color(0x10000000)),
            origin.y - r, origin.y + r,
        )
        val glint = Brush.radialGradient(
            listOf(Color.White.copy(alpha = if (c.dark) 0.235f else 0.78f), Color.Transparent),
            origin - Offset(r * 0.49f, r * 0.49f), r * 0.8f,
        )
        val glow = Brush.radialGradient(listOf(ink.copy(alpha = 0.133f), Color.Transparent), origin, r * 1.55f)
        val stroke = Stroke(1.dp.toPx())
        val edgeStroke = Stroke(1.2.dp.toPx())
        val runner = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        val power = Stroke(r * 0.055f, cap = StrokeCap.Round)
        val glyph = r * 0.34f
        val symbol = if (mode == ConnectMode.Idle) c.secondaryLabel else ink
        onDrawBehind {
            if (active || busy) {
                drawCircle(glow, r * 1.55f)
                for (index in 0..2) {
                    val travel = (pulse() + index / 3f) % 1f
                    drawCircle(ink, r * (1.08f + 0.5f * travel), alpha = (1 - travel) * (1 - travel) * 0.27f * amplitude, style = stroke)
                }
            }
            drawPath(edge, body)
            drawPath(edge, glint)
            drawPath(edge, rim, style = edgeStroke)
            if (busy) {
                val ring = r * 1.14f
                drawArc(ink, spin() * 360f, 225f, false, origin - Offset(ring, ring), Size(2 * ring, 2 * ring), style = runner)
            }
            drawArc(symbol, -55f, 290f, false, origin - Offset(glyph, glyph), Size(2 * glyph, 2 * glyph), style = power)
            drawLine(symbol, origin - Offset(0f, glyph * 1.3f), origin - Offset(0f, glyph * 0.15f), power.width, StrokeCap.Round)
        }
    })
}
