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
    private static Bitmap source, soft;

    private FrostedPage() {}

    static Drawable background() {
        Bitmap frost = FrostedDock.latest;
        if (frost == null) return SettingsStyle.background();   // no picture, or the blur is off
        if (frost != source) {
            // The dock's small copy, blurred some more: stretched over a whole screen its pixels would show.
            soft = shaded(frost, 0x8C0B1424, 0xA60B1424, 0xBF080E1A);
            source = frost;
        }
        return new Picture(soft);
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

    static Drawable panel(Context context) { return new GlassPanel(context, 22); }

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

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
