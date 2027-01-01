package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;

/** The running-apps screen for a remote button; it passes on which apps "Close all" leaves alone. */
public final class TasksShortcut extends Activity {
    static final String TARGET = "com.gathin.tvhome/com.gathin.tvhome.TasksShortcut";

    /** Null while the helper is missing or signed by someone else. */
    static Intent tasks(Activity from) {
        Intent tasks = new Intent().setClassName("com.gathin.tvhome.helper", "com.gathin.tvhome.TasksActivity");
        PackageManager pm = from.getPackageManager();
        if (pm.resolveActivity(tasks, 0) == null
                || pm.checkSignatures(from.getPackageName(), "com.gathin.tvhome.helper") != PackageManager.SIGNATURE_MATCH) return null;
        return tasks.putExtra("keep", new String[]{VpnSwitch.ADGUARD, VpnSwitch.TAILSCALE});
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent tasks = tasks(this);
        try { if (tasks != null) startActivity(tasks.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)); }
        catch (ActivityNotFoundException | SecurityException updating) { /* the helper is being replaced */ }
        finish();
        overridePendingTransition(0, 0);
    }
}
