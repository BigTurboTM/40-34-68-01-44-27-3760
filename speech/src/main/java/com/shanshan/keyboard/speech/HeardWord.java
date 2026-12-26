package com.shanshan.keyboard.speech;

/** A word that was heard, with the marks after it, and how certain that is, from 0 to 1. */
public final class HeardWord {
    public final String text;
    public final float certainty;

    public HeardWord(String text, float certainty) {
        this.text = text;
        this.certainty = certainty;
    }

    @Override
    public String toString() {
        return text;
    }
}
