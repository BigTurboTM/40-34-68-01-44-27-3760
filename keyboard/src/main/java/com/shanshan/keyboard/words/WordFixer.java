package com.shanshan.keyboard.words;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds what someone probably meant to type on a touch keyboard. Mistakes that thumbs make, such as
 * hitting the key next to the right one or swapping two letters, count less than others.
 */
public final class WordFixer {
    private static final int MAX_LENGTH = 20;
    /** How much a mistake weighs against how likely the word is at this place. */
    private static final float MISTAKE_WEIGHT = 13;
    /** Rarer words count as known, but nobody is likely to have meant them. */
    private static final int MAX_SUGGESTED_RANK = 45000;
    /** Leave out suggestions that are this much worse than the best one. */
    private static final float MAX_BEHIND_BEST = 8;

    private static final String[] KEY_ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final boolean[][] NEIGHBORS = new boolean[128][128];

    static {
        // Rows are shifted by half a key, and the lowest by another whole one because of Shift
        float[] shift = {0, 0.5f, 1.5f};
        for (int r1 = 0; r1 < KEY_ROWS.length; r1++) {
            for (int r2 = 0; r2 < KEY_ROWS.length; r2++) {
                for (int c1 = 0; c1 < KEY_ROWS[r1].length(); c1++) {
                    for (int c2 = 0; c2 < KEY_ROWS[r2].length(); c2++) {
                        float dx = Math.abs(c1 + shift[r1] - c2 - shift[r2]);
                        NEIGHBORS[KEY_ROWS[r1].charAt(c1)][KEY_ROWS[r2].charAt(c2)] =
                                r1 == r2 ? dx == 1 : Math.abs(r1 - r2) == 1 && dx < 1;
                    }
                }
            }
        }
    }

    private static final class Candidate implements Comparable<Candidate> {
        final String word;
        final float cost;
        double score;

        Candidate(String word, float cost) {
            this.word = word;
            this.cost = cost;
        }

        @Override
        public int compareTo(Candidate other) {
            return Double.compare(score, other.score);
        }
    }

    /** Words by their position in the list, the most common first. */
    private final Map<String, Integer> ranks = new HashMap<>();
    private final List<List<String>> byLength = new ArrayList<>();

    private LearnedWords learned;
    private WordPredictor predictor;

    /** @param words one word in lower case per line, the most common first */
    WordFixer(InputStream words) throws IOException {
        for (int i = 0; i <= MAX_LENGTH; i++) {
            byLength.add(new ArrayList<>());
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(words, StandardCharsets.US_ASCII));
        for (String word; (word = reader.readLine()) != null; ) {
            if (!word.isEmpty() && word.length() <= MAX_LENGTH && ranks.put(word, ranks.size()) == null) {
                byLength.get(word.length()).add(word);
            }
        }
    }

    /** Call it before any other method. Takes someone's own words, and what is likely after other words. */
    void setContext(LearnedWords learned, WordPredictor predictor) {
        this.learned = learned;
        this.predictor = predictor;
    }

    /** Whether the dictionary has this word, in lower case. */
    boolean isInDictionary(String word) {
        return ranks.containsKey(word);
    }

    /**
     * @param before the words before it in this sentence, oldest first, or null if they aren't known
     * @param typed  letters and apostrophes
     * @return the most likely words first, or nothing if the word is fine or too unusual to guess
     */
    List<String> suggest(List<String> before, String typed, int limit) {
        String word = typed.toLowerCase();
        if (typed.equals("i") || typed.startsWith("i'") && isInDictionary(word)) {
            return Collections.singletonList('I' + typed.substring(1));
        }
        if (word.length() > MAX_LENGTH || !hasWordCase(typed) || isKnown(word)) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        String marked = withApostrophe(word);
        if (marked != null) {
            result.add(withCaseOf(typed, marked));
        }
        if (word.length() < 3) {
            return result;
        }
        float maxCost = word.length() == 3 ? 0.7f : word.length() == 4 ? 1.1f : word.length() <= 7 ? 1.6f : 2.2f;
        List<Candidate> found = new ArrayList<>();
        for (int length = Math.max(2, word.length() - 2); length <= Math.min(MAX_LENGTH, word.length() + 2); length++) {
            for (String candidate : byLength.get(length)) {
                int rank = ranks.get(candidate);
                if (rank > MAX_SUGGESTED_RANK) {
                    break;
                }
                float cost = mistakes(word, candidate, maxCost);
                if (cost <= maxCost) {
                    found.add(new Candidate(candidate, cost));
                }
            }
        }
        for (String candidate : learned.newWords()) {
            float cost = Math.abs(candidate.length() - word.length()) > 2 ? Float.MAX_VALUE : mistakes(word, candidate, maxCost);
            if (cost <= maxCost) {
                found.add(new Candidate(candidate, cost));
            }
        }
        List<String> meant = new ArrayList<>();
        for (Candidate candidate : found) {
            meant.add(candidate.word);
        }
        double[] chances = predictor.chances(before, meant);
        for (int i = 0; i < chances.length; i++) {
            found.get(i).score = found.get(i).cost * MISTAKE_WEIGHT - chances[i];
        }
        Collections.sort(found);
        for (Candidate candidate : found) {
            if (result.size() == limit || candidate.score > found.get(0).score + MAX_BEHIND_BEST) {
                break;
            }
            if (!candidate.word.equals(marked)) {
                result.add(withCaseOf(typed, learned.form(candidate.word)));
            }
        }
        return result;
    }

