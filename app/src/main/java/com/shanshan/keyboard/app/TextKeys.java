package com.shanshan.keyboard.app;

import android.icu.text.BreakIterator;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import com.shanshan.keyboard.Key;
import com.shanshan.keyboard.KeyReceiver;

import java.util.Map;

/**
 * Puts keys into the text field of an app.
 *
 * Shift works in three ways. Held with letters it acts like a real one. Tapped, it is on for the next letter, and another tap
 * turns it off. Two quick taps keep it on until the next one. At the start of a sentence it is on by itself, where the app
 * wants that, but never when typing begins.
 */
final class TextKeys implements KeyReceiver, FieldWords.Capitals {
    private enum Shift {
        OFF,
        /** On by itself, for one letter. */
        AUTOMATIC,
        /** For one letter. */
        ONCE,
        LOCKED
    }

    private static final int DOUBLE_TAP_MS = 300;
    /** How far back to look for a word that was already written. */
    private static final int LOOK_BACK = 100;
    /** Enough for the longest emoji, which are made of many characters. */
    private static final int LONGEST_CHARACTER = 64;

    private static final Map<String, Integer> CODES = Map.of("Bksp", KeyEvent.KEYCODE_DEL, "Del", KeyEvent.KEYCODE_FORWARD_DEL,
            "Enter", KeyEvent.KEYCODE_ENTER, "Tab", KeyEvent.KEYCODE_TAB, "Left", KeyEvent.KEYCODE_DPAD_LEFT,
            "Right", KeyEvent.KEYCODE_DPAD_RIGHT, "Up", KeyEvent.KEYCODE_DPAD_UP, "Down", KeyEvent.KEYCODE_DPAD_DOWN,
            "Home", KeyEvent.KEYCODE_MOVE_HOME, "End", KeyEvent.KEYCODE_MOVE_END);

    private final InputMethodService service;
    private final FieldWords words;
    private final Runnable beforeTyping, onChange;
    private EditorInfo field = new EditorInfo();

    private Shift shift = Shift.OFF;
    private long shiftTapped = -DOUBLE_TAP_MS;
    private boolean shiftHeld, usedWhileHeld;
    /** Typing hasn't begun here, or it was turned off by hand, so it doesn't come by itself until something is typed. */
    private boolean shiftRefused;
    private boolean switched;

    /**
     * @param beforeTyping called before a key changes the field
     * @param onChange     called when the keys have to be drawn again
     */
    TextKeys(InputMethodService service, FieldWords words, Runnable beforeTyping, Runnable onChange) {
        this.service = service;
        this.words = words;
        words.setCapitals(this);
        this.beforeTyping = beforeTyping;
        this.onChange = onChange;
    }

    /** Another text field has the focus now. */
    void start(EditorInfo field) {
        boolean same = field.fieldId == this.field.fieldId && TextUtils.equals(field.packageName, this.field.packageName)
                && field.inputType == this.field.inputType;
        this.field = field;
        if (!same) {
            shift = Shift.OFF;
            shiftRefused = !wantsOnlyCapitals();
        }
        updateShift();
        words.start(field, same);
    }

    void cursorMoved() {
        updateShift();
    }

    // Shift

    /** Turns it on at the start of a sentence, or where else the app wants a capital. Never changes what someone chose. */
    private void updateShift() {
        if (shift != Shift.OFF && shift != Shift.AUTOMATIC || shiftHeld || shiftRefused) {
            return;
        }
        InputConnection text = service.getCurrentInputConnection();
        boolean capital = text != null && field.inputType != InputType.TYPE_NULL
                && text.getCursorCapsMode(field.inputType) != 0 && (wantsOnlyCapitals() || isAfterWord(text));
        Shift now = capital ? Shift.AUTOMATIC : Shift.OFF;
        if (now != shift) {
            shift = now;
            words.capitalsChanged();
            onChange.run();
        }
    }

