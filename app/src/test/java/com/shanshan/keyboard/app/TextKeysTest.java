package com.shanshan.keyboard.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;

import androidx.test.core.app.ApplicationProvider;

import com.shanshan.keyboard.Key;
import com.shanshan.keyboard.words.TypingMemory;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TextKeysTest {
    private static final int SENTENCES = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;

    private final Context context = ApplicationProvider.getApplicationContext();
    private final InputMethodService service = mock(InputMethodService.class);
    private Field field;
    private TextKeys keys;

    @Before
    public void create() {
        field = new Field(context);
        when(service.getCurrentInputConnection()).thenReturn(field);
        when(service.getString(anyInt())).thenAnswer(call -> context.getString(call.getArgument(0)));
        keys = new TextKeys(service, new FieldWords(service, TypingMemory.get(context), task -> { }, () -> { }), () -> { }, () -> { });
    }

    private void start(int inputType, int options) {
        EditorInfo info = new EditorInfo();
        info.inputType = inputType;
        info.imeOptions = options;
        keys.start(info);
    }

    private void tap(String... names) {
        for (String name : names) {
            keys.press(Key.get(name));
            keys.release(Key.get(name));
            keys.cursorMoved();
            SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 500);
        }
    }

    private void shows(String text) {
        assertEquals(text, field.text.toString());
    }

    @Test
    public void typingDoesNotBeginWithACapital() {
        for (int capitals : new int[]{InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, InputType.TYPE_TEXT_FLAG_CAP_WORDS}) {
            field.text.clear();
            start(InputType.TYPE_CLASS_TEXT, 0);
            start(InputType.TYPE_CLASS_TEXT | capitals, 0);
            assertFalse(keys.isShiftActive());
            tap("\"");
            assertFalse("a symbol is not a beginning", keys.isShiftActive());
            tap("h", "i");
            shows("\"hi");
        }
    }

    @Test
    public void typingDoesNotBeginWithACapitalAfterOldText() {
        field.commitText("Old. ", 1);
        start(SENTENCES, 0);
        keys.cursorMoved();
        assertFalse(keys.isShiftActive());
        tap("h", "i", ".", "Space", "y");
        shows("Old. hi. Y");
    }

    @Test
    public void theNextMessageDoesNotBeginWithACapital() {
        start(SENTENCES, 0);
        tap("h", "i", ".", "Space");
        assertTrue(keys.isShiftActive());
        field.text.clear();
        keys.cursorMoved();
        assertFalse(keys.isShiftActive());
    }

    @Test
    public void laterSentencesStartWithACapital() {
        start(SENTENCES, 0);
        tap("h", "i", ".", "Space", "y", "o", "Space", "u");
        shows("hi. Yo u");
    }

    @Test
    public void onlyWhereTheAppWantsIt() {
        start(InputType.TYPE_CLASS_TEXT, 0);
        tap("h", "i", ".", "Space", "y");
        shows("hi. y");
        start(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, 0);
        tap("a", "b");
        shows("hi. yAB");
    }

    @Test
    public void anUnwantedCapitalCanBeTurnedOff() {
        start(SENTENCES, 0);
        tap("a", ".", "Space", "Shift");
        assertFalse(keys.isShiftActive());
        tap("h", ".", "Space");
        assertTrue("it is back for the next sentence", keys.isShiftActive());
    }

    @Test
    public void aSymbolKeepsTheCapitalForTheNextLetter() {
        start(SENTENCES, 0);
        tap("a", ".", "Space", "\"", "h", "i");
        shows("a. \"Hi");
        tap("Shift", "-", "a", "b");
        shows("a. \"Hi-Ab");
    }

    @Test
    public void shiftIsForOneLetterOrHeldOrLocked() {
        start(InputType.TYPE_CLASS_TEXT, 0);
        tap("Shift", "a", "b");
        shows("Ab");
        tap("Shift", "Shift", "c");
        shows("Abc");

        keys.press(Key.SHIFT);
        tap("d", "e");
        keys.release(Key.SHIFT);
        tap("f");
        shows("AbcDEf");

        for (int i = 0; i < 2; i++) {
            keys.press(Key.SHIFT);
            keys.release(Key.SHIFT);
        }
        assertEquals("CAPS", keys.label(Key.SHIFT));
        tap("g", "h", "Space", "i");
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 500);
        tap("Shift", "j");
        shows("AbcDEfGH Ij");
        assertNull(keys.label(Key.SHIFT));
    }

    @Test
    public void backspaceDeletesWhatLooksLikeOneCharacter() {
        start(SENTENCES, 0);
        field.commitText("a\uD83D\uDC4B\uD83C\uDFFD\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", 1);
        tap("Bksp");
        shows("a\uD83D\uDC4B\uD83C\uDFFD");
        tap("Bksp");
        shows("a");
        tap("Bksp");
        shows("");
        assertFalse("and there is no capital", keys.isShiftActive());
        verify(service, never()).sendDownUpKeyEvents(anyInt());
        tap("Bksp");
        verify(service).sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
    }

    @Test
    public void enterDoesWhatTheFieldWants() {
        start(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEND);
        assertEquals("Send", keys.label(Key.ENTER));
        tap("Enter");
        keys.repeat(Key.ENTER);
        assertEquals("it is only sent once", List.of(EditorInfo.IME_ACTION_SEND), field.actions);
        verify(service, never()).sendDownUpKeyEvents(anyInt());

        start(SENTENCES | InputType.TYPE_TEXT_FLAG_MULTI_LINE, EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_ENTER_ACTION);
        assertNull(keys.label(Key.ENTER));
        tap("Enter");
        assertEquals(1, field.actions.size());
        verify(service).sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
    }

    @Test
    public void lettersDoNotRepeatButBackspaceDoes() {
        start(InputType.TYPE_CLASS_TEXT, 0);
        tap("a", "b", "c");
        keys.repeat(Key.get("c"));
        shows("abc");
        keys.repeat(Key.BACKSPACE);
        keys.repeat(Key.BACKSPACE);
        shows("a");
    }

    @Test
    public void terminalsAndGamesGetKeys() {
        start(InputType.TYPE_NULL, 0);
        assertFalse(keys.isShiftActive());
        tap("a", "Space");
        assertEquals(List.of(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_SPACE), field.codes);
        shows("");
    }

    @Test
    public void aCancelledTouchDoesNotChangeTheKeyboard() {
        keys.press(Key.SWITCH);
        keys.releaseAll();
        keys.release(Key.SWITCH);
        verify(service, never()).switchToNextInputMethod(false);
        tap("Switch");
        verify(service).switchToNextInputMethod(false);
    }
}
