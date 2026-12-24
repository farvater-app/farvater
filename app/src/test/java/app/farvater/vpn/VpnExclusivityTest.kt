package app.farvater.vpn

import app.farvater.vpn.engine.VpnExclusivity
import org.junit.Assert.*
import org.junit.Test

class VpnExclusivityTest {
    @Test fun allowOnlyAnExistingAuthorizedSession() {
        assertFalse(VpnExclusivity.conflicts(true, 101, 101))
        assertTrue(VpnExclusivity.conflicts(true, 102, 101))
        assertTrue(VpnExclusivity.conflicts(true, -1, 101))
        assertTrue(VpnExclusivity.conflicts(false, 101, 101))
    }

    @Test fun beforeApi30RequireAnExistingAuthorizedSessionWithoutOwnerUid() {
        assertFalse(VpnExclusivity.conflicts(true, null, 101))
        assertTrue(VpnExclusivity.conflicts(false, null, 101))
    }
}
