package com.shanshan.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class TintTest {
    private static final int WHITE = 0xFFFFFFFF, GREEN = 0xFF25C866, BLUE = 0xFF1A73E8, RED = 0xFFE53935;

    /** Each color with the number of its pixels. */
    private static int[] icon(int... colorsAndCounts) {
        int[] pixels = new int[2304];
        Arrays.fill(pixels, WHITE);
        int at = 0;
        for (int i = 0; i < colorsAndCounts.length; i += 2) {
            Arrays.fill(pixels, at, at += colorsAndCounts[i + 1], colorsAndCounts[i]);
        }
        return pixels;
    }

    /** The brightest place of the light in a column, from 0 to 1. */
    private static int light(Tint tint, float x) {
        int[] picture = tint.picture();
        return picture[(int) (.82f * Reflection.SOURCE_HEIGHT) * Reflection.SOURCE_WIDTH + (int) (x * Reflection.SOURCE_WIDTH)];
    }

    private static int channel(int color, int shift) {
        return color >> shift & 0xFF;
    }

    @Test
    public void aSmallLogoOnWhiteGivesItsColor() {
        int color = light(Tint.ofIcon(icon(GREEN, 200)), .19f);
        assertTrue(channel(color, 8) > channel(color, 16) + 40 && channel(color, 8) > channel(color, 0) + 40);
    }

    @Test
    public void twoColorsGiveTwoLights() {
        Tint tint = Tint.ofIcon(icon(BLUE, 900, RED, 400));
        assertTrue(channel(light(tint, .19f), 0) > channel(light(tint, .19f), 16));
        assertTrue(channel(light(tint, .69f), 16) > channel(light(tint, .69f), 0));
    }

    @Test
    public void iconsWithoutColorsGiveNone() {
        assertNull(Tint.ofIcon(icon()));
        assertNull(Tint.ofIcon(icon(0xFF202124, 1500)));
        assertNull("only a few pixels", Tint.ofIcon(icon(RED, 5)));
        assertNull("transparent", Tint.ofIcon(icon(0x00FF0000, 2304)));
    }

    @Test
    public void theSameColorsAreTheSameTint() {
        assertEquals(new Tint(BLUE, RED), new Tint(BLUE, RED));
    }
}
