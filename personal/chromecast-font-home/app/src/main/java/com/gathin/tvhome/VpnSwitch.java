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
    /** In the private "vpn" preferences, never in a profile: the password AdGuard's own automation page shows. */
    static final String PASSWORD = "adguard_password";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private VpnSwitch() {}

    /** @param now which VpnKind is up; opens the app itself when it did not come up in time */
    static void to(Activity home, int wanted, IntSupplier now, Runnable openApp) {
        MAIN.removeCallbacksAndMessages(null);
        if (wanted == VpnKind.TAILSCALE) {
            tailscale(home, true);
        } else {
            String password = home.getSharedPreferences("vpn", Activity.MODE_PRIVATE).getString(PASSWORD, "");
            if (now.getAsInt() == VpnKind.TAILSCALE) tailscale(home, false);
            if (password.isEmpty()) {
                Toast.makeText(home, R.string.vpn_needs_password, Toast.LENGTH_LONG).show();
                openApp.run();
                return;
            }
            adguard(home, password);
            // AdGuard loses the first request while its process is still starting.
            MAIN.postDelayed(() -> { if (now.getAsInt() != wanted) adguard(home, password); }, 5000);
        }
        Toast.makeText(home, R.string.vpn_switching, Toast.LENGTH_SHORT).show();
        MAIN.postDelayed(() -> {
            if (now.getAsInt() == wanted || home.isDestroyed() || !home.hasWindowFocus()) return;
            Toast.makeText(home, R.string.vpn_open_app, Toast.LENGTH_LONG).show();
            openApp.run();
        }, wanted == VpnKind.TAILSCALE ? 7000 : 11000);
    }

    static void tailscale(Activity home, boolean on) {
        home.sendBroadcast(new Intent("com.tailscale.ipn." + (on ? "CONNECT_VPN" : "DISCONNECT_VPN"))
                .setComponent(new ComponentName(TAILSCALE, TAILSCALE + ".IPNReceiver")).addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
    }

    private static void adguard(Activity home, String password) {
        home.sendBroadcast(new Intent("start").setComponent(new ComponentName(ADGUARD, ADGUARD + ".receiver.AutomationReceiver"))
                .putExtra("password", password).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES | Intent.FLAG_RECEIVER_FOREGROUND));
    }
}
