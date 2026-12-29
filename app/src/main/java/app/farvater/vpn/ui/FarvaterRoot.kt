package app.farvater.vpn.ui

import app.farvater.vpn.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.farvater.vpn.data.LEGAL_VERSION
import app.farvater.vpn.ui.components.rememberReduceMotion
import app.farvater.vpn.ui.ios.AlertAction
import app.farvater.vpn.ui.ios.AlertRole
import app.farvater.vpn.ui.ios.IosAlert
import app.farvater.vpn.ui.screens.HomeScreen
import app.farvater.vpn.ui.screens.LegalDocs
import app.farvater.vpn.ui.screens.LegalDocument
import app.farvater.vpn.ui.screens.OnboardingDialog
import app.farvater.vpn.ui.screens.ServersScreen
import app.farvater.vpn.ui.screens.SettingsScreen
import app.farvater.vpn.ui.screens.SourcesScreen
import app.farvater.vpn.ui.screens.UpdateSheet
import app.farvater.vpn.ui.theme.MotionDuration
import app.farvater.vpn.ui.theme.MotionEasing
import app.farvater.vpn.vpn.VpnBus

@Composable
fun FarvaterRoot(vm: MainViewModel) {
    val qrInvalid = stringResource(R.string.qr_invalid)
    val linkCopied = stringResource(R.string.link_copied)
    val hwidCopied = stringResource(R.string.hwid_copied)
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.settings.uiStyle, state.settings.witchSeen) {
        if (state.settings.uiStyle == app.farvater.vpn.data.UiStyle.WITCH && !state.settings.witchSeen) {
            vm.updateSettings { it.copy(witchSeen = true) }
        }
    }

    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = tab != Tab.Home) { tab = Tab.Home }
    var reopenOnboarding by remember { mutableStateOf(false) }
    var openDocument by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        vm.consumeMessage()
    }

    val shell = app.farvater.vpn.ui.theme.Ios.shell
    val atlas = app.farvater.vpn.ui.theme.Ios.observatory
    val reducedMotion = rememberReduceMotion()
    val still = reducedMotion || ((shell || atlas) && app.farvater.vpn.ui.components.LocalShellMotionDisabled.current)
    FarvaterFrame(
        tab = tab,
        onTab = {
            if (it == Tab.Settings && tab == Tab.Settings) settingsPage = null
            tab = it
        },
        snackbar = snackbar,
    ) { padding ->
        TabTransition(
            tab = tab,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            reducedMotion = still,
            atlas = atlas,
        ) { current ->
            when (current) {
                Tab.Home -> {
                    val vpn by vm.vpnState.collectAsStateWithLifecycle()
                    val traffic = vm.traffic.collectAsStateWithLifecycle()
                    val history = vm.speedHistory.collectAsStateWithLifecycle()
                    val failed by vm.failedChecks.collectAsStateWithLifecycle()
                    HomeScreen(
                        onRecheck = { vm.detectNetMode(force = true) },
                        state = state,
                        vpn = vpn,
                        traffic = { traffic.value },
                        history = { history.value },
                        onToggle = vm::toggleConnection,
                        onFindWorking = vm::findWorking,
                        onCancelTest = vm::cancelTest,
                        onOpenServers = { tab = Tab.Servers },
                        onSettings = { tab = Tab.Settings },
                        onSources = { tab = Tab.Sources },
                        onSelect = vm::select,
                        onOpenUpdate = vm::openUpdate,
                        onRefresh = vm::refreshAll,
                        stalled = failed >= VpnBus.STALL_CHECKS,
                    )
                }
                Tab.Servers -> {
                    val vpn by vm.vpnState.collectAsStateWithLifecycle()
                    ServersScreen(
                        onRecheck = { vm.detectNetMode(force = true) },
                        state = state,
                        onSelect = vm::select,
                        onTestAll = { vm.testAll() },
                        onTestNode = vm::testNode,
                        onToggleGroup = vm::toggleGroup,
                        onTestSource = vm::testSource,
                        onTestForServices = vm::testForServices,
                        onToggleFavorite = vm::toggleFavorite,
                        onCancelTest = vm::cancelTest,
                        onDeleteManual = vm::deleteManualNode,
                        onRename = vm::renameNode,
                        onToggleAuto = vm::toggleAutomaticNode,
                        onCopied = { vm.showMessage(linkCopied) },
                        onDuplicates = { remove -> vm.updateSettings { it.copy(dropDuplicates = remove, duplicatesAsked = true) } },
                        vpn = vpn,
                    )
                }
                Tab.Sources -> {
                    val vpn by vm.vpnState.collectAsStateWithLifecycle()
                    SourcesScreen(
                        onRecheck = { vm.detectNetMode(force = true) },
                        state = state,
                        onRefresh = vm::refreshAll,
                        onToggle = vm::setSourceEnabled,
                        onAddSubscription = vm::addSubscription,
                        onPaste = vm::importText,
                        onQr = vm::requestImport,
                        onQrInvalid = { vm.showMessage(qrInvalid) },
                        onRemoveUserSource = vm::removeUserSource,
                        onEnableCommunity = { reopenOnboarding = true },
                        onRefreshSource = vm::refreshSource,
                        onNetMode = vm::setNetMode,
                        onSourceMode = vm::setSourceMode,
                        onSourceInterval = vm::setSourceInterval,
                        vpn = vpn,
                    )
                }
                Tab.Settings -> SettingsScreen(
                    sources = state.sources,
                    settings = state.settings,
                    onChange = vm::updateSettings,
                    onOpenDocument = { openDocument = it },
                    pageName = settingsPage,
                    onPageName = { settingsPage = it },
                    loadHwid = vm::loadHwid,
                    onCopied = { vm.showMessage(hwidCopied) },
                    updateVersion = state.update?.versionName,
                    checkingUpdates = state.updateStage is UpdateStage.Checking,
                    onCheckUpdates = vm::openUpdate,
                    duplicates = state.duplicates,
                    trafficHistory = state.trafficHistory,
                    onRefreshTraffic = vm::refreshTrafficHistory,
                    backupBusy = state.backupBusy,
                    backupPreview = state.backupPreview,
                    backupSecurityChanges = state.backupSecurityChanges,
                    onExportBackup = vm::writeBackup,
                    onImportBackup = vm::readBackup,
                    onRestoreBackup = vm::restoreBackup,
                    onDismissBackup = vm::dismissBackup,
                )
            }
        }
    }

    if (!state.settings.onboardingDone || reopenOnboarding) {
        OnboardingDialog(
            onChoice = { enable ->
                reopenOnboarding = false
                vm.finishOnboarding(enable)
            },
            onOpenDocument = { openDocument = it },
        )
    }

    if (state.settings.onboardingDone && !reopenOnboarding && state.settings.acceptedLegalVersion < LEGAL_VERSION) {
        IosAlert(
            title = stringResource(R.string.legal_updated),
            message = stringResource(R.string.legal_updated_hint),
            onDismiss = {},
            actions = listOf(
                AlertAction(stringResource(R.string.terms_short)) { openDocument = LegalDocs.TERMS },
                AlertAction(stringResource(R.string.privacy_short)) { openDocument = LegalDocs.PRIVACY },
                AlertAction(stringResource(R.string.action_accept), AlertRole.Preferred) { vm.acceptLegal() },
            ),
        )
    }

    openDocument?.let { LegalDocument(asset = it, onClose = { openDocument = null }) }

    val update = state.update
    if (state.showUpdate && update != null) {
        UpdateSheet(info = update, stage = state.updateStage, onUpdate = vm::installUpdate, onLater = vm::dismissUpdate)
    }

    state.deadPrompt?.let { node ->
        IosAlert(
            title = stringResource(R.string.dead_node_title, splitFlag(state.settings.nodeLabel(node)).second),
            message = stringResource(R.string.dead_node_hint),
            onDismiss = vm::dismissDeadPrompt,
            actions = listOf(
                AlertAction(stringResource(R.string.action_connect)) { vm.connectAnyway() },
                AlertAction(stringResource(R.string.find_working_short), AlertRole.Preferred) { vm.findWorkingInstead() },
            ),
        )
    }

    state.pendingImport?.let { text ->
        androidx.compose.runtime.key(text) {
            IosAlert(
                title = stringResource(R.string.import_link_question),
                message = remember(text) { app.farvater.vpn.net.ImportLink.preview(text) } ?: stringResource(R.string.import_invalid),
                onDismiss = { vm.dismissImport(text) },
                actions = listOf(
                    AlertAction(stringResource(R.string.action_cancel)) { vm.dismissImport(text) },
                    AlertAction(stringResource(R.string.action_add), AlertRole.Preferred) { vm.confirmImport(text) },
                ),
            )
        }
    }
}

