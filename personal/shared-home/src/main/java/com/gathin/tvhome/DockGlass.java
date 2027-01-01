package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** The dock's own glass for a card on the same page: its frost, its tone and its thin edge. */
final class DockGlass extends GlassPanel {
    private final MainActivity home;
    private final View panel;
    private final int opacity;
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final float radius;
    private LinearGradient tint;
    private int height;

    DockGlass(MainActivity home, View panel) {
        super(home);
        this.home = home;
        this.panel = panel;
        opacity = Config.load(home).dockOpacity;
        radius = SettingsStyle.dp(home, SettingsStyle.SHEET);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(SettingsStyle.dp(home, 1));
        edge.setColor(DockDecoration.GLASS_EDGE);
    }

    /** Whether dark words read better than white ones on this glass over the upper half of the picture. */
    static boolean light() {
        android.graphics.Bitmap frost = FrostedDock.latest;
        if (frost == null) return false;
        double sum = 0;
        int count = 0;
        for (int y = frost.getHeight() / 5; y < frost.getHeight() * 3 / 5; y++) for (int x = frost.getWidth() * 3 / 10; x < frost.getWidth() * 19 / 20; x++, count++)
            sum += android.graphics.Color.luminance(frost.getPixel(x, y));
        return light(sum / Math.max(1, count));
    }

    /** White on a luminance of .28 has a contrast of 3.2, the dark ink 5.6; white words carry a shade besides. */
    static boolean light(double luminance) { return luminance > .28; }

    /** Without a frosted wallpaper it is the menus' plain sheet. */
    @Override int behind(Canvas canvas, RectF shape, float radius) { return 0xD9182338; }

    @Override public void draw(Canvas canvas) {
        shape.set(getBounds());
        float half = edge.getStrokeWidth() / 2;
        shape.inset(half, half);
        if (tint == null || height != getBounds().height()) {
            height = getBounds().height();
            tint = DockDecoration.glass(opacity, height);
        }
        WallpaperPlayer wallpaper = home.wallpaper();
        if (wallpaper == null || !wallpaper.drawFrost(canvas, panel, shape, radius, tint)) { super.draw(canvas); return; }
        canvas.drawRoundRect(shape, radius, radius, edge);
    }
}
