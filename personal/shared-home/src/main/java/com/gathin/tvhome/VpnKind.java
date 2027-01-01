package com.gathin.tvhome;

import android.net.LinkAddress;
import android.net.LinkProperties;

/**
 * Names the VPN that is up by its tunnel address; Android hides the owning app from other apps.
 * Tailscale always uses 100.64.0.0/10 and fd7a:115c:a1e0::/48. AdGuard uses 172.18.11.x by default.
 */
final class VpnKind {
    static final int OTHER = 0, ADGUARD = 1, TAILSCALE = 2;

    static final MainActivity.VpnFace[] FACES = {
            new MainActivity.VpnFace("", R.string.vpn, R.drawable.ic_lock, VpnBadge.GREEN),
            new MainActivity.VpnFace("com.adguard.android", R.string.vpn_adguard_on, R.drawable.ic_vpn_adguard,
                    VpnBadge.GREEN),
            new MainActivity.VpnFace("com.tailscale.ipn", R.string.vpn_tailscale_on, R.drawable.ic_vpn_tailscale,
                    0xFF3F8CFF)};
    /** The same while that app is still connecting. */
    static final MainActivity.VpnFace[] STARTING = {FACES[OTHER],
            new MainActivity.VpnFace("com.adguard.android", R.string.vpn_adguard_starting, R.drawable.ic_vpn_adguard,
                    VpnBadge.GREEN),
            new MainActivity.VpnFace("com.tailscale.ipn", R.string.vpn_tailscale_starting, R.drawable.ic_vpn_tailscale,
                    0xFF3F8CFF)};

    private VpnKind() {}

    static int of(LinkProperties link) {
        if (link == null) return OTHER;
        for (LinkAddress address : link.getLinkAddresses()) {
            int kind = of(address.getAddress().getAddress());
            if (kind != OTHER) return kind;
        }
        return OTHER;
    }

    static int of(byte[] a) {
        if (a.length == 4) {
            if ((a[0] & 0xFF) == 100 && (a[1] & 0xC0) == 64) return TAILSCALE;
            if ((a[0] & 0xFF) == 172 && a[1] == 18 && a[2] == 11) return ADGUARD;
        } else if (a.length == 16 && (a[0] & 0xFF) == 0xFD && a[1] == 0x7A && a[2] == 0x11 && a[3] == 0x5C
                && (a[4] & 0xFF) == 0xA1 && (a[5] & 0xFF) == 0xE0) return TAILSCALE;
        return OTHER;
    }
}
