package app.farvater.vpn
import app.farvater.vpn.R

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.farvater.vpn.core.parser.LinkParser
import app.farvater.vpn.core.model.ProxyNode
import app.farvater.vpn.core.model.NetMode
import app.farvater.vpn.core.model.NodeProfile
import app.farvater.vpn.data.GalsPolicy
import app.farvater.vpn.data.SourceSnapshot
import app.farvater.vpn.engine.ProbeNetwork
import app.farvater.vpn.engine.AutomaticContext
import app.farvater.vpn.engine.NodeTester
import app.farvater.vpn.engine.TestResult
import app.farvater.vpn.vpn.VpnBus
import app.farvater.vpn.vpn.VpnState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.startCoroutineUninterceptedOrReturn
import app.farvater.vpn.engine.TunBridge
import app.farvater.vpn.engine.XrayEngine
import app.farvater.vpn.vpn.FarvaterVpnService
import app.farvater.vpn.vpn.TunnelCoordinator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [VpnServiceLifecycleTest.Core::class, VpnServiceLifecycleTest.Bridge::class, VpnServiceLifecycleTest.Probe::class, VpnServiceLifecycleTest.Selection::class, VpnServiceLifecycleTest.TilePlatform::class, VpnServiceLifecycleTest.InterfaceBuilder::class],
    instrumentedPackages = ["app.farvater.vpn.engine.XrayEngine", "app.farvater.vpn.engine.TunBridge", "app.farvater.vpn.engine.NodeTester", "app.farvater.vpn.data.Prefs"] , qualifiers = "ru")
class VpnServiceLifecycleTest {
    private lateinit var service: TunnelCoordinator
    private lateinit var platformVpn: app.farvater.vpn.vpn.FarvaterVpnService
    private val finishedStarts = mutableListOf<Int>()
    private lateinit var queue: QueueDispatcher
    private lateinit var scope: CoroutineScope
    private val uncaught = mutableListOf<Throwable>()

