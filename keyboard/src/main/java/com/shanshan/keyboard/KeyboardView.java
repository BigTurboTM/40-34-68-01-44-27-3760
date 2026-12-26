package com.shanshan.keyboard;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The keyboard: draws the keys, and turns touches into keys, symbols and words. It gives them to a {@link KeyReceiver}.
 * docs/behavior.md describes what it does, for projects that can't use this code. Change both together.
 */
@SuppressLint("ViewConstructor")
public final class KeyboardView extends View {
    /** The height of a row, for letters 9.2 mm tall on a phone that is 69 mm wide. */
    private static final float ROW_HEIGHT = 13.36f;
    /** The height of the bar with suggestions, next to a row of letters. */
    private static final float BAR_HEIGHT = .75f;
    private static final float MARGIN = 1.8f, GAP = 1;
    /**
     * From the last row to where the system's strip or its swipe up begins. Thumbs reach the space bar there without losing the
     * grip on the phone.
     */
    public static final float LIFT = 10;
    /** Only screens that are at least this much taller than wide have that lift. */
    private static final float TALL = 1.5f;
    /** How much of the screen the keys take at most, for screens that are wider than tall. */
    private static final float MAX_SCREEN_SHARE = .5f;

    private static final int REPEAT_DELAY_MS = 400;
    private static final int REPEAT_INTERVAL_MS = 40;
    /** A finger that rests on a letter this long without moving down holds the letter. */
    private static final int HOLD_MS = 200;
    /** A finger that rests below the keys this long holds the phone and doesn't type. */
    private static final int GRIP_MS = 400;
    /** How long a letter stays down that was typed as the finger lifted. Games look for keys once per frame. */
    private static final int SHORTEST_PRESS_MS = 40;
    /**
     * How far a swipe goes for the symbol, as a share of the key's height, and up for the word on the space bar. Thumbs roll
     * a millimeter or two while they tap. A word by mistake costs more than a symbol.
     */
    private static final float SWIPE_SHARE = .42f, WORD_SWIPE_SHARE = .55f;
    /** A finger that moved this share of the key's height up or down doesn't rest anymore. */
    private static final float LEFT_SHARE = .2f;
    /** The first part of the way does nothing yet. */
    private static final float SWIPE_START = .25f;
    /** A swipe that was far enough stays one until it is back here, because fingers slip a little as they lift. */
    private static final float SWIPE_UNDONE = .5f;
    /** Touches in this share of the bar, at its lower edge, are for the letters below. */
    private static final float BAR_SHARE_OF_LETTERS = .25f;

    private static final class Slot {
        final Key key;
        final RectF bounds;
        /** How it is drawn this time, see {@link Motion}. */
        float lit, grown, away;

        /** Keys with more of it are in front of the others. */
        float height() {
            return lit + Math.abs(grown) + Math.abs(away) / bounds.height();
        }

        /** It looks like any key that nobody touches. */
        boolean isStill() {
            return lit == 0 && grown == 0 && away == 0;
        }

        Slot(Key key, RectF bounds) {
            this.key = key;
            this.bounds = bounds;
        }
    }

    /** A finger on a key. */
    private static final class Finger {
        /** The key it landed on, and the letter it is probably for. */
        final Key nearest, likely;
        /** The likely one, unless this becomes a symbol. */
        Key key;
        final float startX, startY;
        /**
         * It landed below the last row, where thumbs land that reach low, but also swipes to leave the app and fingers that
         * hold the phone. So it only types when it lifts soon and near its start.
         */
        final boolean below;
        /** The letter isn't typed yet, because this can become a swipe. */
        boolean waiting;
        /** The word that a swipe up takes instead, or null. */
        Suggestions.Suggestion word;
        /** How far the swipe is, from 0 to 1 for the symbol or the word. */
        float swipe;
        /** The swipe is far enough. */
        boolean enough;
        /** How far down the finger is from where it landed, as a share of the key's height, on a key that can be swiped. */
        float way;
        /** The finger doesn't rest, so it doesn't hold the key. It may be about to leave the app. */
        boolean left;
        /** What the receiver got, or null. */
        Key typed;
        /** Holds the letter or repeats the key. */
        Runnable later;

        Finger(Key nearest, Key likely, float x, float y, boolean below) {
            this.nearest = nearest;
            this.likely = likely;
            key = likely;
            this.below = below;
            startX = x;
            startY = y;
        }
    }

