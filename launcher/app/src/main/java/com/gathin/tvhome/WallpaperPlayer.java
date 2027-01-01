package com.gathin.tvhome;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Displays and rotates a theme's local wallpaper images while Home is visible. */
final class WallpaperPlayer {
    static final String SHOWCASE_KEY = "wallpaper_showcase_enabled";
    private ImageView showcase;
    private final FrameLayout root;
    private final ImageView image;
    private final int backgroundColor;
    private final List<File> files;
    private final long interval;
    private final String order;
    private final SharedPreferences preferences;
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final Random random = new Random();
    private final int width;
    /** config wallpaper_true_color: ARGB_8888 instead of RGB_565. */
    private final Bitmap.Config bitmapConfig;
    private final int height;
    /** wallpaper_dim as an ARGB black, painted into each picture once instead of a full-screen shade view. */
    private final int dimColor;
    /** The picture on screen, released once the next one has been drawn. */
    private Bitmap current;
    private final FrostedDock frost = new FrostedDock();
    private final int frostLevel;

    private static final class Picture {
        final Bitmap bitmap, blurred;
        /** WallpaperDepth: its source until the steps are made; both null unless this Home is staged. */
        Bitmap small;
        Bitmap[] steps;
        Picture(Bitmap bitmap, Bitmap blurred) { this.bitmap = bitmap; this.blurred = blurred; }
        void release() {
            if (bitmap != null) bitmap.recycle();
            if (blurred != null) blurred.recycle();
        }
    }
    /**
     * A Home whose header scrolls away moves its wallpaper too: under the dock it is larger, dark and out of focus, and
     * the next picture fades in while it settles to its size. Null on every other Home, which keeps one still picture.
     */
    private final WallpaperDepth soft;
    private Bitmap[] steps;
    private static final float DEEP_ZOOM = .22f, SWAP_ZOOM = .12f;
    private static final long SWAP_MS = 900, RETRY_MS = 200;
    private static final PathInterpolator SETTLE = new PathInterpolator(.3f, .15f, .1f, 1f);
    /** Whether pictures may move and fade. */
    boolean moving;
    /** Another picture each time Home names a new app, in place of an interval. */
    /** The wallpaper goes out of focus under the dock; without it, it keeps its size and still fades between pictures. */
    private final boolean zooms;
    /** How far the page is below the dock, 0 to 1, and how far something over Home has brought the clear picture back. */
    private float depth, lift;
    private ValueAnimator swap, lifting;
    private View incoming;
    private boolean incomingDeep;
    private float swapped;
    private boolean active;
    private boolean closed;
    private boolean loading;
    private String displayed = "";
    /** wallpaper_captions: the shown picture's name from wallpapers/captions.txt; null when off or there are none. */
    private final TextView caption;
    private final Map<String, String> names;
    /** The grid is scrolled away from the dock, so the caption is faded out (scrolledAway). */
    private boolean captionAway;
    /** wallpaper_moods: the collection's groups by time of day; empty rotates through all of it. */
    private final Map<String, Set<String>> moods;
    /** config.xml latitude and longitude for the sun's times, and today's {sunrise, sunset} once worked out. */
    private final String latitude, longitude;
    private LocalDate sunDay;
    private int[] sun;

