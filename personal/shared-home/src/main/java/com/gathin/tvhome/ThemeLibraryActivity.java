package com.gathin.tvhome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.LinearLayout;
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

    static void addEntry(Activity page, LinearLayout rows, int request) {
        TextView row = new TextView(page, null, 0, R.style.SettingsRow);
        row.setId(R.id.personalThemesChoice);
        row.setText(R.string.theme_library_title);
        row.setOnClickListener(v -> page.startActivityForResult(new Intent(page, ThemeLibraryActivity.class), request));
        float density = page.getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, Math.round(52 * density));
        layout.topMargin = Math.round(10 * density);
        rows.addView(row, 0, layout);
        row.requestFocus();
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.personal_theme_library);
        list = findViewById(R.id.themeList);
        image = findViewById(R.id.themeImage);
        name = findViewById(R.id.themeName);
        detail = findViewById(R.id.themeDetails);
        try { entries = ThemeLibrary.entries(this); }
        catch (IOException | JSONException e) {
            Toast.makeText(this, "無法讀取主題庫", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        String[] labels = new String[entries.size()];
        String active = ThemeLibrary.selected(this).split("/", 2)[0];
        int current = 0;
        for (int i = 0; i < entries.size(); i++) {
            String id = entries.get(i).id;
            labels[i] = i == 0 ? ThemeLibrary.ORIGINAL : String.format(Locale.ROOT, "%02d  %s", i, id);
            if (id.equals(active)) current = i;
        }
        TextView activeLabel = findViewById(R.id.themeActive);
        activeLabel.setText("使用中 · " + labels[current]);
        list.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels));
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
        name.setText(index == 0 ? ThemeLibrary.ORIGINAL : entry.id);
        String description = index == 0 ? "使用 Mac 匯入的版面與桌布"
                : entry.count == 0 ? "配色與版面主題" : entry.count + " 張桌布";
        detail.setText(description + "　·　按確定套用");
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
        detail.setText("正在套用…");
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
                    detail.setText("未能套用，請確認儲存空間後重試");
                });
            }
        });
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
