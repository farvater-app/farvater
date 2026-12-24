package app.farvater.vpn.ui.screens

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode

import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import app.farvater.vpn.ui.components.rawlinePlate
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.farvater.vpn.core.model.NetMode
import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.core.model.Protocol
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.data.UiStyle
import app.farvater.vpn.ui.LocalBottomInset
import app.farvater.vpn.ui.UiState
import app.farvater.vpn.ui.components.Badge
import app.farvater.vpn.ui.components.ConnectButton
import app.farvater.vpn.ui.components.ConnectMode
import app.farvater.vpn.ui.components.DelayLabel
import app.farvater.vpn.ui.components.DotBars
import app.farvater.vpn.ui.components.DotConnectButton
import app.farvater.vpn.ui.components.HarmonyConnect
import app.farvater.vpn.ui.components.HyperConnect
import app.farvater.vpn.ui.components.NodeAvatar
import app.farvater.vpn.ui.components.OneUiConnect
import app.farvater.vpn.ui.components.OriginBars
import app.farvater.vpn.ui.components.OriginConnect
import app.farvater.vpn.ui.components.OriginTile
import app.farvater.vpn.ui.components.OxygenConnect
import app.farvater.vpn.ui.components.Sparkline
import app.farvater.vpn.ui.components.StatusIsland
import app.farvater.vpn.ui.components.WitchHero
import androidx.compose.ui.res.stringResource
import app.farvater.vpn.R
import app.farvater.vpn.ui.components.SumieHero
import app.farvater.vpn.ui.components.nodeSummary
import app.farvater.vpn.ui.formatBytes
import app.farvater.vpn.ui.formatDuration
import app.farvater.vpn.ui.formatSpeed
import app.farvater.vpn.ui.ios.EdgeHaptics
import app.farvater.vpn.ui.ios.IosActionPanel
import app.farvater.vpn.ui.ios.IosButton
import app.farvater.vpn.data.ProbeMethod
import app.farvater.vpn.engine.TunnelMeasurement
import app.farvater.vpn.ui.ios.IosButtonStyle
import app.farvater.vpn.ui.ios.IosCircleButton
import app.farvater.vpn.ui.ios.IosCompactBar
import app.farvater.vpn.ui.ios.IosSpinner
import app.farvater.vpn.ui.ios.glassSource
import app.farvater.vpn.ui.ios.rememberGlassBackdrop
import app.farvater.vpn.ui.ios.IosDivider
import app.farvater.vpn.ui.ios.IosLargeTitle
import app.farvater.vpn.ui.ios.IosProgressBar
import app.farvater.vpn.ui.ios.IosRow
import app.farvater.vpn.ui.ios.IosSection
import app.farvater.vpn.ui.splitFlag
import app.farvater.vpn.ui.theme.Ios
import app.farvater.vpn.ui.theme.IosType
import app.farvater.vpn.ui.theme.LocalUiStyle
import app.farvater.vpn.ui.theme.NothingLabel
import app.farvater.vpn.ui.theme.Numeric
import app.farvater.vpn.vpn.Traffic
import app.farvater.vpn.vpn.VpnState
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    state: UiState,
    vpn: VpnState,
    traffic: () -> Traffic,
    history: () -> List<Long>,
    onToggle: () -> Unit,
    onFindWorking: (ProbeMethod) -> Unit,
    onCancelTest: () -> Unit,
    onOpenServers: () -> Unit,
    onOpenUpdate: () -> Unit = {},
    onRefresh: () -> Unit = {},
    stalled: Boolean = false,
    onSettings: () -> Unit = {},
    onSources: () -> Unit = {},
    onSelect: (ProxyNode) -> Unit = {},
) {
    val c = Ios.colors
    val mode = when {
        state.refining && vpn is VpnState.Connected -> ConnectMode.Connected
        state.refining && vpn is VpnState.Connecting -> ConnectMode.Connecting
        state.gals || state.progress != null || state.pathfinding != null -> ConnectMode.Searching
        state.preflight != null || vpn is VpnState.Connecting -> ConnectMode.Connecting
        vpn is VpnState.Connected -> ConnectMode.Connected
        vpn is VpnState.Failed -> ConnectMode.Error
        else -> ConnectMode.Idle
    }
    var choosing by remember { mutableStateOf(false) }
    val running = state.gals || state.refining || state.pathfinding != null || state.progress != null
    val openSearch = { if (!running) choosing = true }
    if (choosing) {
        SearchPanel(TunnelMeasurement.standard(state.settings.testUrl), onCancel = { choosing = false }) { method ->
            if (choosing && !running) onFindWorking(method)
            choosing = false
        }
    }
    val contour = Ios.contour
    val colorOs = Ios.colorOs
    val winter = Ios.winter
    val witch = Ios.witch
    val sumie = LocalUiStyle.current == UiStyle.SUMIE
    val nothing = Ios.nothing
    val origin = Ios.origin
    val hyper = Ios.hyper
    val harmony = Ios.harmony
    val oneUi = Ios.oneUi
    val oxygen = Ios.oxygen
    val island = origin || hyper || harmony || oxygen
    val scroll = rememberScrollState()
    EdgeHaptics(scroll)
    val collapsed by remember { derivedStateOf { scroll.value > 70 } }

    val glow by animateColorAsState(
        when {
            mode == ConnectMode.Idle -> c.tint.copy(alpha = if (origin) 0.1f else 0.06f)
            else -> statusColor(mode).copy(alpha = if (origin) 0.26f else 0.2f)
        },
        animationSpec = tween(700),
        label = "glow",
    )
    val connectedNode = remember(vpn, state.settings.nodeNames) { (vpn as? VpnState.Connected)?.node?.let { splitFlag(state.settings.nodeLabel(it)).second } }

    val status: @Composable () -> Unit = {
        val m = mode
        Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                headline(m, state).let { if (nothing) it.uppercase() else it },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = if (Ios.material) MaterialTheme.typography.headlineSmall else IosType.title2,
                color = statusColor(m),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (winter && m == ConnectMode.Idle) stringResource(R.string.winter_connect_hint) else if (witch && m == ConnectMode.Idle) stringResource(R.string.witch_connect_hint) else if (m == ConnectMode.Connected && stalled) stringResource(R.string.node_stalled) else supporting(m, vpn, state, sumie),
                style = if (contour) MaterialTheme.typography.bodyMedium else IosType.subheadline,
                color = c.secondaryLabel,
                textAlign = TextAlign.Center,
                maxLines = if (contour) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (m == ConnectMode.Connected && stalled && !running) {
                IosButton(
                    stringResource(R.string.find_working_short),
                    onClick = openSearch,
                    style = IosButtonStyle.Plain,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }

    val backdrop = rememberGlassBackdrop()
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .glassSource(backdrop)
                .verticalScroll(scroll)
                .drawBehind {
                    if (!contour && !colorOs && !winter && !witch && !sumie && !nothing && !hyper && !harmony && !oneUi && !oxygen) drawRect(
                        Brush.radialGradient(
                            listOf(glow, Color.Transparent),
                            center = Offset(size.width / 2, if (origin) 260.dp.toPx() else 190.dp.toPx()),
                            radius = size.width * 0.8f,
                        ),
                    )
                },
        ) {
            if (island) {
                StatusIsland(
                    mode = mode,
                    node = connectedNode,
                    since = (vpn as? VpnState.Connected)?.since,
                    downBps = { traffic().downBps },
                    progress = state.progress?.let { it.done to it.total },
                )
            }
            if (contour) {
                RawlineHeader(state.refreshing, onSettings, onSources, onOpenServers, onRefresh)
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(20.dp))
                            .rawlinePlate().clickable(role = Role.Button, onClick = onOpenServers)
                            .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.tab_nodes), style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f), color = c.label)
                        Icon(Icons.Rounded.ExpandMore, null, tint = c.secondaryLabel)
                    }
                    Spacer(Modifier.width(8.dp))
                    IosCircleButton(Icons.Rounded.LibraryAdd, stringResource(R.string.tab_sources), onSources)
                }
            } else IosLargeTitle(
                title = if (oneUi) headline(mode, state) else stringResource(R.string.app_name),
                modifier = if (oneUi) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                subtitle = if (!oneUi) null else if (mode == ConnectMode.Connected && stalled) stringResource(R.string.node_stalled) else supporting(mode, vpn, state, sumie),
            ) {
                if (!island && !oneUi) {
                    Badge(shortStatus(mode), statusColor(mode), active = mode != ConnectMode.Idle)
                    Spacer(Modifier.width(10.dp))
                }
                if (state.refreshing) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { IosSpinner() }
                } else {
                    IosCircleButton(Icons.Rounded.Refresh, stringResource(R.string.refresh_all), onRefresh)
                }
            }

            NetworkStatus(state.settings.netMode, state.assessment, state.detecting || state.sensing)
            state.update?.let { info ->
                IosSection {
                    IosRow(
                        title = if (info.critical) stringResource(R.string.update_critical, info.versionName) else stringResource(R.string.update_available, info.versionName),
                        subtitle = info.notes.firstOrNull() ?: stringResource(R.string.update_view_changes),
                        subtitleLines = 1,
                        icon = Icons.Rounded.SystemUpdate,
                        iconTint = if (info.critical) c.red else c.blue,
                        chevron = true,
                        onClick = onOpenUpdate,
                    )
                }
            }

            if (contour) {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ConnectButton(mode = mode, onClick = onToggle, size = 160.dp)
                    if (mode == ConnectMode.Connected && vpn is VpnState.Connected && !stalled && !state.refining) {
                        RawlineConnection(vpn, state.settings.nodeLabel(vpn.node), traffic)
                    } else status()
                }
            } else if (origin) {
                OriginTile(Modifier.padding(top = 4.dp)) {
                    OriginConnect(mode = mode, onClick = onToggle)
                    status()
                }
            } else {
                Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                    when {
                        Ios.observatory -> app.farvater.vpn.ui.TelescopeConnect(mode, onToggle)
                        Ios.flyme -> app.farvater.vpn.ui.components.FlymeConnect(mode, onToggle)
                        colorOs -> app.farvater.vpn.ui.components.ColorOsConnect(mode, onToggle)
                        winter -> app.farvater.vpn.ui.components.WinterHero(mode = mode, onClick = onToggle)
                        witch -> WitchFeedback { WitchHero(mode = mode, onClick = onToggle) }
                        sumie -> SumieHero(mode = mode, onClick = onToggle)
                        nothing -> DotConnectButton(mode = mode, onClick = onToggle, size = 204.dp)
                        hyper -> HyperConnect(
                            mode = mode,
                            status = tileStatus(mode, state, connectedNode),
                            traffic = traffic,
                            history = history,
                            onClick = onToggle,
                        )
                        harmony -> HarmonyConnect(
                            mode = mode,
                            status = tileStatus(mode, state, connectedNode),
                            onClick = onToggle,
                        )
                        oneUi -> OneUiConnect(mode = mode, onClick = onToggle)
                        oxygen -> OxygenConnect(mode = mode, onClick = onToggle)
                        else -> ConnectButton(mode = mode, onClick = onToggle, size = if (Ios.material) 184.dp else 164.dp)
                    }
                }
                Spacer(Modifier.height(if (hyper || harmony) 16.dp else 8.dp))
                if (!oneUi) status()
            }

            val progress = state.progress
            AnimatedVisibility(
                visible = progress != null,
                enter = fadeIn() + expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f)),
                exit = fadeOut() + shrinkVertically(),
            ) {
                if (progress != null) {
                    IosSection {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.checked_progress, progress.done, progress.total),
                                    style = IosType.subheadline.merge(Numeric),
                                    color = c.label,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    stringResource(R.string.action_stop_search),
                                    style = IosType.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                    color = c.red,
                                    modifier = Modifier.clickable(role = Role.Button, onClick = onCancelTest)
                                        .heightIn(min = 48.dp).padding(vertical = 12.dp),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            IosProgressBar(if (progress.total == 0) 0f else progress.done.toFloat() / progress.total)
                        }
                    }
                }
            }

            val session: @Composable () -> Unit = {
                AnimatedVisibility(
                    visible = mode == ConnectMode.Connected,
                    enter = fadeIn() + expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f)),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    if (mode == ConnectMode.Connected && vpn is VpnState.Connected) SessionSection(vpn, traffic, history, state.settings.encryptedDns)
                }
            }
            if (Ios.material && !contour) session()

            val visibleSelection = !contour || state.selectedId == null || remember(state.nodes, state.selectedId) {
                state.nodes.any { it.id == state.selectedId }
            }
            if (contour && state.nodes.isNotEmpty() && visibleSelection) {
                RawlineNodes(state, onSelect, onOpenServers, onRefresh)
            } else IosSection(
                header = when {
                    !state.settings.modeNodes -> stringResource(R.string.node_title)
                    state.netMode == NetMode.WHITE -> stringResource(R.string.node_whitelist)
                    state.netMode == NetMode.BLACK -> stringResource(R.string.node_blocklist)
                    else -> stringResource(R.string.node_title)
                },
            ) {
                val node = state.selectedNode
                if (node != null) {
                    val (flag, title) = splitFlag(state.settings.nodeLabel(node))
                    val listed = remember(node.id, state.nodes) { state.nodes.any { it.id == node.id } }
                    IosRow(
                        title = title,
                        subtitle = if (listed) nodeSummary(node) else stringResource(R.string.node_unlisted_selected),
                        leading = { NodeAvatar(flag, node, size = 40.dp) },
                        chevron = true,
                        onClick = onOpenServers,
                        trailing = { DelayLabel(state.results[node.id]) },
                    )
                } else {
                    IosRow(
                        title = stringResource(R.string.node_auto),
                        subtitle = stringResource(R.string.nodes_choose_count, state.nodes.size),
                        icon = Icons.Rounded.Radar,
                        iconTint = c.gray,
                        chevron = true,
                        onClick = onOpenServers,
                    )
                }
            }

            if (running && progress == null) {
                IosButton(
                    stringResource(R.string.action_stop_search), onCancelTest,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    style = IosButtonStyle.Tinted, color = c.red, maxLines = Int.MAX_VALUE,
                )
            }
            AnimatedVisibility(visible = !running, enter = fadeIn(), exit = fadeOut()) {
                IosButton(
                    stringResource(R.string.find_working_node),
                    onClick = openSearch,
                    style = IosButtonStyle.Tinted,
                    icon = Icons.Rounded.Radar,
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (contour) 8.dp else 20.dp),
                )
            }

            if (!Ios.material || contour) session()
            Spacer(Modifier.height(24.dp + LocalBottomInset.current))
        }
        IosCompactBar(stringResource(R.string.app_name), visible = collapsed, backdrop = backdrop)
    }
}