    WallpaperPlayer(Context context, FrameLayout root, Config config, boolean staged) {
        this.root = root;
        frostLevel = context.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE)
                .getInt(FrostedDock.BLUR_KEY, 0);
        backgroundColor = config.backgroundColor;
        files = new ArrayList<>(config.wallpapers);
        zooms = staged && config.animations;
        interval = config.wallpaperRotationMinutes * 60_000L;
        bitmapConfig = config.wallpaperTrueColor ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
        // The dim is painted into the picture (decode), so no full-screen shade layer is drawn on every frame.
        dimColor = config.wallpaperDim > 0 ? (config.wallpaperDim * 255 / 100) << 24 : 0;
        order = config.wallpaperOrder;
        preferences = context.getSharedPreferences("wallpaper_rotation", Context.MODE_PRIVATE);
        moods = config.wallpaperMoods;
        latitude = moods.isEmpty() ? "" : context.getString(R.string.latitude);
        longitude = moods.isEmpty() ? "" : context.getString(R.string.longitude);
        // Playback state belongs to one collection. Changing the collection starts from its first
        // picture instead of resuming a filename that belonged to the previous one.
        String collection = collectionKey(files);
        if (!collection.equals(preferences.getString("collection", ""))) {
            preferences.edit().putString("collection", collection)
                    .remove("image").remove("changed").apply();
        }
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        width = metrics.widthPixels;
        height = metrics.heightPixels;
        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        soft = staged && config.wallpaperEnabled && !files.isEmpty() ? new WallpaperDepth(context) : null;
        names = config.wallpaperCaptions && config.wallpaperEnabled && !files.isEmpty()
                ? WallpaperCaptions.read(files.get(0).getParentFile()) : Collections.emptyMap();
        caption = names.isEmpty() ? null : makeCaption(context, root);
        if (config.wallpaperEnabled && !files.isEmpty()) {
            root.addView(image, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (soft != null) {
                root.addView(soft, 1, new FrameLayout.LayoutParams(-1, -1));
                place();
            }
            showFirst();
        }
    }

    /**
     * The picture Home opens with is decoded right here, on the main thread, as the single wallpaper always was:
     * Home's first frame already has it instead of drawing the plain colour and the picture popping in later.
     * Only the later changes of a rotation decode in the background.
     */
    private void showFirst() {
        String previous = preferences.getString("image", "");
        List<File> playable = playable();
        File first = WallpaperRotation.find(playable, previous);
        if (first == null) first = WallpaperRotation.pick(playable, previous, order, random);
        while (first != null) {
            Picture picture = decode(first);
            if (picture != null) {
                show(picture, false);
                // Home's first frame does not wait for these.
                if (picture.small != null) decoder.execute(() -> {
                    Bitmap[] made = WallpaperDepth.steps(picture.small);
                    root.post(() -> { if (!closed && current == picture.bitmap) setSteps(made); });
                });
                // The picture covers the whole screen: the root's plain colour under it is overdraw.
                root.setBackground(null);
                displayed = first.getName();
                showCaption(false);
                long now = System.currentTimeMillis();
                if (!displayed.equals(previous) && WallpaperRotation.clockSet(now)) {
                    preferences.edit().putString("image", displayed).putLong("changed", now).apply();
                }
                return;
            }
            files.remove(first);   // unreadable or over 4K: try another, or keep the plain colour
            playable = playable();
            first = WallpaperRotation.pick(playable, previous, order, random);
        }
    }

    void start() {
        active = true;
        update();
    }

    void stop() {
        active = false;
        settle();
    }

    /** Drops the wallpaper texture when Home is hidden and Android asks the process to free memory. */
    void releaseForMemoryPressure() {
        if (current == null) return;
        settle();
        hideShowcase();
        image.setImageDrawable(null);
        if (soft != null) setSteps(null);
        // The renderer may still have a queued frame that references this hardware bitmap. Drop our references and
        // let Android reclaim its native buffer after rendering releases it instead of recycling it mid-frame.
        current = null;
        frost.set(null);
        displayed = "";
        root.setBackgroundColor(backgroundColor);
    }

    /** The pictures the rotation picks from now: wallpaper_moods' group for the time of day, or the whole collection. */
    private List<File> playable() {
        if (moods.isEmpty()) return files;
        LocalDateTime now = LocalDateTime.now();
        if (!now.toLocalDate().equals(sunDay)) {
            sunDay = now.toLocalDate();
            sun = WallpaperMood.sun(sunDay, latitude, longitude, ZoneId.systemDefault());
        }
        return WallpaperMood.select(files, moods, WallpaperMood.timeOfDay(now.getHour() * 60 + now.getMinute(), sun[0], sun[1]));
    }

    void close() {
        active = false;
        closed = true;
        settle();
        if (lifting != null) lifting.cancel();
        hideShowcase();
        decoder.shutdownNow();
    }

