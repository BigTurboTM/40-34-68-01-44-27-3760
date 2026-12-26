package com.shanshan.keyboard;

import android.graphics.RectF;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Decides which letter a touch near the edge of a key is for. It learns where the thumbs land when they want a letter, and asks
 * which letters are likely next. The middle of a key is always for that key.
 * <p>
 * It only keeps averages by letter, not what was typed. Sizes are in units, a hundredth of the narrow side of the screen.
 */
public final class Aim {
    /** Says which letters are likely next. */
    public interface Language {
        /** Shares of 1 for these lower case letters, or null if anything can come next. */
        double[] chances(char[] letters);
    }

    /** The touches of one word. */
    public static final class Taps {
        private final List<Tap> taps;

        private Taps(List<Tap> taps) {
            this.taps = taps;
        }

        /** The letters they typed, in lower case. */
        public String letters() {
            StringBuilder letters = new StringBuilder();
            for (Tap tap : taps) {
                letters.append(tap.letter);
            }
            return letters.toString();
        }
    }

    private static final class Tap {
        final char letter;
        final float x, y;
        final Page page;

        Tap(char letter, float x, float y, Page page) {
            this.letter = letter;
            this.x = x;
            this.y = y;
            this.page = page;
        }
    }

    /** Where the thumbs land on a letter, away from its middle. */
    private static final class Landing {
        float count, x, y;

        /** Moves away from the middle slowly, so that a few touches don't change much. */
        private float mean(float sum, float most) {
            return Math.max(-most, Math.min(most, sum / (count + CAREFUL)));
        }
    }

    /** Where the letters are, by letter. */
    private static final class Page {
        final boolean wide;
        final Map<Character, RectF> places = new HashMap<>();

        Page(boolean wide) {
            this.wide = wide;
        }
    }

    /** How far touches spread around the place that a thumb aims for, about 1.6 mm on a phone. */
    private static final float SPREAD = 2.3f;
    /** This share of a key's width and height, in its middle, is only for this key. */
    private static final float MIDDLE = .5f;
    /** Only keys this close to a touch can be meant. */
    private static final float REACH = 2.5f;
    /** How far a landing place can be from the middle of its key. */
    private static final float MOST_X = 2, MOST_Y = 3;
    /** Counts as this many touches in the middle. */
    private static final float CAREFUL = 15;
    /** Older touches count for half after this many. */
    private static final int MOST_COUNTED = 200;
    /** Touches farther from a letter weren't meant for it. */
    private static final float FAR_X = 9, FAR_Y = 12;
    /** How much any letter can come next, because people also type names and nonsense. */
    private static final double ANYTHING = .2;
    private static final int LONGEST_WORD = 40;

    /** A phone on its side is held in another way, so it has landings of its own. */
    private final Map<Character, Landing> tall = new HashMap<>(), wide = new HashMap<>();
    private Page page = new Page(false);
    private float unit = 1;
    private Language language;
    private List<Tap> word = new ArrayList<>();

    /** @param language null if there is none */
    public void setLanguage(Language language) {
        this.language = language;
    }

    /** @param keys where the letters are, in pixels */
    synchronized void place(boolean isWide, float unit, Map<Key, RectF> keys) {
        this.unit = unit;
        page = new Page(isWide);
        for (Map.Entry<Key, RectF> key : keys.entrySet()) {
            RectF bounds = key.getValue();
            page.places.put(letterOf(key.getKey()),
                    new RectF(bounds.left / unit, bounds.top / unit, bounds.right / unit, bounds.bottom / unit));
        }
    }

    private static char letterOf(Key key) {
        return key.name.charAt(0);
    }

    private Map<Character, Landing> landings(Page page) {
        return page.wide ? wide : tall;
    }

