package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;

/**
 * Sunlight around the focused tile: a wide soft halo in the app's colour that blooms, breathes twice and rests, and one
 * glint that runs along the rim. The blur is painted once into a small picture, so a frame only stretches it.
 */
final class HaloView extends View implements ViewTreeObserver.OnPreDrawListener {
    private static final int REACH = 48, SMALL = 2;
    private static final float UNDER = 1.25f;
    private static final long PLAY_MS = 6400, GLINT_MS = 1000;

    private final GlassView glass;
    private final float density, strength;
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix turn = new Matrix();
    private final Rect source = new Rect();
    private final RectF target = new RectF(), rim = new RectF();
    private ValueAnimator show;
    private Bitmap wide, near;
    private SweepGradient sweep;
    private int tileW, tileH, color = 1;
    private float time = 1;

    HaloView(Context context, GlassView glass) {
        super(context);
        this.glass = glass;
        density = getResources().getDisplayMetrics().density;
        strength = Math.min(150, context.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                .getInt(FrostedDock.GLOW_KEY, 100)) / 150f;
        glint.setStyle(Paint.Style.STROKE);
        glint.setStrokeWidth(2.5f * density);
        // Light adds to what is behind it, so it never darkens the wallpaper.
        light.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        core.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        setAlpha(0);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); getViewTreeObserver().addOnPreDrawListener(this); }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        stop();
        super.onDetachedFromWindow();
    }

    /** The glass flies between tiles on springs; the light goes where it goes. */
    @Override public boolean onPreDraw() {
        float reach = REACH * density;
        if (glass.getWidth() > 20 * density && (glass.getWidth() != tileW || glass.getHeight() != tileH)) {
            tileW = glass.getWidth();
            tileH = glass.getHeight();
            paint();
        }
        if (getTranslationX() != glass.getTranslationX() - reach) setTranslationX(glass.getTranslationX() - reach);
        if (getTranslationY() != glass.getTranslationY() - reach) setTranslationY(glass.getTranslationY() - reach);
        if (getAlpha() != glass.getAlpha()) setAlpha(glass.getAlpha());
        if (color != glass.accent) {
            color = glass.accent;
            int rgb = bright(color);
            light.setColorFilter(new PorterDuffColorFilter(rgb, PorterDuff.Mode.SRC_IN));
            core.setColorFilter(new PorterDuffColorFilter(warm(rgb), PorterDuff.Mode.SRC_IN));
            invalidate();
        }
        return true;
    }

    /** An app's colour as light: full brightness, never washed out; a grey or black app gets sunlight. */
    private static int bright(int rgb) {
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(rgb | 0xFF000000, hsv);
        if (rgb == 0 || hsv[1] < .22f || hsv[2] < .12f) return 0xFFFFC46B;
        hsv[1] = Math.max(.55f, Math.min(.85f, hsv[1]));
        hsv[2] = 1;
        return android.graphics.Color.HSVToColor(hsv);
    }

    /** Close to the tile the light is almost white, as around the sun. */
    private static int warm(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return 0xFF000000 | (r + 255 * 2) / 3 << 16 | (g + 246 * 2) / 3 << 8 | (b + 226 * 2) / 3;
    }

    /** Starts the bloom for a newly focused tile. */
    void play(boolean animate) {
        stop();
        time = 1;
        if (animate && strength > 0) {
            show = ValueAnimator.ofFloat(0, 1).setDuration(PLAY_MS);
            show.setInterpolator(null);
            show.addUpdateListener(animator -> { time = (float) animator.getAnimatedValue(); invalidate(); });
            show.start();
        }
        invalidate();
    }

    /** Dark until the next {@link #play}: the page is moving, and light this wide would cost it frames. */
    void hold() {
        stop();
        time = 0;
        invalidate();
    }

    void stop() {
        if (show != null) show.cancel();
        show = null;
    }

    private void paint() {
        int reach = Math.round(REACH * density), w = (tileW + 2 * reach + SMALL - 1) / SMALL, h = (tileH + 2 * reach + SMALL - 1) / SMALL;
        // GlassView draws its slab 6 dp inside its own bounds, exactly over the enlarged tile.
        float edge = reach + 6 * density, radius = AppAdapter.cornerRadius(Math.round(tileW / 1.1f), density) * 1.1f;
        rim.set(edge, edge, tileW + 2 * reach - edge, tileH + 2 * reach - edge);
        wide = blurred(w, h, radius, 34 * density);
        near = blurred(w, h, radius, 12 * density);
        source.set(0, 0, w, h);
        sweep = new SweepGradient(rim.centerX(), rim.centerY(), new int[]{0, 0, 0xFFFFFFFF, 0, 0}, new float[]{0, .38f, .5f, .53f, 1});
        glint.setShader(sweep);
        android.view.ViewGroup.LayoutParams params = getLayoutParams();
        params.width = tileW + 2 * reach;
        params.height = tileH + 2 * reach;
        // Not during the pre-draw pass itself.
        post(() -> setLayoutParams(params));
        invalidate();
    }

    private Bitmap blurred(int w, int h, float radius, float blur) {
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFFFFFFFF);
        paint.setMaskFilter(new BlurMaskFilter(blur / SMALL, BlurMaskFilter.Blur.NORMAL));
        RectF shape = new RectF(rim.left / SMALL, rim.top / SMALL, rim.right / SMALL, rim.bottom / SMALL);
        Canvas canvas = new Canvas(bitmap);
        // Twice: one blurred pass is only half as strong at the tile's edge.
        for (int i = 0; i < 2; i++) canvas.drawRoundRect(shape, radius / SMALL, radius / SMALL, paint);
        // The picture on the tile stays clean, but the light reaches under the rim: cut off right at the tile's edge
        // it left a dark, stepped seam there.
        float under = UNDER * density / SMALL;
        shape.inset(under, under);
        radius -= under * SMALL;
        paint.setMaskFilter(null);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        canvas.drawRoundRect(shape, radius / SMALL, radius / SMALL, paint);
        return bitmap;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (wide == null || strength <= 0 || time <= 0) return;
        float ms = time * PLAY_MS;
        float bloom = new DecelerateInterpolator(2).getInterpolation(Math.min(1, ms / 520));
        // Two breaths that start and end at the resting light. In brightness only: a light that grows leaves the tile's edge.
        float breath = ms <= 520 || time >= 1 ? 0 : (float) (1 - Math.cos((ms - 520) / (PLAY_MS - 520) * 4 * Math.PI)) / 2;
        float grow = .93f + .07f * bloom;
        float w = wide.getWidth() * SMALL, h = wide.getHeight() * SMALL;
        target.set(w / 2 - w / 2 * grow, h / 2 - h / 2 * grow, w / 2 + w / 2 * grow, h / 2 + h / 2 * grow);
        light.setAlpha(Math.round(255 * strength * bloom * (.56f + .24f * breath)));
        canvas.drawBitmap(wide, source, target, light);
        target.set(0, 0, w, h);
        core.setAlpha(Math.round(255 * strength * bloom * (.26f + .12f * breath)));
        canvas.drawBitmap(near, source, target, core);
        if (ms < GLINT_MS && time < 1) {
            float part = ms / GLINT_MS;
            turn.setRotate(180 + 400 * new DecelerateInterpolator(1.3f).getInterpolation(part), rim.centerX(), rim.centerY());
            sweep.setLocalMatrix(turn);
            glint.setAlpha(Math.round(255 * (float) Math.sin(Math.PI * Math.min(1, part * 1.02f))));
            float radius = AppAdapter.cornerRadius(Math.round(tileW / 1.1f), density) * 1.1f;
            canvas.drawRoundRect(rim, radius, radius, glint);
        }
    }
}
