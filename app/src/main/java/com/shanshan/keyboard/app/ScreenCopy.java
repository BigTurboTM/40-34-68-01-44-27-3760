package com.shanshan.keyboard.app;

import com.shanshan.keyboard.KeyboardView;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Shrinks a copy of the screen to the few pixels that light the keyboard. */
final class ScreenCopy {
    /** Apps can forbid recording, and passwords always do. Then the copy is black, but for the status bar in the first rows. */
    private static final int BLACK = 2, STATUS_BAR = 4;

    private ScreenCopy() {
    }

    /**
     * @param pixels red, green, blue and a fourth byte for each
     * @param stride bytes from one row to the next
     * @param height the rows from the top that count
     * @return a picture for {@link KeyboardView#setPicture}, or null if there is nothing to see
     */
    static int[] shrink(ByteBuffer pixels, int stride, int width, int height) {
        int[] small = new int[KeyboardView.PICTURE_WIDTH * KeyboardView.PICTURE_HEIGHT];
        byte[] row = new byte[4 * width];
        int[] sums = new int[3 * KeyboardView.PICTURE_WIDTH], counts = new int[KeyboardView.PICTURE_WIDTH];
        int brightest = 0;
        for (int y = 0; y < KeyboardView.PICTURE_HEIGHT; y++) {
            int top = y * height / KeyboardView.PICTURE_HEIGHT;
            int bottom = Math.max(top + 1, (y + 1) * height / KeyboardView.PICTURE_HEIGHT);
            Arrays.fill(sums, 0);
            Arrays.fill(counts, 0);
            for (int from = top; from < bottom; from++) {
                pixels.position(from * stride);
                pixels.get(row);
                for (int x = 0; x < width; x++) {
                    int to = x * KeyboardView.PICTURE_WIDTH / width;
                    sums[3 * to] += row[4 * x] & 0xFF;
                    sums[3 * to + 1] += row[4 * x + 1] & 0xFF;
                    sums[3 * to + 2] += row[4 * x + 2] & 0xFF;
                    counts[to]++;
                }
            }
            for (int x = 0; x < KeyboardView.PICTURE_WIDTH; x++) {
                int count = Math.max(1, counts[x]);
                int red = sums[3 * x] / count, green = sums[3 * x + 1] / count, blue = sums[3 * x + 2] / count;
                brightest = y < STATUS_BAR ? 0 : Math.max(brightest, Math.max(red, Math.max(green, blue)));
                small[y * KeyboardView.PICTURE_WIDTH + x] = 0xFF000000 | red << 16 | green << 8 | blue;
            }
        }
        return brightest <= BLACK ? null : small;
    }
}
