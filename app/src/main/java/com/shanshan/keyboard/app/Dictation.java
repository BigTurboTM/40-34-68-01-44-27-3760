package com.shanshan.keyboard.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.inputmethod.InputConnection;

import com.shanshan.keyboard.Microphone;
import com.shanshan.keyboard.speech.Ear;
import com.shanshan.keyboard.speech.HeardWord;

import java.util.ArrayList;
import java.util.List;

/**
 * Writes what is said into the text field.
 * <p>
 * The app does the listening itself, with the model that comes with it. The sound is only in memory, and only until it is written
 * down.
 * <p>
 * Words are in the field as soon as they are heard, underlined until they are certain. It goes on listening through pauses, until
 * nothing was said for a while, the microphone is tapped again, or something is typed.
 */
final class Dictation implements Microphone {
    /** Listens, and tells the listener what it hears. */
    interface Listening {
        Ear start(Ear.Listener listener);

        /** Nobody listens for now. */
        void release();
    }

    private enum State {
        OFF,
        LISTENING,
        /** Nothing more is recorded, but the last words are still to come. */
        FINISHING
    }

    private static final String TAG = "Dictation";
    /** How long a problem is shown. */
    private static final int NOTICE_MS = 5000;
    /** How long the last words can take, also if the model has just begun to load. */
    static final int LAST_WORDS_MS = 15_000;
    /** How long nothing has to be said until it stops by itself. Long enough to think about the next sentence. */
    static final int SILENCE_MS = 20_000;
    private static final String OPENING = "([{\u201c\u2018/";
    /** They belong to the word in front of them. */
    private static final String CLOSING = ",.!?;:)]}%/\u2026\u201d\u2019";
    /** They do too, unless there is a space in front of them. */
    private static final String EITHER = "\"'-*_~`\u2010\u2011\u2012\u2013\u2014\u2015";

    private static final String ENDING_SENTENCE = ".!?\u2026", ENDING = ENDING_SENTENCE + ",;:";

    private final InputMethodService service;
    private final FieldWords words;
    private final FieldSpeech speech;
    private final Listening listening;
    private final Runnable onChange;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideNotice, giveUp = this::giveUp;

    private State state = State.OFF;
    /** Only while it listens. */
    private Ear ear;
    /** The words since the last pause that are in the field, but not certain yet. */
    private String heard = "";
    /** The same, but as the model had them. */
    private String raw = "";
    /** What goes in front of them, and the text before that. */
    private String space = "", before = "";
    /** What goes behind them, and the text after that, up to the end of the line. */
    private String spaceAfter = "", after = "";
    private float loudness;

    /** @param onChange called when it starts or stops listening, or when it gets louder or quieter */
    Dictation(InputMethodService service, FieldWords words, FieldSpeech speech, Listening listening, Runnable onChange) {
        this.service = service;
        this.words = words;
        this.speech = speech;
        this.listening = listening;
        this.onChange = onChange;
        hideNotice = () -> words.setNotice(null);
    }

    /** Also off while the last words are still to come, because nothing is recorded anymore. */
    @Override
    public boolean isOn() {
        return state == State.LISTENING;
    }

    @Override
    public float loudness() {
        return loudness;
    }

    @Override
    public void toggle() {
        if (state == State.LISTENING) {
            finish();
        } else {
            end();
            start();
        }
    }

    /** Stops recording. A busy phone may still have to write down some of it. */
    private void finish() {
        state = State.FINISHING;
        ear.stop();
        handler.removeCallbacks(giveUp);
        handler.postDelayed(giveUp, LAST_WORDS_MS);
        words.setNotice(null);
        onChange.run();
    }

    /** Nothing was said for a while, or the last words take too long. */
    private void giveUp() {
        if (state == State.LISTENING) {
            finish();
        } else {
            end();
        }
    }

    /** Something else happens in the field, or the keyboard goes away. What was heard so far stays. */
    void interrupt() {
        handler.removeCallbacks(hideNotice);
        if (state != State.OFF) {
            end();
        } else {
            words.setNotice(null);
        }
    }

    /** Someone who puts the cursor elsewhere doesn't want the next words to pull it back. */
    void cursorMoved(int start, int end, int composingStart, int composingEnd) {
        // Not every app says where the uncertain words are
        if (!heard.isEmpty() && composingStart >= 0 && (start < composingStart || end > composingEnd)) {
            interrupt();
        }
    }

