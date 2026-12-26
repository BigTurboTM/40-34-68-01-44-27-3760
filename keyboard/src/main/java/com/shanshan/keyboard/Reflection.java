package com.shanshan.keyboard;

import java.util.Arrays;

/**
 * How the picture above a keyboard shows on the keyboard, as if that were a street in the rain: upside down,
 * drawn out into streaks that get softer with the distance, on ground that is dark between the lights.
 *
 * All of it is soft, so it is worked out at a low resolution and enlarged. Not safe for use on several threads.
 */
final class Reflection {
    /** The size that pictures are handed in at. They get blurred up and down, so few rows are enough. */
    static final int SOURCE_WIDTH = 96, SOURCE_HEIGHT = 28;

    /** The size of the streaks. The height depends on the keyboard. */
    static final int WIDTH = 96;
    private static final int MAX_HEIGHT = 240;
    /** The size of the glow. */
    static final int GLOW_WIDTH = 32, GLOW_HEIGHT = 24;

    /** Shares of the picture's height that the light blurs over, next to the picture and at the far end. */
    private static final float NEAR_BLUR = .045f, FAR_BLUR = .1f, GLOW_BLUR = .15f;
    /** How much of the picture's height the keyboard shows. The glow only comes from its lower part. */
    private static final float STREAK_REACH = .88f, GLOW_REACH = .8f;
    private static final float GLOW_SIDE_BLUR = .085f;
    /** White letters stay easy to read on light up to this strength: 4.5 to 1. Where there are none, it can be stronger. */
    private static final float LETTER_LIMIT = .17f, CLEAR_LIMIT = .42f;
    private static final float RED = .2126f, GREEN = .7152f, BLUE = .0722f;
    /** A change of a picture that nobody sees in its glow, as the average over all of its values from 0 to 255. */
    private static final float SEEN = .35f;

    private static final float[] LINEAR = new float[256];
    private static final int[] ENCODED = new int[1025];

    static {
        for (int i = 0; i < LINEAR.length; i++) {
            LINEAR[i] = (float) Math.pow(i / 255.0, 2.2);
        }
        for (int i = 0; i < ENCODED.length; i++) {
            // The index is a square root, which spreads the dark values out
            ENCODED[i] = Math.round((float) (255 * Math.pow((double) i / (ENCODED.length - 1), 2 / 2.2)));
        }
    }

    private final int[] last = new int[SOURCE_WIDTH * SOURCE_HEIGHT];
    /** The picture in linear light, three values per pixel. It follows the real one with a short delay. */
    private final float[] picture = new float[3 * SOURCE_WIDTH * SOURCE_HEIGHT];
    private final float[] target = new float[picture.length];
    private final float[] row = new float[3 * (SOURCE_WIDTH + 1)];
    private boolean hasPicture;

    /** How far each streak pixel is moved to the side, in pixels of the picture. Two copies soften the streak. */
    private float[] first = {}, second = {};
    private float unitsWide, unitsHigh, share, clear;
    private int height;

    /** The streaks and the soft glow, as opaque ARGB. */
    int[] streaks = {};
    final int[] glow = new int[GLOW_WIDTH * GLOW_HEIGHT];

    /**
     * Tells what the light falls on.
     *
     * @param unitsWide the keyboard's width in units, which ripples are measured in like keys
     * @param unitsHigh its height
     * @param share     the part of the picture's width that is above the keyboard
     * @param clear     the part of the keyboard's height, from the top, that has no letters on it
     * @return whether that is new, so that the light has to be worked out again
     */
    boolean setPlace(float unitsWide, float unitsHigh, float share, float clear) {
        if (unitsWide <= 0 || unitsHigh <= 0 || unitsWide == this.unitsWide && unitsHigh == this.unitsHigh
                && share == this.share && clear == this.clear) {
            return false;
        }
        this.clear = clear;
        this.unitsWide = unitsWide;
        this.unitsHigh = unitsHigh;
        this.share = share;
        height = Math.max(8, Math.min(MAX_HEIGHT, Math.round(WIDTH * unitsHigh / unitsWide)));
        first = new float[WIDTH * height];
        second = new float[WIDTH * height];
        streaks = new int[WIDTH * height];
        float toPicture = share * SOURCE_WIDTH / unitsWide;
        for (int y = 0; y < height; y++) {
            float down = (y + .5f) / height, v = down * unitsHigh;
            float strength = 1 + 4 * down, apart = .6f + 1.4f * down;
            for (int x = 0; x < WIDTH; x++) {
                float u = (x + .5f) / WIDTH * unitsWide;
                float wave = noise(u * .06f, v * .26f) - .5f + .35f * (noise(u * .1f, v * .7f) - .5f);
                first[y * WIDTH + x] = (wave * strength - apart) * toPicture;
                second[y * WIDTH + x] = (wave * strength * .4f + apart) * toPicture;
            }
        }
        return true;
    }

