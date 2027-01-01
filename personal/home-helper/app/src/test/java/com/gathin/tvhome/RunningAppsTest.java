package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

public class RunningAppsTest {
    @Test public void readsTheOrderAndSkipsSystemProcesses() {
        assertEquals(Arrays.asList(24, 72, 129), RunningApps.order(Arrays.asList("  Activities:",
                "  #38: fg     TOP  LCMNFU 14958:com.gathin.tvhome/u0a24 act:activities",
                "  #34: cch+10 CAC  ------ 13126:com.tailscale.ipn/u0a72 act:activities|recents",
                "  #28: prcp   BFGS ---NFU 1326:com.android.tv.settings/1000",
                "  # 9: vis    FGS  ---NFU 2366:com.adguard.android/u0a129", "  # 8: x 1:com.adguard.android:a/u0a129")));
    }

    @Test public void addsUpAnAppsProcessesOnce() {
        List<String> report = Arrays.asList(
                "  *APP* UID 10072 ProcessRecord{e3046e6 13126:com.tailscale.ipn/u0a72}",
                "    lastPss=34MB lastSwapPss=17MB lastCachedPss=34MB lastCachedSwapPss=17MB lastRss=50MB",
                "  *APP* UID 10072 ProcessRecord{e3046e7 13127:com.tailscale.ipn:x/u0a72}",
                "    lastPss=1.0MB lastSwapPss=0.00 lastCachedPss=0.00 lastCachedSwapPss=0.00 lastRss=2MB",
                "  *APP* UID 10072 ProcessRecord{e3046e6 13126:com.tailscale.ipn/u0a72}",
                "    lastPss=34MB lastSwapPss=17MB lastCachedPss=34MB lastCachedSwapPss=17MB lastRss=50MB",
                "  *PERS* UID 1000 ProcessRecord{96a6ba6 1307:com.droidlogic/1000}",
                "    lastPss=7.1MB lastSwapPss=2.6MB lastCachedPss=0.00 lastCachedSwapPss=0.00 lastRss=36MB");
        assertEquals(Long.valueOf(52L << 20), RunningApps.memory(report).get(72));
        assertEquals(1, RunningApps.memory(report).size());
        assertEquals(655L << 10, RunningApps.bytes("655KB"));
    }

    @Test public void theLastAppDoesNotGetTheNextSection() {
        List<String> report = Arrays.asList(
                "  *APP* UID 10058 ProcessRecord{5926154 21878:com.netflix.ninja/u0a58}",
                "    lastPss=109MB lastSwapPss=15MB lastCachedPss=0.00 lastCachedSwapPss=0.00 lastRss=141MB",
                "  Process OOM control (32 total, non-act at 11, non-svc at 11):",
                "        state: cur=PER  set=PER  lastPss=144MB lastSwapPss=43MB lastCachedPss=0.00");
        assertEquals(Long.valueOf(124L << 20), RunningApps.memory(report).get(58));
    }
}
