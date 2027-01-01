package com.gathin.tvhome;

import android.content.Intent;
import android.content.SharedPreferences;

/** The shared settings with the Sony remote's six app buttons as its Remote page. */
public final class SonySettingsActivity extends FontSettingsActivity {
    private static final int RECORD = 0, RENAME = 1, SHORT = 2, LONG = 3;
    /** The button whose own page is open, or -1. */
    private int slot = -1;
    /** The row of that page whose app list is open, or -1. */
    private int picking = -1;

    @Override void remote(Config config) {
        slot = picking = -1;
        for (int i = 0; i < 6; i++) {
            final int index = i;
            String key = KeyLearningActivity.slotKey(this, i), press = app(config, "", key), hold = app(config, "hold:", key);
            String value = key == null ? getString(R.string.six_key_missing)
                    : (press == null ? getString(R.string.wallpaper_theme_default) : label(press))
                    + (hold == null ? "" : " · " + getString(R.string.six_key_long_value, label(hold)));
            action(R.id.sixKey, KeyLearningActivity.slotName(this, i), getString(R.string.six_key_help), value, () -> open(index, 0));
        }
    }

    /** The app a press opens: the choice made on this TV, else the theme's, else null. */
    private String app(Config config, String press, String key) {
        String chosen = key == null ? null : prefs.getString(RemoteKeys.CHOICES_PREFIX + press + key, null);
        return chosen != null || key == null ? chosen : themeApp(config, press + key);
    }

    private void open(int index, int row) {
        cover(KeyLearningActivity.slotName(this, index));
        slot = index;
        picking = -1;
        Config config = Config.load(this);
        String key = KeyLearningActivity.slotKey(this, index);
        action(0, getString(R.string.six_key_record), getString(R.string.six_key_record_help),
                key == null ? getString(R.string.six_key_missing) : "", () -> startActivity(new Intent(this, KeyLearningActivity.class).putExtra("slot", index)));
        action(0, getString(R.string.six_key_rename), "", KeyLearningActivity.slotName(this, index), this::rename);
        press(R.string.six_key_short, "", key, config, SHORT);
        press(R.string.six_key_long, "hold:", key, config, LONG);
        action(0, getString(R.string.six_key_reset), getString(R.string.six_key_reset_help), "", () -> {
            if (key == null) { toast(getString(R.string.six_key_record_first)); return; }
            prefs.edit().remove(RemoteKeys.CHOICES_PREFIX + key).remove(RemoteKeys.CHOICES_PREFIX + "hold:" + key).apply();
            HomeKeyService.reloadAppKeys();
            InputKeyService.reloadAppKeys();
            open(index, focusedRow());
        });
        focusRow(row);
    }

    private void press(int title, String press, String key, Config config, int row) {
        String app = app(config, press, key);
        action(0, getString(title), "", app == null ? getString(R.string.wallpaper_theme_default) : label(app), () -> {
            if (key == null) { toast(getString(R.string.six_key_record_first)); return; }
            int index = slot;
            pickApp(getString(title), RemoteKeys.CHOICES_PREFIX + press + key, true);
            slot = index;
            picking = row;
        });
    }

    private void rename() {
        int index = slot;
        android.widget.EditText field = new android.widget.EditText(this);
        field.setSingleLine(true);
        field.setText(KeyLearningActivity.slotName(this, index));
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.six_key_rename).setView(field)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    String name = field.getText().toString().trim();
                    SharedPreferences.Editor edit = prefs.edit();
                    // An empty name brings the first one back.
                    if (name.isEmpty()) edit.remove("video_key_name_" + index); else edit.putString("video_key_name_" + index, name);
                    edit.apply();
                    open(index, RENAME);
                }).show();
    }

    /** From an app list to its button's page, from there to the six buttons. */
    @Override public void onBackPressed() {
        if (picking >= 0) { open(slot, picking); return; }
        slot = -1;
        super.onBackPressed();
    }

    /** Back from recording: the page shows the button as it is now. */
    @Override protected void onRestart() {
        super.onRestart();
        if (slot >= 0 && picking < 0) open(slot, RECORD);
    }
}