@Composable
private fun SearchPanel(standard: Boolean, onCancel: () -> Unit, onSelect: (ProbeMethod) -> Unit) {
    IosActionPanel(title = stringResource(R.string.find_working_node), onDismiss = onCancel) { close ->
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            IosRow(
                title = stringResource(R.string.probe_quick),
                subtitle = stringResource(R.string.search_quick_hint),
                titleLines = Int.MAX_VALUE, subtitleLines = Int.MAX_VALUE,
                onClick = { onSelect(ProbeMethod.HTTPS) },
            )
            IosDivider()
            IosRow(
                title = stringResource(R.string.search_deep),
                subtitle = stringResource(if (standard) R.string.search_deep_hint else R.string.search_custom_hint),
                titleLines = Int.MAX_VALUE, subtitleLines = Int.MAX_VALUE,
                onClick = if (standard) ({ onSelect(ProbeMethod.DEEP) }) else null,
            )
            IosButton(
                stringResource(R.string.action_cancel), onClick = { close {} },
                modifier = Modifier.fillMaxWidth(), style = IosButtonStyle.Tinted, maxLines = Int.MAX_VALUE,
            )
        }
    }
}

@Composable
private fun RawlineConnection(vpn: VpnState.Connected, name: String, traffic: () -> Traffic) {
    val c = Ios.colors
    val rates = traffic()
    val style = MaterialTheme.typography.bodyMedium
    Text(stringResource(R.string.state_connected), style = style, color = c.secondaryLabel,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Text(elapsed(vpn.since), style = MaterialTheme.typography.titleMedium, color = c.label)
    Text(name, style = style, color = c.label, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp))
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.traffic_download), Modifier.size(16.dp), c.secondaryLabel)
        Text(formatSpeed(rates.downBps), style = style, color = c.secondaryLabel)
        Spacer(Modifier.width(16.dp))
        Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.traffic_upload), Modifier.size(16.dp), c.secondaryLabel)
        Text(formatSpeed(rates.upBps), style = style, color = c.secondaryLabel)
    }
}

