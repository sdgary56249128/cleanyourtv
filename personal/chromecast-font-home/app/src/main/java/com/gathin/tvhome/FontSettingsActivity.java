package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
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
public final class FontSettingsActivity extends Activity {
    private static final int PICK_THEME = 71;
    private static final int THEME = -1;
    private static final int[] NAV_IDS = {R.id.settingsNavLook, R.id.settingsNavClock, R.id.settingsNavWallpaper,
            R.id.settingsNavApps, R.id.settingsNavRemote, R.id.settingsNavSystem};
    private static final int[] NAV_LABELS = {R.string.settings_look, R.string.settings_clock, R.string.settings_wallpaper,
            R.string.settings_apps, R.string.settings_remote, R.string.settings_system};
    private static final int[] NAV_ICONS = {R.drawable.ic_page_look, R.drawable.ic_page_clock, R.drawable.ic_page_wallpaper,
            R.drawable.ic_page_apps, R.drawable.ic_page_remote, R.drawable.ic_page_system};

    private SharedPreferences prefs;
    private final TextView[] nav = new TextView[NAV_IDS.length];
    private TextView heading, hint;
    private ScrollView scroll;
    private LinearLayout rows;
    private int page = -1;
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
        root.setBackground(FrostedPage.background());
        root.setPadding(dp(44), dp(30), dp(44), dp(22));
        LinearLayout left = column();
        TextView title = SettingsStyle.text(this, getString(R.string.launcher_settings), 27, 0xFFFFFFFF);
        title.setPadding(dp(14), 0, 0, dp(16));
        left.addView(title);
        LinearLayout sheet = column();
        sheet.setBackground(FrostedPage.panel(this));
        sheet.setPadding(dp(8), dp(8), dp(8), dp(8));
        left.addView(sheet, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < nav.length; i++) {
            final int index = i;
            TextView item = SettingsStyle.button(this, getString(NAV_LABELS[i]));
            item.setId(NAV_IDS[i]);
            item.setPadding(dp(14), 0, dp(10), 0);
            item.setCompoundDrawablesRelativeWithIntrinsicBounds(NAV_ICONS[i], 0, 0, 0);
            item.setCompoundDrawablePadding(dp(12));
            item.setOnFocusChangeListener((view, focused) -> { if (focused && !rebuilding) show(index); });
            item.setOnClickListener(view -> focusRow(0));
            item.setOnKeyListener((view, code, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { focusRow(0); return true; }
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
        heading.setPadding(dp(14), dp(5), 0, dp(20));
        right.addView(heading);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        rows = column();
        scroll.addView(rows);
        // The sheet is as tall as its rows until they fill the page; then it scrolls.
        // Its margin keeps the rows clear of the round corners, which would cost a clip on every frame.
        FrameLayout space = new FrameLayout(this), glass = new FrameLayout(this);
        glass.setBackground(FrostedPage.panel(this));
        glass.setPadding(dp(8), dp(8), dp(8), dp(8));
        glass.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        space.addView(glass, new FrameLayout.LayoutParams(-1, -2));
        right.addView(space, new LinearLayout.LayoutParams(-1, 0, 1));
        // What the focused row does, in one place instead of under every row.
        hint = SettingsStyle.text(this, getString(R.string.settings_hint), 13, 0xB3FFFFFF);
        hint.setPadding(dp(14), dp(10), dp(14), 0);
        hint.setMinLines(1);
        hint.setMaxLines(2);
        right.addView(hint);
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, -1, 1);
        rightParams.leftMargin = dp(22);
        root.addView(right, rightParams);
        setContentView(root);
        getWindow().setBackgroundDrawable(null);   // the page covers it
        nav[0].requestFocus();
        show(0);
    }

    /** Up and Down stay in the list: past its ends, Android would pick a category beside it and switch the page. */
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        boolean down = event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN;
        if (event.getAction() == KeyEvent.ACTION_DOWN && (down || event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP)
                && rows.hasFocus()) {
            int row = focusedRow();
            if (down ? row == rowCount() - 1 : row == 0) return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public void onBackPressed() {
        if (returnRow >= 0) reopen(returnRow);
        else if (rows.hasFocus()) nav[page].requestFocus();
        else super.onBackPressed();
    }

    /** Another screen may have changed what a row here shows. */
    @Override protected void onRestart() {
        super.onRestart();
        if (returnRow >= 0) return;
        int row = focusedRow();
        if (row >= 0) reopen(row);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PICK_THEME && result == RESULT_OK) { setResult(RESULT_OK); finish(); }
    }

    // ---- pages -------------------------------------------------------------------------------------

    private void show(int index) {
        if (page == index && returnRow < 0) return;
        page = index;
        returnRow = -1;
        for (int i = 0; i < nav.length; i++) nav[i].setBackground(SettingsStyle.line(this, i == index ? 0x26FFFFFF : 0));
        clear(getString(NAV_LABELS[index]));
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
                new int[]{4, 5, 6, 7}, null);
        numbers(0, R.string.rows_below_dock_label, R.string.settings_rows_help, Config.ROWS_BELOW_DOCK_KEY,
                config.rowsBelowDock, new int[]{0, 1, 2, 3}, null);
        numbers(0, R.string.settings_dock_opacity, R.string.settings_dock_opacity_help, Config.DOCK_OPACITY_KEY,
                config.dockOpacity, new int[]{30, 40, 50, 70, 100}, new String[]{"30%", "40%", "50%", "70%", "100%"});
        String[] levels = getResources().getStringArray(R.array.effect_levels);
        numbers(0, R.string.dock_blur_setting, R.string.settings_blur_help, FrostedDock.BLUR_KEY,
                prefs.getInt(FrostedDock.BLUR_KEY, 2), new int[]{0, 1, 2, 3}, levels);
        numbers(0, R.string.focus_glow_setting, R.string.settings_glow_help, FrostedDock.GLOW_KEY,
                prefs.getInt(FrostedDock.GLOW_KEY, 100), new int[]{0, 60, 100, 150}, levels);
        choice(R.id.personalHaloChoice, getString(R.string.settings_focus_style), getString(R.string.settings_focus_style_help),
                getResources().getStringArray(R.array.settings_focus_styles), prefs.getInt(GlassView.STYLE_KEY, 1),
                value -> { prefs.edit().putInt(GlassView.STYLE_KEY, value).apply(); changed(); });
        LinearLayout font = choice(R.id.personalFontChoice, getString(R.string.settings_font),
                getString(R.string.settings_font_help), getResources().getStringArray(R.array.settings_font_names),
                FontChoice.selected(this), value -> { FontChoice.select(this, value); setResult(RESULT_OK); });
        ViewGroup options = (ViewGroup) font.getChildAt(1);
        for (int i = 0; i < options.getChildCount(); i++) {
            Typeface face = FontChoice.face(this, i);
            if (face != null) ((TextView) options.getChildAt(i)).setTypeface(face);
        }
        toggle(0, R.string.settings_animations, R.string.settings_animations_help, config.animations,
                on -> { prefs.edit().putBoolean("animations", on == 1).apply(); changed(); });
    }

