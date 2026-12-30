package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Round top buttons that open into a named capsule while focused. The name is the button's spoken description. */
final class TopButtons {
    private static final int CIRCLE = 42;

    private TopButtons() {}

    /** The running-apps button, made like its neighbours and put after Settings. */
    static TextView addTasks(MainActivity home, View.OnKeyListener keys, Runnable open) {
        LinearLayout bar = home.findViewById(R.id.topButtons);
        View settings = home.findViewById(R.id.btnSettings);
        TextView button = new TextView(home, null, 0, R.style.TopButtonIcon);
        button.setId(R.id.btnTasks);
        button.setContentDescription(home.getString(R.string.tasks_button));
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_tasks, 0, 0, 0);
        button.setCompoundDrawableTintList(((TextView) settings).getCompoundDrawableTintList());
        button.setNextFocusDownId(R.id.grid);
        button.setOnKeyListener(keys);
        button.setOnClickListener(view -> open.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(button, CIRCLE), dp(button, CIRCLE));
        params.setMarginStart(dp(button, 10));
        bar.addView(button, bar.indexOfChild(settings) + 1, params);
        return button;
    }

    static void expand(TextView button, boolean animate) {
        button.setSingleLine(true);
        button.setMaxWidth(Integer.MAX_VALUE);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setOnFocusChangeListener((view, focused) -> resize(button, focused, animate));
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

    /** The name changed under an open capsule: another VPN came up. */
    static void refresh(TextView button, boolean animate) {
        CharSequence name = button.getContentDescription();
        if (button.isFocused() && name != null && !name.toString().contentEquals(button.getText())) resize(button, true, animate);
    }

    private static void resize(TextView button, boolean open, boolean animate) {
        CharSequence name = button.getContentDescription();
        int from = button.getLayoutParams().width > 0 ? button.getLayoutParams().width : dp(button, CIRCLE), to = dp(button, CIRCLE);
        if (open && name != null && name.length() > 0) {
            button.setCompoundDrawablePadding(dp(button, 8));
            if (!name.toString().contentEquals(button.getText())) button.setText(name);
            // 10 dp, the 22 dp icon, 8 dp, the name, 16 dp.
            to = dp(button, 56) + (int) Math.ceil(button.getPaint().measureText(name.toString()));
        }
        Object old = button.getTag(R.id.btnTasks);
        if (old instanceof ValueAnimator) ((ValueAnimator) old).cancel();
        if (!animate || from == to) { width(button, to); if (!open) shut(button); return; }
        ValueAnimator grow = ValueAnimator.ofInt(from, to).setDuration(open ? 240 : 170);
        grow.setInterpolator(new DecelerateInterpolator(1.8f));
        int end = to;
        grow.addUpdateListener(animator -> {
            width(button, (int) animator.getAnimatedValue());
            if (!open && (int) animator.getAnimatedValue() == end) shut(button);
        });
        button.setTag(R.id.btnTasks, grow);
        grow.start();
    }

    private static void shut(TextView button) {
        if (button.isFocused()) return;
        button.setCompoundDrawablePadding(0);
        if (button.length() > 0) button.setText(null);
    }

    private static void width(TextView button, int width) {
        ViewGroup.LayoutParams params = button.getLayoutParams();
        params.width = width;
        button.setLayoutParams(params);
    }

    private static int dp(View view, float value) { return SettingsStyle.dp(view.getContext(), value); }
}