@Composable
private fun RawlineNodes(state: UiState, onSelect: (ProxyNode) -> Unit, onOpen: () -> Unit, onRefresh: () -> Unit) {
    val c = Ios.colors
    val preview = remember(state.nodes, state.selectedId) {
        buildList<ProxyNode> {
            state.selectedNode?.let { add(it) }
            for (node in state.nodes) {
                if (node.id != state.selectedId) add(node)
                if (size == 5) break
            }
        }
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val heading = when {
                !state.settings.modeNodes -> R.string.tab_nodes
                state.netMode == NetMode.WHITE -> R.string.node_whitelist
                state.netMode == NetMode.BLACK -> R.string.node_blocklist
                else -> R.string.tab_nodes
            }
            Text(stringResource(heading), style = MaterialTheme.typography.titleMedium, color = c.label,
                modifier = Modifier.weight(1f).padding(start = 10.dp))
            if (state.refreshing) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { IosSpinner() }
            else IosCircleButton(Icons.Rounded.Refresh, stringResource(R.string.refresh_all), onRefresh)
            Spacer(Modifier.width(6.dp))
            IosCircleButton(Icons.Rounded.MoreHoriz, stringResource(R.string.tab_nodes), onOpen)
        }
        preview.forEach { node ->
            val chosen = node.id == state.selectedId
            val (flag, title) = splitFlag(state.settings.nodeLabel(node))
            IosRow(
                title = title, titleLines = 2, nodeRow = true,
                subtitle = nodeSummary(node), subtitleColor = if (node.isInsecure) c.red else null,
                modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(20.dp))
                    .rawlinePlate(highlight = if (chosen) c.tint else null).semantics { selected = chosen },
                leading = { NodeAvatar(flag, node, size = 30.dp) },
                trailing = { if (node.id in state.checking) IosSpinner() else DelayLabel(state.results[node.id]) },
                onClick = { onSelect(node) },
            )
        }
    }
}

