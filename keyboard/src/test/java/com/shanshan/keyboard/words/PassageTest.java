package com.shanshan.keyboard.words;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class PassageTest {
    private static Passage passage(String text) {
        return new Passage(text, true);
    }

    private static List<String> finished(String text) {
        List<String> words = new ArrayList<>();
        for (Passage.Word word : passage(text).finishedWords()) {
            assertTrue(passage(text).contains(word));
            words.add(word.text);
        }
        return words;
    }

    @Test
    public void findsFinishedWordsBetweenOtherThings() {
        assertEquals(Arrays.asList("three", "two", "one"), finished("one (two), a.b three 4 fo"));
        assertEquals(Arrays.asList("teh", "hi"), finished("hi\nteh\u00a0quick"));
        assertEquals(Collections.emptyList(), finished("teh"));
    }

    @Test
    public void leavesAddressesFilesAndCodeAlone() {
        for (String text : new String[] {"exmaple.com ", "me@exmaple ", "home/usre ", "my-fiel ", "some_vlaue ", "x=teh ", "v2 ",
                "teh2 ", "caf\u00e9 ", "' "}) {
            assertEquals(text, Collections.emptyList(), finished(text));
        }
    }

    @Test
    public void findsTheWordAtTheCursor() {
        assertEquals("fo", passage("one fo").wordAtCursor().text);
        assertEquals("", passage("one ").wordAtCursor().text);
        assertEquals("", passage("").wordAtCursor().text);
        assertEquals("don't", passage("I don\u2019t").wordAtCursor().text);
        assertNull(passage("one.").wordAtCursor());
        assertNull(passage("a.b").wordAtCursor());
    }

    @Test
    public void theFirstWordCanBeAPartOfOne() {
        Passage part = new Passage("ing the", false);
        assertEquals(Collections.emptyList(), part.finishedWords());
        assertEquals(null, part.sentenceBefore(part.wordAtCursor()));
        assertNull(new Passage("", false).wordAtCursor());
    }

    private static List<String> sentence(String text) {
        return passage(text).sentenceBefore(passage(text).wordAtCursor());
    }

    @Test
    public void sentencesEndWithPunctuationOrTheLine() {
        assertEquals(Arrays.asList("see", "you"), sentence("Hi. see you "));
        assertEquals(Arrays.asList("see"), sentence("Hi\nsee yo"));
        assertEquals(Collections.emptyList(), sentence("Hi! "));
        assertEquals(Collections.emptyList(), sentence("Hi\n"));
        assertNull(sentence("at 5 "));
    }

    @Test
    public void onlyWholeWordsStandAlone() {
        Passage passage = passage("i.e. i, ");
        assertTrue(passage.standsAlone(passage.finishedWords().get(0)));
        assertFalse(passage("i.").standsAlone(passage("i.").finishedWords().get(0)));
        assertTrue(passage("teh, qui").isLast(passage("teh, qui").finishedWords().get(0)));
        assertFalse(passage("teh 4 qui").isLast(passage("teh 4 qui").finishedWords().get(0)));
    }
}
