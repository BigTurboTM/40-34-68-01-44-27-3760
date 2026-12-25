package com.shanshan.keyboard;

import java.util.ArrayList;
import java.util.List;

/**
 * The keys for one kind of text field. Comfortable typing comes first: letters are as wide as the screen allows.
 *
 * Rows are written as key names with an optional width, such as "Shift:1.5 z x c". "_" is a gap.
 */
public final class Pages {
    static final class Cell {
        /** Null for a gap. */
        final Key key;
        final float weight;

        Cell(Key key, float weight) {
            this.key = key;
            this.weight = weight;
        }
    }

    /** What is shown at first. The keys "abc" and "123" lead to the other two. */
    final List<List<Cell>> first, letters, symbols;

    private Pages(boolean canSwitch, String besideSpace, String... numbers) {
        String change = canSwitch ? " Switch:1.1" : "";
        // Without the key that changes the keyboard, the space bar has its place
        letters = parse("q w e r t y u i o p",
                "_:0.5 a s d f g h j k l _:0.5",
                "Shift:1.5 z x c v b n m Bksp:1.5",
                "123:1.5" + change + " " + besideSpace + " Space:" + (canSwitch ? "4.7" : "5.9") + " . Enter:1.7");
        symbols = parse("1 2 3 4 5 6 7 8 9 0",
                "- = [ ] \\ ; ' ` / < >",
                "Tab:1.5 Home End \u20ac \u00a3 | ~ Del Bksp:1.5",
                "abc:1.5" + change + " Left Up Down Right Space:" + (canSwitch ? "1.9" : "3.1") + " Enter:1.7");
        first = numbers.length == 0 ? letters : parse(numbers);
    }

    /** @param canSwitch whether there has to be a key that changes to another keyboard */
    public static Pages text(boolean canSwitch) {
        return new Pages(canSwitch, ",");
    }

    /** For email addresses. */
    public static Pages email(boolean canSwitch) {
        return new Pages(canSwitch, "@");
    }

    /** For web addresses. */
    public static Pages address(boolean canSwitch) {
        return new Pages(canSwitch, "/");
    }

    public static Pages number(boolean canSwitch) {
        return new Pages(canSwitch, ",", "1:2 2:2 3:2 Bksp:1.6", "4:2 5:2 6:2 -:1.6", "7:2 8:2 9:2 +:1.6",
                "abc:1 ,:1 0:2 .:2 Enter:1.6");
    }

    public static Pages phone(boolean canSwitch) {
        return new Pages(canSwitch, ",", "1:2 2:2 3:2 Bksp:1.6", "4:2 5:2 6:2 +:1.6", "7:2 8:2 9:2 -:1.6",
                "abc:1 *:1 0:2 #:2 Enter:1.6");
    }

    /** For a date or a time. */
    public static Pages date(boolean canSwitch) {
        return new Pages(canSwitch, ",", "1:2 2:2 3:2 Bksp:1.6", "4:2 5:2 6:2 -:1.6", "7:2 8:2 9:2 ::1.6",
                "abc:1 /:1 0:2 Space:2 Enter:1.6");
    }

    /** The large digits have no symbols to swipe for. */
    boolean canSwipe(List<List<Cell>> page) {
        return page == letters || page == symbols;
    }

    private static List<List<Cell>> parse(String... rows) {
        List<List<Cell>> result = new ArrayList<>();
        for (String row : rows) {
            List<Cell> cells = new ArrayList<>();
            for (String token : row.split(" ")) {
                // A lone ":" is a key; "Shift:1.5" is a key and its width
                int colon = token.lastIndexOf(':');
                boolean hasWeight = colon > 0;
                String name = hasWeight ? token.substring(0, colon) : token;
                cells.add(new Cell("_".equals(name) ? null : Key.get(name),
                        hasWeight ? Float.parseFloat(token.substring(colon + 1)) : 1f));
            }
            result.add(cells);
        }
        return result;
    }
}
