package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class SettingChoicesTest {
    private static int value(int current, int... values) { return values[FontSettingsActivity.nearest(values, current)]; }

    @Test public void aValueOnTheListIsItself() {
        assertEquals(0, value(0, 0, 5, 10, 30));
        assertEquals(40, value(40, 30, 40, 70));
    }

    @Test public void anOlderValueShowsAsTheClosest() {
        assertEquals(70, value(100, 30, 40, 70));
        assertEquals(60, value(120, 0, 10, 30, 60));
        assertEquals(6, value(7, 4, 5, 6));
    }

    @Test public void somethingOnNeverShowsAsOff() {
        assertEquals(5, value(1, 0, 5, 10, 30));
        assertEquals(2, value(1, 0, 2));
    }
}
