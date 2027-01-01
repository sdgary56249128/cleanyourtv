package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LightingColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.View;

/**
 * The wallpaper going out of focus. Its steps are small pictures made once, each softer than the last, so a frame
 * paints one of them: laying a soft picture over the clear one fills the screen twice, which a slow GPU has no time for.
 */
final class WallpaperDepth extends View {
    private static final int EDGE = 960;
    /** Below this the clear picture is painted: the end of a scroll is slow, and a blur left over there shows. */
    static final float CLEAR = .15f;
    /** Box blurs that add up; at each of HALVES in a picture half as large, where nothing finer is left to keep. */
    private static final int[] RADII = {1, 2, 2, 3, 4, 2, 3, 3, 4, 4};
    private static final int[] HALVES = {2, 5};
    private static final float SHADE = .5f;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Matrix place = new Matrix();
    private Bitmap[] steps;
    private int step;

    WallpaperDepth(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override public boolean hasOverlappingRendering() { return false; }

    void set(Bitmap[] steps) { this.steps = steps; invalidate(); }

    /** @param depth 0 is almost clear, 1 as soft and dark as it gets */
    void setDepth(float depth) {
        paint.setColorFilter(shade(depth));
        step = Math.round(Math.max(0, depth - CLEAR) / (1 - CLEAR) * RADII.length);
        invalidate();
    }

    /** The clear picture wears it too, so nothing changes in brightness where the two meet. */
    static LightingColorFilter shade(float depth) {
        if (depth <= 0) return null;
        int left = Math.round(255 * (1 - SHADE * depth));
        return new LightingColorFilter(Color.rgb(left, left, left), 0);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (steps == null) return;
        Bitmap picture = steps[Math.min(step, steps.length - 1)];
        float scale = Math.max(getWidth() / (float) picture.getWidth(), getHeight() / (float) picture.getHeight());
        place.setScale(scale, scale);
        place.postTranslate((getWidth() - picture.getWidth() * scale) / 2, (getHeight() - picture.getHeight() * scale) / 2);
        canvas.drawBitmap(picture, place, paint);
    }

    /** What the steps are made from, taken while the decoded picture is still there. */
    static Bitmap small(Bitmap source) {
        try {
            float scale = Math.min(1f, EDGE / (float) Math.max(source.getWidth(), source.getHeight()));
            Bitmap small = Bitmap.createScaledBitmap(source, Math.max(2, Math.round(source.getWidth() * scale)),
                    Math.max(2, Math.round(source.getHeight() * scale)), true);
            return small != source ? small : source.copy(Bitmap.Config.ARGB_8888, false);
        } catch (RuntimeException | OutOfMemoryError failure) { return null; }
    }

    /** Off the main thread. Null when there is no memory for it: the wallpaper then stays as it is. */
    static Bitmap[] steps(Bitmap small) {
        if (small == null) return null;
        try {
            int width = small.getWidth(), height = small.getHeight();
            int[] pixels = new int[width * height];
            small.getPixels(pixels, 0, width, 0, 0, width, height);
            small.recycle();
            Bitmap[] steps = new Bitmap[RADII.length + 1];
            steps[0] = bitmap(pixels, width, height);
            float[][] colors = split(pixels);
            for (int i = 0; i < RADII.length; i++) {
                if (i == HALVES[0] || i == HALVES[1]) {
                    for (int c = 0; c < 3; c++) colors[c] = halve(colors[c], width, height);
                    width /= 2;
                    height /= 2;
                }
                for (float[] color : colors) blur(color, width, height, RADII[i]);
                steps[i + 1] = bitmap(join(colors), width, height);
            }
            return steps;
        } catch (RuntimeException | OutOfMemoryError failure) { return null; }
    }

    private static Bitmap bitmap(int[] pixels, int width, int height) {
        Bitmap plain = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        Bitmap gpu = plain.copy(Bitmap.Config.HARDWARE, false);
        return gpu == null ? plain : gpu;
    }

    static float[][] split(int[] pixels) {
        float[][] colors = new float[3][pixels.length];
        for (int i = 0; i < pixels.length; i++) for (int c = 0; c < 3; c++) colors[c][i] = pixels[i] >> (16 - 8 * c) & 255;
        return colors;
    }

    /** With a grain of less than one step, which keeps wide gradients from showing bands. */
    static int[] join(float[][] colors) {
        int[] pixels = new int[colors[0].length];
        int grain = 1;
        for (int i = 0; i < pixels.length; i++) {
            int pixel = 0xFF;
            for (float[] color : colors) {
                grain = grain * 1103515245 + 12345;
                pixel = pixel << 8 | Math.min(255, (int) (color[i] + (grain >>> 16) / 65536f));
            }
            pixels[i] = pixel;
        }
        return pixels;
    }

    static float[] halve(float[] in, int width, int height) {
        int w = width / 2, h = height / 2;
        float[] out = new float[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int at = 2 * y * width + 2 * x;
            out[y * w + x] = (in[at] + in[at + 1] + in[at + width] + in[at + width + 1]) / 4;
        }
        return out;
    }

    static void blur(float[] color, int width, int height, int radius) {
        float[] turned = new float[color.length];
        box(color, turned, width, height, 1, width, radius);
        box(turned, color, height, width, width, 1, radius);
    }

    private static void box(float[] in, float[] out, int length, int lines, int step, int stride, int radius) {
        float share = 1f / (2 * radius + 1);
        for (int line = 0; line < lines; line++) {
            int start = line * stride, last = length - 1;
            float sum = 0;
            for (int i = -radius; i <= radius; i++) sum += in[start + Math.max(0, Math.min(last, i)) * step];
            for (int i = 0; i < length; i++) {
                out[start + i * step] = sum * share;
                sum += in[start + Math.min(last, i + radius + 1) * step] - in[start + Math.max(0, i - radius) * step];
            }
        }
    }
}
