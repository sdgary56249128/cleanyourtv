package com.gathin.tvhome;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.TextView;

/** The dark glass look shared by the personal settings screens. */
final class SettingsStyle {
    /** Starts gently and settles softly, like the light that moves between the tiles of Home. */
    static final android.view.animation.Interpolator CURVE = new android.view.animation.PathInterpolator(.3f, .15f, .1f, 1f);
    /** Every page, menu and outline moves in this time and leaves in that one. */
    static final int MOVE_MS = 350, LEAVE_MS = 200;
    /**
     * Corners in dp. Every single line and button has fully round ends (LINE is half of the tallest, a lower one is
     * rounded to its own half), and a glass sheet runs parallel to them 8 dp further out. Pictures keep a plain CARD.
     */
    static final int SHEET = 32, LINE = 24, CARD = 16;

    private SettingsStyle() {}

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static Drawable background() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1B2A4A, 0xFF0D1629, 0xFF0A1122});
    }

    static GradientDrawable shape(Context context, int fill, float radius, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(context, radius));
        if (stroke != 0) shape.setStroke(dp(context, 2), stroke);
        return shape;
    }

    /** A line inside a glass sheet: only a resting fill gives it a shape; FocusGlide marks the focus. */
    static Drawable line(Context context, int rest) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, shape(context, 0, LINE, 0));
        states.addState(new int[0], shape(context, rest, LINE, 0));
        return states;
    }

    static Drawable row(Context context) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, shape(context, 0x24FFFFFF, LINE, 0xFFFFFFFF));
        states.addState(new int[0], shape(context, 0x14FFFFFF, LINE, 0));
        return states;
    }

    static TextView text(Context context, CharSequence value, float size, int color) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setTypeface(UiFont.get(context, R.string.font_medium));
        return text;
    }

    /** One pressable line. */
    static TextView button(Context context, CharSequence label) {
        TextView button = text(context, label, 16, 0xFFFFFFFF);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setPadding(dp(context, 18), 0, dp(context, 18), 0);
        button.setBackground(row(context));
        button.setFocusable(true);
        button.setClickable(true);
        return button;
    }
}
