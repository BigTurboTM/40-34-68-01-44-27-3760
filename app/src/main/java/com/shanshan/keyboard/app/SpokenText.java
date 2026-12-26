package com.shanshan.keyboard.app;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Takes out the grammar that the recognizer adds to what was said. Only the word "I" keeps its capital, and only apostrophes and
 * commas stay, and question marks behind a word. Marks that belong to a number or an address aren't grammar, so they stay as well.
 */
final class SpokenText {
    private static final String MARKS = ".!?;:\"\u201c\u201d\u201e\u00ab\u00bb()\\[\\]{}\u00bf\u00a1";
    private static final String DASHES = "\\-\u2010-\u2015";

    private static final Pattern APOSTROPHE = Pattern.compile("[\u2018\u2019\u02bc]");
    /** They can stand between two words without a space. */
    private static final Pattern PAUSE = Pattern.compile("\\.{2,}|\u2026");
    /** Such as bob@example.com or example.com, but not p.m. */
    private static final Pattern ADDRESS = Pattern.compile("[\\p{L}\\d](@|://|\\.(?=\\p{L}{2}))[\\p{L}\\d]");
    private static final Pattern AROUND = Pattern.compile("^[" + MARKS + DASHES + "]+|[" + MARKS + DASHES + "]+(?=,?$)");
    /** Not in 10:30, 3.5, 555-0123, .5 or -5. */
    private static final String NOT_IN_NUMBER = "(?!(?<=\\d.)\\d|(?<=^[.\\-])\\d)";
    private static final Pattern MARK = Pattern.compile("[" + MARKS + "]" + NOT_IN_NUMBER);
    private static final Pattern DASH = Pattern.compile("[" + DASHES + "]" + NOT_IN_NUMBER);
    /** Behind a word, with whatever other marks around it. */
    private static final Pattern QUESTION = Pattern.compile("\\?[" + MARKS + DASHES + "]*,?$");
    /** Also in I'm and I'll. */
    private static final Pattern LONE_I = Pattern.compile("(?<!\\S)i(?=[\\s,'?]|$)");

    private SpokenText() {
    }

    /** Can be empty, if there was nothing but marks. */
    static String plain(String text) {
        String spaced = PAUSE.matcher(APOSTROPHE.matcher(text).replaceAll("'")).replaceAll(" ");
        StringBuilder plain = new StringBuilder();
        for (String word : spaced.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            String kept = ADDRESS.matcher(word).find()
                    ? AROUND.matcher(word).replaceAll("")
                    : DASH.matcher(MARK.matcher(word).replaceAll("")).replaceAll(" ").trim();
            if (!kept.isEmpty() && !kept.equals(",") && QUESTION.matcher(word).find()) {
                kept = (kept.endsWith(",") ? kept.substring(0, kept.length() - 1) : kept) + "?";
            }
            if (!kept.isEmpty()) {
                plain.append(plain.length() == 0 || kept.equals(",") ? "" : " ").append(kept);
            }
        }
        return LONE_I.matcher(plain).replaceAll("I");
    }
}