@Composable
internal fun TabTransition(
    tab: Tab,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    atlas: Boolean = false,
    content: @Composable (Tab) -> Unit,
) {
    val stateHolder = rememberSaveableStateHolder()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val distance = with(LocalDensity.current) { 24.dp.roundToPx() }
    AnimatedContent(
        targetState = tab,
        modifier = modifier,
        transitionSpec = {
            if (reducedMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else if (atlas) {
                (scaleIn(tween(MotionDuration.MEDIUM, easing = MotionEasing.EmphasizedDecelerate), initialScale = 0.98f) +
                    fadeIn(tween(MotionDuration.MEDIUM, easing = MotionEasing.Standard))) togetherWith
                    fadeOut(tween(MotionDuration.QUICK_EXIT, easing = MotionEasing.Standard))
            } else {
                val direction = (if (targetState.ordinal > initialState.ordinal) 1 else -1) * (if (rtl) -1 else 1)
                (slideInHorizontally(tween(MotionDuration.MEDIUM, easing = MotionEasing.EmphasizedDecelerate)) {
                    minOf(distance, it / 8) * direction
                } + fadeIn(tween(MotionDuration.MEDIUM, easing = MotionEasing.Standard))) togetherWith
                    (slideOutHorizontally(tween(MotionDuration.SHORT, easing = MotionEasing.EmphasizedAccelerate)) {
                        -minOf(distance / 2, it / 8) * direction
                    } + fadeOut(tween(MotionDuration.QUICK_EXIT, easing = MotionEasing.Standard)))
            }
        },
        label = "tabs",
    ) { current ->
        stateHolder.SaveableStateProvider(current.name) { content(current) }
    }
}
