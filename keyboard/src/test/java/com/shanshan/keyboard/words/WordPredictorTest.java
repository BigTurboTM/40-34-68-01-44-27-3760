package com.shanshan.keyboard.words;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// LearnedWords uses Android's JSON classes, which only work with Robolectric
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WordPredictorTest {
    private static final List<String> START = Collections.emptyList();
    private TestWords words;
    private WordPredictor predictor;

    @Before
    public void load() throws IOException {
        words = new TestWords();
        predictor = words.predictor;
    }

    private List<String> predict(List<String> before, String start, int limit) {
        return predictor.predict(before, start, before != null && before.isEmpty(), limit).words;
    }

    @Test
    public void theWordsBeforeDecide() {
        assertEquals("you", predict(Collections.singletonList("Thank"), "", 3).get(0));
        assertEquals("luck", predict(Arrays.asList("very", "good"), "l", 3).get(0));
        assertTrue(predict(Collections.singletonList("happy"), "bi", 3).contains("birthday"));
        assertTrue(predict(Arrays.asList("i", "don't"), "", 3).contains("know"));
        assertTrue(predict(Arrays.asList("one", "of", "the"), "b", 3).contains("best"));
    }

    @Test
    public void commonWordsComeFirstWithoutAny() {
        assertEquals(Arrays.asList("the", "that", "they"), predict(null, "th", 3));
        assertEquals(3, predict(null, "", 3).size());
        assertEquals(Collections.emptyList(), predict(null, "xqz", 3));
    }

    @Test
    public void upperCaseIsKept() {
        for (String word : predict(START, "", 3)) {
            assertTrue(word, Character.isUpperCase(word.charAt(0)));
        }
        assertTrue(predict(START, "Th", 3).contains("The"));
        assertEquals("Monday", predict(null, "mond", 3).get(0));
        assertTrue(predict(null, "i'", 3).contains("I'm"));
        assertTrue(predict(null, "TH", 3).contains("THE"));
        assertEquals("the", predictor.predict(START, "", false, 50).words.stream().filter("the"::equalsIgnoreCase).findAny().get());
    }

    @Test
    public void ownPhrasesComeFirst() {
        assertFalse(predict(Arrays.asList("restart", "the"), "", 3).contains("Apollo"));
        for (int i = 0; i < 5; i++) {
            words.learn("please restart the Apollo host now");
        }
        assertEquals("Apollo", predict(Arrays.asList("restart", "the"), "", 3).get(0));
        assertEquals("Apollo", predict(null, "apol", 3).get(0));
        assertTrue(predict(Arrays.asList("the", "apollo"), "", 3).contains("host"));
        // English still counts
        assertEquals("you", predict(Collections.singletonList("thank"), "", 3).get(0));
    }

    @Test
    public void onlyLikelyWordsAreSure() {
        List<String> before = Arrays.asList("in", "the");
        assertFalse(predictor.predict(before, "", false, 3).isSure);
        assertFalse("saves one letter", predictor.predict(before, "windo", false, 3).isSure);
        assertTrue(predictor.predict(Collections.singletonList("happy"), "birt", false, 3).isSure);
        assertFalse(predictor.predict(null, "xqz", false, 3).isSure);
    }

    @Test
    public void nextLettersAddUpToTheWords() {
        words.learn("see Zorblax now", "see Zorblax now", "see Zorblax now");
        char[] letters = "abcdefghijklmnopqrstuvwxyz'".toCharArray();
        for (List<String> before : Arrays.asList(null, START, Arrays.asList("in", "the"), Arrays.asList("see"))) {
            double sum = 0;
            for (double chance : predictor.nextLetters(before, "", letters)) {
                sum += chance;
            }
            assertEquals(1, sum, .01);
        }
        double[] afterT = predictor.nextLetters(null, "t", new char[] {'h', 'j'});
        assertTrue(afterT[0] > .3 && afterT[1] < .001);
        double[] birthday = predictor.nextLetters(Arrays.asList("happy"), "bi", new char[] {'r', 't'});
        assertTrue(birthday[0] > 20 * birthday[1]);
        assertTrue(predictor.nextLetters(Arrays.asList("see"), "zo", new char[] {'r'})[0] > .5);
        assertNull(predictor.nextLetters(null, "xqz", letters));
    }
}
