package com.gathin.tvhome;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.provider.Settings;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TimeZone;

/** Refreshes system readings when opened or explicitly requested. */
public final class SystemInfoActivity extends Activity {
    private TextView readings;

    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(32 * getResources().getDisplayMetrics().density);
        rows.setPadding(padding, padding, padding, padding);
        scroll.setBackground(FrostedPage.background());
        scroll.addView(rows);
        TextView title = SettingsStyle.text(this, getString(R.string.system_info_title), 27, -1);
        title.setPadding(0, 0, 0, padding / 2);
        rows.addView(title);
        readings = SettingsStyle.text(this, "", 15, 0xE6FFFFFF);
        readings.setPadding(padding * 3 / 4, padding / 2, padding * 3 / 4, padding / 2);
        readings.setLineSpacing(0, 1.15f);
        readings.setBackground(FrostedPage.panel(this));
        TextView refresh = SettingsStyle.button(this, getString(R.string.refresh_readings));
        refresh.setOnClickListener(view -> refresh());
        rows.addView(refresh, line());
        LinearLayout.LayoutParams sheet = new LinearLayout.LayoutParams(-1, -2);
        sheet.setMargins(0, padding / 4, 0, padding / 2);
        rows.addView(readings, sheet);
        addAppShortcut(rows, R.id.personalNasShortcut, R.string.open_nas_player, "org.videolan.vlc", padding);
        addAppShortcut(rows, R.id.personalTailscaleShortcut, R.string.open_tailscale, "com.tailscale.ipn", padding);
        addAppShortcut(rows, R.id.personalAdguardShortcut, R.string.open_adguard, "com.adguard.android", padding);
        Intent storage = new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS);
        if (storage.resolveActivity(getPackageManager()) != null) {
            addShortcut(rows, R.id.personalStorageShortcut, R.string.open_storage_settings, storage, padding);
        }
        setContentView(scroll);
        refresh.requestFocus();
    }

    @Override protected void onResume() { super.onResume(); refresh(); }

    private void addAppShortcut(LinearLayout rows, int id, int label, String packageName, int padding) {
        Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(packageName);
        if (launch == null) launch = getPackageManager().getLaunchIntentForPackage(packageName);
        if (launch != null) addShortcut(rows, id, label, launch, padding);
    }

    private void addShortcut(LinearLayout rows, int id, int label, Intent launch, int padding) {
        TextView row = SettingsStyle.button(this, getString(label));
        row.setId(id);
        row.setOnClickListener(view -> {
            try { startActivity(launch); }
            catch (ActivityNotFoundException | SecurityException unavailable) {
                Toast.makeText(this, getString(R.string.cant_open, getString(label)), Toast.LENGTH_SHORT).show();
            }
        });
        rows.addView(row, line());
    }

    private LinearLayout.LayoutParams line() {
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, SettingsStyle.dp(this, 52));
        line.bottomMargin = SettingsStyle.dp(this, 7);
        return line;
    }

    private void refresh() {
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(memory);
        StatFs disk = new StatFs(Environment.getDataDirectory().getPath());
        String version;
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { version = "?"; }
        Set<String> transports = new LinkedHashSet<>();
        boolean vpn = false;
        ConnectivityManager manager = getSystemService(ConnectivityManager.class);
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps == null) continue;
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) transports.add("Wi-Fi");
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) transports.add("Ethernet");
            vpn |= caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
        }
        readings.setText(getString(R.string.system_info_values, Build.MODEL, Build.VERSION.RELEASE,
                Build.DISPLAY, version, bytes(memory.availMem), bytes(memory.totalMem),
                bytes(Debug.getPss() * 1024L), bytes(disk.getAvailableBytes()), bytes(disk.getTotalBytes()),
                transports.isEmpty() ? getString(R.string.network_offline) : android.text.TextUtils.join(" / ", transports),
                getString(vpn ? R.string.state_on : R.string.state_off),
                getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels,
                TimeZone.getDefault().getID(), DateUtils.formatElapsedTime(SystemClock.elapsedRealtime() / 1000)));
        FontChoice.apply(getWindow().getDecorView(), FontChoice.face(this, FontChoice.selected(this)));
    }

    private String bytes(long value) { return Formatter.formatFileSize(this, value); }
}
