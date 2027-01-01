package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home's pictures as a grid; one opens full screen, where it can be used or deleted. */
public final class WallpaperGalleryActivity extends Activity {
    private static final int COLUMNS = 4;
    private final List<File> files = new ArrayList<>();
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final LruCache<String, Bitmap> thumbnails = new LruCache<String, Bitmap>(16 * 1024 * 1024) {
        @Override protected int sizeOf(String name, Bitmap bitmap) { return bitmap.getByteCount(); }
    };
    private SharedPreferences prefs;
    private FrameLayout root;
    private RecyclerView grid;
    private TextView all, none, empty;
    private View preview;
    private boolean moving;
    private int opened = -1;

    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(LauncherLocale.wrap(base)); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        moving = Config.load(this).animations && android.animation.ValueAnimator.areAnimatorsEnabled();
        root = new FrameLayout(this);
        root.setBackground(FrostedPage.background());
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(44), dp(32), dp(44), 0);
        TextView title = SettingsStyle.text(this, getString(R.string.gallery_title), 27, 0xFFFFFFFF);
        title.setPadding(dp(6), 0, 0, dp(16));
        page.addView(title);
        LinearLayout bar = new LinearLayout(this);
        all = button(bar, R.string.gallery_all, () -> {
            SharedPreferences.Editor edit = prefs.edit().remove(ThemeLibrary.wallpaperKey(this));
            // Without an interval Home would stay on one picture.
            if (Config.load(this).wallpaperRotationMinutes <= 0) edit.putInt("wallpaper_rotation_minutes", 30);
            edit.commit();
            used();
        });
        none = button(bar, R.string.wallpaper_none, () -> {
            prefs.edit().putString(ThemeLibrary.wallpaperKey(this), WallpaperRotation.CHOICE_NONE).commit();
            used();
        });
        Intent phone = phoneTransfer(this);
        if (phone != null) button(bar, R.string.gallery_add, () -> startActivity(phone)).setId(R.id.galleryAdd);
        page.addView(bar);
        empty = SettingsStyle.text(this, getString(R.string.gallery_empty), 15, 0x99FFFFFF);
        empty.setPadding(dp(6), dp(24), 0, 0);
        page.addView(empty);
        grid = new RecyclerView(this);
        grid.setLayoutManager(new GridLayoutManager(this, COLUMNS));
        grid.setItemAnimator(null);
        grid.setClipToPadding(false);
        grid.setPadding(0, dp(12), 0, dp(28));
        grid.setAdapter(new Pictures());
        page.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(page);
        new FocusGlide(this, root, grid, moving, SettingsStyle.CARD);
        setContentView(root);
        all.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        if (preview == null) reload();
    }

    @Override protected void onDestroy() { decoder.shutdownNow(); super.onDestroy(); }

    @Override public void onBackPressed() { if (preview != null) closePreview(); else super.onBackPressed(); }

    /** The transfer screen of the helper app, or null while it is not installed. */
    static Intent phoneTransfer(android.content.Context context) {
        return context.getPackageManager().getLeanbackLaunchIntentForPackage("com.gathin.tvhome.helper");
    }

    private void reload() {
        files.clear();
        File dir = ThemeLibrary.pictureDir(this);   // a chosen library theme brings its own pictures
        File single = dir == null ? null : new File(dir, Config.WALLPAPER_NAME);
        if (single != null && single.isFile()) files.add(single);
        files.addAll(WallpaperRotation.images(dir == null ? null : new File(dir, "wallpapers")));
        String choice = prefs.getString(ThemeLibrary.wallpaperKey(this), null);
        all.setText(choice == null && Config.load(this).wallpaperRotationMinutes > 0 ? getString(R.string.gallery_chosen, getString(R.string.gallery_all)) : getString(R.string.gallery_all));
        none.setText(WallpaperRotation.CHOICE_NONE.equals(choice)
                ? getString(R.string.gallery_chosen, getString(R.string.wallpaper_none)) : getString(R.string.wallpaper_none));
        empty.setVisibility(files.isEmpty() ? View.VISIBLE : View.GONE);
        grid.getAdapter().notifyDataSetChanged();
    }

    private void used() {
        WallpaperInbox.changed(this);
        setResult(RESULT_OK);
        reload();
    }

    // ---- full-screen preview -----------------------------------------------------------------------

    private void open(int position) {
        File file = files.get(position);
        opened = position;
        FrameLayout cover = new FrameLayout(this);
        cover.setBackgroundColor(0xFF000000);
        cover.setClickable(true);
        ImageView picture = new ImageView(this);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(8), dp(8), dp(-2), dp(8));
        bar.setBackground(SettingsStyle.shape(this, 0xB3101828, SettingsStyle.SHEET, 0));
        choices(bar, file);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = dp(32);
        cover.addView(bar, params);
        new FocusGlide(this, cover, bar, moving);
        if (moving) {
            cover.setAlpha(0);
            cover.animate().alpha(1).setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).withLayer().start();
        }
        preview = cover;
        root.getChildAt(0).setVisibility(View.INVISIBLE);   // nothing under the picture can take focus
        root.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        bar.getChildAt(0).requestFocus();
        int width = getResources().getDisplayMetrics().widthPixels;
        decoder.execute(() -> {
            Bitmap bitmap = decode(file, width);
            runOnUiThread(() -> { if (preview == cover) picture.setImageBitmap(bitmap); });
        });
    }

    private void choices(LinearLayout bar, File file) {
        bar.removeAllViews();
        button(bar, R.string.gallery_use, () -> {
            prefs.edit().putString(ThemeLibrary.wallpaperKey(this), file.getName()).commit();
            closePreview();
            used();
        }).setId(R.id.galleryUse);
        if (ThemeLibrary.activeDir(this) == null) button(bar, R.string.gallery_delete, () -> {
            bar.removeAllViews();
            TextView question = SettingsStyle.text(this, getString(R.string.gallery_delete_question), 16, 0xFFFFFFFF);
            question.setPadding(dp(8), 0, dp(18), 0);
            bar.addView(question);
            button(bar, android.R.string.cancel, () -> choices(bar, file)).requestFocus();
            button(bar, R.string.gallery_delete, () -> delete(file));
        }).setId(R.id.galleryDelete);
        button(bar, R.string.settings_back, this::closePreview);
        bar.getChildAt(0).requestFocus();
    }

    private void delete(File file) {
        if (!file.delete()) { Toast.makeText(this, R.string.gallery_delete_failed, Toast.LENGTH_LONG).show(); return; }
        thumbnails.remove(file.getName());
        if (file.getName().equals(prefs.getString(ThemeLibrary.wallpaperKey(this), null))) prefs.edit().remove(ThemeLibrary.wallpaperKey(this)).commit();
        closePreview();
        used();
    }

    private void closePreview() {
        root.getChildAt(0).setVisibility(View.VISIBLE);
        View cover = preview;
        preview = null;
        if (moving) cover.animate().alpha(0).setDuration(SettingsStyle.LEAVE_MS).withLayer().withEndAction(() -> root.removeView(cover)).start();
        else root.removeView(cover);
        int position = opened;
        grid.post(() -> {
            if (files.isEmpty()) { all.requestFocus(); return; }
            int wanted = Math.min(position, files.size() - 1);
            grid.scrollToPosition(wanted);
            grid.post(() -> {
                RecyclerView.ViewHolder holder = grid.findViewHolderForAdapterPosition(wanted);
                if (holder != null) holder.itemView.requestFocus(); else all.requestFocus();
            });
        });
    }

    // ---- grid --------------------------------------------------------------------------------------

    private final class Pictures extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override public int getItemCount() { return files.size(); }

        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            FrameLayout tile = new FrameLayout(WallpaperGalleryActivity.this);
            tile.setId(R.id.galleryPicture);
            tile.setFocusable(true);
            tile.setClickable(true);
            int width = (parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight()) / COLUMNS;
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(-1, (width - dp(12)) * 9 / 16);
            params.setMargins(dp(6), dp(6), dp(6), dp(6));
            tile.setLayoutParams(params);
            tile.setBackground(SettingsStyle.shape(WallpaperGalleryActivity.this, 0x14FFFFFF, SettingsStyle.CARD, 0));
            tile.setClipToOutline(true);
            ImageView picture = new ImageView(WallpaperGalleryActivity.this);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            tile.addView(picture, new FrameLayout.LayoutParams(-1, -1));
            TextView mark = SettingsStyle.text(WallpaperGalleryActivity.this, "✓", 14, 0xFF101828);
            mark.setGravity(Gravity.CENTER);
            mark.setBackground(SettingsStyle.shape(WallpaperGalleryActivity.this, 0xFFFFFFFF, 13, 0));
            FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.TOP | Gravity.END);
            corner.setMargins(0, dp(8), dp(8), 0);
            tile.addView(mark, corner);
            return new RecyclerView.ViewHolder(tile) {};
        }

        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            File file = files.get(position);
            FrameLayout tile = (FrameLayout) holder.itemView;
            ImageView picture = (ImageView) tile.getChildAt(0);
            boolean used = file.getName().equals(prefs.getString(ThemeLibrary.wallpaperKey(WallpaperGalleryActivity.this), null));
            tile.getChildAt(1).setVisibility(used ? View.VISIBLE : View.GONE);
            tile.setContentDescription(getString(R.string.gallery_picture, position + 1));
            tile.setOnClickListener(view -> { if (holder.getBindingAdapterPosition() >= 0) open(holder.getBindingAdapterPosition()); });
            picture.setTag(file.getName());
            Bitmap ready = thumbnails.get(file.getName());
            picture.setImageBitmap(ready);
            if (ready != null) return;
            decoder.execute(() -> {
                Bitmap bitmap = decode(file, dp(240));
                if (bitmap == null) return;
                runOnUiThread(() -> {
                    thumbnails.put(file.getName(), bitmap);
                    if (file.getName().equals(picture.getTag())) picture.setImageBitmap(bitmap);
                });
            });
        }
    }

    /** Roughly {@code width} pixels wide, upright; null for a file Android cannot read. */
    private static Bitmap decode(File file, int width) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            int degrees = WallpaperOrientation.degrees(file);
            int across = WallpaperOrientation.sideways(degrees) ? options.outHeight : options.outWidth;
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while (across / (options.inSampleSize * 2) >= width) options.inSampleSize *= 2;
            while (!WallpaperSize.accepted(options.outWidth / options.inSampleSize, options.outHeight / options.inSampleSize)
                    && options.inSampleSize < 64) options.inSampleSize *= 2;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bitmap = BitmapFactory.decodeFile(file.getPath(), options);
            return bitmap == null || degrees == 0 ? bitmap : WallpaperOrientation.apply(bitmap, degrees);
        } catch (RuntimeException | OutOfMemoryError unreadable) { return null; }
    }

    private TextView button(LinearLayout bar, int label, Runnable run) {
        TextView button = SettingsStyle.button(this, getString(label));
        button.setBackground(SettingsStyle.line(this, 0x14FFFFFF));
        button.setOnClickListener(view -> {
            try { run.run(); }
            catch (ActivityNotFoundException gone) { Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show(); }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(44));
        params.rightMargin = dp(10);
        bar.addView(button, params);
        return button;
    }

    private int dp(float value) { return SettingsStyle.dp(this, value); }
}
