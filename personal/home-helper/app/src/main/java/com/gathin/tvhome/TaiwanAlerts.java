package com.gathin.tvhome;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads two public pages for one county of Taiwan: the weather warnings of the Central Weather Administration
 * (through alerts.ncdr.nat.gov.tw) and the notice on closed offices and schools (www.dgpa.gov.tw).
 *
 * The reading of the closure notice (rows, sentences, their kinds and short forms) is adapted from Liuli Launcher,
 * https://github.com/candy999/liuli-launcher, class Leave. Copyright (c) 2026 candy999 and Liuli Launcher contributors.
 * MIT License; the full text is in personal/home-helper/LICENSE-liuli.txt.
 */
final class TaiwanAlerts {
    private TaiwanAlerts() { }

    // ---- weather warnings --------------------------------------------------------------------------

    /** Addresses of the warnings in force; earthquake reports are not warnings. */
    static List<String> warnings(String feed) {
        List<String> found = new ArrayList<>();
        Matcher entry = Pattern.compile("(?s)<entry>(.*?)</entry>").matcher(feed);
        while (entry.find()) {
            String one = entry.group(1);
            if (!one.contains("<name>中央氣象署</name>") || one.contains("term=\"地震\"") || one.contains("msgType>Cancel<")) continue;
            Matcher link = Pattern.compile("href=\"(https://alerts\\.ncdr\\.nat\\.gov\\.tw/[^\"]+)\"").matcher(one);
            if (link.find()) found.add(link.group(1).replace("&amp;", "&"));
        }
        return found;
    }

    /** The part of a warning that names this county, as "end in milliseconds, tab, headline"; null when none does. */
    static String warning(String cap, String county) {
        Matcher info = Pattern.compile("(?s)<info>(.*?)</info>").matcher(cap);
        while (info.find()) {
            String one = info.group(1), headline = tag(one, "headline"), expires = tag(one, "expires");
            if (!one.contains("<areaDesc>" + county) || headline.isEmpty() || headline.startsWith("解除") || expires.isEmpty()) continue;
            return OffsetDateTime.parse(expires).toInstant().toEpochMilli() + "\t" + headline;
        }
        return null;
    }

    private static String tag(String text, String name) {
        Matcher found = Pattern.compile("(?s)<" + name + ">(.*?)</" + name + ">").matcher(text);
        return found.find() ? found.group(1).trim() : "";
    }

    // ---- closed offices and schools ------------------------------------------------------------------

    private static final int NONE = 0, NORMAL = 1, CLASS = 2, OFF = 3, OTHER = 4;

    /** The day the notice was last changed, or null. */
    static LocalDate updated(String page) {
        Matcher found = Pattern.compile("更新時間[：:]\\s*(\\d{4})/(\\d{1,2})/(\\d{1,2})").matcher(page);
        return found.find() ? LocalDate.of(Integer.parseInt(found.group(1)), Integer.parseInt(found.group(2)), Integer.parseInt(found.group(3))) : null;
    }

    /** What the notice says about this county, a sentence per line; empty when it is not listed. */
    static String closure(String page, String county) {
        int start = page.indexOf("<TBODY"), end = page.indexOf("</TABLE>", Math.max(0, start));
        if (start < 0) return "";
        Matcher row = Pattern.compile("(?is)<TR[^>]*>(.*?)</TR>").matcher(end < 0 ? page.substring(start) : page.substring(start, end));
        Pattern cell = Pattern.compile("(?is)<TD[^>]*>(.*?)</TD>");
        while (row.find()) {
            Matcher cells = cell.matcher(row.group(1));
            if (!cells.find() || !strip(cells.group(1)).replace('台', '臺').equals(county) || !cells.find()) continue;
            StringBuilder lines = new StringBuilder();
            for (String part : cells.group(1).split("(?i)<br\\s*/?>")) {
                String line = strip(part);
                if (!line.isEmpty()) lines.append(lines.length() > 0 ? "\n" : "").append(line);
            }
            return lines.toString();
        }
        return "";
    }

    private static String strip(String html) {
        return html.replaceAll("(?s)<[^>]*>", " ").replace("&nbsp;", " ").replaceAll("[\\s\\u3000]+", " ").trim();
    }

    /**
     * {short form for the capsule, whole line for the card}, or null when nothing is closed today or later.
     * The page keeps yesterday's words after midnight: its "tomorrow" is today by then, its "today" is over.
     */
    static String[] closure(String lines, LocalDate updated, LocalDate today) {
        if (lines == null || lines.isEmpty()) return null;
        boolean yesterday = updated != null && updated.equals(today.minusDays(1));
        if (updated != null && !yesterday && !updated.equals(today)) return null;
        List<String> whole = new ArrayList<>();
        Map<String, List<String>> parts = new LinkedHashMap<>();
        String first = null;
        int worst = NONE;
        boolean other = false;
        for (String line : lines.split("\n")) {
            // "六龜區:明天…" names a part of the county; the colon of "12:00" does not.
            Matcher lead = Pattern.compile("^(.{1,60}?)\\s*[:：](?!\\d\\d)\\s*").matcher(line);
            String area = "", text = line;
            if (lead.find()) { area = lead.group(1).trim(); text = line.substring(lead.end()); }
            if (yesterday) {
                if (text.contains("今天")) continue;
                text = text.replace("明天", "今天");
            }
            int kind = kind(text);
            if (kind < CLASS) continue;
            String brief = brief(text);
            if (kind == OTHER) other = true; else worst = Math.max(worst, kind);
            if (area.isEmpty()) {
                whole.add(brief);
                if (first == null && kind != OTHER) first = brief;
            } else parts.computeIfAbsent(brief, key -> new ArrayList<>()).add(area);
        }
        if (worst == NONE && !other) return null;
        StringBuilder all = new StringBuilder(String.join("・", whole));
        for (Map.Entry<String, List<String>> part : parts.entrySet()) {
            all.append(all.length() > 0 ? "；" : "").append(String.join("、", part.getValue())).append("：").append(part.getKey());
        }
        return new String[]{first != null ? first : worst >= OFF ? "部分停班停課" : worst == CLASS ? "部分停課" : "停班停課公告", all.toString()};
    }

    private static int kind(String text) {
        if (text.contains("照常上班") && text.contains("停止上課")) return CLASS;
        if (text.contains("停止上班")) return OFF;
        if (text.contains("停止上課")) return CLASS;
        if (text.contains("照常上班") || text.contains("照常上課")) return NORMAL;
        return text.contains("尚未列入警戒") ? NONE : OTHER;
    }

    private static String brief(String text) {
        return text.replaceAll("[。\\s]+$", "").replace("已達停止上班及上課標準", "達停班停課標準").replace("停止上班、停止上課", "停班停課")
                .replace("照常上班、停止上課", "照常上班、停課");
    }
}