    /** Whether this fix is sure enough to be made without asking. */
    public static boolean isCertain(String typed, String fix) {
        return isOnlyCase(typed, fix) || isOnlyApostrophe(typed, fix);
    }

    /** Whether a capital "I" is all that is missing. */
    public static boolean isOnlyCase(String typed, String fix) {
        return fix.equalsIgnoreCase(typed);
    }

    /** Whether the right letters were typed and only an apostrophe is missing. */
    private static boolean isOnlyApostrophe(String typed, String fix) {
        return fix.length() == typed.length() + 1 && fix.replace("'", "").equalsIgnoreCase(typed.replace("'", ""));
    }

    /** The word with the apostrophe that it lacks, or null. */
    private String withApostrophe(String word) {
        for (int i = 1; i < word.length(); i++) {
            String marked = word.substring(0, i) + '\'' + word.substring(i);
            if (ranks.containsKey(marked)) {
                return marked;
            }
        }
        return null;
    }

    /** Names such as "iPhone" and "USB" are not typos. */
    private static boolean hasWordCase(String word) {
        return word.substring(1).equals(word.substring(1).toLowerCase());
    }

    /** Whether a word in lower case is in the dictionary or one of someone's own. */
    boolean isKnown(String word) {
        return isInDictionary(word) || learned.contains(word)
                || word.endsWith("'s") && (isInDictionary(word.substring(0, word.length() - 2))
                || learned.contains(word.substring(0, word.length() - 2)));
    }

    private static String withCaseOf(String typed, String word) {
        return Character.isUpperCase(typed.charAt(0)) || word.startsWith("i'")
                ? Character.toUpperCase(word.charAt(0)) + word.substring(1) : word;
    }

    private static boolean areNeighbors(char a, char b) {
        return a < 128 && b < 128 && NEIGHBORS[a][b];
    }

    /** The cost of the mistakes that turn the meant word into the typed one, or more than max. */
    static float mistakes(String typed, String meant, float max) {
        int n = typed.length(), m = meant.length();
        float lastBest = 0;
        float[] beforeLast = new float[m + 1], last = new float[m + 1], row = new float[m + 1];
        for (int j = 1; j <= m; j++) {
            last[j] = last[j - 1] + missing(meant, j - 1);
        }
        for (int i = 1; i <= n; i++) {
            char t = typed.charAt(i - 1);
            row[0] = last[0] + extra(typed, i - 1);
            float best = row[0];
            for (int j = 1; j <= m; j++) {
                char c = meant.charAt(j - 1);
                float cost = last[j - 1] + (t == c ? 0 : areNeighbors(t, c) ? 0.6f : 1);
                cost = Math.min(cost, last[j] + extra(typed, i - 1));
                cost = Math.min(cost, row[j - 1] + missing(meant, j - 1));
                if (i > 1 && j > 1 && t == meant.charAt(j - 2) && typed.charAt(i - 2) == c && t != c) {
                    cost = Math.min(cost, beforeLast[j - 2] + 0.5f);
                }
                row[j] = cost;
                best = Math.min(best, cost);
            }
            // Two swapped letters continue from the row before the last one
            if (Math.min(best, lastBest) > max) {
                return best;
            }
            lastBest = best;
            float[] spare = beforeLast;
            beforeLast = last;
            last = row;
            row = spare;
            Arrays.fill(row, 0);
        }
        return last[m];
    }

    /** A letter too many costs less if it is doubled or next to the one before or after it. */
    private static float extra(String typed, int at) {
        char c = typed.charAt(at);
        for (int other = at - 1; other <= at + 1; other += 2) {
            if (other >= 0 && other < typed.length()
                    && (typed.charAt(other) == c || areNeighbors(c, typed.charAt(other)))) {
                return 0.6f;
            }
        }
        return 1;
    }

    /** A letter too few costs less if it is the second of two, or an apostrophe. */
    private static float missing(String meant, int at) {
        char c = meant.charAt(at);
        return c == '\'' ? 0.2f : at > 0 && meant.charAt(at - 1) == c ? 0.5f : 0.9f;
    }
}
