package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** A Wi-Fi fan with 0 to 3 arcs lit; the rest stay faint. */
final class WifiSignal extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int lit;

    WifiSignal(int lit) {
        this.lit = lit;
        paint.setColor(0xFFFFFFFF);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override public void draw(Canvas canvas) {
        float size = Math.min(getBounds().width(), getBounds().height()), x = getBounds().exactCenterX(), y = getBounds().top + size * .84f;
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        canvas.drawCircle(x, y - size * .04f, size * .085f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(size * .1f);
        for (int i = 1; i <= 3; i++) {
            float r = size * .215f * i;
            paint.setAlpha(i <= lit ? 255 : 77);
            canvas.drawArc(x - r, y - r, x + r, y + r, 225, 90, false, paint);
        }
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
