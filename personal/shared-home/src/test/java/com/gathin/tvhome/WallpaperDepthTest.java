package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import java.util.Arrays;
import org.junit.Test;

public class WallpaperDepthTest {
    @Test public void aFlatPictureStaysFlat() {
        int[] flat = new int[40 * 20];
        Arrays.fill(flat, 0xFFC86414);
        float[][] colors = WallpaperDepth.split(flat);
        for (float[] color : colors) WallpaperDepth.blur(color, 40, 20, 4);
        for (int pixel : WallpaperDepth.join(colors)) {
            assertEquals(200, pixel >> 16 & 255, 1);
            assertEquals(100, pixel >> 8 & 255, 1);
            assertEquals(20, pixel & 255, 1);
        }
    }

    @Test public void anEdgeSpreadsBothWays() {
        float[] half = new float[60 * 20];
        for (int i = 0; i < half.length; i++) half[i] = i % 60 < 30 ? 0 : 255;
        WallpaperDepth.blur(half, 60, 20, 4);
        for (int x = 1; x < 60; x++) assertTrue(half[600 + x] >= half[600 + x - 1] - .01f);
        assertEquals(255, half[600 + 29] + half[600 + 30], .1f);
    }

    @Test public void halvingAverages() {
        assertEquals(2.5f, WallpaperDepth.halve(new float[]{1, 2, 3, 4}, 2, 2)[0], 0);
        assertEquals(6, WallpaperDepth.halve(new float[7 * 4], 7, 4).length);
    }
}
