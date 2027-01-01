package com.gathin.tvhome;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The networks the TV hears, the one in use first and then the strongest; one line per name. */
final class NearbyWifi {
    final String name, bands;
    final int level;
    final boolean locked, inUse;

    NearbyWifi(String name, String bands, int level, boolean locked, boolean inUse) {
        this.name = name;
        this.bands = bands;
        this.level = level;
        this.locked = locked;
        this.inUse = inUse;
    }

    /** 0 to 3 arcs. */
    int arcs() { return level >= -60 ? 3 : level >= -70 ? 2 : level >= -80 ? 1 : 0; }

    /** Asks for a new scan; Android limits how often, and the answer comes as SCAN_RESULTS_AVAILABLE_ACTION. */
    @SuppressWarnings("deprecation")
    static void scan(Context context) {
        try { context.getApplicationContext().getSystemService(WifiManager.class).startScan(); }
        catch (RuntimeException refused) { /* the last results stay */ }
    }

    @SuppressLint("MissingPermission")   // without location access Android answers with an empty list
    @SuppressWarnings("deprecation")
    static List<NearbyWifi> list(Context context) {
        WifiManager wifi = context.getApplicationContext().getSystemService(WifiManager.class);
        List<ScanResult> heard;
        try { heard = wifi.getScanResults(); }
        catch (SecurityException noAccess) { heard = new ArrayList<>(); }
        String now = wifi.getConnectionInfo() == null ? "" : String.valueOf(wifi.getConnectionInfo().getSSID()).replaceAll("^\"|\"$", "");
        List<NearbyWifi> each = new ArrayList<>();
        for (ScanResult one : heard) {
            if (one.SSID == null || one.SSID.isEmpty()) continue;   // a hidden network has no name to show
            boolean open = !one.capabilities.contains("PSK") && !one.capabilities.contains("SAE")
                    && !one.capabilities.contains("EAP") && !one.capabilities.contains("WEP");
            each.add(new NearbyWifi(one.SSID, band(one.frequency), one.level, !open, one.SSID.equals(now)));
        }
        return merge(each);
    }

    static List<NearbyWifi> merge(List<NearbyWifi> heard) {
        Map<String, NearbyWifi> names = new LinkedHashMap<>();
        for (NearbyWifi one : heard) {
            NearbyWifi seen = names.get(one.name);
            if (seen == null) { names.put(one.name, one); continue; }
            String bands = seen.bands.contains(one.bands) ? seen.bands
                    : seen.bands.compareTo(one.bands) < 0 ? seen.bands + "\u2009/\u2009" + one.bands : one.bands + "\u2009/\u2009" + seen.bands;
            names.put(one.name, new NearbyWifi(one.name, bands, Math.max(seen.level, one.level), seen.locked && one.locked, seen.inUse));
        }
        List<NearbyWifi> result = new ArrayList<>(names.values());
        result.sort((a, b) -> a.inUse != b.inUse ? (a.inUse ? -1 : 1) : b.level - a.level);
        return result;
    }

    static String band(int megahertz) { return megahertz >= 5925 ? "6G" : megahertz >= 4900 ? "5G" : "2.4G"; }
}
