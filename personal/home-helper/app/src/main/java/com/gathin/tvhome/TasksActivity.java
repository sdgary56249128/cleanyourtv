package com.gathin.tvhome;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.format.Formatter;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Running apps as a row of cards over the dimmed wallpaper: open one, close one, or close them all. */
public final class TasksActivity extends Activity {
    /** Packages "Close all" leaves running; Home sends the VPN apps here. */
    static final String EXTRA_KEEP = "keep";
    private static final int WIDTH = 360, HEIGHT = 203, STEP = 346, GLOW = 44;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<RunningApps.App> apps = new ArrayList<>();
    private final List<View> cards = new ArrayList<>();
    private List<String> keep = Collections.emptyList();
    private FrameLayout root, row;
    private TextView count, memory, name, note, all;
    private View bar;
    private LinearLayout.LayoutParams barFill, barRest;
    private int index;
    private boolean onAll, busy;
    /** The count at the top left has the focus; pressed, it also shows the apps that are never or not all closed. */
    private boolean onCount, showKept;
    private int running;
    private long freeBefore;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getIntent().getBooleanExtra("stop_vpn", false)) { stopVpn(); return; }
        if (getIntent().getBooleanExtra("start_vpn", false)) { startVpn(); return; }
        keepFrom(getIntent());
        root = new FrameLayout(this);
        root.setBackgroundColor(0xA6000000);
        root.setFocusable(true);
        count = pill("", 16);
        place(count, -2, 40, Gravity.TOP | Gravity.START, 48, 34, 0, 0);
        LinearLayout meter = new LinearLayout(this);
        meter.setOrientation(LinearLayout.VERTICAL);
        memory = SettingsStyle.text(this, "", 14, 0xFFFFFFFF);
        meter.addView(memory);
        LinearLayout track = new LinearLayout(this);
        track.setBackground(SettingsStyle.shape(this, 0x33FFFFFF, 3, 0));
        bar = new View(this);
        bar.setBackground(SettingsStyle.shape(this, 0xFF7FD0FF, 3, 0));
        track.addView(bar, barFill = new LinearLayout.LayoutParams(0, -1, 0));
        track.addView(new View(this), barRest = new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams trackParams = new LinearLayout.LayoutParams(-1, dp(6));
        trackParams.topMargin = dp(8);
        meter.addView(track, trackParams);
        place(meter, 250, -2, Gravity.TOP | Gravity.END, 0, 36, 48, 0);
        row = new FrameLayout(this);
        row.setClipChildren(false);
        root.setClipChildren(false);
        root.addView(row, new FrameLayout.LayoutParams(-1, -1));
        name = SettingsStyle.text(this, "", 20, 0xFFFFFFFF);
        name.setGravity(Gravity.CENTER);
        place(name, -1, -2, Gravity.CENTER, 0, 132, 0, 0);
        all = pill(getString(R.string.tasks_close_all), 16);
        place(all, 150, 40, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 56);
        note = SettingsStyle.text(this, getString(R.string.tasks_hint), 12.5f, 0xA6FFFFFF);
        note.setGravity(Gravity.CENTER);
        place(note, -1, -2, Gravity.BOTTOM, 0, 0, 0, 20);
        setContentView(root);
        root.requestFocus();
    }

    /** Left with the Home key, this screen is still there when Home asks for the VPN; the cards must not come back for that. */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        keepFrom(intent);
        boolean stop = intent.getBooleanExtra("stop_vpn", false);
        if (!stop && !intent.getBooleanExtra("start_vpn", false)) return;
        if (root != null) root.setVisibility(View.GONE);
        if (stop) stopVpn(); else startVpn();
    }

    /** Home says it each time; its setting, or whoever opened this screen first, may have been another. */
    private void keepFrom(Intent intent) {
        String[] kept = intent.getStringArrayExtra(EXTRA_KEEP);
        if (kept != null) keep = Arrays.asList(kept);
    }

    /** Home's "Turn VPN off": only ever this one app, whoever asks. */
    private void stopVpn() {
        busy = true;
        if (CloseService.close(Collections.singletonList("com.adguard.android"), this::finish)) return;
        android.widget.Toast.makeText(this, R.string.tasks_no_service, android.widget.Toast.LENGTH_LONG).show();
        finish();
    }

    /** Home's "AdGuard" in the VPN menu: back to Home when it runs, else AdGuard stays in front for its switch. */
    private void startVpn() {
        busy = true;
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage("com.gathin.tvhome")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (CloseService.protect(on -> { if (on) startActivity(home); else say(R.string.vpn_by_hand); finish(); })) return;
        say(R.string.tasks_no_service);
        Intent open = getPackageManager().getLeanbackLaunchIntentForPackage(CloseService.ADGUARD);
        if (open != null) startActivity(open);
        finish();
    }

    private void say(int text) { android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show(); }

    @Override protected void onResume() { super.onResume(); if (!busy) load(); }
    @Override protected void onStop() { super.onStop(); if (!busy) { showKept = false; onCount = false; } }
    @Override protected void onDestroy() { worker.shutdownNow(); super.onDestroy(); }

    private void place(View view, float width, float height, int gravity, float l, float t, float r, float b) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width > 0 ? dp(width) : (int) width,
                height > 0 ? dp(height) : (int) height, gravity);
        params.setMargins(dp(l), dp(t), dp(r), dp(b));
        root.addView(view, params);
    }

    private TextView pill(String text, float size) {
        TextView pill = SettingsStyle.text(this, text, size, 0xFFFFFFFF);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(18), 0, dp(18), 0);
        pill.setBackground(SettingsStyle.shape(this, 0x24FFFFFF, 20, 0));
        return pill;
    }

    private void load() {
        if (!RunningApps.allowed(this)) { showMemory(); count.setText(R.string.tasks_not_allowed); return; }
        worker.execute(() -> {
            List<RunningApps.App> found = new ArrayList<>();
            try { found = RunningApps.list(this); }
            catch (IOException failure) { Log.w("HomeHelper", "Running apps unavailable", failure); }
            int total = found.size();
            if (!showKept) found.removeIf(app -> stays(app.name));
            List<View> views = new ArrayList<>();
            for (RunningApps.App app : found) views.add(card(app.name));
            List<RunningApps.App> result = found;
            runOnUiThread(() -> { if (!isDestroyed()) { running = total; show(result, views); } });
        });
    }

    private void show(List<RunningApps.App> found, List<View> views) {
        apps.clear();
        apps.addAll(found);
        cards.clear();
        cards.addAll(views);
        row.removeAllViews();
        for (View card : cards) row.addView(card, new FrameLayout.LayoutParams(dp(WIDTH), dp(HEIGHT), Gravity.CENTER));
        index = Math.max(0, Math.min(index, apps.size() - 1));
        if (apps.isEmpty()) { onAll = false; onCount = true; }
        note.setText(R.string.tasks_hint);   // "Closing…" ends here; what was freed takes its place
        showMemory();
        arrange(false);
    }

    /** "Close all" leaves it running, so it is no card unless asked for. */
    private boolean stays(String app) { return keep.contains(app) || RunningApps.locked(app); }

    private void showMemory() {
        ActivityManager.MemoryInfo info = RunningApps.memory(this);
        long used = info.totalMem - info.availMem;
        memory.setText(getString(R.string.tasks_memory, size(used), size(info.totalMem)));
        barFill.weight = used;
        barRest.weight = info.availMem;
        bar.requestLayout();
        if (freeBefore > 0) {
            long freed = info.availMem - freeBefore;
            freeBefore = 0;
            if (freed > 10 << 20) note.setText(getString(R.string.tasks_freed, size(freed)));
        }
    }

    private String size(long bytes) { return Formatter.formatShortFileSize(this, bytes); }

    /** Puts every card where it belongs around the chosen one. */
    private void arrange(boolean animate) {
        for (int i = 0; i < cards.size(); i++) {
            View card = cards.get(i);
            int away = i - index;
            boolean front = away == 0;
            // Side by side and level; the chosen one is larger, floats higher and has its own light.
            float x = Math.signum(away) * dp(STEP + (Math.abs(away) - 1) * 290);
            float y = dp(front ? -11 : 11), light = front && !onAll && !onCount ? 1f : 0f;
            float scale = front ? 1.08f : .7f;
            float alpha = Math.abs(away) > 3 ? 0f : 1f;
            float shade = front ? (onAll || onCount ? .35f : 0f) : .5f;
            View dark = ((FrameLayout) card).getChildAt(3), badge = ((FrameLayout) card).getChildAt(4), glow = ((FrameLayout) card).getChildAt(0);
            card.setTranslationZ(dp(20 - Math.min(19, Math.abs(away) * 4)));
            ((FrameLayout) card).getChildAt(1).setAlpha(light);
            if (animate) {
                badge.animate().alpha(1 - shade * .7f).setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).start();
                dark.animate().alpha(shade).setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).start();
                glow.animate().alpha(light).setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).start();
                card.animate().translationX(x).translationY(y).scaleX(scale).scaleY(scale).alpha(alpha)
                        .setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).start();
            } else {
                card.animate().cancel();
                dark.animate().cancel();
                dark.setAlpha(shade);
                badge.animate().cancel();
                badge.setAlpha(1 - shade * .7f);
                glow.animate().cancel();
                glow.setAlpha(light);
                card.setTranslationX(x);
                card.setTranslationY(y);
                card.setScaleX(scale);
                card.setScaleY(scale);
                card.setAlpha(alpha);
            }
        }
        count.setText(running == 0 ? getString(R.string.tasks_none) : getResources().getQuantityString(R.plurals.tasks_count, running, running));
        boolean lit = onCount && running > 0;
        count.setBackground(SettingsStyle.shape(this, lit ? 0xF5FFFFFF : 0x24FFFFFF, 20, 0));
        count.setTextColor(lit ? 0xFF101828 : 0xFFFFFFFF);
        if (lit) note.setText(showKept ? R.string.tasks_hide_kept : R.string.tasks_show_kept);
        else if (animate) note.setText(R.string.tasks_hint);
        all.setVisibility(apps.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        all.setBackground(SettingsStyle.shape(this, onAll ? 0xF5FFFFFF : 0x24FFFFFF, 20, 0));
        all.setTextColor(onAll ? 0xFF101828 : 0xFFFFFFFF);
        if (apps.isEmpty()) { name.setText(running > 0 ? getString(R.string.tasks_only_kept) : ""); root.setContentDescription(count.getText()); return; }
        RunningApps.App app = apps.get(index);
        String text = label(app.name) + (app.bytes > 0 ? "   " + size(app.bytes) : "");
        if (RunningApps.locked(app.name)) name.setText(getString(R.string.tasks_locked, text));
        else name.setText(keep.contains(app.name) ? getString(R.string.tasks_kept, text) : text);
        root.setContentDescription(onCount ? count.getText() : text);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        boolean arrow = code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_CENTER;
        if (!arrow && code != KeyEvent.KEYCODE_ENTER) return super.dispatchKeyEvent(event);
        if (event.getAction() == KeyEvent.ACTION_DOWN) QuickStart.go();
        if (event.getAction() != KeyEvent.ACTION_DOWN || busy || running == 0) return true;
        boolean first = event.getRepeatCount() == 0;
        if (onCount) {
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                if (first) { showKept = !showKept; load(); }
            } else if (!apps.isEmpty() && (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                onCount = false;
                arrange(true);
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            int wanted = index + (code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            if (wanted < 0 && !onAll && first) onCount = true;   // the count is left of the first card
            else if (onAll || wanted < 0 || wanted >= apps.size()) return true;
            else index = wanted;
        } else if (code == KeyEvent.KEYCODE_DPAD_DOWN) onAll = true;
        else if (code == KeyEvent.KEYCODE_DPAD_UP) {
            if (onAll) onAll = false;
            else { if (first && !RunningApps.locked(apps.get(index).name)) close(Collections.singletonList(apps.get(index).name)); return true; }
        } else {
            if (first) { if (onAll) closeAll(); else open(); }
            return true;
        }
        arrange(true);
        return true;
    }

    private void open() {
        Intent intent = RunningApps.launch(getPackageManager(), apps.get(index).name);
        if (intent == null) return;
        startActivity(intent);
        finish();
    }

    private void closeAll() {
        List<String> names = new ArrayList<>();
        for (RunningApps.App app : apps) if (!keep.contains(app.name) && !RunningApps.locked(app.name)) names.add(app.name);
        if (names.isEmpty()) note.setText(R.string.tasks_only_kept);
        else close(names);
    }

    private void close(List<String> names) {
        if (!CloseService.ready()) { note.setText(R.string.tasks_no_service); return; }
        busy = true;
        onAll = false;
        freeBefore = RunningApps.memory(this).availMem;
        // The screen already looks as it will afterwards: a picture of it stays up while the apps are closed. The list is
        // read again at the end, so one that would not close comes back.
        for (int i = apps.size() - 1; i >= 0; i--) {
            if (!names.contains(apps.get(i).name)) continue;
            cards.get(i).animate().translationY(-dp(330)).alpha(0f).setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).start();
            cards.remove(i);
            apps.remove(i);
            running--;
            if (i < index) index--;
        }
        index = Math.max(0, Math.min(index, apps.size() - 1));
        if (apps.isEmpty()) onCount = true;
        arrange(true);
        note.setText(R.string.tasks_closing);
        root.postDelayed(() -> {
            if (!CloseService.close(names, this::closed)) closed();
        }, SettingsStyle.MOVE_MS + 20);
    }

    private void closed() {
        busy = false;
        // The settings page ran in front of this screen; come back over it.
        startActivity(new Intent(this, TasksActivity.class).putExtra(EXTRA_KEEP, keep.toArray(new String[0]))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        root.postDelayed(this::load, 400);
    }

    // ---- cards -------------------------------------------------------------------------------------

    private String label(String app) {
        try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(app, 0)).toString(); }
        catch (PackageManager.NameNotFoundException gone) { return app; }
    }

    /** Built off the main thread; not attached yet. Android gives nobody else's screen, so it shows the app's banner. */
    private View card(String app) {
        PackageManager pm = getPackageManager();
        Drawable banner = null, icon = pm.getDefaultActivityIcon();
        try {
            Intent launch = RunningApps.launch(pm, app);
            if (launch != null && launch.getComponent() != null) banner = pm.getActivityBanner(launch.getComponent());
            if (banner == null) banner = pm.getApplicationBanner(app);
            icon = pm.getApplicationIcon(app);
        } catch (PackageManager.NameNotFoundException gone) { /* closed or removed meanwhile */ }
        int color = vivid(banner != null ? banner : icon);
        FrameLayout card = new FrameLayout(this);
        GradientDrawable face = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{color, mix(color, 0xFF101218, .8f)});
        face.setCornerRadius(dp(SettingsStyle.SHEET));
        card.setBackground(face);
        card.setClipToOutline(false);
        View glow = new View(this);
        glow.setBackground(new android.graphics.drawable.BitmapDrawable(getResources(), glow(color)));
        FrameLayout.LayoutParams around = new FrameLayout.LayoutParams(dp(WIDTH + 2 * GLOW), dp(HEIGHT + 2 * GLOW), Gravity.CENTER);
        around.setMargins(-dp(GLOW), -dp(GLOW), -dp(GLOW), -dp(GLOW));
        card.addView(glow, around);
        View rim = new View(this);   // under the badge, which sits on it
        rim.setBackground(SettingsStyle.shape(this, 0, SettingsStyle.SHEET, 0xFFFFFFFF));
        card.addView(rim, new FrameLayout.LayoutParams(-1, -1));
        ImageView picture = new ImageView(this);
        picture.setImageDrawable(banner != null ? banner : icon);
        picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (banner != null) {
            picture.setBackground(SettingsStyle.shape(this, 0, SettingsStyle.CARD, 0));
            picture.setClipToOutline(true);
        }
        card.addView(picture, new FrameLayout.LayoutParams(dp(banner != null ? 208 : 92), dp(banner != null ? 117 : 92), Gravity.CENTER));
        View dark = new View(this);
        dark.setBackground(SettingsStyle.shape(this, 0xFF000000, SettingsStyle.SHEET, 0));
        card.addView(dark, new FrameLayout.LayoutParams(-1, -1));
        ImageView badge = new ImageView(this);
        badge.setImageDrawable(icon.getConstantState() == null ? icon : icon.getConstantState().newDrawable(getResources()));
        // A round picture on the round corner of the card, whatever shape the app gave it.
        badge.setScaleType(ImageView.ScaleType.CENTER_CROP);
        badge.setBackground(SettingsStyle.shape(this, 0, 19, 0));
        badge.setClipToOutline(true);
        FrameLayout.LayoutParams top = new FrameLayout.LayoutParams(dp(38), dp(38), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        top.topMargin = -dp(19);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        card.addView(badge, top);
        return card;
    }

    /** Light around the card, painted once at a quarter of its size. */
    private static Bitmap glow(int color) {
        Bitmap small = Bitmap.createBitmap((WIDTH + 2 * GLOW) / 4, (HEIGHT + 2 * GLOW) / 4, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(small);
        android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        android.graphics.RectF card = new android.graphics.RectF(GLOW / 4f, GLOW / 4f, (GLOW + WIDTH) / 4f, (GLOW + HEIGHT) / 4f);
        float[] blurs = {7, 2};
        int[] tones = {mix(color, 0xFFFFFFFF, .25f), mix(color, 0xFFFFF6E2, .75f)};
        for (int i = 0; i < 2; i++) {
            paint.setColor(tones[i]);
            paint.setMaskFilter(new android.graphics.BlurMaskFilter(blurs[i], android.graphics.BlurMaskFilter.Blur.OUTER));
            canvas.drawRoundRect(card, SettingsStyle.SHEET / 4f, SettingsStyle.SHEET / 4f, paint);
        }
        // The blur can leave a streak across the middle.
        paint.setMaskFilter(null);
        paint.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR));
        canvas.drawRoundRect(card, SettingsStyle.SHEET / 4f, SettingsStyle.SHEET / 4f, paint);
        return small;
    }

    /** The most colourful tone of a picture, darkened enough for white text. */
    private static int vivid(Drawable drawable) {
        Bitmap small = Bitmap.createBitmap(24, 14, Bitmap.Config.ARGB_8888);
        android.graphics.Rect bounds = drawable.copyBounds();
        drawable.setBounds(0, 0, 24, 14);
        drawable.draw(new Canvas(small));
        drawable.setBounds(bounds);
        float best = -1;
        int color = 0xFF3A4252;
        float[] hsv = new float[3];
        for (int y = 0; y < 14; y++) for (int x = 0; x < 24; x++) {
            int pixel = small.getPixel(x, y);
            if (Color.alpha(pixel) < 200) continue;
            Color.colorToHSV(pixel, hsv);
            if (hsv[1] * hsv[2] > best && hsv[1] > .25f) { best = hsv[1] * hsv[2]; color = pixel; }
        }
        small.recycle();
        return mix(color | 0xFF000000, 0xFF101218, .25f);
    }

    private static int mix(int a, int b, float part) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * part),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * part),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * part));
    }

    private int dp(float value) { return SettingsStyle.dp(this, value); }
}
