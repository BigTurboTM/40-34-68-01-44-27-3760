package com.shanshan.keyboard;

/** Gets the keys from a {@link KeyboardView} and puts them into a text. This is what differs from project to project. */
public interface KeyReceiver {
    void press(Key key);

    /** The key is held down. Called again and again. */
    void repeat(Key key);

    void release(Key key);

    /** Every finger is gone, and what they were on doesn't count anymore. */
    void releaseAll();

    /** Whether the next letter is a capital. */
    boolean isShiftActive();

    /** Whether a key shows that it is on, such as Shift until the next letter. */
    boolean isActive(Key key);

    /** What a key shows instead of its usual label, or null. */
    default String label(Key key) {
        return null;
    }
}
