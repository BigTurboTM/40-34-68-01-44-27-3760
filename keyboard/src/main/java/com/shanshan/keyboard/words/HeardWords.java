package com.shanshan.keyboard.words;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * What a speech recognizer writes in place of what someone says, learned from how they correct it.
 * <p>
 * A correction counts after its second time, because the first may be a change of mind. Until then there is only a fingerprint
 * of it.
 */
final class HeardWords {
    /** A few words that were heard, and those that were meant. In lower case, with single spaces. */
    static final class Correction {
        final String heard, meant;

        Correction(String heard, String meant) {
            this.heard = heard;
            this.meant = meant;
        }

        @Override
        public String toString() {
            return heard + " > " + meant;
        }
    }

    private static final class Known {
        final String meant;
        int count;

        Known(String meant, int count) {
            this.meant = meant;
            this.count = count;
        }
    }

    private static final int USES = 2, MAX_COUNT = 6, MAX_KNOWN = 1000, MAX_SEEN = 1000;
    /** How many words one correction can have. */
    private static final int MAX_WORDS = 3;
    /** Words that differ more than this don't sound alike, so something else was meant all along. */
    private static final double MAX_DIFFERENCE = 0.45;
    /** In a comparison, for a word too many or too few. Another word costs from .5 to 1. */
    private static final double MISSING = 0.8;
    /** Words before this place in the model are common enough to be heard right most of the time. */
    static final int COMMON = 8000;
    /** Shorter words sound like too many others. */
    private static final int SHORTEST_OWN = 4;
    /** Letters that are easily taken for each other. */
    private static final String[] ALIKE = {"aeiouy", "ckqgx", "szcx", "bp", "dt", "fv", "mn"};
    private static final String VOWELS = ALIKE[0] + "hw";

    /** By what was heard. The oldest first. */
    private final Map<String, Known> known = new LinkedHashMap<>();
    /** Fingerprints of corrections that were made once. */
    private final Map<Integer, Boolean> seen = new LinkedHashMap<>();
    private String salt = UUID.randomUUID().toString();

    // Learning

    synchronized void learn(Correction correction) {
        Known before = known.get(correction.heard);
        if (before != null && before.meant.equals(correction.meant)) {
            before.count = Math.min(MAX_COUNT, before.count + 1);
            return;
        }
        int mark = LearnedWords.fingerprint(salt + correction);
        if (seen.remove(mark) == null) {
            seen.put(mark, true);
            dropOldest(seen, MAX_SEEN);
            return;
        }
        known.remove(correction.heard);
        known.put(correction.heard, new Known(correction.meant, USES));
        dropOldest(known, MAX_KNOWN);
    }

    /** Someone changed it back to what was heard. */
    private void undo(String heard) {
        Known wrong = known.get(heard);
        if (wrong != null && --wrong.count < USES) {
            known.remove(heard);
        }
    }

    private static void dropOldest(Map<?, ?> map, int max) {
        if (map.size() > max) {
            Iterator<?> oldest = map.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
    }

    /**
     * Learns from what became of some spoken words.
     *
     * @param heard   what the recognizer heard
     * @param written what was written for that
     * @param before  the text in front of it at that time
     * @param field   the text of the field now
     */
    synchronized void learn(String heard, String written, String before, String field) {
        for (Correction correction : corrections(written, before, field)) {
            String said = null;
            for (Map.Entry<String, Known> entry : known.entrySet()) {
                if (entry.getValue().meant.equals(correction.heard) && has(heard, entry.getKey())) {
                    said = entry.getKey();
                }
            }
            if (said == null) {
                learn(correction);
            } else if (said.equals(correction.meant)) {
                undo(said);
            } else {
                learn(new Correction(said, correction.meant));
            }
        }
    }

    private static boolean has(String text, String words) {
        return (" " + String.join(" ", words(text)) + " ").contains(" " + words + " ");
    }

    // Finding corrections

    /** The words in lower case, without the marks around them. */
    static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        for (String part : text.replace('\u2019', '\'').toLowerCase(Locale.ROOT).split("[\\s\u00a0]+")) {
            String word = bare(part);
            if (!word.isEmpty()) {
                words.add(word);
            }
        }
        return words;
    }

    /** The comma or question mark behind a word, or nothing. */
    private static String mark(String part) {
        return part.endsWith(",") ? "," : part.endsWith("?") ? "?" : "";
    }

    private static String bare(String part) {
        return part.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
    }

