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
    private android.widget.ImageView cover;
    private long opened, seen, checkedSince;
    private boolean asked;

    static boolean ready() { return running != null; }

    /** Closes the apps one after another behind a picture of what is on the screen now, then runs {@code done}. */
    static boolean close(List<String> apps, Runnable done) {
        CloseService service = running;
        if (service == null || service.current != null || service.forceStop == null || apps.isEmpty()) return false;
        service.queue.addAll(apps);
        service.done = done;
        service.current = "";   // taken, until the first app is up
        service.keys(true);
        service.freeze(service::next);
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
        service.cover(null, service.getString(R.string.vpn_starting));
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

    // ---- the cover over the settings page ----------------------------------------------------------

    /** The screen stays as it is while the settings page works under it. Without a picture the cover is the plain background. */
    private void freeze(Runnable then) {
        if (android.os.Build.VERSION.SDK_INT < 30) { cover(null, ""); then.run(); } else picture(then);
    }

    @android.annotation.TargetApi(30)
    private void picture(Runnable then) {
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult result) {
                try (android.hardware.HardwareBuffer buffer = result.getHardwareBuffer()) {
                    cover(android.graphics.Bitmap.wrapHardwareBuffer(buffer, result.getColorSpace()), "");
                }
                main.postDelayed(then, 50);   // the cover is drawn first
            }
            @Override public void onFailure(int code) {
                Log.w("HomeHelper", "No picture of the screen: " + code);
                cover(null, "");
                then.run();
            }
        });
    }

    /** The settings page under the cover has the focus, and Uninstall on it: no key of the remote may reach it. Home still works. */
    private void keys(boolean held) {
        android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) return;
        int flag = android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        info.flags = held ? info.flags | flag : info.flags & ~flag;
        setServiceInfo(info);
    }

    @Override protected boolean onKeyEvent(android.view.KeyEvent event) {
        int code = event.getKeyCode();
        return cover != null && (code >= android.view.KeyEvent.KEYCODE_DPAD_UP && code <= android.view.KeyEvent.KEYCODE_DPAD_CENTER
                || code == android.view.KeyEvent.KEYCODE_ENTER || code == android.view.KeyEvent.KEYCODE_BACK);
    }

    private void cover(android.graphics.Bitmap picture, String text) {
        if (cover != null) return;
        android.widget.FrameLayout whole = new android.widget.FrameLayout(this);
        whole.setBackground(SettingsStyle.background());
        cover = new android.widget.ImageView(this);
        cover.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
        cover.setImageBitmap(picture);
        whole.addView(cover, new android.widget.FrameLayout.LayoutParams(-1, -1));
        TextView words = SettingsStyle.text(this, text, 24, 0xFFFFFFFF);
        words.setGravity(Gravity.CENTER);
        whole.addView(words, new android.widget.FrameLayout.LayoutParams(-1, -1));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE);
        getSystemService(WindowManager.class).addView(whole, params);
    }

    private void uncover() {
        if (cover == null) return;
        View old = (View) cover.getParent();
        main.postDelayed(() -> {
            cover = null;
            keys(false);
            try { getSystemService(WindowManager.class).removeView(old); }
            catch (IllegalArgumentException gone) { /* the service's windows went with it */ }
        }, 350);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}
}
