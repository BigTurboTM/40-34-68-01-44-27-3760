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
import android.view.inputmethod.InputConnection;

import com.shanshan.keyboard.Microphone;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Writes what is said into the text field.
 * <p>
 * Android's recognizer on the phone does the listening, never one on a server. This app has no access to the internet, and
 * neither keeps nor sees the sound.
 * <p>
 * Words are in the field as soon as they are heard, underlined until they are certain. It goes on listening through pauses, and
 * through whatever makes Android's recognizer give up, until nothing was said for a while, the microphone is tapped again, or
 * something is typed.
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
    /** How long nothing has to be said until it stops by itself. Long enough to think about the next sentence. */
    static final int SILENCE_MS = 20_000;
    /** How long the recognizer should listen through a pause itself, because words can get lost when it starts again. */
    private static final int PAUSE_MS = 5000;
    /** How often it starts again if nothing is understood in between, and how long it waits before the first time. */
    private static final int MAX_FAILURES = 5, RESTART_MS = 100;
    /** How long the recognizer has to answer, before it counts as broken. */
    private static final int ANSWER_MS = 10_000;
    /** How long Android has to begin a download. */
    private static final int DOWNLOAD_START_MS = 60_000;
    /** In the recognizer's decibels, which Android doesn't define. These are guesses. */
    private static final float QUIET = 0, LOUD = 10;
    private static final String OPENING = "([{\u201c\u2018/";

    private final InputMethodService service;
    private final FieldWords words;
    private final FieldSpeech speech;
    private final Runnable onChange;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideNotice, giveUp = this::end, noAnswer = this::noAnswer, listenAgain = this::listen;

    private State state = State.OFF;
    /** Only while it's needed, because it keeps Android's recognizer in memory. */
    private SpeechRecognizer recognizer;
    /** What the recognizer calls the language, once it is known to be on the phone. */
    private String language;
    /** The words since the last pause that are in the field, but not certain yet. */
    private String heard = "";
    /** The same, but as the recognizer had them. */
    private String raw = "";
    /** What goes in front of them, and the text before that. */
    private String space = "", before = "";
    /** Since something was understood. */
    private int failures;
    /** One of Android's numbers, or 0 if there was no answer. */
    private int lastError;
    private float loudness;

    /** @param onChange called when it starts or stops listening, or when it gets louder or quieter */
    Dictation(InputMethodService service, FieldWords words, FieldSpeech speech, Runnable onChange) {
        this.service = service;
        this.words = words;
        this.speech = speech;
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

    @Override
    public void toggle() {
        if (state == State.LISTENING) {
            state = State.FINISHING;
            handler.removeCallbacks(noAnswer);
            handler.removeCallbacks(listenAgain);
            recognizer.stopListening();
            handler.removeCallbacks(giveUp);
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
        connect();
        failures = lastError = 0;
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

    private void connect() {
        recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(service);
        recognizer.setRecognitionListener(this);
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

    /** Another recognizer, or another try, may do better without what not every recognizer knows. */
    private Intent requestToListen() {
        Intent request = request(language);
        if (failures < 2) {
            request.putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                            RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MS)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            ArrayList<String> hints = speech.hints();
            if (!hints.isEmpty()) {
                request.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, hints);
            }
        }
        return request;
    }

    private static Intent request(String language) {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                // For the commas. The rest of it is taken out again.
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

    private void noAnswer() {
        lastError = 0;
        if (state == State.LISTENING && failures < 2) {
            // Two of these are enough, because each takes long
            failures = Math.max(failures, MAX_FAILURES - 2);
            listenAgain(true);
        } else {
            fail(R.string.speech_failed);
        }
    }

    private void listen() {
        if (state == State.PREPARING) {
            expectSilence();
        }
        state = State.LISTENING;
        expectAnswer();
        loudness = 0;
        words.setNotice(service.getString(R.string.speech_listening));
        recognizer.startListening(requestToListen());
    }

    /** From now on, it stops by itself when nothing is said for a while. */
    private void expectSilence() {
        handler.removeCallbacks(giveUp);
        handler.postDelayed(giveUp, SILENCE_MS);
    }

    /**
     * The recognizer has stopped, but nobody asked it to.
     *
     * @param isBroken whether another one is needed
     */
    private void listenAgain(boolean isBroken) {
        settle();
        handler.removeCallbacks(noAnswer);
        handler.removeCallbacks(listenAgain);
        loudness = 0;
        if (!isBroken) {
            handler.postDelayed(listenAgain, RESTART_MS);
        } else if (++failures > MAX_FAILURES) {
            fail(R.string.speech_failed);
        } else {
            disconnect();
            connect();
            // It may need a moment, and more than that if the last one was too short
            handler.postDelayed(listenAgain, (long) RESTART_MS << failures - 1);
        }
    }

    @Override
    public void onPartialResults(Bundle results) {
        understood(results, false);
    }

    /** One of several results, while it goes on listening. */
    @Override
    public void onSegmentResults(Bundle results) {
        understood(results, true);
    }

    private void understood(Bundle results, boolean certain) {
        List<String> guesses = guesses(results);
        if (state == State.OFF || guesses.isEmpty()) {
            return;
        }
        handler.removeCallbacks(noAnswer);
        failures = 0;
        if (state == State.LISTENING) {
            expectSilence();
        }
        write(guesses, certain);
    }

    @Override
    public void onResults(Bundle results) {
        understood(results, true);
        if (state == State.LISTENING) {
            if (guesses(results).isEmpty()) {
                listenAgain(false);
            } else {
                // At once, to miss as little as possible
                listen();
            }
        } else if (state == State.FINISHING) {
            end();
        }
    }

    @Override
    public void onEndOfSegmentedSession() {
        if (state == State.LISTENING) {
            listenAgain(false);
        } else if (state == State.FINISHING) {
            end();
        }
    }

    @Override
    public void onError(int error) {
        if (state == State.OFF) {
            return;
        }
        if (state == State.FINISHING) {
            end();
            return;
        }
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                // Only a pause
                listenAgain(false);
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
                // Such as being busy with the last words, or stopped by Android
                lastError = error;
                listenAgain(true);
        }
    }

    /** What the recognizer may have heard, the best guess first. Empty if it heard nothing. */
    private static List<String> guesses(Bundle results) {
        List<String> all = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        List<String> guesses = new ArrayList<>();
        for (String guess : all == null ? List.<String>of() : all) {
            String plain = guess == null ? "" : SpokenText.plain(guess);
            if (!plain.isEmpty()) {
                guesses.add(plain);
            } else if (guesses.isEmpty()) {
                // The best guess is that nothing was said
                break;
            }
        }
        return guesses;
    }

    private void write(List<String> guesses, boolean certain) {
        InputConnection to = service.getCurrentInputConnection();
        if (to == null) {
            end();
            return;
        }
        if (heard.isEmpty()) {
            lookBefore(to);
        }
        String text = speech.understand(guesses, before);
        String written = (text.startsWith(",") ? "" : space) + text;
        raw = guesses.get(0);
        if (certain) {
            to.commitText(written, 1);
            heard = "";
            speech.wrote(raw, text, before);
        } else {
            to.setComposingText(written, 1);
            heard = written;
        }
    }

    private void lookBefore(InputConnection to) {
        CharSequence found = to.getTextBeforeCursor(FieldSpeech.LEAD, 0);
        before = found == null ? "" : found.toString();
        String last = before.isEmpty() ? "" : before.substring(before.length() - 1);
        space = last.isEmpty() || Character.isWhitespace(last.charAt(0)) || OPENING.contains(last) ? "" : " ";
    }

    /** What was heard so far stays, although it isn't certain. */
    private void settle() {
        if (heard.isEmpty()) {
            return;
        }
        String written = heard.trim();
        heard = "";
        InputConnection to = service.getCurrentInputConnection();
        if (to != null) {
            to.finishComposingText();
            speech.wrote(raw, written, before);
        }
    }

    private void fail(int notice) {
        // Without the number nobody could tell from a phone what went wrong
        String text = notice == R.string.speech_failed ? service.getString(notice, lastError) : service.getString(notice);
        end();
        words.setNotice(text);
        handler.postDelayed(hideNotice, NOTICE_MS);
    }

    private void disconnect() {
        if (recognizer != null) {
            recognizer.setRecognitionListener(null);
            recognizer.cancel();
            recognizer.destroy();
            recognizer = null;
        }
    }

    /** Stops at once and keeps what was heard. */
    private void end() {
        handler.removeCallbacks(giveUp);
        handler.removeCallbacks(noAnswer);
        handler.removeCallbacks(listenAgain);
        boolean wasOn = state != State.OFF;
        state = State.OFF;
        settle();
        disconnect();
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
        if (state == State.LISTENING) {
            expectAnswer();
        }
    }

    @Override
    public void onEvent(int type, Bundle params) {
    }
}