    private void start() {
        handler.removeCallbacks(hideNotice);
        if (service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            // Only an activity can ask
            service.startActivity(new Intent(service, MicrophoneActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        words.leave(true);
        state = State.LISTENING;
        loudness = 0;
        words.setNotice(service.getString(R.string.speech_listening));
        expectSilence();
        ear = listening.start(new Answers());
        onChange.run();
    }

    /** From now on, it stops by itself when nothing is said for a while. */
    private void expectSilence() {
        handler.removeCallbacks(giveUp);
        handler.postDelayed(giveUp, SILENCE_MS);
    }

    /** Brings what one ear hears to the main thread, as long as it is the one that listens. */
    private final class Answers implements Ear.Listener {
        private void onMain(Runnable task) {
            handler.post(() -> {
                if (mine == this) {
                    task.run();
                }
            });
        }

        Answers() {
            mine = this;
        }

        @Override
        public void loud(float now) {
            onMain(() -> {
                if (state == State.LISTENING) {
                    loudness = now;
                    onChange.run();
                }
            });
        }

        @Override
        public void heard(List<HeardWord> words, boolean certain) {
            onMain(() -> write(words, certain));
        }

        @Override
        public void done() {
            onMain(Dictation.this::end);
        }

        @Override
        public void failed(Exception why) {
            onMain(() -> {
                // It says nothing about the words
                Log.w(TAG, "Can't listen", why);
                end();
                words.setNotice(service.getString(R.string.speech_failed));
                handler.postDelayed(hideNotice, NOTICE_MS);
            });
        }
    }

    /** The one that is listened to, or null. */
    private Answers mine;

    private void write(List<HeardWord> guess, boolean certain) {
        List<String> plain = new ArrayList<>();
        float[] certainties = new float[guess.size()];
        for (HeardWord word : guess) {
            String text = SpokenText.plain(word.text);
            if (!text.isEmpty()) {
                certainties[plain.size()] = word.certainty;
                plain.add(text);
            }
        }
        if (!plain.isEmpty() && state == State.LISTENING) {
            expectSilence();
        }
        if (plain.isEmpty() && heard.isEmpty()) {
            return;
        }
        InputConnection to = service.getCurrentInputConnection();
        if (to == null) {
            end();
            return;
        }
        if (heard.isEmpty()) {
            lookAround(to);
        }
        String text = speech.understand(plain, certainties, before);
        if (text.endsWith("?") && !(certain && canEndQuestion())) {
            text = text.substring(0, text.length() - 1);
        }
        String written = text.isEmpty() ? "" : (text.startsWith(",") ? "" : space) + text + spaceAfter;
        raw = String.join(" ", plain);
        if (certain) {
            to.commitText(written, 1);
            heard = "";
            if (!text.isEmpty()) {
                speech.wrote(raw, text, before);
            }
        } else {
            to.setComposingText(written, 1);
            heard = written;
        }
    }

    /**
     * Whether a question can end behind the cursor. Someone who adds words within a sentence often sounds as if it ended there, but
     * it goes on.
     */
    private boolean canEndQuestion() {
        String next = after.trim(), last = before.trim();
        boolean goesOn = !next.isEmpty() && (Character.isLetterOrDigit(next.codePointAt(0)) || ENDING.indexOf(next.charAt(0)) >= 0);
        boolean isNew = last.isEmpty() || before.endsWith("\n") || ENDING_SENTENCE.indexOf(last.charAt(last.length() - 1)) >= 0;
        return !goesOn || isNew && Character.isLetterOrDigit(next.codePointAt(0));
    }

    private void lookAround(InputConnection to) {
        CharSequence found = to.getTextBeforeCursor(FieldSpeech.LEAD, 0);
        before = found == null ? "" : found.toString();
        String last = before.isEmpty() ? "" : before.substring(before.length() - 1);
        space = last.isEmpty() || Character.isWhitespace(last.charAt(0)) || OPENING.contains(last) ? "" : " ";

        found = to.getTextAfterCursor(FieldSpeech.LEAD, 0);
        after = found == null ? "" : found.toString().split("\\R", 2)[0];
        String next = after.isEmpty() ? "" : after.substring(0, 1);
        boolean fits = next.isEmpty() || Character.isWhitespace(next.charAt(0)) || CLOSING.contains(next)
                || EITHER.contains(next) && !space.isEmpty();
        spaceAfter = fits ? "" : " ";
    }

    /** Stops at once and keeps what was heard. */
    private void end() {
        handler.removeCallbacks(giveUp);
        mine = null;
        if (state == State.OFF) {
            return;
        }
        state = State.OFF;
        ear.cancel();
        ear = null;
        listening.release();
        if (!heard.isEmpty()) {
            String written = heard.trim();
            heard = "";
            InputConnection to = service.getCurrentInputConnection();
            if (to != null) {
                to.finishComposingText();
                speech.wrote(raw, written, before);
            }
        }
        words.setNotice(null);
        onChange.run();
    }
}
