package app.farvater.vpn.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.farvater.vpn.R
import app.farvater.vpn.core.model.NetMode
import app.farvater.vpn.core.model.NetModeChoice
import app.farvater.vpn.engine.NetworkAssessment
import app.farvater.vpn.engine.RouteState
import app.farvater.vpn.ui.formatAgo
import app.farvater.vpn.ui.theme.Ios
import app.farvater.vpn.ui.theme.IosType
import kotlinx.coroutines.delay

@Composable
internal fun NetworkStatus(choice: NetModeChoice, assessment: NetworkAssessment, detecting: Boolean) {
    Text(
        networkSummary(choice, assessment, detecting),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp),
        style = IosType.footnote, color = Ios.colors.secondaryLabel,
    )
}

@Composable
internal fun networkSummary(
    choice: NetModeChoice, value: NetworkAssessment, detecting: Boolean, details: Boolean = false,
): String {
    val unavailable = when (value.route) {
        RouteState.OFFLINE -> R.string.mode_no_network
        RouteState.BLOCKED -> R.string.mode_blocked
        RouteState.PORTAL -> R.string.mode_portal
        RouteState.VPN -> R.string.mode_vpn
        else -> null
    }
    if (choice != NetModeChoice.AUTO) {
        val mode = stringResource(if (choice == NetModeChoice.WHITE) R.string.mode_white else R.string.mode_black)
        val manual = stringResource(R.string.mode_manual, mode)
        return if (unavailable == null) manual else manual + "\n" + stringResource(unavailable)
    }
    if (unavailable != null && (value.route != RouteState.VPN || value.mode == null || value.checkedAt <= 0)) {
        return stringResource(unavailable)
    }
    if (detecting) return stringResource(R.string.network_detecting)
    if (value.mode == null || value.checkedAt <= 0) {
        return stringResource(if (value.checkedAt > 0) R.string.mode_ambiguous else R.string.mode_unavailable)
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
    if (now < value.checkedAt) return stringResource(R.string.mode_unavailable)
    val ago = formatAgo(value.checkedAt, now)
    if (value.route == RouteState.VPN) return stringResource(R.string.mode_vpn) + "\n" + stringResource(R.string.mode_stale, label, ago)
    if (!value.fresh(now)) return stringResource(R.string.mode_stale, label, ago)
    val current = stringResource(R.string.mode_probable, label, ago)
    if (!details) return current
    return current + "\n" + stringResource(if (white) R.string.mode_evidence_white else R.string.mode_evidence_black)
}
