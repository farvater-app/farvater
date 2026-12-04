package app.farvater.vpn

import app.farvater.vpn.engine.VpnExclusivity
import org.junit.Assert.*
import org.junit.Test

class VpnExclusivityTest {
    private val uid = 10123

    @Test fun ownNetworkIsNotAForeignVpn() {
        assertTrue(VpnExclusivity.isOwn(uid, uid, ownTunnelActive = false))
    }

    @Test fun foreignNetworkIsDetected() {
        assertFalse(VpnExclusivity.isOwn(uid + 1, uid, ownTunnelActive = false))
    }

    @Test fun unknownOwnerIsTreatedAsForeign() {
        assertFalse(VpnExclusivity.isOwn(null, uid, ownTunnelActive = false))
    }

    @Test fun activeOwnTunnelCoversEveryVpnNetwork() {
        assertTrue(VpnExclusivity.isOwn(uid + 1, uid, ownTunnelActive = true))
        assertTrue(VpnExclusivity.isOwn(null, uid, ownTunnelActive = true))
    }
}
