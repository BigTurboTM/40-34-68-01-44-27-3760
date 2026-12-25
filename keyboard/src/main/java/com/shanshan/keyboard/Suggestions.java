package com.shanshan.keyboard;

import java.util.List;

/** Words for the bar above the keys, and for the space bar. Tell the view with {@link KeyboardView#showSuggestions} when they change. */
public interface Suggestions {
    /** They always share the bar as if there were this many. */
    int MAX = 3;

    /** Suggestions with the same label are the same to the view. */
    class Suggestion {
        public final String label;

        public Suggestion(String label) {
            this.label = label;
        }

        boolean isSame(Suggestion other) {
            return other != null && label.equals(other.label);
        }
    }

    /** What the bar shows, at most {@link #MAX}. */
    List<? extends Suggestion> all();

    /** A word that is probably right, for the space bar, or null. */
    Suggestion sure();

    /** Whether this one was chosen and is on its way. */
    default boolean isWaiting(Suggestion suggestion) {
        return false;
    }

    /** Shown in place of the suggestions, or null. */
    default String notice() {
        return null;
    }

    void choose(Suggestion suggestion);

    /** It was swiped away. */
    void dismiss(Suggestion suggestion);
}
