package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Process;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small copies of the wallpapers, made once and kept in the cache: a 20 MB picture takes seconds to read, its copy a moment. */
final class Thumbnails {
    static final int WIDTH = 480;
    private static final ExecutorService AHEAD = Executors.newSingleThreadExecutor(run -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        run.run();
    }, "thumbnails"));

    private static File copy(Context context, File picture) {
        return new File(new File(context.getCacheDir(), "thumbnails"),
                Integer.toHexString(picture.getPath().hashCode()) + "-" + Long.toHexString(picture.lastModified()) + "-" + Long.toHexString(picture.length()) + ".jpg");
    }

    /** Off the main thread; null for a file Android cannot read. */
    static Bitmap get(Context context, File picture) {
        File copy = copy(context, picture);
        if (copy.isFile()) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap known = BitmapFactory.decodeFile(copy.getPath(), options);
            if (known != null) return known;
        }
        Bitmap small = decode(picture, WIDTH);
        if (small == null) return null;
        if (small.getWidth() > WIDTH) small = Bitmap.createScaledBitmap(small, WIDTH, Math.max(1, Math.round(small.getHeight() * (float) WIDTH / small.getWidth())), true);
        write(small, copy);
        return small;
    }

    /** Written beside its place first, so a half-written copy is never read. */
    private static void write(Bitmap small, File copy) {
        File folder = copy.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory()) return;
        File part = null;
        try {
            part = File.createTempFile("part", null, folder);
            try (FileOutputStream out = new FileOutputStream(part)) { small.compress(Bitmap.CompressFormat.JPEG, 88, out); }
            if (part.renameTo(copy)) part = null;
        } catch (IOException full) { /* made again next time */ }
        finally { if (part != null) part.delete(); }
    }

    /** Makes the copies that are missing, one after another and behind everything else. */
    static void ahead(Context context, List<File> pictures) {
        Context app = context.getApplicationContext();
        for (File picture : pictures) AHEAD.execute(() -> { if (picture.isFile() && !copy(app, picture).isFile()) get(app, picture); });
    }

    static void forget(Context context, File picture) { copy(context, picture).delete(); }

    /** Roughly {@code width} pixels wide, upright; null for a file Android cannot read. */
    static Bitmap decode(File file, int width) {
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
}
