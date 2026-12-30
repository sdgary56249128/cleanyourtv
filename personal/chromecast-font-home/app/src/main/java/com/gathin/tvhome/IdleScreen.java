package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import java.util.Random;

/**
 * The clock over a Home left alone. It lies on Home itself, so the wallpaper below never reloads or moves: either the
 * clear picture with one glass capsule, or the blurred one with a large clock. A key slides it up and away.
 */
final class IdleScreen extends FrameLayout {
    static final String KEY = "personal_idle_style";
    /** Up from the top buttons opens this instead of the full-screen wallpaper. */
    static final String UP_KEY = "personal_up_idle";
    static final int PHOTO = 0, BLURRED = 1;
    private static final long MOVE_MS = 60_000, LEAVE_MS = 550, ENTER_MS = 900;

    private final MainActivity home;
    private final WeatherCapsule weather;
    private final boolean blurred, moving;
    private final LinearLayout content;
    private final TextView sky;
    private final ClockRefresh clocks;
    private final Random random = new Random();
    private Bitmap shown;
    private final Runnable minute = this::minute;

    IdleScreen(MainActivity home, WeatherCapsule weather, int style, String clockFormat, boolean moving) {
        super(home);
        this.home = home;
        this.weather = weather;
        this.moving = moving;
        blurred = style == BLURRED;
        setId(R.id.idleScreen);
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
            content.setPadding(dp(32), dp(10), dp(32), dp(10));
            content.setBackground(new GlassPanel(home, 38) {
                @Override int behind(Canvas canvas, RectF shape, float radius) {
                    return home.drawFrost(canvas, content, shape, radius) ? 0x40101A2C : 0xB3182338;
                }
            });
            content.addView(time);
            content.addView(date, after(24));
            content.addView(sky, after(28));
            LayoutParams params = new LayoutParams(-2, dp(76), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            params.bottomMargin = dp(48);
            addView(content, params);
        }
        ClockFormat.apply(this, clockFormat);
        clocks = new ClockRefresh(this);
    }

    void enter() {
        backdrop();
        weather.copyTo(sky);
        setAlpha(0);
        if (moving) animate().alpha(1).setDuration(ENTER_MS).withLayer().start(); else setAlpha(1);
        clocks.start();
        postDelayed(minute, MOVE_MS);
    }

    /** Up and away, as a phone unlocks; the owner brings its tiles in underneath meanwhile. */
    void leave() {
        stop();
        if (!moving) { remove(); return; }
        content.animate().cancel();
        content.animate().translationYBy(-dp(blurred ? 290 : 240)).setDuration(LEAVE_MS).setInterpolator(new DecelerateInterpolator(1.8f)).start();
        animate().alpha(0).setDuration(LEAVE_MS * 3 / 4).withLayer().withEndAction(this::remove).start();
    }

    void remove() {
        stop();
        animate().cancel();
        if (getParent() != null) ((android.view.ViewGroup) getParent()).removeView(this);
    }

    private void stop() { removeCallbacks(minute); clocks.stop(); }

    /** Nothing stays on the same spot of the panel, and what the rotation or the weather changed is picked up. */
    private void minute() {
        postDelayed(minute, MOVE_MS);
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
