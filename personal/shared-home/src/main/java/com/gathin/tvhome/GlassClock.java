package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Home's large clock in translucent glass digits, with the date in shaded white below it. */
final class GlassClock {
    private GlassClock() {}

    static void apply(Activity home) {
        TextView clock = home.findViewById(R.id.clock), ampm = home.findViewById(R.id.ampm), date = home.findViewById(R.id.date);
        float density = home.getResources().getDisplayMetrics().density;
        clock.setTextSize(84);
        glass(clock);
        ampm.setTextSize(18);
        // On the digits' baseline; the characters hang a little below it, so lift them until both end level.
        LinearLayout.LayoutParams beside = (LinearLayout.LayoutParams) ampm.getLayoutParams();
        beside.gravity = -1;
        beside.bottomMargin = 0;
        ampm.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            Rect ink = new Rect();
            ampm.getPaint().getTextBounds(ampm.getText().toString(), 0, ampm.length(), ink);
            view.setTranslationY(-ink.bottom);
        });
        date.setTextSize(18);
        date.setLetterSpacing(0.04f);
        date.setPadding(Math.round(5 * density), 0, Math.round(8 * density), Math.round(6 * density));
        for (TextView text : new TextView[]{ampm, date}) {
            text.setTextColor(0xFFFFFFFF);
            shade(text, 5, 0x99000000);
        }
        unclipped(clock, ampm, date);
    }

    /**
     * The one shade for words that lie on the bare picture. A TextView cuts its own shadow off at its box, which looks
     * like a dark plate behind them. White words on clear glass wear it too; dark words and dark glass need none.
     */
    static void shade(TextView text, float radius, int color) {
        float density = text.getResources().getDisplayMetrics().density;
        text.setShadowLayer(0, 0, 0, 0);
        text.setBackground(new Shade(text, radius * density, radius * density / 4, color));
    }

    /** A static gradient on the text itself, and its shade drawn apart: the gradient would colour the text's own shadow white. */
    static void glass(TextView text) {
        shade(text, 6, 0x73000000);
        text.addOnLayoutChangeListener((View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) -> {
            if (b - t == ob - ot && text.getPaint().getShader() != null) return;
            text.getPaint().setShader(new LinearGradient(0, (b - t) * .15f, 0, (b - t) * .9f,
                    0xFFFFFFFF, 0xC8FFFFFF, Shader.TileMode.CLAMP));
            text.invalidate();
        });
    }

    /** Lets the shade of these words run past their own boxes; cut off there it looks like a plate behind them. */
    static void unclipped(View... words) {
        for (View word : words) ((ViewGroup) word.getParent()).setClipChildren(false);
    }

    private static final class Shade extends Drawable {
        private final TextView text;
        private final TextPaint paint = new TextPaint();
        private final BlurMaskFilter blur;
        private final float down;
        private final int color;

        Shade(TextView text, float radius, float down, int color) {
            this.color = color;
            this.text = text;
            this.down = down;
            blur = new BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL);
        }

        @Override public void draw(Canvas canvas) {
            Layout layout = text.getLayout();
            if (layout == null || layout.getLineCount() == 0) return;
            paint.set(text.getPaint());
            paint.setShader(null);
            paint.setColor(color);
            paint.setMaskFilter(blur);
            CharSequence words = layout.getText();
            canvas.drawText(words, 0, words.length(), text.getTotalPaddingLeft() + layout.getLineLeft(0),
                    text.getTotalPaddingTop() + layout.getLineBaseline(0) + down, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
