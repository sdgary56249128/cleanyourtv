package com.gathin.tvhome;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

/** The small frosted-glass menu that drops from a round top button. */
final class GlassMenu {
    private static final int WIDTH = 320, ROW = 48;
    private final MainActivity home;
    private final LinearLayout panel, list;
    private final PopupWindow popup;

    GlassMenu(MainActivity home, String title) {
        this.home = home;
        panel = new LinearLayout(home);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(14), dp(10), dp(10));
        panel.setBackground(new GlassPanel(home, 24) {
            // Enough shade for white text over snow or sky; much more when there is no frost to separate it.
            @Override int behind(Canvas canvas, RectF shape, float radius) {
                return home.drawFrost(canvas, panel, shape, radius) ? 0x59101A2C : 0xD9182338;
            }
        });
        TextView heading = SettingsStyle.text(home, title, 13, 0xCCFFFFFF);
        heading.setPadding(dp(14), 0, dp(14), dp(8));
        panel.addView(heading);
        list = new LinearLayout(home);
        list.setOrientation(LinearLayout.VERTICAL);
        popup = new PopupWindow(panel, dp(WIDTH), -2, true);
        popup.setBackgroundDrawable(new ColorDrawable(0));   // lets Back close it
        popup.setAnimationStyle(0);
    }

    /** Empties the changing part of the menu; {@link #focused} says where the focus was. */
    void clear() { list.removeAllViews(); }

    /** The title of the row that has the focus, or null. */
    String focused() {
        View row = list.getFocusedChild();
        return row == null ? null : (String) row.getTag();
    }

    void focus(String title) {
        View row = title == null ? null : list.findViewWithTag(title);
        if (row == null) row = list.getChildAt(0);
        if (row != null) row.requestFocus();
    }

    /** @param tint 0 for a white icon */
    GlassMenu row(Drawable icon, int tint, String title, String state, Runnable run) {
        list.addView(line(icon, tint, title, state, run), new LinearLayout.LayoutParams(-1, dp(ROW)));
        return this;
    }

    /** A row under the list that never scrolls away. */
    GlassMenu last(Drawable icon, String title, Runnable run) {
        View rule = new View(home);
        rule.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams thin = new LinearLayout.LayoutParams(-1, Math.max(1, dp(.75f)));
        thin.setMargins(dp(14), dp(6), dp(14), dp(6));
        panel.addView(rule, thin);
        panel.addView(line(icon, 0, title, "", run), new LinearLayout.LayoutParams(-1, dp(ROW)));
        return this;
    }

    private View line(Drawable icon, int tint, String title, String state, Runnable run) {
        LinearLayout row = new LinearLayout(home);
        row.setTag(title);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        StateListDrawable back = new StateListDrawable();
        back.addState(new int[]{android.R.attr.state_focused}, SettingsStyle.shape(home, 0x38FFFFFF, 14, 0xFFFFFFFF));
        back.addState(new int[0], new ColorDrawable(0));
        row.setBackground(back);
        row.setFocusable(true);
        row.setClickable(true);
        ImageView picture = new ImageView(home);
        picture.setImageDrawable(icon);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(22), dp(22));
        params.rightMargin = dp(12);
        row.addView(picture, params);
        TextView name = SettingsStyle.text(home, title, 16, 0xFFFFFFFF), end = SettingsStyle.text(home, state, 13, 0xCCFFFFFF);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        end.setPadding(dp(10), 0, 0, 0);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(end);
        picture.setColorFilter(tint != 0 ? tint : 0xFFFFFFFF);
        row.setOnClickListener(view -> { dismiss(); run.run(); });
        return row;
    }

    void show(View anchor) {
        ScrollView scroll = new ScrollView(home) {
            // As tall as its rows, until the menu would leave the screen; then it scrolls.
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(dp(ROW * 5.5f), MeasureSpec.AT_MOST)); }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.addView(list);
        panel.addView(scroll, 1);
        panel.setAlpha(0);
        panel.setScaleX(.94f);
        panel.setScaleY(.9f);
        panel.setPivotX(dp(WIDTH));
        panel.setPivotY(0);
        popup.showAsDropDown(anchor, 0, dp(10), Gravity.END);
        panel.animate().alpha(1).scaleX(1).scaleY(1).setDuration(220).setInterpolator(new DecelerateInterpolator(1.8f)).start();
        focus(null);
    }

    boolean showing() { return popup.isShowing(); }

    void onDismiss(Runnable run) { popup.setOnDismissListener(run::run); }

    void dismiss() { popup.dismiss(); }

    private int dp(float value) { return SettingsStyle.dp(home, value); }
}