    void update() {
        if (!active || closed || loading || files.isEmpty()) return;
        // Before network time arrives a TV without a clock battery reads 1970: changing now would flip the picture
        // at boot and again once the clock is set. The picture from showFirst stays until the time is real.
        if (!WallpaperRotation.clockSet(System.currentTimeMillis()) && !displayed.isEmpty()) return;
        String previous = preferences.getString("image", "");
        // A picture outside the time of day's group (the group changed) is replaced at once, not after the interval.
        List<File> playable = playable();
        File selected = WallpaperRotation.find(playable, previous);
        long changed = preferences.getLong("changed", 0);
        if (selected == null || WallpaperRotation.due(changed, System.currentTimeMillis(), interval)) {
            selected = WallpaperRotation.pick(playable, previous, order, random);
        }
        if (selected == null || selected.getName().equals(displayed)) return;
        load(selected, previous, changed);
    }

    /**
     * The next or the previous picture of everything Home has, by hand; it stays until the rotation's next turn. Where
     * one picture was chosen, that choice moves with it. False when there is no other picture.
     */
    boolean step(int by) {
        if (soft == null || displayed.isEmpty()) return false;
        Context context = root.getContext();
        File dir = Config.dir(context), single = dir == null ? null : new File(dir, Config.WALLPAPER_NAME);
        List<File> all = dir == null ? new ArrayList<>() : new ArrayList<>(WallpaperRotation.images(new File(dir, "wallpapers")));
        if (single != null && single.length() > 0) all.add(single);
        if (all.size() < 2) return false;
        if (!active || closed) return true;
        String from = wish != null ? wish : displayed;
        int at = 0;
        for (int i = 0; i < all.size(); i++) if (all.get(i).getName().equals(from)) at = i;
        int tries = 0;
        do at = (at + by + all.size()) % all.size();
        while (unreadable.contains(all.get(at).getName()) && ++tries < all.size());
        if (tries >= all.size()) { wish = null; return false; }
        File next = all.get(at);
        count = (at + 1) + " / " + all.size();
        wish = next.getName();
        way = by;
        if (!loading) go(next);   // else it follows the one being read now
        return true;
    }

    /** The picture asked for by hand until it is on screen, the direction it was asked in, and those Android cannot read. */
    private String wish;
    private int way;
    private final java.util.Set<String> unreadable = new java.util.HashSet<>();

    private void go(File next) {
        settle();
        if (WallpaperRotation.find(files, next.getName()) == null) {   // one fixed picture
            files.clear();
            files.add(next);
            stepped = next.getName();
        }
        load(next, displayed, 0);
    }

    /** Where step went, "2 / 5"; and the picture it chose in place of a fixed one, or null. */
    String count = "", stepped;
    /** Told when the picture behind has changed, also halfway. */
    Runnable watcher;

    private void load(File next, String previous, long changed) {
        loading = true;
        decoder.execute(() -> {
            Picture picture = decode(next);
            if (picture != null) picture.steps = WallpaperDepth.steps(picture.small);
            root.post(new Runnable() { @Override public void run() {
                // Halfway between the dock and the rows under it both pictures show: the change waits for the page.
                if (soft != null && !closed && active && depth() > 0 && depth() < 1) { root.postDelayed(this, RETRY_MS); return; }
                loading = false;
                if (closed || !active) {
                    wish = null;
                    if (picture != null) picture.release();
                    return;
                }
                if (wish != null && !wish.equals(next.getName())) {   // pressed on meanwhile
                    if (picture != null) picture.release();
                    else unreadable.add(next.getName());
                    go(new File(wish.equals(Config.WALLPAPER_NAME) ? Config.dir(root.getContext()) : new File(Config.dir(root.getContext()), "wallpapers"), wish));
                    return;
                }
                if (picture == null && wish != null) {   // on to the one after it, the same way
                    Log.w("TvHome.Wallpaper", "Skipping unreadable image: " + next.getName());
                    unreadable.add(next.getName());
                    if (files.size() > 1) files.remove(next);
                    step(way);
                    return;
                }
                wish = null;
                if (picture == null) {
                    files.remove(next);
                    Log.w("TvHome.Wallpaper", "Skipping unreadable image: " + next.getName());
                    update();
                    return;
                }
                show(picture, true);
                displayed = next.getName();
                showCaption(true);
                long now = System.currentTimeMillis();
                if ((!displayed.equals(previous) || changed == 0) && WallpaperRotation.clockSet(now)) {
                    preferences.edit().putString("image", displayed).putLong("changed", now).apply();
                }
            } });
        });
    }

