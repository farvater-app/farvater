package app.farvater.vpn.ui.ios

import app.farvater.vpn.ui.components.shellSpring
import app.farvater.vpn.R
import androidx.compose.ui.res.stringResource
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.farvater.vpn.ui.components.rawlinePlate
import app.farvater.vpn.ui.theme.Ios
import app.farvater.vpn.ui.theme.IosMotion
import app.farvater.vpn.ui.theme.IosType
import app.farvater.vpn.ui.theme.NothingLabel
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.iosPress(
    enabled: Boolean = true,
    scaleTo: Float = 0.96f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) scaleTo else 1f,
        spring(dampingRatio = IosMotion.SnappyDamping, stiffness = IosMotion.SnappyStiffness),
        label = "press",
    )
    val alpha by animateFloatAsState(if (pressed) 0.75f else 1f, spring(stiffness = 700f), label = "dim")
    graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onLongClick = onLongClick,
            onClick = onClick,
        )
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.iosRowPress(onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shell = Ios.shell
    val scale by animateFloatAsState(if (shell && pressed) 0.985f else 1f, shellSpring(), label = "rowPress")
    graphicsLayer { scaleX = scale; scaleY = scale }.combinedClickable(
        interactionSource = interaction,
        indication = LocalIndication.current,
        onLongClick = onLongClick,
        onClick = onClick,
    )
}

val SectionCorner = 24.dp

@Composable
@ReadOnlyComposable
fun sectionCorner(): Dp = when {
    !Ios.material -> 18.dp
    Ios.contour -> 28.dp
    Ios.observatory -> 4.dp
    Ios.flyme -> 10.dp
    Ios.colorOs -> 32.dp
    Ios.origin -> 26.dp
    Ios.hyper -> 22.dp
    Ios.harmony -> 20.dp
    Ios.oneUi -> 26.dp
    Ios.oxygen -> 18.dp
    Ios.witch -> 18.dp
    else -> SectionCorner
}

fun originRim(dark: Boolean): Brush = Brush.verticalGradient(
    if (dark) {
        listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f))
    } else {
        listOf(Color.White, Color(0xFF1B2350).copy(alpha = 0.08f))
    },
)

val SheetCorner: Dp
    @Composable @ReadOnlyComposable get() = when { Ios.flyme -> 16.dp; Ios.colorOs -> 32.dp; Ios.material -> 28.dp; else -> 34.dp }

@Composable
fun IosLargeTitle(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = Ios.colors
    val material = Ios.material
    if (Ios.observatory) {
        app.farvater.vpn.ui.AtlasHeading(title, subtitle, modifier, trailing)
        return
    }
    if (Ios.shell) {
        val inset = if (Ios.contour) Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            else Modifier.padding(start = 24.dp, end = 20.dp, top = 28.dp, bottom = 16.dp)
        Column(modifier.fillMaxWidth().then(inset)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = if (Ios.flyme) FontWeight.Medium else FontWeight.Bold, letterSpacing = (-0.5).sp),
                    color = c.label, modifier = Modifier.weight(1f))
                if (LocalDensity.current.fontScale <= 1.3f) trailing()
            }
            if (subtitle != null) {
                Spacer(Modifier.height(8.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.secondaryLabel)
            }
            if (LocalDensity.current.fontScale > 1.3f) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End, content = trailing)
            }
        }
        return
    }
    if ((Ios.witch || Ios.winter || Ios.shell) && LocalDensity.current.fontScale > 1.3f) {
        Column(modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 28.dp, bottom = 14.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge, color = c.label)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.secondaryLabel)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
        return
    }
    if (Ios.oneUi) {
        val screenHeight = LocalConfiguration.current.screenHeightDp
        val height = if (screenHeight <= 700) (screenHeight * 0.24f).dp.coerceIn(96.dp, 168.dp)
            else (screenHeight * 0.3f).dp.coerceIn(190.dp, 300.dp)
        Column(
            modifier.fillMaxWidth().heightIn(min = height).padding(start = 24.dp, end = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            Text(
                title,
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Medium, fontSize = 34.sp, lineHeight = 41.sp),
                color = c.label,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.padding(end = 12.dp),
            )
            if (subtitle != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.secondaryLabel,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().height(52.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                content = trailing,
            )
        }
        return
    }
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(
            modifier.fillMaxWidth().padding(
                start = 20.dp,
                end = if (material) 12.dp else 16.dp,
                top = if (material) 28.dp else 12.dp,
                bottom = if (material) 14.dp else 10.dp,
            ),
        ) {
            Text(
                title,
                style = if (material) MaterialTheme.typography.headlineLarge else IosType.largeTitle,
                color = c.label,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = if (material) MaterialTheme.typography.bodyMedium else IosType.subheadline,
                    color = c.secondaryLabel,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(
                start = 20.dp,
                end = if (material) 12.dp else 16.dp,
                top = if (material) 28.dp else 12.dp,
                bottom = if (material) 14.dp else 10.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = if (material) MaterialTheme.typography.headlineLarge else IosType.largeTitle,
                color = c.label,
                maxLines = 1,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = if (material) MaterialTheme.typography.bodyMedium else IosType.subheadline,
                    color = c.secondaryLabel,
                )
            }
        }
        trailing()
    }
}

