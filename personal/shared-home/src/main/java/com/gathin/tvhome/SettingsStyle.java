package com.gathin.tvhome;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.widget.TextView;

/** The dark glass look shared by the personal settings screens. */
final class SettingsStyle {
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

    /** A line inside a glass sheet: only the focus, or a resting fill, gives it a shape of its own. */
    static Drawable line(Context context, int rest) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, shape(context, 0x38FFFFFF, 14, 0xFFFFFFFF));
        states.addState(new int[0], shape(context, rest, 14, 0));
        return states;
    }

    static Drawable row(Context context) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, shape(context, 0x38FFFFFF, 14, 0xFFFFFFFF));
        states.addState(new int[0], shape(context, 0x14FFFFFF, 14, 0));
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
