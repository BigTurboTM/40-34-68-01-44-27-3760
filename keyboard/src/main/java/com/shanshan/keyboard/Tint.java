package com.shanshan.keyboard;

/**
 * The colors around the keys: one hue, always dark enough for white text, and street lights in the colors of an app or of
 * the wallpaper, which are reflected by the ground and the glass.
 */
public final class Tint {
    static final int INK = 0xFFFFFFFF;
    /** Text on something white. */
    static final int INK_ON_WHITE = 0xFF0B1A2E;

    private static final double MAX_CHROMA = .085, MAX_SOFT_CHROMA = .03;
    private static final double MIN_LIGHT = .57, MAX_LIGHT = .74, MAX_LIGHT_CHROMA = .14;
    /** The night around the street lights, and a lamp that is always there. */
    private static final int NIGHT = 0xFF0B0D13, LAMP = 0xFFFFD9A0;
    /** Where the lights are, and how large, as shares of the picture: left, top, half of the width, half of the height. */
    private static final float[][] PLACES = {{.19f, .81f, .13f, .39f}, {.48f, .66f, .07f, .47f}, {.69f, .84f, .11f, .34f},
            {.92f, .62f, .08f, .39f}, {.34f, .45f, .06f, .27f}};
    private static final float[] STRENGTHS = {1, .55f, .95f, .6f, .5f};

    /** Colors are sorted into this many hues. Weaker ones than this, in Oklab, are grey. */
    private static final int HUES = 12;
    private static final double LEAST_CHROMA = .04;
    /** How much of an icon has a color at least, and how much of the second color there is next to the first. */
    private static final double LEAST_COLOR = .02, LEAST_SECOND = .15;

    /** Neutral grey, with a little blue. */
    public static final Tint NONE = new Tint(0xFF7F8592, 0xFF6B707C);

    /** The background. */
    public final int panel;
    /** For text that matters less than white text. */
    public final int soft;
    private final int main, second;

    /**
     * The one or two strongest colors of an app's icon.
     *
     * @param pixels in any order
     * @return null if the icon has no colors
     */
    public static Tint ofIcon(int[] pixels) {
        double[] weights = new double[HUES];
        double[][] sums = new double[HUES][3];
        for (int pixel : pixels) {
            double[] lab = toLab(pixel);
            double chroma = Math.hypot(lab[1], lab[2]);
            if (pixel >>> 24 < 128 || chroma < LEAST_CHROMA) {
                continue;
            }
            int hue = (int) ((Math.atan2(lab[2], lab[1]) / (2 * Math.PI) + 1) * HUES) % HUES;
            weights[hue] += chroma;
            for (int i = 0; i < 3; i++) {
                sums[hue][i] += chroma * lab[i];
            }
        }
        int main = 0, second = -1;
        for (int hue = 0; hue < HUES; hue++) {
            main = weights[hue] > weights[main] ? hue : main;
        }
        if (weights[main] < LEAST_COLOR * LEAST_CHROMA * pixels.length || weights[main] == 0) {
            return null;
        }
        for (int hue = 0; hue < HUES; hue++) {
            int apart = Math.abs(hue - main);
            if (Math.min(apart, HUES - apart) > 1 && weights[hue] > LEAST_SECOND * weights[main]
                    && (second < 0 || weights[hue] > weights[second])) {
                second = hue;
            }
        }
        int color = average(sums[main], weights[main]);
        return new Tint(color, second < 0 ? color : average(sums[second], weights[second]));
    }

    private static int average(double[] sum, double weight) {
        return toRgb(sum[0] / weight, Math.hypot(sum[1], sum[2]) / weight, Math.atan2(sum[2], sum[1]));
    }

    /** @param main and second are colors to take the hue and the light from, such as those of the wallpaper */
    public Tint(int main, int second) {
        double[] lab = toLab(main);
        double chroma = Math.min(MAX_CHROMA, Math.hypot(lab[1], lab[2])), hue = Math.atan2(lab[2], lab[1]);
        panel = toRgb(.15, chroma * .7, hue);
        soft = toRgb(.88, Math.min(MAX_SOFT_CHROMA, chroma), hue);
        this.main = light(main);
        this.second = light(second);
    }

