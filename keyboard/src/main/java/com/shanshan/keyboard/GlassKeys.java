package com.shanshan.keyboard;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws a {@link Reflection} on the ground of a keyboard, and the keys on it, which are frosted glass that
 * bends what is under it.
 */
final class GlassKeys {
    /** What the keys look like without the GPU, which has the shaders. */
    private static final int PLAIN_KEY = 0x24FFFFFF, PLAIN_GROUND = 0x40000000, EDGE = 0x24FFFFFF, PLAIN_BRIGHT = 0xFFBBBBBB;
    /** The way that light is bent changes slowly across a key, so fewer pixels are enough. */
    private static final float SHAPE_SCALE = .5f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF all = new RectF(), block = new RectF();
    private final List<RectF> drawn = new ArrayList<>();
    /** The light glides from one to the other. Null at first. */
    private Light before, now;
    /** How far it is, from 0 to 1. */
    private float way = 1;
    private Bitmap shape;
    private int shapes;
    private float unit = 1, radius;
    private Material material;

    /** A copy of a {@link Reflection}. It never changes, because the GPU may still be drawing it. */
    static final class Light {
        final int[] streakPixels, glowPixels;
        final Bitmap streaks, glow;

        Light(int[] streakPixels, int[] glowPixels) {
            this.streakPixels = streakPixels;
            this.glowPixels = glowPixels;
            streaks = Bitmap.createBitmap(streakPixels, Reflection.WIDTH, streakPixels.length / Reflection.WIDTH, Bitmap.Config.ARGB_8888);
            glow = Bitmap.createBitmap(glowPixels, Reflection.GLOW_WIDTH, Reflection.GLOW_HEIGHT, Bitmap.Config.ARGB_8888);
        }

        /** As the shaders mix them, see {@link Material#COMMON}. */
        static Light between(Light from, Light to, float share) {
            return new Light(mix(from.streakPixels, to.streakPixels, share), mix(from.glowPixels, to.glowPixels, share));
        }
    }

    /**
     * Changes the light. It has to be the first one or as large as the last one, or it can't glide.
     *
     * @param next  see {@link #light}
     * @param glide whether the light goes there little by little, with {@link #glide}. Working out a reflection for every
     *              picture of the screen would take too long, but the GPU can mix two of them.
     */
    void show(Light next, boolean glide) {
        if (next == null) {
            return;
        }
        boolean canGlide = glide && now != null && now.streakPixels.length == next.streakPixels.length;
        // From what can be seen now, which may be between two reflections
        before = !canGlide ? next : way < 1 ? Light.between(before, now, way) : now;
        now = next;
        way = canGlide ? 0 : 1;
    }

    /** What the reflection looks like now, or null if it has no place yet. */
    static Light light(Reflection reflection) {
        return reflection.getHeight() == 0 ? null : new Light(reflection.streaks.clone(), reflection.glow.clone());
    }

    /** @param way from 0 for the light before the last one to 1 for the last one */
    void glide(float way) {
        this.way = way;
    }

    private static int[] mix(int[] from, int[] to, float share) {
        int[] mixed = new int[from.length];
        for (int i = 0; i < mixed.length; i++) {
            mixed[i] = mix(from[i], to[i], share);
        }
        return mixed;
    }

