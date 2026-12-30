package com.gathin.tvhome;

import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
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

/** Apply the selected font when Home and its app tiles are created. */
public final class FontHomeActivity extends MainActivity {
    private RecyclerView grid;
    private Typeface font;
    private WeatherCapsule weather;
    private HaloView halo;
    private boolean moving;
    private GlassMenu menu;
    private IdleScreen idle;
    /** The focused app's name was over the dock when the idle clock came. */
    private boolean named;
    /** A key went down over the idle clock; the release of the one that opened it must not close it. */
    private boolean pressed;
    /** Whether "Close all" on the running-apps screen leaves AdGuard and Tailscale alone. */
    static final String KEEP_VPN_KEY = "tasks_keep_vpn";
    private final RecyclerView.OnChildAttachStateChangeListener fontListener =
            new RecyclerView.OnChildAttachStateChangeListener() {
                @Override public void onChildViewAttachedToWindow(View view) { FontChoice.apply(view, font); }
                @Override public void onChildViewDetachedFromWindow(View view) {}
            };

    @Override protected void onCreate(Bundle state) {
        HomeProfile.recover(this);
        ThemeLibrary.removeUnbundledPacks(this);
        android.content.SharedPreferences prefs = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        HomeProfile.forgetRetired(prefs);
        if (!prefs.getBoolean("personal_custom_appearance_initialized", false)) {
            prefs.edit().putInt("columns", 5).putInt(FrostedDock.BLUR_KEY, 2)
                    .putInt(FrostedDock.GLOW_KEY, 150)
                    .putBoolean("personal_custom_appearance_initialized", true).apply();
        }
        if (!prefs.contains(WallpaperPlayer.SHOWCASE_KEY)) prefs.edit().putBoolean(WallpaperPlayer.SHOWCASE_KEY, true).apply();
        if (!prefs.contains(GlassView.STYLE_KEY)) prefs.edit().putInt(GlassView.STYLE_KEY, 1).apply();
        super.onCreate(state);
        moving = Config.load(this).animations && android.animation.ValueAnimator.areAnimatorsEnabled();
        font = FontChoice.face(this, FontChoice.selected(this));
        FontChoice.apply(getWindow().getDecorView(), font);
        ((android.widget.TextView) findViewById(R.id.btnSettings))
                .setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_settings, 0, 0, 0);
        GlassClock.apply(this);
        weather = new WeatherCapsule(this);
        for (int id : new int[]{R.id.btnWifi, R.id.btnVpn}) {
            TextView button = findViewById(id);
            if (button != null) TopButtons.expand(button, moving);
        }
        if (prefs.getInt(GlassView.STYLE_KEY, 1) == 1) {
            GlassView glass = findViewById(R.id.glass);
            FrameLayout root = findViewById(R.id.root);
            halo = new HaloView(this, glass);
            root.addView(halo, root.indexOfChild(glass), new FrameLayout.LayoutParams(1, 1));
            getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener(focusLight);
        }
        grid = findViewById(R.id.grid);
        if (font != null) grid.addOnChildAttachStateChangeListener(fontListener);
    }

    @Override VpnFace vpnFace(android.net.LinkProperties link) { return VpnKind.FACES[VpnKind.of(link)]; }

    @Override boolean dockTitleFollowsFocus() { return true; }

    @Override boolean headerScrollsAway() { return true; }

    private final ViewTreeObserver.OnGlobalFocusChangeListener focusLight = (before, now) -> {
        if (now != null && now.getId() == R.id.card) halo.play(moving);
        else halo.stop();
    };

    @Override protected void onResume() {
        super.onResume();
        weather.start();
        column().animate().alpha(1).setDuration(160).start();
    }

    @Override protected void onPause() {
        weather.stop();
        wake(false);
        if (halo != null) halo.stop();
        closeMenu();
        super.onPause();
    }

    @Override protected void onNewIntent(Intent intent) { closeMenu(); wake(false); super.onNewIntent(intent); }

    private void closeMenu() {
        if (menu != null) menu.dismiss();
        menu = null;
    }

    /** The clock, the top buttons and the tiles; everything but the wallpaper and the focus light. */
    private View column() { return (View) ((View) findViewById(R.id.grid).getParent()).getParent(); }

    // ---- idle clock --------------------------------------------------------------------------------

    @Override boolean upOpensIdleClock() {
        return getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).getBoolean(IdleScreen.UP_KEY, false);
    }

    /** Another window in front (a menu, a dialog) leaves it to the separate clock screen. */
    @Override boolean showIdleClock() {
        if (idle != null) return true;
        if (!hasWindowFocus()) return false;
        int style = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).getInt(IdleScreen.KEY, IdleScreen.PHOTO);
        idle = new IdleScreen(this, weather, style, Config.load(this).clockFormat, moving);
        ((FrameLayout) findViewById(R.id.root)).addView(idle, new FrameLayout.LayoutParams(-1, -1));
        if (halo != null) halo.stop();
        findViewById(R.id.glass).animate().alpha(0).setDuration(moving ? 300 : 0).start();
        View name = findViewById(R.id.hero);
        named = name.getAlpha() > 0;
        name.animate().cancel();
        name.animate().alpha(0).setDuration(moving ? 500 : 0).start();
        column().animate().cancel();
        column().animate().alpha(0).translationY(0).setDuration(moving ? 700 : 0).withLayer().start();
        idle.enter();
        pressed = false;
        return true;
    }

    /** @param slide the clock slides up while the tiles rise; otherwise Home is simply there again */
    private void wake(boolean slide) {
        if (idle == null) return;
        IdleScreen old = idle;
        idle = null;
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
        column.setTranslationY(110 * getResources().getDisplayMetrics().density);
        column.animate().alpha(1).translationY(0).setDuration(550)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).withLayer().start();
        if (named) name.animate().alpha(1).setDuration(550).start();
        // The light around the tile follows once the tile has stopped.
        if (tile) glass.animate().alpha(1).setStartDelay(420).setDuration(200)
                .withEndAction(() -> glass.animate().setStartDelay(0)).start();
        if (tile && halo != null) halo.play(true);
    }

    /** The key that wakes Home does nothing else, except for the volume. */
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (idle == null) return super.dispatchKeyEvent(event);
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE) return super.dispatchKeyEvent(event);
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            HomeKeyService.keyOnHome();
            if (event.getRepeatCount() == 0) pressed = true;
        } else if (event.getAction() == KeyEvent.ACTION_UP && pressed) wake(true);
        return true;
    }

    // ---- top buttons -------------------------------------------------------------------------------

    @Override void addTopButtons(View.OnKeyListener keys) {
        Intent tasks = new Intent().setClassName("com.gathin.tvhome.helper", "com.gathin.tvhome.TasksActivity");
        PackageManager pm = getPackageManager();
        if (pm.resolveActivity(tasks, 0) == null
                || pm.checkSignatures(getPackageName(), "com.gathin.tvhome.helper") != PackageManager.SIGNATURE_MATCH) return;
        TopButtons.addTasks(this, keys, () -> {
            boolean keep = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE).getBoolean(KEEP_VPN_KEY, true);
            tasks.putExtra("keep", keep ? new String[]{VpnSwitch.ADGUARD, VpnSwitch.TAILSCALE} : new String[0]);
            try { startActivity(tasks); } catch (ActivityNotFoundException | SecurityException updating) { return; }
            overridePendingTransition(0, 0);
            // The cards lie over the wallpaper, not over the tiles.
            column().animate().alpha(0).setDuration(160).start();
        });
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
        int now = vpnNow();
        GlassMenu next = new GlassMenu(this, getString(R.string.vpn_menu));
        boolean any = false;
        for (int kind : new int[]{VpnKind.ADGUARD, VpnKind.TAILSCALE}) {
            VpnFace face = VpnKind.FACES[kind];
            Intent app = appIntent(face.app);
            if (app == null) continue;
            any = true;
            next.row(getDrawable(face.icon), face.color, getString(kind == VpnKind.ADGUARD ? R.string.vpn_adguard : R.string.vpn_tailscale),
                    getString(now == kind ? R.string.vpn_in_use : R.string.vpn_change), () -> {
                        if (now == kind) startActivity(app);
                        else VpnSwitch.to(this, kind, this::vpnNow, () -> startActivity(app));
                    });
        }
        if (!any) { super.openVpnPill(); return; }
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
        ViewTreeObserver tree = getWindow().getDecorView().getViewTreeObserver();
        if (halo != null && tree.isAlive()) tree.removeOnGlobalFocusChangeListener(focusLight);
        if (grid != null) grid.removeOnChildAttachStateChangeListener(fontListener);
        super.onDestroy();
    }
}