    private boolean wantsOnlyCapitals() {
        return (field.inputType & InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0;
    }

    /** Whether there is a letter or digit in front of the cursor. If not, this is where typing begins. */
    private static boolean isAfterWord(InputConnection text) {
        CharSequence before = text.getTextBeforeCursor(LOOK_BACK, 0);
        return before != null && before.codePoints().anyMatch(Character::isLetterOrDigit);
    }

    private void pressShift() {
        long now = SystemClock.uptimeMillis();
        shiftHeld = true;
        usedWhileHeld = false;
        shiftRefused = false;
        if (now - shiftTapped < DOUBLE_TAP_MS && shift != Shift.LOCKED) {
            shift = Shift.LOCKED;
        } else if (shift == Shift.OFF) {
            shift = Shift.ONCE;
        } else {
            shift = Shift.OFF;
            shiftRefused = true;
        }
        shiftTapped = now;
        words.capitalsChanged();
    }

    private void releaseShift() {
        shiftHeld = false;
        if (usedWhileHeld && shift != Shift.LOCKED) {
            shift = Shift.OFF;
            updateShift();
        }
    }

    @Override
    public boolean isLocked() {
        return shift == Shift.LOCKED;
    }

    @Override
    public void used() {
        usedWhileHeld = true;
        shiftRefused = false;
        if (shift != Shift.LOCKED && !shiftHeld) {
            shift = Shift.OFF;
        }
        updateShift();
    }

    @Override
    public boolean isShiftActive() {
        return shift != Shift.OFF || shiftHeld;
    }

    @Override
    public boolean isActive(Key key) {
        return key == Key.SHIFT && isShiftActive();
    }

    // Keys

    @Override
    public void press(Key key) {
        if (key == Key.SHIFT) {
            pressShift();
        } else if (key == Key.SWITCH) {
            switched = false;
        } else if (key.kind != Key.Kind.PAGE) {
            type(key);
        }
    }

    @Override
    public void repeat(Key key) {
        if (key == Key.SWITCH) {
            if (!switched) {
                switched = true;
                service.getSystemService(InputMethodManager.class).showInputMethodPicker();
            }
        } else if (key == Key.SPACE || key.kind == Key.Kind.ACTION && !(key == Key.ENTER && action() != null)
                || field.inputType == InputType.TYPE_NULL) {
            // Letters don't repeat, because a finger that rests isn't meant to type more. Games are different.
            type(key);
        }
    }

    @Override
    public void release(Key key) {
        if (key == Key.SHIFT) {
            releaseShift();
        } else if (key == Key.SWITCH && !switched) {
            switched = true;
            service.switchToNextInputMethod(false);
        }
    }

    @Override
    public void releaseAll() {
        switched = true;
        if (shiftHeld) {
            releaseShift();
        }
    }

    private void type(Key key) {
        beforeTyping.run();
        InputConnection text = service.getCurrentInputConnection();
        if (text == null) {
            return;
        }
        String typed = key.text(isShiftActive());
        usedWhileHeld = true;
        shiftRefused = false;
        if (typed != null) {
            if (field.inputType != InputType.TYPE_NULL || !sendAsKeys(text, typed)) {
                words.beforeTyping(typed);
                text.commitText(typed, 1);
                words.typed(typed);
            }
        } else if (key == Key.BACKSPACE) {
            deleteBefore(text);
        } else if (key == Key.ENTER && action() != null) {
            words.leave(true);
            text.performEditorAction(field.actionId != 0 && field.actionLabel != null ? field.actionId
                    : field.imeOptions & EditorInfo.IME_MASK_ACTION);
        } else {
            words.leave(key == Key.ENTER);
            service.sendDownUpKeyEvents(CODES.get(key.name));
        }

        if (key.isLetter()) {
            if (shift != Shift.LOCKED && !shiftHeld) {
                shift = Shift.OFF;
            }
            if (wantsOnlyCapitals()) {
                updateShift();
            }
        } else {
            updateShift();
        }
    }

    /** For terminals and games, which have no text field and want keys. */
    private static boolean sendAsKeys(InputConnection text, String typed) {
        KeyEvent[] events = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(typed.toCharArray());
        if (events == null) {
            return false;
        }
        for (KeyEvent event : events) {
            text.sendKeyEvent(event);
        }
        return true;
    }

    /** Deletes the selection, or what looks like one character. */
    private void deleteBefore(InputConnection text) {
        CharSequence before = field.inputType == InputType.TYPE_NULL ? null : text.getTextBeforeCursor(LONGEST_CHARACTER, 0);
        if (TextUtils.isEmpty(before) || !TextUtils.isEmpty(text.getSelectedText(0))) {
            // The app knows what to do, also with its own things such as the tags of email addresses
            words.leave(false);
            service.sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            return;
        }
        BreakIterator characters = BreakIterator.getCharacterInstance();
        characters.setText(before.toString());
        int end = characters.last();
        int count = end - characters.previous();
        text.deleteSurroundingText(count, 0);
        words.deleted(count);
    }

    // Labels

    /** What Enter does in this field, or null for a new line. */
    private String action() {
        if ((field.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
            return null;
        }
        if (field.actionLabel != null && field.actionId != 0) {
            return field.actionLabel.toString();
        }
        switch (field.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_GO:
                return service.getString(R.string.enter_go);
            case EditorInfo.IME_ACTION_SEARCH:
                return service.getString(R.string.enter_search);
            case EditorInfo.IME_ACTION_SEND:
                return service.getString(R.string.enter_send);
            case EditorInfo.IME_ACTION_NEXT:
                return service.getString(R.string.enter_next);
            case EditorInfo.IME_ACTION_DONE:
                return service.getString(R.string.enter_done);
            case EditorInfo.IME_ACTION_PREVIOUS:
                return service.getString(R.string.enter_previous);
            default:
                return null;
        }
    }

    @Override
    public String label(Key key) {
        return key == Key.ENTER ? action() : key == Key.SHIFT && shift == Shift.LOCKED ? service.getString(R.string.shift_locked) : null;
    }
}
