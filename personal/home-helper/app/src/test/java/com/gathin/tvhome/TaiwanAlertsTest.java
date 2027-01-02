package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.time.LocalDate;
import java.util.Collections;
import org.junit.Test;

public class TaiwanAlertsTest {
    private static final LocalDate DAY = LocalDate.of(2027, 1, 2);

    private static String entry(String from, String term, String type, String file) {
        return "<entry><author><name>" + from + "</name></author><link rel=\"alternate\" href=\"https://alerts.ncdr.nat.gov.tw/Capstorage/" + file
                + "\" /><category term=\"" + term + "\" /><cap:msgType>" + type + "</cap:msgType></entry>";
    }

    @Test public void onlyWeatherWarningsInForce() {
        String feed = "<feed>" + entry("中央氣象署", "低溫", "Update", "a.cap") + entry("中央氣象署", "地震", "Alert", "b.cap")
                + entry("中央氣象署", "降雨", "Cancel", "c.cap") + entry("水利署", "水庫放流", "Alert", "d.cap") + "</feed>";
        assertEquals(Collections.singletonList("https://alerts.ncdr.nat.gov.tw/Capstorage/a.cap"), TaiwanAlerts.warnings(feed));
    }

    @Test public void theHeadlineIsTheOneForThisCounty() {
        String cap = "<alert><info><expires>2027-01-03T13:00:00+08:00</expires><headline>橙色</headline><area><areaDesc>新北市五股區</areaDesc></area></info>"
                + "<info><expires>2027-01-03T13:00:00+08:00</expires><headline>黃色</headline><area><areaDesc>基隆市七堵區</areaDesc></area></info></alert>";
        assertEquals("1798952400000\t黃色", TaiwanAlerts.warning(cap, "基隆市"));
        assertNull(TaiwanAlerts.warning(cap, "臺南市"));
        assertNull(TaiwanAlerts.warning(cap.replace("黃色", "解除低溫特報"), "基隆市"));
    }

    private static String page(String cell) {
        return "更新時間：2027/01/02 21:10:15<TABLE><TBODY class=\"Table_Body\"><TR><TD><FONT>臺北市</FONT></TD><TD>今天照常上班、照常上課。</TD></TR>"
                + "<TR><TD><FONT>基隆市</FONT></TD><TD>" + cell + "</TD></TR><TR><TD colspan=3><p>1.備註</p></TD></TR></TBODY></TABLE>";
    }

    private static String[] read(String cell, LocalDate today) {
        String page = page(cell);
        return TaiwanAlerts.closure(TaiwanAlerts.closure(page, "基隆市"), TaiwanAlerts.updated(page), today);
    }

    @Test public void aClosedCountySaysSo() {
        assertArrayEquals(new String[]{"明天停班停課", "明天停班停課"}, read("<FONT color=#FF0000>今天照常上班、照常上課。<br>明天停止上班、停止上課。</FONT>", DAY));
        assertArrayEquals(new String[]{"今天中午12:00起停班停課", "今天中午12:00起停班停課"}, read("今天中午12:00起停止上班、停止上課。", DAY));
        assertArrayEquals(new String[]{"明天照常上班、停課", "明天照常上班、停課"}, read("明天照常上班、停止上課。", DAY));
    }

    @Test public void afterMidnightTomorrowIsToday() {
        assertEquals("今天停班停課", read("今天停止上班、停止上課。<br>明天停止上班、停止上課。", DAY.plusDays(1))[1]);
        assertNull(read("今天停止上班、停止上課。", DAY.plusDays(1)));
        assertNull(read("明天停止上班、停止上課。", DAY.plusDays(2)));
    }

    @Test public void partsOfACountyAreNamedTogether() {
        assertArrayEquals(new String[]{"部分停班停課", "七堵區、暖暖區：明天停班停課"},
                read("尚未列入警戒區。<br>七堵區:明天停止上班、停止上課。<br>暖暖區:明天停止上班、停止上課。", DAY));
    }

    @Test public void anOrdinaryDayIsSilent() {
        assertNull(read("今天照常上班、照常上課。", DAY));
        assertEquals("", TaiwanAlerts.closure("<TBODY><TR><TD colspan='2'><h2>無停班停課訊息。</h2></TD></TR></TBODY></TABLE>", "基隆市"));
    }
}
