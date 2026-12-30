package com.gathin.tvhome;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The small glass weather line under the date. The helper app fetches it; without that app nothing shows. */
final class WeatherCapsule {
    static final String KEY = "weather_enabled";
    /** In the "weather" preferences: the chosen place as "latitude,longitude"; absent means automatic. */
    static final String CHOSEN = "chosen";
    private static final String HELPER = "content://com.gathin.tvhome.helper.weather";
    private static final long EVERY_MS = 30 * 60_000L, TOO_OLD_MS = 3 * 60 * 60_000L, MOVE_MS = 6 * 60 * 60_000L, RETRY_MS = 60 * 60_000L;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    /** Kept for the next Home, so a rebuild does not blink. */
    private static Bundle latest;
    /** Asking for a location that never comes is not repeated on every return to Home. */
    private static long askedAt;

    /** The place changed: the old answer belongs to the other one. */
    static void forget() { latest = null; askedAt = 0; }

    private final Context context;
    private final TextView view;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::refresh;
    private boolean active;

    WeatherCapsule(android.app.Activity home) {
        context = home;
        LinearLayout column = home.findViewById(R.id.leftBlock);
        view = new TextView(home);
        view.setId(R.id.weatherCapsule);
        view.setTextSize(15);
        view.setTextColor(0xFFFFFFFF);
        view.setTypeface(UiFont.get(home, R.string.font_medium));
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setSingleLine(true);
        view.setPadding(dp(11), 0, dp(15), 0);
        view.setCompoundDrawablePadding(dp(8));
        android.graphics.drawable.GradientDrawable glass = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x52000000, 0x38000000});
        glass.setCornerRadius(dp(18));
        glass.setStroke(Math.max(1, dp(1)), 0x33FFFFFF);
        view.setBackground(glass);
        view.setVisibility(View.GONE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(36));
        params.leftMargin = dp(4);
        params.topMargin = dp(6);
        column.addView(view, params);
    }

    void start() {
        active = true;
        show();
        refresh();
    }

    void stop() {
        active = false;
        main.removeCallbacks(tick);
    }

    private void refresh() {
        main.removeCallbacks(tick);
        if (!active || !on()) return;
        main.postDelayed(tick, EVERY_MS);
        WORK.execute(() -> {
            String place = place();
            if (place == null) return;
            Bundle answer = null;
            try { answer = context.getContentResolver().call(Uri.parse(HELPER), "weather", place, null); }
            catch (RuntimeException noHelper) { /* not installed, or updating */ }
            if (answer == null) return;
            Bundle found = answer;
            main.post(() -> { if (place.equals(wanted())) latest = found; if (active) show(); });
        });
    }

    private boolean on() {
        return context.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE).getBoolean(KEY, true);
    }

    private void show() {
        Bundle now = latest;
        long age = now == null ? -1 : System.currentTimeMillis() - now.getLong("time");
        if (now == null || age < 0 || age > TOO_OLD_MS || !on()) { view.setVisibility(View.GONE); return; }
        int kind = kind(now.getInt("code"));
        String name = context.getResources().getStringArray(R.array.weather_names)[kind];
        view.setText(context.getString(R.string.weather_line, now.getInt("temperature"), name));
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(kind, now.getBoolean("day")), 0, 0, 0);
        view.setVisibility(View.VISIBLE);
    }

    /** The same weather in another view; empty while there is none to show. */
    void copyTo(TextView other) {
        boolean on = view.getVisibility() == View.VISIBLE;
        other.setText(on ? view.getText() : "");
        other.setCompoundDrawablesRelative(on ? view.getCompoundDrawablesRelative()[0] : null, null, null, null);
        other.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    /** Index into weather_names for a WMO weather code. */
    static int kind(int code) {
        if (code <= 0) return 0;
        if (code <= 2) return 1;
        if (code == 3) return 2;
        if (code <= 48) return 3;
        if (code <= 57) return 4;
        if (code <= 67) return 5;
        if (code <= 77 || code == 85 || code == 86) return 6;
        return code <= 82 ? 7 : 8;
    }

    private static int icon(int kind, boolean day) {
        switch (kind) {
            case 0: return day ? R.drawable.ic_weather_sun : R.drawable.ic_weather_moon;
            case 1: return day ? R.drawable.ic_weather_partly : R.drawable.ic_weather_cloud;
            case 2: return R.drawable.ic_weather_cloud;
            case 3: return R.drawable.ic_weather_fog;
            case 6: return R.drawable.ic_weather_snow;
            case 8: return R.drawable.ic_weather_storm;
            default: return R.drawable.ic_weather_rain;
        }
    }

    /** "latitude,longitude" to two decimals (about a kilometre), looked up again every few hours. */
    @SuppressLint("MissingPermission")   // checked on the first line; build-and-install grants it
    private String place() {
        SharedPreferences saved = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
        String chosen = saved.getString(CHOSEN, null);
        if (chosen != null) return chosen;
        String known = saved.getString("place", null);
        long age = System.currentTimeMillis() - saved.getLong("time", 0);
        if (known != null && age >= 0 && age < MOVE_MS) return known;
        long now = android.os.SystemClock.elapsedRealtime();
        if (askedAt != 0 && now - askedAt < RETRY_MS) return known;
        askedAt = now;
        if (context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return known;
        LocationManager manager = context.getSystemService(LocationManager.class);
        for (String provider : new String[]{"fused", LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            if (manager == null || !manager.getAllProviders().contains(provider)) continue;
            try {
                Location last = manager.getLastKnownLocation(provider);
                if (last != null) return save(saved, last);
                if (Build.VERSION.SDK_INT >= 30 && !provider.equals(LocationManager.PASSIVE_PROVIDER)) {
                    // Arrives on the main thread later; the answer starts the next refresh.
                    manager.getCurrentLocation(provider, null, context.getMainExecutor(), found -> {
                        if (found == null) return;
                        boolean first = saved.getString("place", null) == null;
                        save(saved, found);
                        if (first) refresh();
                    });
                }
            } catch (SecurityException | IllegalArgumentException unavailable) { /* try the next provider */ }
        }
        return known;
    }

    /** The place an answer must be for: the choice, else the last location. */
    private String wanted() {
        SharedPreferences saved = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
        return saved.getString(CHOSEN, saved.getString("place", null));
    }

    private static String save(SharedPreferences saved, Location location) {
        String place = String.format(Locale.ROOT, "%.2f,%.2f", location.getLatitude(), location.getLongitude());
        saved.edit().putString("place", place).putLong("time", System.currentTimeMillis()).apply();
        return place;
    }

    private int dp(float value) { return SettingsStyle.dp(context, value); }
}
