package com.shanshan.keyboard;

import java.util.HashMap;
import java.util.Map;

/** One key. Every key has a name that says what it does, such as "a", "@", "Enter" or "Left". */
public final class Key {
    public enum Kind {
        /** Types a character. */
        CHARACTER,
        /** Does something else in the text or with the keyboard. */
        ACTION,
        /** Changes what other keys do, for as long as it's held or for the next key. */
        MODIFIER,
        /** Shows other keys. */
        PAGE
    }

    public final Kind kind;
    public final String name;
    final String label, shiftedLabel;
    /** What a swipe down on this key types, or null. */
    private Key swiped;

    private Key(Kind kind, String name, String label, String shiftedLabel) {
        this.kind = kind;
        this.name = name;
        this.label = label;
        this.shiftedLabel = shiftedLabel;
    }

    private static final Map<String, Key> KEYS = new HashMap<>();

    public static Key get(String name) {
        Key key = KEYS.get(name);
        if (key == null) {
            throw new IllegalArgumentException("Unknown key: " + name);
        }
        return key;
    }

    /** What the key types, or null if it isn't a character. Shift only changes letters. */
    public String text(boolean shift) {
        return kind != Kind.CHARACTER ? null : this == SPACE ? " " : shift ? shiftedLabel : label;
    }

    public boolean isLetter() {
        return kind == Kind.CHARACTER && !label.equals(shiftedLabel);
    }

    /** Named keys are drawn darker and with smaller text than the keys that type one character. */
    boolean isNamed() {
        return kind != Kind.CHARACTER && !isArrow() || this == SPACE;
    }

    private boolean isArrow() {
        return label.length() == 1 && label.charAt(0) >= '\u2190' && label.charAt(0) <= '\u2193';
    }

    public Key swiped() {
        return swiped;
    }

    @Override
    public String toString() {
        return name;
    }

    private static void add(Kind kind, String name, String label) {
        KEYS.put(name, new Key(kind, name, label, label));
    }

    static {
        for (char c = 'a'; c <= 'z'; c++) {
            String letter = String.valueOf(c);
            KEYS.put(letter, new Key(Kind.CHARACTER, letter, letter, String.valueOf(Character.toUpperCase(c))));
        }
        for (char c : "0123456789!@#$%^&*()-_=+[]{}\\|;:'\"`~,.<>/?\u20ac\u00a3".toCharArray()) {
            add(Kind.CHARACTER, String.valueOf(c), String.valueOf(c));
        }
        add(Kind.CHARACTER, "Space", "");
        for (String name : new String[] {"Tab", "Bksp", "Del", "Enter", "Home", "End"}) {
            add(Kind.ACTION, name, name);
        }
        add(Kind.ACTION, "Left", "\u2190");
        add(Kind.ACTION, "Up", "\u2191");
        add(Kind.ACTION, "Right", "\u2192");
        add(Kind.ACTION, "Down", "\u2193");
        // Drawn as a globe
        add(Kind.ACTION, "Switch", "");
        add(Kind.MODIFIER, "Shift", "Shift");
        add(Kind.PAGE, "123", "123");
        add(Kind.PAGE, "abc", "abc");

        // As on an iPad
        swipe("qwertyuiop", "1234567890");
        swipe("asdfghjkl", "@#$&*()'\"");
        swipe("zxcvbnm", "%-+=/;:");
        swipe(",.", "!?");
        // On the symbol page, what Shift gives on a PC
        swipe("1234567890", "!@#$%^&*()");
        swipe("-=[]\\;'`/", "_+{}|:\"~?");
    }

    private static void swipe(String keys, String symbols) {
        for (int i = 0; i < keys.length(); i++) {
            get(keys.substring(i, i + 1)).swiped = get(symbols.substring(i, i + 1));
        }
    }

    public static final Key SPACE = get("Space"), BACKSPACE = get("Bksp"), ENTER = get("Enter"), SHIFT = get("Shift"),
            SWITCH = get("Switch");
    static final Key SYMBOLS = get("123");
}
