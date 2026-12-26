package com.shanshan.keyboard.app;

import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.SurroundingText;

import com.shanshan.keyboard.words.TypingMemory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * The spoken words of a text field: picks the likeliest guess of the recognizer, and learns from what is corrected afterwards.
 * <p>
 * Spoken words can be corrected until the message is sent or the field is left. So the field is looked at after every change, and
 * its last text before that is what was meant. None of this is kept.
 */
final class FieldSpeech {
    private static final class Utterance {
        final String heard, written, before;

        Utterance(String heard, String written, String before) {
            this.heard = heard;
            this.written = written;
            this.before = before;
        }
    }

    /** How much of the text in front of spoken words helps to find them again. */
    static final int LEAD = 100;
    /** How much of the text on both sides of the cursor is looked at. */
    private static final int REACH = 2000;
    private static final int MOST_UTTERANCES = 30;
    /** Changes come in quick succession, such as when a word is deleted. */
    private static final int LOOK_DELAY_MS = 120;

    private final InputMethodService service;
    private final TypingMemory memory;
    private final FieldWords words;
    private final Executor worker;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look;

    private final List<Utterance> spoken = new ArrayList<>();
    /** The field's text when it was looked at, or null. */
    private String seen;

    FieldSpeech(InputMethodService service, TypingMemory memory, FieldWords words, Executor worker) {
        this.service = service;
        this.memory = memory;
        this.words = words;
        this.worker = worker;
    }

    /** What was probably said, if these are the guesses, the best one first. */
    String understand(List<String> guesses, String before) {
        return memory.understand(guesses, before);
    }

    ArrayList<String> hints() {
        return memory.speechHints();
    }

    /** These words are in the field now, and certain. */
    void wrote(String heard, String written, String before) {
        if (!words.mayLearn() || !memory.isLearning()) {
            return;
        }
        spoken.add(new Utterance(heard, written, before));
        if (spoken.size() > MOST_UTTERANCES) {
            spoken.remove(0);
        }
        changed();
    }

    /** The field or its cursor may have changed. */
    void changed() {
        if (!spoken.isEmpty()) {
            handler.removeCallbacks(look);
            handler.postDelayed(look, LOOK_DELAY_MS);
        }
    }

    private void look() {
        InputConnection field = service.getCurrentInputConnection();
        SurroundingText found = field == null ? null : field.getSurroundingText(REACH, REACH, 0);
        if (found == null) {
            return;
        }
        String now = found.getText().toString();
        if (now.trim().isEmpty()) {
            // Sent
            finish();
        } else {
            seen = now;
        }
    }

    /** Nothing more is corrected here. */
    void finish() {
        handler.removeCallbacks(look);
        if (seen != null && !spoken.isEmpty()) {
            String last = seen;
            List<Utterance> all = new ArrayList<>(spoken);
            worker.execute(() -> {
                for (Utterance one : all) {
                    memory.learnSpeech(one.heard, one.written, one.before, last);
                }
                memory.saveNow();
            });
        }
        spoken.clear();
        seen = null;
    }
}