@Composable
fun IosCompactBar(title: String, visible: Boolean, modifier: Modifier = Modifier, backdrop: GlassBackdrop? = null) {
    val c = Ios.colors
    val largeText = (Ios.winter || Ios.shell) && LocalDensity.current.fontScale > 1.3f
    val p by animateFloatAsState(if (visible) 1f else 0f, tween(180), label = "bar")
    if (p == 0f) return
    if (Ios.material) {
        Box(
            modifier.fillMaxWidth().then(if (largeText) Modifier.heightIn(min = 64.dp) else Modifier.height(64.dp)).graphicsLayer { alpha = p }.background(c.bar),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = c.label,
                maxLines = if (largeText) Int.MAX_VALUE else 1,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        return
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .graphicsLayer { alpha = p }
            .liquidGlass(
                backdrop,
                RectangleShape,
                GlassStyles.Chrome,
                tint = c.background.copy(alpha = if (c.dark) 0.55f else 0.6f),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            title,
            style = IosType.headline,
            color = c.label,
            modifier = Modifier.graphicsLayer { translationY = (1f - p) * 8.dp.toPx() },
        )
    }
}

@Composable
fun IosSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    footerColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Ios.colors
    val material = Ios.material
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        when {
            header != null && Ios.nothing -> Text(
                header.uppercase(),
                style = NothingLabel,
                color = c.secondaryLabel,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
            )
            header != null && Ios.contour -> Text(
                header, style = MaterialTheme.typography.titleSmall, color = c.secondaryLabel,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
            )
            header != null && material -> Text(
                header,
                style = MaterialTheme.typography.titleSmall,
                color = if (Ios.shell || Ios.hyper || Ios.harmony || Ios.oneUi || Ios.oxygen) c.secondaryLabel else c.tint,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
            )
            header != null -> Text(
                header,
                style = IosType.subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = c.secondaryLabel,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 18.dp, bottom = 8.dp),
            )
            else -> Spacer(Modifier.height(if (Ios.contour) 8.dp else if (material) 16.dp else 20.dp))
        }
        val shape = RoundedCornerShape(sectionCorner())
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (!material || Ios.observatory) Modifier.border(1.dp, c.barBorder, shape) else Modifier)
                .then(if (Ios.origin || Ios.colorOs) Modifier.border(1.dp, originRim(c.dark), shape) else Modifier)
                .clip(shape)
                .then(if (Ios.contour) Modifier.rawlinePlate(28.dp) else Modifier.background(c.cell)),
            content = content,
        )
        if (footer != null) {
            Text(
                footer,
                style = if (material) MaterialTheme.typography.bodySmall else IosType.footnote,
                color = footerColor ?: c.secondaryLabel,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (material) 8.dp else 7.dp),
            )
        }
    }
}

@Composable
fun IosDivider(start: Dp = 16.dp) {
    val c = Ios.colors
    if (Ios.shell) {
        HorizontalDivider(Modifier.padding(start = start + 4.dp, end = 20.dp), thickness = 0.5.dp, color = c.separator)
    } else if (Ios.material) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(c.background))
    } else {
        HorizontalDivider(Modifier.padding(start = start, end = 16.dp), thickness = with(LocalDensity.current) { 1.toDp() }, color = c.separator)
    }
}

@Composable
fun IosIcon(icon: ImageVector, tint: Color, size: Dp = 29.dp) {
    val c = Ios.colors
    if (Ios.contour) {
        Box(Modifier.size(size + 7.dp).background(c.fill, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = c.tint, modifier = Modifier.size(size * 0.72f))
        }
    } else if (Ios.flyme) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size))
    } else if (Ios.colorOs) {
        Box(Modifier.size(size + 3.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = if (c.dark) c.background else Color.White, modifier = Modifier.size(size * 0.66f))
        }
    } else if (Ios.material) {
        Box(
            Modifier.size(size + 7.dp).clip(CircleShape).background(tint.copy(alpha = if (c.dark) 0.2f else 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.7f))
        }
    } else {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.24f)).background(tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.64f))
        }
    }
}

