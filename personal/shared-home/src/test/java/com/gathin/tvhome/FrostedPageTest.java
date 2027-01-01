package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

public class FrostedPageTest {
    @Test public void aSnowyCornerCountsButAFewLampsDoNot() {
        int[] night = new int[1000];
        Arrays.fill(night, 0xFF202020);
        Arrays.fill(night, 0, 50, 0xFFFFFFFF);
        assertEquals(0x20, FrostedPage.brightness(night));
        Arrays.fill(night, 0, 150, 0xFFFFFFFF);
        assertEquals(255, FrostedPage.brightness(night));
    }
}
