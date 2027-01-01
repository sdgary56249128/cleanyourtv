package com.gathin.tvhome;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The apps with a live process, latest used first. Reads Android's own report, which needs DUMP and usage access. */
final class RunningApps {
    static final class App {
        final String name;
        final long bytes;
        App(String name, long bytes) { this.name = name; this.bytes = bytes; }
    }

    private static final Pattern PROCESS = Pattern.compile("ProcessRecord\\{\\S+ (\\d+):[^/ ]+/u0a(\\d+)\\}");
    private static final Pattern MEMORY = Pattern.compile("lastPss=(\\S+) lastSwapPss=(\\S+) ");
    private static final Pattern ORDER = Pattern.compile("^\\s*#\\s*\\d+:.* \\d+:[^/ ]+/u0a(\\d+)( |$)");

    private RunningApps() {}

    /** Sony's TV app also shows every HDMI input, so nothing here ever closes it. */
    static boolean locked(String app) { return app.equals("com.sony.dtv.tvx"); }

    static boolean allowed(Context context) {
        return context.checkSelfPermission(android.Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED;
    }

    static ActivityManager.MemoryInfo memory(Context context) {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        context.getSystemService(ActivityManager.class).getMemoryInfo(info);
        return info;
    }

    /** Everything a person can open that is running, except Home and this app: those are never offered for closing. */
    static List<App> list(Context context) throws IOException {
        Map<Integer, Long> memory = memory(report("processes"));
        List<App> found = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        for (int uid : order(report("lru"))) {
            String[] names = pm.getPackagesForUid(10000 + uid);
            if (names == null) continue;
            for (String name : names) {
                if (name.equals("com.gathin.tvhome") || name.equals(context.getPackageName()) || launch(pm, name) == null) continue;
                Long bytes = memory.get(uid);
                found.add(new App(name, bytes == null ? 0 : bytes));
                break;
            }
        }
        return found;
    }

    static Intent launch(PackageManager pm, String name) {
        Intent intent = pm.getLeanbackLaunchIntentForPackage(name);
        return intent != null ? intent : pm.getLaunchIntentForPackage(name);
    }

    private static List<String> report(String part) throws IOException {
        Process process = new ProcessBuilder("/system/bin/dumpsys", "activity", part).redirectErrorStream(true).start();
        List<String> lines = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            for (String line; (line = in.readLine()) != null; ) lines.add(line);
        } finally { process.destroy(); }
        if (!lines.isEmpty() && lines.get(0).startsWith("Permission Denial")) throw new IOException("Not allowed");
        return lines;
    }

    /** App numbers (u0aNNN), latest used first, each once. */
    static List<Integer> order(List<String> lines) {
        List<Integer> uids = new ArrayList<>();
        for (String line : lines) {
            Matcher match = ORDER.matcher(line);
            if (match.find() && !uids.contains(Integer.valueOf(match.group(1)))) uids.add(Integer.valueOf(match.group(1)));
        }
        return uids;
    }

    /** Memory with its swapped part, summed over an app's processes. */
    static Map<Integer, Long> memory(List<String> lines) {
        Map<Integer, Long> result = new HashMap<>();
        List<String> seen = new ArrayList<>();
        int uid = -1;
        for (String line : lines) {
            if (line.startsWith("  *")) {
                Matcher match = PROCESS.matcher(line);
                uid = match.find() && !seen.contains(match.group(1)) ? Integer.parseInt(match.group(2)) : -1;
                if (uid >= 0) seen.add(match.group(1));
                continue;
            }
            // The next section: it lists every process again, which went to the last app of this one.
            if (line.length() > 2 && line.startsWith("  ") && line.charAt(2) != ' ') uid = -1;
            Matcher match = MEMORY.matcher(line);
            if (uid < 0 || !match.find()) continue;
            Long before = result.get(uid);
            result.put(uid, (before == null ? 0 : before) + bytes(match.group(1)) + bytes(match.group(2)));
        }
        return result;
    }

    /** "34MB", "655KB", "0.00". */
    static long bytes(String text) {
        Matcher match = Pattern.compile("([\\d.]+)([KMG]?)B?").matcher(text);
        if (!match.matches()) return 0;
        String unit = match.group(2);
        return Math.round(Double.parseDouble(match.group(1)) * ("G".equals(unit) ? 1L << 30 : "M".equals(unit) ? 1L << 20 : "K".equals(unit) ? 1L << 10 : 1));
    }
}
