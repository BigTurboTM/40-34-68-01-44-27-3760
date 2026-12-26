package com.shanshan.keyboard.speech;

import java.util.Arrays;

/** Cuts sound into utterances, at the pauses between them. */
final class Utterances {
    /** A voice begins above the first chance, and is only over below the second, so that it doesn't flicker. */
    private static final float BEGINS = 0.5f, ENDS = 0.35f;
    private static final int PER_SECOND = Recognizer.RATE / VoiceDetector.STEP;
    /** How much of the sound before the voice belongs to it, because first letters can be quiet. */
    private static final int LEAD = PER_SECOND * 2 / 5;
    /** How long a pause ends an utterance, and a long one. */
    static final int PAUSE = PER_SECOND * 7 / 10, SHORT_PAUSE = PER_SECOND / 5;
    /** The model hears best up to about 20 seconds at once, and longer ones take too long to write down again and again. */
    static final int LONG = PER_SECOND * 12, LONGEST = PER_SECOND * 20;
    /** Less voice than this was a click or a cough. */
    private static final int LEAST_VOICE = PER_SECOND / 8;

    /** Everything since the utterance began, or the lead before the next one. */
    private float[] sound = new float[VoiceDetector.STEP * (LONGEST + LEAD + 1)];
    private int steps, voiced, quiet;
    private boolean isSpeaking;

    /**
     * Takes the next sound.
     *
     * @return the utterance that ended with it, or null
     */
    float[] add(float[] step, float voice) {
        if (!isSpeaking && steps == LEAD) {
            System.arraycopy(sound, VoiceDetector.STEP, sound, 0, (LEAD - 1) * VoiceDetector.STEP);
            steps--;
        }
        System.arraycopy(step, 0, sound, steps * VoiceDetector.STEP, VoiceDetector.STEP);
        steps++;
        if (voice >= (isSpeaking && quiet == 0 ? ENDS : BEGINS)) {
            isSpeaking = true;
            voiced++;
            quiet = 0;
        } else if (isSpeaking) {
            quiet++;
        }
        return isSpeaking && (quiet >= (steps > LONG ? SHORT_PAUSE : PAUSE) || steps >= LONGEST) ? end() : null;
    }

    /** Ends the utterance now. Null if there is none. */
    float[] end() {
        float[] utterance = soFar();
        steps = voiced = quiet = 0;
        isSpeaking = false;
        return utterance;
    }

    /** The utterance that hasn't ended yet, or null. */
    float[] soFar() {
        return voiced < LEAST_VOICE ? null : Arrays.copyOf(sound, steps * VoiceDetector.STEP);
    }
}