    private void clock(Config config) {
        String[] values = {"system", "12", "24"};
        choice(0, getString(R.string.settings_clock_format), getString(R.string.settings_clock_format_help),
                new String[]{getString(R.string.clock_format_system), getString(R.string.clock_format_12),
                        getString(R.string.clock_format_24)},
                java.util.Arrays.asList(values).indexOf(config.clockFormat), value -> {
                    prefs.edit().putString(Config.CLOCK_FORMAT_KEY, values[value]).apply();
                    changed();
                });
        numbers(0, R.string.idle_clock_choice, R.string.settings_idle_help, "home_idle_clock_minutes",
                prefs.getInt("home_idle_clock_minutes", THEME), new int[]{THEME, 0, 2, 5, 10, 30}, minutes(THEME, 0, 2, 5, 10, 30));
        choice(R.id.personalIdleChoice, getString(R.string.settings_idle_style), getString(R.string.settings_idle_style_help),
                getResources().getStringArray(R.array.settings_idle_styles), prefs.getInt(IdleScreen.KEY, IdleScreen.PHOTO),
                value -> { prefs.edit().putInt(IdleScreen.KEY, value).apply(); changed(); });
        boolean up = prefs.getBoolean(WallpaperPlayer.SHOWCASE_KEY, true);
        choice(R.id.personalShowcaseChoice, getString(R.string.settings_showcase), getString(R.string.settings_showcase_help),
                getResources().getStringArray(R.array.settings_up_choices), !up ? 0 : prefs.getBoolean(IdleScreen.UP_KEY, false) ? 2 : 1, value -> {
                    prefs.edit().putBoolean(WallpaperPlayer.SHOWCASE_KEY, value > 0).putBoolean(IdleScreen.UP_KEY, value == 2).apply();
                    changed();
                });
        choice(R.id.personalWeatherChoice, getString(R.string.settings_weather), getString(R.string.settings_weather_help), onOff(),
                prefs.getBoolean(WeatherCapsule.KEY, true) ? 1 : 0,
                on -> { prefs.edit().putBoolean(WeatherCapsule.KEY, on == 1).apply(); changed(); });
        SharedPreferences weather = getSharedPreferences("weather", MODE_PRIVATE);
        String[] names = getResources().getStringArray(R.array.place_names), spots = getResources().getStringArray(R.array.place_spots);
        int place = java.util.Arrays.asList(spots).indexOf(weather.getString(WeatherCapsule.CHOSEN, ""));
        String[] places = new String[names.length + 1];
        places[0] = getString(R.string.place_automatic);
        System.arraycopy(names, 0, places, 1, names.length);
        action(R.id.personalPlaceChoice, getString(R.string.settings_place), getString(R.string.settings_place_help),
                place >= 0 ? names[place] : getString(weather.contains("place") ? R.string.place_automatic : R.string.place_missing),
                () -> pick(R.string.settings_place, places, place + 1, value -> {
                    if (value == 0) weather.edit().remove(WeatherCapsule.CHOSEN).apply();
                    else weather.edit().putString(WeatherCapsule.CHOSEN, spots[value - 1]).apply();
                    WeatherCapsule.forget();
                    changed();
                }));
    }

