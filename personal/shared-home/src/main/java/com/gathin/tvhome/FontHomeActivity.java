package com.gathin.tvhome;

import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.recyclerview.widget.RecyclerView;

/** The personal Home: glass clock, weather, top buttons, menus and the idle clock over the reference Home. */
public final class FontHomeActivity extends MainActivity {
    private RecyclerView grid;
    private WeatherCapsule weather;
    private HaloView halo;
    private boolean moving;
    private GlassMenu menu;
    private UsbButton usb;
    private IdleScreen idle;
    /** The focused app's name was over the dock when the idle clock came. */
    private boolean named;
    /** A key went down over the idle clock; the release of the one that opened it must not close it. */
    private boolean pressed;
    /** Left or Right over the idle clock went to another picture; it does not wake Home. */
    private boolean stepping;
    @Override protected void onCreate(Bundle state) {
        HomeProfile.recover(this);
        ThemeLibrary.removeUnbundledPacks(this);
        android.content.SharedPreferences prefs = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        HomeProfile.forgetRetired(prefs);
        if (!prefs.getBoolean("personal_custom_appearance_initialized", false)) {
            prefs.edit().putInt(FrostedDock.BLUR_KEY, 2)
                    .putInt(FrostedDock.GLOW_KEY, 150)
                    .putBoolean("personal_custom_appearance_initialized", true).apply();
        }
        if (!prefs.contains(WallpaperPlayer.SHOWCASE_KEY)) prefs.edit().putBoolean(WallpaperPlayer.SHOWCASE_KEY, true).apply();
        if (!prefs.contains("home_idle_clock_minutes")) prefs.edit().putInt("home_idle_clock_minutes", 10).apply();
        if (!prefs.contains(ClockScene.DRIFT_KEY)) prefs.edit().putBoolean(ClockScene.DRIFT_KEY, false).apply();
        // The layout is made for a dock at the lower edge; a theme or an old backup may still ask for rows below it.
        if (prefs.getInt(Config.ROWS_BELOW_DOCK_KEY, -1) != 0) prefs.edit().putInt(Config.ROWS_BELOW_DOCK_KEY, 0).apply();
        if (prefs.getInt(GlassView.STYLE_KEY, 0) != 1) prefs.edit().putInt(GlassView.STYLE_KEY, 1).apply();
        // The held Home key still opens the TV's own panel.
        String held = RemoteKeys.CHOICES_PREFIX + "hold:" + KeyEvent.KEYCODE_HOME;
        if (Config.load(this).homeLongPressHome && !prefs.contains(held)) {
            prefs.edit().putString(held, "notifications").apply();
            HomeKeyService.reloadAppKeys();
        }
        super.onCreate(state);
        if (state != null) later = state.getInt(RETURN_KEY);
        moving = Config.load(this).animations && android.animation.ValueAnimator.areAnimatorsEnabled();
        // The TV sleeps after the same ten minutes the idle clock may be set to; on Home the clock comes instead.
        findViewById(R.id.root).setKeepScreenOn(Config.load(this).homeIdleClockMinutes > 0);
        ((android.widget.TextView) findViewById(R.id.btnSettings))
                .setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_settings, 0, 0, 0);
        GlassClock.apply(this);
        // The focused app's name lies on the bare picture; its shadow reaches past the text's own box.
        GlassClock.shade(findViewById(R.id.heroName), 7, 0x80000000);
        ((android.view.ViewGroup) findViewById(R.id.hero)).setClipChildren(false);
        ((android.view.ViewGroup) findViewById(R.id.root)).setClipChildren(false);
        ClockZone.apply(findViewById(R.id.root));
        weather = new WeatherCapsule(this);
        weather.view().setOnClickListener(view -> openWeek());
        weather.view().setOnKeyListener((view, code, event) -> {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) return true;
            if (code != KeyEvent.KEYCODE_DPAD_RIGHT) return barKeys != null && barKeys.onKey(view, code, event);
            if (event.getAction() == KeyEvent.ACTION_DOWN) (beside != null && beside.isShown() ? beside : findViewById(R.id.btnWifi)).requestFocus();
            return true;
        });
        for (int id : new int[]{R.id.btnUsb, R.id.btnWifi, R.id.btnVpn}) {
            TextView button = findViewById(id);
            if (button != null) TopButtons.expand(button, moving);
        }
        if (starting >= 0) vpnStarting(starting);   // Home was made again meanwhile
        GlassView glass = findViewById(R.id.glass);
        FrameLayout root = findViewById(R.id.root);
        halo = new HaloView(this, glass);
        root.addView(halo, root.indexOfChild(glass), new FrameLayout.LayoutParams(1, 1));
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener(focusLight);
        grid = findViewById(R.id.grid);
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrollStateChanged(RecyclerView view, int state) {
                View focused = getCurrentFocus();
                if (state != RecyclerView.SCROLL_STATE_IDLE) halo.hold();
                else if (idle == null && focused != null && focused.getId() == R.id.card) halo.play(moving);
            }
        });
    }

    /** The VpnKind chosen in the menu that is not up yet, or -1. AdGuard needs about 25 s, which looks like nothing happened. */
    private static int starting = -1;
    private boolean closing;
    private static final long STARTING_MS = 60_000, STARTED_MS = 2000;
    private final Runnable giveUp = () -> vpnStarting(-1), closeCapsule = () -> {
        closing = false;
        TopButtons.hold(findViewById(R.id.btnVpn), false, moving);
        shadeCapsule();
    };

    /** Words over a bright picture need the weather capsule's shade; without them the button has its neighbours' glass. */
    private void shadeCapsule() {
        TextView button = findViewById(R.id.btnVpn);
        android.graphics.drawable.Drawable glass = findViewById(R.id.btnSettings).getBackground().getConstantState().newDrawable();
        if (TopButtons.held(button)) {
            android.graphics.drawable.StateListDrawable both = new android.graphics.drawable.StateListDrawable();
            both.addState(new int[]{android.R.attr.state_focused}, SettingsStyle.shape(this, 0xF5FFFFFF, 21, 0));
            both.addState(new int[0], WeatherCapsule.shade(this, 21));
            glass = both;
        }
        button.setBackground(glass);
    }

    /** Shows the VPN button as an open capsule until {@code kind} is up; -1 ends that. */
    private void vpnStarting(int kind) {
        TextView button = findViewById(R.id.btnVpn);
        if (button == null) return;
        starting = kind;
        button.removeCallbacks(giveUp);
        button.removeCallbacks(closeCapsule);
        closing = false;
        updateWifiLabel();
        TopButtons.hold(button, starting >= 0, moving);
        shadeCapsule();
        if (starting >= 0) button.postDelayed(giveUp, STARTING_MS);
    }

    @Override VpnFace vpnFace(android.net.LinkProperties link) {
        int kind = VpnKind.of(link);
        if (starting >= 0 && kind != starting) return VpnKind.STARTING[starting];
        starting = -1;
        settled(STARTED_MS);   // long enough to read that it is on
        return VpnKind.FACES[kind];
    }

    @Override VpnFace vpnDownFace() {
        if (starting < 0) settled(0);
        return starting >= 0 ? VpnKind.STARTING[starting] : null;
    }

    /** Closes the capsule once. It asks the button, not {@link #starting}: a second Home may have ended that first. */
    private void settled(long after) {
        TextView button = findViewById(R.id.btnVpn);
        if (closing || button == null || !TopButtons.held(button)) return;
        closing = true;
        button.removeCallbacks(giveUp);
        button.post(this::shadeCapsule);   // the new face brings its own
        button.postDelayed(closeCapsule, after);
    }

    @Override boolean dockTitleFollowsFocus() { return true; }

    /** Whether the focus frame swings about 5 % past its tile before it settles; 0 is off. */
    static final String SWING_KEY = "personal_focus_swing";
    static final int SWING = 2;

    @Override androidx.dynamicanimation.animation.SpringForce focusSpring() {
        int swing = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).getInt(SWING_KEY, SWING);
        return new androidx.dynamicanimation.animation.SpringForce().setStiffness(swing == 0 ? 440 : 300)
                .setDampingRatio(swing == 0 ? 1 : .7f);
    }

    @Override boolean headerScrollsAway() { return true; }

    private final ViewTreeObserver.OnGlobalFocusChangeListener focusLight = (before, now) -> {
        if (now == null || now.getId() != R.id.card) { halo.stop(); return; }
        // The same key may move the page: then the light waits for the end of that, instead of blooming twice.
        halo.hold();
        halo.post(() -> {
            if (idle == null && now.isFocused() && grid.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) halo.play(moving);
        });
    };

    @Override public void onTileFocused(int position, View card) {
        card.setNextFocusUpId(R.id.btnWifi);   // the same button from every tile, not the nearest
        super.onTileFocused(position, card);
        if (later != 0) {
            int button = later;
            later = 0;
            card.post(() -> { View view = findViewById(button); if (view != null && view.isShown()) view.requestFocus(); });
        }
        if (grid == null) return;
        if (idle != null) {   // the apps were loaded again behind the clock
            named = position < ((androidx.recyclerview.widget.GridLayoutManager) grid.getLayoutManager()).getSpanCount();
            for (int id : new int[]{R.id.glass, R.id.hero}) {
                View view = findViewById(id);
                view.animate().cancel();
                view.setAlpha(0);
            }
            if (halo != null) halo.stop();
            return;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        weather.start();
        column().animate().alpha(1).setDuration(SettingsStyle.MOVE_MS).start();
    }

    @Override protected void onPause() {
        weather.stop();
        wake(false);
        if (halo != null) halo.stop();
        closeMenu();
        View focused = getCurrentFocus();
        returnTo = focused != null && (focused.getParent() == findViewById(R.id.topButtons)
                || focused == weather.view()) ? focused.getId() : 0;
        super.onPause();
    }

    // ---- where the focus was ------------------------------------------------------------------------

    private static final String RETURN_KEY = "returnTo";
    /** The top button (or the weather) that had the focus when another screen opened, or 0 for a tile. */
    private int returnTo;
    /** The same in a Home that was made again: it starts on its tiles, which puts the page in place, and goes there next. */
    private int later;

    /** Settings that changed something make Home again; the focus still goes back to their button. */
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt(RETURN_KEY, returnTo);
    }

    /** Back from Settings or Wi-Fi the focus is on the button that opened it; only the Home key goes to the first app. */
    @Override boolean focusStaysOnReturn() {
        View button = returnTo == 0 ? null : findViewById(returnTo);
        returnTo = 0;
        return button != null && button.isShown() && (button.isFocused() || button.requestFocus());
    }

    @Override protected void onNewIntent(Intent intent) { closeMenu(); wake(false); returnTo = later = 0; super.onNewIntent(intent); }

    private void closeMenu() {
        if (menu != null) menu.close();
        menu = null;
    }

    /** The clock, the top buttons and the tiles; everything but the wallpaper and the focus light. */
    private View column() { return (View) ((View) findViewById(R.id.grid).getParent()).getParent(); }

    // ---- idle clock --------------------------------------------------------------------------------

    @Override boolean upOpensIdleClock() {
        return true;
    }

    /** Another window in front (a menu, a dialog) leaves it to the separate clock screen. */
    @Override boolean showIdleClock() {
        if (idle != null) return true;
        if (!hasWindowFocus()) return false;
        int style = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).getInt(IdleScreen.KEY, IdleScreen.PHOTO);
        idle = new IdleScreen(this, this::drawFrost, weather, style, Config.load(this).clockFormat, moving);
        ((FrameLayout) findViewById(R.id.root)).addView(idle, new FrameLayout.LayoutParams(-1, -1));
        if (halo != null) halo.stop();
        // The light leaves before its tile has moved from under it.
        findViewById(R.id.glass).animate().alpha(0).setDuration(moving ? 100 : 0).start();
        View name = findViewById(R.id.hero);
        named = name.getAlpha() > 0;
        name.animate().cancel();
        name.animate().alpha(0).setDuration(moving ? 300 : 0).start();
        column().animate().cancel();
        // The same way back as in wake: down and out, while the clock comes from above.
        column().animate().alpha(0).translationY(moving ? sink() : 0).setDuration(moving ? 600 : 0)
                .setInterpolator(SettingsStyle.CURVE).withLayer().start();
        idle.enter();
        wallpaper().watcher = idle::behindChanged;
        wallpaper().lift(true, moving ? 600 : 0);
        pressed = false;
        return true;
    }

    /** How far the tiles are below their place while the idle clock is up. */
    private float sink() { return 110 * getResources().getDisplayMetrics().density; }

    /** @param slide the clock slides up while the tiles rise; otherwise Home is simply there again */
    private void wake(boolean slide) {
        if (idle == null) return;
        IdleScreen old = idle;
        idle = null;
        wallpaper().watcher = null;
        if (wallpaper().stepped != null) {
            getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).edit().putString(ThemeLibrary.wallpaperKey(this), wallpaper().stepped).apply();
            wallpaper().stepped = null;
        }
        wallpaper().lift(false, slide && moving ? 600 : 0);
        View column = column(), glass = findViewById(R.id.glass), name = findViewById(R.id.hero), focused = getCurrentFocus();
        boolean tile = focused != null && focused.getId() == R.id.card;
        column.animate().cancel();
        glass.animate().cancel();
        name.animate().cancel();
        if (!slide || !moving) {
            old.remove();
            column.setTranslationY(0);
            column.setAlpha(1);
            glass.setAlpha(tile ? 1 : 0);
            name.setAlpha(named ? 1 : 0);
            return;
        }
        old.leave();
        if (column.getAlpha() < .05f) column.setTranslationY(sink());   // else it turns back from where it is
        column.animate().alpha(1).translationY(0).setDuration(600)
                .setInterpolator(SettingsStyle.CURVE).withLayer()
                .withEndAction(() -> wallpaper().glass()).start();
        if (named) name.animate().alpha(1).setDuration(550).start();
        // The light around the tile follows once the tile has stopped.
        if (tile) glass.animate().alpha(1).setStartDelay(480).setDuration(200)
                .withEndAction(() -> glass.animate().setStartDelay(0)).start();
        if (tile && halo != null) halo.play(true);
    }

    /** The key that wakes Home does nothing else, except for the volume. */
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (moving && event.getAction() == KeyEvent.ACTION_DOWN) QuickStart.go();
        later = 0;
        if (idle == null) return super.dispatchKeyEvent(event);
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE) return super.dispatchKeyEvent(event);
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (event.getAction() != KeyEvent.ACTION_DOWN) { if (stepping) return true; }
            else {
                if (event.getRepeatCount() > 0) return true;
                stepping = wallpaper().step(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                if (stepping) { HomeKeyService.keyOnHome(); idle.stepped(wallpaper().count); return true; }
            }
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            HomeKeyService.keyOnHome();
            if (event.getRepeatCount() == 0) pressed = true;
        } else if (event.getAction() == KeyEvent.ACTION_UP && pressed) wake(true);
        return true;
    }

    // ---- top buttons -------------------------------------------------------------------------------

    private View.OnKeyListener barKeys;
    /** The top button the weather was entered from. */
    private View beside;

    /** The weather is the one thing left of the buttons. */
    @Override void leftOfTopButtons(View button) {
        if (weather != null && weather.enter()) beside = button;
    }

    private void openWeek() {
        View week = week();
        if (week == null) return;
        closeMenu();
        // The free part of the page: right of the clock, between the buttons and the dock.
        View half = findViewById(R.id.ampm), bar = findViewById(R.id.topButtons);
        int[] at = new int[2];
        int gap = SettingsStyle.dp(this, 20), left = 0;
        for (View one : new View[]{findViewById(R.id.clock), half, weather.view()}) {
            if (!one.isShown()) continue;   // 24-hour time has no AM or PM
            one.getLocationOnScreen(at);
            left = Math.max(left, at[0] + one.getWidth() + gap);
        }
        bar.getLocationOnScreen(at);
        int x = left, y = at[1] + bar.getHeight() + SettingsStyle.dp(this, 8);
        menu = new GlassMenu(this, "", at[0] + bar.getWidth() - left);
        menu.show(weather.view(), week, weather.today, x, y, weather.ink());
    }

    private View week() { return weather.week(() -> pickRegion(false), back -> menu.back = back); }

    /** The weather's place without a way through the settings: a region, then its cities, in the same card; Back goes one page back. */
    private void pickRegion(boolean back) {
        String[] regions = getResources().getStringArray(R.array.place_regions), names = getResources().getStringArray(R.array.place_names);
        int[] counts = getResources().getIntArray(R.array.place_counts);
        int now = place();
        String automatic = getString(R.string.place_automatic), from = back ? region : null;
        menu.page(getString(R.string.settings_place));
        menu.back = this::backToWeek;
        menu.row(null, 0, automatic, now < 0 ? "✓" : "", () -> choosePlace(null, automatic));
        for (int i = 0, at = 0; i < regions.length; at += counts[i++]) {
            int first = at, count = counts[i];
            String name = regions[i];
            boolean here = now >= first && now < first + count;
            if (here && from == null) menu.start = name;
            menu.row(null, 0, name, (here ? names[now] + "   " : "") + "›", () -> pickCity(name, first, count));
        }
        if (from != null) menu.start = from;
        menu.turn(back);
    }

    /** The region whose cities were last open. */
    private String region;

    private void pickCity(String region, int first, int count) {
        String[] names = getResources().getStringArray(R.array.place_names), spots = getResources().getStringArray(R.array.place_spots);
        int now = place();
        this.region = region;
        menu.page(region);
        menu.back = () -> pickRegion(true);
        for (int i = first; i < first + count; i++) {
            String name = names[i], spot = spots[i];
            if (i == now) menu.start = name;
            menu.row(null, 0, name, i == now ? "✓" : "", () -> choosePlace(spot, name));
        }
        menu.turn(false);
    }

    private void backToWeek() {
        View week = week();
        if (week == null) menu.close(); else menu.read(week, weather.today);
    }

    /** The chosen place in the list, or -1 for automatic. */
    private int place() {
        return java.util.Arrays.asList(getResources().getStringArray(R.array.place_spots))
                .indexOf(getSharedPreferences("weather", MODE_PRIVATE).getString(WeatherCapsule.CHOSEN, ""));
    }

    private void choosePlace(String spot, String name) {
        GlassMenu card = menu;
        card.state(name, "…");
        weather.choose(spot, name, () -> {
            ClockZone.apply(findViewById(R.id.root));   // an automatic place may only be known now
            if (menu == card && card.showing()) backToWeek();
        });
        ClockZone.apply(findViewById(R.id.root));
    }

    @Override void addTopButtons(View.OnKeyListener keys) {
        barKeys = keys;
        usb = new UsbButton(this, keys, () -> {
            closeMenu();
            menu = usb.menu();
            if (menu != null) menu.show(usb.view());
        }, this::closeMenu);
        if (TasksShortcut.tasks(this) == null) return;
        TopButtons.addTasks(this, keys, () -> {
            Intent tasks = TasksShortcut.tasks(this);   // the choice may have changed since
            try { if (tasks == null) return; startActivity(tasks); } catch (ActivityNotFoundException | SecurityException updating) { return; }
            overridePendingTransition(0, 0);
            // The cards lie over the wallpaper, not over the tiles.
            column().animate().alpha(0).setDuration(SettingsStyle.LEAVE_MS).start();
        });
    }

    /** The reference list of HDMI ports, AV and live TV, in the glass of the other menus. */
    @Override void showInputs() {
        super.showInputs();
        dress();
        if (openPopup == null) return;
        // The reference menu opens to the right and runs into the edge of the screen; this one ends at its button, like the others.
        View button = findViewById(R.id.btnInputs);
        openPopup.update(button, button.getWidth() - openPopup.getWidth(), SettingsStyle.dp(this, 10), -1, -1);
    }

    /** The menu of a held tile. */
    @Override public void onTileLongPress(int position, View card) {
        if (openPopup != null) return;
        super.onTileLongPress(position, card);
        dress();
    }

    private void dress() {
        if (openPopup == null) return;
        GlassMenu.dress(this, openPopup, moving);
    }

    @Override int lastTopButton() { return findViewById(R.id.btnTasks) != null ? R.id.btnTasks : R.id.btnSettings; }

    /** A press opens Home's settings, holding OK the TV's own. */
    @Override void holdSettings() {
        try { startActivity(SystemSettings.intent(this, Settings.ACTION_SETTINGS)); }
        catch (ActivityNotFoundException | SecurityException missing) { Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show(); }
    }

    @Override void openNetworkPill() {
        closeMenu();
        GlassMenu wifi = new GlassMenu(this, getString(R.string.network_menu))
                .last(getDrawable(R.drawable.ic_settings), getString(R.string.network_open_settings), () -> super.openNetworkPill());
        fill(wifi);
        BroadcastReceiver heard = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) { if (wifi.showing()) fill(wifi); }
        };
        registerReceiver(heard, new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION));
        wifi.onDismiss(() -> unregisterReceiver(heard));
        menu = wifi;
        menu.show(findViewById(R.id.btnWifi));
        NearbyWifi.scan(this);
    }

    /** Android lets only its own settings join a network, so a choice opens that page and names what to pick. */
    private void fill(GlassMenu wifi) {
        String focused = wifi.focused();
        boolean inside = focused != null;
        wifi.clear();
        for (NearbyWifi one : NearbyWifi.list(this)) {
            wifi.row(new WifiSignal(one.arcs()), 0, one.name,
                    one.inUse ? getString(R.string.network_connected) : one.locked ? one.bands : getString(R.string.network_open, one.bands), () -> {
                        if (!one.inUse) Toast.makeText(this, getString(R.string.network_pick, one.name), Toast.LENGTH_LONG).show();
                        super.openNetworkPill();
                    });
        }
        if (inside) wifi.focus(focused);
    }

    @Override void openVpnPill() {
        closeMenu();
        int now = vpnNow(), active = now >= 0 ? now : starting;
        GlassMenu next = new GlassMenu(this, getString(R.string.vpn_menu));
        boolean any = false;
        for (int kind : new int[]{VpnKind.ADGUARD, VpnKind.TAILSCALE}) {
            VpnFace face = VpnKind.FACES[kind];
            Intent app = appIntent(face.app);
            if (app == null) continue;
            any = true;
            next.row(getDrawable(face.icon), face.color, getString(kind == VpnKind.ADGUARD ? R.string.vpn_adguard : R.string.vpn_tailscale),
                    getString(now == kind ? R.string.vpn_in_use : starting == kind ? R.string.vpn_connecting : now < 0 ? R.string.vpn_turn_on : R.string.vpn_change), () -> {
                        if (now == kind) startActivity(app);
                        else {
                            vpnStarting(kind);
                            VpnSwitch.to(this, kind, this::vpnNow, () -> { vpnStarting(-1); startActivity(app); });
                        }
                    });
        }
        if (!any) { super.openVpnPill(); return; }
        if (active >= 0) next.last(getDrawable(R.drawable.ic_vpn_off), getString(R.string.vpn_close), () -> {
            vpnStarting(-1);
            VpnSwitch.off(this, active, () -> {
                Intent app = appIntent(VpnSwitch.ADGUARD);
                if (app != null) startActivity(app);
            });
        });
        menu = next;
        menu.show(findViewById(R.id.btnVpn));
    }

    private Intent appIntent(String name) {
        Intent intent = getPackageManager().getLeanbackLaunchIntentForPackage(name);
        return intent != null ? intent : getPackageManager().getLaunchIntentForPackage(name);
    }

    /** The VpnKind that is up, or -1. */
    private int vpnNow() {
        ConnectivityManager manager = getSystemService(ConnectivityManager.class);
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities can = manager.getNetworkCapabilities(network);
            if (can != null && can.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return VpnKind.of(manager.getLinkProperties(network));
        }
        return -1;
    }

    @Override protected void onDestroy() {
        if (usb != null) usb.close();
        ViewTreeObserver tree = getWindow().getDecorView().getViewTreeObserver();
        if (halo != null && tree.isAlive()) tree.removeOnGlobalFocusChangeListener(focusLight);
        super.onDestroy();
    }
}
