package com.shanshan.keyboard.words;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LearnedWordsTest {
    private static final Set<String> DICTIONARY = new HashSet<>(Arrays.asList("open", "the", "door", "to", "go", "home"));

    private final LearnedWords thor = new LearnedWords(DICTIONARY::contains), flip = new LearnedWords(DICTIONARY::contains);
    private final FakeHost host = new FakeHost();

    /** Does what host/src/learned_words.cpp does. */
    private static final class FakeHost {
        int epoch;
        final Map<String, JSONObject> parts = new HashMap<>();

        String swap(String message) throws JSONException {
            JSONObject json = new JSONObject(message);
            if (json.getInt("epoch") > epoch) {
                epoch = json.getInt("epoch");
                parts.clear();
            }
            JSONArray newer = new JSONArray(), wanted = new JSONArray();
            JSONArray received = json.optJSONArray("parts");
            for (int i = 0; received != null && i < received.length(); i++) {
                JSONObject part = received.getJSONObject(i);
                JSONObject known = parts.get(part.getString("id"));
                if (part.getInt("epoch") == epoch && (known == null || part.getLong("revision") > known.getLong("revision"))) {
                    parts.put(part.getString("id"), part);
                }
            }
            JSONObject revisions = json.optJSONObject("revisions");
            if (revisions != null) {
                for (JSONObject part : parts.values()) {
                    if (part.getLong("revision") > revisions.optLong(part.getString("id"), -1)) {
                        newer.put(part);
                    }
                }
                for (Iterator<String> i = revisions.keys(); json.getInt("epoch") == epoch && i.hasNext(); ) {
                    String id = i.next();
                    if (!parts.containsKey(id) || parts.get(id).getLong("revision") < revisions.getLong(id)) {
                        wanted.put(id);
                    }
                }
            }
            return new JSONObject().put("epoch", epoch).put("parts", newer).put("wanted", wanted).toString();
        }
    }

    private void swap(LearnedWords words) throws JSONException {
        String more = words.receive(host.swap(words.ask()));
        if (more != null) {
            assertNull(words.receive(host.swap(more)));
        }
    }

    private static int count(LearnedWords words, String word) {
        Integer count = words.words().counts.get(word);
        return count == null ? 0 : count;
    }

    @Test
    public void secretsNeedSeveralUsesAndLeaveNoTrace() throws JSONException {
        TestWords.learn(thor, "open swordfish");
        TestWords.learn(thor, "open swordfish");
        assertFalse(thor.contains("swordfish"));
        assertFalse(thor.save().contains("swordfish"));
        swap(thor);
        assertFalse(host.parts.toString().contains("swordfish"));
        TestWords.learn(thor, "open swordfish");
        assertEquals(3, count(thor, "swordfish"));
    }

    @Test
    public void rowsNeedTwoUsesEvenOnDifferentDays() throws JSONException {
        TestWords.learn(thor, "open the door");
        assertNull(thor.after("open the"));
        assertFalse(thor.save().contains("open the"));
        LearnedWords nextDay = new LearnedWords(DICTIONARY::contains, thor.save());
        TestWords.learn(nextDay, "open the door");
        assertEquals(2, (int) nextDay.after("open the").counts.get("door"));
        assertEquals(2, (int) nextDay.after("^").counts.get("open"));
        assertEquals(2, (int) nextDay.after("^ open").counts.get("the"));
    }

    @Test
    public void namesKeepTheirCapitals() throws JSONException {
        for (int i = 0; i < 3; i++) {
            TestWords.learn(thor, "open GitHub");
            TestWords.learn(thor, "Kubectl to");
        }
        assertEquals("GitHub", thor.form("github"));
        // It may only have one because it's the first word
        assertEquals("kubectl", thor.form("kubectl"));
        assertEquals("GitHub", new LearnedWords(DICTIONARY::contains, thor.save()).form("github"));
    }

    @Test
    public void anAcceptedWordIsKnownAtOnceAndAnUndoneOneTheSecondTime() {
        thor.accept("teh");
        assertTrue(thor.contains("teh"));
        thor.undone("dont");
        assertFalse(thor.contains("dont"));
        thor.undone("dont");
        assertTrue(thor.contains("dont"));
    }

    @Test
    public void devicesShareWordsThroughTheHost() throws JSONException {
        TestWords.learn(thor, "go home");
        TestWords.learn(flip, "go home");
        TestWords.learn(flip, "go home");
        swap(thor);
        swap(flip);
        swap(thor);
        assertEquals(3, count(thor, "home"));
        assertEquals(3, count(flip, "home"));
        // Nothing counts twice, however often they swap
        swap(flip);
        swap(thor);
        assertEquals(3, count(thor, "home"));

        TestWords.learn(thor, "go");
        swap(thor);
        swap(flip);
        assertEquals(4, count(flip, "go"));
        assertEquals(2, host.parts.size());
    }

    @Test
    public void aDeviceBringsAnotherPcUpToDate() throws JSONException {
        TestWords.learn(thor, "go home");
        TestWords.learn(flip, "open the door");
        swap(thor);
        swap(flip);
        host.parts.clear();
        swap(flip);
        assertEquals(2, host.parts.size());
    }

    @Test
    public void forgettingReachesEveryDevice() throws JSONException {
        TestWords.learn(thor, "go home");
        TestWords.learn(flip, "go home");
        swap(thor);
        swap(flip);
        thor.forget();
        assertTrue(thor.isEmpty());
        TestWords.learn(thor, "open");
        swap(thor);
        assertFalse(host.parts.toString().contains("home"));
        // The other one still has everything, but can't bring it back
        swap(flip);
        assertEquals(0, count(flip, "home"));
        assertEquals(1, count(flip, "open"));
        swap(thor);
        assertEquals(0, count(thor, "home"));
    }

    @Test
    public void aDeviceThatLostItsLastWordsGetsThemBack() throws JSONException {
        String old = thor.save();
        TestWords.learn(thor, "go home");
        swap(thor);
        LearnedWords again = new LearnedWords(DICTIONARY::contains, old);
        swap(again);
        assertEquals(1, count(again, "home"));
        assertEquals(1, host.parts.size());
    }

    @Test
    public void oldHabitsFade() {
        for (int i = 0; i < 200001; i++) {
            thor.learn(null, i < 1000 ? "door" : "home");
        }
        assertEquals(500, count(thor, "door"));
        assertTrue(count(thor, "home") < 100000);
        assertNotNull(thor.words());
    }

    private static void swap(LearnedWords one, LearnedWords other) throws JSONException {
        String more = one.receive(other.answer(one.ask()));
        if (more != null) {
            one.receive(other.answer(more));
        }
    }

    /** The same as with a PC, for another app on this device. */
    @Test
    public void answersAnotherApp() throws JSONException {
        LearnedWords app = new LearnedWords(DICTIONARY::contains);
        for (int i = 0; i < 3; i++) {
            thor.learn(Arrays.asList("open"), "zorblax");
            flip.learn(Arrays.asList("the"), "kubectl");
        }
        swap(thor);
        // The app brings the words of the Thor to this device, and those of this device back
        swap(app);
        swap(app, flip);
        swap(app);
        swap(thor);
        assertEquals(3, count(flip, "zorblax"));
        assertEquals(3, count(app, "kubectl"));
        assertEquals(3, count(thor, "kubectl"));
        assertNull("all is known", app.receive(flip.answer(app.ask())));

        flip.forget();
        swap(app, flip);
        assertEquals(0, count(app, "zorblax"));
        thor.forget();
        thor.forget();
        swap(thor);
        swap(app);
        swap(app, flip);
        assertEquals(0, count(flip, "kubectl"));
        assertNull(app.receive(flip.answer(app.ask())));
    }
}
