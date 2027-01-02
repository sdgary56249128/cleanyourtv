package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WeatherCapsuleTest {
    @Test public void everyWmoCodeHasItsOwnName() {
        int[][] cases = {{0, 0}, {1, 1}, {2, 1}, {3, 2}, {45, 3}, {48, 3}, {51, 4}, {57, 4}, {61, 5}, {67, 5},
                {71, 6}, {77, 6}, {80, 7}, {82, 7}, {85, 6}, {86, 6}, {95, 8}, {99, 8}};
        for (int[] item : cases) assertEquals("code " + item[0], item[1], WeatherCapsule.kind(item[0]));
    }

    @Test public void theHoursStartWithTheOneThatIsRunning() {
        String[] times = {"2027-01-02T12:00", "2027-01-02T13:00", "2027-01-02T14:00"};
        assertEquals(0, WeatherCapsule.first(times, java.time.LocalDateTime.parse("2027-01-02T12:59")));
        assertEquals(1, WeatherCapsule.first(times, java.time.LocalDateTime.parse("2027-01-02T13:00")));
        assertEquals(3, WeatherCapsule.first(times, java.time.LocalDateTime.parse("2027-01-02T15:00")));
    }

    @Test public void todaysRainIsWhatIsLeftOfToday() {
        String[] times = {"2027-01-02T08:00", "2027-01-02T22:00", "2027-01-02T23:00", "2027-01-03T00:00"};
        int[] rain = {100, 2, 5, 90};
        assertEquals(5, WeatherCapsule.rest(times, rain, java.time.LocalDateTime.parse("2027-01-02T22:10"), 100));
        assertEquals(100, WeatherCapsule.rest(times, rain, java.time.LocalDateTime.parse("2027-01-04T01:00"), 100));
    }

    @Test public void theNearestPlaceStandsInOnlyWhenItIsNear() {
        String[] spots = {"25.13,121.74", "25.04,121.56", "-33.87,151.21"};
        assertEquals(1, WeatherCapsule.nearest(spots, 25.05, 121.52));
        assertEquals(2, WeatherCapsule.nearest(spots, -33.80, 151.10));
        assertEquals(-1, WeatherCapsule.nearest(spots, 23.5, 121.0));
    }
}
