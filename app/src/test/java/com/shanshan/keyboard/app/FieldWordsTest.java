package com.shanshan.keyboard.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.graphics.RectF;
import android.inputmethodservice.InputMethodService;
import android.os.Looper;
import android.text.InputType;
import android.text.Selection;
import android.view.MotionEvent;
import android.view.View;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.SurroundingText;

import androidx.test.core.app.ApplicationProvider;

import com.shanshan.keyboard.Key;
import com.shanshan.keyboard.KeyboardView;
import com.shanshan.keyboard.Suggestions.Suggestion;
import com.shanshan.keyboard.words.TypingMemory;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Types with the keyboard into a text field, with the words that the app comes with. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w411dp-h960dp-420dpi")
public class FieldWordsTest {
    private static final int MESSAGE = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private static final int LOWER = InputType.TYPE_CLASS_TEXT;

    private final Context context = ApplicationProvider.getApplicationContext();
    private final InputMethodService service = mock(InputMethodService.class);
    private final TypingMemory memory = TypingMemory.get(context);
    private Field field;
    private FieldWords words;
    private TextKeys keys;
    private int fields;

    @Before
    public void create() {
        field = new Field(context);
        when(service.getCurrentInputConnection()).thenAnswer(call -> field);
        when(service.getString(anyInt())).thenAnswer(call -> context.getString(call.getArgument(0)));
        when(service.getString(anyInt(), any())).thenAnswer(call -> context.getString(call.getArgument(0), (Object) call.getArgument(1)));
        doAnswer(call -> {
            if ((int) call.getArgument(0) == KeyEvent.KEYCODE_ENTER) {
                field.commitText("\n", 1);
            }
            return null;
        }).when(service).sendDownUpKeyEvents(anyInt());
        words = new FieldWords(service, memory, Runnable::run, () -> { });
        keys = new TextKeys(service, words, () -> { }, () -> { });
        start(MESSAGE, 0);
    }

    @After
    public void forget() throws InterruptedException {
        memory.setLearning(true);
        words.finish();
        // It is forgotten on another thread, and the next test has the same memory. This word shows when that is done.
        for (int i = 0; i < 3; i++) {
            memory.learn(null, "zorbmarker");
        }
        assertTrue(knows("zorbmarker"));
        memory.forget();
        for (int i = 0; i < 1000 && knows("zorbmarker"); i++) {
            Thread.sleep(10);
        }
        assertFalse("it takes too long to forget", knows("zorbmarker"));
    }

    private void start(int inputType, int options) {
        EditorInfo info = new EditorInfo();
        info.fieldId = ++fields;
        info.inputType = inputType;
        info.imeOptions = options;
        keys.start(info);
        settle();
    }

