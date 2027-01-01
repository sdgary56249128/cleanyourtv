package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/** The background of Home's own pages: its wallpaper, blurred until only the colours are left. */
final class FrostedPage {
    /** White text on the top rows of a sheet stays readable up to about this brightness of the picture. */
    private static final int BRIGHTEST = 110;
    private static Bitmap source, soft;

    private FrostedPage() {}

    static Drawable background() {
        Bitmap frost = FrostedDock.latest;
        if (frost == null) return SettingsStyle.background();   // no picture, or the blur is off
        if (frost != source) {
            // The dock's small copy, blurred some more: stretched over a whole screen its pixels would show.
            soft = shaded(evened(frost), 0x8C0B1424, 0xA60B1424, 0xBF080E1A);
            source = frost;
        }
        return new Picture(soft);
    }

    /** A bright picture is brought down first, so white text keeps its contrast; a darker one stays as it is. */
    private static Bitmap evened(Bitmap frost) {
        int[] pixels = new int[frost.getWidth() * frost.getHeight()];
        frost.getPixels(pixels, 0, frost.getWidth(), 0, 0, frost.getWidth(), frost.getHeight());
        int over = brightness(pixels) - BRIGHTEST;
        if (over <= 0) return frost;
        Bitmap picture = frost.copy(Bitmap.Config.ARGB_8888, true);
        new Canvas(picture).drawColor(android.graphics.Color.argb(255 * over / (BRIGHTEST + over), 0, 0, 0));
        return picture;
    }

    /** How bright the brightest tenth starts, 0 to 255: one snowy corner counts, a few lamps do not. */
    static int brightness(int[] pixels) {
        int[] count = new int[256];
        for (int pixel : pixels) count[((pixel >> 16 & 255) * 54 + (pixel >> 8 & 255) * 183 + (pixel & 255) * 19) >> 8]++;
        int left = pixels.length / 10, level = 255;
        while (level > 0 && (left -= count[level]) >= 0) level--;
        return level;
    }

    /** The same colours, lighter: behind the idle clock there is only large text to keep readable. */
    static Drawable calm() {
        Bitmap frost = FrostedDock.latest;
        return frost == null ? SettingsStyle.background() : new Picture(shaded(frost, 0x59000000, 0x59000000, 0x73000000));
    }

    /** The shade is painted into the picture, so a page draws one opaque picture and nothing over it. */
    private static Bitmap shaded(Bitmap frost, int... colors) {
        Bitmap picture = FrostedDock.prepare(FrostedDock.prepare(frost, 2), 2).copy(Bitmap.Config.ARGB_8888, true);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        shade.setBounds(0, 0, picture.getWidth(), picture.getHeight());
        shade.draw(new Canvas(picture));
        return picture;
    }

    static Drawable panel(Context context) { return new GlassPanel(context); }

    /** Fills the page and keeps the picture's shape, as the wallpaper itself does. */
    private static final class Picture extends Drawable {
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Bitmap bitmap;
        private final Rect part = new Rect();

        Picture(Bitmap bitmap) { this.bitmap = bitmap; }

        @Override public void draw(Canvas canvas) {
            Rect to = getBounds();
            if (to.isEmpty()) return;
            int w = bitmap.getWidth(), h = bitmap.getHeight();
            int wide = Math.min(w, Math.max(1, h * to.width() / to.height())), high = Math.min(h, Math.max(1, w * to.height() / to.width()));
            part.set((w - wide) / 2, (h - high) / 2, (w + wide) / 2, (h + high) / 2);
            canvas.drawBitmap(bitmap, part, to, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
