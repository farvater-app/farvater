package app.farvater.vpn.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import androidx.core.content.getSystemService

object VpnExclusivity {
    fun activeVpn(context: Context, ownTunnelActive: Boolean = false): Boolean =
        foreignOwner(context, ownTunnelActive) != null

    fun foreignOwner(context: Context, ownTunnelActive: Boolean = false): String? {
        val manager = context.getSystemService<ConnectivityManager>() ?: return null
        val networks = runCatching { manager.allNetworks }.getOrNull() ?: return null
        val uid = Process.myUid()
        networks.forEach { network ->
            val capabilities = manager.getNetworkCapabilities(network) ?: return@forEach
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@forEach
            val owner = ownerUid(capabilities)
            if (isOwn(owner, uid, ownTunnelActive)) return@forEach
            return ownerPackage(owner, context)
        }
        return null
    }

    internal fun ownerUid(capabilities: NetworkCapabilities): Int? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) capabilities.ownerUid else null

    internal fun isOwn(ownerUid: Int?, uid: Int, ownTunnelActive: Boolean): Boolean {
        if (ownTunnelActive) return true
        return ownerUid != null && ownerUid == uid
    }

    private fun ownerPackage(ownerUid: Int?, context: Context): String {
        if (ownerUid == null) return context.packageName
        val packages = runCatching { context.packageManager.getPackagesForUid(ownerUid) }.getOrNull()
        return packages?.firstOrNull() ?: context.packageName
    }

    internal fun isVpn(manager: ConnectivityManager, network: Network): Boolean =
        manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
}
