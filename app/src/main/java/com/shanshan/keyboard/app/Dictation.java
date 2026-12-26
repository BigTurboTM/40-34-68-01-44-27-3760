package com.shanshan.keyboard.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import com.shanshan.keyboard.Microphone;

import java.util.List;
import java.util.Locale;

/**
 * Writes what is said into the text field.
 * <p>
 * Android's recognizer on the phone does the listening, never one on a server. This app has no access to the internet, and
 * neither keeps nor sees the sound.
 * <p>
 * Words are in the field as soon as they are heard, underlined until they are certain. After a pause it goes on listening, until
 * nothing more is said, the microphone is tapped again, or something is typed.
 */
final class Dictation implements RecognitionListener, Microphone {
    private enum State {
        OFF,
        /** Finding out whether the phone knows the language. */
        PREPARING,
        LISTENING,
        /** Nothing more is recorded, but the last words are still to come. */
        FINISHING
    }

    /** How long a problem is shown. */
    private static final int NOTICE_MS = 5000;
    /** How long the last words can take. */
    private static final int LAST_WORDS_MS = 3000;
    /** How long the recognizer has to answer, before it counts as broken. */
    private static final int ANSWER_MS = 10_000;
    /** How long Android has to begin a download. */
    private static final int DOWNLOAD_START_MS = 60_000;
    /** In the recognizer's decibels, which Android doesn't define. These are guesses. */
    private static final float QUIET = 0, LOUD = 10;
    private static final String OPENING = "([{\u201c\u2018/", CLOSING = ".,!?;:)]}\u201d", SENTENCE_ENDS = ".!?";

    private final InputMethodService service;
    private final FieldWords words;
    private final Runnable onChange;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideNotice, giveUp = this::end, noAnswer = () -> fail(R.string.speech_failed);

    private State state = State.OFF;
    /** Only while it's needed, because it keeps Android's recognizer in memory. */
    private SpeechRecognizer recognizer;
    /** What the recognizer calls the language, once it is known to be on the phone. */
    private String language;
    private EditorInfo field = new EditorInfo();
    /** The words since the last pause that are in the field, but not certain yet. */
    private String heard = "";
    /** What goes in front of them, and whether they start with a capital. */
    private String space = "";
    private boolean capital;
    private float loudness;

    /** @param onChange called when it starts or stops listening, or when it gets louder or quieter */
    Dictation(InputMethodService service, FieldWords words, Runnable onChange) {
        this.service = service;
        this.words = words;
        this.onChange = onChange;
        hideNotice = () -> words.setNotice(null);
    }

    /** Also off while the last words are still to come, because nothing is recorded anymore. */
    @Override
    public boolean isOn() {
        return state == State.PREPARING || state == State.LISTENING;
    }

    @Override
    public float loudness() {
        return loudness;
    }

    /** The field that has the focus. */
    void setField(EditorInfo field) {
        this.field = field;
    }