    @Before
    fun prepare() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        prepareRuntime(app)
        App.prefs.selectNode(LinkParser.parse("vless://test@node.example.test:443?security=tls")!!)
        service = Robolectric.buildService(TunnelCoordinator::class.java).create().get()
        val bindIntent = Intent(app, TunnelCoordinator::class.java)
        org.robolectric.Shadows.shadowOf(app).setComponentNameAndServiceForBindServiceForIntent(
            bindIntent, bindIntent.component!!, service.onBind(bindIntent))
        platformVpn = Robolectric.buildService(FarvaterVpnService::class.java).create().get()
        // Robolectric records the coordinator binding in the queue used for service starts.
        assertEquals(bindIntent.component, org.robolectric.Shadows.shadowOf(app).nextStartedService?.component)
        val platform = platformVpn.endpoint
        service.endpoint = object : app.farvater.vpn.vpn.IVpnEndpoint by platform {
            override fun finishStart(startId: Int) { finishedStarts.add(startId) }
            override fun counters(): LongArray? = Bridge.reading ?: platform.counters()
        }
        queue = QueueDispatcher()
        scope = CoroutineScope(SupervisorJob() + queue + kotlinx.coroutines.CoroutineExceptionHandler { _, error -> uncaught.add(error) })
        val field = TunnelCoordinator::class.java.getDeclaredField("scope").apply { isAccessible = true }
        (field.get(service) as CoroutineScope).cancel()
        field.set(service, scope)
        TunnelCoordinator::class.java.getDeclaredField("lifecycleDispatcher").apply { isAccessible = true }.set(service, queue)
        uncaught.clear()
        Core.succeeds = false
        InterfaceBuilder.exclusionFailure = null
        InterfaceBuilder.failure = null
        InterfaceBuilder.beforeEstablish = null
        Core.starts = 0
        Core.stops = 0
        Core.onStart = null
        Core.onStop = null
        Selection.beforeEligibility = null
        Probe.recovery = null
        Probe.tested.clear()
    }

    @After
    fun finish() {
        Core.onStart = null
        Core.onStop = null
        Selection.beforeEligibility = null
        service.onDestroy()
        queue.drain()
        platformVpn.onDestroy()
        assertTrue("Unhandled coroutine failure: $uncaught", uncaught.isEmpty())
    }

    @Test fun externalControlRequiresAnExplicitGrantAndRechecksRevocationAtDelivery() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val platform = org.robolectric.Shadows.shadowOf(application)
        val receiver = app.farvater.vpn.vpn.AutomationReceiver()
        val access = app.farvater.vpn.vpn.AutomationAccess
        access.revoke(application)
        val start = Intent(application, receiver.javaClass).setAction(app.farvater.vpn.vpn.AutomationReceiver.CONNECT)
        receiver.onReceive(application, start)
        assertNull(platform.nextStartedService)
        val key = access.issue(application)
        App.prefs.settings = App.prefs.settings.copy(acceptedLegalVersion = app.farvater.vpn.data.LEGAL_VERSION)
        start.putExtra("key", key)
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(Intent())
        receiver.onReceive(application, start)
        assertNull(platform.nextStartedService)
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(null)
        receiver.onReceive(application, start)
        val pending = platform.nextStartedService!!
        receiver.onReceive(application, start)
        assertNull(platform.nextStartedService)
        access.revoke(application)
        service.onStartCommand(pending, 0, 1)
        queue.drain()
        assertNull(VpnBus.request.value)
        assertEquals(0, Core.starts)
    }

    @Test fun authorizedIdleDisconnectCancelsOlderForegroundChecksWithoutStartingAService() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val receiver = app.farvater.vpn.vpn.AutomationReceiver()
        val key = app.farvater.vpn.vpn.AutomationAccess.issue(application)
        val previous = VpnBus.stopEpoch.get()
        receiver.onReceive(application, Intent(application, receiver.javaClass)
            .setAction(app.farvater.vpn.vpn.AutomationReceiver.DISCONNECT).putExtra("key", key))
        assertTrue(VpnBus.stopEpoch.get() > previous)
        assertNull(org.robolectric.Shadows.shadowOf(application).nextStartedService)
        app.farvater.vpn.vpn.AutomationAccess.revoke(application)
    }

    @Test fun aStickyRestartRequiresAPreviouslyEnabledVpn() {
        App.prefs.vpnWasOn = false
        assertEquals(android.app.Service.START_NOT_STICKY, service.onStartCommand(null, 0, 9))
        queue.drain()
        assertEquals(0, Core.starts)
        assertEquals(listOf(9), finishedStarts)
    }

    @Test fun theFirstManualStartIsAcknowledgedAfterTheTunnelCanResume() {
        App.prefs.vpnWasOn = false
        val receipts = mutableListOf<Pair<Int, Boolean>>()
        val platform = platformVpn.endpoint
        val remote = object : app.farvater.vpn.vpn.IVpnEndpoint by platform {
            override fun received(startId: Int) { receipts += startId to App.prefs.vpnWasOn }
            override fun startCore(configuration: android.os.Bundle) = 0
            override fun establish(label: String, mtu: Int, ipv6: Boolean, excluded: Array<String>) =
                android.os.ParcelFileDescriptor.open(java.io.File("/dev/null"), android.os.ParcelFileDescriptor.MODE_READ_WRITE)
            override fun startBridge(tun: android.os.ParcelFileDescriptor, configuration: ByteArray) = tun.use { true }
        }
        val binder = app.farvater.vpn.vpn.ITunnelControl.Stub.asInterface(service.onBind(null))
        binder.command(remote, Intent(TunnelCoordinator.ACTION_START), 8)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(receipts.isEmpty())
        queue.drain()
        assertEquals(listOf(8 to true), receipts)
    }

    @Test fun detachingAFailedEndpointPreservesTheError() {
        val failed = VpnState.Failed("fixture error", App.prefs.lastNode)
        VpnBus.state.value = failed
        val binder = app.farvater.vpn.vpn.ITunnelControl.Stub.asInterface(service.onBind(null))
        binder.ended(platformVpn.endpoint, false)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        queue.drain()
        assertEquals(failed, VpnBus.state.value)
        assertNull(service.endpoint)
    }

    @Test fun missingVpnPermissionStopsCleanly() = failedInterface(null)

    @Test fun revokedVpnPermissionStopsCleanly() = failedInterface(SecurityException("permission revoked"))

    @Test fun unavailableVpnInterfaceStopsCleanly() = failedInterface(IllegalStateException("Cannot create interface"))

    @Test fun queuedAutomaticStartRejectsADeletedSourceInventory() {
        queuedAutomaticStart { App.repo.snapshots.value = emptyMap() }
    }

    @Test fun queuedAutomaticStartRejectsAChangedProfile() {
        queuedAutomaticStart { App.prefs.rememberProfile(App.prefs.lastNode!!.id, NodeProfile(fingerprint = "firefox")) }
    }

    @Test fun queuedAutomaticStartRejectsChangedProbeSettings() {
        queuedAutomaticStart { App.prefs.settings = App.prefs.settings.copy(encryptedDns = false) }
    }

    @Test fun queuedAutomaticStartRejectsExplicitCancellation() {
        queuedAutomaticStart { VpnBus.automaticEpoch.incrementAndGet() }
    }

    @Test fun automaticIntentWithoutItsInMemoryContextCannotBecomeAManualStart() {
        val intent = automaticIntent()
        VpnBus.request.value = null
        service.onStartCommand(intent, 0, 1)
        queue.drain()
        assertEquals(0, Core.starts)
        assertEquals(VpnState.Idle, VpnBus.state.value)
        assertTrue(finishedStarts.isNotEmpty())
    }

    @Test fun validAutomaticRequestStillReachesTheCore() {
        service.onStartCommand(automaticIntent(), 0, 1)
        queue.drain()
        assertEquals(1, Core.starts)
    }

    @Test fun automaticRequestInvalidatedDuringNativeStartupCannotEstablishTheInterface() {
        Core.succeeds = true
        Core.onStart = { App.repo.snapshots.value = emptyMap() }
        InterfaceBuilder.beforeEstablish = { fail("A stale automatic request must not establish VPN") }
        service.onStartCommand(automaticIntent(), 0, 1)
        queue.drain()
        assertEquals(1, Core.starts)
        assertEquals(VpnState.Idle, VpnBus.state.value)
        assertNull(VpnBus.request.value)
        assertFalse(App.prefs.vpnWasOn)
    }

    @Test fun rejectedAutomaticRequestPreservesAnExistingConnection() {
        val previous = App.prefs.lastNode!!.copy(name = "Existing", id = "existing")
        val connected = VpnState.Connected(previous, 123)
        VpnBus.state.value = connected
        val intent = automaticIntent()
        service.onStartCommand(intent, 0, 1)
        App.repo.snapshots.value = emptyMap()
        queue.drain()
        assertEquals(connected, VpnBus.state.value)
        assertEquals(0, Core.starts)
        assertEquals(0, Core.stops)
    }

    private fun queuedAutomaticStart(mutate: () -> Unit) {
        service.onStartCommand(automaticIntent(), 0, 1)
        mutate()
        queue.drain()
        assertEquals(0, Core.starts)
        assertEquals(VpnState.Idle, VpnBus.state.value)
        assertNull(VpnBus.request.value)
    }

    @Test fun tilePreferencesResolveToFarvater() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val launch = Intent(android.service.quicksettings.TileService.ACTION_QS_TILE_PREFERENCES).setPackage(app.packageName)
        val match = app.packageManager.resolveActivity(launch, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        assertEquals(FarvaterActivity::class.java.name, match?.activityInfo?.name)
    }

    @Test fun automaticStartCannotReplaceAPendingStop() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        TunnelCoordinator.stop(app)
        val pending = VpnBus.request.value
        val node = App.prefs.lastNode!!
        App.repo.snapshots.value = mapOf(node.sourceId to SourceSnapshot(node.sourceId, null, null, emptyList(), listOf(node), 1))
        val checked = AutomaticContext.capture(ProbeNetwork(ApplicationProvider.getApplicationContext<Application>()), node, App.prefs, App.repo, NetMode.BLACK, GalsPolicy.from(App.prefs.settings))!!
        TunnelCoordinator.startAutomatic(app, checked, restart = true)
        assertNotNull(pending)
        assertSame(pending, VpnBus.request.value)
        val platform = org.robolectric.Shadows.shadowOf(app)
        assertEquals(TunnelCoordinator.ACTION_STOP, platform.nextStartedService.action)
        assertNull(platform.nextStartedService)
    }

    private fun automaticIntent(): Intent {
        val node = App.prefs.lastNode!!
        App.repo.snapshots.value = mapOf(node.sourceId to SourceSnapshot(node.sourceId, null, null, emptyList(), listOf(node), 1))
        val context = AutomaticContext.capture(ProbeNetwork(ApplicationProvider.getApplicationContext<Application>()), node, App.prefs, App.repo, NetMode.BLACK, GalsPolicy.from(App.prefs.settings))!!
        val app = ApplicationProvider.getApplicationContext<Application>()
        TunnelCoordinator.startAutomatic(app, context, restart = true)
        return org.robolectric.Shadows.shadowOf(app).nextStartedService!!
    }

    private fun failedInterface(error: RuntimeException?) {
        Core.succeeds = true
        InterfaceBuilder.failure = error
        App.prefs.vpnWasOn = true
        command(TunnelCoordinator.ACTION_START, 1)
        queue.drain()
        assertTrue("Unhandled coroutine failure: $uncaught", uncaught.isEmpty())
        val failed = VpnBus.state.value as VpnState.Failed
        assertTrue(failed.message.isNotBlank())
        assertEquals(App.prefs.lastNode, failed.node)
        assertFalse(App.prefs.vpnWasOn)
        assertNull(VpnBus.request.value)
        assertTrue(Core.stops >= 2)
        assertTrue(finishedStarts.isNotEmpty())
        val notifications = ApplicationProvider.getApplicationContext<Application>()
            .getSystemService(android.app.NotificationManager::class.java)
        assertTrue(notifications.activeNotifications.isEmpty())
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        val render = tile.javaClass.getDeclaredMethod("render", VpnState::class.java).apply { isAccessible = true }
        render.invoke(tile, failed)
        assertEquals(android.service.quicksettings.Tile.STATE_INACTIVE, tile.qsTile.state)
    }

    @Test fun androidPolicyFailureStopsBeforeEstablish() {
        Core.succeeds = true
        var reachedEstablish = false
        InterfaceBuilder.exclusionFailure = SecurityException("Package policy unavailable")
        InterfaceBuilder.beforeEstablish = { reachedEstablish = true }
        command(TunnelCoordinator.ACTION_START, 1)
        queue.drain()
        assertTrue(uncaught.isEmpty())
        assertTrue(VpnBus.state.value is VpnState.Failed)
        assertFalse(reachedEstablish)
    }

    @Test fun stopDuringFailedEstablishDoesNotReviveFailure() {
        Core.succeeds = true
        InterfaceBuilder.failure = IllegalStateException("Cannot create interface")
        InterfaceBuilder.beforeEstablish = { command(TunnelCoordinator.ACTION_STOP, 2) }
        command(TunnelCoordinator.ACTION_START, 1)
        queue.drain()
        assertTrue(uncaught.isEmpty())
        assertEquals(VpnState.Idle, VpnBus.state.value)
        assertNull(VpnBus.request.value)
        assertFalse(App.prefs.vpnWasOn)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun screenOffKeepsMonitoringAndTrafficStaysOnItsDay() = kotlinx.coroutines.test.runTest {
        var date = java.time.LocalDate.now().toEpochDay()
        val firstDay = date
        App.prefs.dayTraffic = app.farvater.vpn.data.DayTraffic(date, 10)
        TunnelCoordinator::class.java.getDeclaredField("trafficDay").apply { isAccessible = true }
            .set(service, { date })
        @Suppress("UNCHECKED_CAST")
        val screen = TunnelCoordinator::class.java.getDeclaredField("screenOn").apply { isAccessible = true }
            .get(service) as kotlinx.coroutines.flow.MutableStateFlow<Boolean>
        screen.value = false
        Bridge.reading = longArrayOf(0, 0, 0, 0)
        Probe.entered = CountDownLatch(1)
        Probe.cancelled = CountDownLatch(1)
        val traffic = service.newTraffic(service.endpoint!!)
        val monitor = backgroundScope.launch {
            service.monitorLoop(LinkParser.parse("vless://test@node.example.test:443?security=tls")!!, traffic)
        }
        try {
            testScheduler.runCurrent()
            Bridge.reading = longArrayOf(0, 500, 0, 0)
            testScheduler.advanceTimeBy(30_001)
            testScheduler.runCurrent()
            assertEquals(510L, App.prefs.trafficForDay(firstDay).bytes)
            date++
            testScheduler.advanceTimeBy(30_001)
            testScheduler.runCurrent()
            assertEquals(510L, App.prefs.trafficForDay(firstDay).bytes)
            assertEquals(0L, App.prefs.trafficForDay(date).bytes)
            assertEquals(0L, Probe.entered.count)
            screen.value = true
            testScheduler.advanceTimeBy(1_001)
            testScheduler.runCurrent()
            assertEquals(510L, App.prefs.trafficForDay(firstDay).bytes)
            assertEquals(0L, App.prefs.trafficForDay(date).bytes)
        } finally {
            monitor.cancel()
            testScheduler.runCurrent()
            Bridge.reading = null
        }
    }

    @Test
    fun stalledConnectionChecksBackupBeforeModeDetectionCompletes() = checkStalledConnection()

    @Test
    fun disablingAutoSwitchDuringRecoveryKeepsTheCurrentNode() {
        Probe.recovery = { node ->
            App.prefs.settings = App.prefs.settings.copy(autoSwitch = false)
            TestResult(node.id, 12, app.farvater.vpn.engine.TestMethod.REAL)
        }
        checkStalledConnection()
        assertFalse(App.prefs.settings.autoSwitch)
    }

    private fun checkStalledConnection() {
        val current = App.prefs.lastNode!!
        val backup = LinkParser.parse("vless://test@backup.example.test:443?security=tls")!!
        App.prefs.backupNodes = app.farvater.vpn.data.BackupNodes("ANY", listOf(backup))
        VpnBus.state.value = VpnState.Connected(current, 1)
        VpnBus.failedChecks.value = VpnBus.STALL_CHECKS
        val mode = Job()
        TunnelCoordinator::class.java.getDeclaredField("modeJob").apply { isAccessible = true }.set(service, mode)
        val failover = TunnelCoordinator::class.java.getDeclaredMethod("failover", ProxyNode::class.java)
            .apply { isAccessible = true }
        try {
            failover.invoke(service, current)
            queue.drain()
            assertTrue(mode.isActive)
            assertEquals(listOf(backup.id), Probe.tested)
            assertEquals(current, App.prefs.lastNode)
            assertEquals(0, Core.starts)
        } finally {
            mode.cancel()
        }
    }

    @Test
    fun stopPreventsQueuedStartBeforeDestroy() {
        service.onStartCommand(Intent().setAction(TunnelCoordinator.ACTION_START), 0, 1)
        service.onStartCommand(Intent().setAction(TunnelCoordinator.ACTION_STOP), 0, 2)
        queue.drain()
        assertEquals(0, Core.starts)
    }

    @Config(sdk = [28, 34])
    @Test fun tileRendersOffBeforeNativeStopFinishes() {
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(null)
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        val connected = VpnState.Connected(App.prefs.lastNode!!, 123)
        App.prefs.settings = App.prefs.settings.rename(connected.node, "Home")
        VpnBus.state.value = connected
        tile.onStartListening()
        try {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(android.service.quicksettings.Tile.STATE_ACTIVE, tile.qsTile.state)
            if (android.os.Build.VERSION.SDK_INT >= 29) assertEquals(tile.getString(R.string.state_connected), tile.qsTile.subtitle)
            command(TunnelCoordinator.ACTION_STOP, 1)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(android.service.quicksettings.Tile.STATE_INACTIVE, tile.qsTile.state)
            assertEquals(connected, VpnBus.state.value)
        } finally {
            tile.onStopListening()
        }
    }

    @Config(sdk = [28, 34])
    @Test fun secureTileWaitsForUnlockBeforeChangingVpnState() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        val platform = org.robolectric.shadow.api.Shadow.extract<TilePlatform>(tile)
        val started = org.robolectric.Shadows.shadowOf(application)
        VpnBus.state.value = VpnState.Connected(App.prefs.lastNode!!, 123)
        platform.secure = true
        platform.locked = true
        tile.onClick()
        assertTrue(platform.unlockPending)
        assertNull(started.nextStartedService)
        platform.finishUnlock()
        assertEquals(TunnelCoordinator.ACTION_STOP, started.nextStartedService?.action)
        assertFalse(platform.unlockPending)
    }

    @Config(sdk = [28, 34])
    @Test fun delayedUnlockDoesNotReverseANewerVpnState() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        val platform = org.robolectric.shadow.api.Shadow.extract<TilePlatform>(tile)
        val started = org.robolectric.Shadows.shadowOf(application)
        VpnBus.state.value = VpnState.Connected(App.prefs.lastNode!!, 123)
        platform.secure = true
        platform.locked = true
        tile.onClick()
        assertTrue(platform.unlockPending)
        VpnBus.state.value = VpnState.Idle
        platform.finishUnlock()
        assertNull(started.nextStartedService)
        assertFalse(platform.unlockPending)
    }

    @Config(sdk = [28, 34])
    @Test fun tileWithoutSavedNodeExplainsWhyItOpensApp() {
        App.prefs.clearSelection()
        VpnBus.state.value = VpnState.Idle
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        tile.onClick()
        val shadow = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
        assertNull(shadow.nextStartedService)
        assertEquals(FarvaterActivity::class.java.name, shadow.nextStartedActivity.component?.className)
        assertEquals(tile.getString(R.string.choose_node_first), org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }

    @Config(sdk = [28, 34])
    @Test fun tileWithoutVpnPermissionOpensAppWithoutStartingService() {
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(Intent())
        VpnBus.state.value = VpnState.Idle
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        tile.onClick()
        val shadow = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
        assertNull(shadow.nextStartedService)
        assertEquals(FarvaterActivity::class.java.name, shadow.nextStartedActivity.component?.className)
    }

    @Config(sdk = [28, 34])
    @Test fun delayedStopDeliveryCannotReplaceNewerTileRequest() {
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(null)
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        val shadow = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
        VpnBus.state.value = VpnState.Connected(App.prefs.lastNode!!, 123)
        tile.onClick()
        val first = shadow.nextStartedService
        tile.onClick()
        val second = shadow.nextStartedService
        assertEquals(TunnelCoordinator.ACTION_STOP, first.action)
        assertEquals(TunnelCoordinator.ACTION_START, second.action)
        service.onStartCommand(first, 0, 1)
        tile.onClick()
        val third = shadow.nextStartedService
        assertEquals(TunnelCoordinator.ACTION_STOP, third.action)
        service.onStartCommand(second, 0, 2)
        service.onStartCommand(third, 0, 3)
        queue.drain()
        assertEquals(0, Core.starts)
        assertEquals(VpnState.Idle, VpnBus.state.value)
    }

    @Config(sdk = [28, 34])
    @Test fun tileCancelsStartBeforeServiceReceivesIt() {
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(null)
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        val shadow = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
        VpnBus.state.value = VpnState.Idle
        tile.onClick()
        val start = shadow.nextStartedService
        tile.onClick()
        val stop = shadow.nextStartedService
        assertEquals(TunnelCoordinator.ACTION_START, start.action)
        assertEquals(TunnelCoordinator.ACTION_STOP, stop.action)
        service.onStartCommand(start, 0, 1)
        service.onStartCommand(stop, 0, 2)
        queue.drain()
        assertEquals(0, Core.starts)
        assertEquals(VpnState.Idle, VpnBus.state.value)
    }

    @Config(sdk = [28, 34])
    @Test fun tileCanStartAgainWhileStopIsQueued() {
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(null)
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        VpnBus.state.value = VpnState.Connected(App.prefs.lastNode!!, 123)
        tile.onClick()
        val app = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
        val stop = app.nextStartedService
        assertEquals(TunnelCoordinator.ACTION_STOP, stop.action)
        service.onStartCommand(stop, 0, 1)
        tile.onClick()
        val start = app.nextStartedService
        assertEquals(TunnelCoordinator.ACTION_START, start?.action)
        service.onStartCommand(start, 0, 2)
        queue.drain()
        assertEquals(1, Core.starts)
    }

    @Config(sdk = [28, 34])
    @Test fun tileStopStartStopStillCancelsQueuedStart() {
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(null)
        val tile = Robolectric.buildService(app.farvater.vpn.vpn.QsTileService::class.java).create().get()
        val app = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
        VpnBus.state.value = VpnState.Connected(App.prefs.lastNode!!, 123)
        tile.onClick()
        service.onStartCommand(app.nextStartedService, 0, 1)
        tile.onClick()
        val start = app.nextStartedService
        assertEquals(TunnelCoordinator.ACTION_START, start?.action)
        service.onStartCommand(start, 0, 2)
        tile.onClick()
        val stop = app.nextStartedService
        assertEquals(TunnelCoordinator.ACTION_STOP, stop?.action)
        service.onStartCommand(stop, 0, 3)
        queue.drain()
        assertEquals(0, Core.starts)
        assertEquals(VpnState.Idle, VpnBus.state.value)
    }

    @Test
    fun newStartAfterStopRunsWithoutRevivingOldStart() {
        command(TunnelCoordinator.ACTION_START, 1)
        command(TunnelCoordinator.ACTION_STOP, 2)
        command(TunnelCoordinator.ACTION_START, 3)
        queue.drain()
        assertEquals(1, Core.starts)
    }

    @Test fun startAfterStopOfConnectedNodeRestartsMonitoring() = restartStoppedConnection(false)

    @Test fun stickyDeliveryAfterExplicitStopKeepsTheTunnelStopped() = restartStoppedConnection(true)

    private fun restartStoppedConnection(fromSystem: Boolean) {
        val node = App.prefs.lastNode!!
        val pipe = android.os.ParcelFileDescriptor.createPipe()
        val monitor = Job()
        TunnelCoordinator::class.java.getDeclaredField("tun").apply { isAccessible = true }.set(service, pipe[0])
        TunnelCoordinator::class.java.getDeclaredField("monitor").apply { isAccessible = true }.set(service, monitor)
        TunnelCoordinator::class.java.getDeclaredField("engineEndpoint").apply { isAccessible = true }.set(service, service.endpoint)
        VpnBus.state.value = VpnState.Connected(node, 123)
        App.prefs.vpnWasOn = true
        try {
            command(TunnelCoordinator.ACTION_START, 1)
            queue.drain()
            assertEquals(0, Core.starts)
            assertTrue(monitor.isActive)
            command(TunnelCoordinator.ACTION_STOP, 2)
            assertFalse(monitor.isActive)
            if (fromSystem) service.onStartCommand(null, 0, 3)
            else command(TunnelCoordinator.ACTION_START, 3)
            queue.drain()
            assertEquals(if (fromSystem) 0 else 1, Core.starts)
            if (fromSystem) assertFalse(App.prefs.vpnWasOn)
            assertFalse(VpnBus.state.value is VpnState.Connected)
        } finally {
            monitor.cancel()
            pipe.forEach { runCatching { it.close() } }
        }
    }

    @Test
    fun stopStartStopCancelsEveryQueuedGeneration() {
        command(TunnelCoordinator.ACTION_START, 1)
        command(TunnelCoordinator.ACTION_STOP, 2)
        command(TunnelCoordinator.ACTION_START, 3)
        command(TunnelCoordinator.ACTION_STOP, 4)
        queue.drain()
        assertEquals(0, Core.starts)
        command(TunnelCoordinator.ACTION_START, 5)
        queue.drain()
        assertEquals(1, Core.starts)
    }

    @Test
    fun stopAlsoCancelsQueuedSystemRestartAndItsModeCheck() {
        service.onStartCommand(null, 0, 1)
        command(TunnelCoordinator.ACTION_STOP, 2)
        queue.drain()
        assertEquals(0, Core.starts)
        val modeJob = TunnelCoordinator::class.java.getDeclaredField("modeJob").apply { isAccessible = true }
        assertNull(modeJob.get(service))
    }

    @Test
    fun acceptingStartDoesNotWaitForRunningConnectionLock() {
        val locked = CountDownLatch(1)
        val accepted = CountDownLatch(1)
        val acceptedWhileLocked = AtomicBoolean(false)
        val worker = thread {
            synchronized(service) {
                locked.countDown()
                acceptedWhileLocked.set(accepted.await(5, TimeUnit.SECONDS))
            }
        }
        try {
            assertTrue(locked.await(5, TimeUnit.SECONDS))
            command(TunnelCoordinator.ACTION_START, 1)
        } finally {
            accepted.countDown()
            worker.join(6000)
        }
        assertFalse(worker.isAlive)
        assertTrue(acceptedWhileLocked.get())
    }

    @Test
    fun acceptingStopDoesNotWaitForRunningConnectionLock() {
        val locked = CountDownLatch(1)
        val accepted = CountDownLatch(1)
        val acceptedWhileLocked = AtomicBoolean(false)
        val worker = thread {
            synchronized(service) {
                locked.countDown()
                acceptedWhileLocked.set(accepted.await(2, TimeUnit.SECONDS))
            }
        }
        try {
            assertTrue(locked.await(5, TimeUnit.SECONDS))
            command(TunnelCoordinator.ACTION_STOP, 1)
        } finally {
            accepted.countDown()
            worker.join(6000)
        }
        assertFalse(worker.isAlive)
        assertTrue(acceptedWhileLocked.get())
    }

    @Test
    fun staleAutomaticSwitchCannotReplaceCurrentConnection() {
        val old = App.prefs.lastNode!!
        val manual = old.copy(id = "manual", name = "manual")
        val candidate = old.copy(id = "candidate", name = "candidate")
        App.prefs.selectNode(manual)
        VpnBus.state.value = VpnState.Connected(manual, 123)
        val method = TunnelCoordinator::class.java.declaredMethods.single { it.name == "startVpn" }
        method.isAccessible = true
        val args = if (method.parameterCount == 3) arrayOf(candidate, true, old) else arrayOf(candidate, true, old, 0L)
        method.invoke(service, *args)
        assertEquals(0, Core.starts)
        assertEquals(manual, App.prefs.lastNode)
        assertEquals(manual, (VpnBus.state.value as VpnState.Connected).node)
    }

    @Test
    fun manualSelectionDuringAutomaticEligibilityWins() {
        val old = App.prefs.lastNode!!
        val manual = old.copy(id = "manual", name = "manual")
        val candidate = old.copy(id = "candidate", name = "candidate")
        VpnBus.state.value = VpnState.Connected(old, 123)
        Selection.beforeEligibility = { App.prefs.selectNode(manual) }
        val method = TunnelCoordinator::class.java.declaredMethods.single { it.name == "startVpn" }.apply { isAccessible = true }
        method.invoke(service, candidate, true, old, 0L)
        assertEquals("Автоматический переход затёр ручной выбор", manual, App.prefs.lastNode)
        assertEquals(0, Core.starts)
        Selection.beforeEligibility = null
        command(TunnelCoordinator.ACTION_START, 1)
        queue.drain()
        assertEquals(manual, (VpnBus.state.value as VpnState.Failed).node)
    }

    @Test
    fun cancellingMonitorAlsoCancelsInFlightProbe() = runBlocking {
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        TunnelCoordinator::class.java.getDeclaredField("scope").apply { isAccessible = true }.set(service, scope)
        Probe.entered = CountDownLatch(1)
        Probe.cancelled = CountDownLatch(1)
        val traffic = service.newTraffic(requireNotNull(service.endpoint))
        val monitor = scope.launch { service.monitorLoop(App.prefs.lastNode!!, traffic) }
        try {
            assertTrue(Probe.entered.await(8, TimeUnit.SECONDS))
            monitor.cancel()
            assertTrue("Проба пережила отмену монитора", Probe.cancelled.await(2, TimeUnit.SECONDS))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun staleRevocationCleanupDoesNotStopNewerCore() {
        command(TunnelCoordinator.ACTION_START, 1)
        queue.drain()
        service.onRevoke()
        command(TunnelCoordinator.ACTION_START, 2)
        queue.runLast()
        val stops = Core.stops
        queue.drain()
        assertEquals(stops, Core.stops)
    }

    @Test
    fun failedStartCleanupCannotStopNewRequest() {
        val cleaning = CountDownLatch(1)
        val release = CountDownLatch(1)
        val stoppedBeforeNewStart = AtomicBoolean(true)
        Core.onStop = {
            if (Core.stops == 2) {
                cleaning.countDown()
                check(release.await(5, TimeUnit.SECONDS))
            }
        }
        Core.onStart = {
            if (Core.starts == 2) stoppedBeforeNewStart.set(finishedStarts.isNotEmpty())
        }
        command(TunnelCoordinator.ACTION_START, 1)
        val worker = thread { queue.drain() }
        try {
            assertTrue(cleaning.await(5, TimeUnit.SECONDS))
            command(TunnelCoordinator.ACTION_START, 2)
        } finally {
            release.countDown()
            worker.join(6000)
        }
        assertFalse(worker.isAlive)
        assertEquals(2, Core.starts)
        assertFalse(stoppedBeforeNewStart.get())
    }

    @Test fun stopReturnsWhileNativeStartIsBlocked() = blockedNativeStart { command(TunnelCoordinator.ACTION_STOP, 2) }
    @Test fun revokeReturnsWhileNativeStartIsBlocked() = blockedNativeStart { service.onRevoke() }
    @Test fun destroyReturnsWhileNativeStartIsBlocked() = blockedNativeStart { service.onDestroy() }

    private fun blockedNativeStart(cancel: () -> Unit) {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val accepted = CountDownLatch(1)
        val returnedBeforeCore = AtomicBoolean(false)
        Core.onStart = {
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
        }
        command(TunnelCoordinator.ACTION_START, 1)
        val worker = thread { queue.drain() }
        val timer = thread {
            check(entered.await(5, TimeUnit.SECONDS))
            returnedBeforeCore.set(accepted.await(2, TimeUnit.SECONDS))
            release.countDown()
        }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            cancel()
            accepted.countDown()
        } finally {
            timer.join(6000)
            release.countDown()
            worker.join(6000)
        }
        assertTrue(returnedBeforeCore.get())
        assertFalse(worker.isAlive)
        assertEquals(VpnState.Idle, VpnBus.state.value)
        assertFalse(App.prefs.vpnWasOn)
    }

    private fun command(action: String, id: Int) = service.onStartCommand(Intent().setAction(action), 0, id)

    @Test
    fun destroyCancelsQueuedStart() {
        service.onStartCommand(Intent().setAction(TunnelCoordinator.ACTION_START), 0, 1)
        service.onDestroy()
        queue.drain()
        assertEquals(0, Core.starts)
        assertNull(VpnBus.request.value)
        assertFalse(scope.coroutineContext[kotlinx.coroutines.Job]!!.isActive)
    }

    private class QueueDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { synchronized(tasks) { tasks.add(block) } }
        fun drain() { while (true) (synchronized(tasks) { tasks.pollFirst() } ?: return).run() }
        fun runLast() { synchronized(tasks) { tasks.pollLast() }?.run() }
    }

    @Implements(android.net.VpnService.Builder::class)
    class InterfaceBuilder {
        @org.robolectric.annotation.RealObject lateinit var real: android.net.VpnService.Builder
        @Implementation
        fun addAddress(address: String, prefix: Int): android.net.VpnService.Builder = real
        @Implementation
        fun addRoute(address: String, prefix: Int): android.net.VpnService.Builder = real
        @Implementation
        fun addDnsServer(address: String): android.net.VpnService.Builder = real
        @Implementation
        fun addDisallowedApplication(packageName: String): android.net.VpnService.Builder {
            exclusionFailure?.let { throw it }
            return real
        }
        @Implementation
        fun establish(): android.os.ParcelFileDescriptor? {
            beforeEstablish?.invoke()
            failure?.let { throw it }
            return null
        }
        companion object {
            var failure: RuntimeException? = null
            var beforeEstablish: (() -> Unit)? = null
            var exclusionFailure: RuntimeException? = null
        }
    }

    @Implements(value = android.service.quicksettings.TileService::class, minSdk = 24)
    class TilePlatform {
        @org.robolectric.annotation.RealObject
        lateinit var real: android.service.quicksettings.TileService
        private val tile by lazy {
            org.robolectric.shadow.api.Shadow.newInstanceOf(android.service.quicksettings.Tile::class.java)
        }
        var secure = false
        var locked = false
        private var pendingUnlock: Runnable? = null
        val unlockPending: Boolean get() = pendingUnlock != null

        @Implementation
        fun getQsTile(): android.service.quicksettings.Tile = tile

        @Implementation
        fun isSecure(): Boolean = secure

        @Implementation
        fun isLocked(): Boolean = locked

        @Implementation
        fun unlockAndRun(action: Runnable) { pendingUnlock = action }

        fun finishUnlock() {
            locked = false
            val action = pendingUnlock
            pendingUnlock = null
            action?.run()
        }

        @Implementation
        fun startActivityAndCollapse(intent: Intent) {
            real.startActivity(intent)
        }

        @Implementation(minSdk = 34)
        fun startActivityAndCollapse(intent: android.app.PendingIntent) {
            intent.send()
        }
    }

    @Implements(value = app.farvater.vpn.data.Prefs::class, isInAndroidSdk = false)
    class Selection {
        @org.robolectric.annotation.RealObject lateinit var real: app.farvater.vpn.data.Prefs
        @Implementation
        fun allowedForAuto(node: ProxyNode): Boolean {
            beforeEligibility?.invoke()
            return org.robolectric.shadow.api.Shadow.directlyOn(
                real, app.farvater.vpn.data.Prefs::class.java, "allowedForAuto",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(ProxyNode::class.java, node),
            )
        }
        companion object { var beforeEligibility: (() -> Unit)? = null }
    }

    @Implements(value = XrayEngine::class, isInAndroidSdk = false)
    class Core {
        @Implementation(methodName = "start-IoAF18A")
        fun start(config: String): Result<Unit> {
            starts++
            onStart?.invoke()
            return if (succeeds) Result.success(Unit) else Result.failure(IllegalStateException("test core must not start"))
        }

        @Implementation
        fun stop() {
            stops++
            onStop?.invoke()
        }

        companion object {
            var succeeds = false
            var starts = 0
            var stops = 0
            var onStart: (() -> Unit)? = null
            var onStop: (() -> Unit)? = null
        }
    }

    @Implements(value = TunBridge::class, isInAndroidSdk = false)
    class Bridge {
        @Implementation
        fun stop() = Unit

        @Implementation
        fun stats(): LongArray? = reading

        companion object { var reading: LongArray? = null }
    }

    @Implements(value = NodeTester::class, isInAndroidSdk = false)
    class Probe {
        @Implementation
        fun testRecovery(node: ProxyNode, url: String, profile: app.farvater.vpn.core.model.NodeProfile?): TestResult = test(node, url)

        @Implementation
        fun test(node: ProxyNode, url: String): TestResult {
            tested += node.id
            recovery?.let { return it(node) }
            return TestResult(node.id, -1, app.farvater.vpn.engine.TestMethod.REAL)
        }

        @Implementation
        fun measureLiveLatency(node: ProxyNode, url: String, continuation: Continuation<TestResult>): Any? {
            val suspended: suspend () -> TestResult = {
                entered.countDown()
                try {
                    awaitCancellation()
                } finally {
                    cancelled.countDown()
                }
            }
            return suspended.startCoroutineUninterceptedOrReturn(continuation)
        }

        companion object {
            var recovery: ((ProxyNode) -> TestResult)? = null
            val tested = mutableListOf<String>()
            lateinit var entered: CountDownLatch
            lateinit var cancelled: CountDownLatch
        }
    }
}
