package app.farvater.vpn.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import androidx.core.content.getSystemService

object VpnExclusivity {
    fun activeVpn(context: Context, ownSession: Boolean = false): Boolean {
        val manager = context.getSystemService<ConnectivityManager>() ?: return false
        val networks = runCatching { manager.allNetworks }.getOrNull() ?: return false
        return networks.any { network ->
            val caps = manager.getNetworkCapabilities(network) ?: return@any false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                conflicts(ownSession, if (Build.VERSION.SDK_INT >= 30) caps.ownerUid else null, Process.myUid())
        }
    }

    internal fun conflicts(ownSession: Boolean, ownerUid: Int?, appUid: Int): Boolean =
        !ownSession || (ownerUid != null && ownerUid != appUid)
}