@Composable
fun IosRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color? = null,
    subtitleLines: Int = 2,
    titleLines: Int = 1,
    icon: ImageVector? = null,
    iconTint: Color = Ios.colors.tint,
    leading: (@Composable () -> Unit)? = null,
    value: String? = null,
    valueColor: Color? = null,
    chevron: Boolean = false,
    titleColor: Color? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    badge: String? = null,
    nodeRow: Boolean = false,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = Ios.colors
    val material = Ios.material
    val haptics = LocalHapticFeedback.current
    val showChevron = chevron && (!material || Ios.shell)
    val rawlineNode = Ios.contour && nodeRow
    val titleStyle = when {
        rawlineNode -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp)
        material -> MaterialTheme.typography.bodyLarge
        else -> IosType.body
    }
    val subtitleStyle = when {
        rawlineNode -> MaterialTheme.typography.bodySmall
        material -> MaterialTheme.typography.bodyMedium
        else -> IosType.footnote
    }
    val valueStyle = if (material) MaterialTheme.typography.bodyMedium else IosType.body
    val vertical = if (rawlineNode) 5.dp else if (Ios.contour) 8.dp else if (Ios.flyme) 15.dp else if (Ios.colorOs) 13.dp else if (material) 10.dp else 9.dp
    if ((Ios.winter || Ios.shell || Ios.observatory || !material) && LocalDensity.current.fontScale > 1.3f) {
        Column(
            modifier.fillMaxWidth().then(
                when {
                    checked != null && onCheckedChange != null -> Modifier.toggleable(value = checked, role = Role.Switch) {
                        haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                        onCheckedChange(it)
                    }
                    onClick != null -> Modifier.iosRowPress(onLongClick, onClick)
                    else -> Modifier
                },
            ).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    IosIcon(icon, iconTint)
                    Spacer(Modifier.width(16.dp))
                }
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, modifier = Modifier.fillMaxWidth(), style = titleStyle, color = titleColor ?: c.label)
                    if (badge != null) RowBadge(badge)
                    if (subtitle != null) {
                        Text(subtitle, modifier = Modifier.fillMaxWidth(), style = subtitleStyle, color = subtitleColor ?: c.secondaryLabel)
                    }
                }
            }
            if (value != null || trailing != null || checked != null) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (value != null) {
                        Text(value, style = valueStyle, color = valueColor ?: c.secondaryLabel, modifier = Modifier.weight(1f))
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    trailing?.invoke(this)
                    if (checked != null) {
                        Spacer(Modifier.width(8.dp))
                        IosSwitch(checked, null)
                    }
                }
            }
        }
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(
                when {
                    checked != null && onCheckedChange != null -> Modifier.toggleable(value = checked, role = Role.Switch) {
                        haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                        onCheckedChange(it)
                    }
                    onClick != null -> Modifier.iosRowPress(onLongClick, onClick)
                    else -> Modifier
                },
            )
            .heightIn(min = if (material) 56.dp else 50.dp)
            .padding(
                start = if (rawlineNode) 8.dp else if (Ios.contour) 14.dp else 16.dp,
                end = if (Ios.contour) 12.dp else if (showChevron) 10.dp else 16.dp,
                top = vertical, bottom = vertical,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            IosIcon(icon, iconTint)
            Spacer(Modifier.width(if (material) 16.dp else 14.dp))
        }
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Layout(
            modifier = Modifier.weight(1f),
            content = {
                Column {
                    Text(title, style = titleStyle, color = titleColor ?: c.label,
                        maxLines = if (value == null) titleLines else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
                    if (badge != null) RowBadge(badge)
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = subtitleStyle,
                            color = subtitleColor ?: c.secondaryLabel,
                            maxLines = subtitleLines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (value != null) {
                    Text(value, style = valueStyle, color = valueColor ?: c.secondaryLabel, textAlign = TextAlign.End)
                }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val gap = if (measurables.size == 2) 8.dp.roundToPx().coerceAtMost(width) else 0
            val titleReserve = if (measurables.size == 2) {
                measurables[0].maxIntrinsicWidth(constraints.maxHeight).coerceAtMost((width - gap) / 2)
            } else 0
            val valuePlaceable = measurables.getOrNull(1)?.measure(
                constraints.copy(minWidth = 0, minHeight = 0, maxWidth = width - gap - titleReserve),
            )
            val titlePlaceable = measurables[0].measure(
                constraints.copy(minWidth = 0, minHeight = 0, maxWidth = width - gap - (valuePlaceable?.width ?: 0)),
            )
            val height = maxOf(titlePlaceable.height, valuePlaceable?.height ?: 0)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                titlePlaceable.placeRelative(0, (height - titlePlaceable.height) / 2)
                valuePlaceable?.placeRelative(width - valuePlaceable.width, (height - valuePlaceable.height) / 2)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        if (checked != null) {
            Spacer(Modifier.width(8.dp))
            IosSwitch(checked, null)
        }
        if (showChevron) {
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = c.tertiaryLabel,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun RowBadge(text: String) {
    val c = Ios.colors
    Text(text, style = IosType.caption2, color = c.label,
        modifier = Modifier.padding(vertical = 4.dp).background(c.fill, RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 3.dp))
}

@Composable
fun IosChoiceRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = Ios.colors.tint,
    badge: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val c = Ios.colors
    val radio = if (Ios.nothing) RadioButtonDefaults.colors(selectedColor = c.red) else RadioButtonDefaults.colors()
    val chosen = selected
    val choice = Modifier.semantics {
        this.selected = chosen
        role = Role.RadioButton
    }
    if (Ios.material && icon == null && leading == null) {
        IosRow(
            title = title,
            badge = badge,
            modifier = choice,
            subtitle = subtitle,
            subtitleLines = Int.MAX_VALUE,
            onClick = onClick,
            leading = { RadioButton(selected = selected, onClick = null, colors = radio) },
        )
    } else {
        IosRow(
            title = title,
            badge = badge,
            modifier = choice,
            subtitle = subtitle,
            subtitleLines = Int.MAX_VALUE,
            onClick = onClick,
            icon = icon,
            iconTint = iconTint,
            leading = leading,
            trailing = {
                when {
                    Ios.material -> RadioButton(selected = selected, onClick = null, colors = radio)
                    selected -> Icon(Icons.Rounded.Check, contentDescription = null, tint = c.tint, modifier = Modifier.size(22.dp))
                }
            },
        )
    }
}

@Composable
fun IosSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val c = Ios.colors
    val haptics = LocalHapticFeedback.current
    if (Ios.shell) {
        ColorOsSwitch(checked, onCheckedChange?.let { change ->
            {
                haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                change(it)
            }
        }, modifier)
        return
    }
    if (Ios.material) {
        val interaction = remember { MutableInteractionSource() }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange?.let { change ->
                {
                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                    change(it)
                }
            },
            interactionSource = interaction,
            modifier = modifier.indication(interaction, LocalIndication.current),
            colors = if (Ios.nothing) {
                SwitchDefaults.colors(
                    checkedTrackColor = c.red,
                    checkedThumbColor = Color.White,
                    checkedBorderColor = c.red,
                    uncheckedTrackColor = Color.Transparent,
                    uncheckedThumbColor = c.secondaryLabel,
                    uncheckedBorderColor = c.secondaryLabel,
                )
            } else {
                SwitchDefaults.colors()
            },
        )
        return
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val progress by animateFloatAsState(
        if (checked) 1f else 0f,
        spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "switch",
    )
    val thumbWidth by animateDpAsState(
        if (pressed) 44.dp else 37.dp,
        spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "thumb",
    )
    val glass by animateFloatAsState(if (pressed) 1f else 0f, spring(stiffness = 500f), label = "glass")
    Box(
        modifier
            .size(62.dp, 28.dp)
            .clip(CircleShape)
            .background(lerp(c.fill, c.green, progress))
            .then(
                if (onCheckedChange == null) {
                    Modifier
                } else {
                    Modifier.toggleable(
                        value = checked,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Switch,
                        onValueChange = {
                            haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
                            onCheckedChange(it)
                        },
                    )
                },
            )
            .padding(2.dp),
    ) {
        Box(
            Modifier
                .offset { IntOffset(((58.dp - thumbWidth).toPx() * progress).roundToInt(), 0) }
                .size(thumbWidth, 24.dp)
                .graphicsLayer {
                    scaleX = 1f + glass * 0.04f
                    scaleY = 1f + glass * 0.1f
                }
                .shadow(3.dp, CircleShape)
                .background(Color.White.copy(alpha = 1f - glass * 0.3f), CircleShape)
                .border(1.dp, Brush.linearGradient(glassRim(c.dark)), CircleShape),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IosSegmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Ios.colors
    val haptics = LocalHapticFeedback.current
    val pick: (Int) -> Unit = { i ->
        if (i != selected) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onSelect(i)
        }
    }
    if (Ios.shell && LocalDensity.current.fontScale <= 1.3f) {
        Row(modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).background(c.fill).padding(4.dp).selectableGroup()) {
            options.forEachIndexed { i, text ->
                val fill by animateColorAsState(if (i == selected) c.cell else Color.Transparent, shellSpring(), label = "filterSelection")
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(if (Ios.flyme) 9.dp else 12.dp))
                    .background(fill)
                    .selectable(selected = i == selected, role = Role.Tab, onClick = { pick(i) }), contentAlignment = Alignment.Center) {
                    Text(text, color = if (i == selected) c.tint else c.secondaryLabel,
                        style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(horizontal = 2.dp))
                }
            }
        }
        return
    }
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.indices.chunked(2).forEach { indices ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    indices.forEach { i ->
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                .background(if (i == selected) c.fill else c.cell)
                                .selectable(selected = i == selected, role = Role.Tab, onClick = { pick(i) })
                                .heightIn(min = 48.dp).padding(8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(options[i], modifier = Modifier.fillMaxWidth(), color = c.label,
                                style = if (Ios.material || Ios.shell) MaterialTheme.typography.bodyLarge else IosType.body,
                                textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        return
    }
    if (Ios.material) {
        val nothing = Ios.nothing
        SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                val interaction = remember { MutableInteractionSource() }
                SegmentedButton(
                    interactionSource = interaction,
                    modifier = Modifier.indication(interaction, LocalIndication.current),
                    selected = i == selected,
                    onClick = { pick(i) },
                    shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                    icon = { if (options.size <= 3 && !nothing) SegmentedButtonDefaults.Icon(i == selected) },
                    label = {
                        if (nothing) {
                            Text(label.uppercase(), style = NothingLabel.copy(fontSize = 10.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    },
                )
            }
        }
        return
    }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(CircleShape)
            .background(c.fill)
            .padding(3.dp),
    ) {
        val segment = maxWidth / options.size
        val x by animateDpAsState(
            segment * selected,
            spring(dampingRatio = IosMotion.SoftDamping, stiffness = 480f),
            label = "segment",
        )
        Box(
            Modifier
                .offset { IntOffset(x.roundToPx(), 0) }
                .width(segment)
                .fillMaxHeight()
                .shadow(2.dp, CircleShape)
                .background(c.segmentThumb, CircleShape)
                .border(0.75.dp, Brush.linearGradient(glassRim(c.dark)), CircleShape),
        )
        Row(Modifier.fillMaxSize().selectableGroup()) {
            options.forEachIndexed { i, label ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = i == selected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                        ) { pick(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = IosType.footnote.copy(fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Medium),
                        color = c.label,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun IosSearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val c = Ios.colors
    val material = Ios.material
    val textStyle = if (material) MaterialTheme.typography.bodyLarge else IosType.body
    val largeText = LocalDensity.current.fontScale > 1.3f
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (material) 56.dp else if (Ios.shell || largeText) 48.dp else 44.dp)
            .clip(if (largeText || Ios.contour) RoundedCornerShape(22.dp) else CircleShape)
            .background(
                if (Ios.shell) c.cell else if (material) MaterialTheme.colorScheme.surfaceContainerHigh else c.fill.copy(alpha = if (c.dark) 0.7f else 1f),
            )
            .padding(horizontal = if (material) 16.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = c.secondaryLabel,
            modifier = Modifier.size(if (material) 24.dp else 20.dp),
        )
        Spacer(Modifier.width(if (material) 12.dp else 8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = textStyle.copy(color = c.label),
            cursorBrush = SolidColor(c.tint),
            modifier = Modifier.weight(1f),
            decorationBox = { input ->
                Box(Modifier.fillMaxWidth().padding(vertical = if (largeText) 6.dp else 0.dp)) {
                    if (value.isEmpty()) Text(placeholder, style = textStyle, color = c.secondaryLabel,
                        maxLines = if (largeText) Int.MAX_VALUE else 1)
                    input()
                }
            },
        )
        if (value.isNotEmpty()) {
            Icon(
                Icons.Rounded.Cancel,
                contentDescription = stringResource(R.string.action_clear),
                tint = c.secondaryLabel,
                modifier = Modifier.size(20.dp).clip(CircleShape).clickable { onValueChange("") },
            )
        }
    }
}

@Composable
fun IosTextField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, label: String? = null) {
    val c = Ios.colors
    val material = Ios.material
    val shape = RoundedCornerShape(if (Ios.flyme) 10.dp else if (Ios.colorOs) 22.dp else if (material) 12.dp else 10.dp)
    val textStyle = if (material) MaterialTheme.typography.bodyLarge else IosType.subheadline
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.cell)
            .border(if (material) 1.dp else 0.5.dp, if (material) c.tertiaryLabel else c.separator, shape)
            .padding(horizontal = if (material) 16.dp else 12.dp, vertical = if (material) 14.dp else 10.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, style = textStyle, color = c.tertiaryLabel, maxLines = 1)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = textStyle.copy(color = c.label, textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
            cursorBrush = SolidColor(c.tint),
            modifier = Modifier.fillMaxWidth().then(if (label == null) Modifier else Modifier.semantics { contentDescription = label }),
        )
    }
}

internal fun readableOn(color: Color): Color = if (color.luminance() > 0.179f) Color.Black else Color.White

enum class IosButtonStyle { Filled, Tinted, Plain }

@Composable
fun IosButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: IosButtonStyle = IosButtonStyle.Filled,
    color: Color = Ios.colors.tint,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    maxLines: Int = 1,
) {
    val c = Ios.colors
    if (Ios.material) {
        val scheme = MaterialTheme.colorScheme
        val brand = color == c.tint
        val outlined = (Ios.nothing || app.farvater.vpn.ui.theme.LocalUiStyle.current == app.farvater.vpn.data.UiStyle.SUMIE) && style == IosButtonStyle.Tinted
        val bg = when {
            outlined -> Color.Transparent
            style == IosButtonStyle.Filled -> if (brand) scheme.primary else color
            style == IosButtonStyle.Tinted -> if (brand) scheme.secondaryContainer else color.copy(alpha = 0.16f)
            else -> Color.Transparent
        }
        val fg = when {
            Ios.contour || outlined -> color
            style == IosButtonStyle.Filled -> if (brand) scheme.onPrimary else readableOn(color)
            style == IosButtonStyle.Tinted -> if (brand) scheme.onSecondaryContainer else color
            else -> color
        }
        val buttonShape = when {
            Ios.contour -> RoundedCornerShape(20.dp)
            Ios.flyme -> RoundedCornerShape(10.dp)
            else -> CircleShape
        }
        val press = remember { MutableInteractionSource() }
        val pressed by press.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) 0.96f else 1f, if (Ios.shell) shellSpring() else spring(dampingRatio = 0.6f, stiffness = 600f), label = "press")
        Row(
            modifier
                .heightIn(min = 48.dp)
                .graphicsLayer {
                    alpha = if (enabled) 1f else 0.38f
                    scaleX = scale
                    scaleY = scale
                }
                .clip(buttonShape)
                .then(if (Ios.contour && style != IosButtonStyle.Plain) {
                    Modifier.rawlinePlate(highlight = if (style == IosButtonStyle.Filled) color else null)
                } else Modifier.background(bg))
                .then(if (outlined) Modifier.border(1.5.dp, color, buttonShape) else Modifier)
                .clickable(interactionSource = press, indication = LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            if (Ios.nothing) {
                Text(text.uppercase(), style = NothingLabel.copy(fontSize = 13.sp, letterSpacing = 1.6.sp), color = fg, maxLines = maxLines,
                    modifier = if (maxLines > 1) Modifier.fillMaxWidth() else Modifier,
                    textAlign = if (maxLines > 1) TextAlign.Center else null)
            } else {
                Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp), color = fg, maxLines = maxLines,
                    modifier = if (maxLines > 1) Modifier.fillMaxWidth() else Modifier,
                    textAlign = if (maxLines > 1) TextAlign.Center else null)
            }
        }
        return
    }
    val bg = when (style) {
        IosButtonStyle.Filled -> color
        IosButtonStyle.Tinted -> color.copy(alpha = 0.16f)
        IosButtonStyle.Plain -> Color.Transparent
    }
    val fg = if (style == IosButtonStyle.Filled) readableOn(color) else color
    Row(
        modifier
            .heightIn(min = 50.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .iosPress(enabled = enabled, onClick = onClick)
            .clip(CircleShape)
            .background(bg)
            .then(
                if (style == IosButtonStyle.Plain) {
                    Modifier
                } else {
                    Modifier.border(1.dp, Brush.linearGradient(glassRim(c.dark)), CircleShape)
                },
            )
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = IosType.headline, color = fg, maxLines = maxLines,
                    modifier = if (maxLines > 1) Modifier.fillMaxWidth() else Modifier,
                    textAlign = if (maxLines > 1) TextAlign.Center else null)
    }
}

