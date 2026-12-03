package app.farvater.vpn.ui

import app.farvater.vpn.R
import androidx.compose.ui.res.stringResource
import app.farvater.vpn.ui.theme.localizedFont
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.farvater.vpn.data.UiStyle
import app.farvater.vpn.ui.components.dotGrid
import app.farvater.vpn.ui.components.paperGrain
import app.farvater.vpn.ui.ios.GlassBackdrop
import app.farvater.vpn.ui.ios.GlassStyles
import app.farvater.vpn.ui.ios.glassSource
import app.farvater.vpn.ui.ios.liquidGlass
import app.farvater.vpn.ui.ios.originRim
import app.farvater.vpn.ui.ios.rememberGlassBackdrop
import app.farvater.vpn.ui.theme.HarmonyFont
import app.farvater.vpn.ui.theme.HyperFont
import app.farvater.vpn.ui.theme.Ios
import app.farvater.vpn.ui.theme.IosType
import app.farvater.vpn.ui.theme.LocalUiStyle
import app.farvater.vpn.ui.theme.NothingLabel
import app.farvater.vpn.ui.theme.OneUiFont
import app.farvater.vpn.ui.theme.OriginFont
import app.farvater.vpn.ui.theme.OxygenFont

internal enum class Tab(val titleRes: Int, val icon: ImageVector, val iconIdle: ImageVector) {
    Home(R.string.app_name, Icons.Rounded.Home, Icons.Outlined.Home),
    Servers(R.string.tab_nodes, Icons.Rounded.Dns, Icons.Outlined.Dns),
    Sources(R.string.tab_sources, Icons.Rounded.Layers, Icons.Outlined.Layers),
    Settings(R.string.settings_title, Icons.Rounded.Settings, Icons.Outlined.Settings);

    val title: String
        @Composable get() = stringResource(titleRes)
}

val LocalBottomInset = staticCompositionLocalOf { 0.dp }

private val BarHeight = 62.dp
private val BarGap = 10.dp

@Composable
internal fun ZefyFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable (PaddingValues) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val selectTab: (Tab) -> Unit = { selected ->
        if (selected != tab) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onTab(selected)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val style = navigationLabelStyle()
        val measurer = rememberTextMeasurer()
        val inset = when {
            Ios.origin -> 52.dp
            !Ios.material -> 48.dp
            Ios.shell -> 32.dp
            Ios.oneUi || Ios.harmony -> 24.dp
            else -> 16.dp
        }
        val width = with(density) { ((maxWidth - inset) / 4 - 4.dp).roundToPx().coerceAtLeast(1) }
        val titles = Tab.entries.map { if (Ios.nothing) it.title.uppercase() else it.title }
        val crowded = density.fontScale > 1.3f || titles.any {
            measurer.measure(it, style = style, maxLines = 1, softWrap = false).size.width > width
        }
        if (crowded) {
            CompositionLocalProvider(LocalAtlasPage provides tab) { AccessibleFrame(tab, selectTab, snackbar, style, content) }
        } else {
            when {
                Ios.observatory -> ObservatoryFrame(tab, selectTab, snackbar, content)
                Ios.shell -> ShellFrame(tab, selectTab, snackbar, content)
                Ios.winter -> ScenicFrame(tab, selectTab, snackbar, floating = false, content = content)
                Ios.witch -> WitchFrame(tab, selectTab, snackbar, content)
                Ios.nothing -> NothingFrame(tab, selectTab, snackbar, content)
                Ios.origin -> OriginFrame(tab, selectTab, snackbar, content)
                Ios.hyper -> HyperFrame(tab, selectTab, snackbar, content)
                Ios.harmony -> HarmonyFrame(tab, selectTab, snackbar, content)
                Ios.oneUi -> OneUiFrame(tab, selectTab, snackbar, content)
                Ios.oxygen -> OxygenFrame(tab, selectTab, snackbar, content)
                Ios.material -> MaterialFrame(tab, selectTab, snackbar, content)
                else -> GlassFrame(tab, selectTab, snackbar, content)
            }
        }
    }
}

