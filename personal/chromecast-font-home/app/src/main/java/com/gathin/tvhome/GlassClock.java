package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.LinearGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.view.View;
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
            text.setShadowLayer(5 * density, 0, density, 0xB3000000);
        }
    }

    /** A static gradient on the text itself: no blur and no extra layer to draw. */
    static void glass(TextView text) {
        float density = text.getResources().getDisplayMetrics().density;
        text.setShadowLayer(6 * density, 0, 1.5f * density, 0x59000000);
        text.addOnLayoutChangeListener((View view, int l, int t, int r, int b, int ol, int ot, int or, int ob) -> {
            if (b - t == ob - ot && text.getPaint().getShader() != null) return;
            text.getPaint().setShader(new LinearGradient(0, (b - t) * .15f, 0, (b - t) * .9f,
                    0xFFFFFFFF, 0x99FFFFFF, Shader.TileMode.CLAMP));
            text.invalidate();
        });
    }
}