    /**
     * Small light text under the top-right buttons, above everything else and never focusable. It sits a gap
     * below the buttons' row rather than flush against it; the offset is fixed, so a taller top bar (font scale,
     * an extra date line) eats into that gap — and it has to stay clear of the clock block and of the tiles.
     */
    private static TextView makeCaption(Context context, FrameLayout root) {
        float dp = context.getResources().getDisplayMetrics().density;
        TextView text = new TextView(context);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        text.setTextColor(0xD9FFFFFF);
        text.setShadowLayer(6 * dp, 0, dp, 0xCC000000);
        // Room for the shadow (6 dp of blur, 1 dp down) inside the view: Home's root, and the layer a fade draws
        // through, cut everything at the view's edges, which left a hard-edged dark box around the text. The
        // margins below take the padding back, so the text stays where it was.
        int pad = Math.round(8 * dp);
        text.setPadding(pad, pad, pad, pad);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setMaxWidth(Math.round(520 * dp) + 2 * pad);
        text.setFocusable(false);
        text.setAlpha(0f);
        try {
            text.setTypeface(UiFont.get(context, R.string.font_regular));
        } catch (Exception ignored) {
            // the system font is fine
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        params.topMargin = Math.round(137 * dp) - pad;
        params.setMarginEnd(Math.round(62 * dp) - pad);
        // In a holder of its own, so scrolling can fade it (scrolledAway) without fighting the picture-change fade.
        FrameLayout holder = new FrameLayout(context);
        holder.addView(text, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(holder, params);
        return text;
    }

    /**
     * Home scrolled away from the dock (true) or back to it (false). The caption sits on the screen, not in the
     * grid, so rows scrolled up under it would put the text over the tiles: it fades out while the grid is scrolled.
     */
    void scrolledAway(boolean away) {
        if (caption == null || away == captionAway) return;
        captionAway = away;
        View holder = (View) caption.getParent();
        holder.animate().cancel();
        holder.animate().alpha(away ? 0f : 1f).setDuration(away ? 150 : 300).start();
    }

    /** The displayed picture's name, faded across a change; a picture without a name hides the caption. */
    private void showCaption(boolean fade) {
        if (caption == null) return;
        String name = names.get(displayed);
        caption.animate().cancel();
        if (name == null) {
            caption.setAlpha(0f);
            return;
        }
        caption.setContentDescription(name);
        if (!fade || caption.getAlpha() == 0f) {
            caption.setText(name);
            caption.setAlpha(1f);
            return;
        }
        caption.animate().alpha(0f).setDuration(250).withEndAction(() -> {
            caption.setText(name);
            caption.animate().alpha(1f).setDuration(350).start();
        }).start();
    }

    /** Names plus sizes: enough to notice a different collection without hashing every image. */
    private static String collectionKey(List<File> images) {
        StringBuilder key = new StringBuilder();
        for (File file : images) key.append(file.getName()).append(':').append(file.length()).append(';');
        return key.toString();
    }

    /** Puts a picture on screen and releases the previous one after a frame has drawn the new one. */
    private void show(Picture picture, boolean fade) {
        if (soft != null && fade && moving && current != null) { fadeIn(picture); return; }
        if (soft != null) setSteps(picture.steps);
        Bitmap bitmap = picture.bitmap;
        Bitmap old = current;
        current = bitmap;
        frost.set(picture.blurred);
        root.invalidate();
        glass();
        // The wallpaper covers the whole root; avoid drawing the fallback colour under it.
        root.setBackground(null);
        image.setImageBitmap(bitmap);
        if (showcase != null) showcase.setImageBitmap(bitmap);
        if (old != null && old != bitmap) image.postDelayed(old::recycle, 500);
    }

    // ---- staged ------------------------------------------------------------------------------------

    /** 0 at the dock, 1 once the rows under it have the screen. */
    void setDepth(float next) {
        if (!zooms || soft == null || next == depth) return;
        depth = next;
        place();
    }

    /** The clear picture comes back while something without tiles lies over Home. */
    void lift(boolean up, long ms) {
        if (soft == null) return;
        if (lifting != null) lifting.cancel();
        lifting = null;
        float to = up ? 1 : 0;
        if (depth == 0) { lift = to; return; }   // it was clear already
        if (ms <= 0) { lift = to; place(); glass(); return; }
        lifting = ValueAnimator.ofFloat(lift, to).setDuration(ms);
        lifting.setInterpolator(SETTLE);
        lifting.addUpdateListener(a -> { lift = (float) a.getAnimatedValue(); place(); glass(); });
        lifting.start();
    }

    /** The dock's glass is painted again, for where it is now; a scroll does that by itself. */
    void glass() {
        View grid = root.findViewById(R.id.grid);
        if (grid != null) grid.invalidate();
        if (watcher != null) watcher.run();
    }

    private float depth() { return depth * (1 - lift); }

    private void setSteps(Bitmap[] next) { steps = next; soft.set(next); place(); glass(); }

    /** One full-screen picture at a time; scale and alpha measure nothing again. */
    private void place() {
        float depth = steps == null ? 0 : depth(), zoom = 1 + DEEP_ZOOM * depth;
        boolean clear = depth <= (soft == null ? 0 : WallpaperDepth.CLEAR);
        scale(image, zoom);
        if (clear) image.setColorFilter(WallpaperDepth.shade(depth));
        image.setVisibility(clear ? View.VISIBLE : View.INVISIBLE);
        soft.setVisibility(clear ? View.INVISIBLE : View.VISIBLE);
        if (!clear) { scale(soft, zoom); soft.setDepth(depth); }
        frost.setDepth(depth, zoom);
        if (incoming == null) return;
        float in = SETTLE.getInterpolation(swapped);
        scale(incoming, zoom * (1 + SWAP_ZOOM * (1 - in)));
        incoming.setAlpha(in);
        // Off to the other place meanwhile: the new picture is already there under it.
        if (incomingDeep) { ((WallpaperDepth) incoming).setDepth(depth); incoming.setVisibility(clear ? View.INVISIBLE : View.VISIBLE); }
    }

    private static void scale(View view, float by) { view.setScaleX(by); view.setScaleY(by); }

    private void fadeIn(Picture picture) {
        settle();
        incomingDeep = depth() >= 1 && steps != null && picture.steps != null;
        Bitmap old = current;
        current = picture.bitmap;
        if (incomingDeep) {
            WallpaperDepth view = new WallpaperDepth(root.getContext());
            view.set(picture.steps);
            incoming = view;
            // The one that is hidden now changes at once.
            image.setImageBitmap(picture.bitmap);
        } else {
            ImageView view = new ImageView(root.getContext());
            view.setScaleType(ImageView.ScaleType.CENTER_CROP);
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            view.setImageBitmap(picture.bitmap);
            incoming = view;
            setSteps(picture.steps);
        }
        if (showcase != null) showcase.setImageBitmap(picture.bitmap);
        swapped = 0;
        place();
        root.addView(incoming, root.indexOfChild(incomingDeep ? soft : image) + 1, new FrameLayout.LayoutParams(-1, -1));
        frost.blendTo(picture.blurred);
        swap = ValueAnimator.ofFloat(0, 1).setDuration(SWAP_MS);
        swap.setInterpolator(new android.view.animation.LinearInterpolator());
        swap.addUpdateListener(a -> {
            swapped = (float) a.getAnimatedValue();
            place();
            frost.blend(SETTLE.getInterpolation(swapped));
            glass();
        });
        swap.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator done) {
                swap = null;
                root.removeView(incoming);
                incoming = null;
                if (incomingDeep) setSteps(picture.steps); else image.setImageBitmap(picture.bitmap);
                frost.set(picture.blurred);
                glass();
                if (old != null && old != picture.bitmap) image.postDelayed(old::recycle, 500);
            }
        });
        swap.start();
    }

    /** A change under way is finished at once. */
    private void settle() { if (swap != null) swap.end(); }

    /** Reuses the displayed bitmap and keeps its original aspect ratio. */
    boolean showShowcase() {
        if (current == null || showcase != null) return false;
        ImageView view = new ImageView(root.getContext());
        view.setId(R.id.wallpaperShowcase);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setBackgroundColor(android.graphics.Color.BLACK);
        view.setImageBitmap(current);
        view.setFocusable(true);
        view.setFocusableInTouchMode(true);
        view.setContentDescription(root.getContext().getString(R.string.wallpaper_showcase_description));
        view.setElevation(100 * root.getResources().getDisplayMetrics().density);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        showcase = view;
        view.requestFocus();
        return true;
    }

    boolean isShowcaseVisible() { return showcase != null; }

    void hideShowcase() {
        if (showcase == null) return;
        root.removeView(showcase);
        showcase.setImageDrawable(null);
        showcase = null;
    }

    boolean drawFrost(Canvas canvas, View parent, android.graphics.RectF rect, float radius) {
        return frost.draw(canvas, root, parent, rect, radius);
    }

    boolean drawFrost(Canvas canvas, View parent, android.graphics.RectF rect, float radius, android.graphics.Shader tint) {
        return frost.draw(canvas, root, parent, rect, radius, tint);
    }

    private Picture decode(File file) {
        try {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(), options);
            int degrees = WallpaperOrientation.degrees(file);
            // A sideways-tagged photo is measured as it will stand once turned upright.
            boolean sideways = WallpaperOrientation.sideways(degrees);
            int width = sideways ? options.outHeight : options.outWidth;
            int height = sideways ? options.outWidth : options.outHeight;
            if (width <= 0 || height <= 0) return null;
            int sample = WallpaperSize.sampleSize(width, height, this.width, this.height);
            if (!WallpaperSize.accepted(width / sample, height / sample)) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = sample;
            int[] scale = WallpaperSize.coverScale(width / sample, height / sample, this.width, this.height);
            if (scale != null) {
                options.inScaled = true;
                options.inDensity = scale[0];
                options.inTargetDensity = scale[1];
            }
            options.inPreferredConfig = bitmapConfig;
            // Into sRGB once, here. A photo with an Adobe RGB or Display P3 profile otherwise keeps that colour space
            // and the GPU converts the full-screen picture on every frame: ~90% late frames on a MiTV-MOOQ1 (Mali,
            // Android 10) against 0% for the same picture without the profile.
            options.inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB);
            options.inMutable = dimColor != 0;
            Bitmap decoded = BitmapFactory.decodeFile(file.getPath(), options);
            if (decoded == null) return null;
            if (degrees != 0) {
                decoded = WallpaperOrientation.apply(decoded, degrees);
                if (dimColor != 0 && !decoded.isMutable()) {
                    Bitmap mutable = decoded.copy(decoded.getConfig(), true);
                    decoded.recycle();
                    decoded = mutable;
                }
            }
            if (dimColor != 0) new Canvas(decoded).drawColor(dimColor);
            // One copy in GPU memory instead of a software bitmap plus its texture; the decode stays off the UI
            // thread for rotations, and Home's return no longer uploads 4-8 MB to the GPU.
            Bitmap blurred = null;
            try { blurred = FrostedDock.prepare(decoded, frostLevel); }
            catch (RuntimeException | OutOfMemoryError ignored) { /* Use the light glass fallback. */ }
            Bitmap small = !zooms ? null : WallpaperDepth.small(decoded);
            Bitmap gpu = decoded.copy(Bitmap.Config.HARDWARE, false);
            Picture picture = new Picture(gpu == null ? decoded : gpu, blurred);
            picture.small = small;
            if (gpu != null) decoded.recycle();
            return picture;
        } catch (Exception | OutOfMemoryError failure) {
            return null;
        }
    }
}
