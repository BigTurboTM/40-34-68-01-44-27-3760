package com.shanshan.keyboard.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.shanshan.keyboard.KeyboardView;

import org.junit.Test;

import java.nio.ByteBuffer;

public class ScreenCopyTest {
    private static final int WIDTH = 192, HEIGHT = 448, STRIDE = 4 * WIDTH + 64;

    /** Red on the left, blue on the right, and green from a row on. */
    private static ByteBuffer copy(int greenFrom) {
        ByteBuffer pixels = ByteBuffer.allocateDirect(STRIDE * HEIGHT);
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int at = y * STRIDE + 4 * x;
                pixels.put(at + (y >= greenFrom ? 1 : x < WIDTH / 2 ? 0 : 2), (byte) 200);
                pixels.put(at + 3, (byte) 255);
            }
        }
        return pixels;
    }

    private static int at(int[] picture, float x, float y) {
        return picture[(int) (y * KeyboardView.PICTURE_HEIGHT) * KeyboardView.PICTURE_WIDTH + (int) (x * KeyboardView.PICTURE_WIDTH)];
    }

    @Test
    public void colorsStayWhereTheyAre() {
        int[] picture = ScreenCopy.shrink(copy(HEIGHT / 2), STRIDE, WIDTH, HEIGHT);
        assertEquals(0xFFC80000, at(picture, .1f, .1f));
        assertEquals(0xFF0000C8, at(picture, .9f, .1f));
        assertEquals(0xFF00C800, at(picture, .5f, .9f));
    }

    @Test
    public void theKeyboardItselfIsLeftOut() {
        int[] picture = ScreenCopy.shrink(copy(300), STRIDE, WIDTH, 300);
        assertEquals(0xFFC80000, at(picture, .1f, .99f));
    }

    @Test
    public void whatMayNotBeSeenIsNoPicture() {
        ByteBuffer black = ByteBuffer.allocateDirect(STRIDE * HEIGHT);
        // The clock
        for (int i = 0; i < 20 * STRIDE; i++) {
            black.put(i, (byte) 255);
        }
        assertNull(ScreenCopy.shrink(black, STRIDE, WIDTH, HEIGHT));
    }
}
