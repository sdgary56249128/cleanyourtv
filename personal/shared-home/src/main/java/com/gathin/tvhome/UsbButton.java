package com.gathin.tvhome;

import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** A top button that is there only while a USB drive is: its space, the players that can open it, and the way out. */
final class UsbButton {
    private static final String[] PLAYERS = {"org.videolan.vlc", "com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.pro"};
    private final MainActivity home;
    private final TextView button;
    private final Runnable gone;
    private final BroadcastReceiver drives = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };

    /** @param gone runs when the last drive has left */
    UsbButton(MainActivity home, View.OnKeyListener keys, Runnable open, Runnable gone) {
        this.home = home;
        this.gone = gone;
        button = TopButtons.add(home, keys, R.id.btnUsb, R.drawable.ic_usb, R.string.usb_button, open);
        button.setVisibility(View.GONE);
        IntentFilter filter = new IntentFilter();
        for (String action : new String[]{Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_EJECT,
                Intent.ACTION_MEDIA_REMOVED, Intent.ACTION_MEDIA_BAD_REMOVAL, Intent.ACTION_MEDIA_UNMOUNTABLE}) filter.addAction(action);
        filter.addDataScheme("file");
        home.registerReceiver(drives, filter);   // only the system may send these
        refresh();
    }

    void close() { home.unregisterReceiver(drives); }

    private List<StorageVolume> plugged() {
        List<StorageVolume> found = new ArrayList<>();
        for (StorageVolume volume : home.getSystemService(StorageManager.class).getStorageVolumes()) {
            if (volume.isRemovable() && (readable(volume) || Environment.MEDIA_UNMOUNTABLE.equals(volume.getState()))) found.add(volume);
        }
        return found;
    }

    private static boolean readable(StorageVolume volume) {
        return Environment.MEDIA_MOUNTED.equals(volume.getState()) || Environment.MEDIA_MOUNTED_READ_ONLY.equals(volume.getState());
    }

    private void refresh() {
        boolean there = !plugged().isEmpty();
        if (there == (button.getVisibility() == View.VISIBLE)) return;
        if (there) {
            button.setAlpha(0);
            button.animate().alpha(1).setDuration(SettingsStyle.MOVE_MS).start();
        } else {
            boolean focused = button.isFocused();
            gone.run();
            if (focused) home.findViewById(R.id.btnWifi).requestFocus();
        }
        button.setVisibility(there ? View.VISIBLE : View.GONE);
    }

    /** The menu, or null when the drive has just been pulled out. */
    GlassMenu menu() {
        List<StorageVolume> all = plugged();
        if (all.isEmpty()) return null;
        StringBuilder title = new StringBuilder();
        boolean any = false;
        for (StorageVolume volume : all) {
            if (title.length() > 0) title.append('\n');
            title.append(volume.getDescription(home));
            if (!readable(volume)) { title.append(" · ").append(home.getString(R.string.usb_unreadable)); continue; }
            any = true;
            File root = Build.VERSION.SDK_INT >= 30 ? volume.getDirectory() : null;
            if (root != null && root.getTotalSpace() > 0) title.append(" · ").append(home.getString(R.string.usb_free,
                    Formatter.formatShortFileSize(home, root.getUsableSpace()), Formatter.formatShortFileSize(home, root.getTotalSpace())));
        }
        GlassMenu menu = new GlassMenu(home, title.toString());
        PackageManager apps = home.getPackageManager();
        if (any) for (String player : PLAYERS) {
            Intent leanback = apps.getLeanbackLaunchIntentForPackage(player), open = leanback != null ? leanback : apps.getLaunchIntentForPackage(player);
            if (open == null) continue;
            try {
                menu.row(apps.getApplicationIcon(player), GlassMenu.OWN_COLOURS, apps.getApplicationLabel(apps.getApplicationInfo(player, 0)).toString(),
                        home.getString(R.string.usb_open), () -> start(open));
            } catch (PackageManager.NameNotFoundException removed) { /* no longer installed */ }
        }
        // Android keeps ejecting to its own storage page.
        return menu.last(home.getDrawable(R.drawable.ic_settings), home.getString(R.string.usb_eject), () -> start(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)));
    }

    View view() { return button; }

    private void start(Intent intent) {
        try { home.startActivity(intent); }
        catch (ActivityNotFoundException | SecurityException missing) { Toast.makeText(home, R.string.not_available, Toast.LENGTH_LONG).show(); }
    }
}
