package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WeatherCapsuleTest {
    @Test public void everyWmoCodeHasItsOwnName() {
        int[][] cases = {{0, 0}, {1, 1}, {2, 1}, {3, 2}, {45, 3}, {48, 3}, {51, 4}, {57, 4}, {61, 5}, {67, 5},
                {71, 6}, {77, 6}, {80, 7}, {82, 7}, {85, 6}, {86, 6}, {95, 8}, {99, 8}};
        for (int[] item : cases) assertEquals("code " + item[0], item[1], WeatherCapsule.kind(item[0]));
    }

    @Test public void theNearestPlaceStandsInOnlyWhenItIsNear() {
        String[] spots = {"25.13,121.74", "25.04,121.56", "-33.87,151.21"};
        assertEquals(1, WeatherCapsule.nearest(spots, 25.05, 121.52));
        assertEquals(2, WeatherCapsule.nearest(spots, -33.80, 151.10));
        assertEquals(-1, WeatherCapsule.nearest(spots, 23.5, 121.0));
    }
}