    private void wallpaper(Config config) {
        String chosen = prefs.getString(Config.WALLPAPER_CHOICE_KEY, null);
        action(R.id.personalGalleryChoice, getString(R.string.gallery_title), getString(R.string.settings_wallpaper_help),
                getString(chosen == null ? R.string.gallery_all
                        : "none".equals(chosen) ? R.string.wallpaper_none : R.string.gallery_one),
                () -> startActivity(new Intent(this, WallpaperGalleryActivity.class)));
        Intent phone = WallpaperGalleryActivity.phoneTransfer(this);
        if (phone != null) open(R.id.personalTransferChoice, R.string.settings_transfer, R.string.settings_transfer_help, phone);
        numbers(0, R.string.rotation_choice, R.string.settings_rotation_help, "wallpaper_rotation_minutes",
                prefs.getInt("wallpaper_rotation_minutes", THEME), new int[]{THEME, 5, 15, 30, 60, 120},
                minutes(THEME, 5, 15, 30, 60, 120));
        String order = prefs.getString("wallpaper_order", null);
        String[] orders = {null, WallpaperRotation.ORDER_SEQUENTIAL, WallpaperRotation.ORDER_SHUFFLE};
        choice(0, getString(R.string.rotation_order), getString(R.string.settings_order_help),
                new String[]{getString(R.string.wallpaper_theme_default), getString(R.string.rotation_sequential),
                        getString(R.string.rotation_shuffle)}, java.util.Arrays.asList(orders).indexOf(order),
                value -> { prefs.edit().putString("wallpaper_order", orders[value]).apply(); changed(); });
        numbers(0, R.string.brightness_choice, R.string.settings_brightness_help, "wallpaper_dim",
                prefs.getInt("wallpaper_dim", THEME), new int[]{THEME, 90, 70, 50, 30, 15, 0},
                new String[]{getString(R.string.wallpaper_theme_default), "10%", "30%", "50%", "70%", "85%", "100%"});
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
        choice(R.id.personalKeepVpnChoice, getString(R.string.settings_keep_vpn), getString(R.string.settings_keep_vpn_help), onOff(),
                prefs.getBoolean(FontHomeActivity.KEEP_VPN_KEY, true) ? 1 : 0,
                on -> prefs.edit().putBoolean(FontHomeActivity.KEEP_VPN_KEY, on == 1).apply());
        boolean known = !getSharedPreferences("vpn", MODE_PRIVATE).getString(VpnSwitch.PASSWORD, "").isEmpty();
        action(R.id.personalVpnPasswordChoice, getString(R.string.settings_vpn_password), getString(R.string.settings_vpn_password_help),
                getString(known ? R.string.settings_vpn_password_set : R.string.settings_vpn_password_none), this::askPassword);
        if (config.openOnStartChoice) {
            String app = prefs.getString(OpenOnStart.KEY, "");
            action(0, getString(R.string.open_on_start_label), "", app.isEmpty() ? getString(R.string.off) : label(app),
                    () -> pickApp(getString(R.string.open_on_start_label), OpenOnStart.KEY, false));
        }
        if (ThemeLibrary.hasPacks(this)) action(R.id.personalThemesChoice, getString(R.string.theme_library_title), "", "",
                () -> startActivityForResult(new Intent(this, ThemeLibraryActivity.class), PICK_THEME));
    }

