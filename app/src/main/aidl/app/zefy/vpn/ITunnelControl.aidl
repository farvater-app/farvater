package app.zefy.vpn;

import android.content.Intent;
import app.zefy.vpn.IVpnEndpoint;

oneway interface ITunnelControl {
    void command(IVpnEndpoint endpoint, in Intent intent, int startId);
    void ended(IVpnEndpoint endpoint, boolean revoked);
}
