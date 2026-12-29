package app.farvater.vpn.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.farvater.vpn.R
import app.farvater.vpn.core.model.NetMode
import app.farvater.vpn.core.model.NetModeChoice
import app.farvater.vpn.engine.BlockSignal
import app.farvater.vpn.engine.NetworkAssessment
import app.farvater.vpn.engine.RouteState
import app.farvater.vpn.ui.formatAgo
import app.farvater.vpn.ui.ios.IosSheet
import app.farvater.vpn.ui.theme.Ios
import app.farvater.vpn.ui.theme.IosType
import app.farvater.vpn.vpn.VpnState
import kotlinx.coroutines.delay

@Composable
internal fun NetworkStatus(choice: NetModeChoice, assessment: NetworkAssessment, detecting: Boolean, vpn: VpnState? = null, onRecheck: () -> Unit) {
    var showDetails by remember { mutableStateOf(false) }
    val title = stringResource(R.string.network_status_details)
    val summary = networkSummary(choice, assessment, detecting, vpn = vpn)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(onClickLabel = title, role = Role.Button) { showDetails = true }
            .padding(horizontal = 22.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(summary, modifier = Modifier.weight(1f), style = IosType.footnote, color = Ios.colors.secondaryLabel)
        Icon(Icons.Rounded.Info, null, modifier = Modifier.padding(start = 8.dp).size(18.dp), tint = Ios.colors.secondaryLabel)
    }
    if (showDetails) {
        val details = networkSummary(choice, assessment, detecting, details = true, vpn = vpn)
        NetworkDetailsSheet(details, assessment.route, vpn,
            onRecheck.takeIf { choice == NetModeChoice.AUTO && !detecting }) { showDetails = false }
    }
}

@Composable
private fun ownVpnSummary(vpn: VpnState?): String? = when (vpn) {
    VpnState.Idle, is VpnState.Failed -> stringResource(R.string.network_own_vpn_idle)
    is VpnState.Connected -> stringResource(R.string.network_own_vpn_connected)
    is VpnState.Connecting -> stringResource(R.string.network_own_vpn_connecting)
    null -> null
}

@Composable
internal fun NetworkDetailsSheet(summary: String, route: RouteState, vpn: VpnState?, onRecheck: (() -> Unit)? = null, onClose: () -> Unit) {
    IosSheet(stringResource(R.string.network_status_details), onClose) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp)) {
            if (route != RouteState.VPN) ownVpnSummary(vpn)?.let {
                Text(it, style = IosType.headline, color = Ios.colors.label, modifier = Modifier.padding(bottom = 12.dp))
            }
            Text(summary, style = IosType.headline, color = Ios.colors.label)
            if (route == RouteState.ONLINE && onRecheck != null && (vpn == null || vpn is VpnState.Idle || vpn is VpnState.Failed)) {
                TextButton(onClick = onRecheck) { Text(stringResource(R.string.mode_recheck)) }
            }
            Text(stringResource(R.string.network_status_explanation), style = IosType.footnote,
                color = Ios.colors.secondaryLabel, modifier = Modifier.padding(top = 16.dp, bottom = 16.dp))
        }
    }
}

@Composable
internal fun networkSummary(
    choice: NetModeChoice, value: NetworkAssessment, detecting: Boolean, details: Boolean = false, vpn: VpnState? = null,
): String {
    val unavailable = when (value.route) {
        RouteState.OFFLINE -> stringResource(R.string.mode_no_network)
        RouteState.BLOCKED -> stringResource(R.string.mode_blocked)
        RouteState.PORTAL -> stringResource(R.string.mode_portal)
        RouteState.UNKNOWN -> stringResource(R.string.mode_unavailable) +
            if (detecting) "\n" + stringResource(R.string.network_waiting_for_route) else ""
        RouteState.VPN -> listOfNotNull(stringResource(R.string.network_system_vpn), ownVpnSummary(vpn)).joinToString(" · ") +
            "\n" + stringResource(R.string.mode_vpn)
        RouteState.ONLINE -> null
    }
    if (choice != NetModeChoice.AUTO) {
        val mode = stringResource(if (choice == NetModeChoice.WHITE) R.string.mode_white else R.string.mode_black)
        val manual = stringResource(R.string.mode_manual, mode)
        return if (unavailable == null) manual else manual + "\n" + unavailable
    }
    if (unavailable == null && detecting) return stringResource(R.string.network_detecting)
    if (value.mode == null || value.checkedAt <= 0) {
        if (unavailable != null) return unavailable
        if (value.checkedAt <= 0) return stringResource(R.string.mode_unavailable)
        val message = stringResource(R.string.mode_ambiguous)
        if (!details) return message
        val reason = stringResource(when (value.reason) {
            BlockSignal.UNREACHABLE -> R.string.mode_unreachable
            BlockSignal.MIXED -> R.string.mode_mixed
            BlockSignal.DNS_FAILURE -> R.string.mode_dns
            BlockSignal.TLS_FAILURE -> R.string.node_test_tls
            BlockSignal.HTTP_UNAVAILABLE -> R.string.mode_http
            BlockSignal.INCOMPLETE -> R.string.mode_short
            else -> R.string.node_test_incomplete
        })
        val past = value.previousMode?.let {
            val label = stringResource(if (it == NetMode.WHITE) R.string.mode_white else R.string.mode_black)
            stringResource(R.string.mode_stale, label, formatAgo(value.previousAt, System.currentTimeMillis()))
        }
        return listOfNotNull(message, reason, past).joinToString("\n")
    }
    var now by remember(value) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(value) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    val white = value.mode == NetMode.WHITE
    val label = stringResource(if (white) R.string.mode_white else R.string.mode_black)
    if (now < value.checkedAt) return unavailable ?: stringResource(R.string.mode_unavailable)
    val ago = formatAgo(value.checkedAt, now)
    if (unavailable != null) return unavailable + "\n" + stringResource(R.string.mode_stale, label, ago)
    if (!value.fresh(now)) return stringResource(R.string.mode_unavailable) + "\n" + stringResource(R.string.mode_stale, label, ago)
    val current = stringResource(R.string.mode_probable, label, ago)
    if (!details) return current
    return current + "\n" + stringResource(if (white) R.string.mode_evidence_white else R.string.mode_evidence_black)
}
