package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.MediaStore;
import android.text.format.Formatter;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.MimeTypeMap;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Locale;

/** Shows the QR code, receives while this screen is open, and lists what arrived in Download. */
public final class TransferActivity extends Activity implements TransferServer.Receiver {
    private static final Uri HOME = Uri.parse("content://com.gathin.tvhome.wallpapers");
    private static final Uri DOWNLOADS = MediaStore.Downloads.EXTERNAL_CONTENT_URI;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Uri> packages = new ArrayDeque<>();
    /** New each time the screen is opened, so an old photo of the code opens nothing. */
    private final String key = String.format(Locale.ROOT, "%016x", new SecureRandom().nextLong());
    private TransferServer server;
    private int port, receiving;
    private boolean resumed, inFile;
    private ImageView code;
    private TextView address, status, heading;
    private LinearLayout rows;
    private ScrollView scroll;
    private long returnTo = -1;
    private String page;
    private boolean moving;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setPadding(dp(44), dp(30), dp(44), dp(22));
        LinearLayout left = column();
        left.addView(SettingsStyle.text(this, getString(R.string.transfer_title), 27, 0xFFFFFFFF));
        code = new ImageView(this);
        code.setBackground(SettingsStyle.shape(this, 0xFFFFFFFF, SettingsStyle.CARD, 0));
        code.setPadding(dp(16), dp(16), dp(16), dp(16));
        code.setScaleType(ImageView.ScaleType.FIT_CENTER);
        code.setContentDescription(getString(R.string.transfer_scan));
        LinearLayout.LayoutParams square = new LinearLayout.LayoutParams(dp(230), dp(230));
        square.topMargin = dp(18);
        left.addView(code, square);
        TextView scan = SettingsStyle.text(this, getString(R.string.transfer_scan), 16, 0xFFFFFFFF);
        scan.setPadding(0, dp(14), 0, 0);
        left.addView(scan);
        address = SettingsStyle.text(this, "", 12, 0x99FFFFFF);
        address.setPadding(0, dp(6), 0, 0);
        left.addView(address);
        status = SettingsStyle.text(this, "", 14, 0xFF9BE7B0);
        status.setPadding(0, dp(10), 0, 0);
        left.addView(status);
        root.addView(left, new LinearLayout.LayoutParams(dp(290), -1));
        LinearLayout right = column();
        heading = SettingsStyle.text(this, "", 21, 0xFFFFFFFF);
        heading.setPadding(dp(22), dp(5), 0, dp(20));
        right.addView(heading);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        rows = column();
        scroll.addView(rows);
        FrameLayout space = new FrameLayout(this), sheet = new FrameLayout(this);
        sheet.setBackground(new GlassPanel(this));
        sheet.setPadding(dp(8), dp(8), dp(8), dp(8));
        sheet.addView(scroll, new FrameLayout.LayoutParams(-1, -2));
        space.addView(sheet, new FrameLayout.LayoutParams(-1, -2));
        right.addView(space, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.leftMargin = dp(36);
        root.addView(right, params);
        FrameLayout whole = new FrameLayout(this);
        whole.setBackground(SettingsStyle.background());
        whole.addView(root, new FrameLayout.LayoutParams(-1, -1));
        moving = ValueAnimator.areAnimatorsEnabled();
        new FocusGlide(this, whole, scroll, moving);
        setContentView(whole);
        page = buildPage();
    }

    @Override protected void onStart() {
        super.onStart();
        InetAddress lan = lanAddress();
        if (lan != null) {
            server = new TransferServer(this, key);
            try { port = server.start(lan, port); }
            catch (IOException taken) {
                try { port = server.start(lan, 0); } catch (IOException failure) { lan = null; }
            }
        }
        code.setVisibility(lan == null ? View.INVISIBLE : View.VISIBLE);
        if (lan == null) { address.setText(R.string.transfer_no_network); return; }
        String host = lan.getHostAddress() + ":" + port;
        address.setText(getString(R.string.transfer_same_wifi, host));
        draw("http://" + host + "/?k=" + key);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (!inFile) list();
        installNext();
    }

    @Override protected void onPause() { resumed = false; super.onPause(); }

    @Override protected void onStop() {
        if (server != null) { server.stop(); server = null; }
        super.onStop();
    }

    @Override public void onBackPressed() { if (inFile) list(); else super.onBackPressed(); }