@Composable
fun IosCircleButton(icon: ImageVector, description: String, onClick: () -> Unit, tint: Color = Ios.colors.tint) {
    val c = Ios.colors
    if (Ios.contour) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(20.dp)).rawlinePlate()
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
        }
        return
    }
    if (Ios.nothing) {
        Box(
            Modifier
                .size(40.dp)
                .iosPress(scaleTo = 0.9f, onClick = onClick)
                .clip(CircleShape)
                .border(1.dp, c.separator, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(21.dp))
        }
        return
    }
    if (Ios.material) {
        val scheme = MaterialTheme.colorScheme
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(scheme.secondaryContainer)
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = description,
                tint = if (tint == c.tint) scheme.onSecondaryContainer else tint,
                modifier = Modifier.size(22.dp),
            )
        }
        return
    }
    Box(
        Modifier
            .size(40.dp)
            .iosPress(scaleTo = 0.88f, onClick = onClick)
            .liquidGlass(null, CircleShape, GlassStyles.Control, fallback = glassControlFill(c.dark)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(21.dp))
    }
}

@Composable
fun IosGrabber(modifier: Modifier = Modifier) {
    val c = Ios.colors
    if (Ios.material) {
        Box(modifier.size(32.dp, 4.dp).clip(CircleShape).background(c.secondaryLabel.copy(alpha = 0.4f)))
    } else {
        Box(modifier.size(36.dp, 5.dp).clip(CircleShape).background(c.tertiaryLabel))
    }
}