    @Override
    public void toggle() {
        if (state == State.LISTENING) {
            state = State.FINISHING;
            handler.removeCallbacks(noAnswer);
            recognizer.stopListening();
            handler.postDelayed(giveUp, LAST_WORDS_MS);
            words.setNotice(null);
            onChange.run();
        } else if (state == State.PREPARING) {
            end();
        } else {
            end();
            start();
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
            askForMicrophone();
            return;
        }
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(service)) {
            fail(R.string.speech_missing);
            return;
        }
        words.leave(true);
        recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(service);
        recognizer.setRecognitionListener(this);
        state = State.PREPARING;
        expectAnswer();
        if (language != null) {
            listen();
        } else {
            words.setNotice(service.getString(R.string.speech_preparing));
            findLanguage(recognizer);
        }
        onChange.run();
    }

    private void askForMicrophone() {
        // Only an activity can ask
        service.startActivity(new Intent(service, MicrophoneActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // Language

    private void findLanguage(SpeechRecognizer asked) {
        String wanted = Locale.getDefault().toLanguageTag();
        asked.checkRecognitionSupport(request(wanted), service.getMainExecutor(), new RecognitionSupportCallback() {
            @Override
            public void onSupportResult(RecognitionSupport support) {
                if (recognizer != asked || state != State.PREPARING) {
                    return;
                }
                String installed = match(wanted, support.getInstalledOnDeviceLanguages());
                if (installed != null) {
                    language = installed;
                    listen();
                } else if (match(wanted, support.getPendingOnDeviceLanguages()) != null) {
                    fail(R.string.speech_downloading);
                } else {
                    download(match(wanted, support.getSupportedOnDeviceLanguages()));
                }
            }

            @Override
            public void onError(int error) {
                if (recognizer == asked && state == State.PREPARING) {
                    // Not every recognizer can tell. If the language is missing, listening fails.
                    language = wanted;
                    listen();
                }
            }
        });
    }

    /** Android downloads it, not this app. */
    private void download(String missing) {
        if (missing == null) {
            fail(R.string.speech_no_language);
            return;
        }
        SpeechRecognizer downloader = recognizer;
        recognizer = null;
        downloader.setRecognitionListener(null);
        downloader.triggerModelDownload(request(missing));
        // Letting go of it at once could stop the download before it begins
        handler.postDelayed(downloader::destroy, DOWNLOAD_START_MS);
        fail(R.string.speech_downloading);
    }

    /** The language itself, or else the same one from another country, or null. */
    static String match(String wanted, List<String> languages) {
        String other = null;
        for (String language : languages) {
            Locale locale = Locale.forLanguageTag(language.replace('_', '-'));
            if (locale.toLanguageTag().equalsIgnoreCase(wanted)) {
                return language;
            }
            if (other == null && locale.getLanguage().equals(Locale.forLanguageTag(wanted).getLanguage())) {
                other = language;
            }
        }
        return other;
    }

    private static Intent request(String language) {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                // Commas, full stops and capitals
                .putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
                .putExtra(RecognizerIntent.EXTRA_HIDE_PARTIAL_TRAILING_PUNCTUATION, true)
                // Write what was said
                .putExtra(RecognizerIntent.EXTRA_MASK_OFFENSIVE_WORDS, false);
    }

    // Listening

    /** Some answer has to come soon. Without one it would seem to listen forever. */
    private void expectAnswer() {
        handler.removeCallbacks(noAnswer);
        handler.postDelayed(noAnswer, ANSWER_MS);
    }

    private void listen() {
        state = State.LISTENING;
        expectAnswer();
        loudness = 0;
        words.setNotice(service.getString(R.string.speech_listening));
        recognizer.startListening(request(language));
    }

    @Override
    public void onPartialResults(Bundle results) {
        String text = best(results);
        if (state != State.OFF && !text.isEmpty()) {
            handler.removeCallbacks(noAnswer);
            write(text, false);
        }
    }

    @Override
    public void onResults(Bundle results) {
        if (state == State.OFF) {
            return;
        }
        String text = best(results);
        if (!text.isEmpty()) {
            write(text, true);
        }
        if (state == State.LISTENING && !text.isEmpty()) {
            listen();
        } else {
            end();
        }
    }

    @Override
    public void onError(int error) {
        if (state == State.OFF) {
            return;
        }
        boolean wasFinishing = state == State.FINISHING;
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                // Nothing more was said
                end();
                break;
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                end();
                askForMicrophone();
                break;
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                String missing = language;
                language = null;
                download(missing);
                break;
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
                language = null;
                fail(R.string.speech_no_language);
                break;
            default:
                if (wasFinishing) {
                    end();
                } else {
                    fail(R.string.speech_failed);
                }
        }
    }

    private static String best(Bundle results) {
        List<String> all = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return all == null || all.isEmpty() || all.get(0) == null ? "" : all.get(0).trim();
    }

    private void write(String text, boolean certain) {
        InputConnection to = service.getCurrentInputConnection();
        if (to == null) {
            end();
            return;
        }
        if (heard.isEmpty()) {
            lookBefore(to);
        }
        String start = text.substring(0, text.offsetByCodePoints(0, 1));
        String written = (CLOSING.contains(start) ? "" : space)
                + (capital ? start.toUpperCase(Locale.getDefault()) + text.substring(start.length()) : text);
        if (certain) {
            to.commitText(written, 1);
            heard = "";
        } else {
            to.setComposingText(written, 1);
            heard = written;
        }
    }

    private void lookBefore(InputConnection to) {
        CharSequence found = to.getTextBeforeCursor(1, 0);
        String before = found == null ? "" : found.toString();
        space = before.isEmpty() || Character.isWhitespace(before.charAt(0)) || OPENING.contains(before) ? "" : " ";
        capital = to.getCursorCapsMode(field.inputType) != 0
                // The field only wants it after the space that isn't there yet
                || !space.isEmpty() && SENTENCE_ENDS.contains(before)
                && (field.inputType & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0;
    }

    private void fail(int notice) {
        end();
        words.setNotice(service.getString(notice));
        handler.postDelayed(hideNotice, NOTICE_MS);
    }

    /** Stops at once and keeps what was heard. */
    private void end() {
        handler.removeCallbacks(giveUp);
        handler.removeCallbacks(noAnswer);
        boolean wasOn = state != State.OFF;
        state = State.OFF;
        if (!heard.isEmpty()) {
            heard = "";
            InputConnection to = service.getCurrentInputConnection();
            if (to != null) {
                to.finishComposingText();
            }
        }
        if (recognizer != null) {
            recognizer.cancel();
            recognizer.destroy();
            recognizer = null;
        }
        if (wasOn) {
            words.setNotice(null);
            onChange.run();
        }
    }

    @Override
    public void onReadyForSpeech(Bundle params) {
        handler.removeCallbacks(noAnswer);
    }

    @Override
    public void onBeginningOfSpeech() {
    }

    @Override
    public void onRmsChanged(float decibels) {
        if (state == State.LISTENING) {
            loudness = Math.max(0, Math.min(1, (decibels - QUIET) / (LOUD - QUIET)));
            onChange.run();
        }
    }

    @Override
    public void onBufferReceived(byte[] buffer) {
    }

    @Override
    public void onEndOfSpeech() {
    }

    @Override
    public void onEvent(int type, Bundle params) {
    }
}