    /** The Wi-Fi or cable address itself, never the VPN's. */
    private InetAddress lanAddress() {
        ConnectivityManager manager = getSystemService(ConnectivityManager.class);
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities kind = manager.getNetworkCapabilities(network);
            LinkProperties link = manager.getLinkProperties(network);
            if (kind == null || link == null || kind.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    || !kind.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && !kind.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue;
            for (LinkAddress item : link.getLinkAddresses()) {
                if (item.getAddress() instanceof Inet4Address && !item.getAddress().isLinkLocalAddress()) return item.getAddress();
            }
        }
        return null;
    }

    private void draw(String link) {
        boolean[][] dark = QrCode.encode(link);
        Bitmap bitmap = Bitmap.createBitmap(QrCode.SIZE, QrCode.SIZE, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < QrCode.SIZE; y++) for (int x = 0; x < QrCode.SIZE; x++) {
            bitmap.setPixel(x, y, dark[y][x] ? 0xFF000000 : 0xFFFFFFFF);
        }
        BitmapDrawable drawable = new BitmapDrawable(getResources(), bitmap);
        drawable.setFilterBitmap(false);
        code.setImageDrawable(drawable);
    }

    // ---- receiving (connection threads) ------------------------------------------------------------

    @Override public String page() { return page; }

