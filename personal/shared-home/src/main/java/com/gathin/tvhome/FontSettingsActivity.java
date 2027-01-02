package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;

/** Home's settings: categories on the left, their choices on the right; Left and Right change a value in place. */
public class FontSettingsActivity extends Activity {
    private static final int PICK_THEME = 71;
    /** By then the outline has all but arrived; building a page earlier would make it stumble on the way. */
    private static final int SETTLE_MS = 240;
    /** The other pages are built once the page has been still for this long, one by one. */
    private static final int AHEAD_MS = 600, NEXT_MS = 120;
    /** How far a new page rises, and a list slides in from the side. */
    private static final int RISE = 14, SIDE = 28;
    private static final int[] NAV_IDS = {R.id.settingsNavLook, R.id.settingsNavClock, R.id.settingsNavWallpaper,
            R.id.settingsNavApps, R.id.settingsNavRemote, R.id.settingsNavSystem};
    private static final int[] NAV_LABELS = {R.string.settings_look, R.string.settings_clock, R.string.settings_wallpaper,
            R.string.settings_apps, R.string.settings_remote, R.string.settings_system};
    private static final int[] NAV_ICONS = {R.drawable.ic_page_look, R.drawable.ic_page_clock, R.drawable.ic_page_wallpaper,
            R.drawable.ic_page_apps, R.drawable.ic_page_remote, R.drawable.ic_page_system};

