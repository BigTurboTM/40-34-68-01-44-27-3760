package com.shanshan.keyboard.words;

import java.util.ArrayList;
import java.util.List;

/** The text before the cursor, and the words in it. Never changes. */
public final class Passage {
    /** A word, by where it starts and ends in the text. */
    public static final class Word {
        public final String text;
        public final int start, end;

        public Word(String text, int start, int end) {
            this.text = text;
            this.start = start;
            this.end = end;
        }
    }

    private static final String AFTER_WORD = ".,!?;:)\"\u201d", BEFORE_WORD = "(\"\u201c", ENDS = ".!?\n";

    public final String text;
    /** False if there may be letters right before the text, so that its first word is only a part of one. */
    public final boolean startsText;

    public Passage(String text, boolean startsText) {
        // Other keyboards and apps make them curly
        this.text = text.replace('\u2019', '\'');
        this.startsText = startsText;
    }

    public int length() {
        return text.length();
    }

    /** The same with other text from here on. */
    public Passage with(int from, String rest) {
        return new Passage(text.substring(0, from) + rest, startsText);
    }

    public boolean contains(Word word) {
        return word.end <= text.length() && text.substring(word.start, word.end).equals(word.text);
    }

    /** The words that have something after them, the newest first. Addresses, file names and the like are not words. */
    public List<Word> finishedWords() {
        List<Word> words = new ArrayList<>();
        int end = text.length();
        while (end > 0) {
            int start = partStart(end);
            Word word = wordBetween(start, end);
            // Without anything after it, the word at the cursor isn't finished
            if (word != null && word.end < text.length()) {
                words.add(word);
            }
            end = start - 1;
        }
        return words;
    }

    /** The word that is being typed, empty if the next key starts one, or null if this is something else. */
    public Word wordAtCursor() {
        int end = text.length();
        if (end == 0 ? startsText : isSpace(text.charAt(end - 1)) || BEFORE_WORD.indexOf(text.charAt(end - 1)) >= 0) {
            return new Word("", end, end);
        }
        Word word = end == 0 ? null : wordBetween(partStart(end), end);
        return word != null && word.end == end ? word : null;
    }

    /** The words of the same sentence before this one, oldest first, or null if the one right before it isn't known. */
    public List<String> sentenceBefore(Word word) {
        List<String> words = new ArrayList<>();
        int end = word.start;
        while (true) {
            while (end > 0 && isSpace(text.charAt(end - 1)) && text.charAt(end - 1) != '\n') {
                end--;
            }
            if (end == 0 && startsText || end > 0 && ENDS.indexOf(text.charAt(end - 1)) >= 0) {
                return words;
            }
            int start = partStart(end);
            Word before = end == 0 ? null : wordBetween(start, end);
            if (before == null || before.end != end) {
                return words.isEmpty() ? null : words;
            }
            words.add(0, before.text);
            end = start;
        }
    }

    /** Where the part without spaces starts that ends here. */
    private int partStart(int end) {
        int start = end;
        while (start > 0 && !isSpace(text.charAt(start - 1))) {
            start--;
        }
        return start;
    }

    /** The word in a part without spaces, or null if the part is something else. */
    private Word wordBetween(int start, int end) {
        if (start == 0 && !startsText) {
            return null;
        }
        while (start < end && BEFORE_WORD.indexOf(text.charAt(start)) >= 0) {
            start++;
        }
        while (start < end && AFTER_WORD.indexOf(text.charAt(end - 1)) >= 0) {
            end--;
        }
        boolean hasLetter = false;
        for (int i = start; i < end; i++) {
            if (!isInWord(text.charAt(i))) {
                return null;
            }
            hasLetter |= text.charAt(i) != '\'';
        }
        return hasLetter ? new Word(text.substring(start, end), start, end) : null;
    }

    /** Whether there are spaces around the word, with punctuation after it at most. The first letter of "i.e." isn't a word. */
    public boolean standsAlone(Word word) {
        int at = word.end;
        while (at < text.length() && AFTER_WORD.indexOf(text.charAt(at)) >= 0) {
            at++;
        }
        return at < text.length() && isSpace(text.charAt(at)) && partStart(word.end) == word.start;
    }

    /** Whether nothing but spaces, punctuation and an unfinished word comes after the word. */
    public boolean isLast(Word word) {
        int at = word.end;
        while (at < text.length() && !isInWord(text.charAt(at))) {
            if (AFTER_WORD.indexOf(text.charAt(at)) < 0 && !isSpace(text.charAt(at))) {
                return false;
            }
            at++;
        }
        while (at < text.length() && isInWord(text.charAt(at))) {
            at++;
        }
        return at == text.length();
    }

    public static boolean isSpace(char c) {
        return Character.isWhitespace(c) || c == '\u00a0';
    }

    /** Whether words are made of it. */
    public static boolean isInWord(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '\'';
    }
}
