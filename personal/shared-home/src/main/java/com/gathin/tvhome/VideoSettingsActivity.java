package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ResolveInfo;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.InputStream;

/** Local, silent video behind Home's app tiles. Opt-in and off by default. */
public final class VideoSettingsActivity extends Activity {
    private static final int PICK_VIDEO = 40;
    private TextView toggle;
    private TextView choose;
    private TextView status;

    static File videoFile(Context context) {
        File directory = context.getExternalFilesDir(null);
        if (directory == null) directory = context.getFilesDir();
        return new File(directory, "background.mp4");
    }

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(LauncherLocale.wrap(base)); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (40 * getResources().getDisplayMetrics().density);
        rows.setPadding(padding, padding, padding, padding);
        rows.setBackground(SettingsStyle.background());
        setContentView(rows);
        TextView title = SettingsStyle.text(this, getString(R.string.personal_video_title), 27, Color.WHITE);
        rows.addView(title);
        status = SettingsStyle.text(this, "", 15, 0xB3FFFFFF); rows.addView(status);
        toggle = addButton(rows, "");
        toggle.setOnClickListener(v -> {
            if (!videoFile(this).isFile()) {
                Toast.makeText(this, R.string.video_pick_first, Toast.LENGTH_LONG).show();
                return;
            }
            boolean enabled = getSharedPreferences("video_background", MODE_PRIVATE).getBoolean("enabled", false);
            getSharedPreferences("video_background", MODE_PRIVATE).edit().putBoolean("enabled", !enabled).apply();
            refresh();
        });
        choose = addButton(rows, getString(R.string.video_choose));
        choose.setOnClickListener(v -> {
            Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/mp4")
                    .addCategory(Intent.CATEGORY_OPENABLE);
            ResolveInfo handler = getPackageManager().resolveActivity(picker, 0);
            if (handler == null || handler.activityInfo.name.contains("DocumentsStub")) {
                new AlertDialog.Builder(this).setTitle(R.string.video_import_title)
                        .setMessage(R.string.video_no_picker)
                        .setPositiveButton(android.R.string.ok, null).show();
                return;
            }
            try {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/mp4")
                        .addCategory(Intent.CATEGORY_OPENABLE), PICK_VIDEO);
            } catch (ActivityNotFoundException missing) {
                Toast.makeText(this, R.string.video_no_picker, Toast.LENGTH_LONG).show();
            }
        });
        TextView home = addButton(rows, getString(R.string.video_home));
        home.setOnClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
        });
        refresh(); toggle.requestFocus();
    }

    private TextView addButton(LinearLayout rows, String label) {
        TextView button = SettingsStyle.button(this, label);
        float density = getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, (int) (52 * density));
        layout.topMargin = (int) (12 * density);
        rows.addView(button, layout);
        return button;
    }

    private void refresh() {
        boolean enabled = getSharedPreferences("video_background", MODE_PRIVATE).getBoolean("enabled", false);
        toggle.setText(enabled ? R.string.video_disable : R.string.video_enable);
        File file = videoFile(this);
        status.setText(getString(R.string.video_status, getString(enabled ? R.string.video_is_on : R.string.video_is_off),
                file.isFile() ? getString(R.string.video_imported, file.length() / 1024) : getString(R.string.video_missing)));
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_VIDEO || result != RESULT_OK || data == null || data.getData() == null) return;
        choose.setEnabled(false); toggle.setEnabled(false); status.setText(R.string.video_importing);
        new Thread(() -> {
            int message;
            try (InputStream input = getContentResolver().openInputStream(data.getData())) {
                if (input == null) throw new java.io.IOException("No input");
                VideoFiles.replace(input, videoFile(this));
                message = R.string.video_done;
            } catch (Exception error) { message = R.string.video_failed; }
            final int notice = message;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                choose.setEnabled(true); toggle.setEnabled(true); refresh();
                Toast.makeText(this, notice, Toast.LENGTH_LONG).show();
            });
        }, "video-import").start();
    }
}
