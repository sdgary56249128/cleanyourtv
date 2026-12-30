package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Repository theme artwork is immutable. The Mac-managed Sony configuration stays in its original directory. */
final class ThemeLibrary {
    static final String KEY = "sony_library_theme";
    static final String ORIGINAL = "我的原始桌面";
    private static final String[] VISUAL = ("accent_color advanced_effects ambient_glow animations app_glow "
            + "background_color cinematic_art cinematic_home cinematic_scrim clock_glow clock_wallpaper clock_wallpaper_dim "
            + "columns dock_band dock_band_all dock_even_padding dock_glass dock_opacity dock_row dock_title fade_rows "
            + "festival festival_until fill_dock focus_overshoot glass_style glow_style header_white home_idle_clock_minutes "
            + "icon_only_buttons icon_only_inputs reduced_motion rows_below_dock seasonal_skin show_greeting show_network_pill "
            + "single_row sky_intensity wallpaper wallpaper_captions wallpaper_dim wallpaper_moods wallpaper_order "
            + "wallpaper_rotation_minutes wallpaper_true_color wifi_status_color").split(" ");

    static final class Entry {
        final String id, token;
        final int count;
        Entry(String id, String token, int count) { this.id = id; this.token = token; this.count = count; }
    }

    static List<Entry> entries(Context ctx) throws IOException, JSONException {
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry("", "", 0));
        try (InputStream in = ctx.getAssets().open("library/index.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            JSONArray data = new JSONArray(out.toString(StandardCharsets.UTF_8.name()));
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.getJSONObject(i);
                String id = item.getString("id"), token = id + "/" + item.getString("revision");
                if (!valid(token)) throw new IOException("Invalid catalog entry");
                entries.add(new Entry(id, token, item.getInt("count")));
            }
        }
        return entries;
    }

    static boolean hasPacks(Context ctx) {
        try { return entries(ctx).size() > 1; }
        catch (IOException | JSONException unavailable) { return false; }
    }

    /** A deliberately pack-free build can reclaim downloaded copies. User wallpapers live elsewhere. */
    static void removeUnbundledPacks(Context ctx) {
        try {
            if (entries(ctx).size() != 1) return;
        } catch (IOException | JSONException unavailable) { return; }
        if (!selected(ctx).isEmpty()) select(ctx, new Entry("", "", 0));
        File cache = new File(ctx.getFilesDir(), "theme-library");
        if (cache.exists()) discardStage(cache);
    }

    static String selected(Context ctx) {
        return ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE).getString(KEY, "");
    }

    private static boolean valid(String token) {
        return token.matches("[a-z0-9_-]+/[0-9a-f]{16}");
    }

    static File activeDir(Context ctx) {
        String token = selected(ctx);
        if (token.isEmpty() || !valid(token)) return null;
        File dir = new File(ctx.getFilesDir(), "theme-library/" + token);
        return new File(dir, Config.FILE_NAME).isFile() ? dir : null;
    }

    static File pictureDir(Context ctx) {
        File library = activeDir(ctx);
        return library != null ? library : Config.dir(ctx);
    }

    static String wallpaperKey(Context ctx) {
        String token = selected(ctx);
        return token.isEmpty() ? Config.WALLPAPER_CHOICE_KEY : Config.WALLPAPER_CHOICE_KEY + "." + token.split("/")[0];
    }

    static JSONObject appearance(JSONObject base, JSONObject pack) {
        if (pack == null) return base;
        JSONObject result = base == null ? new JSONObject() : base;
        for (String key : VISUAL) {
            result.remove(key);
            if (pack.has(key)) {
                try { result.put(key, pack.get(key)); }
                catch (JSONException invalid) { throw new IllegalStateException(invalid); }
            }
        }
        return result;
    }

    /** Prepare all files before publishing the directory or changing the active selection. */
    static synchronized void prepare(Context ctx, Entry entry) throws IOException {
        if (entry.token.isEmpty()) return;
        if (!valid(entry.token)) throw new IOException("Invalid theme");
        File target = new File(ctx.getFilesDir(), "theme-library/" + entry.token);
        if (target.isDirectory()) return;
        File parent = target.getParentFile();
        Files.createDirectories(parent.toPath());
        File stage = Files.createTempDirectory(parent.toPath(), ".prepare-").toFile();
        String prefix = "library/" + entry.id + "/";
        AssetManager assets = ctx.getAssets();
        try {
            List<String> files = Arrays.asList(assets.list("library/" + entry.id));
            copy(assets, prefix + Config.FILE_NAME, new File(stage, Config.FILE_NAME));
            if (files.contains("wallpaper.jpg")) copy(assets, prefix + "wallpaper.jpg", new File(stage, "wallpaper.jpg"));
            if (files.contains("wallpapers")) {
                File pictures = new File(stage, "wallpapers");
                Files.createDirectory(pictures.toPath());
                for (String name : assets.list(prefix + "wallpapers"))
                    copy(assets, prefix + "wallpapers/" + name, new File(pictures, name));
            }
            Files.move(stage.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } finally { discardStage(stage); }
    }

    private static void copy(AssetManager assets, String name, File file) throws IOException {
        try (InputStream in = assets.open(name)) { Files.copy(in, file.toPath()); }
    }

    private static void discardStage(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) discardStage(child);
        if (file.exists()) file.delete();
    }

    static void select(Context ctx, Entry entry) {
        SharedPreferences prefs = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor edit = prefs.edit();
        if (entry.token.isEmpty()) edit.remove(KEY);
        else edit.putString(KEY, entry.token);
        edit.putLong(Config.SETTINGS_REVISION_KEY, prefs.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    private ThemeLibrary() {}
}
