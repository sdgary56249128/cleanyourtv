package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;

/**
 * Presses "Force stop" on the TV's own app page, the only way Android leaves an ordinary app. It acts only while
 * TasksActivity asks, and only on two pages it can name for certain; the page also has Uninstall and Clear data on it.
 * The one other thing it presses is AdGuard's main switch, and only to turn it on.
 */
public final class CloseService extends AccessibilityService {
    private static final String SETTINGS = "com.android.tv.settings";
    static final String ADGUARD = "com.adguard.android";
    private static final long STEP_MS = 120, PAGE_MS = 6000, NO_BUTTON_MS = 1200, PROTECT_MS = 12_000, SETTLED_MS = 800;
    private static CloseService running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> queue = new ArrayDeque<>();
    private String forceStop, warning, current;
    private Runnable done;
    private TextView cover;
    private long opened, seen, checkedSince;
    private boolean asked;

    static boolean ready() { return running != null; }

    /** Closes the apps one after another behind a cover, then runs {@code done}. */
    static boolean close(List<String> apps, Runnable done) {
        CloseService service = running;
        if (service == null || service.current != null || service.forceStop == null || apps.isEmpty()) return false;
        service.queue.addAll(apps);
        service.done = done;
        service.next();
        return true;
    }

    /** Opens AdGuard behind a cover, turns its main switch on unless it does that itself, and tells {@code done} whether it is on.
     *  AdGuard needs 10 to 20 s for the connection itself; it goes on with that behind Home, whose capsule shows when it is up. */
    static boolean protect(java.util.function.Consumer<Boolean> done) {
        CloseService service = running;
        if (service == null || service.current != null) return false;
        Intent open = service.getPackageManager().getLeanbackLaunchIntentForPackage(ADGUARD);
        if (open == null) return false;
        service.current = ADGUARD;
        service.cover(service.getString(R.string.vpn_starting));
        service.asked = false;
        service.seen = service.checkedSince = 0;
        service.opened = SystemClock.uptimeMillis();
        try { service.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)); }
        catch (RuntimeException refused) { service.current = null; service.uncover(); return false; }
        service.main.postDelayed(() -> service.protecting(done), STEP_MS);
        return true;
    }

    private void protecting(java.util.function.Consumer<Boolean> then) {
        long now = SystemClock.uptimeMillis();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        List<AccessibilityNodeInfo> found = root == null || !ADGUARD.contentEquals(Objects.toString(root.getPackageName(), ""))
                ? java.util.Collections.emptyList() : root.findAccessibilityNodeInfosByViewId(ADGUARD + ":id/main_switch");
        if (found.size() == 1) {
            if (seen == 0) seen = now;
            // It may be starting by itself; only a switch that stays off is pressed, once.
            if (!found.get(0).isChecked() && !asked && now - seen > NO_BUTTON_MS) asked = press(found.get(0));
        }
        boolean checked = found.size() == 1 && found.get(0).isChecked();
        if (!checked) checkedSince = 0; else if (checkedSince == 0) checkedSince = now;
        boolean on = checked && now - checkedSince >= SETTLED_MS;
        if (!on && now - opened < PROTECT_MS) { main.postDelayed(() -> protecting(then), STEP_MS); return; }
        current = null;
        then.accept(on);
        uncover();
    }

    @Override protected void onServiceConnected() {
        try {
            Resources texts = getPackageManager().getResourcesForApplication(SETTINGS);
            forceStop = text(texts, "device_apps_app_management_force_stop");
            warning = text(texts, "device_apps_app_management_force_stop_desc");
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException other) {
            Log.w("HomeHelper", "This TV's settings page is a different one");
            forceStop = null;
        }
        running = this;
    }

    private static String text(Resources texts, String name) {
        return texts.getString(texts.getIdentifier(name, "string", SETTINGS));
    }

    @Override public boolean onUnbind(Intent intent) {
        running = null;
        main.removeCallbacksAndMessages(null);
        uncover();
        return super.onUnbind(intent);
    }

    private void next() {
        current = queue.poll();
        if (current == null) {
            leave(0);
            return;
        }
        cover(getString(R.string.tasks_closing, label(current)));
        asked = false;
        seen = 0;
        opened = SystemClock.uptimeMillis();
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", current, null))
                    .setPackage(SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK
                            | Intent.FLAG_ACTIVITY_NO_HISTORY | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
        } catch (RuntimeException refused) { next(); return; }
        main.postDelayed(this::step, STEP_MS);
    }

    /** Backs out of the settings page, only while it really is the one in front, then uncovers the cards. */
    private void leave(int tries) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (tries < 12 && root != null && SETTINGS.contentEquals(Objects.toString(root.getPackageName(), ""))) {
            if (tries % 4 == 0) performGlobalAction(GLOBAL_ACTION_BACK);
            main.postDelayed(() -> leave(tries + 1), STEP_MS);
            return;
        }
        uncover();
        Runnable then = done;
        done = null;
        if (then != null) then.run();
    }

    private void step() {
        if (current == null) return;
        long now = SystemClock.uptimeMillis();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && SETTINGS.contentEquals(Objects.toString(root.getPackageName(), ""))) {
            if (asked) {
                AccessibilityNodeInfo title = find(root, forceStop, "guidance_title");
                if (title != null && find(root, warning, "guidance_description") != null) {
                    if (press(find(root, getString(android.R.string.ok), "guidedactions_item_title"))) {
                        main.postDelayed(this::next, 350);
                        return;
                    }
                }
            } else if (find(root, current, null) != null) {
                // The page names the package, so it is this app's page and not the one before it.
                if (seen == 0) seen = now;
                asked = press(find(root, forceStop, "android:id/title"));
                if (!asked && now - seen > NO_BUTTON_MS) { next(); return; }   // already stopped
            }
        }
        if (now - opened > PAGE_MS) { Log.w("HomeHelper", "Could not close " + current); next(); return; }
        main.postDelayed(this::step, STEP_MS);
    }

    /** The node with exactly this text and, when given, this view id. */
    private static AccessibilityNodeInfo find(AccessibilityNodeInfo root, String text, String id) {
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(text)) {
            if (node.getText() == null || !text.contentEquals(node.getText())) continue;
            String own = Objects.toString(node.getViewIdResourceName(), "");
            if (id == null || own.equals(id) || own.equals(SETTINGS + ":id/" + id)) return node;
        }
        return null;
    }

    private static boolean press(AccessibilityNodeInfo node) {
        while (node != null && !node.isClickable()) node = node.getParent();
        return node != null && node.isEnabled() && node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private String label(String name) {
        try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(name, 0)).toString(); }
        catch (PackageManager.NameNotFoundException gone) { return name; }
    }

    // ---- the cover over the settings page ----------------------------------------------------------

    private void cover(String text) {
        if (cover == null) {
            cover = SettingsStyle.text(this, "", 24, 0xFFFFFFFF);
            cover.setGravity(Gravity.CENTER);
            cover.setBackground(SettingsStyle.background());
            WindowManager.LayoutParams params = new WindowManager.LayoutParams(-1, -1,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE);
            getSystemService(WindowManager.class).addView(cover, params);
        }
        cover.setText(text);
    }

    private void uncover() {
        View old = cover;
        cover = null;
        if (old != null) main.postDelayed(() -> {
            try { getSystemService(WindowManager.class).removeView(old); }
            catch (IllegalArgumentException gone) { /* the service's windows went with it */ }
        }, 350);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}
}
