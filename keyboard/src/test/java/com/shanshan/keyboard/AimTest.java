package com.shanshan.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import android.graphics.RectF;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashMap;
import java.util.Map;

/** Touches on the letters of a phone, which has 10.8 pixels in a unit. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AimTest {
    private static final float UNIT = 10.8f, WIDTH = 8.74f, HEIGHT = 13.36f, GAP = 1;
    private static final String[] ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};

    private final Map<Key, RectF> places = new HashMap<>();
    private Aim aim;

    @Before
    public void create() {
        for (int row = 0; row < ROWS.length; row++) {
            for (int i = 0; i < ROWS[row].length(); i++) {
                float left = 1.8f + (i + new float[] {0, .5f, 1.5f}[row]) * (WIDTH + GAP), top = row * (HEIGHT + GAP);
                places.put(key(ROWS[row].charAt(i)), new RectF(left * UNIT, top * UNIT, (left + WIDTH) * UNIT,
                        (top + HEIGHT) * UNIT));
            }
        }
        aim = new Aim();
        aim.place(false, UNIT, places);
    }

    private static Key key(char letter) {
        return Key.get(String.valueOf(letter));
    }

    /** What a touch this many units from the middle of a letter types. */
    private Key touch(char near, float x, float y) {
        RectF bounds = places.get(key(near));
        return aim.choose(key(near), bounds.centerX() + x * UNIT, bounds.centerY() + y * UNIT);
    }

    /** Types a word with every touch this far from the middle of its letter. */
    private Aim.Taps type(String word, float x, float y) {
        for (char letter : word.toCharArray()) {
            RectF bounds = places.get(key(letter));
            aim.typed(key(letter), bounds.centerX() + x * UNIT, bounds.centerY() + y * UNIT);
        }
        return aim.takeWord();
    }

    private void learn(int times, String word, float x, float y) {
        for (int i = 0; i < times; i++) {
            aim.learn(type(word, x, y), word);
        }
    }

    /** Only this letter can come next. */
    private void expect(char expected) {
        aim.setLanguage(letters -> {
            double[] chances = new double[letters.length];
            for (int i = 0; i < letters.length; i++) {
                chances[i] = letters[i] == expected ? 1 : 0;
            }
            return chances;
        });
    }

    @Test
    public void typesTheNearestLetterAtFirst() {
        for (float x : new float[] {-4.3f, 0, 4.3f}) {
            for (float y : new float[] {-6.2f, 0, 6.2f}) {
                assertSame(key('g'), touch('g', x, y));
            }
        }
    }

    @Test
    public void typesTheLikelierLetterBetweenTwo() {
        expect('r');
        assertSame(key('r'), touch('e', 4, 0));
        assertSame(key('e'), touch('e', -4, 0));
        expect('d');
        assertSame(key('d'), touch('e', 3, 6.5f));
    }

    @Test
    public void typesTheNearestLetterIfAnythingCanComeNext() {
        aim.setLanguage(letters -> null);
        assertSame(key('e'), touch('e', 4, 0));
    }

    @Test
    public void middleIsAlwaysForItsOwnLetter() {
        learn(300, "r", -8, 0);
        expect('r');
        assertSame(key('e'), touch('e', 2.1f, 0));
        assertSame(key('e'), touch('e', 2.1f, 3.2f));
    }

    @Test
    public void keysWithoutLettersStayTheirOwn() {
        expect('m');
        RectF m = places.get(key('m'));
        assertSame(Key.BACKSPACE, aim.choose(Key.BACKSPACE, m.right + UNIT, m.centerY()));
        assertSame(Key.SPACE, aim.choose(Key.SPACE, m.centerX(), m.bottom + UNIT));
    }

    @Test
    public void learnsWhereTheThumbsLand() {
        // This thumb lands far to the right on E, and in the middle of R
        learn(60, "e", 4, 0);
        learn(60, "r", 0, 0);
        assertSame(key('e'), touch('r', -4.2f, 0));
        assertSame(key('r'), touch('r', -2, 0));
        assertSame("Other letters are as before", key('t'), touch('t', -4.2f, 0));
    }

    @Test
    public void fewTouchesChangeLittle() {
        learn(3, "e", 4, 0);
        assertSame(key('r'), touch('r', -4.2f, 0));
    }

    @Test
    public void sidewaysPhoneHasItsOwnLandings() {
        learn(60, "e", 4, 0);
        aim.place(true, UNIT, places);
        assertSame(key('r'), touch('r', -4.2f, 0));
        aim.place(false, UNIT, places);
        assertSame(key('e'), touch('r', -4.2f, 0));
    }

    @Test
    public void learnsFromFixes() {
        // The thumb wanted E and landed on the edge of W
        for (int i = 0; i < 60; i++) {
            RectF w = places.get(key('w'));
            aim.typed(key('h'), places.get(key('h')).centerX(), places.get(key('h')).centerY());
            aim.typed(key('w'), w.centerX() + 4 * UNIT, w.centerY());
            Aim.Taps taps = aim.takeWord();
            assertEquals("hw", taps.letters());
            aim.learn(taps, "He");
        }
        assertSame(key('e'), touch('w', 4, 0));
    }

    @Test
    public void learnsFromTheBeginningOfAChosenWord() {
        for (int i = 0; i < 60; i++) {
            aim.learn(type("re", 4, 0), "remember");
        }
        assertSame(key('e'), touch('r', -4.2f, 0));
    }

    @Test
    public void learnsNothingIfItIsUnclearWhichLetterWasMeant() {
        for (int i = 0; i < 60; i++) {
            aim.learn(type("eee", 4, 0), "eat");
            aim.learn(type("ee", 4, 0), "wee");
        }
        // Only the first E of "eee" was for an E, so that is all it knows
        String learned = json();
        create();
        learn(60, "e", 4, 0);
        assertEquals(json(), learned);
    }

    @Test
    public void deletedLettersDontCount() {
        for (int i = 0; i < 60; i++) {
            aim.typed(key('e'), places.get(key('e')).centerX() + 4 * UNIT, places.get(key('e')).centerY());
            aim.deleted();
            Aim.Taps taps = aim.takeWord();
            assertEquals("", taps.letters());
            aim.learn(taps, "e");
        }
        aim.deleted();
        assertSame(key('r'), touch('r', -4.2f, 0));
    }

    @Test
    public void newHabitsReplaceOldOnes() {
        learn(2000, "e", 4, 0);
        learn(400, "e", 0, 0);
        assertSame(key('r'), touch('r', -4.2f, 0));
    }

    @Test
    public void forgets() {
        learn(60, "e", 4, 0);
        aim.forget();
        assertSame(key('r'), touch('r', -4.2f, 0));
        assertEquals("{\"tall\":{},\"wide\":{}}", json());
    }

    @Test
    public void forgetsTheWordThatIsBeingTyped() {
        aim.typed(key('e'), 0, 0);
        aim.forget();
        assertEquals("", aim.takeWord().letters());
    }

    @Test
    public void canBeSaved() throws JSONException {
        learn(60, "e", 4, 0);
        String saved = json();
        aim = new Aim();
        aim.place(false, UNIT, places);
        aim.read(new JSONObject(saved));
        assertSame(key('e'), touch('r', -4.2f, 0));
        assertEquals(saved, json());
    }

    @Test
    public void brokenFileChangesNothing() {
        learn(60, "e", 4, 0);
        String before = json();
        for (String broken : new String[] {"{}", "{\"tall\":{\"a\":[9,9,9]}}", "{\"tall\":{\"a\":[9]},\"wide\":{}}"}) {
            try {
                aim.read(new JSONObject(broken));
                fail(broken);
            } catch (JSONException e) {
                assertEquals(before, json());
            }
        }
    }

    private String json() {
        try {
            return aim.toJson().toString();
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }
}