    private void settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS);
        keys.cursorMoved();
        words.changed();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS);
    }

    private void press(String name) {
        keys.press(Key.get(name));
        keys.release(Key.get(name));
        settle();
    }

    private void type(String text) {
        for (char c : text.toCharArray()) {
            String key = c == ' ' ? "Space" : c == '\n' ? "Enter" : String.valueOf(Character.toLowerCase(c));
            if (Character.isUpperCase(c) && !keys.isShiftActive()) {
                press("Shift");
            }
            press(key);
        }
    }

    private void cursorTo(int place) {
        Selection.setSelection(field.text, place);
        settle();
    }

    private void shows(String text) {
        assertEquals(text, field.text.toString());
    }

    private List<String> bar() {
        List<String> labels = new ArrayList<>();
        for (Suggestion suggestion : words.all()) {
            labels.add(suggestion.label);
        }
        return labels;
    }

    private Suggestion find(String label) {
        for (Suggestion suggestion : words.all()) {
            if (suggestion.label.equals(label)) {
                return suggestion;
            }
        }
        throw new AssertionError(label + " is not in " + bar());
    }

    private void choose(String label) {
        words.choose(find(label));
        settle();
    }

    @Test
    public void suggestsTheWordAndTheNextOne() {
        assertEquals(3, bar().size());
        type("happy birt");
        assertEquals("birthday", bar().get(0));
        choose("birthday");
        shows("happy birthday ");
        type("to");
        shows("happy birthday to");
    }

    @Test
    public void suggestionsHaveACapitalWhereLettersDo() {
        // The first one is "I", which always has a capital
        assertTrue("not where typing begins: " + bar(), Character.isLowerCase(bar().get(1).charAt(0)));
        type("yes. ");
        assertTrue(bar().toString(), Character.isUpperCase(bar().get(1).charAt(0)));
        type("thank ");
        assertTrue(bar().contains("you"));
        press("Shift");
        assertTrue(bar().contains("You"));
        choose("You");
        assertFalse("it was for this word", keys.isShiftActive());
        shows("yes. Thank You ");
    }

    @Test
    public void punctuationTakesTheSpaceOfAChosenWord() {
        type("thank ");
        choose("you");
        type(".");
        shows("thank you.");
        type(" no ,");
        shows("thank you. No ,");
    }

    @Test
    public void typosAreOnlyFixedWhenChosen() {
        type("Open teh door");
        shows("Open teh door");
        assertEquals("teh \u2192 the", bar().get(0));
        choose("teh \u2192 the");
        shows("Open the door");
        assertEquals("Undo the", bar().get(0));
        choose("Undo the");
        shows("Open teh door");
    }

    @Test
    public void anOlderWordIsFixedInItsPlace() {
        type("Teh door is open and nobody is at home ");
        cursorTo(field.text.length());
        choose("Teh \u2192 The");
        shows("The door is open and nobody is at home ");
        type("n");
        shows("The door is open and nobody is at home n");
    }

    @Test
    public void aDismissedFixDoesNotComeBack() {
        type("Open teh ");
        words.dismiss(find("teh \u2192 the"));
        settle();
        assertFalse(bar().toString().contains("\u2192"));
        type("teh ");
        assertFalse(bar().toString().contains("\u2192"));
    }

    @Test
    public void apostrophesAndICorrectThemselvesAndCanBeUndone() {
        type("well i dont ");
        shows("well I don't ");
        assertEquals("Undo don't", bar().get(0));
        type("know ");
        choose("Undo don't");
        shows("well I dont know ");
        type("so ");
        shows("well I dont know so ");
    }

    @Test
    public void whoeverTypesItAgainMeansIt() {
        type("dont ");
        shows("don't ");
        for (int i = 0; i < 6; i++) {
            press("Bksp");
        }
        type("dont ");
        shows("dont ");
    }

    @Test
    public void textThatWasThereIsLeftAlone() {
        field.commitText("dont fix teh old ", 1);
        settle();
        assertFalse(bar().toString(), bar().toString().contains("\u2192"));
        type("words ");
        shows("dont fix teh old words ");
        assertFalse(bar().toString(), bar().toString().contains("\u2192"));
    }

    @Test
    public void nothingInTheMiddleOfAWord() {
        type("Hello");
        cursorTo(3);
        assertEquals(0, bar().size());
        cursorTo(5);
        Selection.setSelection(field.text, 0, 5);
        settle();
        assertEquals(0, bar().size());
    }

    @Test
    public void aWordBeforeASpaceGetsNoSecondOne() {
        type("Thank  very");
        cursorTo(6);
        type("yo");
        choose("you");
        shows("Thank you very");
    }

    private void send(String text) {
        type(text);
        field.text.clear();
        settle();
    }

    private boolean knows(String word) {
        return !memory.predict(null, word.substring(0, word.length() - 1), false, 3).isEmpty();
    }

    @Test
    public void wordsAreLearnedAfterThreeUses() {
        send("ask Zorblax");
        send("ask Zorblax");
        assertFalse(knows("zorblax"));
        send("ask Zorblax");
        assertTrue(knows("zorblax"));
        type("ask zor");
        assertEquals("Zorblax", bar().get(0));
    }

    @Test
    public void enterFinishesAWord() {
        type("ask zorblax\nask zorblax\nask zorblax\n");
        assertTrue(knows("zorblax"));
    }

    @Test
    public void aWordCountsOnceEvenIfTheKeyboardGoesAway() {
        type("ask zorblax now ");
        for (int i = 0; i < 4; i++) {
            words.finish();
            words.changed();
            settle();
        }
        assertFalse(knows("zorblax"));
    }

    /** Most words can come from the bar, so they have to count like typed ones. */
    @Test
    public void wordsFromTheBarAreLearned() {
        start(MESSAGE, 0);
        type("purple ");
        assertFalse(bar().toString(), bar().contains("birthday"));
        field.text.clear();
        for (int i = 0; i < 4; i++) {
            start(MESSAGE, 0);
            type("purple birt");
            choose("birthday");
            shows("purple birthday ");
            send("");
        }
        start(MESSAGE, 0);
        type("purple ");
        assertTrue(bar().toString(), bar().contains("birthday"));
        // Without typing a letter of it
        choose("birthday");
        shows("purple birthday ");
    }

    @Test
    public void nothingIsLearnedWhereItMustNot() {
        for (int i = 0; i < 4; i++) {
            start(MESSAGE, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            send("ask zorblax");
            for (int type : new int[] {InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS}) {
                start(LOWER | type, 0);
                type("ask zorblax dont ");
                assertEquals(0, bar().size());
                shows("ask zorblax dont ");
                field.text.clear();
            }
        }
        start(MESSAGE, 0);
        memory.setLearning(false);
        for (int i = 0; i < 4; i++) {
            send("ask zorblax");
        }
        assertFalse(knows("zorblax"));
        // What someone pasted wasn't typed
        memory.setLearning(true);
        for (int i = 0; i < 4; i++) {
            field.commitText("ask zorblax now ", 1);
            settle();
            send("yes ");
        }
        assertFalse(knows("zorblax"));
    }

    @Test
    public void aFieldThatSaysNothingGetsNoSuggestions() {
        field = new Field(context) {
            @Override
            public SurroundingText getSurroundingText(int before, int after, int flags) {
                return null;
            }
        };
        start(MESSAGE, 0);
        type("dont teh ");
        shows("dont teh ");
        assertEquals(0, bar().size());
    }

    @Test
    public void longTextsKeepWorking() {
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            type("nobody was at home ");
            expected.append("nobody was at home ");
        }
        type("teh ");
        choose("teh \u2192 the");
        shows(expected + "the ");
        assertNotNull(words.all());
    }

    /** Browsers answer from another process, sometimes a moment late. */
    @Test
    public void aFieldThatIsLateLosesNothing() {
        String[] late = {null};
        field = new Field(context) {
            @Override
            public SurroundingText getSurroundingText(int before, int after, int flags) {
                if (late[0] != null) {
                    String text = late[0];
                    late[0] = null;
                    return new SurroundingText(text, text.length(), text.length(), -1);
                }
                return super.getSurroundingText(before, after, flags);
            }
        };
        start(MESSAGE, 0);
        type("open teh ");
        late[0] = "Open teh";
        type("d");
        assertEquals("teh \u2192 the", bar().get(0));
    }

    @Test
    public void anOlderWordIsFixedWhereTheFieldDoesNotKnowItsPlace() {
        field = new Field(context) {
            @Override
            public SurroundingText getSurroundingText(int before, int after, int flags) {
                SurroundingText text = super.getSurroundingText(before, after, flags);
                return new SurroundingText(text.getText(), text.getSelectionStart(), text.getSelectionEnd(), -1);
            }
        };
        start(MESSAGE, 0);
        type("Teh door is open and nobody is at home ");
        choose("Teh \u2192 The");
        shows("The door is open and nobody is at home ");
        assertTrue(bar().contains("Undo The"));
    }

    // Where the thumbs land

    private KeyboardView view;

    private void touch(String key, float right) {
        if (view == null) {
            view = new KeyboardView(context, keys);
            view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED);
            view.layout(0, 0, 1080, view.getMeasuredHeight());
            memory.aim().setLanguage(words);
        }
        view.setAim(memory.aim());
        RectF bounds = view.boundsOf(Key.get(key));
        for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(0, 0, action, bounds.centerX() + right * bounds.width(), bounds.centerY(), 0);
            view.dispatchTouchEvent(event);
            event.recycle();
        }
        settle();
    }

    /** Touches these keys, each this share of its width right of its middle. */
    private void touches(String text, float right) {
        for (char c : text.toCharArray()) {
            touch(c == ' ' ? "Space" : String.valueOf(c), c == ' ' ? 0 : right);
        }
    }

    private String landings() {
        try {
            return memory.aim().toJson().getJSONObject("tall").toString();
        } catch (org.json.JSONException e) {
            throw new AssertionError(e);
        }
    }

    private void learnedFrom(String letters) {
        for (char letter = 'a'; letter <= 'z'; letter++) {
            assertEquals(landings() + " " + letter, letters.indexOf(letter) >= 0, landings().contains("\"" + letter + "\""));
        }
    }

    @Test
    public void theWordSoFarDecidesBetweenTwoLetters() {
        start(LOWER, 0);
        touches("th", 0);
        touch("w", .45f);
        shows("the");
        touch("Space", 0);
        touches("t", 0);
        touch("w", .45f);
        shows("the tw");
    }

    @Test
    public void landingsAreLearnedFromWords() {
        start(LOWER, 0);
        touches("the", 0);
        learnedFrom("");
        touch("Space", 0);
        learnedFrom("the");
        touches("xqzv ", 0);
        learnedFrom("the");
    }

    @Test
    public void landingsAreLearnedFromTheWordThatWasMeant() {
        start(LOWER, 0);
        touches("becausr ", 0);
        learnedFrom("");
        choose("becausr \u2192 because");
        // R was too far from E to have been meant for it
        learnedFrom("becaus");
    }

    @Test
    public void landingsAreLearnedFromAChosenWord() {
        start(LOWER, 0);
        touches("tomorr", 0);
        choose("tomorrow");
        learnedFrom("tomr");
    }

    @Test
    public void noLandingsAreLearnedWhereNothingIs() {
        start(LOWER, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        touches("the ", 0);
        start(LOWER | InputType.TYPE_TEXT_VARIATION_PASSWORD, 0);
        touches("the ", 0);
        touches("the", 0);
        start(LOWER, 0);
        touch("Space", 0);
        learnedFrom("");
        memory.setLearning(false);
        touches("the ", 0);
        learnedFrom("");
    }

    @Test
    public void aWordInAnotherFieldIsNotLearned() {
        start(LOWER, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        touches("the", 0);
        field = new Field(context);
        start(LOWER, 0);
        touches("and ", 0);
        learnedFrom("and");
    }

    @Test
    public void landingsAreForgottenWithTheWords() {
        start(LOWER, 0);
        touches("the ", 0);
        memory.forget();
        learnedFrom("");
    }
}
