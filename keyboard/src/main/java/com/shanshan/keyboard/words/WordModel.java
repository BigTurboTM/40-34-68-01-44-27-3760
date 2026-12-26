package com.shanshan.keyboard.words;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * How often words follow one or two others in English, from word-model-en.bin. scripts/word-model in the
 * repository makes that file and describes it. Words are known by their number here, the most common first.
 */
final class WordModel {
    /** Stands for what is before the first word of a sentence. */
    static final int START = 0;
    static final int UNKNOWN = -1;

    /** A word that isn't in the model counts as this many uses, and the model as this many more. */
    private static final double UNKNOWN_COUNT = 0.01, MORE = 1000;

    private final String[] words;
    private final Map<String, Integer> numbers;
    private final float[] counts;
    private final double total;
    /** The numbers of the words in alphabetical order, and where each word is there. */
    private final int[] alphabet, places;
    /** How common the words before each place in alphabetical order are, together. */
    private final double[] sums;

    /**
     * The words that follow the word n are those from starts[n] to starts[n + 1], by number. Every such pair
     * is a group itself, for the words that follow both.
     */
    private final int[] starts;
    private final float[] totals;
    private final char[] followers;
    private final byte[] followerCounts;
    private static final float[] COUNTS = new float[256];

    static {
        for (int i = 0; i < COUNTS.length; i++) {
            COUNTS[i] = (float) Math.pow(2, i / 12f);
        }
    }

    WordModel(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1 << 21);
        byte[] buffer = new byte[1 << 16];
        for (int count; (count = in.read(buffer)) > 0; ) {
            bytes.write(buffer, 0, count);
        }
        ByteBuffer data = ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        if (data.remaining() < 16 || data.getInt() != 0x0A314D57) {
            throw new IOException("This is not a word model");
        }
        int wordCount = data.getInt(), pairs = data.getInt(), threes = data.getInt();

        words = new String[wordCount];
        numbers = new HashMap<>(wordCount * 2);
        for (int i = 0; i < wordCount; i++) {
            int start = data.position(), end = start;
            while (data.get(end) != '\n') {
                end++;
            }
            words[i] = new String(data.array(), start, end - start, StandardCharsets.US_ASCII);
            numbers.put(words[i], i);
            data.position(end + 1);
        }
        counts = new float[wordCount];
        double sum = 0;
        for (int i = 0; i < wordCount; i++) {
            float count = COUNTS[data.get() & 0xFF];
            counts[i] = i == START ? 0 : count;
            sum += counts[i];
        }
        total = sum;

        starts = new int[wordCount + pairs + 1];
        for (int i = 0; i < wordCount + pairs; i++) {
            int count = 0, shift = 0;
            byte part;
            do {
                part = data.get();
                count |= (part & 127) << shift;
                shift += 7;
            } while (part < 0);
            starts[i + 1] = starts[i] + count;
        }
        followers = new char[pairs + threes];
        data.asCharBuffer().get(followers);
        data.position(data.position() + 2 * followers.length);
        followerCounts = new byte[followers.length];
        data.get(followerCounts);
        totals = new float[wordCount + pairs];
        for (int i = 0; i < totals.length; i++) {
            for (int at = starts[i]; at < starts[i + 1]; at++) {
                totals[i] += COUNTS[followerCounts[at] & 0xFF];
            }
        }

        String[] sorted = Arrays.copyOfRange(words, 1, wordCount);
        Arrays.sort(sorted);
        alphabet = new int[sorted.length];
        places = new int[wordCount];
        places[START] = -1;
        for (int i = 0; i < sorted.length; i++) {
            alphabet[i] = numbers.get(sorted[i]);
            places[alphabet[i]] = i;
        }
        sums = new double[sorted.length + 1];
        for (int i = 0; i < sorted.length; i++) {
            sums[i + 1] = sums[i] + counts[alphabet[i]];
        }
    }

    int find(String word) {
        Integer number = numbers.get(word);
        return number == null ? UNKNOWN : number;
    }

    String word(int number) {
        return words[number];
    }

    /** The group of words that follow this one, or UNKNOWN. */
    int groupAfter(int word) {
        return word == UNKNOWN ? UNKNOWN : word;
    }

    /** The group of words that follow these two, or UNKNOWN. */
    int groupAfter(int first, int second) {
        int at = first == UNKNOWN || second <= START ? -1 : findIn(first, second);
        return at < 0 ? UNKNOWN : words.length + at;
    }

    private int findIn(int group, int word) {
        int at = Arrays.binarySearch(followers, starts[group], starts[group + 1], (char) word);
        return at < 0 ? -1 : at;
    }

    int groupStart(int group) {
        return group == UNKNOWN ? 0 : starts[group];
    }

    int groupEnd(int group) {
        return group == UNKNOWN ? 0 : starts[group + 1];
    }

    int follower(int at) {
        return followers[at];
    }

    /** How likely a word is anywhere. */
    double share(int word) {
        return ((word == UNKNOWN ? 0 : counts[word]) + UNKNOWN_COUNT) / (total + MORE);
    }

    /**
     * How likely a word is in a group, as far as the group is big enough to say (Witten and Bell).
     *
     * @param otherwise how likely it is without looking at the group
     */
    double share(int group, int word, double otherwise) {
        if (group == UNKNOWN || starts[group] == starts[group + 1]) {
            return otherwise;
        }
        int at = word == UNKNOWN ? -1 : findIn(group, word);
        int different = starts[group + 1] - starts[group];
        return ((at < 0 ? 0 : COUNTS[followerCounts[at] & 0xFF]) + different * otherwise) / (totals[group] + different);
    }

    /** How likely the words from one place in alphabetical order to before another are anywhere, together. */
    double shareOfPlaces(int from, int to) {
        return (sums[to] - sums[from]) / (total + MORE);
    }

    /** The same in a group. */
    double shareOfPlaces(int group, int from, int to, double otherwise) {
        if (group == UNKNOWN || starts[group] == starts[group + 1]) {
            return otherwise;
        }
        double sum = 0;
        for (int at = starts[group]; at < starts[group + 1]; at++) {
            int place = places[followers[at]];
            if (place >= from && place < to) {
                sum += COUNTS[followerCounts[at] & 0xFF];
            }
        }
        int different = starts[group + 1] - starts[group];
        return (sum + different * otherwise) / (totals[group] + different);
    }

    /** The place of the first word in alphabetical order that is not before this text. */
    int placeOf(String text) {
        int from = 0, to = alphabet.length;
        while (from < to) {
            int middle = (from + to) / 2;
            if (words[alphabet[middle]].compareTo(text) < 0) {
                from = middle + 1;
            } else {
                to = middle;
            }
        }
        return from;
    }

    int place(int word) {
        return places[word];
    }

    int atPlace(int place) {
        return alphabet[place];
    }

    int size() {
        return words.length;
    }
}
