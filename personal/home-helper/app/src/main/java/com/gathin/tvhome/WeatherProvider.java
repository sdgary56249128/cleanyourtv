package com.gathin.tvhome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Answers Home's weather question, so Home itself needs no network access. */
public final class WeatherProvider extends ContentProvider {
    private static final long FRESH_MS = 30 * 60_000L;

    @Override public Bundle call(String method, String place, Bundle extras) {
        Context context = getContext();
        if (Binder.getCallingUid() != Process.myUid() && context.getPackageManager()
                .checkSignatures(Binder.getCallingUid(), Process.myUid()) != android.content.pm.PackageManager.SIGNATURE_MATCH) {
            throw new SecurityException("Only Home may ask");
        }
        // Home sends "latitude,longitude" rounded to two decimals, about a kilometre.
        if (!"weather".equals(method) || place == null || !place.matches("-?\\d{1,2}\\.\\d{2},-?\\d{1,3}\\.\\d{2}")) return null;
        synchronized (WeatherProvider.class) {
            SharedPreferences saved = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
            String text = place.equals(saved.getString("place", "")) ? saved.getString("week", null) : null;
            long time = saved.getLong("time", 0), age = System.currentTimeMillis() - time;
            if (text == null || age < 0 || age > FRESH_MS) {
                try {
                    String answer = fetch(place);
                    parse(answer);
                    text = answer;
                    time = System.currentTimeMillis();
                    saved.edit().putString("place", place).remove("answer").putString("week", text).putLong("time", time).apply();
                } catch (IOException | JSONException failure) {
                    // The last answer still goes out with its time; Home decides how old is too old.
                    Log.w("HomeHelper", "Weather unavailable: " + failure.getClass().getSimpleName());
                }
            }
            if (text == null) return null;
            try {
                Bundle result = parse(text);
                result.putLong("time", time);
                return result;
            } catch (JSONException broken) { return null; }
        }
    }

    private static String fetch(String place) throws IOException {
        String[] parts = place.split(",");
        HttpURLConnection connection = (HttpURLConnection) new URL("https://api.open-meteo.com/v1/forecast?latitude=" + parts[0]
                + "&longitude=" + parts[1] + "&current=temperature_2m,weather_code,is_day"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=7&timezone=auto").openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(10_000);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally { connection.disconnect(); }
    }

    private static Bundle parse(String text) throws JSONException {
        JSONObject root = new JSONObject(text), now = root.getJSONObject("current"), day = root.getJSONObject("daily");
        Bundle result = new Bundle();
        result.putInt("temperature", (int) Math.round(now.getDouble("temperature_2m")));
        result.putInt("code", now.getInt("weather_code"));
        result.putBoolean("day", now.getInt("is_day") == 1);
        JSONArray dates = day.getJSONArray("time");
        String[] days = new String[dates.length()];
        for (int i = 0; i < days.length; i++) days[i] = dates.getString(i);
        result.putStringArray("days", days);
        result.putIntArray("codes", numbers(day.getJSONArray("weather_code")));
        result.putIntArray("highs", numbers(day.getJSONArray("temperature_2m_max")));
        result.putIntArray("lows", numbers(day.getJSONArray("temperature_2m_min")));
        result.putIntArray("rain", numbers(day.getJSONArray("precipitation_probability_max")));
        return result;
    }

    /** Rounded; a value the forecast leaves out becomes Integer.MIN_VALUE. */
    private static int[] numbers(JSONArray from) {
        int[] numbers = new int[from.length()];
        for (int i = 0; i < numbers.length; i++) {
            double one = from.optDouble(i);
            numbers[i] = Double.isNaN(one) ? Integer.MIN_VALUE : (int) Math.round(one);
        }
        return numbers;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