    /**
     * What someone changed in some written words so that it still sounds alike. Everything around these words can be different by
     * now.
     */
    static List<Correction> corrections(String written, String before, String field) {
        List<String> spoken = words(written), then = words(before), now = new ArrayList<>(words(field));
        int size = spoken.size();
        // The start of the text is a place that can be recognized as well
        List<String> old = new ArrayList<>(then.subList(Math.max(0, then.size() - 3), then.size()));
        if (then.size() <= 3) {
            old.add(0, LearnedWords.START);
        }
        now.add(0, LearnedWords.START);
        int lead = old.size();
        old.addAll(spoken);
        if (size == 0) {
            return Collections.emptyList();
        }

        // The cheapest way to turn the old words into some of those that are there now
        double[][] cost = new double[old.size() + 1][now.size() + 1];
        for (int i = 1; i <= old.size(); i++) {
            cost[i][0] = i * MISSING;
            for (int j = 1; j <= now.size(); j++) {
                cost[i][j] = Math.min(cost[i - 1][j - 1] + change(old.get(i - 1), now.get(j - 1)),
                        MISSING + Math.min(cost[i - 1][j], cost[i][j - 1]));
            }
        }
        int end = 0;
        for (int j = 1; j <= now.size(); j++) {
            if (cost[old.size()][j] <= cost[old.size()][end]) {
                end = j;
            }
        }
        // Where each old word went, or -1
        int[] same = new int[old.size()];
        Arrays.fill(same, -1);
        int start = end, kept = 0;
        for (int i = old.size(); i > 0 && start > 0; ) {
            double here = cost[i][start], step = change(old.get(i - 1), now.get(start - 1));
            if (here == cost[i - 1][start - 1] + step) {
                i--;
                start--;
                if (step == 0) {
                    same[i] = start;
                    kept += i >= lead ? 1 : 0;
                }
            } else if (here == MISSING + cost[i - 1][start]) {
                i--;
            } else {
                start--;
            }
        }
        if (size - kept > Math.max(MAX_WORDS, size / 2)) {
            // It says something else now
            return Collections.emptyList();
        }

        List<Correction> found = new ArrayList<>();
        for (int i = lead; i < old.size(); i++) {
            if (same[i] >= 0) {
                continue;
            }
            int from = i;
            while (from > 0 && same[from - 1] < 0) {
                from--;
            }
            while (i < old.size() && same[i] < 0) {
                i++;
            }
            boolean isLast = i == old.size();
            if (from == 0 && isLast || from < lead && from > 0) {
                // Nothing says that this is still the same place, or what was there before was changed too
                continue;
            }
            int nowFrom = from == 0 ? start : same[from - 1] + 1, nowTo = isLast ? Math.max(end, nowFrom) : same[i];
            if (isLast) {
                // The words that follow can belong to it, or be new
                double best = 2;
                for (int to = nowFrom + 1; to <= Math.min(now.size(), nowFrom + MAX_WORDS); to++) {
                    double difference = difference(join(old, from, i), join(now, nowFrom, to));
                    if (difference < best) {
                        best = difference;
                        nowTo = to;
                    }
                }
            }
            if (i - from > MAX_WORDS || nowTo - nowFrom > MAX_WORDS || nowTo <= nowFrom) {
                continue;
            }
            String heard = join(old, from, i), meant = join(now, nowFrom, nowTo);
            boolean isCutOff = nowTo == now.size() && heard.startsWith(meant);
            if (!isCutOff && !meant.contains(LearnedWords.START) && !heard.contains(LearnedWords.START)
                    && difference(heard, meant) <= MAX_DIFFERENCE) {
                found.add(new Correction(heard, meant));
            }
        }
        return found;
    }

    private static String join(List<String> words, int from, int to) {
        return String.join(" ", words.subList(from, to));
    }

    private static double change(String old, String now) {
        return old.equals(now) ? 0 : 0.5 + 0.5 * difference(old, now);
    }

    /** How different two texts sound, from 0 to 1. Only roughly, by their letters. */
    static double difference(String one, String other) {
        String a = letters(one), b = letters(other);
        if (a.isEmpty() || b.isEmpty()) {
            return 1;
        }
        double[] row = new double[b.length() + 1];
        for (int j = 1; j <= b.length(); j++) {
            row[j] = row[j - 1] + alone(b, j - 1);
        }
        for (int i = 1; i <= a.length(); i++) {
            double diagonal = row[0];
            row[0] += alone(a, i - 1);
            for (int j = 1; j <= b.length(); j++) {
                double replaced = diagonal + swap(a.charAt(i - 1), b.charAt(j - 1));
                diagonal = row[j];
                row[j] = Math.min(replaced, Math.min(row[j] + alone(a, i - 1), row[j - 1] + alone(b, j - 1)));
            }
        }
        return row[b.length()] / Math.max(a.length(), b.length());
    }

