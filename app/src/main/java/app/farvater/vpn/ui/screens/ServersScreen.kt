package app.farvater.vpn.ui.screens

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.stateDescription
import app.farvater.vpn.ui.components.rememberReduceMotion

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import app.farvater.vpn.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.engine.TestResult
import app.farvater.vpn.ui.LocalBottomInset
import app.farvater.vpn.ui.UiState
import app.farvater.vpn.ui.components.DelayLabel
import app.farvater.vpn.ui.components.NodeAvatar
import app.farvater.vpn.ui.components.nodeSummary
import app.farvater.vpn.ui.ios.EdgeHaptics
import app.farvater.vpn.ui.ios.IosActionPanel
import app.farvater.vpn.ui.ios.IosButton
import app.farvater.vpn.ui.ios.IosButtonStyle
import app.farvater.vpn.ui.ios.IosCircleButton
import app.farvater.vpn.ui.ios.IosCompactBar
import app.farvater.vpn.ui.ios.glassSource
import app.farvater.vpn.ui.ios.rememberGlassBackdrop
import app.farvater.vpn.ui.ios.IosDivider
import app.farvater.vpn.ui.ios.IosLargeTitle
import app.farvater.vpn.ui.ios.IosProgressBar
import app.farvater.vpn.ui.ios.IosRow
import app.farvater.vpn.ui.ios.iosRowPress
import app.farvater.vpn.ui.ios.IosSearchField
import app.farvater.vpn.ui.ios.IosSection
import app.farvater.vpn.ui.ios.IosSegmented
import app.farvater.vpn.ui.ios.IosSpinner
import app.farvater.vpn.ui.ios.SectionCorner
import app.farvater.vpn.ui.normalizeSearch
import app.farvater.vpn.ui.FlatGroup
import app.farvater.vpn.ui.DeadGroup
import app.farvater.vpn.ui.groupNodesForDisplay
import app.farvater.vpn.engine.NodeQuality
import app.farvater.vpn.ui.splitFlag
import app.farvater.vpn.ui.components.rawlinePlate
import app.farvater.vpn.ui.theme.Ios
import app.farvater.vpn.ui.theme.IosType
import app.farvater.vpn.ui.theme.NothingLabel

private val Filters: List<String>
    @Composable get() = listOf(stringResource(R.string.filter_all), stringResource(R.string.filter_alive), "Reality", "XHTTP")

