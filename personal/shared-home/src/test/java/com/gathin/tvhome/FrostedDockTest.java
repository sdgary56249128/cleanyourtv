package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class FrostedDockTest {
    @Test public void mixGoesFromOnePictureToTheOther() {
        int[] a = {0xFF000000, 0xFFFF8040, 0xFF123456}, b = {0xFFFFFFFF, 0xFF0080C0, 0xFF654321};
        assertArrayEquals(a, FrostedDock.mix(a, b, 0));
        assertArrayEquals(b, FrostedDock.mix(a, b, 256));
        assertEquals(0xFF7F7F7F, FrostedDock.mix(a, b, 128)[0]);
        assertEquals(0xFF7F8080, FrostedDock.mix(a, b, 128)[1]);
    }
}