    private static String letters(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (!Character.isLetterOrDigit(text.charAt(i))) {
                return text.replaceAll("[^\\p{L}\\p{N}]", "");
            }
        }
        return text;
    }

    /** Vowels and the second of two equal letters are hardly heard. */
    private static double alone(String text, int at) {
        char c = text.charAt(at);
        return VOWELS.indexOf(c) >= 0 || at > 0 && text.charAt(at - 1) == c ? 0.5 : 1;
    }

    private static double swap(char a, char b) {
        if (a == b) {
            return 0;
        }
        for (String alike : ALIKE) {
            if (alike.indexOf(a) >= 0 && alike.indexOf(b) >= 0) {
                return 0.5;
            }
        }
        return 1;
    }

    // Using them

    /**
     * The user's own word in place of one that the recognizer wasn't certain about, if it sounds like that, or else the same word.
     * The numbers come from recordings of many speakers, where they fixed 38 words and broke none.
     *
     * @param certainty from 0 to 1
     * @param own       rare words that the user uses, in lower case
     */
    static String own(String heard, float certainty, Collection<String> own, WordPredictor predictor) {
        String word = bare(heard).toLowerCase(Locale.ROOT);
        // Names and the like are often misheard as other rare words, but common words are mostly right
        boolean isCommon = predictor.areCommon(List.of(word), COMMON);
        if (certainty >= (isCommon ? 0.4 : 0.9) || word.length() < 3 || own.contains(word)) {
            return heard;
        }
        String best = null;
        double least = isCommon ? 0.2 : 0.3;
        for (String other : own) {
            if (other.length() >= SHORTEST_OWN && !isSameWord(word, other)) {
                double difference = difference(word, other);
                if (difference <= least && (best == null || difference < least)) {
                    best = other;
                    least = difference;
                }
            }
        }
        return best == null ? heard : best + mark(heard);
    }

    /** Whether they only differ by an s, which is easily heard wrong but says nothing about the word. */
    private static boolean isSameWord(String one, String other) {
        String shorter = one.length() < other.length() ? one : other, longer = shorter.equals(one) ? other : one;
        return longer.equals(shorter + "s") || longer.equals(shorter + "'s")
                || longer.replace("'", "").equals(shorter.replace("'", ""));
    }

    /**
     * Puts what was probably meant in place of what was heard.
     *
     * @param before the words in front of it, oldest first
     */
    synchronized String fix(String heard, List<String> before, WordPredictor predictor) {
        if (known.isEmpty()) {
            return heard;
        }
        List<String> parts = new ArrayList<>(Arrays.asList(heard.split(" ")));
        List<String> sentence = new ArrayList<>(before);
        for (int at = 0; at < parts.size(); at++) {
            for (int count = Math.min(MAX_WORDS, parts.size() - at); count > 0; count--) {
                String last = parts.get(at + count - 1);
                String mark = mark(last);
                String words = String.join(" ", parts.subList(at, at + count));
                words = words.substring(0, words.length() - mark.length());
                Known entry = known.get(words.toLowerCase(Locale.ROOT));
                if (entry != null) {
                    String next = mark.isEmpty() && at + count < parts.size() ? bare(parts.get(at + count)) : "";
                    if (isLikely(words.toLowerCase(Locale.ROOT), entry, sentence, next.toLowerCase(Locale.ROOT), predictor)) {
                        parts.subList(at, at + count).clear();
                        parts.add(at, entry.meant + mark);
                        break;
                    }
                }
            }
            sentence.addAll(words(parts.get(at)));
        }
        return String.join(" ", parts);
    }

    private static boolean isLikely(String heard, Known entry, List<String> before, String next, WordPredictor predictor) {
        List<String> old = Arrays.asList(heard.split(" ")), now = Arrays.asList(entry.meant.split(" "));
        // Between two common words, such as "there" and "their", what is around them decides
        double trust = predictor.areCommon(old, COMMON) && predictor.areCommon(now, COMMON)
                ? entry.count - 4 : 3 + 0.7 * (entry.count - USES);
        // Rare in English doesn't mean rare for someone who has said it several times
        double least = predictor.chanceOfRank(COMMON);
        return chance(now, before, next, least, predictor) + trust
                > chance(old, before, next, Double.NEGATIVE_INFINITY, predictor);
    }

    /**
     * How likely these words are, and the next one after them, as a natural logarithm.
     *
     * @param least how likely each of the words is at least
     */
    private static double chance(List<String> words, List<String> before, String next, double least, WordPredictor predictor) {
        List<String> sentence = new ArrayList<>(before);
        double chance = 0;
        for (String word : words) {
            chance += Math.max(least, predictor.chances(sentence, Collections.singletonList(word))[0]);
            sentence.add(word);
        }
        return next.isEmpty() ? chance : chance + predictor.chances(sentence, Collections.singletonList(next))[0];
    }

    // Files

    synchronized JSONObject toJson() throws JSONException {
        JSONObject words = new JSONObject(), marks = new JSONObject();
        for (Map.Entry<String, Known> entry : known.entrySet()) {
            words.put(entry.getKey(), new JSONObject().put("meant", entry.getValue().meant).put("count", entry.getValue().count));
        }
        for (Integer mark : seen.keySet()) {
            marks.put(mark.toString(), true);
        }
        return new JSONObject().put("salt", salt).put("known", words).put("seen", marks);
    }

    synchronized void read(JSONObject json) throws JSONException {
        forget();
        salt = json.getString("salt");
        JSONObject words = json.getJSONObject("known");
        for (Iterator<String> i = words.keys(); i.hasNext(); ) {
            String heard = i.next();
            JSONObject entry = words.getJSONObject(heard);
            known.put(heard, new Known(entry.getString("meant"), entry.getInt("count")));
        }
        for (Iterator<String> i = json.getJSONObject("seen").keys(); i.hasNext(); ) {
            seen.put(Integer.valueOf(i.next()), true);
        }
    }

    synchronized void forget() {
        known.clear();
        seen.clear();
        salt = UUID.randomUUID().toString();
    }
}