@Composable
fun IosPushedPage(
    title: String,
    backTitle: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Ios.colors
    val largeText = (Ios.winter || Ios.shell) && LocalDensity.current.fontScale > 1.3f
    val scroll = rememberScrollState()
    EdgeHaptics(scroll)
    val scrolled by remember(scroll) { derivedStateOf { scroll.value > 4 } }
    if (Ios.material) {
        Column(modifier.fillMaxSize().background(c.background)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(if (scrolled) c.bar else c.background)
                    .then(if (largeText) Modifier.heightIn(min = 64.dp) else Modifier.height(64.dp))
                    .padding(start = 4.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = backTitle, tint = c.label)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = c.label,
                    modifier = if (largeText) Modifier.weight(1f).padding(vertical = 8.dp) else Modifier,
                    maxLines = if (largeText) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(Modifier.fillMaxSize().verticalScroll(scroll), content = content)
        }
        return
    }
    val backdrop = rememberGlassBackdrop()
    Box(modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize().glassSource(backdrop).verticalScroll(scroll)) {
            Spacer(Modifier.height(56.dp))
            content()
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .then(
                    if (scrolled) {
                        Modifier.liquidGlass(
                            backdrop,
                            RectangleShape,
                            GlassStyles.Chrome,
                            tint = c.background.copy(alpha = if (c.dark) 0.55f else 0.6f),
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 12.dp)
                    .size(40.dp)
                    .iosPress(scaleTo = 0.88f, onClick = onBack)
                    .liquidGlass(null, CircleShape, GlassStyles.Control, fallback = glassControlFill(c.dark)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = backTitle,
                    tint = c.label,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                title,
                style = IosType.headline,
                color = c.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 64.dp),
            )
        }
    }
}