@Composable
private fun RawlineHeader(
    refreshing: Boolean,
    onSettings: () -> Unit,
    onSources: () -> Unit,
    onNodes: () -> Unit,
    onRefresh: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            IosCircleButton(Icons.Rounded.MoreHoriz, stringResource(R.string.quick_actions), { open = true })
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tab_sources)) },
                    onClick = { open = false; onSources() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.tab_nodes)) },
                    onClick = { open = false; onNodes() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.refresh_all)) },
                    enabled = !refreshing,
                    onClick = { open = false; onRefresh() },
                )
            }
        }
        Text(
            stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, color = Ios.colors.label,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
        )
        IosCircleButton(Icons.Rounded.Settings, stringResource(R.string.settings_title), onSettings)
    }
}

@Composable
private fun statusColor(mode: ConnectMode): Color {
    val c = Ios.colors
    return when (mode) {
        ConnectMode.Idle -> c.secondaryLabel
        ConnectMode.Searching, ConnectMode.Connecting -> c.tint
        ConnectMode.Connected -> c.green
        ConnectMode.Error -> c.red
    }
}

@Composable
private fun shortStatus(mode: ConnectMode): String = when (mode) {
    ConnectMode.Idle -> stringResource(R.string.vpn_state_off)
    ConnectMode.Searching -> stringResource(R.string.state_searching)
    ConnectMode.Connecting -> stringResource(R.string.settings_connection)
    ConnectMode.Connected -> stringResource(R.string.state_protected)
    ConnectMode.Error -> stringResource(R.string.state_error)
}

