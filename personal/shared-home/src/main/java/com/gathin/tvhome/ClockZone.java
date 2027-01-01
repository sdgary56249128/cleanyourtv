package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextClock;
import java.util.Arrays;

/**
 * Home's clocks are in the time of the weather's place, for a TV taken abroad: nothing on this TV can tell its own
 * time zone, and Android lets no ordinary app set it. Without weather, or far from every listed place, they keep the system's.
 */
final class ClockZone {
    private ClockZone() {}

    /** Null for the system's time zone. */
    private static String of(Context context) {
        if (!context.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE).getBoolean(WeatherCapsule.KEY, true)) return null;
        SharedPreferences weather = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
        String[] spots = context.getResources().getStringArray(R.array.place_spots);
        String chosen = weather.getString(WeatherCapsule.CHOSEN, null), found = weather.getString("place", null);
        int place = -1;
        if (chosen != null) place = Arrays.asList(spots).indexOf(chosen);
        else if (found != null) {
            String[] at = found.split(",");
            place = WeatherCapsule.nearest(spots, Double.parseDouble(at[0]), Double.parseDouble(at[1]));
        }
        return place < 0 ? null : context.getResources().getStringArray(R.array.place_zones)[place];
    }

    /** Every TextClock under root. */
    static void apply(View root) { set(root, of(root.getContext())); }

    private static void set(View view, String zone) {
        if (view instanceof TextClock) ((TextClock) view).setTimeZone(zone);
        else if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) set(((ViewGroup) view).getChildAt(i), zone);
    }
}
