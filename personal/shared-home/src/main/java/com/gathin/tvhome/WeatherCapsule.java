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
        this((Context) home);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(36));
        params.leftMargin = dp(4);
        params.topMargin = dp(6);
        ((LinearLayout) home.findViewById(R.id.leftBlock)).addView(view, params);
    }

    /** Only for copyTo: the screensaver has no Home around it. */
    WeatherCapsule(Context home) {
        context = home;
        view = new TextView(home);
        view.setId(R.id.weatherCapsule);
        view.setTextSize(15);
        android.content.res.ColorStateList ink = new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0xFF101A2C, 0xFFFFFFFF});
        view.setTextColor(ink);
        // The icons have colours of their own, which only the white capsule of the focus takes away.
        view.setOnFocusChangeListener((sky, focused) -> {
            view.setCompoundDrawableTintList(focused ? ink : null);
            if (!focused) view.post(() -> { if (!view.isFocused()) view.setFocusable(false); });
        });
        view.setDefaultFocusHighlightEnabled(false);
        view.setFocusable(false);
        view.setTypeface(UiFont.get(home, R.string.font_medium));
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setSingleLine(true);
        view.setPadding(dp(11), 0, dp(15), 0);
        view.setCompoundDrawablePadding(dp(8));
        android.graphics.drawable.StateListDrawable glass = new android.graphics.drawable.StateListDrawable();
        glass.addState(new int[]{android.R.attr.state_focused}, SettingsStyle.shape(home, 0xF5FFFFFF, 18, 0));
        glass.addState(new int[0], shade(context, 18));
        view.setBackground(glass);
        view.setVisibility(View.GONE);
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

    private void refresh() { refresh(null); }

    /** Another place from now on; {@code ready} runs once its weather is here. */
    void choose(String spot, String name, Runnable ready) {
        SharedPreferences.Editor edit = context.getSharedPreferences("weather", Context.MODE_PRIVATE).edit();
        (spot == null ? edit.remove(CHOSEN) : edit.putString(CHOSEN, spot)).apply();
        askedAt = 0;
        view.setText(name + "  …");   // it keeps its place, and with it the focus
        refresh(ready);
    }

    /** @param ready not null right after a choice: the old answer is for another place, so without a new one nothing shows */
    private void refresh(Runnable ready) {
        main.removeCallbacks(tick);
        if (!active || !on()) return;
        main.postDelayed(tick, EVERY_MS);
        WORK.execute(() -> {
            String place = place();
            Bundle answer = null;
            if (place != null) try { answer = context.getContentResolver().call(Uri.parse(HELPER), "weather", place, null); }
            catch (RuntimeException noHelper) { /* not installed, or updating */ }
            if (answer == null) {
                if (ready != null) main.post(() -> { latest = null; if (active) show(); });
                return;
            }
            Bundle found = answer;
            found.putString("name", name(place));
            main.post(() -> { if (place.equals(wanted())) latest = found; if (active) show(); if (active && ready != null && place.equals(wanted())) ready.run(); });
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
        String line = context.getString(R.string.weather_line, now.getInt("temperature"), name), where = now.getString("name");
        int[] rain = now.getIntArray("rain");   // today's, the same number as in the week
        if (rain != null && rain.length > 0 && rain[0] != Integer.MIN_VALUE) line += "  " + context.getString(R.string.weather_rain, rain[0] + "%");
        view.setText(where == null ? line : where + "  " + line);
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(kind, now.getBoolean("day")), 0, 0, 0);
        view.setVisibility(View.VISIBLE);
    }

    /** The same weather in another view; empty while there is none to show. */
    void copyTo(TextView other) {
        boolean on = view.getVisibility() == View.VISIBLE;
        other.setText(on ? view.getText() : "");
        // A copy of its own: this one wears the colour of the focus.
        android.graphics.drawable.Drawable icon = on ? view.getCompoundDrawablesRelative()[0] : null;
        if (icon != null && icon.getConstantState() != null) {
            android.graphics.Rect size = icon.getBounds();
            icon = icon.getConstantState().newDrawable().mutate();
            icon.setBounds(size);
        }
        other.setCompoundDrawablesRelative(icon, null, null, null);
        other.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    TextView view() { return view; }

    /** Only when asked: Up from the dock still goes to the buttons, not to the weather because it is nearer. */
    boolean enter() {
        if (!view.isShown() || latest == null || latest.getStringArray("days") == null) return false;   // an older helper app has no week
        view.setFocusable(true);
        return view.requestFocus();
    }

    /** The week as columns side by side; null while there is none. */
    View week() {
        Bundle now = latest;
        String[] days = now == null ? null : now.getStringArray("days");
        if (days == null) return null;
        int[] codes = now.getIntArray("codes"), highs = now.getIntArray("highs"), lows = now.getIntArray("lows"), rain = now.getIntArray("rain");
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        String[] names = context.getResources().getStringArray(R.array.weather_names);
        light = DockGlass.light();
        int ink = ink(), soft = light ? 0xCC101828 : 0xD9FFFFFF;
        LinearLayout week = new LinearLayout(context);
        week.setBaselineAligned(false);
        week.setPadding(dp(6), 0, dp(6), dp(2));
        for (int i = 0; i < days.length; i++) {
            LinearLayout day = new LinearLayout(context);
            day.setOrientation(LinearLayout.VERTICAL);
            day.setGravity(Gravity.CENTER_HORIZONTAL);
            day.setPadding(0, dp(8), 0, dp(8));
            if (i == 0) day.setBackground(SettingsStyle.shape(context, light ? 0x40FFFFFF : 0x24FFFFFF, SettingsStyle.CARD, 0));
            java.time.LocalDate date = java.time.LocalDate.parse(days[i]);
            word(day, i == 0 ? context.getString(R.string.weather_today) : date.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, locale), 15, ink, 0);
            boolean known = codes[i] != Integer.MIN_VALUE;
            android.widget.ImageView sky = new android.widget.ImageView(context);
            if (known) sky.setImageResource(icon(kind(codes[i]), true));
            if (light) sky.setColorFilter(ink);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(30), dp(30));
            size.topMargin = dp(6);
            day.addView(sky, size);
            word(day, known ? names[kind(codes[i])] : "", 12, soft, 2);
            word(day, degrees(highs[i]), 18, ink, 4);
            word(day, degrees(lows[i]), 14, soft, 0);
            word(day, context.getString(R.string.weather_rain, rain[i] == Integer.MIN_VALUE ? "–" : rain[i] + "%"), 12, light ? 0xFF0A4A8F : 0xFFB5DEFF, 4);
            week.addView(day, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return week;
    }

    /** The card's glass is as light as the dock's, so over a bright picture its words are dark. */
    private boolean light;

    int ink() { return light ? 0xFF101828 : 0xFFFFFFFF; }

    /** Where the week is for. */
    String title() {
        String where = latest == null ? null : latest.getString("name");
        String week = context.getString(R.string.weather_week);
        return (where == null ? week : where + " · " + week) + " · " + context.getString(R.string.weather_change);
    }

    private static String degrees(int value) { return value == Integer.MIN_VALUE ? "–" : value + "°"; }

    private void word(LinearLayout column, String text, float size, int color, float above) {
        TextView word = SettingsStyle.text(context, text, size, color);
        word.setGravity(Gravity.CENTER);
        word.setSingleLine(true);
        if (!light) GlassClock.shade(word, 4, 0x80000000);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(above);
        column.addView(word, params);
    }

    /** A chosen place has its name in the list; a found one is asked for once, else the nearest place on the list stands in. */
    private String name(String place) {
        String[] names = context.getResources().getStringArray(R.array.place_names), spots = context.getResources().getStringArray(R.array.place_spots);
        SharedPreferences saved = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
        if (saved.getString(CHOSEN, null) != null) for (int i = 0; i < spots.length; i++) if (spots[i].equals(place)) return names[i];
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        String key = place + "|" + locale.toLanguageTag() + "|", known = saved.getString("named", "");
        if (known.startsWith(key)) return known.substring(key.length());
        String[] at = place.split(",");
        double latitude = Double.parseDouble(at[0]), longitude = Double.parseDouble(at[1]);
        if (android.location.Geocoder.isPresent()) {
            try {
                java.util.List<android.location.Address> found = new android.location.Geocoder(context, locale).getFromLocation(latitude, longitude, 1);
                String name = found == null || found.isEmpty() ? null : name(found.get(0));
                if (name != null) { saved.edit().putString("named", key + name).apply(); return name; }
            } catch (java.io.IOException | RuntimeException offline) { /* asked again with the next weather */ }
        }
        int near = nearest(spots, latitude, longitude);
        return near < 0 ? null : names[near];
    }

    /** A city; in Taiwan that is the larger of the two areas an address has. */
    private static String name(android.location.Address one) {
        String city = one.getLocality(), part = one.getSubAdminArea(), area = one.getAdminArea();
        for (String name : "TW".equals(one.getCountryCode()) ? new String[]{area, part, city} : new String[]{city, part, area}) if (name != null && !name.isEmpty()) return name;
        return null;
    }

    /** The place on the list closest to here, or -1 when none is within about 40 km. */
    static int nearest(String[] spots, double latitude, double longitude) {
        int best = -1;
        double least = 40;
        for (int i = 0; i < spots.length; i++) {
            String[] at = spots[i].split(",");
            double up = (Double.parseDouble(at[0]) - latitude) * 111, side = (Double.parseDouble(at[1]) - longitude) * 111 * Math.cos(Math.toRadians(latitude));
            double far = Math.hypot(up, side);
            if (far < least) { least = far; best = i; }
        }
        return best;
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

    /** Dark enough for white words over snow or sky. */
    static android.graphics.drawable.GradientDrawable shade(android.content.Context context, float radius) {
        android.graphics.drawable.GradientDrawable glass = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x52000000, 0x38000000});
        glass.setCornerRadius(SettingsStyle.dp(context, radius));
        glass.setStroke(Math.max(1, SettingsStyle.dp(context, 1)), 0x33FFFFFF);
        return glass;
    }

    private int dp(float value) { return SettingsStyle.dp(context, value); }
}