@Composable
private fun tileStatus(mode: ConnectMode, state: UiState, node: String?): String = when (mode) {
    ConnectMode.Idle -> stringResource(R.string.vpn_state_off)
    ConnectMode.Searching -> stringResource(R.string.state_searching)
    ConnectMode.Connecting -> stringResource(R.string.settings_connection)
    ConnectMode.Connected -> node ?: stringResource(R.string.state_protected)
    ConnectMode.Error -> stringResource(R.string.state_error)
}

@Composable
private fun profileLabel(profile: NodeProfile): String = listOfNotNull(
    profile.fingerprint?.replaceFirstChar { it.uppercase() },
    "mux".takeIf { profile.mux },
    stringResource(R.string.profile_fragment).takeIf { profile.fragment },
).joinToString(" + ").ifEmpty { stringResource(R.string.profile_default) }.let { stringResource(R.string.profile_label, it) }

@Composable
private fun headline(mode: ConnectMode, state: UiState): String = when (mode) {
    ConnectMode.Idle -> stringResource(R.string.state_disconnected)
    ConnectMode.Searching -> when {
        state.sensing -> stringResource(R.string.state_gals_network)
        state.pathfinding != null -> stringResource(R.string.state_gals_profiles)
        state.gals -> stringResource(R.string.state_gals_nodes)
        else -> stringResource(R.string.state_testing)
    }
    ConnectMode.Connecting -> stringResource(R.string.state_connecting)
    ConnectMode.Connected -> stringResource(R.string.state_connected)
    ConnectMode.Error -> stringResource(R.string.state_failed)
}

