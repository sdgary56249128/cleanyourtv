package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** A small, preblurred copy of the wallpaper, aligned to its existing center crop. */
final class FrostedDock {
    static final String BLUR_KEY = "personal_dock_blur";
    private static final boolean ONE_PASS = android.os.Build.VERSION.SDK_INT >= 33;
    static final String GLOW_KEY = "personal_focus_glow";
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix transform = new Matrix();
    private final int[] rootLocation = new int[2];
    private final int[] parentLocation = new int[2];
    /** The copy Home draws now, for pages opened over it; null without a picture or with the blur off. */
    static Bitmap latest;
    private Bitmap bitmap;
    private BitmapShader shader;
    /** The wallpaper's zoom and shade (WallpaperPlayer.setDepth), which the glass over it follows. */
    private float zoom = 1;
    private int[] from, to;
    private Bitmap next;

    /** Downsample and blur once on wallpaper load, before releasing the software source. */
    static Bitmap prepare(Bitmap source, int level) {
        if (level <= 0) return null;
        int longEdge = level == 1 ? 160 : level == 2 ? 96 : 64;
        float scale = Math.min(1f, longEdge / (float) Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, Math.round(source.getWidth() * scale));
        int height = Math.max(1, Math.round(source.getHeight() * scale));
        Bitmap small = Bitmap.createScaledBitmap(source, width, height, true);
        int[] pixels = new int[width * height];
        int[] blurred = new int[pixels.length];
        small.getPixels(pixels, 0, width, 0, 0, width, height);
        if (small != source) small.recycle();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int r = 0, g = 0, b = 0, count = 0;
                for (int dy = -2; dy <= 2; dy++) {
                    int yy = Math.max(0, Math.min(height - 1, y + dy));
                    for (int dx = -2; dx <= 2; dx++) {
                        int xx = Math.max(0, Math.min(width - 1, x + dx));
                        int color = pixels[yy * width + xx];
                        r += (color >>> 16) & 255;
                        g += (color >>> 8) & 255;
                        b += color & 255;
                        count++;
                    }
                }
                blurred[y * width + x] = 0xFF000000 | ((r / count) << 16) | ((g / count) << 8) | (b / count);
            }
        }
        return Bitmap.createBitmap(blurred, width, height, Bitmap.Config.ARGB_8888);
    }

    void setDepth(float depth, float zoom) {
        this.zoom = zoom;
        int left = Math.round(255 * (1 - .4f * depth));
        paint.setColorFilter(depth <= 0 ? null : new android.graphics.LightingColorFilter(android.graphics.Color.rgb(left, left, left), 0));
    }

    /** The next picture comes through the glass as it does behind it: mixed here, so the glass still takes one pass. */
    void blendTo(Bitmap next) {
        this.next = next;
        from = to = null;
        latest = next;
        if (next == null || bitmap == null || next.getWidth() != bitmap.getWidth() || next.getHeight() != bitmap.getHeight()) return;
        from = pixels(bitmap);
        to = pixels(next);
    }

    private static int[] pixels(Bitmap of) {
        int[] pixels = new int[of.getWidth() * of.getHeight()];
        of.getPixels(pixels, 0, of.getWidth(), 0, 0, of.getWidth(), of.getHeight());
        return pixels;
    }

    void blend(float part) {
        if (from == null) {   // another shape: it cannot be mixed, so it changes on the way
            if (part >= .5f && bitmap != next) set(next);
            return;
        }
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        show(Bitmap.createBitmap(mix(from, to, Math.round(256 * part)), width, height, Bitmap.Config.ARGB_8888));
    }

    static int[] mix(int[] from, int[] to, int part) {
        int[] mixed = new int[from.length];
        for (int i = 0; i < mixed.length; i++) {
            int a = from[i], b = to[i];
            mixed[i] = 0xFF000000
                    | ((a & 0xFF00FF) * (256 - part) + (b & 0xFF00FF) * part >>> 8 & 0xFF00FF)
                    | ((a >> 8 & 255) * (256 - part) + (b >> 8 & 255) * part & 0xFF00);
        }
        return mixed;
    }

    void set(Bitmap next) {
        latest = next;
        from = to = null;
        show(next);
    }

    /** For one view of its own; set() also names it as Home's. */
    void show(Bitmap next) {
        bitmap = next;
        shader = next == null ? null : new BitmapShader(next, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        paint.setShader(shader);
        // Inside a composed shader the paint's own smoothing does not reach the picture.
        if (shader != null && ONE_PASS) shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
    }

    boolean draw(Canvas canvas, View root, View parent, RectF rect, float radius) { return draw(canvas, root, parent, rect, radius, null); }

    /** @param tint drawn over the frost in the same pass: two large translucent fills cost a slow GPU twice. */
    boolean draw(Canvas canvas, View root, View parent, RectF rect, float radius, Shader tint) {
        if (shader == null || root.getWidth() <= 0 || root.getHeight() <= 0) return false;
        float scale = Math.max(root.getWidth() / (float) bitmap.getWidth(), root.getHeight() / (float) bitmap.getHeight()) * zoom;
        root.getLocationOnScreen(rootLocation);
        parent.getLocationOnScreen(parentLocation);
        float x = rootLocation[0] - parentLocation[0] + (root.getWidth() - bitmap.getWidth() * scale) / 2f;
        float y = rootLocation[1] - parentLocation[1] + (root.getHeight() - bitmap.getHeight() * scale) / 2f;
        transform.setScale(scale, scale);
        transform.postTranslate(x, y);
        shader.setLocalMatrix(transform);
        // Composed again each time: it keeps the frost's place as it was when it was made.
        paint.setShader(tint == null || !ONE_PASS ? shader : new ComposeShader(shader, tint, PorterDuff.Mode.SRC_OVER));
        canvas.drawRoundRect(rect, radius, radius, paint);
        if (tint != null && !ONE_PASS) {
            paint.setShader(tint);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }
        return true;
    }
}