@Composable
fun IosSheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = Ios.colors
    val material = Ios.material
    val corner = SheetCorner
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(1f) }
    val motion = if (Ios.shell) shellSpring<Float>() else spring(dampingRatio = 0.9f, stiffness = 300f)
    val exitMotion = if (Ios.shell) motion else spring<Float>(dampingRatio = 1f, stiffness = 520f)
    LaunchedEffect(Unit) { slide.animateTo(0f, motion) }
    val close: () -> Unit = {
        scope.launch {
            slide.animateTo(1f, exitMotion)
            onClose()
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.4f * (1f - slide.value).coerceIn(0f, 1f)) }) {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = 10.dp)
                    .graphicsLayer { translationY = size.height * slide.value }
                    .clip(RoundedCornerShape(topStart = corner, topEnd = corner))
                    .background(c.background),
            ) {
                if (material) MaterialSheetHeader(title, close) else GlassSheetHeader(title, close)
                content()
            }
        }
    }
}

@Composable
fun IosActionPanel(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    content: @Composable ColumnScope.(close: (then: () -> Unit) -> Unit) -> Unit,
) {
    val c = Ios.colors
    val material = Ios.material
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(1f) }
    var height by remember { mutableIntStateOf(1) }
    val motion = if (Ios.shell) shellSpring<Float>() else spring(dampingRatio = 0.86f, stiffness = 420f)
    val exitMotion = if (Ios.shell) motion else spring<Float>(dampingRatio = 1f, stiffness = 600f)
    LaunchedEffect(Unit) { slide.animateTo(0f, motion) }
    val close: (() -> Unit) -> Unit = { then ->
        then()
        scope.launch {
            slide.animateTo(1f, exitMotion)
            onDismiss()
        }
    }
    val shape = RoundedCornerShape(SheetCorner)
    val drag = rememberDraggableState { delta ->
        scope.launch { slide.snapTo((slide.value + delta / height).coerceAtLeast(0f)) }
    }
    Dialog(onDismissRequest = { close {} }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        if (!material) BlurBehind(16.dp)
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(Color.Black, alpha = 0.35f * (1f - slide.value).coerceIn(0f, 1f)) }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close {} },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(10.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .onSizeChanged { height = it.height.coerceAtLeast(1) }
                    .graphicsLayer { translationY = (size.height + 40.dp.toPx()) * slide.value }
                    .draggable(
                        drag,
                        Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (slide.value > 0.3f || velocity > 1500f) {
                                close {}
                            } else {
                                slide.animateTo(0f, motion)
                            }
                        },
                    )
                    .clip(shape)
                    .background(if (material) MaterialTheme.colorScheme.surfaceContainerHigh else c.cellRaised)
                    .then(if (material && !Ios.contour) Modifier else Modifier.border(1.dp, c.barBorder, shape))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IosGrabber()
                Spacer(Modifier.height(12.dp))
                Text(
                    title,
                    style = if (material) MaterialTheme.typography.titleMedium else IosType.headline,
                    color = c.label,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        subtitle,
                        style = IosType.footnote,
                        color = c.secondaryLabel,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(16.dp))
                content(close)
            }
        }
    }
}

