package com.gathin.tvhome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.Process;
import java.io.File;
import java.io.FileNotFoundException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Takes pictures from the transfer helper into Home's wallpapers folder. Refuses every app with another signature. */
public final class WallpaperInbox extends ContentProvider {
    private void check() {
        if (Binder.getCallingUid() != Process.myUid() && getContext().getPackageManager()
                .checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
            throw new SecurityException("Only the transfer helper may add wallpapers");
        }
    }

    private static File folder(Context context) {
        File base = Config.dir(context);
        if (base == null) return null;
        File folder = new File(base, "wallpapers");
        return folder.isDirectory() || folder.mkdirs() ? folder : null;
    }

    private File part(String name) throws FileNotFoundException {
        File folder = folder(getContext());
        if (folder == null || name == null || !name.matches("upload-[0-9a-f]{1,16}\\.part")) throw new FileNotFoundException("Unknown upload");
        return new File(folder, name);
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        check();
        return ParcelFileDescriptor.open(part(uri.getLastPathSegment()), ParcelFileDescriptor.MODE_WRITE_ONLY
                | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE);
    }

    @Override public Bundle call(String method, String name, Bundle extras) {
        check();
        Bundle result = new Bundle();
        try {
            File part = part(name);
            if ("keep".equals(method)) result.putBoolean("kept", keep(getContext(), part));
            part.delete();   // renamed when kept, so only a refused or broken upload is still there
        } catch (FileNotFoundException unknown) { result.putBoolean("kept", false); }
        return result;
    }

    private static synchronized boolean keep(Context context, File part) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(part.getPath(), options);
        String type = options.outMimeType;
        String ending = "image/jpeg".equals(type) ? ".jpg" : "image/png".equals(type) ? ".png" : "image/webp".equals(type) ? ".webp" : null;
        if (ending == null || options.outWidth <= 0 || options.outHeight <= 0) return false;
        // Plain ASCII names: the saved profile lists wallpapers by name.
        String base = "phone-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT));
        File target = new File(part.getParentFile(), base + ending);
        for (int i = 2; target.exists(); i++) target = new File(part.getParentFile(), base + "-" + i + ending);
        if (!part.renameTo(target)) return false;
        changed(context);
        Thumbnails.ahead(context, java.util.Collections.singletonList(target));
        return true;
    }

    /** Home rebuilds when it next comes to the front. */
    static void changed(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putLong(Config.SETTINGS_REVISION_KEY, prefs.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
