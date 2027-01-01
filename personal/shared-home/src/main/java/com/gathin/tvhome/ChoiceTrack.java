package com.gathin.tvhome;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A row of values; the white mark slides to the chosen one. */
final class ChoiceTrack extends LinearLayout {
    private static final int REST = 0xCCFFFFFF, CHOSEN = 0xFF101828;
    private static final ArgbEvaluator MIX = new ArgbEvaluator();
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private ValueAnimator slide;
    private int chosen = -1;
    private float left, right, fromLeft, fromRight, part = 1;

    ChoiceTrack(Context context) {
        super(context);
        mark.setColor(0xFFFFFFFF);
        setWillNotDraw(false);
        radius = SettingsStyle.dp(context, 14);
        setBackground(SettingsStyle.shape(context, 0x40000000, 17, 0));
        int pad = SettingsStyle.dp(context, 3);
        setPadding(pad, pad, pad, pad);
    }

    void choose(int index, boolean animate) {
        boolean slides = animate && chosen >= 0 && index >= 0 && getWidth() > 0;
        if (slide != null) slide.cancel();
        fromLeft = left;
        fromRight = right;
        chosen = index;
        int[] colors = new int[getChildCount()];
        for (int i = 0; i < colors.length; i++) {
            TextView option = (TextView) getChildAt(i);
            option.setSelected(i == index);
            colors[i] = option.getCurrentTextColor();
        }
        part = slides ? 0 : 1;
        paint(colors);
        if (!slides) return;
        slide = ValueAnimator.ofFloat(0, 1).setDuration(SettingsStyle.MOVE_MS);
        slide.setInterpolator(SettingsStyle.CURVE);
        slide.addUpdateListener(animator -> { part = (float) animator.getAnimatedValue(); paint(colors); });
        slide.start();
    }

    private void paint(int[] from) {
        for (int i = 0; i < from.length; i++) {
            int to = i == chosen ? CHOSEN : REST, now = part >= 1 ? to : (int) MIX.evaluate(part, from[i], to);
            TextView option = (TextView) getChildAt(i);
            if (option.getCurrentTextColor() != now) option.setTextColor(now);
        }
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        if (slide != null) slide.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (chosen < 0 || chosen >= getChildCount()) return;
        View option = getChildAt(chosen);
        left = fromLeft + (option.getLeft() - fromLeft) * part;
        right = fromRight + (option.getRight() - fromRight) * part;
        canvas.drawRoundRect(left, option.getTop(), right, option.getBottom(), radius, radius, mark);
    }
}