    private void remote(Config config) {
        String[] presses = getString(R.string.remote_press_names).split("\\|");
        for (String entry : config.remoteKeyNames) {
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
    private static String themeApp(Config config, String key) {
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

    private void pickApp(String title, String key, boolean remote) {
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

    /** Kept on this TV only: no profile or backup carries it. An empty answer removes it. */
    private void askPassword() {
        android.widget.EditText field = new android.widget.EditText(this);
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        int row = focusedRow();
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.settings_vpn_password).setView(field)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    getSharedPreferences("vpn", MODE_PRIVATE).edit().putString(VpnSwitch.PASSWORD, field.getText().toString().trim()).apply();
                    reopen(row);
                }).show();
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

    private void cover(String title) {
        returnRow = Math.max(0, focusedRow());
        clear(title);
    }

    private void clear(String title) {
        heading.setText(title);
        rebuilding = true;
        rows.removeAllViews();
        rebuilding = false;
        scroll.scrollTo(0, 0);
        hint.setText(R.string.settings_hint);
        rows.animate().cancel();
        if (!moving) return;
        rows.setAlpha(0);
        rows.setTranslationX(dp(14));
        rows.animate().alpha(1).translationX(0).setDuration(180).withLayer().start();
    }

    private void reopen(int row) {
        int current = page;
        page = -1;
        show(current);
        focusRow(row);
    }

    private int focusedRow() {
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

    private void focusRow(int wanted) {
        View last = null;
        for (int i = 0, index = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            if (!row.isFocusable()) continue;
            last = row;
            if (index++ == wanted) break;
        }
        if (last != null) last.requestFocus();
    }

    private void message(String text) {
        TextView view = SettingsStyle.text(this, text, 15, 0xCCFFFFFF);
        view.setPadding(dp(14), dp(10), dp(14), dp(10));
        rows.addView(view);
    }

    private LinearLayout row(int id, String title, String help) {
        LinearLayout row = new LinearLayout(this);
        if (id != 0) row.setId(id);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(5), dp(12), dp(5));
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
            thin.setMargins(dp(14), dp(2), dp(14), dp(2));
            rows.addView(rule, thin);
        }
        rows.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void action(int id, String title, String help, String value, Runnable run) {
        LinearLayout row = row(id, title, help);
        TextView end = SettingsStyle.text(this, value.isEmpty() ? "›" : "✓".equals(value) || " ".equals(value) ? value : value + "   ›", 14, 0xB3FFFFFF);
        end.setMaxWidth(dp(250));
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
        int selected = -1;
        if (names == null) names = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            if (names[i] == null) names[i] = "" + values[i];
            if (values[i] == current) selected = i;
        }
        choice(id, getString(title), getString(help), names, selected, index -> {
            SharedPreferences.Editor edit = prefs.edit();
            if (values[index] == THEME) edit.remove(key); else edit.putInt(key, values[index]);
            // Choosing a rotation interval resumes the collection after a fixed picture or None.
            if ("wallpaper_rotation_minutes".equals(key)) edit.remove(Config.WALLPAPER_CHOICE_KEY);
            edit.apply();
            changed();
        });
    }

    /** A segmented value: Left and Right move it, OK steps through it; Left on the first value leaves the row. */
    private LinearLayout choice(int id, String title, String help, String[] labels, int selected, IntConsumer changed) {
        LinearLayout row = row(id, title, help);
        LinearLayout track = new LinearLayout(this);
        track.setBackground(SettingsStyle.shape(this, 0x40000000, 17, 0));
        track.setPadding(dp(3), dp(3), dp(3), dp(3));
        for (String label : labels) {
            TextView option = SettingsStyle.text(this, label, 13, 0xB3FFFFFF);
            option.setId(R.id.settingsOption);
            option.setGravity(Gravity.CENTER);
            option.setMinWidth(dp(40));
            option.setPadding(dp(10), dp(5), dp(10), dp(5));
            option.setSingleLine(true);
            track.addView(option);
        }
        row.addView(track);
        int[] current = {selected};
        mark(track, selected);
        IntConsumer move = index -> { current[0] = index; mark(track, index); changed.accept(index); };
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

    private void mark(LinearLayout track, int selected) {
        for (int i = 0; i < track.getChildCount(); i++) {
            TextView option = (TextView) track.getChildAt(i);
            option.setSelected(i == selected);
            option.setTextColor(i == selected ? 0xFF101828 : 0xB3FFFFFF);
            option.setBackground(i == selected ? SettingsStyle.shape(this, 0xFFFFFFFF, 14, 0) : null);
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private String[] onOff() { return new String[]{getString(R.string.state_off), getString(R.string.state_on)}; }

    private String[] minutes(int... values) {
        String[] labels = new String[values.length];
        for (int i = 0; i < values.length; i++) labels[i] = values[i] == THEME ? getString(R.string.wallpaper_theme_default)
                : values[i] == 0 ? getString(R.string.off) : getString(R.string.settings_minutes, values[i]);
        return labels;
    }

    private String label(String name) {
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

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    private int dp(float value) { return SettingsStyle.dp(this, value); }
}
