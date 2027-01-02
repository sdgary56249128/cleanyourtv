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
        if ("alerts".equals(method)) return place != null && COUNTIES.contains(place) ? alerts(context, place) : null;
        // Home sends "latitude,longitude" rounded to two decimals, about a kilometre.
        if (!"weather".equals(method) || place == null || !place.matches("-?\\d{1,2}\\.\\d{2},-?\\d{1,3}\\.\\d{2}")) return null;
        synchronized (WeatherProvider.class) {
            SharedPreferences saved = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
            String text = place.equals(saved.getString("place", "")) ? saved.getString("forecast", null) : null;
            long time = saved.getLong("time", 0), age = System.currentTimeMillis() - time;
            if (text == null || age < 0 || age > FRESH_MS) {
                try {
                    String answer = fetch(place);
                    parse(answer);
                    text = answer;
                    time = System.currentTimeMillis();
                    saved.edit().putString("place", place).remove("answer").remove("week").putString("forecast", text).putLong("time", time).apply();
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

    private static final java.util.List<String> COUNTIES = java.util.Arrays.asList("基隆市", "臺北市", "新北市", "桃園市", "新竹市", "新竹縣", "苗栗縣",
            "臺中市", "彰化縣", "南投縣", "雲林縣", "嘉義市", "嘉義縣", "臺南市", "高雄市", "屏東縣", "宜蘭縣", "花蓮縣", "臺東縣", "澎湖縣", "金門縣", "連江縣");
    private static final long ALERTS_FRESH_MS = 9 * 60_000L, ALERTS_TOO_OLD_MS = 3 * 60 * 60_000L;

    /**
     * For one county of Taiwan: "alerts" (headlines of the weather warnings in force) with their ends in "until", and
     * "closure" {short, whole} while offices or schools are closed. What is missing is not there to show.
     */
    private static synchronized Bundle alerts(Context context, String county) {
        SharedPreferences saved = context.getSharedPreferences("alerts", Context.MODE_PRIVATE);
        if (!county.equals(saved.getString("county", ""))) saved.edit().clear().putString("county", county).apply();
        long now = System.currentTimeMillis();
        // Each page on its own: one that does not answer leaves its last words until they are too old.
        if (stale(saved, "warningsAt", now, ALERTS_FRESH_MS)) {
            try {
                StringBuilder found = new StringBuilder();
                for (String address : TaiwanAlerts.warnings(get("https://alerts.ncdr.nat.gov.tw/RssAtomFeeds.ashx"))) {
                    String one = TaiwanAlerts.warning(get(address), county);
                    if (one != null) found.append(found.length() > 0 ? "\n" : "").append(one);
                }
                saved.edit().putString("warnings", found.toString()).putLong("warningsAt", now).apply();
            } catch (IOException | RuntimeException failure) { Log.w("HomeHelper", "Warnings unavailable: " + failure.getClass().getSimpleName()); }
        }
        if (stale(saved, "closureAt", now, ALERTS_FRESH_MS)) {
            try {
                String page = get("https://www.dgpa.gov.tw/typh/daily/nds.html");
                java.time.LocalDate day = TaiwanAlerts.updated(page);
                saved.edit().putString("closure", TaiwanAlerts.closure(page, county)).putString("closureDay", day == null ? "" : day.toString())
                        .putLong("closureAt", now).apply();
            } catch (IOException | RuntimeException failure) { Log.w("HomeHelper", "Closures unavailable: " + failure.getClass().getSimpleName()); }
        }
        Bundle result = new Bundle();
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        java.util.ArrayList<Long> ends = new java.util.ArrayList<>();
        if (!stale(saved, "warningsAt", now, ALERTS_TOO_OLD_MS)) for (String line : saved.getString("warnings", "").split("\n")) {
            int tab = line.indexOf('\t');
            if (tab < 0 || Long.parseLong(line.substring(0, tab)) <= now) continue;
            names.add(line.substring(tab + 1));
            ends.add(Long.parseLong(line.substring(0, tab)));
        }
        long[] until = new long[ends.size()];
        for (int i = 0; i < until.length; i++) until[i] = ends.get(i);
        result.putStringArray("alerts", names.toArray(new String[0]));
        result.putLongArray("until", until);
        if (!stale(saved, "closureAt", now, ALERTS_TOO_OLD_MS)) {
            String day = saved.getString("closureDay", "");
            result.putStringArray("closure", TaiwanAlerts.closure(saved.getString("closure", ""), day.isEmpty() ? null : java.time.LocalDate.parse(day),
                    java.time.LocalDate.now(java.time.ZoneId.of("Asia/Taipei"))));
        }
        return result;
    }

    private static boolean stale(SharedPreferences saved, String key, long now, long after) {
        long age = now - saved.getLong(key, 0);
        return age < 0 || age > after;
    }

    private static String fetch(String place) throws IOException {
        String[] parts = place.split(",");
        // Three hours more than Home shows: an answer may be that old.
        return get("https://api.open-meteo.com/v1/forecast?latitude=" + parts[0]
                + "&longitude=" + parts[1] + "&current=temperature_2m,weather_code,is_day&hourly=precipitation_probability&forecast_hours=16"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=7&timezone=auto");
    }

    private static String get(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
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
        JSONObject hourly = root.optJSONObject("hourly");   // not in an answer saved by an older version
        if (hourly != null) {
            JSONArray times = hourly.getJSONArray("time");
            String[] hours = new String[times.length()];
            for (int i = 0; i < hours.length; i++) hours[i] = times.getString(i);
            result.putStringArray("hours", hours);
            result.putIntArray("hourRain", numbers(hourly.getJSONArray("precipitation_probability")));
            result.putInt("offset", root.getInt("utc_offset_seconds"));
        }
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
