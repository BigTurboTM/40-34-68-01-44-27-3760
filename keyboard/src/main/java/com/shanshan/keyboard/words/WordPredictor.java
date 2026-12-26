package com.shanshan.keyboard.words;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Guesses the word that is being typed, or the next one, from the two before it: how often they follow each
 * other in English, and how often someone has typed them that way.
 */
public final class WordPredictor {
    /** How much someone's own words can count for. */
    private static final double MAX_OWN_WEIGHT = 0.6;
    /** They count for half of that after this many words, or after this many right after the one or two before. */
    private static final double HALF_AFTER = 1000, HALF_AFTER_ONE = 8, HALF_AFTER_TWO = 2;
    private static final Set<String> NAMES = new HashSet<>(Arrays.asList("monday", "tuesday", "wednesday", "thursday",
            "friday", "saturday", "sunday", "january", "february", "april", "june", "july", "september", "october",
            "november", "december", "english", "american"));
    /** A word that is at least this likely can be offered in a place of its own, if it saves this many letters. */
    private static final double SURE = 0.6;
    private static final int MIN_LETTERS_SAVED = 2;

    public static final class Guesses {
        /** The likeliest first. */
        public final List<String> words;
        /** Whether the first one is probably right. */
        public final boolean isSure;

        private Guesses(List<String> words, boolean isSure) {
            this.words = words;
            this.isSure = isSure;
        }
    }

    private final WordModel model;
    private final LearnedWords learned;

    WordPredictor(WordModel model, LearnedWords learned) {
        this.model = model;
        this.learned = learned;
    }

    /** Says how likely words are at one place in a text. Hold the lock of the learned words while using it. */
    private final class Place {
        private final int afterOne, afterTwo;
        private final LearnedWords.Followers own = learned.words(), ownAfterOne, ownAfterTwo;
        private final double ownWeight;

        Place(List<String> before) {
            String last = null, first = null;
            if (before != null) {
                int size = before.size();
                last = size == 0 ? LearnedWords.START : before.get(size - 1).toLowerCase(Locale.ROOT);
                first = size == 0 ? null : size == 1 ? LearnedWords.START : before.get(size - 2).toLowerCase(Locale.ROOT);
            }
            int lastNumber = last == null ? WordModel.UNKNOWN : model.find(last);
            afterOne = model.groupAfter(lastNumber);
            afterTwo = first == null ? WordModel.UNKNOWN : model.groupAfter(model.find(first), lastNumber);
            ownAfterOne = last == null ? null : learned.after(last);
            ownAfterTwo = first == null ? null : learned.after(first + " " + last);
            ownWeight = MAX_OWN_WEIGHT * Math.max(weight(own, HALF_AFTER),
                    Math.max(weight(ownAfterOne, HALF_AFTER_ONE), weight(ownAfterTwo, HALF_AFTER_TWO)));
        }

        private double weight(LearnedWords.Followers group, double half) {
            return group == null ? 0 : group.total / (group.total + half);
        }

        double chance(String word, int number) {
            double anywhere = model.share(number);
            double chance = model.share(afterTwo, number, model.share(afterOne, number, anywhere));
            if (ownWeight == 0) {
                return chance;
            }
            double ownChance = share(ownAfterTwo, word, share(ownAfterOne, word, share(own, word, anywhere)));
            return (1 - ownWeight) * chance + ownWeight * ownChance;
        }

        /** How likely any word with this start is. All shares are sums, so they can be added up group by group. */
        double chanceOfStart(String start) {
            int from = model.placeOf(start), to = model.placeOf(start + '~');
            double anywhere = model.shareOfPlaces(from, to);
            double chance = model.shareOfPlaces(afterTwo, from, to, model.shareOfPlaces(afterOne, from, to, anywhere));
            if (ownWeight == 0) {
                return chance;
            }
            double ownChance = shareOfStart(ownAfterTwo, start,
                    shareOfStart(ownAfterOne, start, shareOfStart(own, start, anywhere)));
            return (1 - ownWeight) * chance + ownWeight * ownChance;
        }

        private double shareOfStart(LearnedWords.Followers group, String start, double otherwise) {
            if (group == null) {
                return otherwise;
            }
            int count = 0;
            for (Map.Entry<String, Integer> word : group.counts.entrySet()) {
                if (word.getKey().startsWith(start)) {
                    count += word.getValue();
                }
            }
            int different = group.counts.size();
            return different == 0 ? otherwise : (count + different * otherwise) / (group.total + different);
        }

