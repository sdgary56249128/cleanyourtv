package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.json.JSONException;

public final class ThemeLibraryActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> previewJob;
    private int focused = -1;
    private boolean applying;
    private ListView list;
    private ImageView image;
    private TextView name, detail;
    private List<ThemeLibrary.Entry> entries;

    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(LauncherLocale.wrap(base)); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.personal_theme_library);
        findViewById(R.id.themePage).setBackground(FrostedPage.background());
        getWindow().setBackgroundDrawable(null);   // the page covers it
        findViewById(R.id.themeSheet).setBackground(FrostedPage.panel(this));
        list = findViewById(R.id.themeList);
        image = findViewById(R.id.themeImage);
        name = findViewById(R.id.themeName);
        detail = findViewById(R.id.themeDetails);
        try { entries = ThemeLibrary.entries(this); }
        catch (IOException | JSONException e) {
            Toast.makeText(this, R.string.themes_unreadable, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        String[] labels = new String[entries.size()];
        String active = ThemeLibrary.selected(this).split("/", 2)[0];
        int current = 0;
        for (int i = 0; i < entries.size(); i++) {
            String id = entries.get(i).id;
            labels[i] = i == 0 ? getString(R.string.themes_own) : String.format(Locale.ROOT, "%02d  %s", i, id);
            if (id.equals(active)) current = i;
        }
        TextView activeLabel = findViewById(R.id.themeActive);
        activeLabel.setText(getString(R.string.themes_active, labels[current]));
        list.setSelector(SettingsStyle.shape(this, 0x24FFFFFF, SettingsStyle.LINE, 0xFFFFFFFF));
        list.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, labels) {
            @Override public View getView(int index, View old, ViewGroup parent) {
                TextView row = (TextView) super.getView(index, old, parent);
                row.setTextColor(0xFFFFFFFF);
                row.setTextSize(16);
                return row;
            }
        });
        list.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View row, int index, long id) { preview(index); }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        list.setOnItemClickListener((parent, row, index, id) -> applyTheme(entries.get(index)));
        list.requestFocus();
        list.setSelection(current);
        preview(current);
    }

    private void preview(int index) {
        if (index == focused || applying) return;
        focused = index;
        ThemeLibrary.Entry entry = entries.get(index);
        image.setImageDrawable(null);
        name.setText(index == 0 ? getString(R.string.themes_own) : entry.id);
        String description = index == 0 ? getString(R.string.themes_own_help)
                : entry.count == 0 ? getString(R.string.themes_colors) : getString(R.string.themes_pictures, entry.count);
        detail.setText(getString(R.string.themes_apply, description));
        if (previewJob != null) previewJob.cancel(false);
        previewJob = worker.submit(() -> {
            BitmapFactory.Options sample = new BitmapFactory.Options();
            sample.inSampleSize = 2;
            Bitmap bitmap = null;
            if (index != 0) {
                try (InputStream in = getAssets().open("library/" + entry.id + "/screenshot.jpg")) {
                    bitmap = BitmapFactory.decodeStream(in, null, sample);
                } catch (IOException e) { android.util.Log.w("ThemeLibrary", "Preview unavailable", e); }
            } else {
                File dir = Config.dir(this);
                if (dir != null) {
                    List<File> images = WallpaperRotation.images(new File(dir, "wallpapers"));
                    File photo = images.isEmpty() ? new File(dir, Config.WALLPAPER_NAME) : images.get(0);
                    if (photo.isFile()) bitmap = BitmapFactory.decodeFile(photo.getPath(), sample);
                }
            }
            Bitmap loaded = bitmap;
            runOnUiThread(() -> { if (!isDestroyed() && !isFinishing() && focused == index) image.setImageBitmap(loaded); });
        });
    }

    private void applyTheme(ThemeLibrary.Entry entry) {
        if (applying) return;
        applying = true;
        list.setEnabled(false);
        detail.setText(R.string.themes_applying);
        worker.execute(() -> {
            try {
                ThemeLibrary.prepare(this, entry);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    ThemeLibrary.select(this, entry);
                    setResult(RESULT_OK);
                    finish();
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    applying = false;
                    list.setEnabled(true);
                    list.requestFocus();
                    detail.setText(R.string.themes_failed);
                });
            }
        });
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
