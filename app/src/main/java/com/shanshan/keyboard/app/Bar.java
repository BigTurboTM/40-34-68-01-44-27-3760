package com.shanshan.keyboard.app;

import com.shanshan.keyboard.Suggestions;

import java.util.ArrayList;
import java.util.List;

/** What the bar shows: words, and in the middle of them what was copied a moment ago. */
final class Bar implements Suggestions {
    private static final int MIDDLE = MAX / 2;

    private final FieldWords words;
    private final Clipboard clipboard;

    Bar(FieldWords words, Clipboard clipboard) {
        this.words = words;
        this.clipboard = clipboard;
    }

    @Override
    public List<? extends Suggestion> all() {
        Paste paste = clipboard.offer();
        if (paste == null) {
            return words.all();
        }
        List<Suggestion> all = new ArrayList<>(words.all());
        while (all.size() < MIDDLE) {
            all.add(null);
        }
        all.add(MIDDLE, paste);
        return all.subList(0, Math.min(MAX, all.size()));
    }

    @Override
    public String notice() {
        return words.notice();
    }

    @Override
    public void choose(Suggestion suggestion) {
        if (suggestion instanceof Paste) {
            clipboard.paste();
        } else {
            words.choose(suggestion);
            clipboard.typed();
        }
    }

    @Override
    public void dismiss(Suggestion suggestion) {
        if (suggestion instanceof Paste) {
            clipboard.dismiss();
        } else {
            words.dismiss(suggestion);
        }
    }
}