@Composable
private fun navigationLabelStyle(): TextStyle = when {
    Ios.observatory -> TextStyle(fontSize = 12.sp, lineHeight = 15.sp)
    Ios.nothing -> NothingLabel.copy(fontSize = 9.sp, letterSpacing = 1.sp)
    Ios.origin -> TextStyle(fontFamily = localizedFont(OriginFont), fontWeight = FontWeight.ExtraBold, fontSize = 10.5.sp, lineHeight = 13.sp)
    Ios.hyper -> TextStyle(fontFamily = localizedFont(HyperFont), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp)
    Ios.oneUi -> TextStyle(fontFamily = localizedFont(OneUiFont), fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp)
    Ios.oxygen -> TextStyle(fontFamily = localizedFont(OxygenFont), fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp)
    Ios.harmony -> TextStyle(fontFamily = localizedFont(HarmonyFont), fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 13.sp)
    Ios.witch -> TextStyle(fontFamily = localizedFont(OriginFont), fontSize = 11.sp, lineHeight = 14.sp)
    Ios.winter || Ios.shell -> TextStyle(fontSize = 11.sp, lineHeight = 14.sp)
    Ios.material -> MaterialTheme.typography.labelMedium
    else -> IosType.caption2.copy(fontWeight = FontWeight.SemiBold)
}

@Composable
private fun AccessibleFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    labelStyle: TextStyle,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val density = LocalDensity.current
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val floating = !Ios.material || Ios.origin || Ios.shell
    val gap = if (floating) 12.dp else 0.dp
    val textSize = labelStyle.fontSize.value.coerceAtLeast(12f)
    val style = labelStyle.copy(fontSize = textSize.sp, lineHeight = (textSize * 1.4f).sp)
    val titles = Tab.entries.map { if (Ios.nothing) it.title.uppercase() else it.title }
    val measurer = rememberTextMeasurer()
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val textWidth = with(density) { ((maxWidth - gap * 2) / 2 - 24.dp).roundToPx().coerceAtLeast(1) }
            val textHeight = titles.maxOf {
                measurer.measure(it, style = style, constraints = Constraints(maxWidth = textWidth)).size.height
            }
            val rowHeight = with(density) { textHeight.toDp() + 20.dp }.coerceAtLeast(48.dp) + if (Ios.observatory) 24.dp else 0.dp
            val barHeight = rowHeight * 2 + 8.dp
            val bottomInset = navInset + barHeight + gap
            when {
                Ios.observatory -> AtlasSky(tab, Modifier.matchParentSize())
                Ios.winter -> app.farvater.vpn.ui.components.WinterBackdrop(Modifier.matchParentSize())
                Ios.nothing -> Box(Modifier.matchParentSize().dotGrid(c.label))
                LocalUiStyle.current == UiStyle.SUMIE -> Box(Modifier.matchParentSize().paperGrain(c.label))
                Ios.origin -> Box(Modifier.matchParentSize().drawBehind {
                    drawRect(Brush.radialGradient(listOf(c.tint.copy(alpha = if (c.dark) 0.22f else 0.14f), Color.Transparent),
                        center = Offset(size.width, 0f), radius = size.width * 1.15f))
                })
            }
            CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                content(WindowInsets.statusBars.asPaddingValues())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 12.dp))
            val shape = RoundedCornerShape(if (floating) 28.dp else 0.dp)
            Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = gap).padding(bottom = navInset + gap)
                .fillMaxWidth().height(barHeight).clip(shape).background(c.bar)
                .then(if (floating) Modifier.border(0.75.dp, c.barBorder, shape) else Modifier)
                .padding(4.dp)) {
                Tab.entries.chunked(2).forEach { tabs ->
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        tabs.forEach { item ->
                            val selected = item == tab
                            val selectedColor = if (Ios.oneUi || Ios.nothing || Ios.oxygen) c.label else c.tint
                            val tint = if (selected) selectedColor else c.secondaryLabel
                            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp))
                                .background(if (selected && !Ios.oneUi && !Ios.nothing && !Ios.oxygen) c.highlight else Color.Transparent)
                                .clickable(role = Role.Tab) { onTab(item) }.semantics { this.selected = selected },
                                contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (Ios.observatory) AtlasTabIcon(item, selected, Modifier.size(22.dp))
                                    Text(if (Ios.nothing) item.title.uppercase() else item.title,
                                        style = style, color = tint, textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))
                                }
                                if (selected && (Ios.oneUi || Ios.nothing || Ios.oxygen)) {
                                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp)
                                        .size(if (Ios.oneUi) 22.dp else 5.dp, if (Ios.oneUi) 3.dp else 5.dp)
                                        .background(if (Ios.nothing) c.red else c.tint, CircleShape))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScenicFrame(tab: Tab, onTab: (Tab) -> Unit, snackbar: SnackbarHostState, floating: Boolean,
    content: @Composable (PaddingValues) -> Unit) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val large = LocalDensity.current.fontScale > 1.3f
    val barHeight = if (large) (32 + 64 * LocalDensity.current.fontScale).dp else 66.dp
    val gap = if (floating) 12.dp else 0.dp
    val bottomInset = navInset + barHeight + gap
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if (!floating) app.farvater.vpn.ui.components.WinterBackdrop(Modifier.matchParentSize())
            CompositionLocalProvider(LocalBottomInset provides bottomInset) { content(WindowInsets.statusBars.asPaddingValues()) }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 12.dp))
            Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = if (floating) 16.dp else 0.dp)
                .padding(bottom = navInset + gap).fillMaxWidth().height(barHeight)
                .then(if (floating) Modifier.shadow(10.dp, RoundedCornerShape(28.dp), ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.12f))
                    .border(0.75.dp, c.barBorder, RoundedCornerShape(28.dp)) else Modifier)
                .clip(RoundedCornerShape(if (floating) 28.dp else 20.dp)).background(c.bar)) {
                Tab.entries.chunked(if (large) 2 else 4).forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        row.forEach { item ->
                            val active = item == tab
                            val tint = if (active) c.tint else c.secondaryLabel
                            Box(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Tab) { onTab(item) }
                                .semantics { selected = active }, contentAlignment = Alignment.Center) {
                                if (large) {
                                    Text(item.title, color = tint, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 2,
                                        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp))
                                } else {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        if (floating) {
                                            Box(Modifier.size(48.dp, 30.dp).background(if (active) c.highlight else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                                                Icon(if (active) item.icon else item.iconIdle, null, tint = tint, modifier = Modifier.size(23.dp))
                                            }
                                        } else {
                                            Icon(if (active) item.icon else item.iconIdle, null, tint = tint, modifier = Modifier.size(24.dp))
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(item.title, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                                            color = tint, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WitchFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val largeText = LocalDensity.current.fontScale > 1.3f
    val barHeight = if (largeText) (34 + 36 * LocalDensity.current.fontScale).dp else 64.dp
    val bottomInset = navInset + barHeight
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                content(WindowInsets.statusBars.asPaddingValues())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 12.dp))
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.bar)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.barBorder))
                Row(Modifier.fillMaxWidth().height(barHeight - 1.dp).padding(horizontal = 8.dp)) {
                    Tab.entries.forEach { t ->
                        val selected = t == tab
                        val tint = if (selected) c.tint else c.secondaryLabel
                        Column(
                            Modifier.weight(1f).fillMaxHeight()
                                .clickable(role = Role.Tab) { onTab(t) }
                                .semantics { this.selected = selected },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                        ) {
                            Icon(if (selected) t.icon else t.iconIdle, null, tint = tint, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.height(4.dp))
                            Text(
                                t.title,
                                modifier = Modifier.fillMaxWidth().then(
                                    if (largeText) Modifier.height((36 * LocalDensity.current.fontScale).dp) else Modifier,
                                ),
                                color = tint, fontFamily = localizedFont(OriginFont), fontSize = 11.sp,
                                lineHeight = if (largeText) 16.sp else 14.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = if (largeText) 2 else 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(navInset))
            }
        }
    }
}