@Suppress("DEPRECATION")
@Composable
fun ServersScreen(
    state: UiState,
    onSelect: (ProxyNode) -> Unit,
    onTestAll: () -> Unit,
    onCancelTest: () -> Unit,
    onDeleteManual: (ProxyNode) -> Unit,
    onCopied: () -> Unit,
    onDuplicates: (Boolean) -> Unit = {},
    onTestNode: (ProxyNode) -> Unit = {},
    onToggleGroup: (String) -> Unit = {},
    onToggleFavorite: (String) -> Unit = {},
    onTestSource: ((String) -> Unit)? = null,
    onRename: (ProxyNode, String) -> Unit = { _, _ -> },
    onTestForServices: () -> Unit = onTestAll,
    onToggleAuto: (ProxyNode) -> Unit = {},
    vpn: app.farvater.vpn.vpn.VpnState? = null,
    onRecheck: () -> Unit = {},
) {
    val c = Ios.colors
    val winter = Ios.winter
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var serviceFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var showServiceFilter by remember { mutableStateOf(false) }
    val serviceTargets = remember(state.settings) { app.farvater.vpn.data.ServiceChecks.targets(state.settings) }
    val selectedService = serviceTargets.firstOrNull { it.key == serviceFilter }
    val serviceTick by androidx.compose.runtime.produceState(System.currentTimeMillis(), state.settings.serviceChecksEnabled) {
        while (state.settings.serviceChecksEnabled) {
            value = System.currentTimeMillis()
            kotlinx.coroutines.delay(60_000)
        }
    }
    val serviceNow = remember(serviceTick, state.serviceChecks) { System.currentTimeMillis() }
    val serviceMode = state.netMode?.name ?: "ANY"
    var menuFor by remember { mutableStateOf<ProxyNode?>(null) }
    var editing by remember { mutableStateOf<ProxyNode?>(null) }
    var qr by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.share_node)
    val list = rememberLazyListState()
    EdgeHaptics(list)
    val collapsed by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 70 } }

    val needle = remember(query) { normalizeSearch(query) }
    val searching = needle.isNotEmpty()
    val searchText = remember(searching, state.nodes, state.settings.nodeNames) {
        if (searching) state.nodes.associate { node ->
            node.id to normalizeSearch("${state.settings.nodeLabel(node)}\n${node.protocol.title}\n${node.address}")
        } else emptyMap()
    }
    val rankSearch = searching && (state.progress == null || state.settings.liveSort)
    val relevantResults = if (rankSearch || filter == 1 || state.settings.hideDead) state.results else null
    val serviceFilterChecks = if (selectedService == null) null else state.serviceChecks
    val serviceFilterTime = if (selectedService == null) 0L else serviceNow
    val favorites = if (favoritesOnly) state.settings.favoriteNodeIds else null
    val visible = remember(state.nodes, relevantResults, filter, state.settings.hideDead, needle, favorites,
        selectedService, serviceFilterChecks, serviceFilterTime, serviceMode, searchText, rankSearch) {
        if (filter == 0 && !state.settings.hideDead && !searching && favorites == null && selectedService == null)
            return@remember state.nodes
        state.nodes.filter { node ->
            val r = relevantResults?.get(node.id)
            val passesDead = !state.settings.hideDead || r == null || !r.evaluated || r.alive
            val passesFilter = when (filter) {
                1 -> r?.alive == true
                2 -> node.security == "reality"
                3 -> node.transport == "xhttp"
                else -> true
            }
            val passesQuery = !searching || searchText.getValue(node.id).contains(needle)
            val serviceCheck = selectedService?.let { serviceFilterChecks?.get(app.farvater.vpn.data.ServiceChecks.key(serviceMode, node.id, it)) }
            val passesService = selectedService == null || serviceCheck?.let {
                app.farvater.vpn.data.ServiceChecks.fresh(it, serviceFilterTime) &&
                    it.verdict == app.farvater.vpn.data.ServiceVerdict.RESPONDED
            } == true
            passesDead && passesFilter && passesQuery && passesService && (favorites == null || node.id in favorites)
        }.let { matched ->
            if (rankSearch) NodeQuality.rankMatches(matched, state.results) else matched
        }
    }
    val bestNodeId = if (searching && state.progress == null) visible.firstOrNull()?.id?.takeIf { id ->
        state.results[id]?.let { NodeQuality.score(it) != Long.MIN_VALUE } == true
    } else null
    val sourceOrder = remember(state.sources) { state.sources.map { it.id } }
    val groups = remember(visible, sourceOrder, state.groupedDead, state.settings.flatNodes) {
        groupNodesForDisplay(visible, sourceOrder, state.groupedDead, state.settings.flatNodes)
    }

    val backdrop = rememberGlassBackdrop()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().glassSource(backdrop),
            contentPadding = PaddingValues(bottom = 20.dp + LocalBottomInset.current),
        ) {
            item(key = "title") {
                IosLargeTitle(
                    stringResource(R.string.tab_nodes),
                    subtitle = (
                        if (state.results.isEmpty()) stringResource(R.string.nodes_untested, state.nodes.size)
                        else stringResource(R.string.nodes_tested, state.nodes.size, remember(state.nodes, state.results) {
                            state.nodes.count { state.results[it.id]?.alive == true }
                        })
                        ) + (if (state.hiddenInsecure > 0) stringResource(R.string.hidden_insecure, state.hiddenInsecure) else "") +
                        if (state.settings.dropDuplicates && state.duplicates > 0) stringResource(R.string.hidden_duplicates, state.duplicates) else "",
                ) {
                    if (state.progress != null || state.serviceChecking) {
                        IosCircleButton(Icons.Rounded.Stop, stringResource(R.string.stop_testing), onCancelTest, tint = c.red)
                    } else {
                        val label = if (state.settings.probeMethod == app.farvater.vpn.data.ProbeMethod.DEEP)
                        R.string.probe_deep else R.string.test_all_nodes
                    IosCircleButton(Icons.Rounded.Speed, stringResource(label), onTestAll)
                    }
                }
            }
            if (winter) item(key = "winter-decoration") {
                app.farvater.vpn.ui.components.WinterHeaderDecoration(app.farvater.vpn.ui.components.WinterDecoration.Nodes)
            }
            item(key = "network") {
                NetworkStatus(state.settings.netMode, state.assessment, state.detecting || state.sensing, vpn, onRecheck)
            }
            item(key = "search") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    IosSearchField(query, { query = it }, stringResource(R.string.node_search_hint))
                    Spacer(Modifier.height(10.dp))
                    IosSegmented(Filters, filter, { filter = it })
                    if (serviceTargets.isNotEmpty()) {
                        Row(
                            Modifier.padding(top = 10.dp, bottom = 6.dp).widthIn(max = 320.dp)
                                .heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
                                .background(c.fill).border(1.dp, c.separator, RoundedCornerShape(24.dp))
                                .clickable(role = Role.Button) { showServiceFilter = true }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(stringResource(R.string.services_filter), style = IosType.subheadline,
                                color = c.label, modifier = Modifier.weight(1f, fill = false))
                            Text(selectedService?.let { serviceName(it.kind) } ?: stringResource(R.string.filter_all),
                                style = IosType.subheadline, color = c.accentTextOn(c.fill))
                            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = c.tint, modifier = Modifier.size(18.dp))
                        }
                        Text(stringResource(if (state.serviceChecking) R.string.services_running else R.string.services_results_hint),
                            style = IosType.footnote, color = c.secondaryLabel)
                        if (state.serviceChecks.isNotEmpty()) Text(stringResource(R.string.services_details_hint),
                            style = IosType.footnote, color = c.secondaryLabel)
                    }
                    Row(
                        Modifier.fillMaxWidth().height(48.dp)
                            .toggleable(value = favoritesOnly, role = Role.Checkbox, onValueChange = { favoritesOnly = it }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(if (favoritesOnly) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, tint = if (favoritesOnly) c.tint else c.secondaryLabel, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.favorites), style = IosType.subheadline, color = c.label)
                    }
                }
            }
            item(key = "progress") {
                val p = state.progress
                AnimatedVisibility(
                    visible = p != null,
                    enter = fadeIn() + expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f)),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    if (p != null) {
                        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
                            Text(
                                stringResource(R.string.checked_alive_progress, p.done, p.total, p.alive),
                                style = IosType.footnote,
                                color = c.secondaryLabel,
                            )
                            Spacer(Modifier.height(6.dp))
                            IosProgressBar(if (p.total == 0) 0f else p.done.toFloat() / p.total)
                        }
                    }
                }
            }
            item(key = "gap") { Spacer(Modifier.height(4.dp)) }

            if (state.duplicates > 0 && !state.settings.dropDuplicates && !state.settings.duplicatesAsked) {
                item(key = "duplicates") {
                    IosSection(footer = stringResource(R.string.duplicates_settings_hint)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.duplicates_found, state.duplicates), style = IosType.headline, color = c.label)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.duplicates_explanation),
                                style = IosType.subheadline,
                                color = c.secondaryLabel,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                IosButton(stringResource(R.string.action_remove), onClick = { onDuplicates(true) }, modifier = Modifier.weight(1f))
                                IosButton(
                                    stringResource(R.string.action_keep),
                                    onClick = { onDuplicates(false) },
                                    style = IosButtonStyle.Tinted,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            if (visible.isEmpty()) {
                item(key = "empty") {
                    if (state.nodes.isEmpty() && state.sources.any { it.enabled && it.loading }) {
                        Row(Modifier.padding(32.dp), verticalAlignment = Alignment.CenterVertically) {
                            IosSpinner(size = 16.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(R.string.source_refreshing), style = IosType.body, color = c.label)
                        }
                    } else if (state.nodes.isEmpty() && state.sources.any { it.enabled && it.error != null }) {
                        Text(stringResource(R.string.sources_unreachable), modifier = Modifier.padding(32.dp),
                            style = IosType.body, color = c.label)
                    } else if (favoritesOnly && state.nodes.none { it.id in state.settings.favoriteNodeIds }) {
                        Column(Modifier.padding(32.dp)) {
                            Text(stringResource(R.string.favorites_empty), style = IosType.headline, color = c.label)
                            Text(stringResource(R.string.favorites_hint), style = IosType.body, color = c.secondaryLabel)
                        }
                    } else if (selectedService != null && state.nodes.isNotEmpty() && state.nodes.none { node ->
                        app.farvater.vpn.data.ServiceChecks.fresh(state.serviceChecks[
                            app.farvater.vpn.data.ServiceChecks.key(serviceMode, node.id, selectedService)], serviceNow)
                    }) {
                        Column(Modifier.padding(32.dp)) {
                            Text(stringResource(R.string.services_no_results), style = IosType.headline, color = c.label)
                            Text(stringResource(R.string.services_no_results_hint), style = IosType.body, color = c.secondaryLabel)
                            if (!state.serviceChecking && state.progress == null) {
                                Spacer(Modifier.height(12.dp))
                                IosButton(stringResource(R.string.test_all_nodes), onClick = onTestForServices, maxLines = 3)
                            }
                        }
                    } else EmptyState(state.nodes.isEmpty())
                    if (query.isNotBlank() || filter != 0 || favoritesOnly || selectedService != null) {
                        app.farvater.vpn.ui.ios.IosButton(stringResource(if (favoritesOnly && state.nodes.none { it.id in state.settings.favoriteNodeIds })
                            R.string.nodes_show_all else R.string.filters_reset), onClick = {
                            query = ""
                            filter = 0
                            favoritesOnly = false
                            serviceFilter = null
                        }, modifier = Modifier.padding(horizontal = 32.dp).fillMaxWidth(), maxLines = 3)
                    }
                }
            } else {
                groups.forEach { (sourceId, nodes) ->
                    val isDead = sourceId == DeadGroup
                    val collapsed = sourceId != FlatGroup && !searching && if (isDead) DeadGroupOpen !in state.collapsedGroups else sourceId in state.collapsedGroups
                    if (sourceId != FlatGroup) item(key = "group:$sourceId", contentType = "group") {
                        val title = if (isDead) stringResource(R.string.nodes_dead)
                            else state.sourceTitle(sourceId, stringResource(R.string.interval_manual))
                        val canCheck = !isDead && onTestSource != null && state.progress == null && !state.gals && !state.refining
                        Row(Modifier.fillMaxWidth().animateItem().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (canCheck && Ios.material && !Ios.contour) Spacer(Modifier.width(48.dp))
                            val alive = remember(nodes, state.results) { nodes.count { state.results[it.id]?.alive == true } }
                            GroupHeader(title, nodes.size, alive, collapsed,
                                { onToggleGroup(if (isDead) DeadGroupOpen else sourceId) }, Modifier.weight(1f))
                            if (canCheck) {
                                Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { onTestSource(sourceId) },
                                    contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Speed, stringResource(R.string.test_source_nodes, title),
                                        tint = c.secondaryLabel, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                    if (!collapsed) {
                        itemsIndexed(nodes, key = { _, n -> n.id }, contentType = { _, _ -> "node" }) { i, node ->
                            val corner = if (Ios.contour) 20.dp else app.farvater.vpn.ui.ios.sectionCorner()
                            val card = !Ios.material || Ios.contour
                            val selected = node.id == state.selectedId
                            val shape = when {
                                card || nodes.size == 1 -> RoundedCornerShape(corner)
                                i == 0 -> RoundedCornerShape(topStart = corner, topEnd = corner)
                                i == nodes.lastIndex -> RoundedCornerShape(bottomStart = corner, bottomEnd = corner)
                                else -> RoundedCornerShape(0.dp)
                            }
                            Column(
                                Modifier
                                    .animateItem()
                                    .padding(horizontal = 16.dp, vertical = if (card) 4.dp else 0.dp)
                                    .clip(shape)
                                    .then(when {
                                        Ios.contour -> Modifier.rawlinePlate(highlight = if (selected) c.tint else null)
                                        !card -> Modifier.background(c.cell)
                                        selected -> Modifier.background(c.cell).background(c.tint.copy(alpha = 0.08f)).border(1.dp, c.tint, shape)
                                        else -> Modifier.background(c.cell).border(1.dp, c.barBorder, shape)
                                    })
                                    .iosRowPress(onLongClick = { menuFor = node }, onClick = { onSelect(node) }),
                            ) {
                                NodeRow(
                                    node = node,
                                    name = state.settings.nodeLabel(node),
                                    result = state.results[node.id],
                                    selected = selected,
                                    checking = node.id in state.checking,
                                    favorite = node.id in state.settings.favoriteNodeIds,
                                    best = searching && node.id == bestNodeId,
                                    onFavorite = { onToggleFavorite(node.id) },
                                )
                                if (serviceTargets.isNotEmpty()) app.farvater.vpn.ui.components.ServiceBadges(
                                    node.id, serviceMode, serviceTargets, state.serviceChecks, serviceNow,
                                )
                                if (!card && i != nodes.lastIndex) IosDivider(start = 68.dp)
                            }
                        }
                    }
                }
            }
        }
        IosCompactBar(stringResource(R.string.tab_nodes), visible = collapsed, backdrop = backdrop)
    }

    if (showServiceFilter) app.farvater.vpn.ui.ios.IosSheet(stringResource(R.string.services_filter), onClose = { showServiceFilter = false }) {
        app.farvater.vpn.ui.ios.IosChoiceRow(stringResource(R.string.filter_all), selected = selectedService == null,
            onClick = { serviceFilter = null; showServiceFilter = false })
        serviceTargets.forEach { target ->
            app.farvater.vpn.ui.ios.IosChoiceRow(serviceName(target.kind), selected = target.key == serviceFilter,
                onClick = { serviceFilter = target.key; showServiceFilter = false })
        }
    }

    editing?.let { node ->
        var name by remember(node) { mutableStateOf(state.settings.nodeLabel(node)) }
        val hint = stringResource(R.string.node_local_name)
        app.farvater.vpn.ui.ios.IosAlert(hint, onDismiss = { editing = null },
            content = {
                app.farvater.vpn.ui.ios.IosTextField(name, { if (it.length <= 100 && it.none(Char::isISOControl)) name = it }, node.name)
            },
            actions = listOf(
                app.farvater.vpn.ui.ios.AlertAction(stringResource(R.string.action_cancel)) { editing = null },
                app.farvater.vpn.ui.ios.AlertAction(stringResource(R.string.action_save)) { onRename(node, name); editing = null },
            ))
    }
    qr?.let { ProfileQrDialog(it) { qr = null } }

    menuFor?.let { node ->
        IosActionPanel(
            title = splitFlag(state.settings.nodeLabel(node)).second,
            subtitle = "${node.protocol.title}, ${node.address}:${node.port} · ${state.sourceTitle(node.sourceId, stringResource(R.string.interval_manual))}",
            onDismiss = { menuFor = null },
        ) { close ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                app.farvater.vpn.ui.components.ServiceCheckDetails(node.id, serviceMode, serviceTargets, state.serviceChecks, serviceNow)
                IosButton(
                    stringResource(R.string.action_test),
                    onClick = { close { onTestNode(node) } },
                    icon = Icons.Rounded.Bolt,
                    enabled = node.id !in state.checking,
                    modifier = Modifier.fillMaxWidth(),
                )
                IosButton(
                    stringResource(R.string.action_share),
                    onClick = {
                        close {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, node.raw)
                            runCatching { context.startActivity(Intent.createChooser(send, shareTitle)) }
                        }
                    },
                    style = IosButtonStyle.Tinted,
                    icon = Icons.Rounded.Share,
                    modifier = Modifier.fillMaxWidth(),
                )
                IosButton(
                    stringResource(R.string.action_copy),
                    onClick = {
                        close {
                            context.copySensitiveText(node.raw)
                            onCopied()
                        }
                    },
                    style = IosButtonStyle.Plain,
                    icon = Icons.Rounded.ContentCopy,
                    modifier = Modifier.fillMaxWidth(),
                )
                IosButton(stringResource(if (node.id in state.settings.excludedAutoNodeIds) R.string.auto_include else R.string.auto_exclude),
                    onClick = { close { onToggleAuto(node) } }, style = IosButtonStyle.Tinted, modifier = Modifier.fillMaxWidth(),
                    enabled = node.id in state.settings.excludedAutoNodeIds || state.settings.excludedAutoNodeIds.size < 5000)
                IosButton(stringResource(R.string.qr_show), onClick = { close { qr = node.raw } },
                    style = IosButtonStyle.Tinted, modifier = Modifier.fillMaxWidth())
                if (node.sourceId == ProxyNode.MANUAL_SOURCE || state.sources.any { it.id == node.sourceId && !it.community }) {
                    IosButton(stringResource(R.string.node_rename), onClick = { close { editing = node } },
                        style = IosButtonStyle.Tinted, modifier = Modifier.fillMaxWidth())
                }
                if (node.sourceId == ProxyNode.MANUAL_SOURCE) {
                    IosButton(
                        stringResource(R.string.action_delete),
                        onClick = { close { onDeleteManual(node) } },
                        style = IosButtonStyle.Plain,
                        color = Ios.colors.red,
                        icon = Icons.Rounded.Delete,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private const val DeadGroupOpen = "dead:open"

@Composable
private fun GroupHeader(title: String, count: Int, alive: Int, collapsed: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Ios.colors
    val target = if (collapsed) -90f else 0f
    val turn = if (rememberReduceMotion()) target else animateFloatAsState(target, spring(dampingRatio = 0.8f, stiffness = 500f), label = "chevron").value
    val groupState = stringResource(if (collapsed) R.string.group_collapsed else R.string.group_expanded)
    val action = stringResource(if (collapsed) R.string.action_expand else R.string.action_collapse)
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { stateDescription = groupState }
            .clickable(role = Role.Button, onClickLabel = action, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = if (Ios.material && !Ios.contour) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.Center,
    ) {
        val material = Ios.material && !Ios.nothing
        Text(
            if (Ios.nothing) title.uppercase() else title,
            style = when {
                Ios.nothing -> NothingLabel
                Ios.contour -> MaterialTheme.typography.titleMedium
                material -> MaterialTheme.typography.titleSmall
                else -> IosType.subheadline.copy(fontWeight = FontWeight.SemiBold)
            },
            color = if (material) c.tint else if (Ios.nothing) c.secondaryLabel else c.label,
            maxLines = 2,
            textAlign = if (Ios.material && !Ios.contour) TextAlign.Center else TextAlign.Start,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (alive > 0) stringResource(R.string.count_of, alive, count) else "$count", style = IosType.footnote, color = c.secondaryLabel)
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = c.secondaryLabel,
                modifier = Modifier.size(18.dp).rotate(turn),
            )
        }
    }
}

@Composable
private fun NodeRow(
    node: ProxyNode,
    name: String,
    result: TestResult?,
    selected: Boolean,
    checking: Boolean,
    favorite: Boolean,
    best: Boolean = false,
    onFavorite: () -> Unit,
) {
    val c = Ios.colors
    val selectedLabel = stringResource(R.string.node_selected)
    val (flag, title) = remember(name) { splitFlag(name) }
    val stats = result?.stats
    val subtitle = when {
        node.securityIssue != null -> securityLabel(node.securityIssue)
        stats?.payloadVerified == false -> stringResource(R.string.probe_payload_unknown)
        stats?.payloadVerified == true && stats.spreadMs != null ->
            stringResource(R.string.probe_details, stats.successes, stats.attempts, stats.spreadMs)
        result?.endpointOnly == true && result.alive -> stringResource(R.string.probe_tcp_only)
        result?.control == false -> stringResource(R.string.probe_custom)
        else -> nodeSummary(node)
    }
    IosRow(
        title = if (Ios.observatory) name else title,
        nodeRow = true,
        titleLines = if (Ios.contour) 2 else 1,
        subtitle = subtitle,
        subtitleColor = if (node.isInsecure) c.red else null,
        subtitleLines = 2,
        leading = { if (Ios.observatory) app.farvater.vpn.ui.OrbitMark(node.id.hashCode(), selected, Modifier.size(42.dp)) else NodeAvatar(flag, node) },
        trailing = {
            Box(
                Modifier.size(48.dp).clip(CircleShape).toggleable(value = favorite, role = Role.Checkbox, onValueChange = { onFavorite() }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add, name),
                    tint = if (favorite) c.tint else c.secondaryLabel,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (best) {
                Text(stringResource(R.string.node_best), style = IosType.caption2, color = c.green)
                Spacer(Modifier.width(4.dp))
            }
            if (checking) {
                val label = stringResource(R.string.node_checking)
                Box(Modifier.semantics { contentDescription = label }) { IosSpinner(size = 16.dp) }
            } else DelayLabel(result)
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn() + scaleIn(spring(dampingRatio = 0.5f, stiffness = 600f), initialScale = 0.4f),
                exit = fadeOut() + scaleOut(targetScale = 0.6f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    if (Ios.nothing) {
                        Box(Modifier.size(8.dp).background(c.red, CircleShape).semantics { contentDescription = selectedLabel })
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = selectedLabel, tint = c.tint, modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
    )
}

@Composable
private fun EmptyState(noNodes: Boolean) {
    val c = Ios.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.Dns, contentDescription = null, tint = c.tertiaryLabel, modifier = Modifier.size(52.dp))
        Spacer(Modifier.height(12.dp))
        Text(if (noNodes) stringResource(R.string.nodes_empty) else stringResource(R.string.search_empty), style = IosType.title3, color = c.label)
        Spacer(Modifier.height(4.dp))
        Text(
            if (noNodes) stringResource(R.string.nodes_empty_hint) else stringResource(R.string.search_empty_hint),
            style = IosType.subheadline,
            color = c.secondaryLabel,
            textAlign = TextAlign.Center,
        )
    }
}