    SharedPreferences prefs;
    private final TextView[] nav = new TextView[NAV_IDS.length];
    private TextView heading, hint;
    private ScrollView scroll;
    private LinearLayout rows;
    private Stack stack;
    /** Each category's rows once built; null makes the page be built again with what is true now. */
    private final LinearLayout[] pages = new LinearLayout[NAV_IDS.length];
    private final Runnable ahead = this::buildAhead;
    private int page = -1;
    private Runnable settled;
    /** Set while a picker or a message covers the page: the row to return to. */
    private int returnRow = -1;
    /** Removing the focused row hands focus to a category; that must not switch the page. */
    private boolean rebuilding;
    private boolean moving;

    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        moving = Config.load(this).animations && android.animation.ValueAnimator.areAnimatorsEnabled();
        LinearLayout root = new LinearLayout(this);
        root.setPadding(dp(44), dp(30), dp(44), dp(22));
        LinearLayout left = column();
        TextView title = SettingsStyle.text(this, getString(R.string.launcher_settings), 27, 0xFFFFFFFF);
        title.setPadding(dp(26), 0, 0, dp(16));
        left.addView(title);
        LinearLayout sheet = column();
        sheet.setBackground(FrostedPage.panel(this));
        sheet.setPadding(dp(8), dp(8), dp(8), dp(8));
        left.addView(sheet, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < nav.length; i++) {
            final int index = i;
            TextView item = SettingsStyle.button(this, getString(NAV_LABELS[i]));
            item.setId(NAV_IDS[i]);
            item.setPadding(dp(18), 0, dp(10), 0);
            item.setCompoundDrawablesRelativeWithIntrinsicBounds(NAV_ICONS[i], 0, 0, 0);
            item.setCompoundDrawablePadding(dp(12));
            item.setOnFocusChangeListener((view, focused) -> { if (focused && !rebuilding) settle(index); });
            item.setOnClickListener(view -> enter(index));
            item.setOnKeyListener((view, code, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { enter(index); return true; }
                return code == KeyEvent.KEYCODE_DPAD_LEFT;
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(46));
            if (i > 0) params.topMargin = dp(3);
            sheet.addView(item, params);
            nav[i] = item;
        }
        root.addView(left, new LinearLayout.LayoutParams(dp(208), -1));
        LinearLayout right = column();
        heading = SettingsStyle.text(this, "", 21, 0xFFFFFFFF);
        heading.setPadding(dp(26), dp(5), 0, dp(20));
        right.addView(heading);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        rows = column();
        stack = new Stack(this);
        stack.addView(rows);
        scroll.addView(stack, new FrameLayout.LayoutParams(-1, -2));
        // The sheet is as tall as its rows until they fill the page; then it scrolls.
        // Its margin keeps the rows clear of the round corners, which would cost a clip on every frame.
        FrameLayout space = new FrameLayout(this), glass = new FrameLayout(this);
        glass.setBackground(FrostedPage.panel(this));
        glass.setPadding(dp(8), dp(8), dp(8), dp(8));
        glass.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        space.addView(glass, new FrameLayout.LayoutParams(-1, -2));
        right.addView(space, new LinearLayout.LayoutParams(-1, 0, 1));
        // What the focused row does, in one place instead of under every row.
        hint = SettingsStyle.text(this, getString(R.string.settings_hint), 15, 0xD9FFFFFF);
        hint.setPadding(dp(26), dp(10), dp(26), 0);   // level with the rows' text
        hint.setMinLines(1);
        hint.setMaxLines(2);
        right.addView(hint);
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, -1, 1);
        rightParams.leftMargin = dp(22);
        root.addView(right, rightParams);
        FrameLayout whole = new FrameLayout(this);
        whole.setBackground(FrostedPage.background());
        whole.addView(root, new FrameLayout.LayoutParams(-1, -1));
        FocusGlide glide = new FocusGlide(this, whole, scroll, moving);
        setContentView(whole);
        whole.getViewTreeObserver().addOnGlobalFocusChangeListener((before, now) -> { if (now != null) mark(); });
        getWindow().setBackgroundDrawable(null);   // the page covers it
        nav[0].requestFocus();
        show(0);
        nav[0].postDelayed(ahead, AHEAD_MS);
        if (!moving) return;
        // The page arrives as one piece.
        rows.animate().cancel();
        rows.setAlpha(1);
        rows.setTranslationY(0);
        for (View part : new View[]{root, glide}) {
            part.setAlpha(0);
            part.setTranslationY(dp(RISE));
            part.animate().alpha(1).translationY(0).setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).withLayer().start();
        }
    }

    /** Up and Down stay in the list: past its ends, Android would pick a category beside it and switch the page. */
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        nav[0].removeCallbacks(ahead);   // not while something moves
        nav[0].postDelayed(ahead, AHEAD_MS);
        boolean down = event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN;
        if (event.getAction() == KeyEvent.ACTION_DOWN && (down || event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP)
                && rows.hasFocus()) {
            int row = focusedRow();
            if (down ? row == rowCount() - 1 : row == 0) return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override protected void onDestroy() {
        nav[0].removeCallbacks(ahead);
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (returnRow >= 0) reopen(returnRow);
        else if (rows.hasFocus()) nav[page].requestFocus();
        else super.onBackPressed();
    }

    /** Another screen may have changed what a row here shows. */
    @Override protected void onRestart() {
        super.onRestart();
        for (int i = 0; i < pages.length; i++) {
            if (i == page || pages[i] == null) continue;
            stack.removeView(pages[i]);
            pages[i] = null;
        }
        nav[0].postDelayed(ahead, AHEAD_MS);
        if (returnRow >= 0) return;
        int row = focusedRow();
        if (row >= 0) reopen(row);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_THEME && result == RESULT_OK) { setResult(RESULT_OK); finish(); }
    }

    // ---- pages -------------------------------------------------------------------------------------

    /** Builds the page once the focus rests on its category, so passing over one costs nothing. */
    private void settle(int index) {
        nav[0].removeCallbacks(settled);
        settled = () -> show(index);
        nav[0].postDelayed(settled, SETTLE_MS);
    }

    /** Into the page, without waiting for it. */
    private void enter(int index) {
        nav[0].removeCallbacks(settled);
        show(index);
        focusRow(0);
    }

    /** The category's fill stands in for the outline while that is in the page; both at once left it behind for a moment. */
    private void mark() {
        boolean inPage = getCurrentFocus() != null && rows.hasFocus();
        for (int i = 0; i < nav.length; i++) nav[i].setBackground(SettingsStyle.line(this, inPage && i == page ? 0x26FFFFFF : 0));
    }

    private void show(int index) {
        if (page == index && returnRow < 0) return;
        boolean back = returnRow >= 0;   // out of a list, the way it came
        page = index;
        returnRow = -1;
        mark();
        if (pages[index] == null) build(index);
        put(pages[index], getString(NAV_LABELS[index]), back ? -SIDE : 0, back ? 0 : RISE);
        heading.setVisibility(View.INVISIBLE);   // the category on the left names the page; the space keeps both sheets level
    }

    /** One page that is not there yet, between two keys; the next one a moment later. */
    private void buildAhead() {
        for (int i = 0; i < pages.length; i++) {
            if (pages[i] != null || i == page) continue;
            build(i);
            pages[i].setVisibility(View.INVISIBLE);   // measured and in place, so showing it later only draws it
            stack.addView(pages[i]);
            nav[0].postDelayed(ahead, NEXT_MS);
            return;
        }
    }

    private void build(int index) {
        LinearLayout shown = rows;
        rows = pages[index] = column();
        fill(index);
        rows = shown;
    }

    private void fill(int index) {
        Config config = Config.load(this);
        if (index == 0) look(config);
        else if (index == 1) clock(config);
        else if (index == 2) wallpaper(config);
        else if (index == 3) apps(config);
        else if (index == 4) remote(config);
        else system();
    }

    private void look(Config config) {
        numbers(0, R.string.settings_columns, R.string.settings_columns_help, "columns", config.columns,
                new int[]{4, 5, 6}, null);
        numbers(0, R.string.settings_dock_opacity, R.string.settings_dock_opacity_help, Config.DOCK_OPACITY_KEY,
                config.dockOpacity, new int[]{30, 40, 70}, getResources().getStringArray(R.array.settings_opacity_levels));
        numbers(R.id.personalFrostChoice, R.string.dock_blur_setting, R.string.settings_blur_help, FrostedDock.BLUR_KEY,
                prefs.getInt(FrostedDock.BLUR_KEY, 2), new int[]{0, 2}, onOff());
        numbers(0, R.string.focus_glow_setting, R.string.settings_glow_help, FrostedDock.GLOW_KEY,
                prefs.getInt(FrostedDock.GLOW_KEY, 150), new int[]{0, 150}, onOff());
        numbers(0, R.string.settings_focus_swing, R.string.settings_focus_swing_help, FontHomeActivity.SWING_KEY,
                prefs.getInt(FontHomeActivity.SWING_KEY, FontHomeActivity.SWING), new int[]{0, FontHomeActivity.SWING}, onOff());
        toggle(0, R.string.settings_animations, R.string.settings_animations_help, config.animations,
                on -> { prefs.edit().putBoolean("animations", on == 1).apply(); changed(); });
    }

    private void clock(Config config) {
        choice(0, getString(R.string.settings_clock_format), getString(R.string.settings_clock_format_help),
                new String[]{getString(R.string.clock_format_12), getString(R.string.clock_format_24)},
                ClockFormat.is24(this, config.clockFormat) ? 1 : 0, value -> {
                    prefs.edit().putString(Config.CLOCK_FORMAT_KEY, value == 1 ? "24" : "12").apply();
                    changed();
                });
        numbers(0, R.string.idle_clock_choice, R.string.settings_idle_help, "home_idle_clock_minutes",
                config.homeIdleClockMinutes, new int[]{0, 5, 10, 30}, minutes(getString(R.string.state_off), 5, 10, 30));
        choice(R.id.personalIdleChoice, getString(R.string.settings_idle_style), getString(R.string.settings_idle_style_help),
                getResources().getStringArray(R.array.settings_idle_styles), prefs.getInt(IdleScreen.KEY, IdleScreen.PHOTO),
                value -> { prefs.edit().putInt(IdleScreen.KEY, value).apply(); changed(); });
        choice(R.id.personalDriftChoice, getString(R.string.settings_drift), getString(R.string.settings_drift_help), onOff(),
                prefs.getBoolean(ClockScene.DRIFT_KEY, false) ? 1 : 0,
                on -> { prefs.edit().putBoolean(ClockScene.DRIFT_KEY, on == 1).apply(); changed(); });
        choice(R.id.personalShowcaseChoice, getString(R.string.settings_showcase), getString(R.string.settings_showcase_help), onOff(),
                prefs.getBoolean(WallpaperPlayer.SHOWCASE_KEY, true) ? 1 : 0,
                on -> { prefs.edit().putBoolean(WallpaperPlayer.SHOWCASE_KEY, on == 1).apply(); changed(); });
        choice(R.id.personalWeatherChoice, getString(R.string.settings_weather), getString(R.string.settings_weather_help), onOff(),
                prefs.getBoolean(WeatherCapsule.KEY, true) ? 1 : 0,
                on -> { prefs.edit().putBoolean(WeatherCapsule.KEY, on == 1).apply(); changed(); });
        SharedPreferences weather = getSharedPreferences("weather", MODE_PRIVATE);
        String[] names = getResources().getStringArray(R.array.place_names), spots = getResources().getStringArray(R.array.place_spots);
        int place = java.util.Arrays.asList(spots).indexOf(weather.getString(WeatherCapsule.CHOSEN, ""));
        action(R.id.personalPlaceChoice, getString(R.string.settings_place), getString(R.string.settings_place_help),
                place >= 0 ? names[place] : getString(weather.contains("place") ? R.string.place_automatic : R.string.place_missing),
                () -> pickPlace(weather, names, spots, place));
    }

    /** A region first, then its places; the names of all regions follow each other in one list. */
    private void pickPlace(SharedPreferences weather, String[] names, String[] spots, int place) {
        String[] regions = getResources().getStringArray(R.array.place_regions);
        int[] counts = getResources().getIntArray(R.array.place_counts);
        cover(getString(R.string.settings_place));
        action(R.id.settingsOption, getString(R.string.place_automatic), "", place < 0 ? "✓" : " ", () -> {
            weather.edit().remove(WeatherCapsule.CHOSEN).apply();
            WeatherCapsule.forget();
            changed();
            onBackPressed();
        });
        int chosen = 0;
        for (int i = 0, from = 0; i < regions.length; from += counts[i++]) {
            final int first = from;
            String region = regions[i];
            String[] places = java.util.Arrays.copyOfRange(names, first, first + counts[i]);
            boolean here = place >= first && place < first + places.length;
            if (here) chosen = i + 1;
            action(R.id.settingsOption, region, "", here ? names[place] : "", () -> pick(region, places, here ? place - first : -1, value -> {
                weather.edit().putString(WeatherCapsule.CHOSEN, spots[first + value]).apply();
                WeatherCapsule.forget();
                changed();
            }));
        }
        focusRow(chosen);
    }

    private void wallpaper(Config config) {
        String chosen = prefs.getString(ThemeLibrary.wallpaperKey(this), null);
        action(R.id.personalGalleryChoice, getString(R.string.gallery_title), getString(R.string.settings_wallpaper_help),
                getString("none".equals(chosen) ? R.string.wallpaper_none
                        : chosen == null && config.wallpaperRotationMinutes > 0 ? R.string.gallery_all : R.string.gallery_one),
                () -> startActivity(new Intent(this, WallpaperGalleryActivity.class)));
        Intent phone = WallpaperGalleryActivity.phoneTransfer(this);
        if (phone != null) open(R.id.personalTransferChoice, R.string.settings_transfer, R.string.settings_transfer_help, phone);
        int[] every = {0, 10, 30, 60};
        // A fixed picture and None do not rotate, whatever interval is kept for later.
        int now = chosen != null ? 0 : nearest(every, config.wallpaperRotationMinutes);
        choice(0, getString(R.string.rotation_choice), getString(R.string.settings_rotation_help),
                minutes(getString(R.string.rotation_none), 10, 30, 60), now, index -> {
            SharedPreferences.Editor edit = prefs.edit().putInt("wallpaper_rotation_minutes", every[index]);
            // An interval resumes the collection after a fixed picture or None; without one the picture stays as it is.
            if (index > 0) edit.remove(ThemeLibrary.wallpaperKey(this));
            edit.apply();
            boolean none = "none".equals(prefs.getString(ThemeLibrary.wallpaperKey(this), null));
            LinearLayout gallery = findViewById(R.id.personalGalleryChoice);
            if (gallery != null) ((TextView) gallery.getChildAt(gallery.getChildCount() - 1)).setText(getString(
                    index > 0 ? R.string.gallery_all : none ? R.string.wallpaper_none : R.string.gallery_one) + "   ›");
            changed();
        });
        choice(0, getString(R.string.rotation_order), getString(R.string.settings_order_help),
                new String[]{getString(R.string.rotation_sequential), getString(R.string.rotation_shuffle)},
                WallpaperRotation.ORDER_SHUFFLE.equals(config.wallpaperOrder) ? 1 : 0, value -> {
                    prefs.edit().putString("wallpaper_order", value == 1 ? WallpaperRotation.ORDER_SHUFFLE : WallpaperRotation.ORDER_SEQUENTIAL).apply();
                    changed();
                });
    }

    private void apps(Config config) {
        action(0, getString(R.string.reorder), getString(R.string.settings_reorder_help), "", () -> {
            setResult(RESULT_OK, new Intent().putExtra(LauncherSettingsActivity.EXTRA_REORDER, true));
            finish();
        });
        if (config.dockRow) action(0, getString(R.string.settings_dock_edit), getString(R.string.settings_dock_edit_help), "", () -> {
            setResult(RESULT_OK, new Intent().putExtra(LauncherSettingsActivity.EXTRA_REORDER, true)
                    .putExtra(LauncherSettingsActivity.EXTRA_DOCK, true));
            finish();
        });
        if (config.openOnStartChoice) {
            String app = prefs.getString(OpenOnStart.KEY, "");
            action(0, getString(R.string.open_on_start_label), "", app.isEmpty() ? getString(R.string.off) : label(app),
                    () -> pickApp(getString(R.string.open_on_start_label), OpenOnStart.KEY, false));
        }
        if (ThemeLibrary.hasPacks(this)) action(R.id.personalThemesChoice, getString(R.string.theme_library_title), "", "",
                () -> startActivityForResult(new Intent(this, ThemeLibraryActivity.class), PICK_THEME));
    }

    /** The remote's buttons; Sony lists its six app buttons instead. */
    void remote(Config config) {
        String[] presses = getString(R.string.remote_press_names).split("\\|");
        List<String> names = new ArrayList<>(config.remoteKeyNames);
        // The remote's own Input button; it reaches Home unless the remote sends it to the TV by infrared.
        if (!names.isEmpty()) names.add(KeyEvent.KEYCODE_TV_INPUT + ":" + getString(R.string.remote_input_key));
        for (String entry : names) {
            int separator = entry.lastIndexOf(':');
            if (separator <= 0 || entry.startsWith("hold:")) continue;
            String key = entry.substring(0, separator).trim();
            if (key.startsWith("KEYCODE_")) key = "" + KeyEvent.keyCodeFromString(key);
            if (!RemoteKeys.validChoiceKey(key)) continue;
            for (int press = 0; press < 2; press++) {
                String name = getString(R.string.settings_remote_row, entry.substring(separator + 1), presses[press]);
                String choice = RemoteKeys.CHOICES_PREFIX + (press == 0 ? "" : "hold:") + key;
                String app = prefs.getString(choice, null);
                if (app == null) app = themeApp(config, (press == 0 ? "" : "hold:") + key);
                action(0, name, "", app == null ? getString(R.string.wallpaper_theme_default) : label(app),
                        () -> pickApp(name, choice, true));
            }
        }
        if (rows.getChildCount() == 0) message(getString(R.string.not_available));
    }

    /** The app a theme's app_keys gives a button, so the row names it instead of only saying "default". */
    static String themeApp(Config config, String key) {
        for (String entry : config.appKeys) {
            if (entry.startsWith(key + ":")) return entry.substring(key.length() + 1).trim();
        }
        return null;
    }

    private void system() {
        open(R.id.personalInfoChoice, R.string.system_info_title, R.string.settings_info_help,
                new Intent(this, SystemInfoActivity.class));
        String[] actions = getResources().getStringArray(R.array.profile_actions);
        action(R.id.personalBackupChoice, actions[0], getString(R.string.settings_backup_help), "", () -> {
            try { HomeProfile.backup(this); toast(getString(R.string.profile_saved)); }
            catch (Exception failure) { toast(getString(R.string.profile_failed, failure.getMessage())); }
        });
        action(0, actions[1], getString(R.string.confirm_profile_restore), "", () ->
                confirm(actions[1], R.string.confirm_profile_restore, this::restoreBackup));
        if (HomeKeyService.canOpenPowerMenu()) action(0, getString(R.string.settings_restart), getString(R.string.settings_restart_help), "",
                HomeKeyService::openPowerMenu);
        open(0, R.string.tv_settings, R.string.settings_tv_help, SystemSettings.intent(this, Settings.ACTION_SETTINGS));
    }

    // ---- pickers -----------------------------------------------------------------------------------

    void pickApp(String title, String key, boolean remote) {
        PackageManager pm = getPackageManager();
        List<String[]> found = new ArrayList<>();
        for (ResolveInfo info : pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            String name = info.activityInfo.packageName;
            boolean seen = name.equals(getPackageName());
            for (String[] app : found) seen |= app[1].equals(name);
            if (!seen) found.add(new String[]{info.loadLabel(pm).toString(), name});
        }
        Collections.sort(found, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        if (remote && TasksShortcut.tasks(this) != null) {
            found.add(0, new String[]{getString(R.string.tasks_button), TasksShortcut.TARGET});
        }
        String[] labels = new String[found.size() + 1];
        labels[0] = getString(remote ? R.string.wallpaper_theme_default : R.string.off);
        String current = prefs.getString(key, null);
        int checked = current == null ? 0 : -1;
        for (int i = 0; i < found.size(); i++) {
            labels[i + 1] = found.get(i)[0];
            if (found.get(i)[1].equals(current)) checked = i + 1;
        }
        pick(title, labels, checked, value -> {
            if (value == 0) prefs.edit().remove(key).apply();
            else {
                if (!remote) OpenOnStart.skipThisBoot(this);
                prefs.edit().putString(key, found.get(value - 1)[1]).apply();
            }
            changed();
            if (remote) { HomeKeyService.reloadAppKeys(); InputKeyService.reloadAppKeys(); }
        });
    }

    private void pick(int title, String[] labels, int checked, IntConsumer picked) {
        pick(getString(title), labels, checked, picked);
    }

    /** A list in place of the page; picking or Back returns to the row it came from. */
    private void pick(String title, String[] labels, int checked, IntConsumer picked) {
        cover(title);
        for (int i = 0; i < labels.length; i++) {
            final int value = i;
            action(R.id.settingsOption, labels[i], "", i == checked ? "✓" : " ", () -> {
                picked.accept(value);
                onBackPressed();
            });
        }
        focusRow(Math.max(0, checked));
    }

    private void confirm(String title, int question, Runnable yes) {
        cover(title);
        message(getString(question));
        action(0, getString(android.R.string.cancel), "", "", this::onBackPressed);
        action(0, getString(android.R.string.ok), "", "", yes);
        focusRow(0);
    }

    private void restoreBackup() {
        try {
            HomeProfile.restoreLocal(this);
            HomeKeyService.reloadProfile();
            InputKeyService.reloadProfile();
            setResult(RESULT_OK);
            finish();
        } catch (Exception failure) {
            toast(getString(R.string.profile_failed, failure.getMessage()));
            onBackPressed();
        }
    }

    // ---- rows --------------------------------------------------------------------------------------

    void cover(String title) {
        if (returnRow < 0) returnRow = Math.max(0, focusedRow());   // one opened from another returns to the page's row
        pages[page] = null;   // what is picked here changes a row of it
        put(column(), title, SIDE, 0);
    }

    /** @param x,y where the new rows come from, in dp */
    private void put(LinearLayout next, String title, int x, int y) {
        heading.setText(title);
        heading.setVisibility(View.VISIBLE);
        rebuilding = true;
        rows.animate().cancel();
        LinearLayout old = rows;
        rows = next;
        next.setVisibility(View.VISIBLE);
        if (next.getParent() == null) stack.addView(next);
        if (java.util.Arrays.asList(pages).contains(old)) { if (old != next) old.setVisibility(View.INVISIBLE); }
        else if (old != next) stack.removeView(old);
        stack.requestLayout();
        rebuilding = false;
        scroll.scrollTo(0, 0);
        hint.setText(R.string.settings_hint);
        rows.animate().cancel();
        rows.setAlpha(1);
        rows.setTranslationX(0);
        rows.setTranslationY(0);
        if (!moving) return;
        rows.setAlpha(0);
        rows.setTranslationX(dp(x));
        rows.setTranslationY(dp(y));
        rows.animate().alpha(1).translationX(0).translationY(0).setDuration(SettingsStyle.MOVE_MS)
                .setInterpolator(SettingsStyle.CURVE).withLayer().start();
    }

    void reopen(int row) {
        int current = page;
        pages[page] = null;
        page = -1;
        show(current);
        focusRow(row);
    }

    int focusedRow() {
        int index = 0;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            if (!row.isFocusable()) continue;
            if (row.hasFocus()) return index;
            index++;
        }
        return -1;
    }

    private int rowCount() {
        int count = 0;
        for (int i = 0; i < rows.getChildCount(); i++) if (rows.getChildAt(i).isFocusable()) count++;
        return count;
    }

    void focusRow(int wanted) {
        View last = null;
        for (int i = 0, index = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            if (!row.isFocusable()) continue;
            last = row;
            if (index++ == wanted) break;
        }
        if (last != null) last.requestFocus();
    }

    void message(String text) {
        TextView view = SettingsStyle.text(this, text, 15, 0xCCFFFFFF);
        view.setPadding(dp(18), dp(10), dp(18), dp(10));
        rows.addView(view);
    }

    private LinearLayout row(int id, String title, String help) {
        LinearLayout row = new LinearLayout(this);
        if (id != 0) row.setId(id);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(5), dp(7), dp(5));   // a track ends as far from the side as from the top: one centre for all its rounds
        row.setMinimumHeight(dp(48));
        row.setBackground(SettingsStyle.line(this, 0));
        row.setFocusable(true);
        row.setClickable(true);
        row.setOnFocusChangeListener((view, focused) -> {
            if (focused) hint.setText(help.isEmpty() ? getString(R.string.settings_hint) : help);
            else if (!rows.hasFocus()) hint.setText(R.string.settings_hint);
        });
        LinearLayout.LayoutParams wordParams = new LinearLayout.LayoutParams(0, -2, 1);
        wordParams.rightMargin = dp(14);
        row.addView(SettingsStyle.text(this, title, 16, 0xFFFFFFFF), wordParams);
        if (rows.getChildCount() > 0) {
            View rule = new View(this);
            rule.setBackgroundColor(0x1FFFFFFF);
            LinearLayout.LayoutParams thin = new LinearLayout.LayoutParams(-1, Math.max(1, dp(.75f)));
            thin.setMargins(dp(18), dp(2), dp(18), dp(2));
            rows.addView(rule, thin);
        }
        rows.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    void action(int id, String title, String help, String value, Runnable run) {
        LinearLayout row = row(id, title, help);
        TextView end = SettingsStyle.text(this, value.isEmpty() ? "›" : "✓".equals(value) || " ".equals(value) ? value : value + "   ›", 15, 0xD9FFFFFF);
        end.setPadding(0, 0, dp(11), 0);   // a track of values has round ends of its own and sits further out
        end.setMaxWidth(dp(260));
        end.setSingleLine(true);
        end.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        row.addView(end);
        row.setOnClickListener(view -> run.run());
        row.setOnKeyListener((view, code, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) { onBackPressed(); return true; }
            return code == KeyEvent.KEYCODE_DPAD_RIGHT;
        });
    }

    private void open(int id, int title, int help, Intent intent) {
        action(id, getString(title), getString(help), "", () -> {
            try { startActivity(intent); }
            catch (ActivityNotFoundException | SecurityException missing) { toast(getString(R.string.not_available)); }
        });
    }

    private void toggle(int id, int title, int help, boolean on, IntConsumer changed) {
        choice(id, getString(title), getString(help), onOff(), on ? 1 : 0, changed);
    }

    private void numbers(int id, int title, int help, String key, int current, int[] values, String[] labels) {
        String[] names = labels;
        if (names == null) names = new String[values.length];
        for (int i = 0; i < values.length; i++) if (names[i] == null) names[i] = "" + values[i];
        choice(id, getString(title), getString(help), names, nearest(values, current), index -> {
            prefs.edit().putInt(key, values[index]).apply();
            changed();
        });
    }

    /** A value from before the choices were fewer shows as the closest one; anything that is on never shows as off. */
    static int nearest(int[] values, int current) {
        int best = -1;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) return i;
            if (values[i] != 0 && (best < 0 || Math.abs(values[i] - current) < Math.abs(values[best] - current))) best = i;
        }
        return best;
    }

    /** A segmented value: Left and Right move it, OK steps through it; Left on the first value leaves the row. */
    private LinearLayout choice(int id, String title, String help, String[] labels, int selected, IntConsumer changed) {
        LinearLayout row = row(id, title, help);
        ChoiceTrack track = new ChoiceTrack(this);
        for (String label : labels) {
            TextView option = SettingsStyle.text(this, label, 14, 0xCCFFFFFF);
            option.setId(R.id.settingsOption);
            option.setGravity(Gravity.CENTER);
            option.setMinWidth(dp(40));
            option.setPadding(dp(10), 0, dp(10), 0);
            option.setSingleLine(true);
            track.addView(option, new LinearLayout.LayoutParams(-2, dp(28)));
        }
        row.addView(track);
        int[] current = {selected};
        track.choose(selected, false);
        IntConsumer move = index -> { current[0] = index; track.choose(index, moving); changed.accept(index); };
        row.setOnClickListener(view -> move.accept((current[0] + 1) % labels.length));
        row.setOnKeyListener((view, code, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (current[0] > 0) move.accept(current[0] - 1);
                else if (event.getRepeatCount() == 0) nav[page].requestFocus();
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (current[0] < labels.length - 1) move.accept(current[0] + 1);
                return true;
            }
            return false;
        });
        return row;
    }

    /** All built pages over each other, as tall as the one that shows. */
    private final class Stack extends ViewGroup {
        Stack(android.content.Context context) { super(context); }

        @Override protected void onMeasure(int width, int height) {
            int wide = MeasureSpec.getSize(width);
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            }
            setMeasuredDimension(wide, rows.getMeasuredHeight());
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.layout(0, 0, child.getMeasuredWidth(), child.getMeasuredHeight());
            }
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private String[] onOff() { return new String[]{getString(R.string.state_off), getString(R.string.state_on)}; }

    private String[] minutes(String none, int... values) {
        String[] labels = new String[values.length + 1];
        labels[0] = none;
        for (int i = 0; i < values.length; i++) labels[i + 1] = getString(R.string.settings_minutes, values[i]);
        return labels;
    }

    String label(String name) {
        if (TasksShortcut.TARGET.equals(name)) return getString(R.string.tasks_button);
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(name, 0)).toString();
        } catch (PackageManager.NameNotFoundException gone) { return name; }
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    /** Home rebuilds when it next resumes because this count moved. */
    private void changed() {
        setResult(RESULT_OK);
        prefs.edit().putLong(Config.SETTINGS_REVISION_KEY, prefs.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    private int dp(float value) { return SettingsStyle.dp(this, value); }
}
