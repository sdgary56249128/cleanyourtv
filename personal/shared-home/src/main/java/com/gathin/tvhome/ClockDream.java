package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

/** The screensaver over other apps: the same idle clock Home shows, over the same picture. Any key goes back. */
public final class ClockDream extends DreamService {
    /** Half an hour into any screensaver, Google's home opens itself under it and showed for a moment on waking. */
    private static final long GOOGLE_OPENS_MS = 30 * 60_000L + 3_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable cover = this::cover;
    private ClockScene picture;
    private WeatherCapsule weather;
    private IdleScreen idle;

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(LauncherLocale.wrap(base)); }

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);   // any key only wakes
        setFullscreen(true);
        setScreenBright(true);
        Config config = Config.load(this);
        android.content.SharedPreferences prefs = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        FrameLayout root = (FrameLayout) LayoutInflater.from(this).inflate(R.layout.dream_clock, new FrameLayout(this), false);
        root.findViewById(R.id.dreamContent).setVisibility(View.GONE);   // the reference clock
        View behind = root.findViewById(R.id.dreamAmbient);
        weather = new WeatherCapsule(this);
        FrostedDock frost = new FrostedDock();
        idle = new IdleScreen(this, (canvas, view, shape, radius) -> frost.draw(canvas, behind, view, shape, radius), weather,
                prefs.getInt(IdleScreen.KEY, IdleScreen.PHOTO), config.clockFormat,
                config.animations && android.animation.ValueAnimator.areAnimatorsEnabled());
        root.addView(idle, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        picture = new ClockScene(root);
        int blur = prefs.getInt(FrostedDock.BLUR_KEY, 2);
        picture.clear = bitmap -> {
            frost.show(FrostedDock.prepare(bitmap, blur));
            idle.behindChanged();
        };
        picture.useHomeWallpaper(this);
    }

    @Override public void onDreamingStarted() {
        super.onDreamingStarted();
        picture.start();
        weather.start();
        idle.enter();
        main.postDelayed(cover, GOOGLE_OPENS_MS);
    }

    /** Google's home has taken the place of the app by now; this Home goes over it, still under the screensaver. */
    private void cover() {
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setClass(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException refused) { /* the Home key service still brings it on waking */ }
    }

    @Override public void onDreamingStopped() { stop(); super.onDreamingStopped(); }

    @Override public void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }

    private void stop() {
        main.removeCallbacks(cover);
        if (picture == null) return;
        picture.stop();
        weather.stop();
        idle.remove();
    }
}
