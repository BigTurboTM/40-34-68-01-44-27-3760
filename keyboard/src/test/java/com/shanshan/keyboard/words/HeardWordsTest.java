package com.shanshan.keyboard.words;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import org.json.JSONException;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class HeardWordsTest {
    private TestWords words;

    @Before
    public void load() throws IOException {
        words = new TestWords();
    }

    private static String corrections(String written, String before, String field) {
        return HeardWords.corrections(written, before, field).toString();
    }

    private void correct(String spoken, String now) {
        HeardWords.learn(words.learned, spoken, spoken, "", now);
    }

    private void writes(String expected, String spoken) {
        assertEquals(expected, HeardWords.fix(words.learned, spoken, List.of(), words.predictor));
    }

    @Test
    public void findsWhatWasCorrected() {
        assertEquals("[]", corrections("call me later", "", "call me later"));
        assertEquals("[shaun > shan]", corrections("tell shaun I'm late", "", "tell Shan I'm late"));
        assertEquals("[cooper netties > kubernetes]", corrections("the cooper netties cluster", "", "the kubernetes cluster"));
        assertEquals("[moon light > moonlight]", corrections("open moon light", "", "open moonlight"));
        assertEquals("[everyday > every day]", corrections("I run everyday", "", "I run every day"));
        assertEquals("[jason > json, sequel > sql]",
                corrections("send jason to the sequel server", "", "send json to the sql server"));
    }

    @Test
    public void theTextAroundItCanChange() {
        assertEquals("[shaun > shan]", corrections("shaun is late", "well, ", "Oh well, shan is late, and I am too"));
        assertEquals("[shaun > shan]", corrections("I saw shaun", "", "I saw shan yesterday at the station"));
        assertEquals("[shaun > shan]", corrections("shaun", "I like ", "I like shan"));
        assertEquals("[shaun > shan]", corrections("shaun", "", "shan"));
    }

    @Test
    public void aChangeOfMindIsNoCorrection() {
        assertEquals("[]", corrections("see you at home", "", "see you at work"));
        assertEquals("[]", corrections("see you at home", "", "see you"));
        assertEquals("[]", corrections("see you at home tomorrow", "", "see you at home tom"));
        assertEquals("[]", corrections("see you at home", "", "something else entirely was written here"));
        assertEquals("[]", corrections("shaun", "I like ", "never mind"));
        assertEquals("[]", corrections("see you", "", ""));
    }

    @Test
    public void learnsFromTheSecondTime() {
        correct("tell shaun hi", "tell shan hi");
        writes("where is shaun", "where is shaun");
        correct("shaun is late", "shan is late");
        writes("where is shan", "where is shaun");
        writes("shan, come here", "shaun, come here");
        writes("I'm shan", "I'm shaun");
    }

    @Test
    public void learnsSeveralWords() {
        for (int i = 0; i < 2; i++) {
            correct("the cooper netties cluster", "the kubernetes cluster");
        }
        writes("start kubernetes, please", "start cooper netties, please");
        writes("start cooper, netties", "start cooper, netties");
        writes("cooper is here", "cooper is here");
    }

    @Test
    public void commonWordsNeedToFit() {
        for (int i = 0; i < 3; i++) {
            correct("I like there house", "I like their house");
            correct("shall is here", "shan is here");
        }
        writes("over there", "over there");
        writes("we shall see", "we shall see");
    }

    @Test
    public void unlearnsWhatIsChangedBack() {
        for (int i = 0; i < 2; i++) {
            correct("tell shaun hi", "tell shan hi");
        }
        HeardWords.learn(words.learned, "ask shaun", "ask shan", "", "ask shaun");
        writes("ask shaun", "ask shaun");
    }

    @Test
    public void prefersOwnWordsWhenUncertain() {
        words.learn("hi shan", "hi shan", "hi shan", "ask niamh", "ask niamh", "ask niamh");
        assertEquals("shan", own("shaun", 0.6f));
        assertEquals("shan,", own("shaun,", 0.6f));
        assertEquals("shan?", own("shaun?", 0.6f));
        assertEquals("shaun", own("shaun", 0.95f));
        // Common words have to be less certain
        assertEquals("than", own("than", 0.6f));
        assertEquals("shall", own("shall", 0.6f));
        assertEquals("shan's", own("shan's", 0.6f));
        assertEquals("order", own("order", 0.1f));
    }

    private String own(String heard, float certainty) {
        return HeardWords.own(heard, certainty, words.learned.rareWords(words.predictor), words.predictor);
    }

    @Test
    public void savesAndForgets() throws JSONException {
        correct("tell shaun hi", "tell shan hi");
        assertFalse("it may be a secret", words.learned.save().contains("shan"));
        LearnedWords again = new LearnedWords(words.fixer::isInDictionary, words.learned.save());
        HeardWords.learn(again, "tell shaun hi", "tell shaun hi", "", "tell shan hi");
        again = new LearnedWords(words.fixer::isInDictionary, again.save());
        assertEquals("ask shan", HeardWords.fix(again, "ask shaun", List.of(), words.predictor));
        again.forget();
        assertEquals("ask shaun", HeardWords.fix(again, "ask shaun", List.of(), words.predictor));
    }

    @Test
    public void takesBackWhatAnotherDeviceHasLearned() throws JSONException {
        for (int i = 0; i < 6; i++) {
            correct("tell shaun hi", "tell shan hi");
        }
        LearnedWords other = new LearnedWords(words.fixer::isInDictionary);
        other.receive(words.learned.answer(other.ask()));
        assertEquals("shan", other.meaning("shaun").words);
        for (int i = 0; i < 5; i++) {
            HeardWords.learn(other, "ask shaun", "ask shan", "", "ask shaun");
        }
        assertNull(other.meaning("shaun"));
        words.learned.answer(other.receive(words.learned.answer(other.ask())));
        writes("ask shaun", "ask shaun");
    }

    @Test
    public void readsWordsOfOlderVersions() throws JSONException {
        words.learn("hi there");
        String old = words.learned.save().replace(",\"heard\":{}", "");
        assertFalse(old.contains("heard"));
        assertNull(new LearnedWords(words.fixer::isInDictionary, old).meaning("shaun"));
    }
}
