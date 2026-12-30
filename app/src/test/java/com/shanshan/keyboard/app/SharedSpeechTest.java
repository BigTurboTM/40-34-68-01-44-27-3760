package com.shanshan.keyboard.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.shanshan.keyboard.speech.Ear;
import com.shanshan.keyboard.speech.HeardWord;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SharedSpeechTest {
    private static final byte[] SILENCE = new byte[6400];

    private Ear.Sound sound;
    private Ear.Listener ear;
    private int listening;

    /** Hears what the test says. */
    private final SharedSpeech speech = new SharedSpeech(new SharedSpeech.Listening() {
        @Override
        public Ear start(Ear.Sound from, Ear.Listener listener) {
            sound = from;
            ear = listener;
            listening++;
            return new Ear(null, null, listener);
        }

        @Override
        public void release() {
            listening--;
        }
    });

    private void hears(String word, boolean certain) {
        ear.heard(List.of(new HeardWord(word, 0.5f)), certain);
    }

    @Test
    public void answersWithWhatIsNew() {
        assertEquals("{\"heard\":[],\"done\":false}", speech.hear("me", true, false, SILENCE));
        hears("sea", false);
        hears("see", false);
        assertEquals("{\"heard\":[{\"words\":[[\"see\",0.5]],\"certain\":false}],\"done\":false}", speech.hear("me", false, false, SILENCE));
        hears("See", true);
        hears("you", false);
        assertEquals("{\"heard\":[{\"words\":[[\"See\",0.5]],\"certain\":true},{\"words\":[[\"you\",0.5]],\"certain\":false}],\"done\":false}",
                speech.hear("me", false, true, SILENCE));
        hears("you.", true);
        ear.done();
        assertEquals("{\"heard\":[{\"words\":[[\"you.\",0.5]],\"certain\":true}],\"done\":true}", speech.hear("me", false, false, new byte[0]));
        assertEquals("{\"over\":true}", speech.hear("me", false, false, new byte[0]));
        assertEquals(0, listening);
    }

    @Test
    public void putsPiecesTogether() throws Exception {
        speech.hear("me", true, false, new byte[] {0, 0x40, 0, (byte) 0x80});
        speech.hear("me", false, false, new byte[0]);
        speech.hear("me", false, true, new byte[] {0, 0x20, 0, 0});
        float[] samples = new float[4];
        assertTrue(sound.read(samples));
        assertEquals(0.5f, samples[0], 0);
        assertEquals(-1, samples[1], 0);
        assertEquals(0.25f, samples[2], 0);
        assertFalse("nothing more comes", sound.read(samples));
    }

    @Test
    public void theLastWhoBeginsIsHeard() {
        speech.hear("one", true, false, SILENCE);
        Ear.Listener first = ear;
        speech.hear("two", true, false, SILENCE);
        first.done();
        assertEquals(1, listening);
        assertEquals("{\"over\":true}", speech.hear("one", false, false, SILENCE));
        assertEquals("{\"heard\":[],\"done\":false}", speech.hear("two", false, false, SILENCE));
    }

    @Test
    public void saysThatItFailed() {
        speech.hear("me", true, false, SILENCE);
        ear.failed(new IOException("no model"));
        assertEquals("{\"failed\":true}", speech.hear("me", false, false, SILENCE));
        assertEquals("{\"heard\":[],\"done\":false}", speech.hear("me", true, false, SILENCE));
        assertEquals(1, listening);
    }
}
