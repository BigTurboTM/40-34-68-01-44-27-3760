package com.shanshan.keyboard.words;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

public class WordFixerTest {
    private static WordFixer fixer;

    @BeforeClass
    public static void load() throws IOException {
        fixer = new TestWords().fixer;
    }

    @Test
    public void findsTheMeantWordFirst() {
        String[] typos = {"teh the", "Teh The", "adn and", "thsi this", "tyoe type", "wrold world", "recieve receive",
                "becuase because", "keybaord keyboard", "woudl would", "tomorow tomorrow", "jist just", "gor for",
                "yhe the", "tgat that", "wuth with", "fron from", "abiut about", "peopel people", "dispaly display",
                "becausr because", "reallt really", "dont don't", "cant can't", "ive I've", "didnt didn't", "thats that's"};
        for (String typo : typos) {
            String[] pair = typo.split(" ");
            assertEquals(pair[1], fixer.suggest(null, pair[0], 3).get(0));
        }
    }

    @Test
    public void leavesOtherWordsAlone() {
        for (String word : new String[] {"the", "hinge", "moonlight", "dog's", "USB", "iPhone", "ot", "kubectl", "ggg", "wwww",
                "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"}) {
            assertEquals(word, Collections.emptyList(), fixer.suggest(null, word, 3));
        }
    }

    @Test
    public void suggestsNoMoreThanAsked() {
        assertTrue(fixer.suggest(null, "helo", 3).size() > 1);
        assertEquals(1, fixer.suggest(null, "helo", 1).size());
    }

    @Test
    public void theWordsBeforeDecideBetweenFixes() {
        assertEquals("time", fixer.suggest(Arrays.asList("what"), "tume", 3).get(0));
        assertEquals("morning", fixer.suggest(Arrays.asList("good"), "mornign", 3).get(0));
        assertEquals("form", fixer.suggest(Arrays.asList("fill", "out", "the"), "foem", 3).get(0));
        assertEquals("poem", fixer.suggest(Arrays.asList("wrote", "a"), "poen", 3).get(0));
    }

    @Test
    public void ownWordsAreNoMistakesAndCanBeMeant() throws IOException {
        TestWords words = new TestWords();
        assertEquals(1, words.fixer.suggest(null, "shanshn", 1).size() + words.fixer.suggest(null, "becuase", 1).size());
        words.learn("ask Shanshan about it", "ask Shanshan about it", "ask Shanshan about it");
        assertEquals(Collections.emptyList(), words.fixer.suggest(null, "shanshan", 3));
        assertEquals("Shanshan", words.fixer.suggest(Arrays.asList("ask"), "shansahn", 3).get(0));
    }

    @Test
    public void onlyIIsWrongForItsCase() {
        assertEquals(Arrays.asList("I"), fixer.suggest(null, "i", 3));
        assertEquals(Arrays.asList("I'm"), fixer.suggest(null, "i'm", 3));
        for (String word : new String[] {"I", "a", "in", "I'm"}) {
            assertEquals(word, Collections.emptyList(), fixer.suggest(null, word, 3));
        }
        assertTrue(WordFixer.isCertain("i", "I") && WordFixer.isCertain("dont", "don't"));
        assertFalse(WordFixer.isCertain("teh", "the"));
    }
}
