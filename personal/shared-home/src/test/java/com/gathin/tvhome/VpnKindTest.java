package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import java.net.InetAddress;
import org.junit.Test;

public class VpnKindTest {
    private static int kind(String address) throws Exception {
        return VpnKind.of(InetAddress.getByName(address).getAddress());
    }

    @Test public void tailscaleRanges() throws Exception {
        assertEquals(VpnKind.TAILSCALE, kind("100.64.0.1"));
        assertEquals(VpnKind.TAILSCALE, kind("100.127.255.254"));
        assertEquals(VpnKind.TAILSCALE, kind("fd7a:115c:a1e0::1"));
        assertEquals(VpnKind.OTHER, kind("100.63.255.255"));
        assertEquals(VpnKind.OTHER, kind("100.128.0.1"));
    }

    @Test public void adguardDefaultRange() throws Exception {
        assertEquals(VpnKind.ADGUARD, kind("172.18.11.218"));
        assertEquals(VpnKind.OTHER, kind("172.18.12.1"));
    }

    @Test public void anythingElseIsAPlainVpn() throws Exception {
        assertEquals(VpnKind.OTHER, kind("10.8.0.2"));
        assertEquals(VpnKind.OTHER, kind("fd00::2"));
    }

    @Test public void eachAppHasItsOwnFace() {
        assertEquals("com.adguard.android", VpnKind.FACES[VpnKind.ADGUARD].app);
        assertEquals("com.tailscale.ipn", VpnKind.FACES[VpnKind.TAILSCALE].app);
        assertEquals("", VpnKind.FACES[VpnKind.OTHER].app);
    }
}