    int getHeight() {
        return height;
    }

    /**
     * Moves the light towards a picture.
     *
     * @param pixels {@link #SOURCE_WIDTH} by {@link #SOURCE_HEIGHT}, or null to go on towards the last one
     * @param step   how far to go: 1 is all the way
     * @return false if nothing changed that can be seen
     */
    boolean follow(int[] pixels, float step) {
        long difference = 0;
        for (int i = 0; pixels != null && i < last.length; i++) {
            int a = pixels[i], b = last[i];
            difference += Math.abs((a >> 16 & 0xFF) - (b >> 16 & 0xFF)) + Math.abs((a >> 8 & 0xFF) - (b >> 8 & 0xFF))
                    + Math.abs((a & 0xFF) - (b & 0xFF));
        }
        if (pixels != null && (!hasPicture || difference > SEEN * target.length)) {
            System.arraycopy(pixels, 0, last, 0, last.length);
            for (int i = 0; i < pixels.length; i++) {
                target[3 * i] = LINEAR[pixels[i] >> 16 & 0xFF];
                target[3 * i + 1] = LINEAR[pixels[i] >> 8 & 0xFF];
                target[3 * i + 2] = LINEAR[pixels[i] & 0xFF];
            }
        }
        float share = hasPicture ? step : 1, furthest = 0;
        hasPicture = true;
        for (int i = 0; i < picture.length; i++) {
            float way = target[i] - picture[i];
            furthest = Math.max(furthest, Math.abs(way));
            picture[i] += way * share;
        }
        return furthest > .004f;
    }

    /** Works out {@link #streaks} and {@link #glow}. */
    void render() {
        renderStreaks();
        renderGlow();
    }

    private void renderStreaks() {
        for (int y = 0; y < height; y++) {
            float down = (y + .5f) / height;
            gather(1 - down * STREAK_REACH, NEAR_BLUR + (FAR_BLUR - NEAR_BLUR) * down);
            for (int i = 0; i < 4; i++) {
                soften(.1f + .5f * down);
            }
            float strength = 1.6f + (.6f - 1.6f) * (float) Math.pow(down, .7), limit = limit(down);
            for (int x = 0; x < WIDTH; x++) {
                float at = place((x + .5f) / WIDTH);
                int i = y * WIDTH + x;
                int a = clampColumn(at + first[i]), b = clampColumn(at + second[i]);
                float partA = part(at + first[i]), partB = part(at + second[i]);
                float r = .5f * (row(a, 0, partA) + row(b, 0, partB)), g = .5f * (row(a, 1, partA) + row(b, 1, partB)),
                        bl = .5f * (row(a, 2, partA) + row(b, 2, partB));
                float light = RED * r + GREEN * g + BLUE * bl;
                // Wet ground is dark between the lights
                streaks[i] = color(r, g, bl, 1.4f, strength * (.35f + 1.15f * smooth(light / .45f)), limit, .005f);
            }
        }
    }

    private void renderGlow() {
        for (int y = 0; y < GLOW_HEIGHT; y++) {
            float down = (y + .5f) / GLOW_HEIGHT;
            gather(1 - down * GLOW_REACH, GLOW_BLUR);
            float strength = 2.6f + (.5f - 2.6f) * (float) Math.sqrt(down), limit = limit(down);
            for (int x = 0; x < GLOW_WIDTH; x++) {
                float at = place((x + .5f) / GLOW_WIDTH), r = 0, g = 0, b = 0, weights = 0;
                for (int i = -5; i <= 5; i++) {
                    float from = at + i * GLOW_SIDE_BLUR * SOURCE_WIDTH / 2, weight = (float) Math.exp(-i * i / 8f);
                    int column = clampColumn(from);
                    r += weight * row(column, 0, 0);
                    g += weight * row(column, 1, 0);
                    b += weight * row(column, 2, 0);
                    weights += weight;
                }
                glow[y * GLOW_WIDTH + x] = color(r / weights, g / weights, b / weights, 1.6f, strength, limit, .005f);
            }
        }
    }

    private float limit(float down) {
        return down >= clear ? LETTER_LIMIT : CLEAR_LIMIT + (LETTER_LIMIT - CLEAR_LIMIT) * smooth(down / clear);
    }

    /** From 0 to 1 across the keyboard to a column of the picture. */
    private float place(float across) {
        return (.5f + (across - .5f) * share) * SOURCE_WIDTH - .5f;
    }

