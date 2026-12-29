package app.farvater.vpn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.farvater.vpn.R
import app.farvater.vpn.ui.theme.Ios
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WinterHero(mode: ConnectMode, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val still = rememberWinterStill()
    val clock = rememberWinterClock(still || (mode != ConnectMode.Searching && mode != ConnectMode.Connecting))
    val illumination = remember { Animatable(if (mode == ConnectMode.Connected) 1f else 0f) }
    LaunchedEffect(mode, still) {
        val target = if (mode == ConnectMode.Connected) 1f else 0f
        if (still) illumination.snapTo(target) else illumination.animateTo(target, tween(if (target > 0f) 1200 else 500))
    }
    val description = stringResource(when (mode) {
        ConnectMode.Idle -> R.string.action_connect
        ConnectMode.Searching -> R.string.action_stop_search
        ConnectMode.Connecting -> R.string.action_cancel_connect
        ConnectMode.Connected -> R.string.action_disconnect
        ConnectMode.Error -> R.string.action_retry_connect
    })
    val dark = Ios.colors.dark
    val focusColor = Ios.colors.tint
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box(modifier.widthIn(max = 288.dp).aspectRatio(1f).drawWithContent {
        if (pressed) scale(0.98f) { this@drawWithContent.drawContent() } else drawContent()
    }.clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = description }) {
        Image(
            painter = painterResource(if (dark) R.drawable.winter_harbour_night else R.drawable.winter_harbour_day),
            contentDescription = null,
            modifier = Modifier.matchParentSize().graphicsLayer()
        )
        Canvas(Modifier.matchParentSize()) {
            scale(size.width / 300f, size.height / 300f, pivot = Offset.Zero) {
                if (focused) drawCircle(focusColor, 128f, Offset(150f, 133f), style = Stroke(2f))
                val time = if (still) 0f else clock.value
                harbourBeacon(mode, time)
                // The tree in both harbour vectors uses the original 240-unit lamp grid.
                translate(68.4f, 29f) {
                    scale(0.68f, 0.68f, pivot = Offset.Zero) {
                        winterLights(mode, illumination.value, time, still)
                    }
                }
            }
        }
    }
}

private val beam = Path().apply {
    moveTo(0f, -1f)
    lineTo(96f, -11f)
    lineTo(96f, 11f)
    lineTo(0f, 1f)
    close()
}
private val beamLight = Brush.horizontalGradient(listOf(Color(0xFFFFEDAB), Color(0x00FFEDAB)), 0f, 96f)
private val lantern = Brush.radialGradient(listOf(Color(0xFFFFE590), Color(0x00FFE590)), Offset.Zero, 13f)
private val ring = Stroke(2.4f, cap = StrokeCap.Round)

private fun DrawScope.harbourBeacon(mode: ConnectMode, time: Float) {
    if (mode == ConnectMode.Idle) return
    val moving = mode == ConnectMode.Searching || mode == ConnectMode.Connecting
    val color = when (mode) {
        ConnectMode.Connected -> Color(0xFF66FFE1)
        ConnectMode.Error -> Color(0xFFFF7872)
        else -> Color(0xFFFFEFBB)
    }
    translate(230f, 105f) {
        if (mode != ConnectMode.Error) {
            val sweep = when (mode) {
                ConnectMode.Searching -> 18f * sin(time * 2f)
                ConnectMode.Connecting -> 6f * sin(time * 3f)
                else -> 0f
            }
            rotate(-146.2f + sweep, pivot = Offset.Zero) {
                drawPath(beam, beamLight, alpha = 0.76f)
            }
            drawCircle(lantern, 13f, Offset.Zero)
        }
        drawCircle(color, 2.6f, Offset.Zero)
    }
    if (moving) {
        drawArc(color, time * 150f - 90f, if (mode == ConnectMode.Searching) 95f else 245f,
            false, Offset(134f, 247f), Size(32f, 32f), style = ring)
    } else {
        drawCircle(color, 16f, Offset(150f, 263f), style = ring)
    }
}

private val lampColors = listOf(Color(0xFFFFCE70), Color(0xFFFF7B75), Color(0xFF82F7E5))
private val lampOffsets = List(42) { index ->
    val tier = 5 - index / 7
    val lamp = index % 7
    val width = 28f + tier * 14f
    Offset(120f + (lamp - 3) * width * 0.25f, 90f + tier * 32f + 12f * sin(lamp * PI.toFloat() / 6f))
}
private val lampHalos = lampColors.map { color ->
    Brush.radialGradient(listOf(color.copy(alpha = 0.54f), color.copy(alpha = 0f)), Offset.Zero, 10f)
}
private val summit = winterStar(Offset(120f, 33f), 14f)
private val flareBrush = Brush.radialGradient(listOf(Color(0x99FFCF63), Color(0x00FFCF63)), Offset(120f, 33f), 32f)

private fun DrawScope.winterLights(mode: ConnectMode, progress: Float, time: Float, still: Boolean) {
    for (index in lampOffsets.indices) {
        val power = winterLampPower(mode, progress, time, index, still)
        val point = lampOffsets[index]
        val shade = (5 - index / 7 + index % 7) % lampColors.size
        if (power > 0f) {
            translate(point.x, point.y) {
                drawCircle(lampHalos[shade], 10f, Offset.Zero, alpha = power)
            }
        }
        drawCircle(Color(0xFF52796A), 2.2f, point)
        if (power > 0f) drawCircle(lampColors[shade], 2.2f, point, alpha = power)
        if (power > 0.7f) drawCircle(Color(0xFFFFF6DD), 0.8f, point)
    }
    val starPower = winterStarPower(mode, progress, time, still)
    val center = Offset(120f, 33f)
    val starColor = if (mode == ConnectMode.Error) Color(0xFFD96C65) else Color(0xFFFFDF92)
    if (starPower > 0f) {
        val flare = if (progress in 0.83f..0.99f && !still) 1.3f else 1f
        scale(flare, flare, pivot = center) {
            drawCircle(flareBrush, 32f, center, alpha = starPower)
        }
        drawPath(summit, starColor, alpha = starPower)
    }
    if (mode == ConnectMode.Error) drawPath(winterStar(center, 17f), starColor, style = Stroke(1.5f))
}

internal fun winterLampPower(mode: ConnectMode, progress: Float, time: Float, index: Int, still: Boolean): Float {
    if (mode == ConnectMode.Searching || mode == ConnectMode.Connecting) {
        if (still) return if (index % 7 == 0) 0.7f else 0.15f
        val cursor = (time * 13f) % 42f
        val distance = (cursor - index + 42f) % 42f
        return (1f - distance / 7f).coerceIn(0.12f, 1f)
    }
    return (progress * 43f - index).coerceIn(0f, 1f)
}

internal fun winterStarPower(mode: ConnectMode, progress: Float, time: Float, still: Boolean): Float = when (mode) {
    ConnectMode.Searching, ConnectMode.Connecting -> if (still) 0.8f else 0.85f + 0.15f * sin(time * 2f)
    ConnectMode.Connected -> 0.7f + 0.3f * ((progress - 0.82f) / 0.18f).coerceIn(0f, 1f)
    else -> progress.coerceIn(0f, 1f)
}

internal fun winterStar(center: Offset, radius: Float): Path = Path().apply {
    repeat(10) { i ->
        val angle = -PI / 2 + i * PI / 5
        val r = if (i % 2 == 0) radius else radius * 0.43f
        val x = center.x + cos(angle).toFloat() * r
        val y = center.y + sin(angle).toFloat() * r
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
