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
import android.widget.FrameLayout;
import android.widget.LinearLayout;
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
        LinearLayout page = column();
        page.setPadding(dp(44), dp(30), dp(44), dp(22));
        TextView title = SettingsStyle.text(this, getString(R.string.system_info_title), 27, -1);
        title.setPadding(dp(26), 0, 0, dp(16));
        page.addView(title);
        LinearLayout sides = new LinearLayout(this);
        LinearLayout rows = column();
        rows.setBackground(FrostedPage.panel(this));
        rows.setPadding(dp(8), dp(8), dp(8), dp(8));
        TextView refresh = line(rows, R.string.refresh_readings);
        refresh.setOnClickListener(view -> refresh());
        addAppShortcut(rows, R.id.personalNasShortcut, R.string.open_nas_player, "org.videolan.vlc");
        addAppShortcut(rows, R.id.personalTailscaleShortcut, R.string.open_tailscale, "com.tailscale.ipn");
        addAppShortcut(rows, R.id.personalAdguardShortcut, R.string.open_adguard, "com.adguard.android");
        Intent storage = new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS);
        if (storage.resolveActivity(getPackageManager()) != null) {
            addShortcut(rows, R.id.personalStorageShortcut, R.string.open_storage_settings, storage);
        }
        sides.addView(rows, new LinearLayout.LayoutParams(dp(280), -2));
        readings = SettingsStyle.text(this, "", 15, 0xE6FFFFFF);
        readings.setPadding(dp(22), dp(16), dp(22), dp(16));
        readings.setLineSpacing(0, 1.15f);
        readings.setBackground(FrostedPage.panel(this));
        LinearLayout.LayoutParams sheet = new LinearLayout.LayoutParams(0, -2, 1);
        sheet.leftMargin = dp(22);
        sides.addView(readings, sheet);
        page.addView(sides, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout whole = new FrameLayout(this);
        whole.setBackground(FrostedPage.background());
        whole.addView(page, new FrameLayout.LayoutParams(-1, -1));
        new FocusGlide(this, whole, rows, Config.load(this).animations && android.animation.ValueAnimator.areAnimatorsEnabled());
        setContentView(whole);
        refresh.requestFocus();
    }

    @Override protected void onResume() { super.onResume(); refresh(); }

    private void addAppShortcut(LinearLayout rows, int id, int label, String packageName) {
        Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(packageName);
        if (launch == null) launch = getPackageManager().getLaunchIntentForPackage(packageName);
        if (launch != null) addShortcut(rows, id, label, launch);
    }

    private void addShortcut(LinearLayout rows, int id, int label, Intent launch) {
        TextView row = line(rows, label);
        row.setId(id);
        row.setOnClickListener(view -> {
            try { startActivity(launch); }
            catch (ActivityNotFoundException | SecurityException unavailable) {
                Toast.makeText(this, getString(R.string.cant_open, getString(label)), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private TextView line(LinearLayout rows, int label) {
        TextView row = SettingsStyle.button(this, getString(label));
        row.setPadding(dp(18), 0, dp(18), 0);
        row.setBackground(SettingsStyle.line(this, 0));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(46));
        if (rows.getChildCount() > 0) params.topMargin = dp(3);
        rows.addView(row, params);
        return row;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private int dp(float value) { return SettingsStyle.dp(this, value); }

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
    }

    private String bytes(long value) { return Formatter.formatFileSize(this, value); }
}
