package com.shanshan.keyboard.app;

import android.util.Log;

import com.shanshan.keyboard.speech.Ear;
import com.shanshan.keyboard.speech.HeardWord;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Writes down what someone says into another app, which sends the sound piece by piece and gets the words that were found since the
 * last piece. It never waits for them.
 */
final class SharedSpeech {
    /** Starts the model, and lets go of it. */
    interface Listening {
        Ear start(Ear.Sound sound, Ear.Listener listener);

        void release();
    }

    private static final String TAG = "SharedSpeech";
    /** An app that sends nothing for so long is gone. */
    static final int GONE_MS = 10_000;

    private final Listening listening;
    /** Who speaks now, or null. */
    private Speaker speaker;

    SharedSpeech(Listening listening) {
        this.listening = listening;
    }

    /**
     * Takes in a piece of sound.
     *
     * @param id    chosen by the app, a new one each time someone begins to speak
     * @param start whether this is the first piece
     * @param end   whether this is the last piece. After it, ask with empty ones until the answer is done.
     * @param sound 16000 samples per second of 16 bits each, the lower byte first
     * @return what was found, see docs/sharing.md
     */
    synchronized String hear(String id, boolean start, boolean end, byte[] sound) {
        if (start) {
            if (speaker != null) {
                speaker.ear.cancel();
            }
            speaker = new Speaker(id);
            speaker.ear = listening.start(speaker, speaker);
        }
        try {
            if (speaker == null || !speaker.id.equals(id)) {
                return new JSONObject().put("over", true).toString();
            }
            speaker.pieces.add(sound == null ? new byte[0] : sound);
            if (end) {
                speaker.pieces.add(Speaker.END);
            }
            String answer = speaker.answer();
            if (speaker.hasAnsweredAll) {
                speaker = null;
            }
            return answer;
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    private final class Speaker implements Ear.Sound, Ear.Listener {
        static final byte[] END = new byte[0];

        final String id;
        final BlockingQueue<byte[]> pieces = new LinkedBlockingQueue<>();
        Ear ear;

        private byte[] piece = new byte[0];
        private int at;

        // These need the lock of this speaker

        /** The words since the last answer. Only the last ones can be uncertain. */
        private final List<List<HeardWord>> found = new ArrayList<>();
        private boolean isLastCertain = true, isDone, isFailed;
        /** Whether the last answer was sent. */
        boolean hasAnsweredAll;

        Speaker(String id) {
            this.id = id;
        }

        @Override
        public boolean read(float[] into) throws InterruptedException {
            for (int i = 0; i < into.length; ) {
                if (at + 1 >= piece.length) {
                    piece = pieces.poll(GONE_MS, TimeUnit.MILLISECONDS);
                    at = 0;
                    if (piece == null || piece == END) {
                        piece = new byte[0];
                        return false;
                    }
                } else {
                    into[i++] = (short) (piece[at] & 0xFF | piece[at + 1] << 8) / 32768f;
                    at += 2;
                }
            }
            return true;
        }

        @Override
        public void close() {
        }

        @Override
        public void loud(float loudness) {
        }

        @Override
        public synchronized void heard(List<HeardWord> words, boolean certain) {
            if (!isLastCertain) {
                found.remove(found.size() - 1);
            }
            found.add(words);
            isLastCertain = certain;
        }

        @Override
        public void done() {
            end(false);
        }

        @Override
        public void failed(Exception why) {
            // It says nothing about the words
            Log.w(TAG, "Can't listen", why);
            end(true);
        }

        private void end(boolean failed) {
            synchronized (this) {
                isDone = true;
                isFailed = failed;
            }
            listening.release();
        }

        synchronized String answer() throws JSONException {
            hasAnsweredAll = isDone;
            if (isFailed) {
                return new JSONObject().put("failed", true).toString();
            }
            JSONArray heard = new JSONArray();
            for (int i = 0; i < found.size(); i++) {
                JSONArray words = new JSONArray();
                for (HeardWord word : found.get(i)) {
                    words.put(new JSONArray().put(word.text).put((double) word.certainty));
                }
                heard.put(new JSONObject().put("words", words).put("certain", i < found.size() - 1 || isLastCertain));
            }
            found.clear();
            isLastCertain = true;
            return new JSONObject().put("heard", heard).put("done", isDone).toString();
        }
    }
}
