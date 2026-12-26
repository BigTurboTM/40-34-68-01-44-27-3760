package com.shanshan.keyboard;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Draws a pane of dark glass and the keys, which are lighter tiles on it with lit edges. It only draws the glass: what is seen
 * through it, and the blur, are the system's.
 */
final class Glass {
    /** A key that is held down. Bright enough for dark text on anything. */
    static final int BRIGHT = 0xE0FFFFFF;
    private static final int SMOKE = 0x0A0C10;
    /** The edge of a tile and the soft light inside of it, in units. */
    private static final float RIM = .28f, INNER = 1.3f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF place = new RectF();
    private final Matrix matrix = new Matrix();
    /** Light from above, on something that is 1 high. */
    private final LinearGradient sheen = light(.05f, 0, 0), body = light(.12f, .075f, .05f), rim = light(.52f, .13f, .28f),
            inner = light(.05f, 0, .08f);

    /** Opacities of white at the top, in the middle and at the bottom. */
    private static LinearGradient light(float top, float middle, float bottom) {
        return new LinearGradient(0, 0, 0, 1, new int[] {white(top), white(middle), white(bottom)}, null, Shader.TileMode.CLAMP);
    }

    private static int white(float opacity) {
        return Math.round(255 * opacity) << 24 | 0xFFFFFF;
    }

    /**
     * @param darkness from 0 for clear glass to 1
     * @param behind   a color to put behind the glass, or 0 if something can be seen through it
     */
    void drawPane(Canvas canvas, float width, float height, float darkness, int behind) {
        canvas.drawColor(behind != 0 ? behind : Math.round(255 * darkness) << 24 | SMOKE);
        place.set(0, 0, width, height);
        light(sheen, 1);
        canvas.drawRect(place, paint);
        paint.setShader(null);
    }

    /** @param strength less than 1 for keys that matter less */
    void drawKey(Canvas canvas, RectF bounds, float radius, float unit, float strength) {
        place.set(bounds);
        light(body, strength);
        canvas.drawRoundRect(place, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        drawEdge(canvas, bounds, radius, INNER * unit, inner, strength);
        drawEdge(canvas, bounds, radius, Math.max(1, RIM * unit), rim, strength);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
    }

    private void drawEdge(Canvas canvas, RectF bounds, float radius, float width, LinearGradient light, float strength) {
        place.set(bounds);
        light(light, strength);
        place.inset(width / 2, width / 2);
        paint.setStrokeWidth(width);
        canvas.drawRoundRect(place, radius - width / 2, radius - width / 2, paint);
    }

    /** Stretches a light over the place. */
    private void light(LinearGradient light, float strength) {
        matrix.setScale(1, place.height());
        matrix.postTranslate(0, place.top);
        light.setLocalMatrix(matrix);
        paint.setShader(light);
        paint.setAlpha(Math.min(255, Math.round(255 * strength)));
    }
}
