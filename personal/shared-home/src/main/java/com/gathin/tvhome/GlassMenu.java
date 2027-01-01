package com.gathin.tvhome;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.transition.Fade;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

/** The small frosted-glass menu that drops from a round top button. */
final class GlassMenu {
    private static final int WIDTH = 320, ROW = 48;
    /** For a row whose icon is an app's own. */
    static final int OWN_COLOURS = 1;
    private final MainActivity home;
    private final LinearLayout panel;
    private LinearLayout list;
    private final FrameLayout whole;
    private final PopupWindow popup;
    private final boolean moving;
    private boolean leaving, chosen;
    private final TextView heading;
    /** Only in a card that turns its pages in place: what is under the heading, and the colour of its words. */
    private FrameLayout body;
    private int ink = 0xFFFFFFFF;
    /** What Back goes to, in place of closing the card; the title of the row that has the focus first. */
    Runnable back;
    String start;

    GlassMenu(MainActivity home, String title) { this(home, title, dp(home, WIDTH)); }

    /** @param width in pixels */
    GlassMenu(MainActivity home, String title, int width) {
        this.home = home;
        panel = new LinearLayout(home);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(8), dp(14), dp(8), dp(8));
        panel.setBackground(sheet(home, panel));
        heading = SettingsStyle.text(home, title, 13, 0xCCFFFFFF);
        heading.setPadding(dp(18), 0, dp(18), dp(8));
        panel.addView(heading);
        list = column();
        whole = new FrameLayout(home);
        whole.addView(panel, new FrameLayout.LayoutParams(-1, -2));
        moving = Config.load(home).animations && android.animation.ValueAnimator.areAnimatorsEnabled();
        popup = new PopupWindow(whole, width, -2, true) {
            /** Back and a chosen row both come here: the menu goes the way it came, the keys return to Home at once. */
            @Override public void dismiss() {
                Runnable before = leaving || chosen ? null : back;
                if (before != null) { before.run(); return; }   // one page back, in the same card
                if (leaving || !moving || !isShowing()) { super.dismiss(); return; }
                leaving = true;
                setFocusable(false);
                update();
                whole.animate().alpha(0).scaleX(.96f).scaleY(.94f).setDuration(SettingsStyle.LEAVE_MS).setInterpolator(SettingsStyle.CURVE)
                        .withEndAction(this::dismiss).start();
            }
        };
        popup.setBackgroundDrawable(new ColorDrawable(0));   // lets Back close it
        popup.setAnimationStyle(0);
    }

    /** The menu's glass, over the frosted wallpaper behind {@code panel}. */
    static Drawable sheet(MainActivity home, View panel) {
        return new GlassPanel(home) {
            // Enough shade for white text over snow or sky; much more when there is no frost to separate it.
            @Override int behind(Canvas canvas, RectF shape, float radius) {
                return home.drawFrost(canvas, panel, shape, radius) ? 0x8C101A2C : 0xD9182338;
            }
        };
    }

    /** Gives one of the reference Home's own small menus this glass, focus and movement. */
    static void dress(MainActivity home, PopupWindow popup, boolean moving) {
        ViewGroup panel = (ViewGroup) popup.getContentView();
        int pad = SettingsStyle.dp(home, 8);
        panel.setElevation(0);
        panel.setBackground(sheet(home, panel));
        panel.setPadding(pad, pad, pad, pad);
        LinearLayout rows = panel.findViewById(R.id.rows);
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            if (!row.isFocusable()) continue;   // a separator
            row.setBackground(null);
            ((ImageView) row.findViewById(R.id.icon)).setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
            ((TextView) row.findViewById(R.id.title)).setTextColor(0xFFFFFFFF);
            ((TextView) row.findViewById(R.id.status)).setTextColor(0xCCFFFFFF);
        }
        new FocusGlide(home, panel, panel, moving);
        // Started in this same frame, so the new time and curve still count.
        if (moving) panel.animate().setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE);
        if (moving) popup.setExitTransition(new Fade().setDuration(SettingsStyle.LEAVE_MS));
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
        // In a card the rows are a little lower, so that the next one shows halfway and says there is more.
        list.addView(line(icon, tint, title, state, run), new LinearLayout.LayoutParams(-1, dp(body == null ? ROW : 44)));
        return this;
    }

    /** A row under the list that never scrolls away. */
    GlassMenu last(Drawable icon, String title, Runnable run) {
        View rule = new View(home);
        rule.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams thin = new LinearLayout.LayoutParams(-1, Math.max(1, dp(.75f)));
        thin.setMargins(dp(18), dp(6), dp(18), dp(6));
        panel.addView(rule, thin);
        panel.addView(line(icon, 0, title, "", run), new LinearLayout.LayoutParams(-1, dp(ROW)));
        return this;
    }

    private View line(Drawable icon, int tint, String title, String state, Runnable run) {
        LinearLayout row = new LinearLayout(home);
        row.setTag(title);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), 0, dp(18), 0);
        row.setFocusable(true);
        row.setClickable(true);
        ImageView picture = new ImageView(home);
        picture.setImageDrawable(icon);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(22), dp(22));
        params.rightMargin = dp(12);
        row.addView(picture, params);
        TextView name = SettingsStyle.text(home, title, 16, ink), end = SettingsStyle.text(home, state, 13, ink & 0xCCFFFFFF);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        end.setPadding(dp(10), 0, 0, 0);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(end);
        if (tint != OWN_COLOURS) picture.setColorFilter(tint != 0 ? tint : 0xFFFFFFFF);
        if (icon == null) picture.setVisibility(View.GONE);
        row.setOnClickListener(view -> { if (body == null) { chosen = true; dismiss(); } run.run(); });
        return row;
    }

    /** Under {@code anchor}. */
    void show(View anchor) {
        ScrollView scroll = new ScrollView(home) {
            // As tall as its rows, until the menu would leave the screen; then it scrolls.
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(dp(ROW * 5.5f), MeasureSpec.AT_MOST)); }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.addView(list);
        panel.addView(scroll, 1);
        new FocusGlide(home, whole, scroll, moving);
        whole.setPivotX(popup.getWidth());
        small();
        popup.showAsDropDown(anchor, 0, dp(10), Gravity.END);
        rise();
        focus(start);
    }

    /** A card at this place on the screen with something to read, whose pages turn in place: {@link #read} and {@link #list}. */
    void show(View anchor, View content, int x, int y, int ink, Runnable ok) {
        this.ink = ink;
        heading.setTextColor(ink);
        if (ink == 0xFFFFFFFF) GlassClock.shade(heading, 4, 0x80000000);
        panel.setBackground(new DockGlass(home, panel));
        panel.setDefaultFocusHighlightEnabled(false);
        body = new FrameLayout(home);
        panel.addView(body, 1);
        panel.setFocusable(true);
        keys(ok);
        body.addView(content);
        whole.setPivotX(0);
        small();
        popup.showAtLocation(anchor, Gravity.TOP | Gravity.LEFT, x, y);
        rise();
        panel.requestFocus();
    }

    /** Something to read: any arrow key or Back closes the card, OK runs {@code ok}. */
    private void keys(Runnable ok) {
        panel.setOnKeyListener((view, code, event) -> {
            if (code != android.view.KeyEvent.KEYCODE_ENTER && (code < android.view.KeyEvent.KEYCODE_DPAD_UP || code > android.view.KeyEvent.KEYCODE_DPAD_CENTER)) return false;
            if (!panel.isFocused() || event.getAction() != android.view.KeyEvent.ACTION_DOWN || event.getRepeatCount() != 0) return true;
            if (code == android.view.KeyEvent.KEYCODE_ENTER || code == android.view.KeyEvent.KEYCODE_DPAD_CENTER) ok.run(); else dismiss();
            return true;
        });
    }

    /** Back to something to read. */
    void read(String title, View content) {
        heading.setText(title);
        back = null;
        panel.setFocusable(true);
        panel.requestFocus();
        turn(content, -1);
    }

    /** Starts a page of rows in the open card; {@link #turn(boolean)} shows it. */
    void page(String title) {
        heading.setText(title);
        list = column();
        start = null;
    }

    /** The rows come in from the right, or from the left on the way back. The card keeps its size. */
    void turn(boolean back) {
        FrameLayout page = new FrameLayout(home);
        ScrollView scroll = new ScrollView(home);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.addView(list);
        page.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        // Inside the page, so that it slides along.
        new FocusGlide(home, page, scroll, moving, SettingsStyle.LINE, ink);
        if (body.getLayoutParams().height < 0) body.getLayoutParams().height = body.getHeight();
        turn(page, back ? -1 : 1);
    }

    private void turn(View next, int side) {
        View old = body.getChildAt(0);
        body.addView(next, new FrameLayout.LayoutParams(-1, -1));
        if (next instanceof FrameLayout) {
            focus(start);   // before the old page goes, or the focus would look for another place
            panel.setFocusable(false);
        }
        if (old != null) body.removeView(old);
        if (!moving) return;
        next.setAlpha(0);
        next.setTranslationX(side * dp(28));
        next.animate().alpha(1).translationX(0).setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).withLayer().start();
    }

    /** The state at the end of a row. */
    void state(String title, String state) {
        View row = list.findViewWithTag(title);
        if (row != null) ((TextView) ((ViewGroup) row).getChildAt(2)).setText(state);
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(home);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private void small() {
        whole.setPivotY(0);
        if (!moving) return;
        whole.setAlpha(0);
        whole.setScaleX(.94f);
        whole.setScaleY(.9f);
    }

    private void rise() {
        if (moving) whole.animate().alpha(1).scaleX(1).scaleY(1).setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).start();
    }

    boolean showing() { return popup.isShowing() && !leaving; }

    void onDismiss(Runnable run) { popup.setOnDismissListener(run::run); }

    void dismiss() { popup.dismiss(); }

    /** Gone at once: Home is leaving, or another menu opens. */
    void close() {
        leaving = true;
        whole.animate().cancel();
        popup.dismiss();
    }

    private int dp(float value) { return dp(home, value); }

    private static int dp(MainActivity home, float value) { return SettingsStyle.dp(home, value); }
}
