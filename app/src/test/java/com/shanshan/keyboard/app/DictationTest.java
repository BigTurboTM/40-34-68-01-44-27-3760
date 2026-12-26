package com.shanshan.keyboard.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.os.Looper;
import android.text.InputType;
import android.text.Selection;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import com.shanshan.keyboard.speech.Ear;
import com.shanshan.keyboard.speech.HeardWord;
import com.shanshan.keyboard.words.TypingMemory;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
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

    /** Hears what the test says. */
    private final Dictation.Listening listening = new Dictation.Listening() {
        @Override
        public Ear start(Ear.Listener listener) {
            ear = listener;
            isReleased = false;
            return new Ear(null, null, listener);
        }

        @Override
        public void release() {
            isReleased = true;
        }
    };
    private Ear.Listener ear;
    private boolean isReleased;

    private Service service;
    private Field field;
    private FieldWords words;
    private TypingMemory memory;
    private Dictation dictation;
    private FieldSpeech speech;
    private final EditorInfo info = new EditorInfo();

    @Before
    public void create() {
        Locale.setDefault(Locale.US);
        service = Robolectric.setupService(Service.class);
        service.field = field = new Field(service);
        shadowOf(service.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO);
        memory = TypingMemory.get(service);
        memory.load();
        words = new FieldWords(service, memory, task -> { }, () -> { });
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
        speech = new FieldSpeech(service, memory, words, Runnable::run);
        dictation = new Dictation(service, words, speech, listening, () -> { });
    }

    private void start() {
        dictation.toggle();
    }

    private static List<HeardWord> words(String text, float certainty) {
        List<HeardWord> words = new ArrayList<>();
        for (String word : text.split(" ")) {
            if (!word.isEmpty()) {
                words.add(new HeardWord(word, certainty));
            }
        }
        return words;
    }

    private void hears(String text) {
        ear.heard(words(text, 1), false);
        waits(0);
    }

    private void understands(String text) {
        ear.heard(words(text, 1), true);
        waits(0);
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
        start();
        assertEquals("Listening", words.notice());
        hears("can you");
        shows("can you");
        assertTrue(isUncertain());
        hears("can you order");
        understands("Can you order me a coffee?");
        shows("can you order me a coffee?");
        assertFalse(isUncertain());
    }

    /** The model often takes the end of what it has heard so far for the end of a question. */
    @Test
    public void onlyACertainQuestionGetsItsMark() {
        start();
        hears("Can you?");
        shows("can you");
        hears("Can you come? I think?");
        shows("can you come? I think");
        understands("Can you come? I think so.");
        shows("can you come? I think so");
        understands("When?");
        shows("can you come? I think so when?");
    }

    @Test
    public void aQuestionDoesNotEndWithinASentence() {
        writeAround("are you coming ", "to the party");
        start();
        understands("With me?");
        shows("are you coming with me to the party");
    }

    @Test
    public void aQuestionHasOneMark() {
        writeAround("are you coming", "?");
        start();
        understands("With me?");
        shows("are you coming with me?");
    }

    @Test
    public void aQuestionCanGoInFrontOfASentence() {
        writeAround("hi! ", "I'm late");
        start();
        understands("How are you?");
        shows("hi! how are you? I'm late");
    }

    @Test
    public void aQuestionCanEndTheText() {
        writeAround("I'm late, ", "\nbye");
        start();
        understands("Are you there?");
        shows("I'm late, are you there?\nbye");
    }

    @Test
    public void goesOnAfterAPause() {
        start();
        understands("I am late.");
        assertTrue(dictation.isOn());
        hears("order");
        understands("order me a coffee");
        understands("please");
        shows("I am late order me a coffee please");
    }

    private void waits(int ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test
    public void learnsFromCorrections() {
        start();
        dictation.interrupt();
        for (int i = 0; i < 2; i++) {
            field.text.clear();
            dictation.toggle();
            understands("tell shaun I'm late");
            dictation.toggle();
            ear.done();
            waits(1000);
            int at = field.text.toString().indexOf("shaun");
            field.text.replace(at, at + 5, "Shan");
            speech.changed();
            waits(1000);
            // Sent
            field.text.clear();
            speech.changed();
            waits(1000);
        }
        dictation.toggle();
        hears("where is shaun");
        shows("where is shan");
        understands("where is shaun");
        shows("where is shan");
        memory.forget();
    }

    @Test
    public void learnsNothingInPrivate() {
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        words.start(info, false);
        for (int i = 0; i < 3; i++) {
            field.text.clear();
            speech.wrote("ask niamh", "ask niamh", "");
            write("ask neeve");
            speech.changed();
            waits(1000);
            speech.finish();
        }
        assertEquals("ask niamh", speech.understand(List.of("ask", "niamh"), new float[] {1, 1}, ""));
    }

    @Test
    public void onlyALongSilenceEndsIt() {
        start();
        waits(Dictation.SILENCE_MS - 1000);
        hears("hello");
        waits(Dictation.SILENCE_MS - 1000);
        assertTrue(dictation.isOn());
        assertFalse(isReleased);
        waits(2000);
        assertFalse(dictation.isOn());
        assertNull(words.notice());
        // A busy phone can be behind
        understands("hello there");
        ear.done();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(isReleased);
        assertFalse(isUncertain());
        shows("hello there");
    }

    @Test
    public void uncertainWordsCanGoAgain() {
        write("Oh");
        start();
        hears("hm");
        shows("Oh hm");
        hears("");
        shows("Oh");
        understands("well");
        shows("Oh well");
        understands("");
        shows("Oh well");
        assertTrue(dictation.isOn());
    }

    @Test
    public void saysWhenItFails() {
        start();
        hears("hello");
        ear.failed(new IOException("test"));
        waits(0);
        assertFalse(dictation.isOn());
        assertTrue(isReleased);
        shows("hello");
        assertEquals(service.getString(R.string.speech_failed), words.notice());
        waits(6000);
        assertNull(words.notice());
    }

    @Test
    public void takesOwnWordsWhenUncertain() {
        for (int i = 0; i < 3; i++) {
            memory.learn(null, "niamh");
        }
        start();
        ear.heard(words("ask neamh", 0.5f), true);
        waits(0);
        shows("ask niamh");
        memory.forget();
    }

    @Test
    public void secondTapWaitsForTheLastWords() {
        start();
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
        start();
        hears("see you");
        dictation.toggle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Dictation.LAST_WORDS_MS + 1000));
        shows("see you");
        assertFalse(isUncertain());
    }

    @Test
    public void typingKeepsWhatWasHeard() {
        start();
        hears("see you");
        Ear.Listener before = ear;
        dictation.interrupt();
        write("!");
        shows("see you!");
        before.heard(words("see you soon", 1), true);
        before.done();
        waits(0);
        shows("see you!");
        assertFalse(dictation.isOn());
    }

    @Test
    public void movingTheCursorEndsIt() {
        write("Hi. ");
        start();
        hears("see you");
        dictation.cursorMoved(11, 11, 4, 11);
        assertTrue(dictation.isOn());
        dictation.cursorMoved(1, 1, 4, 11);
        assertFalse(dictation.isOn());
    }

    @Test
    public void spacesFitTheTextBefore() {
        write("Call (");
        start();
        understands("maybe");
        shows("Call (maybe");
        understands(", or not");
        shows("Call (maybe, or not");
    }

    private void writeAround(String before, String after) {
        field.text.clear();
        write(before + after);
        Selection.setSelection(field.text, before.length());
    }

    /** Says "new" where the bar is. */
    private void fits(String text, String result) {
        int at = text.indexOf('|');
        writeAround(text.substring(0, at), text.substring(at + 1));
        hears("new");
        shows(result);
        understands("New.");
        shows(result);
    }

    @Test
    public void spacesFitTheTextAfter() {
        start();
        fits("the |car", "the new car");
        fits("the| car", "the new car");
        fits("the|car", "the new car");
        fits("|car", "new car");
        fits("the |(red) car", "the new (red) car");
        fits("call |@bob", "call new @bob");
        fits("the|\ncar", "the new\ncar");
    }

    @Test
    public void noSpaceInFrontOfClosingMarks() {
        start();
        fits("the|, car", "the new, car");
        fits("the car|.", "the car new.");
        fits("the (car|)", "the (car new)");
        fits("a|-b", "a new-b");
    }

    @Test
    public void someMarksOpenAfterASpace() {
        start();
        fits("say |\"hi\"", "say new \"hi\"");
        fits("say \"hi|\"", "say \"hi new\"");
        fits("a |- b", "a new - b");
    }

    @Test
    public void goesOnBetweenWords() {
        writeAround("the ", "car");
        start();
        understands("big");
        hears("old");
        understands("old red");
        shows("the big old red car");
    }

    @Test
    public void takesTheSpaceBackWithTheWords() {
        writeAround("the ", "car");
        start();
        hears("hm");
        shows("the hm car");
        hears("");
        shows("the car");
    }

    @Test
    public void marksAloneAreNothing() {
        start();
        hears("?");
        shows("");
        understands("...");
        shows("");
        assertTrue(dictation.isOn());
    }

    @Test
    public void replacesTheSelection() {
        write("Hi Bob");
        Selection.setSelection(field.text, 3, 6);
        start();
        hears("Robin");
        understands("Robin");
        shows("Hi robin");
    }

    @Test
    public void asksForTheMicrophone() {
        shadowOf(service.getApplication()).denyPermissions(Manifest.permission.RECORD_AUDIO);
        dictation.toggle();
        Intent asked = shadowOf(service.getApplication()).getNextStartedActivity();
        assertEquals(MicrophoneActivity.class.getName(), asked.getComponent().getClassName());
        assertFalse(dictation.isOn());
    }

}
