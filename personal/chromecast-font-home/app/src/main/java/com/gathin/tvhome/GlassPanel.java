package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** A sheet of glass: a tone, a light sheen from the top and a rim that is brightest at the upper edge. */
class GlassPanel extends Drawable {
    private final RectF shape = new RectF();
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private int height, shade;

    GlassPanel(Context context, float radiusDp) {
        radius = SettingsStyle.dp(context, radiusDp);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(SettingsStyle.dp(context, 1.25f));
    }

    /** Draws what lies behind the glass, if it has to, and returns the shade over it. */
    int behind(Canvas canvas, RectF shape, float radius) { return 0x33101A2C; }

    @Override public void draw(Canvas canvas) {
        shape.set(getBounds());
        float half = rim.getStrokeWidth() / 2;
        shape.inset(half, half);
        int under = behind(canvas, shape, radius);
        if (height != getBounds().height() || shade != under) {
            height = getBounds().height();
            shade = under;
            sheen.setShader(new LinearGradient(0, 0, 0, height, new int[]{over(under, 0x47), over(under, 0x1F), over(under, 0x14)}, new float[]{0, .35f, 1}, Shader.TileMode.CLAMP));
            rim.setShader(new LinearGradient(0, 0, 0, height, new int[]{0xB3FFFFFF, 0x33FFFFFF, 0x59FFFFFF}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
        }
        canvas.drawRoundRect(shape, radius, radius, sheen);
        canvas.drawRoundRect(shape, radius, radius, rim);
    }

    /** White of this strength over the shade, as one colour: filling the sheet twice costs this GPU a frame. */
    private static int over(int shade, int white) {
        float top = white / 255f, low = Color.alpha(shade) / 255f * (1 - top), all = top + low;
        return Color.argb(Math.round(all * 255), Math.round((255 * top + Color.red(shade) * low) / all),
                Math.round((255 * top + Color.green(shade) * low) / all), Math.round((255 * top + Color.blue(shade) * low) / all));
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