@Composable
private fun supporting(mode: ConnectMode, vpn: VpnState, state: UiState, sumie: Boolean): String = when (mode) {
    ConnectMode.Idle -> if (sumie) stringResource(R.string.connect_circle_hint) else stringResource(R.string.connect_button_hint)
    ConnectMode.Searching -> when {
        state.sensing -> stringResource(R.string.network_mode_detecting)
        state.pathfinding != null -> state.pathfinding.let { "«${splitFlag(it.node).second}», ${profileLabel(it.profile)}" }
        else -> state.progress?.let { p ->
            when (state.galsNet) {
                NetMode.WHITE -> stringResource(R.string.whitelist_alive, p.alive)
                NetMode.BLACK -> stringResource(R.string.blocklist_alive, p.alive)
                null -> stringResource(R.string.nodes_alive, p.alive)
            }
        }.orEmpty()
    }
    ConnectMode.Connecting -> ((vpn as? VpnState.Connecting)?.node ?: state.preflight)?.let { splitFlag(state.settings.nodeLabel(it)).second }.orEmpty()
    ConnectMode.Connected -> if (state.refining) stringResource(R.string.gals_refining) else stringResource(R.string.traffic_selected_node)
    ConnectMode.Error -> (vpn as? VpnState.Failed)?.message ?: stringResource(R.string.try_another_node)
}

@Composable
private fun elapsed(since: Long): String {
    var now by remember(since) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    return formatDuration(now - since)
}

@Composable
private fun SessionSection(vpn: VpnState.Connected, readTraffic: () -> Traffic, readHistory: () -> List<Long>, encryptedDns: Boolean) {
    val traffic = readTraffic()
    val history = readHistory()
    val c = Ios.colors
    IosSection(header = stringResource(R.string.session_title)) {
        if ((Ios.winter || Ios.shell) && androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Stat(Icons.Rounded.ArrowDownward, stringResource(R.string.traffic_download), formatSpeed(traffic.downBps), c.green, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Stat(Icons.Rounded.ArrowUpward, stringResource(R.string.traffic_upload), formatSpeed(traffic.upBps), c.blue, Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Stat(Icons.Rounded.ArrowDownward, stringResource(R.string.traffic_download), formatSpeed(traffic.downBps), c.green, Modifier.weight(1f))
                Box(Modifier.width(0.5.dp).height(36.dp).background(c.separator))
                Stat(Icons.Rounded.ArrowUpward, stringResource(R.string.traffic_upload), formatSpeed(traffic.upBps), c.blue, Modifier.weight(1f).padding(start = 16.dp))
            }
        }
        if (Ios.nothing) {
            DotBars(history, Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp, vertical = 8.dp))
        } else if (Ios.origin) {
            OriginBars(history, c.green, Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp, vertical = 8.dp))
        } else {
            Sparkline(history, c.green, Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp, vertical = 8.dp))
        }
        IosDivider()
        IosRow(title = stringResource(R.string.session_online), value = elapsed(vpn.since))
        IosDivider()
        IosRow(title = stringResource(R.string.traffic_session), value = formatBytes(traffic.upTotal + traffic.downTotal))
        IosDivider()
        IosRow(title = stringResource(R.string.traffic_today), value = formatBytes(traffic.today))
        IosDivider()
        IosRow(
            title = stringResource(R.string.protection_title),
            value = listOfNotNull(
                securityLabel(vpn.node.securityIssue) ?: protectionOf(vpn.node),
                if (encryptedDns) stringResource(R.string.protection_https_dns) else null,
            ).joinToString(", "),
            valueColor = if (vpn.node.isInsecure) Ios.colors.red else Ios.colors.green,
        )
    }
}