    /** A color that is strong enough to be seen as light, also if the wallpaper is dark. */
    private static int light(int color) {
        double[] lab = toLab(color);
        return toRgb(Math.max(MIN_LIGHT, Math.min(MAX_LIGHT, lab[0] + .18)),
                Math.min(MAX_LIGHT_CHROMA, Math.hypot(lab[1], lab[2]) * 1.7), Math.atan2(lab[2], lab[1]));
    }

    /** A picture for {@link Reflection#follow}: a few street lights at night. */
    int[] picture() {
        int width = Reflection.SOURCE_WIDTH, height = Reflection.SOURCE_HEIGHT;
        int[] lights = {main, LAMP, second, main, second}, pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int color = NIGHT;
                for (int i = 0; i < lights.length; i++) {
                    float across = ((x + .5f) / width - PLACES[i][0]) / PLACES[i][2];
                    float down = ((y + .5f) / height - PLACES[i][1]) / PLACES[i][3];
                    color = add(color, lights[i], STRENGTHS[i] * (float) Math.exp(-2 * (across * across + down * down)));
                }
                pixels[y * width + x] = color;
            }
        }
        return pixels;
    }

    private static int add(int color, int light, float share) {
        int sum = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            sum = sum << 8 | Math.min(255, (color >> shift & 0xFF) + Math.round((light >> shift & 0xFF) * share));
        }
        return sum;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Tint && ((Tint) other).main == main && ((Tint) other).second == second
                && ((Tint) other).panel == panel && ((Tint) other).soft == soft;
    }

    @Override
    public int hashCode() {
        return 31 * main + second;
    }

    static int mix(int from, int to, float share) {
        int color = 0;
        for (int shift = 24; shift >= 0; shift -= 8) {
            int a = from >>> shift & 0xFF, b = to >>> shift & 0xFF;
            color |= Math.round(a + (b - a) * share) << shift;
        }
        return color;
    }

    private static double[] toLab(int rgb) {
        double r = toLinear(rgb >> 16 & 0xFF), g = toLinear(rgb >> 8 & 0xFF), b = toLinear(rgb & 0xFF);
        double l = Math.cbrt(.4122214708 * r + .5363325363 * g + .0514459929 * b);
        double m = Math.cbrt(.2119034982 * r + .6806995451 * g + .1073969566 * b);
        double s = Math.cbrt(.0883024619 * r + .2817188376 * g + .6299787005 * b);
        return new double[] {
                .2104542553 * l + .793617785 * m - .0040720468 * s,
                1.9779984951 * l - 2.428592205 * m + .4505937099 * s,
                .0259040371 * l + .7827717662 * m - .808675766 * s};
    }

    /** Lowers the chroma until the color exists in sRGB. */
    private static int toRgb(double lightness, double chroma, double hue) {
        for (; ; chroma = Math.max(0, chroma - .002)) {
            double a = chroma * Math.cos(hue), b = chroma * Math.sin(hue);
            double l = cube(lightness + .3963377774 * a + .2158037573 * b);
            double m = cube(lightness - .1055613458 * a - .0638541728 * b);
            double s = cube(lightness - .0894841775 * a - 1.291485548 * b);
            double red = 4.0767416621 * l - 3.3077115913 * m + .2309699292 * s;
            double green = -1.2684380046 * l + 2.6097574011 * m - .3413193965 * s;
            double blue = -.0041960863 * l - .7034186147 * m + 1.707614701 * s;
            if (chroma == 0 || (inRange(red) && inRange(green) && inRange(blue))) {
                return 0xFF000000 | toByte(red) << 16 | toByte(green) << 8 | toByte(blue);
            }
        }
    }

    private static double cube(double x) {
        return x * x * x;
    }

    private static boolean inRange(double linear) {
        return linear >= -1e-4 && linear <= 1.0001;
    }

    private static double toLinear(int value) {
        double c = value / 255.0;
        return c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4);
    }

    private static int toByte(double linear) {
        double c = Math.max(0, Math.min(1, linear));
        return (int) Math.round(255 * (c <= .0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1 / 2.4) - .055));
    }
}