    /** In units, like all sizes here. */
    private static final float CHARACTER_TEXT = 5.2f, NAME_TEXT = 3f, SYMBOL_TEXT = 3f, SUGGESTION_TEXT = 4f, KEY_RADIUS = 2.1f;
    private static final float SUGGESTION_OPACITY = .8f, DIVIDER_OPACITY = .2f;
    /** The arrow over the word on the space bar. */
    private static final float ARROW_WIDTH = 2.2f, ARROW_HEIGHT = .9f, ARROW_LINE = .3f;
    private static final float GLOBE_RADIUS = 2;
    /** The place of the microphone at the end of the bar, and the light behind it while it listens. */
    private static final float MICROPHONE_WIDTH = 15, MICROPHONE_LIGHT_WIDTH = 11, MICROPHONE_LIGHT_HEIGHT = 8;
    /** The bars that move with the voice: how many there are on each side of the middle one, and how far apart. */
    private static final int WAVE_BARS = 4;
    private static final float WAVE_STEP = 1.5f, WAVE_LINE = .7f, WAVE_LOW = 1, WAVE_HIGH = 6;
    /** How long the wave takes for most of the way to another loudness, and the loudness that can't be seen. */
    private static final float WAVE_MS = 70, STILL = .01f;
    /** How much larger a key gets that is held down, and how far words and letters move as they come in. */
    private static final float GROWTH = .07f, WORD_RISE = 1.4f, PAGE_RISE = 2.4f, TAKEN_RISE = 12;
    /** How much larger the symbol or word gets once the swipe is far enough. */
    private static final float ENOUGH_GROWTH = .3f;
    /** A key that is pulled takes the ones around it along, by this share and up to this many units away. */
    private static final float DRAG = .28f, DRAG_REACH = 14;
    /** New suggestions can be read at once, because they change with every letter. */
    private static final float NEW_WORD_OPACITY = .45f;
    /** Keys with a name instead of a character are a little darker. */
    private static final float KEY = 1.05f, NAMED_KEY = .85f;

    /** The size of a picture for {@link #setPicture}. */
    public static final int PICTURE_WIDTH = Reflection.SOURCE_WIDTH, PICTURE_HEIGHT = Reflection.SOURCE_HEIGHT;
    /** How long the light takes to change its colors with the app. */
    private static final int NEW_TINT_MS = 500;

    private final KeyReceiver receiver;
    private Tint tint = Tint.NONE;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Motion motion = new Motion(ValueAnimator.areAnimatorsEnabled(), Suggestions.MAX + 1);
    /** The keys that were there before the last change between letters and symbols, and stayed. */
    private final Set<Key> stayed = new HashSet<>();
    private final KeyTap keyTap;
    /** The system doesn't take less than this for a swipe. */
    private final int touchSlop;
    private boolean vibrate = true, swipeForSymbols = true;
    private float lift = LIFT;
    /** Null if every touch is for the nearest key. */
    private Aim aim;

    /** Null if there are none. */
    private Suggestions suggestions;
    private final List<RectF> suggestionBounds = new ArrayList<>();
    /** The suggestion that a finger is on, or null. */
    private Suggestions.Suggestion touched;
    private int touchedBy;
    private float touchedX, touchedY;

    private Pages pages = Pages.text(false);
    private List<List<Pages.Cell>> page = pages.first;
    private final List<Slot> slots = new ArrayList<>();
    /** The places of the slots. */
    private final List<RectF> keyBounds = new ArrayList<>();
    /** The bar with suggestions, or empty. */
    private final RectF barBounds = new RectF();
    /** Next to the bar, or empty. */
    private final RectF microphoneBounds = new RectF();
    /** Null if there is none. */
    private Microphone microphone;
    /** The loudness that is shown, which follows the real one smoothly, and when that was. */
    private float loudness;
    private long loudnessTime;
    private final GlassKeys glass = new GlassKeys();
    /** Guards itself, because pictures come on another thread. */
    private final Reflection light = new Reflection();
    /** The light comes from {@link #setPicture} and not from the tint. */
    private volatile boolean hasPicture;
    /** The light is on its way to the last picture since then, and takes this long. */
    private long glideStart;
    private int glideMs = 1;

    private final SparseArray<Finger> fingers = new SparseArray<>();
    /** A key whose finger is gone already, or null. */
    private Key lingering;
    private final Runnable letGo = this::letGo;

