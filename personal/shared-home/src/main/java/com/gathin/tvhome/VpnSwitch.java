package com.gathin.tvhome;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.util.function.IntSupplier;

/** Changes between AdGuard and Tailscale. Android runs one VPN at a time, so starting one ends the other. */
final class VpnSwitch {
    static final String ADGUARD = "com.adguard.android", TAILSCALE = "com.tailscale.ipn";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private VpnSwitch() {}

    /** @param now which VpnKind is up; opens the app itself when it did not come up in time */
    static void to(Activity home, int wanted, IntSupplier now, Runnable openApp) {
        MAIN.removeCallbacksAndMessages(null);
        if (wanted == VpnKind.ADGUARD) {
            // AdGuard for TV has no page for its automation password, so the helper presses its switch.
            if (now.getAsInt() == VpnKind.TAILSCALE) tailscale(home, false);
            Intent tasks = TasksShortcut.tasks(home);
            if (tasks != null) try {
                home.startActivity(tasks.putExtra("start_vpn", true));
                return;
            } catch (android.content.ActivityNotFoundException | SecurityException updating) { /* by hand, then */ }
            Toast.makeText(home, R.string.vpn_start_adguard, Toast.LENGTH_LONG).show();
            openApp.run();
            return;
        }
        tailscale(home, true);
        MAIN.postDelayed(() -> {
            if (now.getAsInt() == wanted || home.isDestroyed() || !home.hasWindowFocus()) return;
            Toast.makeText(home, R.string.vpn_open_app, Toast.LENGTH_LONG).show();
            openApp.run();
        }, 7000);
    }

    /** Tailscale listens to a request; AdGuard for TV does not, so the helper presses "Force stop" on its page. */
    static void off(Activity home, int now, Runnable openApp) {
        MAIN.removeCallbacksAndMessages(null);
        if (now == VpnKind.TAILSCALE) { tailscale(home, false); return; }
        Intent tasks = TasksShortcut.tasks(home);
        if (now != VpnKind.ADGUARD || tasks == null) { openApp.run(); return; }
        try { home.startActivity(tasks.putExtra("stop_vpn", true)); }
        catch (android.content.ActivityNotFoundException | SecurityException updating) { openApp.run(); }
    }

    static void tailscale(Activity home, boolean on) {
        home.sendBroadcast(new Intent("com.tailscale.ipn." + (on ? "CONNECT_VPN" : "DISCONNECT_VPN"))
                .setComponent(new ComponentName(TAILSCALE, TAILSCALE + ".IPNReceiver")).addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
    }
}
