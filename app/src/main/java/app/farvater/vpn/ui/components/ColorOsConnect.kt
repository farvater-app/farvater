package app.farvater.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.farvater.vpn.R
import app.farvater.vpn.ui.theme.Ios
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ColorOsConnect(mode: ConnectMode, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Ios.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val description = stringResource(when (mode) {
        ConnectMode.Idle -> R.string.action_connect
        ConnectMode.Searching -> R.string.action_stop_search
        ConnectMode.Connecting -> R.string.action_cancel_connect
        ConnectMode.Connected -> R.string.action_disconnect
        ConnectMode.Error -> R.string.action_retry_connect
    })
    val active = mode == ConnectMode.Connected
    val busy = mode == ConnectMode.Searching || mode == ConnectMode.Connecting
    val still = LocalShellMotionDisabled.current
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, shellSpring(), label = "colorOsPress")
    val clock = rememberWinterClock(still || !busy)
    val illumination = animateFloatAsState(if (active) 1f else 0f,
        if (still) snap() else tween(280), label = "colorOsIllumination")
    val base by animateColorAsState(if (active) Color(0xFF006951) else c.cell, shellSpring(), label = "colorOsSurface")
    val end by animateColorAsState(if (active) Color(0xFF124D40) else c.highlight, shellSpring(), label = "colorOsLight")
    val ink = app.farvater.vpn.ui.ios.readableOn(base)
    val accent = if (active) ink else if (mode == ConnectMode.Error) c.red else c.tint
    Box(modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(RoundedCornerShape(32.dp)).background(Brush.linearGradient(listOf(base, base, end)))
        .then(if (focused) Modifier.border(2.dp, if (active) Color.White else c.tint, RoundedCornerShape(32.dp)) else Modifier)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick).semantics { contentDescription = description }) {
        Canvas(Modifier.align(Alignment.CenterEnd).size(150.dp).clearAndSetSemantics {}) {
            val progress = illumination.value
            val flare = sin(progress * PI).toFloat()
            val phase = if (busy && !still) clock.value * 2.2f else 0f
            val pulse = if (busy && !still) (sin(phase * 2f) + 1f) * 0.5f else 0f
            val center = Offset(size.width * (0.74f - progress * 0.09f), size.height * 0.48f)
            val radius = size.minDimension * (0.36f + progress * 0.1f + flare * 0.035f)
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.18f + flare * 0.2f + pulse * 0.08f), Color.Transparent), center, radius), radius, center)
            repeat(3) { ring ->
                drawCircle(accent.copy(alpha = 0.1f + ring * 0.04f + flare * 0.12f), radius * (0.5f + ring * 0.26f), center,
                    style = Stroke((1.4f - ring * 0.25f).dp.toPx()))
            }
            val angle = phase - 2.61f
            val beacon = center + Offset(cos(angle), sin(angle)) * (radius * 0.85f)
            drawCircle(accent.copy(alpha = 0.15f + pulse * 0.15f), (7f + pulse * 3f).dp.toPx(), beacon)
            drawCircle(accent.copy(alpha = 0.55f + pulse * 0.35f), 4.dp.toPx(), beacon)
        }
        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.size(48.dp).background(if (active) Color.White.copy(alpha = 0.18f) else c.highlight, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PowerSettingsNew, null, tint = accent, modifier = Modifier.size(27.dp).graphicsLayer {
                    scaleX = 1f + illumination.value * 0.1f
                    scaleY = scaleX
                })
            }
            Text(description, color = ink, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {})
        }
    }
}
