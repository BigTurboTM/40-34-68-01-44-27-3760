package com.shanshan.keyboard;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public class PagesTest {
    /** Every character that a PC keyboard has can be typed, with a tap or a swipe. */
    @Test
    public void allCharactersAreThere() {
        Pages pages = Pages.text(true);
        Set<String> there = new TreeSet<>(), wanted = new TreeSet<>();
        for (List<List<Pages.Cell>> page : List.of(pages.letters, pages.symbols)) {
            for (List<Pages.Cell> row : page) {
                for (Pages.Cell cell : row) {
                    if (cell.key != null && cell.key.text(false) != null) {
                        there.add(cell.key.text(false));
                        there.add(cell.key.text(true));
                        if (cell.key.swiped() != null) {
                            there.add(cell.key.swiped().text(false));
                        }
                    }
                }
            }
        }
        for (char c = ' '; c < 127; c++) {
            wanted.add(String.valueOf(c));
        }
        wanted.removeAll(there);
        assertEquals("missing", Set.of(), wanted);
    }

    @Test
    public void shiftOnlyChangesLetters() {
        assertEquals("Q", Key.get("q").text(true));
        assertEquals(",", Key.get(",").text(true));
        assertEquals(" ", Key.SPACE.text(true));
    }
}
