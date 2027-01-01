package com.gathin.tvhome;

import android.os.Bundle;

public final class FontClockActivity extends ClockActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ClockZone.apply(getWindow().getDecorView());
    }
}
