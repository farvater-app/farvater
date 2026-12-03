package app.farvater.vpn.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.getSystemService

object VpnExclusivity {
    fun activeVpn(context: Context): Boolean {
        val manager = context.getSystemService<ConnectivityManager>() ?: return false
        val networks = runCatching { manager.allNetworks }.getOrNull() ?: return false
        return networks.any { network -> isVpn(manager, network) }
    }

    internal fun isVpn(manager: ConnectivityManager, network: Network): Boolean =
        manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
}
