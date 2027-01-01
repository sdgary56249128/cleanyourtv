package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

/** One focus outline for a whole page: it glides from line to line instead of going out here and coming on there. */
final class FocusGlide extends View implements ViewTreeObserver.OnGlobalFocusChangeListener, ViewTreeObserver.OnPreDrawListener {
    private final ViewGroup page;
    private final View window;
    private final boolean moving;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final Rect from = new Rect(), to = new Rect(), clip = new Rect();
    private final float radius;
    private ValueAnimator move;
    private float part = 1;

    /** @param window the scrolling part of {@code page}; the outline stays inside it while its line scrolls in */
    FocusGlide(Context context, ViewGroup page, View window, boolean moving) { this(context, page, window, moving, SettingsStyle.LINE); }

    FocusGlide(Context context, ViewGroup page, View window, boolean moving, int corner) { this(context, page, window, moving, corner, 0xFFFFFFFF); }

    /** @param ink the outline's colour: white, or dark on light glass */
    FocusGlide(Context context, ViewGroup page, View window, boolean moving, int corner, int ink) {
        super(context);
        this.page = page;
        this.window = window;
        this.moving = moving;
        radius = SettingsStyle.dp(context, corner);
        // The outline marks the focus; the fill stays faint for the text's sake.
        fill.setColor(ink & 0x24FFFFFF);
        rim.setColor(ink);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(SettingsStyle.dp(context, 2));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (page instanceof FrameLayout) page.addView(this, new FrameLayout.LayoutParams(1, 1));
        else page.getOverlay().add(this);   // a list would give it a place of its own
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnGlobalFocusChangeListener(this);
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnGlobalFocusChangeListener(this);
        getViewTreeObserver().removeOnPreDrawListener(this);
        if (move != null) move.cancel();
        super.onDetachedFromWindow();
    }

    @Override public void onGlobalFocusChanged(View before, View now) {
        if (now == null) return;
        if (move != null) move.cancel();
        part = 1;
        if (!moving || getWidth() <= 1) { invalidate(); return; }
        QuickStart.go();
        from.set(getLeft(), getTop(), getRight(), getBottom());
        part = 0;
        move = ValueAnimator.ofFloat(0, 1).setDuration(SettingsStyle.MOVE_MS);
        move.setInterpolator(SettingsStyle.CURVE);
        move.addUpdateListener(animator -> { part = (float) animator.getAnimatedValue(); invalidate(); });
        move.start();
    }

    /** The line's place is read on every frame, so a list that scrolls under the outline takes it along. */
    @Override public boolean onPreDraw() {
        View line = page.findFocus();
        if (line == null || line.getWidth() == 0) return true;
        to.set(0, 0, line.getWidth(), line.getHeight());
        page.offsetDescendantRectToMyCoords(line, to);
        if (inside(line)) {
            // Its own scroll is taken off again by the conversion, so it goes in here.
            clip.set(0, window.getScrollY(), window.getWidth(), window.getScrollY() + window.getHeight());
            page.offsetDescendantRectToMyCoords(window, clip);
            to.offset(0, Math.max(0, clip.top - to.top) - Math.max(0, to.bottom - clip.bottom));
        }
        int l = between(from.left, to.left), t = between(from.top, to.top), r = between(from.right, to.right), b = between(from.bottom, to.bottom);
        if (l != getLeft() || t != getTop() || r != getRight() || b != getBottom()) {
            setLeft(l);
            setTop(t);
            setRight(r);
            setBottom(b);
        }
        return true;
    }

    private boolean inside(View line) {
        for (Object up = line.getParent(); up instanceof View; up = ((View) up).getParent()) if (up == window) return true;
        return false;
    }

    private int between(int a, int b) { return part >= 1 ? b : Math.round(a + (b - a) * part); }

    @Override protected void onDraw(Canvas canvas) {
        float half = rim.getStrokeWidth() / 2;
        shape.set(half, half, getWidth() - half, getHeight() - half);
        float round = Math.min(radius, shape.height() / 2);
        canvas.drawRoundRect(shape, round, round, fill);
        canvas.drawRoundRect(shape, round, round, rim);
    }
}