        private double share(LearnedWords.Followers group, String word, double otherwise) {
            if (group == null) {
                return otherwise;
            }
            Integer count = group.counts.get(word);
            int different = group.counts.size();
            return ((count == null ? 0 : count) + different * otherwise) / (group.total + different);
        }
    }

    /**
     * @param before  the words before it in this sentence, oldest first, or null if they aren't known
     * @param start   the letters of the word so far, or nothing for the next word
     * @param capital whether the next word starts with a capital, if there are no letters yet
     */
    Guesses predict(List<String> before, String start, boolean capital, int limit) {
        String prefix = start.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        boolean sure = false;
        synchronized (learned) {
            Place place = new Place(before);
            Map<String, Double> chances = new HashMap<>();

            // Every word with this start, or the most common ones if anything is possible
            int from = model.placeOf(prefix), to = model.placeOf(prefix + '~');
            if (prefix.isEmpty()) {
                for (int number = 1; number < Math.min(50, model.size()); number++) {
                    chances.put(model.word(number), place.chance(model.word(number), number));
                }
            } else {
                for (int at = from; at < to; at++) {
                    int number = model.atPlace(at);
                    chances.put(model.word(number), place.chance(model.word(number), number));
                }
            }
            for (int group : new int[] {place.afterOne, place.afterTwo}) {
                for (int at = model.groupStart(group); prefix.isEmpty() && at < model.groupEnd(group); at++) {
                    int number = model.follower(at);
                    chances.put(model.word(number), place.chance(model.word(number), number));
                }
            }
            for (LearnedWords.Followers own : Arrays.asList(place.own, place.ownAfterOne, place.ownAfterTwo)) {
                if (own != null) {
                    for (String word : own.counts.keySet()) {
                        if (word.startsWith(prefix) && !chances.containsKey(word)) {
                            chances.put(word, place.chance(word, model.find(word)));
                        }
                    }
                }
            }
            // Of all words, or of those with this start
            double all = 1;
            if (!prefix.isEmpty()) {
                all = 0;
                for (double chance : chances.values()) {
                    all += chance;
                }
            }
            chances.remove(prefix);

            while (result.size() < limit && !chances.isEmpty()) {
                String best = null;
                double bestChance = -1;
                for (Map.Entry<String, Double> word : chances.entrySet()) {
                    if (word.getValue() > bestChance || word.getValue() == bestChance && word.getKey().compareTo(best) < 0) {
                        best = word.getKey();
                        bestChance = word.getValue();
                    }
                }
                chances.remove(best);
                if (result.isEmpty()) {
                    sure = bestChance >= SURE * all && best.length() - prefix.length() >= MIN_LETTERS_SAVED;
                }
                result.add(best);
            }
        }

        boolean upperCase = start.isEmpty() ? capital : Character.isUpperCase(start.charAt(0));
        boolean allUpperCase = start.length() > 1 && start.equals(start.toUpperCase(Locale.ROOT)) && !start.startsWith("I'");
        for (int i = 0; i < result.size(); i++) {
            String word = learned.form(result.get(i));
            if (upperCase || word.equals("i") || word.startsWith("i'") || NAMES.contains(word)) {
                word = Character.toUpperCase(word.charAt(0)) + word.substring(1);
            }
            result.set(i, allUpperCase ? word.toUpperCase(Locale.ROOT) : word);
        }
        return new Guesses(result, sure);
    }

    /** How likely words are after these ones, as natural logarithms. */
    double[] chances(List<String> before, List<String> words) {
        synchronized (learned) {
            Place place = new Place(before);
            double[] result = new double[words.size()];
            for (int i = 0; i < result.length; i++) {
                result[i] = Math.log(place.chance(words.get(i), model.find(words.get(i))));
            }
            return result;
        }
    }

    /**
     * How likely each of these letters comes next in a word. Quick enough for every touch.
     *
     * @param start the letters of the word so far
     * @return shares of 1, or null if no word starts like this
     */
    double[] nextLetters(List<String> before, String start, char[] letters) {
        String prefix = start.toLowerCase(Locale.ROOT);
        synchronized (learned) {
            Place place = new Place(before);
            double all = place.chanceOfStart(prefix);
            if (all <= 0) {
                return null;
            }
            double[] result = new double[letters.length];
            for (int i = 0; i < letters.length; i++) {
                result[i] = place.chanceOfStart(prefix + letters[i]) / all;
            }
            return result;
        }
    }
}