@Composable
private fun NothingFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset: Dp = navInset + 66.dp
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().dotGrid(c.label)) {
            CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                content(WindowInsets.statusBars.asPaddingValues())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 10.dp)) { data ->
                Box(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .background(c.label, RoundedCornerShape(18.dp)),
                ) {
                    Text(
                        data.visuals.message,
                        style = IosType.subheadline,
                        color = c.background,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                    )
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.background)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.separator))
                Row(Modifier.fillMaxWidth().height(65.dp).padding(horizontal = 6.dp)) {
                    Tab.entries.forEach { t ->
                        NothingTab(t, selected = t == tab, modifier = Modifier.weight(1f)) {
                            onTab(t)
                        }
                    }
                }
                Spacer(Modifier.height(navInset))
            }
        }
    }
}

@Composable
private fun NothingTab(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Ios.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val dot by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 520f), label = "dot")
    val tint by animateColorAsState(if (selected) c.label else c.secondaryLabel, spring(stiffness = 500f), label = "tint")
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "scale")
    Column(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .graphicsLayer { scaleX = scale; scaleY = scale },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(5.dp)
                .graphicsLayer { scaleX = dot; scaleY = dot; alpha = dot }
                .background(c.red, CircleShape),
        )
        Spacer(Modifier.height(5.dp))
        Icon(tab.iconIdle, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(tab.title.uppercase(), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            style = NothingLabel.copy(fontSize = 9.sp, letterSpacing = 1.sp), color = tint, maxLines = 1)
    }
}

