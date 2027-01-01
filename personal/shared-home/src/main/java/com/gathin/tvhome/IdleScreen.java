package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.Random;

/**
 * The clock over a Home left alone. It lies on Home itself, so the wallpaper below never reloads or moves: either the
 * clear picture with one glass capsule, or the blurred one with a large clock. A key slides it up and away.
 * The system screensaver (ClockDream) shows the same over its own copy of the picture.
 */
final class IdleScreen extends FrameLayout {
    static final String KEY = "personal_idle_style";
    static final int PHOTO = 0, BLURRED = 1;
    private static final long MOVE_MS = 60_000, SLIDE_MS = 600;

    /** The blurred picture behind a view, as MainActivity.drawFrost. */
    interface Frost { boolean draw(Canvas canvas, View view, RectF shape, float radius); }

    private final Context home;
    private final WeatherCapsule weather;
    private final boolean blurred, moving;
    /** "2 / 5" for a moment after Left or Right. */
    private final TextView count;
    private final Runnable forget;
    private final LinearLayout content;
    private final TextView sky;
    private final ClockRefresh clocks;
    private final Random random = new Random();
    private Bitmap shown;
    private final Runnable minute = this::minute;

    IdleScreen(Context home, Frost frost, WeatherCapsule weather, int style, String clockFormat, boolean moving) {
        super(home);
        this.home = home;
        this.weather = weather;
        this.moving = moving;
        blurred = style == BLURRED;
        setId(R.id.idleScreen);
        setKeepScreenOn(true);   // opened with Up it stays too, whatever the timeout
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        content = new LinearLayout(home);
        content.setGravity(Gravity.CENTER);
        sky = line(17);
        sky.setCompoundDrawablePadding(dp(8));
        TextClock time = clock(blurred ? 190 : 46, "h:mm", "HH:mm");
        time.setTypeface(UiFont.get(home, blurred ? R.string.font_extralight : R.string.font_light));
        time.setLetterSpacing(-.03f);
        time.setIncludeFontPadding(false);
        TextClock date = clock(blurred ? 19 : 17, home.getString(R.string.date_format), home.getString(R.string.date_format));
        date.setLetterSpacing(.04f);
        if (blurred) {
            GlassClock.glass(time);
            content.setOrientation(LinearLayout.VERTICAL);
            content.addView(time, new LinearLayout.LayoutParams(-2, -2));   // the default would be as wide as the date
            LinearLayout below = new LinearLayout(home);
            below.setGravity(Gravity.CENTER);
            below.addView(date);
            below.addView(sky, after(20));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.topMargin = dp(14);
            content.addView(below, params);
            addView(content, new LayoutParams(-2, -2, Gravity.CENTER));
        } else {
            content.setPadding(dp(38), dp(10), dp(38), dp(10));
            content.setBackground(new GlassPanel(home, true) {
                @Override int behind(Canvas canvas, RectF shape, float radius) {
                    // Half of the blur: the picture itself still shows, as through a clear pane.
                    int layer = canvas.saveLayerAlpha(shape, 110);
                    boolean frosted = frost.draw(canvas, content, shape, radius);
                    canvas.restoreToCount(layer);
                    return frosted ? 0x1A101A2C : 0x66182338;
                }
            });
            for (TextView text : new TextView[]{time, date, sky}) GlassClock.shade(text, 5, 0x99000000);
            content.addView(time);
            content.addView(date, after(24));
            content.addView(sky, after(28));
            LayoutParams params = new LayoutParams(-2, dp(76), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            params.bottomMargin = dp(48);
            addView(content, params);
        }
        GlassClock.unclipped(time, date, content);
        count = line(15);
        // The weather's capsule: on a white picture a shadow alone leaves the white numbers unreadable.
        count.setBackground(WeatherCapsule.shade(home, 18));
        count.setGravity(Gravity.CENTER);
        count.setPadding(dp(15), 0, dp(15), 0);
        count.setAlpha(0);
        LayoutParams counted = new LayoutParams(-2, dp(36), Gravity.BOTTOM | Gravity.END);
        counted.setMargins(0, 0, dp(48), dp(48));   // on the clock capsule's lower edge
        addView(count, counted);
        forget = () -> count.animate().alpha(0).setDuration(SettingsStyle.MOVE_MS).start();
        ClockFormat.apply(this, clockFormat);
        ClockZone.apply(this);
        clocks = new ClockRefresh(this);
    }

    /** Left or Right went to another picture. */
    void stepped(String place) {
        count.setText(place);
        count.removeCallbacks(forget);
        count.animate().alpha(1).setDuration(SettingsStyle.LEAVE_MS).start();
        count.postDelayed(forget, 1800);
    }

    /** The picture behind is another one, or on its way: the capsule's glass and the blurred page follow. */
    void behindChanged() {
        if (!blurred) { content.invalidate(); return; }
        if (shown == FrostedDock.latest) return;
        android.graphics.drawable.Drawable old = getBackground();
        backdrop();
        if (!moving || old == null) return;
        android.graphics.drawable.TransitionDrawable both = new android.graphics.drawable.TransitionDrawable(new android.graphics.drawable.Drawable[]{old, getBackground()});
        setBackground(both);
        both.startTransition(700);
    }

    /** Down from above, the way leave() goes up; the owner's tiles sink away underneath meanwhile. */
    void enter() {
        backdrop();
        weather.copyTo(sky);
        setAlpha(0);
        if (moving) {
            content.setTranslationY(-dp(blurred ? 290 : 240));
            content.animate().translationY(0).setDuration(SLIDE_MS).setInterpolator(SettingsStyle.CURVE).start();
            animate().alpha(1).setDuration(SLIDE_MS / 2).withLayer().start();
        } else setAlpha(1);
        clocks.start();
        postDelayed(minute, MOVE_MS);
    }

    /** Up and away, as a phone unlocks; the owner brings its tiles in underneath meanwhile. */
    void leave() {
        stop();
        if (!moving) { remove(); return; }
        content.animate().cancel();
        content.animate().translationYBy(-dp(blurred ? 290 : 240)).setDuration(SLIDE_MS).setInterpolator(SettingsStyle.CURVE).start();
        animate().alpha(0).setDuration(SLIDE_MS / 2).withLayer().withEndAction(this::remove).start();
    }

    void remove() {
        stop();
        animate().cancel();
        if (getParent() != null) ((android.view.ViewGroup) getParent()).removeView(this);
    }

    private void stop() { removeCallbacks(minute); clocks.stop(); }

    /** With the setting on nothing stays on the same spot of the panel; either way what the rotation or the weather changed is picked up. */
    private void minute() {
        postDelayed(minute, MOVE_MS);
        if (!home.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE).getBoolean(ClockScene.DRIFT_KEY, false)) {
            weather.copyTo(sky);
            return;   // the picture behind reports its own changes
        }
        Runnable place = () -> {
            content.setTranslationX(dp(blurred ? 90 : 190) * (random.nextFloat() * 2 - 1));
            content.setTranslationY(dp(blurred ? 45 : 14) * (random.nextFloat() * 2 - 1));
            weather.copyTo(sky);
            backdrop();
            content.invalidate();
        };
        if (!moving) { place.run(); return; }
        content.animate().alpha(0).setDuration(700).withLayer().withEndAction(() -> {
            place.run();
            content.animate().alpha(1).setDuration(900).withLayer().start();
        }).start();
    }

    private void backdrop() {
        if (!blurred || shown != null && shown == FrostedDock.latest) return;
        shown = FrostedDock.latest;
        setBackground(FrostedPage.calm());
    }

    private TextClock clock(float size, String twelve, String day) {
        TextClock clock = new TextClock(home);
        clock.setFormat12Hour(twelve);
        clock.setFormat24Hour(day);
        style(clock, size);
        return clock;
    }

    private TextView line(float size) {
        TextView text = new TextView(home);
        style(text, size);
        return text;
    }

    private void style(TextView text, float size) {
        text.setTextSize(size);
        text.setTextColor(0xFFFFFFFF);
        text.setTypeface(UiFont.get(home, R.string.font_medium));
        text.setGravity(Gravity.CENTER);
        text.setSingleLine(true);
    }

    private LinearLayout.LayoutParams after(int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMarginStart(dp(gap));
        return params;
    }

    private int dp(float value) { return SettingsStyle.dp(home, value); }
}