    private static int clampColumn(float at) {
        return at <= 0 ? 0 : Math.min(SOURCE_WIDTH - 1, (int) at);
    }

    private static float part(float at) {
        return at <= 0 || at >= SOURCE_WIDTH - 1 ? 0 : at - (int) at;
    }

    private float row(int column, int channel, float part) {
        float value = row[3 * column + channel];
        return value + (row[3 * column + 3 + channel] - value) * part;
    }

    /** Averages rows of the picture into {@link #row}, around a height from 0 to 1. */
    private void gather(float around, float blur) {
        Arrays.fill(row, 0);
        float center = around * SOURCE_HEIGHT - .5f, sigma = blur * SOURCE_HEIGHT, weights = 0;
        for (int y = Math.round(center - 2.2f * sigma); y <= center + 2.2f * sigma; y++) {
            float distance = (y - center) / sigma, weight = (float) Math.exp(-distance * distance / 2);
            int from = Math.max(0, Math.min(SOURCE_HEIGHT - 1, y)) * SOURCE_WIDTH * 3;
            for (int i = 0; i < 3 * SOURCE_WIDTH; i++) {
                row[i] += weight * picture[from + i];
            }
            weights += weight;
        }
        float r = 0, g = 0, b = 0;
        for (int i = 0; i < 3 * SOURCE_WIDTH; i += 3) {
            r += row[i] /= weights;
            g += row[i + 1] /= weights;
            b += row[i + 2] /= weights;
        }
        // Dimmed white and pale yellow turn grey and olive, so bright places take some color from the rest of the row
        float light = RED * r + GREEN * g + BLUE * b + 1e-4f;
        for (int i = 0; i < 3 * SOURCE_WIDTH; i += 3) {
            float own = RED * row[i] + GREEN * row[i + 1] + BLUE * row[i + 2];
            float most = Math.max(row[i], Math.max(row[i + 1], row[i + 2])), least = Math.min(row[i], Math.min(row[i + 1], row[i + 2]));
            float pale = least / (most + 1e-4f);
            float mix = .75f * smooth((own - .12f) / .43f) * smooth(pale * 3), scale = own / light;
            row[i] += (r * scale - row[i]) * mix;
            row[i + 1] += (g * scale - row[i + 1]) * mix;
            row[i + 2] += (b * scale - row[i + 2]) * mix;
        }
        System.arraycopy(row, 3 * (SOURCE_WIDTH - 1), row, 3 * SOURCE_WIDTH, 3);
    }

    /** Blurs {@link #row} sideways. The share goes to the neighbors. */
    private void soften(float share) {
        for (int channel = 0; channel < 3; channel++) {
            float before = row[channel];
            for (int i = channel; i < 3 * SOURCE_WIDTH; i += 3) {
                float now = row[i];
                row[i] = now + ((before + row[i + 3]) / 2 - now) * share;
                before = now;
            }
            row[3 * SOURCE_WIDTH + channel] = row[3 * SOURCE_WIDTH - 3 + channel];
        }
    }

    /** Makes a color stronger and brighter, but never brighter than the limit. */
    private static int color(float r, float g, float b, float saturation, float strength, float limit, float least) {
        float light = RED * r + GREEN * g + BLUE * b;
        saturation += (.8f - saturation) * smooth((light - .35f) / .55f);
        r = Math.max(0, light + (r - light) * saturation) * strength;
        g = Math.max(0, light + (g - light) * saturation) * strength;
        b = Math.max(0, light + (b - light) * saturation) * strength;
        float dim = 1 / (1 + (RED * r + GREEN * g + BLUE * b) / limit);
        return 0xFF000000 | encode(r * dim + least) << 16 | encode(g * dim + least) << 8 | encode(b * dim + least);
    }

    private static int encode(float linear) {
        return ENCODED[linear >= 1 ? ENCODED.length - 1 : (int) ((float) Math.sqrt(linear) * (ENCODED.length - 1) + .5f)];
    }

    private static float smooth(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static float noise(float x, float y) {
        int left = (int) Math.floor(x), top = (int) Math.floor(y);
        float across = smooth(x - left), down = smooth(y - top);
        float above = random(left, top) + (random(left + 1, top) - random(left, top)) * across;
        float below = random(left, top + 1) + (random(left + 1, top + 1) - random(left, top + 1)) * across;
        return above + (below - above) * down;
    }

    /** Always the same number from 0 to 1 for the same place. */
    private static float random(int x, int y) {
        int hash = x * 374761393 + y * 668265263;
        hash = (hash ^ hash >>> 13) * 1274126177;
        return (hash ^ hash >>> 16 & 0xFFFF) / 4294967296f + .5f;
    }
}
