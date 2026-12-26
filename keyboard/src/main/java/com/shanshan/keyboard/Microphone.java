package com.shanshan.keyboard;

/** Speech to text, for the button at the right end of the bar. */
public interface Microphone {
    /** Whether it listens, or is about to. */
    boolean isOn();

    /** How loud it is right now, from 0 to 1. Call {@link android.view.View#invalidate} on the view when it changes. */
    float loudness();

    /** Turns it on or off. */
    void toggle();
}
