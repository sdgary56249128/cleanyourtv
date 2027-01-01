package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Round top buttons that open into a named capsule while focused. The name is the button's spoken description. */
final class TopButtons {
    private static final int CIRCLE = 42;

    private TopButtons() {}

    /** The running-apps button, made like its neighbours and put after Settings. */
    static TextView addTasks(MainActivity home, View.OnKeyListener keys, Runnable open) {
        return add(home, keys, R.id.btnTasks, R.drawable.ic_tasks, R.string.tasks_button, open);
    }

    /** The running-apps button goes after Settings, any other in front of Wi-Fi, where it pushes nothing aside. */
    static TextView add(MainActivity home, View.OnKeyListener keys, int id, int icon, int name, Runnable open) {
        LinearLayout bar = home.findViewById(R.id.topButtons);
        View settings = home.findViewById(R.id.btnSettings);
        TextView button = new TextView(home, null, 0, R.style.TopButtonIcon);
        button.setId(id);
        button.setContentDescription(home.getString(name));
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        button.setCompoundDrawableTintList(((TextView) settings).getCompoundDrawableTintList());
        button.setNextFocusDownId(R.id.grid);
        button.setOnKeyListener(keys);
        button.setOnClickListener(view -> open.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(button, CIRCLE), dp(button, CIRCLE));
        boolean tasks = id == R.id.btnTasks;
        if (tasks) params.setMarginStart(dp(button, 10)); else params.setMarginEnd(dp(button, 10));
        bar.addView(button, tasks ? bar.indexOfChild(settings) + 1 : bar.indexOfChild(home.findViewById(R.id.btnWifi)), params);
        return button;
    }

    static void expand(TextView button, boolean animate) {
        button.setSingleLine(true);
        button.setEllipsize(null);   // a closing capsule covers its name instead of cutting it to dots
        button.setMaxWidth(Integer.MAX_VALUE);
        // A name with Chinese in it has a taller line; lined up by their text, that capsule would sit lower than the rest.
        ((LinearLayout) button.getParent()).setBaselineAligned(false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setOnFocusChangeListener((view, focused) -> resize(button, focused || held(button), animate));
        button.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> button.post(() -> refresh(button, animate)));
        // Home refreshes the Wi-Fi button's icon and clears its text; keep the name while the capsule is open.
        button.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable text) {
                if (text.length() == 0 && button.isFocused()) button.post(() -> { if (button.isFocused()) resize(button, true, animate); });
            }
        });
    }

    /** Keeps the capsule open without the focus, for news: a VPN that is still connecting. */
    static void hold(TextView button, boolean open, boolean animate) {
        if (held(button) == open) return;
        button.setTag(R.id.btnVpn, open ? Boolean.TRUE : null);
        resize(button, open || button.isFocused(), animate);
    }

    static boolean held(View button) { return button.getTag(R.id.btnVpn) != null; }

    /** The name changed under an open capsule: another VPN came up. */
    static void refresh(TextView button, boolean animate) {
        CharSequence name = button.getContentDescription();
        if ((button.isFocused() || held(button)) && name != null && !name.toString().contentEquals(button.getText())) resize(button, true, animate);
    }

    private static void resize(TextView button, boolean open, boolean animate) {
        CharSequence name = button.getContentDescription();
        int to = dp(button, CIRCLE);
        if (open && name != null && name.length() > 0) {
            button.setCompoundDrawablePadding(dp(button, 8));
            if (!name.toString().contentEquals(button.getText())) button.setText(name);
            // 10 dp, the 22 dp icon, 8 dp, the name, 16 dp.
            to = dp(button, 56) + (int) Math.ceil(button.getPaint().measureText(name.toString()));
        }
        ViewGroup.LayoutParams params = button.getLayoutParams();
        if (params.width == to) { if (!open) shut(button); return; }
        Glide glide = Glide.of((ViewGroup) button.getParent());
        if (animate) glide.start();
        params.width = to;
        button.setLayoutParams(params);
        if (!open) { if (animate) glide.closing.add(button); else shut(button); }
    }

    private static void shut(TextView button) {
        if (button.isFocused() || held(button)) return;
        button.setCompoundDrawablePadding(0);
        if (button.length() > 0) button.setText(null);
    }

    /**
     * Moves the whole bar with one curve. The bar is laid out once, with its final widths; each frame then only places
     * the buttons between their old and new edges. A capsule that closes and one that opens stay in step, so the
     * buttons beside them do not tremble.
     */
    private static final class Glide implements ViewTreeObserver.OnPreDrawListener {
        private final ViewGroup bar;
        private final Map<View, int[]> from = new HashMap<>();
        final Set<TextView> closing = new HashSet<>();
        private ValueAnimator run;
        private float part = 1;

        private Glide(ViewGroup bar) { this.bar = bar; }

        static Glide of(ViewGroup bar) {
            Glide glide = (Glide) bar.getTag(R.id.btnTasks);
            if (glide == null) bar.setTag(R.id.btnTasks, glide = new Glide(bar));
            return glide;
        }

        /** Before the widths change. Losing and gaining the focus both come here; the first call has the edges. */
        void start() {
            if (bar.getWidth() == 0 || run != null && part == 0) return;
            if (run != null) run.cancel();
            from.clear();
            for (int i = 0; i < bar.getChildCount(); i++) {
                View child = bar.getChildAt(i);
                if (child.getVisibility() == View.VISIBLE && child.getWidth() > 0) from.put(child, new int[]{bar.getLeft() + child.getLeft(), bar.getLeft() + child.getRight()});
            }
            part = 0;
            bar.getViewTreeObserver().removeOnPreDrawListener(this);
            bar.getViewTreeObserver().addOnPreDrawListener(this);
            ValueAnimator next = ValueAnimator.ofFloat(0, 1).setDuration(SettingsStyle.MOVE_MS);
            next.setInterpolator(SettingsStyle.CURVE);
            next.addUpdateListener(animator -> { part = (float) animator.getAnimatedValue(); bar.invalidate(); });
            run = next;
            next.start();
        }

        /** After any layout of this frame, so one that comes in between cannot show the final widths early. */
        @Override public boolean onPreDraw() {
            int x = bar.getLeft();
            // The edges the layout wants: end to end from the bar's right edge, whatever this shows now.
            int right = bar.getWidth() - bar.getPaddingRight();
            for (int i = bar.getChildCount() - 1; i >= 0; i--) {
                View child = bar.getChildAt(i);
                if (child.getVisibility() == View.GONE) continue;
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                int width = params.width > 0 ? params.width : child.getMeasuredWidth();
                right -= params.rightMargin;
                int left = right - width;
                int[] old = from.get(child);
                child.setLeft(old == null ? left : Math.round(old[0] - x + (left - old[0] + x) * part));
                child.setRight(old == null ? right : Math.round(old[1] - x + (right - old[1] + x) * part));
                right = left - params.leftMargin;
            }
            if (part >= 1) {
                bar.getViewTreeObserver().removeOnPreDrawListener(this);
                run = null;
                for (TextView button : closing) shut(button);
                closing.clear();
            }
            return true;
        }
    }

    private static int dp(View view, float value) { return SettingsStyle.dp(view.getContext(), value); }
}