@Composable
private fun GlassSheetHeader(title: String, onDone: () -> Unit) {
    val c = Ios.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(6.dp))
        IosGrabber()
        Box(Modifier.fillMaxWidth().height(56.dp)) {
            Text(
                title,
                style = IosType.headline,
                color = c.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 72.dp),
            )
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp)
                    .size(40.dp)
                    .iosPress(scaleTo = 0.88f, onClick = onDone)
                    .liquidGlass(null, CircleShape, GlassStyles.Control, fallback = c.tint),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.action_done), tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun MaterialSheetHeader(title: String, onClose: () -> Unit) {
    val c = Ios.colors
    Column(Modifier.fillMaxWidth()) {
        IosGrabber(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp))
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = c.label)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = c.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun IosSpinner(modifier: Modifier = Modifier, size: Dp = 20.dp, color: Color = Ios.colors.secondaryLabel) {
    if (Ios.nothing) {
        val fg = Ios.colors.label
        val head by rememberInfiniteTransition(label = "dots").animateFloat(
            initialValue = 0f,
            targetValue = 8f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
            label = "head",
        )
        Canvas(modifier.size(size)) {
            val r = this.size.minDimension / 2
            val dot = r * 0.2f
            for (i in 0 until 8) {
                val behind = ((head - i) % 8f + 8f) % 8f
                val angle = Math.toRadians(i * 45.0 - 90)
                drawCircle(
                    color = fg.copy(alpha = (1f - behind / 8f).coerceIn(0.15f, 1f)),
                    radius = dot,
                    center = Offset(center.x + kotlin.math.cos(angle).toFloat() * (r - dot), center.y + kotlin.math.sin(angle).toFloat() * (r - dot)),
                )
            }
        }
        return
    }
    if (Ios.material) {
        CircularProgressIndicator(
            modifier = modifier.size(size),
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 2.5.dp,
        )
        return
    }
    val step by rememberInfiniteTransition(label = "spinner").animateFloat(
        initialValue = 0f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)),
        label = "step",
    )
    Canvas(modifier.size(size).graphicsLayer { rotationZ = step.toInt() * 45f }) {
        val r = this.size.minDimension / 2
        val stroke = r * 0.22f
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0 - 90)
            val cos = kotlin.math.cos(angle).toFloat()
            val sin = kotlin.math.sin(angle).toFloat()
            drawLine(
                color = color.copy(alpha = 1f - i * 0.11f),
                start = Offset(center.x + cos * r * 0.45f, center.y + sin * r * 0.45f),
                end = Offset(center.x + cos * (r - stroke / 2), center.y + sin * (r - stroke / 2)),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun IosProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = Ios.colors.tint) {
    val c = Ios.colors
    val material = Ios.material
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), spring(stiffness = 200f), label = "progress")
    if (Ios.nothing) {
        val lit = c.label
        val off = c.separator
        val accent = c.red
        Canvas(modifier.fillMaxWidth().height(6.dp)) {
            val step = 9.dp.toPx()
            val count = (size.width / step).toInt().coerceAtLeast(1)
            val gap = (size.width - step * (count - 1)) / 2
            val litCount = animated * count
            for (i in 0 until count) {
                val on = (litCount - i).coerceIn(0f, 1f)
                val head = on > 0f && i + 1 >= litCount && animated < 1f
                drawCircle(
                    color = if (head) accent else lerp(off, lit, on),
                    radius = size.height / 2,
                    center = Offset(gap + i * step, size.height / 2),
                )
            }
        }
        return
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(if (material) 6.dp else 5.dp)
            .clip(CircleShape)
            .background(if (material) color.copy(alpha = 0.22f) else c.fill),
    ) {
        Box(Modifier.fillMaxWidth(animated).fillMaxHeight().clip(CircleShape).background(color))
    }
}

