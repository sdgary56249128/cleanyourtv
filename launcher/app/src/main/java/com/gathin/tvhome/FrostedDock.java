package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** A small, preblurred copy of the wallpaper, aligned to its existing center crop. */
final class FrostedDock {
    static final String BLUR_KEY = "personal_dock_blur";
    static final String GLOW_KEY = "personal_focus_glow";
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix transform = new Matrix();
    private final int[] rootLocation = new int[2];
    private final int[] parentLocation = new int[2];
    /** The copy Home draws now, for pages opened over it; null without a picture or with the blur off. */
    static Bitmap latest;
    private Bitmap bitmap;
    private BitmapShader shader;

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

    void set(Bitmap next) {
        bitmap = next;
        latest = next;
        shader = next == null ? null : new BitmapShader(next, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        paint.setShader(shader);
    }

    boolean draw(Canvas canvas, View root, View parent, RectF rect, float radius) {
        if (shader == null || root.getWidth() <= 0 || root.getHeight() <= 0) return false;
        float scale = Math.max(root.getWidth() / (float) bitmap.getWidth(), root.getHeight() / (float) bitmap.getHeight());
        root.getLocationOnScreen(rootLocation);
        parent.getLocationOnScreen(parentLocation);
        float x = rootLocation[0] - parentLocation[0] + (root.getWidth() - bitmap.getWidth() * scale) / 2f;
        float y = rootLocation[1] - parentLocation[1] + (root.getHeight() - bitmap.getHeight() * scale) / 2f;
        transform.setScale(scale, scale);
        transform.postTranslate(x, y);
        shader.setLocalMatrix(transform);
        canvas.drawRoundRect(rect, radius, radius, paint);
        return true;
    }
}