@Composable
private fun OriginFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset: Dp = navInset + 64.dp + 24.dp
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            listOf(c.tint.copy(alpha = if (c.dark) 0.22f else 0.14f), Color.Transparent),
                            center = Offset(size.width, 0f),
                            radius = size.width * 1.15f,
                        ),
                    )
                },
        ) {
            CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                content(WindowInsets.statusBars.asPaddingValues())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset)) { data ->
                val shape = RoundedCornerShape(22.dp)
                Box(
                    Modifier
                        .padding(horizontal = 20.dp)
                        .shadow(14.dp, shape)
                        .background(c.cellRaised, shape)
                        .border(1.dp, originRim(c.dark), shape),
                ) {
                    Text(
                        data.visuals.message,
                        style = IosType.subheadline,
                        color = c.label,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                    )
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 20.dp, end = 20.dp, bottom = navInset + 12.dp)
                    .fillMaxWidth()
                    .height(64.dp)
                    .shadow(16.dp, CircleShape)
                    .background(c.bar, CircleShape)
                    .border(1.dp, originRim(c.dark), CircleShape),
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
                    val item = maxWidth / Tab.entries.size
                    val pill by animateDpAsState(
                        item * tab.ordinal,
                        spring(dampingRatio = 0.6f, stiffness = 420f),
                        label = "pill",
                    )
                    Box(
                        Modifier
                            .offset { IntOffset(pill.roundToPx(), 0) }
                            .width(item)
                            .fillMaxHeight()
                            .background(c.tint.copy(alpha = if (c.dark) 0.22f else 0.12f), CircleShape),
                    )
                    Row(Modifier.fillMaxSize()) {
                        Tab.entries.forEach { t ->
                            OriginTab(t, selected = t == tab, modifier = Modifier.weight(1f)) {
                                onTab(t)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OriginTab(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Ios.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val tint by animateColorAsState(if (selected) c.tint else c.secondaryLabel, spring(stiffness = 500f), label = "tint")
    val squashX by animateFloatAsState(if (pressed) 0.86f else 1f, spring(dampingRatio = 0.4f, stiffness = 520f), label = "squashX")
    val squashY by animateFloatAsState(if (pressed) 0.8f else 1f, spring(dampingRatio = 0.4f, stiffness = 520f), label = "squashY")
    Column(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .graphicsLayer { scaleX = squashX; scaleY = squashY },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(if (selected) tab.icon else tab.iconIdle, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            tab.title,
            style = TextStyle(fontFamily = localizedFont(OriginFont), fontWeight = FontWeight.ExtraBold, fontSize = 10.5.sp, lineHeight = 13.sp),
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HyperFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset: Dp = navInset + 64.dp
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                content(WindowInsets.statusBars.asPaddingValues())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 12.dp)) { data ->
                Box(
                    Modifier
                        .padding(horizontal = 24.dp)
                        .background(Color(0xF2232326), RoundedCornerShape(22.dp)),
                ) {
                    Text(
                        data.visuals.message,
                        style = TextStyle(fontFamily = localizedFont(HyperFont), fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.bar)) {
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.separator))
                Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp)) {
                    Tab.entries.forEach { t ->
                        HyperTab(t, selected = t == tab, modifier = Modifier.weight(1f)) {
                            onTab(t)
                        }
                    }
                }
                Spacer(Modifier.height(navInset))
            }
        }
    }
}

@Composable
private fun HyperTab(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Ios.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val tint by animateColorAsState(if (selected) c.tint else c.secondaryLabel, spring(stiffness = 500f), label = "tint")
    val press by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
    val pop = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (selected && !seen) {
            pop.snapTo(0.78f)
            pop.animateTo(1f, spring(dampingRatio = 0.32f, stiffness = 420f))
        }
        seen = selected
    }
    Column(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .graphicsLayer { scaleX = press; scaleY = press },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(
            if (selected) tab.icon else tab.iconIdle,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(25.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value },
        )
        Spacer(Modifier.height(3.dp))
        Text(
            tab.title,
            style = TextStyle(fontFamily = localizedFont(HyperFont), fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp),
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OneUiFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset: Dp = navInset + 56.dp
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                content(WindowInsets.statusBars.asPaddingValues())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 12.dp)) { data ->
                Box(
                    Modifier
                        .padding(horizontal = 24.dp)
                        .background(Color(0xF2333336), RoundedCornerShape(26.dp)),
                ) {
                    Text(
                        data.visuals.message,
                        style = TextStyle(fontFamily = localizedFont(OneUiFont), fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.background)) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp)) {
                    Tab.entries.forEach { t ->
                        OneUiTab(t, selected = t == tab, modifier = Modifier.weight(1f)) {
                            onTab(t)
                        }
                    }
                }
                Spacer(Modifier.height(navInset))
            }
        }
    }
}