    /** The letter that a touch at this place is probably for. */
    synchronized Key choose(Key nearest, float pixelX, float pixelY) {
        float x = pixelX / unit, y = pixelY / unit;
        RectF own = nearest.isLetter() ? page.places.get(letterOf(nearest)) : null;
        if (own == null || Math.abs(x - own.centerX()) < MIDDLE / 2 * own.width()
                && Math.abs(y - own.centerY()) < MIDDLE / 2 * own.height()) {
            return nearest;
        }
        List<Character> near = new ArrayList<>();
        for (Map.Entry<Character, RectF> letter : page.places.entrySet()) {
            RectF bounds = letter.getValue();
            float dx = Math.max(0, Math.max(bounds.left - x, x - bounds.right));
            float dy = Math.max(0, Math.max(bounds.top - y, y - bounds.bottom));
            if (bounds == own || Math.hypot(dx, dy) <= REACH) {
                near.add(letter.getKey());
            }
        }
        if (near.size() == 1) {
            return nearest;
        }
        char[] letters = new char[near.size()];
        for (int i = 0; i < letters.length; i++) {
            letters[i] = near.get(i);
        }
        double[] chances = language == null ? null : language.chances(letters);
        char best = letterOf(nearest);
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < letters.length; i++) {
            RectF bounds = page.places.get(letters[i]);
            Landing landing = landings(page).get(letters[i]);
            double dx = x - bounds.centerX() - (landing == null ? 0 : landing.mean(landing.x, MOST_X));
            double dy = y - bounds.centerY() - (landing == null ? 0 : landing.mean(landing.y, MOST_Y));
            double score = -(dx * dx + dy * dy) / (2 * SPREAD * SPREAD);
            if (chances != null) {
                score += Math.log((1 - ANYTHING) * chances[i] + ANYTHING / 26);
            }
            if (score > bestScore) {
                bestScore = score;
                best = letters[i];
            }
        }
        return Key.get(String.valueOf(best));
    }

    /** A touch at this place typed this letter. */
    synchronized void typed(Key letter, float pixelX, float pixelY) {
        if (word.size() < LONGEST_WORD) {
            word.add(new Tap(letterOf(letter), pixelX / unit, pixelY / unit, page));
        }
    }

    /** The last letter was deleted. */
    public synchronized void deleted() {
        if (!word.isEmpty()) {
            word.remove(word.size() - 1);
        }
    }

    /** The touches since the last call. */
    public synchronized Taps takeWord() {
        Taps taps = new Taps(word);
        word = new ArrayList<>();
        return taps;
    }

    /** Learns from touches that were meant for the letters of this word, or for its first ones. */
    public synchronized void learn(Taps taps, String meant) {
        String letters = meant.toLowerCase(Locale.ROOT).replace("'", "");
        int count = taps.taps.size();
        if (letters.length() != count && !letters.startsWith(taps.letters())) {
            // It isn't clear which touch was for which letter
            return;
        }
        for (int i = 0; i < count; i++) {
            Tap tap = taps.taps.get(i);
            RectF bounds = tap.page.places.get(letters.charAt(i));
            if (bounds == null) {
                continue;
            }
            float dx = tap.x - bounds.centerX(), dy = tap.y - bounds.centerY();
            if (Math.abs(dx) > FAR_X || Math.abs(dy) > FAR_Y) {
                continue;
            }
            Landing landing = landings(tap.page).computeIfAbsent(letters.charAt(i), letter -> new Landing());
            landing.count++;
            landing.x += dx;
            landing.y += dy;
            if (landing.count > MOST_COUNTED) {
                landing.count /= 2;
                landing.x /= 2;
                landing.y /= 2;
            }
        }
    }

    public synchronized void forget() {
        tall.clear();
        wide.clear();
        word = new ArrayList<>();
    }

    /** Reads what {@link #toJson} wrote. Changes nothing if that is broken. */
    public synchronized void read(JSONObject json) throws JSONException {
        Map<Character, Landing> newTall = landingsIn(json.getJSONObject("tall"));
        Map<Character, Landing> newWide = landingsIn(json.getJSONObject("wide"));
        tall.clear();
        tall.putAll(newTall);
        wide.clear();
        wide.putAll(newWide);
    }

    private static Map<Character, Landing> landingsIn(JSONObject json) throws JSONException {
        Map<Character, Landing> landings = new HashMap<>();
        for (Iterator<String> i = json.keys(); i.hasNext(); ) {
            String letter = i.next();
            JSONArray numbers = json.getJSONArray(letter);
            Landing landing = new Landing();
            landing.count = (float) numbers.getDouble(0);
            landing.x = (float) numbers.getDouble(1);
            landing.y = (float) numbers.getDouble(2);
            landings.put(letter.charAt(0), landing);
        }
        return landings;
    }

    public synchronized JSONObject toJson() throws JSONException {
        return new JSONObject().put("tall", toJson(tall)).put("wide", toJson(wide));
    }

    private static JSONObject toJson(Map<Character, Landing> landings) throws JSONException {
        JSONObject json = new JSONObject();
        for (Map.Entry<Character, Landing> letter : landings.entrySet()) {
            Landing landing = letter.getValue();
            json.put(String.valueOf(letter.getKey()), new JSONArray().put(landing.count).put(landing.x).put(landing.y));
        }
        return json;
    }
}