enum class AlertRole { Default, Preferred, Cancel, Destructive }

@Immutable
data class AlertAction(val text: String, val role: AlertRole = AlertRole.Default, val onClick: () -> Unit)

@Composable
fun IosAlert(
    title: String,
    onDismiss: () -> Unit,
    actions: List<AlertAction>,
    message: String? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val material = Ios.material
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val appear = remember { Animatable(0f) }
        val animation = if (Ios.shell) shellSpring<Float>() else spring(dampingRatio = 0.82f, stiffness = 520f)
        LaunchedEffect(Unit) { appear.animateTo(1f, animation) }
        val motion = Modifier.graphicsLayer {
            val s = 1.1f - 0.1f * appear.value
            scaleX = s
            scaleY = s
            alpha = appear.value.coerceIn(0f, 1f)
        }
        if (material) {
            MaterialAlert(title, actions, message, content, motion)
        } else {
            BlurBehind()
            GlassAlert(title, actions, message, content, motion)
        }
    }
}

@Composable
private fun BlurBehind(radius: Dp = 28.dp) {
    val view = LocalView.current
    val px = with(LocalDensity.current) { radius.roundToPx() }
    LaunchedEffect(px) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = px }
        }
    }
}

@Composable
private fun GlassAlert(
    title: String,
    actions: List<AlertAction>,
    message: String?,
    content: (@Composable () -> Unit)?,
    motion: Modifier,
) {
    val c = Ios.colors
    val shape = RoundedCornerShape(34.dp)
    val shade = Color.Black.copy(alpha = 0.35f)
    Column(
        motion
            .padding(horizontal = 24.dp)
            .widthIn(max = 320.dp)
            .shadow(30.dp, shape, ambientColor = shade, spotColor = shade)
            .clip(shape)
            .background(if (c.dark) Color(0xF0262628) else Color(0xF5FAFAFA))
            .border(1.dp, Brush.linearGradient(glassRim(c.dark)), shape)
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = IosType.headline, color = c.label, textAlign = TextAlign.Center,
            modifier = if (LocalDensity.current.fontScale > 1.3f) Modifier.fillMaxWidth() else Modifier)
        if (message != null) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = IosType.subheadline, color = c.label, textAlign = TextAlign.Center)
        }
        if (content != null) {
            Spacer(Modifier.height(14.dp))
            content()
        }
        Spacer(Modifier.height(18.dp))
        if (actions.size == 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.forEach { GlassAlertButton(it, Modifier.weight(1f)) }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEach { GlassAlertButton(it, Modifier.fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun GlassAlertButton(action: AlertAction, modifier: Modifier) {
    val c = Ios.colors
    val preferred = action.role == AlertRole.Preferred
    Box(
        modifier
            .height(48.dp)
            .iosPress(scaleTo = 0.95f, onClick = action.onClick)
            .clip(CircleShape)
            .background(if (preferred) c.tint else c.fill),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            action.text,
            style = IosType.body.copy(
                fontWeight = if (preferred || action.role == AlertRole.Cancel) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = when {
                preferred -> readableOn(c.tint)
                action.role == AlertRole.Destructive -> c.red
                else -> c.label
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

@Composable
private fun MaterialAlert(
    title: String,
    actions: List<AlertAction>,
    message: String?,
    content: (@Composable () -> Unit)?,
    motion: Modifier,
) {
    val c = Ios.colors
    Column(
        motion
            .padding(horizontal = 32.dp)
            .widthIn(min = 280.dp, max = 560.dp)
            .clip(RoundedCornerShape(SheetCorner))
            .then(if (Ios.contour) Modifier.border(1.dp, c.barBorder, RoundedCornerShape(SheetCorner)) else Modifier)
            .background(if (Ios.shell && !Ios.contour) c.cell else MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(24.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = c.label)
        if (message != null) {
            Spacer(Modifier.height(16.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = c.secondaryLabel)
        }
        if (content != null) {
            Spacer(Modifier.height(16.dp))
            content()
        }
        Spacer(Modifier.height(24.dp))
        if (actions.size <= 2) {
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEach { MaterialAlertButton(it) }
            }
        } else {
            Column(Modifier.align(Alignment.End), horizontalAlignment = Alignment.End) {
                actions.forEach { MaterialAlertButton(it) }
            }
        }
    }
}

@Composable
private fun MaterialAlertButton(action: AlertAction) {
    val c = Ios.colors
    Text(
        action.text,
        style = MaterialTheme.typography.labelLarge,
        color = if (action.role == AlertRole.Destructive) c.red else c.tint,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = action.onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
fun IosGlass(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = CircleShape,
    backdrop: GlassBackdrop? = null,
    content: @Composable () -> Unit,
) {
    Box(modifier.liquidGlass(backdrop, shape, GlassStyles.Toast)) { content() }
}

@Composable
fun EdgeHaptics(state: ScrollableState) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state) {
        var back = state.canScrollBackward
        var forward = state.canScrollForward
        snapshotFlow { state.canScrollBackward to state.canScrollForward }.collect { (b, f) ->
            if (state.isScrollInProgress && ((back && !b) || (forward && !f))) {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
            back = b
            forward = f
        }
    }
}
