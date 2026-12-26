package com.shanshan.keyboard.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.Looper;
import android.speech.RecognitionSupport;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.text.Selection;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import com.shanshan.keyboard.words.TypingMemory;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSpeechRecognizer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DictationTest {
    public static class Service extends InputMethodService {
        Field field;

        @Override
        public InputConnection getCurrentInputConnection() {
            return field;
        }
    }

    private Service service;
    private Field field;
    private FieldWords words;
    private Dictation dictation;
    private final EditorInfo info = new EditorInfo();

    @Before
    public void create() {
        Locale.setDefault(Locale.US);
        service = Robolectric.setupService(Service.class);
        service.field = field = new Field(service);
        shadowOf(service.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO);
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true);
        words = new FieldWords(service, TypingMemory.get(service), task -> { }, () -> { });
        words.setCapitals(new FieldWords.Capitals() {
            @Override
            public boolean isShiftActive() {
                return false;
            }

            @Override
            public boolean isLocked() {
                return false;
            }

            @Override
            public void used() {
            }
        });
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        words.start(info, false);
        dictation = new Dictation(service, words, () -> { });
    }

    private ShadowSpeechRecognizer recognizer() {
        shadowOf(Looper.getMainLooper()).idle();
        return shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer());
    }

    private void start(String... installed) {
        dictation.toggle();
        RecognitionSupport.Builder support = new RecognitionSupport.Builder().addSupportedOnDeviceLanguage("en-US");
        for (String language : installed) {
            support.addInstalledOnDeviceLanguage(language);
        }
        recognizer().triggerSupportResult(support.build());
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static Bundle said(String text) {
        Bundle results = new Bundle();
        results.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(List.of(text)));
        return results;
    }

    private void hears(String text) {
        recognizer().triggerOnPartialResults(said(text));
    }

    private void understands(String text) {
        recognizer().triggerOnResults(said(text));
    }

    private void write(String text) {
        field.commitText(text, 1);
    }

    private void shows(String text) {
        assertEquals(text, field.text.toString());
    }

    private boolean isUncertain() {
        return BaseInputConnection.getComposingSpanStart(field.text) >= 0;
    }

    @Test
    public void writesWhileListening() {
        start("en-US");
        assertEquals("Listening", words.notice());
        hears("can you");
        shows("can you");
        assertTrue(isUncertain());
        hears("can you order");
        understands("Can you order me a coffee?");
        shows("can you order me a coffee");
        assertFalse(isUncertain());
    }

    @Test
    public void goesOnAfterAPause() {
        start("en-US");
        understands("I am late.");
        assertTrue(dictation.isOn());
        hears("order");
        understands("order me a coffee");
        understands("please");
        shows("I am late order me a coffee please");
    }

    @Test
    public void silenceEndsIt() {
        start("en-US");
        understands("hello");
        recognizer().triggerOnError(SpeechRecognizer.ERROR_NO_MATCH);
        assertFalse(dictation.isOn());
        assertNull(words.notice());
        shows("hello");
    }

    @Test
    public void secondTapWaitsForTheLastWords() {
        start("en-US");
        hears("see you");
        dictation.toggle();
        assertFalse(dictation.isOn());
        understands("see you soon");
        shows("see you soon");
        assertFalse(isUncertain());
        assertNull(words.notice());
    }

    @Test
    public void lastWordsDontTakeForever() {
        start("en-US");
        hears("see you");
        dictation.toggle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        shows("see you");
        assertFalse(isUncertain());
    }

    @Test
    public void typingKeepsWhatWasHeard() {
        start("en-US");
        hears("see you");
        ShadowSpeechRecognizer before = recognizer();
        dictation.interrupt();
        write("!");
        shows("see you!");
        before.triggerOnResults(said("see you soon"));
        shows("see you!");
        assertFalse(dictation.isOn());
    }

    @Test
    public void movingTheCursorEndsIt() {
        write("Hi. ");
        start("en-US");
        hears("see you");
        dictation.cursorMoved(11, 11, 4, 11);
        assertTrue(dictation.isOn());
        dictation.cursorMoved(1, 1, 4, 11);
        assertFalse(dictation.isOn());
    }

    @Test
    public void spacesFitTheTextBefore() {
        write("Call (");
        start("en-US");
        understands("maybe");
        shows("Call (maybe");
        understands(", or not");
        shows("Call (maybe, or not");
    }

    @Test
    public void marksAloneAreNothing() {
        start("en-US");
        hears("?");
        shows("");
        understands("...");
        shows("");
        assertFalse(dictation.isOn());
    }

    @Test
    public void replacesTheSelection() {
        write("Hi Bob");
        Selection.setSelection(field.text, 3, 6);
        start("en-US");
        hears("Robin");
        understands("Robin");
        shows("Hi robin");
    }

    @Test
    public void takesTheLanguageFromAnotherCountry() {
        start("de-DE", "en-GB");
        assertTrue(dictation.isOn());
        assertEquals("en-GB", recognizer().getLastRecognizerIntent().getStringExtra(RecognizerIntent.EXTRA_LANGUAGE));
        assertNull(Dictation.match("fr-FR", List.of("de-DE", "en-GB")));
        assertEquals("en_US", Dictation.match("en-US", List.of("en-GB", "en_US")));
    }

    @Test
    public void downloadsAMissingLanguage() {
        start("de-DE");
        assertFalse(dictation.isOn());
        assertEquals(service.getString(R.string.speech_downloading), words.notice());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(6));
        assertNull(words.notice());
    }

    @Test
    public void givesUpOnARecognizerThatNeverAnswers() {
        dictation.toggle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
        assertFalse(dictation.isOn());
        assertEquals(service.getString(R.string.speech_failed), words.notice());
        interruptAndStart();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
        assertFalse("it never said that it is ready", dictation.isOn());
        interruptAndStart();
        recognizer().triggerOnReadyForSpeech(new Bundle());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
        assertTrue("silence is for the recognizer to notice", dictation.isOn());
    }

    private void interruptAndStart() {
        dictation.interrupt();
        dictation = new Dictation(service, words, () -> { });
        start("en-US");
    }

    @Test
    public void asksForTheMicrophone() {
        shadowOf(service.getApplication()).denyPermissions(Manifest.permission.RECORD_AUDIO);
        dictation.toggle();
        Intent asked = shadowOf(service.getApplication()).getNextStartedActivity();
        assertEquals(MicrophoneActivity.class.getName(), asked.getComponent().getClassName());
        assertFalse(dictation.isOn());
    }

    @Test
    public void saysWhenThePhoneCannot() {
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false);
        dictation.toggle();
        assertFalse(dictation.isOn());
        assertEquals(service.getString(R.string.speech_missing), words.notice());
        dictation.interrupt();
        assertNull(words.notice());
    }
}