@Composable
private fun OneUiTab(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Ios.colors
    val interaction = remember { MutableInteractionSource() }
    val tint by animateColorAsState(if (selected) c.label else c.secondaryLabel, tween(200), label = "tint")
    val bar by animateFloatAsState(if (selected) 1f else 0f, tween(220), label = "bar")
    Column(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text(
            tab.title,
            style = TextStyle(fontFamily = localizedFont(OneUiFont), fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp),
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier
                .height(3.dp)
                .width(22.dp)
                .graphicsLayer { scaleX = bar; alpha = bar }
                .background(c.tint, RoundedCornerShape(50)),
        )
    }
}

@Composable
private fun OxygenFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset: Dp = navInset + 62.dp
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                content(WindowInsets.statusBars.asPaddingValues())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 12.dp)) { data ->
                Box(
                    Modifier
                        .padding(horizontal = 24.dp)
                        .background(Color(0xF2202022), RoundedCornerShape(18.dp)),
                ) {
                    Text(
                        data.visuals.message,
                        style = TextStyle(fontFamily = localizedFont(OxygenFont), fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.background)) {
                Row(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 8.dp)) {
                    Tab.entries.forEach { t ->
                        OxygenTab(t, selected = t == tab, modifier = Modifier.weight(1f)) {
                            onTab(t)
                        }
                    }
                }
                Spacer(Modifier.height(navInset))
            }
        }
    }
}

@Composable
private fun OxygenTab(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Ios.colors
    val interaction = remember { MutableInteractionSource() }
    val tint by animateColorAsState(if (selected) c.label else c.secondaryLabel, tween(200), label = "tint")
    val dot by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "dot")
    Column(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(if (selected) tab.icon else tab.iconIdle, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            tab.title,
            style = TextStyle(fontFamily = localizedFont(OxygenFont), fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Box(Modifier.size(5.dp).graphicsLayer { scaleX = dot; scaleY = dot }.background(c.tint, CircleShape))
    }
}

@Composable
private fun HarmonyFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset: Dp = navInset + 60.dp
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                content(WindowInsets.statusBars.asPaddingValues())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 12.dp)) { data ->
                Box(
                    Modifier
                        .padding(horizontal = 24.dp)
                        .background(Color(0xF2303133), RoundedCornerShape(20.dp)),
                ) {
                    Text(
                        data.visuals.message,
                        style = TextStyle(fontFamily = localizedFont(HarmonyFont), fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(c.bar)) {
                Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 12.dp)) {
                    Tab.entries.forEach { t ->
                        HarmonyTab(t, selected = t == tab, modifier = Modifier.weight(1f)) {
                            onTab(t)
                        }
                    }
                }
                Spacer(Modifier.height(navInset))
            }
        }
    }
}

@Composable
private fun HarmonyTab(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Ios.colors
    val interaction = remember { MutableInteractionSource() }
    val tint by animateColorAsState(if (selected) c.tint else c.secondaryLabel, tween(220), label = "tint")
    val lift by animateFloatAsState(if (selected) -2f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "lift")
    Column(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(
            if (selected) tab.icon else tab.iconIdle,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp).graphicsLayer { translationY = lift.dp.toPx() },
        )
        Spacer(Modifier.height(3.dp))
        Text(
            tab.title,
            style = TextStyle(fontFamily = localizedFont(HarmonyFont), fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, fontSize = 10.sp, lineHeight = 13.sp),
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GlassFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barHeight = if (LocalDensity.current.fontScale > 1.3f) (32 + 64 * LocalDensity.current.fontScale).dp else BarHeight
    val bottomInset: Dp = navInset + barHeight + BarGap * 2
    val backdrop = rememberGlassBackdrop()
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(c.background).glassSource(backdrop)) {
                CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                    content(WindowInsets.statusBars.asPaddingValues())
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(navInset + barHeight + BarGap)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, c.background.copy(alpha = 0.72f)))),
            )
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset)) { data ->
                Box(
                    Modifier
                        .padding(horizontal = 24.dp)
                        .liquidGlass(backdrop, RoundedCornerShape(18.dp), GlassStyles.Toast),
                ) {
                    Text(
                        data.visuals.message,
                        style = IosType.subheadline,
                        color = c.label,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                    )
                }
            }
            TabBar(
                current = tab,
                onTab = onTab,
                backdrop = backdrop,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 20.dp, end = 20.dp, bottom = navInset + BarGap),
            )
        }
    }
}

