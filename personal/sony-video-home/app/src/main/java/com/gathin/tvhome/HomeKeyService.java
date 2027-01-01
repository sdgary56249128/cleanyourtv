package com.gathin.tvhome;

import android.view.KeyEvent;

/** This personal build filters the six app shortcuts and Home. Sony handles all other remote buttons. */
public final class HomeKeyService extends ReferenceHomeKeyService {
    @Override protected boolean onKeyEvent(KeyEvent event) {
        // Taken here, or Android opens the stock Home first and it shows for most of a second.
        if (event.getKeyCode() == KeyEvent.KEYCODE_HOME) return super.onKeyEvent(event);
        if (!KeyLearningActivity.isAppKey(event.getKeyCode(), event.getScanCode())) return false;
        if (KeyLearningActivity.capture(event)) return true;
        if (!KeyLearningActivity.matchesSlot(this, event)) return false;
        return super.onKeyEvent(event);
    }
}
