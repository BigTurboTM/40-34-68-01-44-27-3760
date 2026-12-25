package com.shanshan.keyboard;

/**
 * The colors around the keys: one hue, always dark enough for white text, and the light that falls on them from above.
 */
public final class Tint {
    static final int INK = 0xFFFFFFFF;
    /** Text on something white. */
    static final int INK_ON_WHITE = 0xFF0B1A2E;

    private static final double MAX_CHROMA = .085, MAX_SOFT_CHROMA = .03;
    private static final double MIN_LIGHT = .57, MAX_LIGHT = .74, MAX_LIGHT_CHROMA = .14;
    /** What the light falls into. */
    private static final int DARK = 0xFF23262D;

    /** Neutral grey, with a little blue. */
    public static final Tint NONE = new Tint(0xFF7F8592, 0xFF6B707C);

    /** The background. */
    public final int panel;
    /** For text that matters less than white text. */
    public final int soft;
    private final int main, second;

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

    /**
     * A picture for {@link Reflection#follow}: one large, soft glow at the lower edge, and a weaker one beside it that runs
     * into it. The keyboard is lit as if this were above it.
     */
    int[] picture() {
        int width = Reflection.SOURCE_WIDTH, height = Reflection.SOURCE_HEIGHT;
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float across = (x + .5f) / width, up = 1 - (y + .5f) / height;
                float strong = glow(across - .36f, .42f, up), weak = .55f * glow(across - .88f, .34f, up);
                pixels[y * width + x] = mix(mix(DARK, second, weak), main, strong);
            }
        }
        return pixels;
    }

    private static float glow(float across, float wide, float up) {
        return (float) Math.exp(-across * across / (wide * wide) - up * up / .5f);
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