@Composable
private fun Stat(icon: ImageVector, label: String, value: String, tint: Color, modifier: Modifier) {
    val c = Ios.colors
    Column(modifier) {
        if (Ios.nothing) {
            Text(value, style = if (Ios.witch) MaterialTheme.typography.headlineSmall.copy(fontFamily = app.farvater.vpn.ui.theme.OriginFont) else MaterialTheme.typography.headlineSmall, color = c.label, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(label.uppercase(), style = NothingLabel.copy(fontSize = 9.sp), color = c.secondaryLabel)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(18.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(label.uppercase(), style = IosType.caption2, color = c.secondaryLabel)
        }
        Spacer(Modifier.height(2.dp))
        Text(value, style = IosType.title3.merge(Numeric), color = c.label, maxLines = 1)
    }
}

@Composable
private fun protectionOf(node: ProxyNode): String = when {
    node.protocol == Protocol.VLESS && node.vlessEncryption == app.farvater.vpn.core.model.VlessEncryption.Kind.SUPPORTED -> "VLESS Encryption"
    node.security == "reality" -> "Reality"
    node.security == "tls" || node.protocol == Protocol.HYSTERIA2 ||
        (node.protocol == Protocol.TROJAN && node.security.isBlank()) -> "TLS"
    node.protocol == Protocol.SHADOWSOCKS -> "Shadowsocks"
    node.protocol == Protocol.VMESS -> "VMess"
    else -> stringResource(R.string.protection_node)
}

@Composable
internal fun securityLabel(issue: String?): String? = when (issue) {
    "Без проверки сертификата" -> stringResource(R.string.security_no_certificate)
    "Без шифрования" -> stringResource(R.string.security_no_encryption)
    "Устаревшее шифрование" -> stringResource(R.string.security_old_encryption)
    "Неизвестное шифрование VLESS" -> stringResource(R.string.security_unknown_vless)
    "Обновите источник для проверки защиты" -> stringResource(R.string.security_refresh_source)
    else -> issue
}

@Composable
private fun WitchFeedback(content: @Composable () -> Unit) {
    val system = androidx.compose.ui.platform.LocalHapticFeedback.current
    val view = androidx.compose.ui.platform.LocalView.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val purr = rememberWitchPurr()
    val feedback = remember(system, view, scope, purr) {
        object : androidx.compose.ui.hapticfeedback.HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: androidx.compose.ui.hapticfeedback.HapticFeedbackType) {
                if (hapticFeedbackType == androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm) {
                    purr.play()
                    scope.launch {
                        repeat(3) {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                            kotlinx.coroutines.delay(75)
                        }
                    }
                } else {
                    system.performHapticFeedback(hapticFeedbackType)
                }
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalHapticFeedback provides feedback, content = content)
}

@Composable
private fun rememberWitchPurr(): WitchPurr {
    val context = androidx.compose.ui.platform.LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val purr = remember(context, owner) { WitchPurr(context.applicationContext) }
    androidx.compose.runtime.DisposableEffect(purr, owner) {
        owner.lifecycle.addObserver(purr)
        onDispose {
            owner.lifecycle.removeObserver(purr)
            purr.release()
        }
    }
    return purr
}