    private String buildPage() {
        try (InputStream in = getAssets().open("page.html")) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            String html = new String(out.toByteArray(), StandardCharsets.UTF_8);
            String[] words = getResources().getStringArray(R.array.page_words);
            for (int i = 0; i < words.length; i++) html = html.replace("{{" + i + "}}", words[i]);
            return html;
        } catch (IOException missing) { throw new IllegalStateException(missing); }
    }

    @Override public String receive(boolean wallpaper, String given, long length, InputStream body) throws IOException {
        String name = TransferServer.safeName(given);
        main.post(() -> { receiving++; status.setText(getString(R.string.transfer_receiving, name)); });
        String problem = null;
        boolean finished = false;
        try {
            long room = new StatFs(Environment.getExternalStorageDirectory().getPath()).getAvailableBytes();
            if (length > room) {
                problem = getString(R.string.transfer_no_space, Formatter.formatShortFileSize(this, length),
                        Formatter.formatShortFileSize(this, room));
                // Read the rest, or the phone sees a broken connection instead of the reason.
                copy(body, null, length);
            } else problem = wallpaper ? toWallpapers(length, body) : toDownloads(name, length, body);
            finished = true;
            return problem;
        } finally {
            String message = !finished ? getString(R.string.transfer_failed, name)
                    : problem != null ? problem : getString(wallpaper ? R.string.transfer_to_wallpapers : R.string.transfer_to_downloads, name);
            main.post(() -> {
                receiving--;
                status.setText(message);
                if (resumed && !inFile && !wallpaper) list();
                // Several files arrive one after another: the installer waits until the phone is done.
                main.postDelayed(this::installNext, 1500);
            });
        }
    }

    /** Home keeps its own pictures, so it takes the bytes, checks that they are a picture and names the file. */
    private String toWallpapers(long length, InputStream body) throws IOException {
        ContentResolver resolver = getContentResolver();
        String part = "upload-" + Long.toHexString(System.nanoTime()) + ".part";
        boolean copied = false;
        try (OutputStream out = resolver.openOutputStream(Uri.withAppendedPath(HOME, part), "w")) {
            if (out == null) throw new IOException("Home did not answer");
            copy(body, out, length);
            copied = true;
        } catch (SecurityException | IllegalArgumentException missing) {
            throw new IOException(missing);
        } finally {
            if (!copied) try { resolver.call(HOME, "drop", part, null); } catch (RuntimeException ignored) { /* Home clears it later */ }
        }
        Bundle result = resolver.call(HOME, "keep", part, null);
        return result != null && result.getBoolean("kept") ? null : getString(R.string.transfer_not_picture);
    }

    private String toDownloads(String name, long length, InputStream body) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, type(name));
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        ContentResolver resolver = getContentResolver();
        Uri uri = resolver.insert(DOWNLOADS, values);
        if (uri == null) throw new IOException("Download folder is unavailable");
        boolean copied = false;
        try (OutputStream out = resolver.openOutputStream(uri, "w")) {
            if (out == null) throw new IOException("Download folder is unavailable");
            copy(body, out, length);
            copied = true;
        } finally { if (!copied) resolver.delete(uri, null, null); }
        values.clear();
        values.put(MediaStore.Downloads.IS_PENDING, 0);
        resolver.update(uri, values, null, null);
        if (isPackage(name)) main.post(() -> packages.add(uri));
        return null;
    }

    private static void copy(InputStream in, OutputStream out, long length) throws IOException {
        byte[] buffer = new byte[65536];
        for (long left = length; left > 0; ) {
            int n = in.read(buffer, 0, (int) Math.min(buffer.length, left));
            if (n < 0) throw new EOFException();
            if (out != null) out.write(buffer, 0, n);
            left -= n;
        }
    }

    // ---- the received files ------------------------------------------------------------------------

    private static boolean isPackage(String name) { return name.toLowerCase(Locale.ROOT).endsWith(".apk"); }

    private static String type(String name) {
        if (isPackage(name)) return "application/vnd.android.package-archive";
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
        return type == null ? "application/octet-stream" : type;
    }

    private void installNext() {
        if (!resumed || receiving > 0 || packages.isEmpty()) return;
        open(packages.poll(), "x.apk");
    }

    private void open(Uri uri, String name) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type(name))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException | SecurityException nothing) { status.setText(R.string.transfer_no_app); }
    }

    private void clear(String title) {
        heading.setText(title);
        rows.removeAllViews();
        scroll.scrollTo(0, 0);
        if (!moving) return;
        rows.animate().cancel();
        rows.setAlpha(0);
        rows.setTranslationY(dp(14));
        rows.animate().alpha(1).translationY(0).setDuration(SettingsStyle.MOVE_MS).setInterpolator(SettingsStyle.CURVE).withLayer().start();
    }

    /** Android only shows this app the downloads it saved itself. */
    private void list() {
        inFile = false;
        clear(getString(R.string.transfer_files));
        View focus = null;
        try (Cursor cursor = getContentResolver().query(DOWNLOADS, new String[]{MediaStore.Downloads._ID,
                MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE}, null, null, MediaStore.Downloads.DATE_ADDED + " DESC")) {
            while (cursor != null && cursor.moveToNext()) {
                long id = cursor.getLong(0);
                String name = cursor.getString(1);
                View row = row(name, Formatter.formatShortFileSize(this, cursor.getLong(2)),
                        () -> file(id, name));
                if (focus == null || id == returnTo) focus = row;
            }
        } catch (RuntimeException failure) { Log.w("HomeHelper", "Download list unavailable", failure); }
        if (focus != null) focus.requestFocus();
        else {
            TextView empty = SettingsStyle.text(this, getString(R.string.transfer_empty), 15, 0xCCFFFFFF);
            empty.setPadding(dp(14), dp(10), dp(14), dp(10));
            rows.addView(empty);
        }
    }

    private void file(long id, String name) {
        inFile = true;
        returnTo = id;
        Uri uri = ContentUris.withAppendedId(DOWNLOADS, id);
        clear(name);
        View first = row(getString(isPackage(name) ? R.string.transfer_install : R.string.transfer_open), "", () -> open(uri, name));
        row(getString(R.string.transfer_delete), "", () -> {
            clear(getString(R.string.transfer_delete_question, name));
            row(getString(android.R.string.cancel), "", () -> file(id, name)).requestFocus();
            row(getString(R.string.transfer_delete), "", () -> {
                getContentResolver().delete(uri, null, null);
                status.setText("");
                list();
            });
        });
        row(getString(R.string.transfer_back), "", this::list);
        first.requestFocus();
    }

    private View row(String title, String end, Runnable run) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(5), dp(14), dp(5));
        row.setMinimumHeight(dp(48));
        row.setBackground(SettingsStyle.line(this, 0));
        row.setFocusable(true);
        row.setClickable(true);
        TextView words = SettingsStyle.text(this, title, 16, 0xFFFFFFFF);
        words.setSingleLine(true);
        words.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        if (!end.isEmpty()) {
            TextView size = SettingsStyle.text(this, end, 15, 0xD9FFFFFF);
            size.setPadding(dp(14), 0, 0, 0);
            row.addView(size);
        }
        row.setOnClickListener(view -> run.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        if (rows.getChildCount() > 0) params.topMargin = dp(3);
        rows.addView(row, params);
        return row;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private int dp(float value) { return SettingsStyle.dp(this, value); }
}