@Composable
private fun MaterialFrame(
    tab: Tab,
    onTab: (Tab) -> Unit,
    snackbar: SnackbarHostState,
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = Ios.colors
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset: Dp = navInset + 64.dp
    val paper = if (LocalUiStyle.current == UiStyle.SUMIE) Modifier.paperGrain(c.label) else Modifier
    Surface(color = c.background, contentColor = c.label, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(paper)) {
            CompositionLocalProvider(LocalBottomInset provides bottomInset) {
                content(WindowInsets.statusBars.asPaddingValues())
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 8.dp)) { data ->
                Snackbar(data, modifier = Modifier.padding(horizontal = 16.dp), shape = RoundedCornerShape(12.dp))
            }
            ShortNavigationBar(modifier = Modifier.align(Alignment.BottomCenter), containerColor = c.bar) {
                Tab.entries.forEach { t ->
                    val interaction = remember { MutableInteractionSource() }
                    ShortNavigationBarItem(
                        interactionSource = interaction,
                        modifier = Modifier.indication(interaction, LocalIndication.current),
                        selected = t == tab,
                        onClick = {
                            onTab(t)
                        },
                        icon = { Icon(if (t == tab) t.icon else t.iconIdle, contentDescription = null) },
                        label = { Text(t.title, modifier = Modifier.fillMaxWidth().semantics { selected = t == tab },
                             textAlign = TextAlign.Center, maxLines = 1) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TabBar(current: Tab, onTab: (Tab) -> Unit, backdrop: GlassBackdrop, modifier: Modifier) {
    val c = Ios.colors
    if (LocalDensity.current.fontScale > 1.3f) {
        val height = (32 + 64 * LocalDensity.current.fontScale).dp
        Column(modifier.fillMaxWidth().height(height)
            .liquidGlass(backdrop, RoundedCornerShape(28.dp), GlassStyles.Bar).padding(4.dp)) {
            Tab.entries.chunked(2).forEach { tabs ->
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    tabs.forEach { item ->
                        val selected = item == current
                        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp))
                            .background(if (selected) c.tint.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable(role = Role.Tab) {
                                onTab(item)
                            }.semantics { this.selected = selected }, contentAlignment = Alignment.Center) {
                            Text(item.title, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                color = if (selected) c.tint else c.label, style = IosType.caption2,
                                lineHeight = 16.sp, maxLines = 2, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        return
    }
    Box(modifier.fillMaxWidth().height(BarHeight).liquidGlass(backdrop, CircleShape, GlassStyles.Bar)) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp)) {
            val item = maxWidth / Tab.entries.size
            val lensX by animateDpAsState(
                item * current.ordinal,
                spring(dampingRatio = 0.72f, stiffness = 380f),
                label = "lens",
            )
            Box(
                Modifier
                    .offset { IntOffset(lensX.roundToPx(), 0) }
                    .width(item)
                    .fillMaxHeight()
                    .background(if (c.dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f), CircleShape),
            )
            Row(Modifier.fillMaxSize()) {
                Tab.entries.forEach { t ->
                    TabItem(t, selected = t == current, modifier = Modifier.weight(1f)) {
                        onTab(t)
                    }
                }
            }
        }
    }
}

@Composable
private fun TabItem(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Ios.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val tint by animateColorAsState(if (selected) c.tint else c.label, spring(stiffness = 500f), label = "tint")
    val scale by animateFloatAsState(
        when {
            pressed -> 0.86f
            selected -> 1f
            else -> 0.96f
        },
        spring(dampingRatio = 0.5f, stiffness = 520f),
        label = "scale",
    )
    Column(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .graphicsLayer { scaleX = scale; scaleY = scale },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(
            if (selected) tab.icon else tab.iconIdle,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            tab.title,
            style = IosType.caption2.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            color = tint,
            maxLines = 1,
        )
    }
}