    public KeyboardView(Context context, KeyReceiver receiver) {
        super(context);
        this.receiver = receiver;
        keyTap = new KeyTap(context);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(getResources().getFont(R.font.inter_medium));
        line.setStyle(Paint.Style.STROKE);
        light.follow(tint.picture(), 1);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            // Motion that looks slow makes the whole phone seem slow. It only counts while something moves.
            setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_HIGH);
        }
    }

    /** Letters show a symbol that a swipe down types. Without it, they are typed as the finger lands. */
    public void setSwipeForSymbols(boolean swipe) {
        swipeForSymbols = swipe;
        invalidate();
    }

    /** Decides between letters where a touch isn't clear. Null for the nearest key, always. */
    public void setAim(Aim aim) {
        this.aim = aim;
        placeAim();
    }

    private void placeAim() {
        if (aim == null) {
            return;
        }
        Map<Key, RectF> letters = new HashMap<>();
        for (Slot slot : slots) {
            if (slot.key.isLetter()) {
                letters.put(slot.key, slot.bounds);
            }
        }
        aim.place(getWidth() > getResources().getDisplayMetrics().heightPixels, unit(), letters);
    }

    /** A light vibration for every key. */
    public void setVibrate(boolean vibrate) {
        this.vibrate = vibrate;
    }

    /** How far the last row is above the padding on a tall screen, in units. The padding is for the system. */
    public void setLift(float units) {
        if (units != lift) {
            lift = units;
            requestLayout();
            arrange();
        }
    }

    public void setTint(Tint tint) {
        if (tint.equals(this.tint)) {
            return;
        }
        this.tint = tint;
        synchronized (light) {
            if (!hasPicture) {
                light.follow(tint.picture(), 1);
                light.render();
                show(GlassKeys.light(light), NEW_TINT_MS);
            }
        }
    }

    /** Goes back to the colors of the tint. */
    public void clearPicture() {
        synchronized (light) {
            if (hasPicture) {
                hasPicture = false;
                light.follow(tint.picture(), 1);
                light.render();
                show(GlassKeys.light(light), NEW_TINT_MS);
            }
        }
    }

    /**
     * Lights the keys with what is above them. Can be called on any thread, and works the light out on that one.
     *
     * @param picture opaque ARGB, {@link #PICTURE_WIDTH} by {@link #PICTURE_HEIGHT}
     * @param ms      how long the light takes to get there: the time until the next picture, so that it never stops
     */
    public void setPicture(int[] picture, int ms) {
        synchronized (light) {
            boolean first = !hasPicture;
            hasPicture = true;
            if (light.follow(picture, 1) || first) {
                light.render();
                GlassKeys.Light next = GlassKeys.light(light);
                handler.post(() -> {
                    // Unless the picture was cleared in the meantime
                    if (hasPicture) {
                        show(next, first ? NEW_TINT_MS : ms);
                    }
                });
            }
        }
    }

    /** It doesn't glide while nobody sees it. */
    private void show(GlassKeys.Light next, int ms) {
        glass.show(next, isShown() && ValueAnimator.areAnimatorsEnabled());
        glideStart = SystemClock.uptimeMillis();
        glideMs = ms;
        invalidate();
    }

    /** Shows the keys for a text field, starting with the first page. */
    public void setPages(Pages pages) {
        releaseAll();
        this.pages = pages;
        page = pages.first;
        stayed.clear();
        requestLayout();
        arrange();
    }

    /** @param suggestions null for a keyboard without the bar */
    public void setSuggestions(Suggestions suggestions) {
        if (suggestions == this.suggestions) {
            return;
        }
        touched = null;
        this.suggestions = suggestions;
        requestLayout();
        arrange();
    }

    /** @param microphone null for a bar without the button. It is only there together with suggestions. */
    public void setMicrophone(Microphone microphone) {
        if (microphone != this.microphone) {
            this.microphone = microphone;
            arrange();
        }
    }

    /** Call it when there are other suggestions. They always have the same places. */
    public void showSuggestions() {
        suggestionBounds.clear();
        if (!barBounds.isEmpty() && suggestions.notice() == null) {
            float width = barBounds.width() / Suggestions.MAX;
            for (int i = 0; i < suggestions.all().size(); i++) {
                float left = barBounds.left + i * width;
                suggestionBounds.add(new RectF(left, barBounds.top, left + width, barBounds.bottom));
            }
        }
        invalidate();
    }

    /** The suggestion that this place in the bar belongs to, or -1. */
    private int suggestionAt(float x) {
        int at = (int) ((x - barBounds.left) / barBounds.width() * Suggestions.MAX);
        return at < suggestionBounds.size() ? at : -1;
    }

    /** Where a suggestion is, or null if it isn't shown. */
    RectF boundsOfSuggestion(String label) {
        for (int i = 0; i < suggestionBounds.size(); i++) {
            if (suggestions.all().get(i).label.equals(label)) {
                return suggestionBounds.get(i);
            }
        }
        return null;
    }

    /** Empty if it isn't shown. */
    RectF boundsOfMicrophone() {
        return microphoneBounds;
    }

    /** Where a key is, or null if it isn't shown. */
    public RectF boundsOf(Key key) {
        for (Slot slot : slots) {
            if (slot.key == key) {
                return slot.bounds;
            }
        }
        return null;
    }

    /** The word on the space bar, or null. */
    private Suggestions.Suggestion sureWord() {
        for (int i = 0; i < fingers.size(); i++) {
            if (fingers.valueAt(i).word != null) {
                // It stays under the finger
                return fingers.valueAt(i).word;
            }
        }
        return suggestions == null ? null : suggestions.sure();
    }

    // Places

    /** One hundredth of the narrow side of the screen, so that everything scales with it. */
    private float unit(int width) {
        return Math.min(width, getResources().getDisplayMetrics().heightPixels) / 100f;
    }

    private float unit() {
        return unit(getWidth());
    }

    /** The heights of all rows together, next to a row of letters. */
    private float rows() {
        return page.size() + (suggestions != null ? BAR_HEIGHT : 0);
    }

    private float gaps() {
        return GAP * (page.size() - (suggestions != null ? 0 : 1));
    }

    /** From the last row to the lower edge, in pixels. */
    private float roomBelow(int width) {
        boolean isTall = getResources().getDisplayMetrics().heightPixels >= TALL * width;
        return getPaddingBottom() + (isTall ? Math.max(MARGIN, lift) : MARGIN) * unit(width);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float wanted = (rows() * ROW_HEIGHT + gaps() + MARGIN) * unit(width);
        float most = MAX_SCREEN_SHARE * getResources().getDisplayMetrics().heightPixels;
        int height = Math.round(Math.min(wanted, most) + roomBelow(width)) + getPaddingTop();
        setMeasuredDimension(width, resolveSize(height, heightSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        arrange();
    }

    @Override
    public void setPadding(int left, int top, int right, int bottom) {
        super.setPadding(left, top, right, bottom);
        arrange();
    }

    private void arrange() {
        slots.clear();
        keyBounds.clear();
        barBounds.setEmpty();
        microphoneBounds.setEmpty();
        float u = unit(), gap = GAP * u;
        float left = getPaddingLeft() + MARGIN * u, right = getWidth() - getPaddingRight() - MARGIN * u;
        float top = getPaddingTop() + MARGIN * u, bottom = getHeight() - roomBelow(getWidth());
        float height = (bottom - top - gaps() * u) / rows();
        if (right <= left || height <= 0) {
            return;
        }
        if (suggestions != null) {
            barBounds.set(left, top, right, top + BAR_HEIGHT * height);
            if (microphone != null) {
                barBounds.right -= MICROPHONE_WIDTH * u;
                microphoneBounds.set(barBounds.right, barBounds.top, right, barBounds.bottom);
            }
            top = barBounds.bottom + gap;
        }
        for (List<Pages.Cell> row : page) {
            arrangeRow(row, left, top, right, height, gap);
            top += height + gap;
        }
        placeAim();
        glass.place(getWidth(), getHeight(), keyBounds, u, KEY_RADIUS * u);
        synchronized (light) {
            if (light.setPlace(getWidth() / u, getHeight() / u, 1, 0)) {
                light.render();
                glass.show(GlassKeys.light(light), false);
            }
        }
        // A swipe from the screen's edge would go back, and take the letter from a thumb that lands there
        setSystemGestureExclusionRects(Collections.singletonList(
                new Rect(0, (int) keyBounds.get(0).top, getWidth(), (int) Math.ceil(bottom))));
        showSuggestions();
    }

    private void arrangeRow(List<Pages.Cell> row, float left, float top, float right, float height, float gap) {
        float weights = 0;
        for (Pages.Cell cell : row) {
            weights += cell.weight;
        }
        float perWeight = (right - left - gap * (row.size() - 1)) / weights;
        for (Pages.Cell cell : row) {
            float width = perWeight * cell.weight;
            if (cell.key != null) {
                addSlot(cell.key, new RectF(left, top, left + width, top + height));
            }
            left += width + gap;
        }
    }

    private void addSlot(Key key, RectF bounds) {
        slots.add(new Slot(key, bounds));
        keyBounds.add(bounds);
    }

    // Drawing

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float glide = Math.min(1, (float) (now - glideStart) / glideMs);
        glass.glide(glide);
        canvas.drawColor(tint.panel);
        glass.drawGround(canvas);
        drawKeys(canvas, now);
        drawSuggestions(canvas, now);
        boolean isWaving = drawMicrophone(canvas, now);
        if (motion.isMoving(now) || glide < 1 || isWaving) {
            postInvalidateOnAnimation();
        }
    }

    private void drawKeys(Canvas canvas, long now) {
        float u = unit();
        for (Slot slot : slots) {
            Finger finger = waitingOn(slot.key);
            if (finger != null) {
                motion.pull(slot.key, finger.way, finger.word != null, finger.swipe, finger.enough, now);
            } else {
                motion.endPull(slot.key, now);
            }
        }
        List<Slot> pulled = new ArrayList<>();
        for (Slot slot : slots) {
            if (motion.way(slot.key, now) != 0) {
                pulled.add(slot);
            }
        }
        for (Slot slot : slots) {
            slot.lit = motion.lit(slot.key, isActive(slot.key), now);
            slot.grown = motion.grown(slot.key, now);
            slot.away = awayBy(slot, pulled, u, now);
            if (slot.isStill()) {
                glass.drawKey(canvas, slot.bounds, slot.key.isNamed() ? NAMED_KEY : KEY);
            }
        }
        Suggestions.Suggestion sure = sureWord();
        if (sure == null) {
            motion.noWord(Suggestions.MAX);
        }
        // Over the others, because they are a little larger or not at their place
        List<Slot> order = new ArrayList<>(slots);
        Collections.sort(order, (a, b) -> Float.compare(a.height(), b.height()));
        boolean shift = receiver.isShiftActive();
        float page = motion.page(now);
        for (Slot slot : order) {
            float lit = slot.lit;
            float shown = stayed.contains(slot.key) ? 1 : page;
            canvas.save();
            if (!slot.isStill()) {
                float size = 1 + GROWTH * slot.grown;
                canvas.translate(0, slot.away);
                canvas.scale(size, size, slot.bounds.centerX(), slot.bounds.centerY());
                if (lit < 1) {
                    glass.drawKey(canvas, slot.bounds, slot.key.isNamed() ? NAMED_KEY : KEY);
                }
            }
            if (lit > 0) {
                fill.setColor(fade(glass.bright(slot.bounds), lit));
                canvas.drawRoundRect(slot.bounds, KEY_RADIUS * u, KEY_RADIUS * u, fill);
            }
            canvas.translate(0, (1 - shown) * PAGE_RISE * u);
            Key symbol = symbolOf(slot.key);
            String label = labelOf(slot.key, shift);
            // Changes while the key is neither light nor dark, so that it can always be read
            float darkInk = Math.max(0, Math.min(1, (lit - .35f) / .2f));
            int ink = fade(Tint.mix(Tint.INK, Tint.INK_ON_WHITE, darkInk), shown);
            if (symbol != null) {
                drawWithSymbol(canvas, label, symbol.label, slot.bounds, ink,
                        fade(Tint.mix(tint.soft, Tint.INK_ON_WHITE, darkInk), shown), motion.swipe(slot.key, now),
                        motion.enough(slot.key, now), u);
            } else if (slot.key == Key.SPACE && sure != null) {
                drawSureWord(canvas, sure.label, slot.bounds, ink, fade(Tint.mix(tint.soft, Tint.INK_ON_WHITE, darkInk),
                        shown * newWordOpacity(motion.word(Suggestions.MAX, sure.label, now))),
                        motion.swipe(slot.key, now), motion.enough(slot.key, now), u);
            } else if (slot.key == Key.SWITCH) {
                drawGlobe(canvas, slot.bounds, ink, u);
            } else {
                drawLabel(canvas, label, slot.bounds, ink, (slot.key.isNamed() ? NAME_TEXT : CHARACTER_TEXT) * u);
            }
            canvas.restore();
        }

        Motion.Taken taken = motion.taken(now);
        if (taken != null) {
            // Up to where no thumb is in front of it
            float way = motion.wayOf(taken, now), y = taken.y - TAKEN_RISE * way * u;
            RectF place = new RectF(taken.x - getWidth() / 2f, y, taken.x + getWidth() / 2f, y);
            drawLabel(canvas, taken.label, place, fade(Tint.INK, motion.opacityOf(taken, now)),
                    (taken.isWord ? SUGGESTION_TEXT : CHARACTER_TEXT) * (1 + ENOUGH_GROWTH) * u);
        }
    }

    private void drawSuggestions(Canvas canvas, long now) {
        float u = unit();
        for (int i = suggestionBounds.size(); i < Suggestions.MAX; i++) {
            motion.noWord(i);
        }
        if (barBounds.isEmpty()) {
            return;
        }
        // Only text, so that it stays in the background until it is wanted
        for (int i = 0; i < suggestionBounds.size(); i++) {
            RectF bounds = suggestionBounds.get(i);
            Suggestions.Suggestion suggestion = suggestions.all().get(i);
            if (i > 0) {
                fill.setColor(fade(tint.soft, DIVIDER_OPACITY));
                canvas.drawRect(bounds.left - .1f * u, bounds.top + .25f * bounds.height(), bounds.left + .1f * u,
                        bounds.bottom - .25f * bounds.height(), fill);
            }
            boolean active = suggestion.isSame(touched) || suggestions.isWaiting(suggestion);
            float shown = motion.word(i, suggestion.label, now);
            RectF place = new RectF(bounds);
            place.offset(0, (1 - shown) * WORD_RISE * u);
            drawLabel(canvas, suggestion.label, place, active ? Tint.INK
                    : fade(tint.soft, SUGGESTION_OPACITY * newWordOpacity(shown)), SUGGESTION_TEXT * u);
        }
        if (suggestions.notice() != null) {
            RectF place = new RectF(barBounds);
            if (microphone != null && microphone.isOn()) {
                // Beside the wave
                place.right = place.centerX();
            }
            drawLabel(canvas, suggestions.notice(), place, tint.soft, SUGGESTION_TEXT * u);
        }
    }

    /** @return whether something moves */
    private boolean drawMicrophone(Canvas canvas, long now) {
        if (microphoneBounds.isEmpty()) {
            return false;
        }
        float u = unit(), x = microphoneBounds.centerX(), y = microphoneBounds.centerY();
        boolean isOn = microphone.isOn();
        if (isOn) {
            fill.setColor(Tint.INK);
            canvas.drawRoundRect(x - MICROPHONE_LIGHT_WIDTH / 2 * u, y - MICROPHONE_LIGHT_HEIGHT / 2 * u,
                    x + MICROPHONE_LIGHT_WIDTH / 2 * u, y + MICROPHONE_LIGHT_HEIGHT / 2 * u,
                    MICROPHONE_LIGHT_HEIGHT / 2 * u, MICROPHONE_LIGHT_HEIGHT / 2 * u, fill);
        }
        int color = isOn ? Tint.INK_ON_WHITE : fade(tint.soft, SUGGESTION_OPACITY);
        fill.setColor(color);
        canvas.drawRoundRect(x - .95f * u, y - 2.75f * u, x + .95f * u, y + .6f * u, .95f * u, .95f * u, fill);
        line.setColor(color);
        line.setStrokeWidth(.45f * u);
        line.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawArc(x - 1.75f * u, y - 2.05f * u, x + 1.75f * u, y + 1.45f * u, 20, 140, false, line);
        canvas.drawLine(x, y + 1.45f * u, x, y + 2.5f * u, line);
        line.setStrokeCap(Paint.Cap.BUTT);
        return isOn ? drawWave(canvas, now) : stopWave();
    }

    private boolean stopWave() {
        loudness = 0;
        return false;
    }

    /** Louder is higher. In silence it is a row of dots that don't move. */
    private boolean drawWave(Canvas canvas, long now) {
        float target = Math.max(0, Math.min(1, microphone.loudness()));
        boolean moves = ValueAnimator.areAnimatorsEnabled();
        if (moves) {
            // It may have been still for long
            long passed = Math.min(50, now - loudnessTime);
            loudness += (target - loudness) * (1 - (float) Math.exp(-passed / WAVE_MS));
            loudness = loudness < STILL && target < STILL ? 0 : loudness;
        }
        loudnessTime = now;
        float u = unit(), x = barBounds.left + .68f * barBounds.width(), y = barBounds.centerY();
        fill.setColor(tint.soft);
        for (int i = -WAVE_BARS; i <= WAVE_BARS; i++) {
            // Two waves of different length, so that it doesn't repeat
            double wave = .5 + .5 * Math.sin(now / 90. + i * 1.7) * Math.sin(now / 310. + i * .6);
            float height = (WAVE_LOW + (WAVE_HIGH - WAVE_LOW) * loudness * (float) wave * (1 - Math.abs(i) / (WAVE_BARS + 2f))) * u;
            float left = x + (i * WAVE_STEP - WAVE_LINE / 2) * u;
            canvas.drawRoundRect(left, y - height / 2, left + WAVE_LINE * u, y + height / 2, WAVE_LINE / 2 * u,
                    WAVE_LINE / 2 * u, fill);
        }
        return moves && (loudness > 0 || target >= STILL);
    }

    /** How far down a key is from its place. */
    private float awayBy(Slot slot, List<Slot> pulled, float u, long now) {
        float away = 0;
        for (Slot other : pulled) {
            float way = motion.way(other.key, now) * other.bounds.height();
            if (other == slot) {
                return way;
            }
            float dx = Math.max(0, Math.max(slot.bounds.left - other.bounds.right, other.bounds.left - slot.bounds.right));
            float dy = Math.max(0, Math.max(slot.bounds.top - other.bounds.bottom, other.bounds.top - slot.bounds.bottom));
            away += way * DRAG * Math.max(0, 1 - (float) Math.hypot(dx, dy) / (DRAG_REACH * u));
        }
        return away;
    }

    /** What a swipe down on a key types here, or null. */
    private Key symbolOf(Key key) {
        return swipeForSymbols && pages.canSwipe(page) ? key.swiped() : null;
    }

    private String labelOf(Key key, boolean shift) {
        String label = receiver.label(key);
        return label != null ? label : shift ? key.shiftedLabel : key.label;
    }

    /** The symbol is small above the letter. A swipe pulls it down in the letter's place, as on an iPad. */
    private void drawWithSymbol(Canvas canvas, String letter, String symbol, RectF bounds, int ink, int symbolInk,
                                float swipe, float enough, float u) {
        float height = bounds.height();
        RectF place = new RectF(bounds);
        place.offset(0, (.1f + .3f * swipe) * height);
        if (swipe < 1) {
            drawLabel(canvas, letter, place, fade(ink, Math.min(1, 1 - swipe)), CHARACTER_TEXT * (1 - .4f * swipe) * u);
        }
        place.set(bounds);
        place.offset(0, -.27f * height * (1 - swipe));
        drawLabel(canvas, symbol, place, swipe > 0 ? ink : symbolInk, (SYMBOL_TEXT + (CHARACTER_TEXT - SYMBOL_TEXT) * swipe)
                * (1 + ENOUGH_GROWTH * enough) * u);
    }

    /** @param shown how far the word has come in */
    private static float newWordOpacity(float shown) {
        return NEW_WORD_OPACITY + (1 - NEW_WORD_OPACITY) * shown;
    }

    /** A swipe up takes the word, so an arrow points there. */
    private void drawSureWord(Canvas canvas, String word, RectF bounds, int ink, int quietInk, float swipe,
                              float enough, float u) {
        RectF place = new RectF(bounds);
        place.offset(0, (.1f - .4f * swipe) * bounds.height());
        drawLabel(canvas, word, place, swipe > 0 ? ink : quietInk, SUGGESTION_TEXT * (1 + ENOUGH_GROWTH * enough) * u);
        fill.setColor(fade(quietInk, Math.min(1, 1 - swipe)));
        fill.setStrokeWidth(ARROW_LINE * u);
        fill.setStrokeCap(Paint.Cap.ROUND);
        float x = bounds.centerX(), y = bounds.top + .2f * bounds.height() - swipe * bounds.height() / 4;
        canvas.drawLine(x - ARROW_WIDTH / 2 * u, y, x, y - ARROW_HEIGHT * u, fill);
        canvas.drawLine(x, y - ARROW_HEIGHT * u, x + ARROW_WIDTH / 2 * u, y, fill);
    }

    private static int fade(int color, float opacity) {
        return color & 0xFFFFFF | Math.round((color >>> 24) * opacity) << 24;
    }

    private void drawLabel(Canvas canvas, String label, RectF bounds, int color, float size) {
        text.setColor(color);
        text.setTextSize(size);
        float widest = bounds.width() * 0.92f, width = text.measureText(label);
        if (width > widest) {
            text.setTextSize(size * widest / width);
        }
        canvas.drawText(label, bounds.centerX(), bounds.centerY() - (text.ascent() + text.descent()) / 2, text);
    }

    /** For the key that changes the keyboard. */
    private void drawGlobe(Canvas canvas, RectF bounds, int color, float u) {
        float x = bounds.centerX(), y = bounds.centerY(), radius = GLOBE_RADIUS * u, narrow = .45f * radius;
        line.setColor(color);
        line.setStrokeWidth(ARROW_LINE * u);
        canvas.drawCircle(x, y, radius, line);
        canvas.drawOval(x - narrow, y - radius, x + narrow, y + radius, line);
        canvas.drawLine(x - radius, y, x + radius, y, line);
    }

    // Touch

    private void tap() {
        if (vibrate) {
            keyTap.play();
        }
    }

    private boolean isActive(Key key) {
        return receiver.isActive(key) || isTouched(key);
    }

    private boolean isTouched(Key key) {
        for (int i = 0; i < fingers.size(); i++) {
            if (fingers.valueAt(i).key == key) {
                return true;
            }
        }
        return false;
    }

    /** The finger on this key that can swipe, or null. */
    private Finger waitingOn(Key key) {
        for (int i = 0; i < fingers.size(); i++) {
            if (fingers.valueAt(i).key == key && fingers.valueAt(i).waiting) {
                return fingers.valueAt(i);
            }
        }
        return null;
    }

    /** Finds the nearest key, so that a touch in a gap still types. */
    private Key keyAt(float x, float y) {
        Key nearest = null;
        float best = Float.MAX_VALUE;
        for (Slot slot : slots) {
            float dx = Math.max(0, Math.max(slot.bounds.left - x, x - slot.bounds.right));
            float dy = Math.max(0, Math.max(slot.bounds.top - y, y - slot.bounds.bottom));
            float distance = dx * dx + dy * dy;
            if (distance < best) {
                best = distance;
                nearest = slot.key;
            }
        }
        return nearest;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int index = event.getActionIndex();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                fingerDown(event.getPointerId(index), event.getX(index), event.getY(index));
                break;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    Finger finger = fingers.get(event.getPointerId(i));
                    if (finger != null) {
                        follow(event.getPointerId(i), finger, event.getX(i), event.getY(i));
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                fingerUp(event.getPointerId(index), event.getX(index), event.getY(index));
                break;
            case MotionEvent.ACTION_CANCEL:
                typeStill(event);
                releaseAll();
                break;
        }
        invalidate();
        return true;
    }

    /**
     * The system took the touches away. It does that for a swipe to leave the app, which has moved by then. A finger in the last
     * row that hasn't moved was a tap.
     */
    private void typeStill(MotionEvent event) {
        for (int i = 0; i < event.getPointerCount(); i++) {
            Finger finger = fingers.get(event.getPointerId(i));
            if (finger != null && finger.waiting && isInLastRow(finger.key)
                    && Math.hypot(event.getX(i) - finger.startX, event.getY(i) - finger.startY) < touchSlop) {
                typeWaiting(finger);
            }
        }
    }

    private void fingerDown(int id, float x, float y) {
        // Fast typing with overlapping thumbs keeps its order
        typeWaiting();
        boolean isInBar = y < barBounds.bottom - BAR_SHARE_OF_LETTERS * barBounds.height();
        if (isInBar && microphoneBounds.contains(x, y)) {
            tap();
            microphone.toggle();
            return;
        }
        if (isInBar && barBounds.contains(x, y)) {
            int at = suggestionAt(x);
            if (at < 0 || touched != null) {
                return;
            }
            tap();
            touched = suggestions.all().get(at);
            touchedBy = id;
            touchedX = x;
            touchedY = y;
            return;
        }

        Key nearest = keyAt(x, y);
        if (nearest == null) {
            return;
        }
        // Touches below the last row stay with it, because it has no letters
        Key key = aim == null ? nearest : aim.choose(nearest, x, y);
        Finger finger = new Finger(nearest, key, x, y, y > boundsOf(key).bottom && isInLastRow(key));
        fingers.put(id, finger);
        if (finger.below) {
            finger.waiting = true;
            finger.later = () -> {
                fingers.remove(id);
                invalidate();
            };
            handler.postDelayed(finger.later, GRIP_MS);
            return;
        }
        tap();
        if (key.kind == Key.Kind.PAGE) {
            turnTo(key);
            return;
        }
        if (key == Key.SPACE) {
            finger.word = sureWord();
        }
        if (finger.word != null || symbolOf(key) != null || isInLastRow(key)) {
            finger.waiting = true;
            finger.later = () -> {
                if (finger.swipe == 0 && !finger.left) {
                    type(finger, key, REPEAT_DELAY_MS - HOLD_MS);
                }
            };
            handler.postDelayed(finger.later, HOLD_MS);
        } else {
            type(finger, key, REPEAT_DELAY_MS);
        }
    }

    /** A swipe up to leave the app can start on these keys if it starts too high for the system. */
    private boolean isInLastRow(Key key) {
        for (Pages.Cell cell : page.get(page.size() - 1)) {
            if (cell.key == key) {
                return true;
            }
        }
        return false;
    }

    /** Presses a key and keeps it down as long as the finger stays. */
    private void type(Finger finger, Key key, int repeatDelay) {
        finger.waiting = false;
        finger.word = null;
        cancelLater(finger);
        letGo();
        if (aim != null && key == finger.key && key.isLetter()) {
            aim.typed(key, finger.startX, finger.startY);
        }
        receiver.press(key);
        finger.typed = key;
        if (key.kind != Key.Kind.MODIFIER) {
            finger.later = new Runnable() {
                @Override
                public void run() {
                    receiver.repeat(key);
                    invalidate();
                    handler.postDelayed(this, REPEAT_INTERVAL_MS);
                }
            };
            handler.postDelayed(finger.later, repeatDelay);
        }
        invalidate();
    }

    /** Types the letter, or the symbol or word if the swipe got far enough. */
    private void typeWaiting(Finger finger) {
        if (finger.below) {
            tap();
            if (finger.key.kind == Key.Kind.PAGE) {
                finger.waiting = false;
                cancelLater(finger);
                turnTo(finger.key);
            } else {
                type(finger, finger.key, REPEAT_DELAY_MS);
                // It can stay to hold the phone, so it doesn't hold the key
                cancelLater(finger);
            }
            return;
        }
        RectF bounds = boundsOf(finger.key);
        if (finger.enough && finger.word != null) {
            motion.forgetSwipe(finger.key);
            choose(finger.word, bounds.centerX(), bounds.top);
            return;
        }
        Key key = finger.enough ? finger.key.swiped() : finger.key;
        if (finger.enough) {
            long now = SystemClock.uptimeMillis();
            motion.take(key.label, false, bounds.centerX(),
                    bounds.centerY() + motion.way(finger.key, now) * bounds.height(), now);
            motion.forgetSwipe(finger.key);
        }
        type(finger, key, REPEAT_DELAY_MS);
    }

    /** Something else happens now, so letters can't wait for the end of a swipe. */
    private void typeWaiting() {
        for (int i = 0; i < fingers.size(); i++) {
            if (fingers.valueAt(i).waiting) {
                // There is at most one, because every finger that lands ends the wait of the one before
                typeWaiting(fingers.valueAt(i));
            }
        }
    }

    /** @return false if the finger swiped up to leave the app, and types nothing anymore */
    private boolean follow(int id, Finger finger, float x, float y) {
        RectF bounds = boundsOf(finger.key);
        if (!finger.waiting || bounds == null) {
            return true;
        }
        if (finger.word == null && isInLastRow(finger.key) && finger.startY - y > SWIPE_SHARE * bounds.height()) {
            cancelLater(finger);
            fingers.remove(id);
            return false;
        }
        if (finger.below) {
            return true;
        }
        finger.left = Math.abs(y - finger.startY) > LEFT_SHARE * bounds.height();
        if (finger.word == null && symbolOf(finger.key) == null) {
            return true;
        }
        finger.way = (y - finger.startY) / bounds.height();
        float way = finger.word != null ? -finger.way : finger.way, swipe = 0;
        if (way > Math.abs(x - finger.startX) / bounds.height()) {
            float far = finger.word != null ? WORD_SWIPE_SHARE : SWIPE_SHARE, start = SWIPE_START * far;
            swipe = Math.max(0, Math.min(1, (way - start) / (far - start)));
        }
        finger.swipe = swipe;
        if (!finger.enough && swipe == 1) {
            finger.enough = true;
            // Nothing says which symbol is likely
            finger.key = finger.nearest;
            tap();
        } else if (swipe < SWIPE_UNDONE) {
            finger.enough = false;
            finger.key = finger.likely;
        }
        return true;
    }

    private void letGo() {
        handler.removeCallbacks(letGo);
        if (lingering != null) {
            Key key = lingering;
            lingering = null;
            receiver.release(key);
            invalidate();
        }
    }

    private void fingerUp(int id, float x, float y) {
        if (touched != null && id == touchedBy) {
            Suggestions.Suggestion suggestion = touched;
            touched = null;
            // Thumbs roll while they tap, so a swipe has to be longer than the system's smallest one
            if (Math.hypot(x - touchedX, y - touchedY) <= barBounds.height()) {
                choose(suggestion, barBounds.left + (suggestionAt(touchedX) + .5f) * barBounds.width() / Suggestions.MAX,
                        barBounds.centerY());
            } else {
                suggestions.dismiss(suggestion);
            }
            return;
        }
        Finger finger = fingers.get(id);
        if (finger == null || !follow(id, finger, x, y)) {
            return;
        }
        boolean waited = finger.waiting;
        if (waited) {
            typeWaiting(finger);
        } else if (finger.key.kind == Key.Kind.MODIFIER) {
            // The letter landed while the modifier was down
            typeWaiting();
        }
        fingers.remove(id);
        cancelLater(finger);
        if (waited) {
            lingering = finger.typed;
            handler.postDelayed(letGo, SHORTEST_PRESS_MS);
        } else if (finger.typed != null) {
            receiver.release(finger.typed);
        }
    }

    /** Puts in a suggestion, which flies off from this place. */
    private void choose(Suggestions.Suggestion suggestion, float x, float y) {
        releaseAll();
        motion.take(suggestion.label, true, x, y, SystemClock.uptimeMillis());
        suggestions.choose(suggestion);
    }

    private void cancelLater(Finger finger) {
        if (finger.later != null) {
            handler.removeCallbacks(finger.later);
        }
    }

    /** @param to the key that leads to the page */
    private void turnTo(Key to) {
        Set<Key> before = new HashSet<>();
        for (Slot slot : slots) {
            before.add(slot.key);
        }
        page = to == Key.SYMBOLS ? pages.symbols : pages.letters;
        arrange();
        stayed.clear();
        for (Slot slot : slots) {
            if (before.contains(slot.key)) {
                stayed.add(slot.key);
            }
        }
        motion.turnPage(SystemClock.uptimeMillis());
    }

    /** Lets go of every key. A touch that isn't over types nothing anymore. */
    public void releaseAll() {
        touched = null;
        for (int i = 0; i < fingers.size(); i++) {
            cancelLater(fingers.valueAt(i));
        }
        fingers.clear();
        letGo();
        receiver.releaseAll();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseAll();
        super.onDetachedFromWindow();
    }
}
