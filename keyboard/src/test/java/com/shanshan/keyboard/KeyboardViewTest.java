package com.shanshan.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** The Galaxy Z Flip 7, which has 15.64 pixels in a millimeter. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w411dp-h960dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KeyboardViewTest {
    private static final int WIDTH = 1080;
    private static final float PIXELS_PER_MM = 15.64f;

    private final List<String> log = new ArrayList<>();
    private boolean shift;
    private final KeyReceiver receiver = new KeyReceiver() {
        @Override
        public void press(Key key) {
            log.add(key.text(shift) == null ? key.name : key.text(shift));
            if (key == Key.SHIFT) {
                shift = true;
            }
        }

        @Override
        public void repeat(Key key) {
            log.add("repeat " + key);
        }

        @Override
        public void release(Key key) {
            if (key == Key.SHIFT) {
                shift = false;
            }
        }

        @Override
        public void releaseAll() {
        }

        @Override
        public boolean isShiftActive() {
            return shift;
        }

        @Override
        public boolean isActive(Key key) {
            return key == Key.SHIFT && shift;
        }
    };

    private static final class Words implements Suggestions {
        final List<Suggestion> all = new ArrayList<>();
        Suggestion chosen, dismissed;

        Words(String... labels) {
            for (String label : labels) {
                all.add(new Suggestion(label));
            }
        }

        @Override
        public List<Suggestion> all() {
            return all;
        }

        @Override
        public void choose(Suggestion suggestion) {
            chosen = suggestion;
        }

        @Override
        public void dismiss(Suggestion suggestion) {
            dismissed = suggestion;
        }
    }

    private KeyboardView view;

    @Before
    public void create() {
        view = new KeyboardView(ApplicationProvider.getApplicationContext(), receiver);
        layOut();
    }

    private void layOut() {
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        view.layout(0, 0, WIDTH, view.getMeasuredHeight());
    }

    private void touch(int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, x, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    private RectF place(String key) {
        RectF bounds = view.boundsOf(Key.get(key));
        assertNotNull(key + " is missing", bounds);
        return bounds;
    }

    private void tap(String key) {
        swipe(key, 0, 0);
    }

    /** @param x and y are shares of the key's height */
    private void swipe(String key, float x, float y) {
        RectF bounds = new RectF(place(key));
        float toX = bounds.centerX() + x * bounds.height(), toY = bounds.centerY() + y * bounds.height();
        touch(MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY());
        touch(MotionEvent.ACTION_MOVE, toX, toY);
        touch(MotionEvent.ACTION_UP, toX, toY);
    }

    /** The finger with this number goes down or up, with all of them on these keys. */
    private void touches(int action, int id, float down, String... keys) {
        MotionEvent.PointerProperties[] fingers = new MotionEvent.PointerProperties[keys.length];
        MotionEvent.PointerCoords[] places = new MotionEvent.PointerCoords[keys.length];
        for (int i = 0; i < keys.length; i++) {
            fingers[i] = new MotionEvent.PointerProperties();
            fingers[i].id = i;
            places[i] = new MotionEvent.PointerCoords();
            places[i].x = place(keys[i]).centerX();
            places[i].y = place(keys[i]).centerY() + (i == 0 ? down * place(keys[i]).height() : 0);
        }
        MotionEvent event = MotionEvent.obtain(0, 0, action | id << MotionEvent.ACTION_POINTER_INDEX_SHIFT, keys.length,
                fingers, places, 0, 0, 1, 1, 0, 0, 0, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    private static void wait(int ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
    }

    private void typed(String... keys) {
        assertEquals(Arrays.asList(keys), log);
        log.clear();
    }

    @Test
    public void lettersAreComfortablyTall() {
        assertEquals(9.2, place("g").height() / PIXELS_PER_MM, .05);
        view.setSuggestions(new Words());
        layOut();
        assertEquals("with the bar, too", 9.2, place("g").height() / PIXELS_PER_MM, .05);
    }

    @Test
    public void keysAreInsideAndApart() {
        for (Pages pages : new Pages[] {Pages.text(), Pages.email(), Pages.number(),
                Pages.phone(), Pages.date()}) {
            view.setPages(pages);
            layOut();
            for (List<List<Pages.Cell>> page : Arrays.asList(pages.first, pages.letters, pages.symbols)) {
                List<RectF> places = new ArrayList<>();
                for (List<Pages.Cell> row : page) {
                    for (Pages.Cell cell : row) {
                        if (cell.key != null && view.boundsOf(cell.key) != null) {
                            places.add(view.boundsOf(cell.key));
                        }
                    }
                }
                for (RectF one : places) {
                    assertTrue(one.left > 0 && one.top > 0 && one.right < WIDTH && one.bottom < view.getHeight());
                    for (RectF other : places) {
                        assertFalse(one != other && RectF.intersects(one, other));
                    }
                }
            }
        }
    }

    @Test
    public void theSystemsButtonsHaveTheirOwnPlace() {
        float height = place("g").height();
        view.setPadding(0, 0, 0, 100);
        layOut();
        assertEquals(height, place("g").height(), 1);
        assertTrue(place("Space").bottom < view.getHeight() - 100);
    }

    @Test
    public void tapsType() {
        tap("h");
        tap("i");
        tap("Space");
        tap("Bksp");
        tap("Enter");
        typed("h", "i", " ", "Bksp", "Enter");
    }

    @Test
    public void aTouchBesideTheShorterRowIsForItsNearestLetter() {
        touch(MotionEvent.ACTION_DOWN, 1, place("a").centerY());
        touch(MotionEvent.ACTION_UP, 1, place("a").centerY());
        typed("a");
    }

    /** Only this letter can come next. */
    private void expect(String letter) {
        Aim aim = new Aim();
        aim.setLanguage(letters -> {
            double[] chances = new double[letters.length];
            for (int i = 0; i < letters.length; i++) {
                chances[i] = letters[i] == letter.charAt(0) ? 1 : 0;
            }
            return chances;
        });
        view.setAim(aim);
    }

    /** From near the right edge of E, this share of its height down. */
    private void swipeBesideR(float... ways) {
        RectF e = new RectF(place("e"));
        float x = e.right - .05f * e.width();
        touch(MotionEvent.ACTION_DOWN, x, e.centerY());
        for (float way : ways) {
            touch(MotionEvent.ACTION_MOVE, x, e.centerY() + way * e.height());
        }
        touch(MotionEvent.ACTION_UP, x, e.centerY() + ways[ways.length - 1] * e.height());
    }

    @Test
    public void aTapBetweenTwoLettersIsForTheLikelierOne() {
        swipeBesideR(0);
        expect("r");
        swipeBesideR(0);
        // Thumbs roll while they tap
        swipeBesideR(.2f);
        view.setAim(null);
        swipeBesideR(0);
        assertEquals(Arrays.asList("e", "r", "r", "e"), log);
    }

    @Test
    public void aSymbolIsForTheKeyUnderTheFinger() {
        expect("r");
        swipeBesideR(.2f, .6f);
        swipeBesideR(.6f, 0);
        assertEquals(Arrays.asList("3", "r"), log);
    }

    @Test
    public void theLetterBeforeIsTypedBeforeTheNextIsChosen() {
        List<Integer> typed = new ArrayList<>();
        Aim aim = new Aim();
        aim.setLanguage(letters -> {
            typed.add(log.size());
            return null;
        });
        view.setAim(aim);
        RectF a = place("a"), e = place("e");
        touch(MotionEvent.ACTION_DOWN, a.centerX(), a.centerY());
        MotionEvent.PointerProperties[] fingers = {new MotionEvent.PointerProperties(), new MotionEvent.PointerProperties()};
        fingers[1].id = 1;
        MotionEvent.PointerCoords[] places = {new MotionEvent.PointerCoords(), new MotionEvent.PointerCoords()};
        places[0].x = a.centerX();
        places[0].y = a.centerY();
        places[1].x = e.right - 1;
        places[1].y = e.centerY();
        MotionEvent second = MotionEvent.obtain(0, 0, MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT,
                2, fingers, places, 0, 0, 1, 1, 0, 0, 0, 0);
        view.dispatchTouchEvent(second);
        second.recycle();
        assertEquals(Arrays.asList(1), typed);
    }

    @Test
    public void touchesBelowTheLastRowAreNotLearned() {
        Aim aim = new Aim();
        view.setAim(aim);
        RectF space = place("Space");
        touch(MotionEvent.ACTION_DOWN, space.centerX(), space.bottom + 20);
        touch(MotionEvent.ACTION_UP, space.centerX(), space.bottom + 20);
        assertEquals(Arrays.asList(" "), log);
        assertEquals("", aim.takeWord().letters());
        tap("e");
        swipe("e", 0, .6f);
        assertEquals("e", aim.takeWord().letters());
    }

    @Test
    public void aSwipeDownTypesTheSymbol() {
        swipe("q", 0, .5f);
        swipe("a", .3f, .5f);
        swipe(".", 0, .43f);
        typed("1", "@", "?");
    }

    @Test
    public void aRollingThumbStillTypesTheLetter() {
        swipe("q", 0, .38f);
        swipe("w", .6f, .5f);
        swipe("e", 0, -.5f);
        typed("q", "w", "e");
    }

    @Test
    public void aFinishedSwipeStaysOneWhenTheFingerSlipsBackALittle() {
        RectF q = place("q");
        for (float back : new float[] {.3f, .15f}) {
            touch(MotionEvent.ACTION_DOWN, q.centerX(), q.centerY());
            touch(MotionEvent.ACTION_MOVE, q.centerX(), q.centerY() + .45f * q.height());
            touch(MotionEvent.ACTION_MOVE, q.centerX(), q.centerY() + back * q.height());
            touch(MotionEvent.ACTION_UP, q.centerX(), q.centerY() + back * q.height());
        }
        typed("1", "q");
    }

    @Test
    public void swipesCanBeTurnedOff() {
        view.setSwipeForSymbols(false);
        RectF q = place("q");
        touch(MotionEvent.ACTION_DOWN, q.centerX(), q.centerY());
        typed("q");
        touch(MotionEvent.ACTION_MOVE, q.centerX(), q.bottom);
        touch(MotionEvent.ACTION_UP, q.centerX(), q.bottom);
        typed();
    }

    @Test
    public void overlappingThumbsKeepTheirOrder() {
        touches(MotionEvent.ACTION_DOWN, 0, 0, "t");
        touches(MotionEvent.ACTION_POINTER_DOWN, 1, 0, "t", "h");
        typed("t");
        touches(MotionEvent.ACTION_POINTER_UP, 1, 0, "t", "h");
        touches(MotionEvent.ACTION_UP, 0, 0, "t");
        typed("h");
    }

    @Test
    public void theNextThumbDoesNotMakeASwipeOfARollingOne() {
        touches(MotionEvent.ACTION_DOWN, 0, 0, "t");
        touches(MotionEvent.ACTION_MOVE, 0, .3f, "t");
        touches(MotionEvent.ACTION_POINTER_DOWN, 1, .3f, "t", "h");
        typed("t");
    }

    @Test
    public void shiftAppliesToTheLetterThatLandedWhileItWasHeld() {
        touches(MotionEvent.ACTION_DOWN, 0, 0, "Shift");
        touches(MotionEvent.ACTION_POINTER_DOWN, 1, 0, "Shift", "h");
        touches(MotionEvent.ACTION_POINTER_UP, 0, 0, "Shift", "h");
        typed("Shift", "H");
    }

    @Test
    public void aHeldKeyRepeats() {
        RectF key = place("Bksp");
        touch(MotionEvent.ACTION_DOWN, key.centerX(), key.centerY());
        typed("Bksp");
        wait(390);
        typed();
        wait(60);
        typed("repeat Bksp", "repeat Bksp");
        touch(MotionEvent.ACTION_UP, key.centerX(), key.centerY());
        wait(500);
        typed();
    }

    /** Lands below the key, and lifts this much higher. */
    private void tapBelow(String key, float up) {
        RectF bounds = new RectF(place(key));
        float y = view.getHeight() - 1;
        touch(MotionEvent.ACTION_DOWN, bounds.centerX(), y);
        touch(MotionEvent.ACTION_MOVE, bounds.centerX(), y - up * bounds.height());
        touch(MotionEvent.ACTION_UP, bounds.centerX(), y - up * bounds.height());
    }

    @Test
    public void lowTapsType() {
        tapBelow("Space", 0);
        tapBelow(".", .3f);
        tapBelow("Enter", 0);
        tapBelow("123", 0);
        tapBelow("Left", 0);
        typed(" ", ".", "Enter", "Left");
    }

    @Test
    public void aLowTapKeepsItsOrderWithTheNextThumb() {
        float below = (view.getHeight() - 1 - place("Space").centerY()) / place("Space").height();
        touches(MotionEvent.ACTION_DOWN, 0, below, "Space");
        touches(MotionEvent.ACTION_POINTER_DOWN, 1, below, "Space", "h");
        typed(" ");
        touches(MotionEvent.ACTION_POINTER_UP, 1, below, "Space", "h");
        wait(1000);
        typed("h");
    }

    @Test
    public void aFingerThatHoldsThePhoneTypesNothing() {
        float below = (view.getHeight() - 1 - place("Enter").centerY()) / place("Enter").height();
        touches(MotionEvent.ACTION_DOWN, 0, below, "Enter");
        wait(500);
        touches(MotionEvent.ACTION_POINTER_DOWN, 1, below, "Enter", "h");
        touches(MotionEvent.ACTION_POINTER_UP, 1, below, "Enter", "h");
        touches(MotionEvent.ACTION_UP, 0, below, "Enter");
        typed("h");
    }

    /** The system takes the finger away once it knows that it's a swipe to leave the app. */
    @Test
    public void leavingTheAppTypesNothing() {
        Words words = new Words("keyboard");
        view.setSuggestions(words);
        layOut();
        for (String name : new String[] {"Space", ".", "Enter", "123"}) {
            RectF key = place(name);
            touch(MotionEvent.ACTION_DOWN, key.centerX(), view.getHeight() - 1);
            touch(MotionEvent.ACTION_MOVE, key.centerX(), view.getHeight() - 30);
            touch(MotionEvent.ACTION_CANCEL, key.centerX(), view.getHeight() - 50);
            // Also if the system leaves the finger to the keyboard
            tapBelow(name, 2);
        }
        wait(1000);
        typed();
        assertNull(words.chosen);
        assertNotNull(view.boundsOf(Key.get("q")));
    }

    @Test
    public void aSwipeUpThatStartsTooHighTypesNothing() {
        swipe("Space", 0, -2);
        swipe("Enter", 0, -.5f);
        typed();
        swipe("Space", 0, -.3f);
        typed(" ");
    }

    /** Whatever the system takes at the lower edge. */
    @Test
    public void thumbsReachTheLastRow() {
        float height = place("g").height();
        for (int system : new int[] {0, 63, 126}) {
            view.setPadding(0, 0, 0, system);
            layOut();
            assertEquals(6.9, (view.getHeight() - system - place("Space").bottom) / PIXELS_PER_MM, .1);
        }
        view.setLift(20);
        layOut();
        assertEquals(20 * 10.8, view.getHeight() - 126 - place("Space").bottom, 1);
        assertEquals(height, place("g").height(), 1);
    }

    @Test
    public void aStillFingerThatTheSystemTakesAwayWasATap() {
        for (float y : new float[] {view.getHeight() - 1, place("Space").centerY()}) {
            touch(MotionEvent.ACTION_DOWN, place("Space").centerX(), y);
            touch(MotionEvent.ACTION_CANCEL, place("Space").centerX(), y - 8);
        }
        typed(" ", " ");
    }

    @Test
    @Config(qualifiers = "w960dp-h411dp-420dpi")
    public void aWideScreenHasNoRoomToSpare() {
        view.measure(View.MeasureSpec.makeMeasureSpec(2520, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
        view.layout(0, 0, 2520, view.getMeasuredHeight());
        assertEquals(1.8 * 10.8, view.getHeight() - place("Space").bottom, 1);
    }

    @Test
    public void thePagesLeadToEachOther() {
        assertNull(view.boundsOf(Key.get("1")));
        tap("123");
        tap("1");
        swipe("1", 0, .5f);
        assertNull(view.boundsOf(Key.get("q")));
        tap("abc");
        tap("q");
        typed("1", "!", "q");
    }

    @Test
    public void numbersAreTypedAtOnce() {
        view.setPages(Pages.number());
        layOut();
        RectF five = place("5");
        touch(MotionEvent.ACTION_DOWN, five.centerX(), five.centerY());
        typed("5");
        touch(MotionEvent.ACTION_UP, five.centerX(), five.bottom);
        typed();
        assertTrue(five.width() > 1.9 * WIDTH / 10);
        tap("abc");
        tap("q");
        typed("q");
    }

    @Test
    public void suggestionsAreChosenOrSwipedAway() {
        Words words = new Words("the", "they", "them");
        view.setSuggestions(words);
        layOut();
        RectF they = view.boundsOfSuggestion("they");
        assertTrue(they.bottom < place("q").top);
        touch(MotionEvent.ACTION_DOWN, they.centerX(), they.top + 5);
        touch(MotionEvent.ACTION_UP, they.centerX() + 40, they.top + 5);
        assertEquals("they", words.chosen.label);
        touch(MotionEvent.ACTION_DOWN, they.centerX(), they.centerY());
        touch(MotionEvent.ACTION_UP, they.centerX() + 300, they.centerY());
        assertEquals("they", words.dismissed.label);
        typed();
        // Just above the letters is still for them
        touch(MotionEvent.ACTION_DOWN, place("t").centerX(), they.bottom - 5);
        touch(MotionEvent.ACTION_UP, place("t").centerX(), they.bottom - 5);
        typed("t");
    }

    @Test
    public void whatWasCopiedIsInTheMiddle() {
        Words words = new Words();
        words.all.add(null);
        words.all.add(new Suggestions.Paste("Paste"));
        view.setSuggestions(words);
        layOut();
        RectF paste = view.boundsOfSuggestion("Paste");
        draw();
        // Nothing is on the left of it
        touch(MotionEvent.ACTION_DOWN, paste.left - 20, paste.centerY());
        touch(MotionEvent.ACTION_UP, paste.left - 20, paste.centerY());
        assertNull(words.chosen);
        touch(MotionEvent.ACTION_DOWN, paste.centerX(), paste.centerY());
        draw();
        touch(MotionEvent.ACTION_UP, paste.centerX(), paste.centerY());
        assertTrue(words.chosen instanceof Suggestions.Paste);
    }

    private static final class Listener implements Microphone {
        boolean on;

        @Override
        public boolean isOn() {
            return on;
        }

        @Override
        public float loudness() {
            return .8f;
        }

        @Override
        public void toggle() {
            on = !on;
        }
    }

    @Test
    public void theMicrophoneIsBesideTheSuggestions() {
        Listener listener = new Listener();
        view.setMicrophone(listener);
        layOut();
        assertTrue("without the bar there is no place for it", view.boundsOfMicrophone().isEmpty());
        Words words = new Words("the", "they", "them");
        view.setSuggestions(words);
        layOut();
        RectF button = view.boundsOfMicrophone();
        assertTrue(view.boundsOfSuggestion("them").right <= button.left);
        int off = green(draw(), button.centerX() - 40, button.centerY());
        touch(MotionEvent.ACTION_DOWN, button.centerX(), button.centerY());
        assertTrue(listener.on);
        assertTrue("it lights up", green(draw(), button.centerX() - 40, button.centerY()) > off + 100);
        touch(MotionEvent.ACTION_UP, button.centerX(), button.centerY());
        assertTrue(listener.on);
        assertNull(words.chosen);
        typed();
        // Just above the letters is still for them
        touch(MotionEvent.ACTION_DOWN, button.centerX(), button.bottom - 5);
        touch(MotionEvent.ACTION_UP, button.centerX(), button.bottom - 5);
        typed("p");
        assertTrue(listener.on);
    }

    @Test
    public void aSwipeUpOnSpaceTakesNoWord() {
        Words words = new Words("keyboard");
        view.setSuggestions(words);
        layOut();
        swipe("Space", 0, -.3f);
        typed(" ");
        swipe("Space", 0, -.6f);
        typed();
        assertNull(words.chosen);
    }

    @Test
    public void everyPageDraws() {
        Words words = new Words("the", "they", "them");
        view.setSuggestions(words);
        for (Pages pages : new Pages[] {Pages.text(), Pages.number(), Pages.phone(), Pages.date()}) {
            view.setPages(pages);
            layOut();
            Bitmap picture = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(picture));
            RectF key = place(pages.first == pages.letters ? "g" : "5");
            assertTrue("a key is lighter than what is around it",
                    green(picture, key.left + 25, key.centerY()) > green(picture, key.left - 5, key.centerY()));
        }
    }

    private Bitmap draw() {
        Bitmap picture = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(picture));
        return picture;
    }

    @Test
    public void onlySeeThroughGlassLetsTheAppThrough() {
        layOut();
        view.setTint(new Tint(0xFF20C040));
        assertEquals(255, Color.alpha(draw().getPixel(540, view.getHeight() - 5)));
        view.setSeeThrough(true);
        view.setDarkness(.5f);
        assertEquals(128, Color.alpha(draw().getPixel(540, view.getHeight() - 5)), 1);
        view.setDarkness(.9f);
        assertEquals(230, Color.alpha(draw().getPixel(540, view.getHeight() - 5)), 1);
    }

    /** White letters have to be readable, also over a white app. */
    @Test
    public void theGlassIsDarkEnoughAtFirst() {
        layOut();
        view.setSeeThrough(true);
        Bitmap picture = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(picture);
        canvas.drawColor(Color.WHITE);
        view.draw(canvas);
        RectF key = place("g");
        float light = Color.luminance(picture.getPixel((int) key.left + 25, (int) key.centerY()));
        assertTrue("contrast " + 1.05f / (light + .05f), 1.05f / (light + .05f) > 4.5f);
    }

    private static int green(Bitmap picture, float x, float y) {
        return picture.getPixel((int) x, (int) y) >> 8 & 0xFF;
    }
}
