package com.shanshan.keyboard.speech;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class UtterancesTest {
    private static final int SECOND = Recognizer.RATE / VoiceDetector.STEP;
    private final Utterances utterances = new Utterances();
    private float number;

    /** @return the utterance that ended meanwhile */
    private float[] hear(float voice, int steps) {
        float[] ended = null;
        for (int i = 0; i < steps; i++) {
            float[] step = new float[VoiceDetector.STEP];
            step[0] = ++number;
            float[] utterance = utterances.add(step, voice);
            if (utterance != null) {
                assertNull("only one", ended);
                ended = utterance;
            }
        }
        return ended;
    }

    private static int steps(float[] sound) {
        return sound.length / VoiceDetector.STEP;
    }

    @Test
    public void aPauseEndsIt() {
        assertNull(hear(0, 5 * SECOND));
        assertNull(utterances.soFar());
        assertNull(hear(1, SECOND));
        assertNull("a short pause is part of it", hear(0, Utterances.PAUSE - 1));
        assertNull(hear(1, SECOND));
        assertNotNull(utterances.soFar());
        float[] utterance = hear(0, Utterances.PAUSE);
        int lead = SECOND * 2 / 5 - 1;
        assertEquals(lead + 2 * SECOND + 2 * Utterances.PAUSE - 1, steps(utterance));
        assertEquals("starts a little before the voice", 5 * SECOND - lead + 1, utterance[0], 0);
        assertNull(utterances.soFar());
        assertNull(hear(0, 5 * SECOND));
    }

    @Test
    public void longOnesEndSooner() {
        assertNull(hear(1, Utterances.LONG + 1));
        assertNotNull(hear(0, Utterances.SHORT_PAUSE));
        assertNull(hear(1, Utterances.LONGEST - 1));
        assertNotNull("no pause at all", hear(1, 1));
        assertNull(utterances.soFar());
    }

    @Test
    public void aClickIsNoSpeech() {
        hear(0, SECOND);
        hear(1, 1);
        assertNull(utterances.soFar());
        assertNull(hear(0, 2 * SECOND));
        hear(1, SECOND);
        assertNotNull(utterances.end());
        assertNull(utterances.end());
    }
}