    private static int mix(int from, int to, float share) {
        int color = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int a = from >> shift & 0xFF, b = to >> shift & 0xFF;
            color = color << 8 | (int) (Math.sqrt(a * a + (b * b - a * a) * share) + .5);
        }
        return color;
    }

    /**
     * Places the keys.
     *
     * @param unit   a hundredth of the narrow side of the keyboard
     * @param radius of the keys' corners
     */
    void place(int width, int height, List<RectF> keys, float unit, float radius) {
        all.set(0, 0, width, height);
        block.setEmpty();
        for (RectF key : keys) {
            block.union(key);
        }
        boolean same = keys.size() == drawn.size() && this.unit == unit;
        for (int i = 0; same && i < drawn.size(); i++) {
            RectF key = keys.get(i), before = drawn.get(i);
            // Keys that only moved together keep their shape. The keyboard moves with every step of a zoom.
            same = Math.abs(key.left - block.left - before.left) < .5f && Math.abs(key.top - block.top - before.top) < .5f
                    && Math.abs(key.right - block.left - before.right) < .5f
                    && Math.abs(key.bottom - block.top - before.bottom) < .5f;
        }
        this.unit = unit;
        this.radius = radius;
        if (same || keys.isEmpty()) {
            return;
        }
        drawn.clear();
        for (RectF key : keys) {
            RectF place = new RectF(key);
            place.offset(-block.left, -block.top);
            drawn.add(place);
        }
        // It takes a while, and there can be more changes before the keys are drawn: a keyboard that opens gets its page, its bar
        // and its size one after the other
        shape = null;
    }

    /** Has to be drawn before the keys. */
    void drawGround(Canvas canvas) {
        if (now == null) {
            return;
        }
        if (hasShaders(canvas)) {
            if (shape == null && !drawn.isEmpty()) {
                renderShape();
                shapes++;
            }
            material.update();
            canvas.drawRect(all, material.ground());
        } else {
            paint.setColor(PLAIN_GROUND);
            canvas.drawBitmap(now.streaks, null, all, null);
            canvas.drawRect(all, paint);
        }
    }

    /** @param strength less than 1 for keys that matter less */
    void drawKey(Canvas canvas, RectF bounds, float strength) {
        if (now != null && shape != null && hasShaders(canvas)) {
            canvas.drawRoundRect(bounds, radius, radius, material.key(strength));
            return;
        }
        paint.setColor((int) ((PLAIN_KEY >>> 24) * strength) << 24 | PLAIN_KEY & 0xFFFFFF);
        canvas.drawRoundRect(bounds, radius, radius, paint);
        drawEdge(canvas, bounds, radius);
    }

    private void drawEdge(Canvas canvas, RectF bounds, float radius) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, .22f * unit));
        paint.setColor(EDGE);
        canvas.drawRoundRect(bounds, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    /** The color of a key that is held down: the light at its place, bright enough for dark text. */
    int bright(RectF key) {
        if (now == null) {
            return PLAIN_BRIGHT;
        }
        int width = Reflection.GLOW_WIDTH, height = Reflection.GLOW_HEIGHT;
        int x = Math.max(0, Math.min(width - 1, (int) (key.centerX() / Math.max(1, all.width()) * width)));
        int y = Math.max(0, Math.min(height - 1, (int) (key.centerY() / Math.max(1, all.height()) * height)));
        int color = mix(before.glowPixels[y * width + x], now.glowPixels[y * width + x], way);
        int bright = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            bright = bright << 8 | 255 - (255 - (color >> shift & 0xFF)) * 2 / 5;
        }
        return bright;
    }

    /** Shaders only work on the GPU. */
    private boolean hasShaders(Canvas canvas) {
        if (!canvas.isHardwareAccelerated()) {
            return false;
        }
        if (material == null) {
            material = new Material();
        }
        return true;
    }

    /**
     * Stores for every pixel of a key how strongly its edge shines (blue) and where its light comes from: across (red),
     * and down (green).
     */
    private void renderShape() {
        int width = Math.max(1, (int) Math.ceil(block.width() * SHAPE_SCALE));
        int height = Math.max(1, (int) Math.ceil(block.height() * SHAPE_SCALE));
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, 0xFF808000);
        for (int i = 0; i < drawn.size(); i++) {
            RectF key = drawn.get(i);
            // No two neighbors lie quite the same
            float tilt = (i * .618f % 1 - .5f) * 3;
            int right = Math.min(width, (int) Math.ceil(key.right * SHAPE_SCALE) + 1);
            int bottom = Math.min(height, (int) Math.ceil(key.bottom * SHAPE_SCALE) + 1);
            for (int y = Math.max(0, (int) (key.top * SHAPE_SCALE) - 1); y < bottom; y++) {
                for (int x = Math.max(0, (int) (key.left * SHAPE_SCALE) - 1); x < right; x++) {
                    pixels[y * width + x] = shapeAt((x + .5f) / SHAPE_SCALE - key.centerX(),
                            (y + .5f) / SHAPE_SCALE - key.centerY(), key.width() / 2, key.height() / 2, tilt);
                }
            }
        }
        shape = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }

    /** All in pixels, from the middle of a key. */
    private int shapeAt(float x, float y, float halfWidth, float halfHeight, float tilt) {
        float overX = Math.abs(x) - halfWidth + radius, overY = Math.abs(y) - halfHeight + radius;
        float outX = Math.max(overX, 0), outY = Math.max(overY, 0), corner = (float) Math.hypot(outX, outY);
        float inside = (radius - corner - Math.min(Math.max(overX, overY), 0)) / unit;
        // The direction towards the nearest edge
        float edgeX = corner > 0 ? outX / corner : overX > overY ? 1 : 0, edgeY = corner > 0 ? outY / corner : overX > overY ? 0 : 1;
        edgeX *= Math.signum(x);
        edgeY *= Math.signum(y);

        float bend = 1 - smooth(inside / 1.9f), rim = 1 - smooth(inside / .38f);
        float up = Math.max(0, -edgeY), down = Math.max(0, edgeY);
        float fromX = edgeX * bend * bend * 10 - .15f * x / unit, fromY = edgeY * bend * bend * 10 - .15f * y / unit;
        float shine = rim * (.3f + 1.5f * up + .55f * down) + bend * down * .28f;
        return shape(.5f + fromX / Material.LONGEST / 2, .5f + fromY / Material.LONGEST / 2, shine / Material.STRONGEST);
    }

    private static int shape(float red, float green, float blue) {
        return 0xFF000000 | toByte(red) << 16 | toByte(green) << 8 | toByte(blue);
    }

    private static float smooth(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static int toByte(float share) {
        return Math.max(0, Math.min(255, Math.round(share * 255)));
    }

    private final class Material {
        /** What the shape's colors stand for: units, and a share of the glow. */
        static final float LONGEST = 14, STRONGEST = 2.2f;

        /** Light adds up in linear values. A square root is close enough to sRGB, and cheap. */
        private static final String COMMON = "uniform shader streaks; uniform shader glow; uniform float unit;"
                + "uniform shader streaksBefore; uniform shader glowBefore; uniform float way;"
                + "float3 light(float4 c) { return c.rgb * c.rgb; }"
                + "float3 streaksAt(float2 p) { return mix(light(streaksBefore.eval(p)), light(streaks.eval(p)), way); }"
                + "float3 glowAt(float2 p) { return mix(light(glowBefore.eval(p)), light(glow.eval(p)), way); }"
                + "half4 show(float3 c) { return half4(half3(sqrt(clamp(c, 0.0, 1.0))), 1.0); }";

        /** The ground is rough and swallows some light. */
        private static final String GROUND = COMMON
                + "float random(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }"
                + "float grain(float2 p) { float2 i = floor(p), f = fract(p); f = f * f * (3.0 - 2.0 * f);"
                + "  return mix(mix(random(i), random(i + float2(1, 0)), f.x), mix(random(i + float2(0, 1)), random(i + float2(1, 1)), f.x), f.y); }"
                + "half4 main(float2 p) {"
                + "  return show(streaksAt(p) * 0.78 * (0.84 + 0.32 * grain(p / unit * 2.6))); }";

        private static final String KEY = COMMON + "uniform shader shape; uniform float strength; uniform float2 reach;";

        private static final String GLASS = KEY
                + "half4 main(float2 p) {"
                + "  float4 s = shape.eval(p);"
                + "  float2 from = p + (s.xy - 0.5) * reach.x;"
                + "  float3 c = mix(streaksAt(from), glowAt(from), 0.62) * strength;"
                + "  return show(c + glowAt(p) * s.z * reach.y + 0.008); }";

        private final RuntimeShader ground = new RuntimeShader(GROUND), key = new RuntimeShader(GLASS);
        private final Paint groundPaint = new Paint(Paint.ANTI_ALIAS_FLAG), keyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int shownShape = -1;

        void update() {
            for (RuntimeShader shader : new RuntimeShader[] {ground, key}) {
                shader.setInputShader("streaks", fit(now.streaks));
                shader.setInputShader("glow", fit(now.glow));
                shader.setInputShader("streaksBefore", fit(before.streaks));
                shader.setInputShader("glowBefore", fit(before.glow));
                shader.setFloatUniform("unit", unit);
                shader.setFloatUniform("way", way);
            }
            if (shownShape != shapes) {
                shownShape = shapes;
                key.setFloatUniform("reach", 2 * LONGEST * unit, STRONGEST);
            }
            if (shape == null) {
                return;
            }
            BitmapShader shapeShader = shader(shape);
            Matrix matrix = new Matrix();
            matrix.setScale(1 / SHAPE_SCALE, 1 / SHAPE_SCALE);
            matrix.postTranslate(block.left, block.top);
            shapeShader.setLocalMatrix(matrix);
            // Numbers, not colors: the screen's color space must not change them
            key.setInputBuffer("shape", shapeShader);
        }

        private BitmapShader shader(Bitmap bitmap) {
            BitmapShader shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            return shader;
        }

        /** Enlarged to the whole keyboard. */
        private BitmapShader fit(Bitmap bitmap) {
            BitmapShader shader = shader(bitmap);
            Matrix matrix = new Matrix();
            matrix.setScale(all.width() / bitmap.getWidth(), all.height() / bitmap.getHeight());
            shader.setLocalMatrix(matrix);
            return shader;
        }

        Paint ground() {
            groundPaint.setShader(ground);
            return groundPaint;
        }

        Paint key(float strength) {
            key.setFloatUniform("strength", strength);
            keyPaint.setShader(key);
            return keyPaint;
        }
    }
}
