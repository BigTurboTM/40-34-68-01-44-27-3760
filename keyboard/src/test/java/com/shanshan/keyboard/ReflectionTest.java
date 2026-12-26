package com.shanshan.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.function.IntBinaryOperator;

public class ReflectionTest {
    private static final int RED = 0xFFD02020, BLUE = 0xFF2030D0, WHITE = 0xFFFFFFFF, BLACK = 0xFF000000;
    private static final int WIDTH = Reflection.WIDTH, GLOW_WIDTH = Reflection.GLOW_WIDTH, GLOW_HEIGHT = Reflection.GLOW_HEIGHT;

    private final Reflection reflection = new Reflection();

    private static int[] picture(IntBinaryOperator color) {
        int[] pixels = new int[Reflection.SOURCE_WIDTH * Reflection.SOURCE_HEIGHT];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = color.applyAsInt(i % Reflection.SOURCE_WIDTH, i / Reflection.SOURCE_WIDTH);
        }
        return pixels;
    }

    private void show(IntBinaryOperator color) {
        reflection.setPlace(100, 168, 1, .3f);
        reflection.follow(picture(color), 1);
        reflection.render();
    }

    private static int red(int color) {
        return color >> 16 & 0xFF;
    }

    private static int blue(int color) {
        return color & 0xFF;
    }

    private int streak(float x, float y) {
        return reflection.streaks[(int) (y * reflection.getHeight()) * WIDTH + (int) (x * WIDTH)];
    }

    private int glow(float x, float y) {
        return reflection.glow[(int) (y * GLOW_HEIGHT) * GLOW_WIDTH + (int) (x * GLOW_WIDTH)];
    }

    @Test
    public void lightIsBelowItsSource() {
        show((x, y) -> x < Reflection.SOURCE_WIDTH / 2 ? RED : BLUE);
        for (float y : new float[] {.1f, .5f, .9f}) {
            assertTrue(red(streak(.2f, y)) > 2 * blue(streak(.2f, y)));
            assertTrue(blue(streak(.8f, y)) > 2 * red(streak(.8f, y)));
            assertTrue(red(glow(.1f, y)) > blue(glow(.1f, y)));
            assertTrue(blue(glow(.9f, y)) > red(glow(.9f, y)));
        }
    }

    @Test
    public void pictureIsUpsideDown() {
        show((x, y) -> y < Reflection.SOURCE_HEIGHT / 2 ? RED : BLUE);
        assertTrue(blue(streak(.5f, .1f)) > 2 * red(streak(.5f, .1f)));
        assertTrue(red(streak(.5f, .9f)) > 2 * blue(streak(.5f, .9f)));
    }

    @Test
    public void narrowKeyboardOnlyShowsWhatIsAboveIt() {
        reflection.setPlace(115, 100, .5f, 0);
        reflection.follow(picture((x, y) -> x < Reflection.SOURCE_WIDTH / 5 || x > Reflection.SOURCE_WIDTH * 4 / 5 ? RED : BLUE), 1);
        reflection.render();
        assertTrue(blue(streak(.02f, .5f)) > red(streak(.02f, .5f)));
        assertTrue(blue(streak(.98f, .5f)) > red(streak(.98f, .5f)));
    }

    @Test
    public void whiteLettersCanBeReadOnAWhitePicture() {
        show((x, y) -> WHITE);
        for (float y = .35f; y < 1; y += .05f) {
            for (int color : new int[] {streak(.5f, y), glow(.5f, y)}) {
                double light = .2126 * linear(color >> 16) + .7152 * linear(color >> 8) + .0722 * linear(color);
                assertTrue("At " + y + ": " + light, 1.05 / (light + .05) >= 4.5);
            }
        }
    }

    private static double linear(int value) {
        double c = (value & 0xFF) / 255.0;
        return c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4);
    }

    @Test
    public void followsThePictureAndThenRests() {
        show((x, y) -> RED);
        int[] blue = picture((x, y) -> BLUE);
        assertTrue(reflection.follow(blue, .45f));
        reflection.render();
        int soon = streak(.5f, .5f);
        assertTrue("Jumped at once", red(soon) > 20);
        int copies = 1;
        while (reflection.follow(blue, .45f)) {
            assertTrue("Never rests", ++copies < 20);
        }
        reflection.render();
        assertTrue(blue(streak(.5f, .5f)) > 3 * red(streak(.5f, .5f)));
        assertFalse(reflection.follow(null, .45f));
    }

    @Test
    public void aBlinkingCursorChangesNothing() {
        show((x, y) -> BLUE);
        assertFalse(reflection.follow(picture((x, y) -> x == 40 && y == 20 ? WHITE : BLUE), .45f));
    }

    @Test
    public void blackStaysDark() {
        show((x, y) -> BLACK);
        assertTrue(red(streak(.5f, .5f)) < 40);
        assertEquals(0xFF, streak(.5f, .5f) >>> 24);
    }

    @Test
    public void onlyANewPlaceNeedsNewLight() {
        assertTrue(reflection.setPlace(100, 80, 1, 0));
        assertFalse(reflection.setPlace(100, 80, 1, 0));
        assertTrue(reflection.setPlace(100, 90, 1, 0));
    }
}
