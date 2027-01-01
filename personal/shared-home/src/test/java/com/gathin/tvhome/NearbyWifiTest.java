package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class NearbyWifiTest {
    @Test public void oneLinePerNameWithTheNetworkInUseFirst() {
        List<NearbyWifi> list = NearbyWifi.merge(Arrays.asList(
                new NearbyWifi("far", "2.4G", -85, true, false), new NearbyWifi("home", "5G", -70, true, true),
                new NearbyWifi("near", "2.4G", -40, false, false), new NearbyWifi("home", "2.4G", -50, true, true)));
        assertEquals(3, list.size());
        assertEquals("home", list.get(0).name);
        assertTrue(list.get(0).inUse);
        assertEquals(-50, list.get(0).level);
        assertEquals("2.4G\u2009/\u20095G", list.get(0).bands);
        assertEquals("near", list.get(1).name);
        assertFalse(list.get(1).locked);
        assertEquals(0, list.get(2).arcs());
    }

    @Test public void bandsFollowTheFrequency() {
        assertEquals("2.4G", NearbyWifi.band(2437));
        assertEquals("5G", NearbyWifi.band(5180));
        assertEquals("6G", NearbyWifi.band(5955));
    }
}
