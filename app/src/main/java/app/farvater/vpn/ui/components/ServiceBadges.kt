package app.farvater.vpn.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.farvater.vpn.R
import app.farvater.vpn.data.ServiceCheck
import app.farvater.vpn.data.ServiceChecks
import app.farvater.vpn.data.ServiceReason
import app.farvater.vpn.data.ServiceTarget
import app.farvater.vpn.data.ServiceVerdict
import app.farvater.vpn.ui.screens.serviceName
import app.farvater.vpn.ui.theme.Ios
import app.farvater.vpn.ui.theme.IosType

@Composable
fun ServiceBadges(nodeId: String, mode: String, targets: List<ServiceTarget>, checks: Map<String, ServiceCheck>, now: Long) {
    val fresh = targets.mapNotNull { target ->
        checks[ServiceChecks.key(mode, nodeId, target)]?.takeIf { ServiceChecks.fresh(it, now) }?.let { target to it }
    }
    if (fresh.isEmpty()) return
    val style = IosType.caption1
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val names = targets.map { serviceName(it.kind) }
    val cell = androidx.compose.runtime.remember(names, style, measurer) {
        val sizes = names.flatMap { name ->
            listOf("✓", "✗", "?").map { mark -> measurer.measure("$name $mark", style, softWrap = false).size }
        }
        androidx.compose.ui.unit.IntSize(sizes.maxOf { it.width }, sizes.maxOf { it.height })
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
        val width = with(density) { cell.width.toDp() }.coerceAtMost(maxWidth)
        val minHeight = with(density) { cell.height.toDp() }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            fresh.forEach { (target, check) ->
                val symbol = when (check.verdict) {
                    ServiceVerdict.RESPONDED -> "✓"
                    ServiceVerdict.REJECTED -> "✗"
                    ServiceVerdict.UNKNOWN -> "?"
                }
                val description = serviceDescription(target, check)
                Text("${serviceName(target.kind)} $symbol", style = style, color = Ios.colors.label,
                    modifier = Modifier.width(width).heightIn(min = minHeight).clearAndSetSemantics { contentDescription = description })
            }
        }
    }
}

@Composable
fun ServiceCheckDetails(nodeId: String, mode: String, targets: List<ServiceTarget>, checks: Map<String, ServiceCheck>, now: Long) {
    val fresh = targets.mapNotNull { target ->
        checks[ServiceChecks.key(mode, nodeId, target)]?.takeIf { ServiceChecks.fresh(it, now) }?.let { target to it }
    }
    if (fresh.isEmpty()) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.services_details), style = IosType.headline, color = Ios.colors.label, modifier = Modifier.fillMaxWidth())
        fresh.forEach { (target, check) ->
            Text(serviceDescription(target, check), style = IosType.subheadline, color = Ios.colors.label, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun serviceDescription(target: ServiceTarget, check: ServiceCheck): String {
    val resource = if (check.verdict == ServiceVerdict.RESPONDED) R.string.services_responded else when (check.reason) {
        ServiceReason.REGION -> if (check.verdict == ServiceVerdict.REJECTED) R.string.service_reason_region else R.string.services_unknown
        ServiceReason.CHALLENGE -> R.string.service_reason_challenge
        ServiceReason.HTTP_ERROR -> R.string.service_reason_http
        ServiceReason.UNEXPECTED -> R.string.service_reason_unexpected
        ServiceReason.NETWORK -> R.string.service_reason_network
        ServiceReason.INCOMPLETE, ServiceReason.BUSY -> R.string.service_reason_incomplete
        ServiceReason.CORE -> R.string.service_reason_core
        ServiceReason.TIMEOUT -> R.string.service_reason_timeout
        ServiceReason.TLS -> R.string.service_reason_tls
        else -> if (check.verdict == ServiceVerdict.REJECTED) R.string.services_rejected else R.string.services_unknown
    }
    return stringResource(resource, serviceName(target.kind))
}
