package com.shanshan.keyboard.app;

import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.SurroundingText;

import com.shanshan.keyboard.Aim;
import com.shanshan.keyboard.Suggestions;
import com.shanshan.keyboard.words.Passage;
import com.shanshan.keyboard.words.Passage.Word;
import com.shanshan.keyboard.words.TypingMemory;
import com.shanshan.keyboard.words.WordFixer;
import com.shanshan.keyboard.words.WordPredictor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * The words of a text field: suggests the next one, offers fixes for those that were typed, and learns them.
 * <p>
 * Nothing changes until a suggestion is chosen, with one exception: a missing apostrophe and the capital of "I" are put in by
 * themselves.
 * <p>
 * Guesses are about everything before the cursor. Fixes and learning are only about what was typed here since the cursor
 * came to this place, and only as long as the field still has it.
 */
final class FieldWords implements Suggestions, Aim.Language {
    /** Knows whether letters are capitals now. */
    interface Capitals {
        boolean isShiftActive();

        /** Whether that is for more than one letter. */
        boolean isLocked();

        /** A whole word was put in, so the capital for its first letter is over. */
        void used();
    }

    private static final class Offer extends Suggestion {
        final Word word;
        final String fix;
        /** The word is at the cursor, and may have nothing typed of it yet. */
        final boolean completes;
        /** The word's place only means something as long as this is still the same. */
        final int generation;

        Offer(Word word, String fix, boolean completes, int generation, String label) {
            super(label);
            this.word = word;
            this.fix = fix;
            this.completes = completes;
            this.generation = generation;
        }
    }

    /** What the worker found out about a passage. */
    private static final class Findings {
        final List<Word> wrong = new ArrayList<>();
        /** For each of these words. */
        final List<List<String>> fixes = new ArrayList<>();
        /** For the word at the cursor, or null. */
        Word typing;
        List<String> likely = Collections.emptyList();
        boolean isSure;
    }

    /** Fixes leave space for the word that is being typed, or for the next one. */
    private static final int MAX_FIXES = 2, MAX_FIXES_WHILE_TYPING = 1;
    /** No space belongs before these. */
    private static final String AFTER_WORD = ".,!?;:)";
    /** How much of the text before the typed part is looked at. */
    private static final int LEAD = 200;
    /** When more was typed at one place, the older half is learned and left alone. */
    private static final int MOST_TYPED = 800;
    /** How far back a word can be fixed, in characters. */
    private static final int REACH = 400;
    /** How much can come after a word until an apostrophe isn't put in by itself anymore. */
    private static final int CERTAIN_REACH = 20;
    /** Up to this many characters after a fixed word are typed again, which works in every app. */
    private static final int SHORT = 20;
    /** How many more words can be typed before an apostrophe can't be undone anymore. */
    private static final int WORDS_TO_UNDO_APOSTROPHE = 3;
    private static final int MAX_KNOWN_FIXES = 200;
    /** Some apps, such as browsers, need a moment until they know about the last key. */
    private static final int RECENT_MS = 200, SECOND_LOOK_MS = 80;

    private final InputMethodService service;
    private final TypingMemory memory;
    private final Executor worker;
    private final Runnable onChange;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable look = () -> look(true), lookAgain = () -> look(false);
    private Capitals capitals;

    private boolean wanted, mayLearn;
    /** The text before the cursor, as far as it is known here. Keys change it at once, and then the field is asked. */
    private Passage passage = new Passage("", false);
    /** What was typed here starts there. */
    private int typedFrom;
    /** The field had the passage up to here. */
    private int confirmed;
    /** Changes whenever places in the passage no longer mean the same. */
    private int generation;
    /** The cursor went somewhere else, so the passage is a new one. */
    private boolean left = true;
    private boolean isSelection, isInWord, isBeforeSpace;
    private long lastKey;

    /** Fixes by words, because looking for them takes long. Only for the worker. */
    private final Map<String, List<String>> fixes = new LinkedHashMap<>(16, .75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<String>> eldest) {
            return size() > MAX_KNOWN_FIXES;
        }
    };
    private volatile int asked;
    private List<Offer> offers = Collections.emptyList();
    private Offer sure;
    /** Shown in place of the suggestions, or null. Nothing is suggested or fixed meanwhile. */
    private String notice;

    /** Words to leave the way they are. */
    private final Set<String> accepted = Collections.synchronizedSet(new HashSet<>());
    /** What was changed last, to change it back until the next word is finished. */
    private Offer undo;
    private int wordsAtUndo, moreWordsToUndo;
    /** The last word that was fixed by itself, until something is typed after it. Whoever goes back and types it again means it. */
    private Word made;
    private int lengthWhenMade;
    /** The space at the end came with a word that was chosen. */
    private boolean addedSpace;

    /** The touches of the last finished word, if it isn't one that is known. A fix says what they were meant for. */
    private Aim.Taps unclear;
    private String unclearWord;

    /** @param onChange called when there are other suggestions */
    FieldWords(InputMethodService service, TypingMemory memory, Executor worker, Runnable onChange) {
        this.service = service;
        this.memory = memory;
        this.worker = worker;
        this.onChange = onChange;
        worker.execute(() -> {
            memory.load();
            handler.post(this::update);
        });
    }

    void setCapitals(Capitals capitals) {
        this.capitals = capitals;
    }

    /** Not for passwords and addresses, and not where the app doesn't want any. */
    static boolean areWantedIn(EditorInfo field) {
        if ((field.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT
                || (field.inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) {
            return false;
        }
        switch (field.inputType & InputType.TYPE_MASK_VARIATION) {
            case InputType.TYPE_TEXT_VARIATION_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS:
            case InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS:
            case InputType.TYPE_TEXT_VARIATION_URI:
                return false;
            default:
                return true;
        }
    }

    boolean areWanted() {
        return wanted;
    }

    // What happens in the field

    /** @param same whether it is still the same field, which an app can restart at any time */
    void start(EditorInfo field, boolean same) {
        if (!same) {
            finish();
            accepted.clear();
            // Everything may have been forgotten since
            worker.execute(fixes::clear);
        }
        wanted = areWantedIn(field);
        mayLearn = (field.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0;
        changed();
    }

    /** Nothing more is typed for now. */
    void finish() {
        learnTyped(false);
        // After what was learned just now
        worker.execute(memory::saveNow);
        handler.removeCallbacks(look);
        handler.removeCallbacks(lookAgain);
        left = true;
        asked++;
        show(Collections.emptyList(), null);
    }

    /** The field or its cursor may have changed. */
    void changed() {
        handler.removeCallbacks(look);
        if (wanted && notice == null) {
            handler.post(look);
        }
    }

    /** Call it before text goes into the field, and {@link #typed} after. */
    void beforeTyping(String text) {
        if (wanted && addedSpace && AFTER_WORD.contains(text)) {
            InputConnection field = service.getCurrentInputConnection();
            if (field != null && " ".contentEquals(Objects.requireNonNullElse(field.getTextBeforeCursor(1, 0), ""))) {
                field.deleteSurroundingText(1, 0);
                shorten(1);
            }
        }
        addedSpace = false;
    }

    void typed(String text) {
        if (!wanted) {
            return;
        }
        lastKey = SystemClock.uptimeMillis();
        passage = passage.with(passage.length(), text);
        if (!Passage.isInWord(text.charAt(text.length() - 1))) {
            finishTaps();
        }
        if (passage.length() - typedFrom > MOST_TYPED) {
            forgetOlderHalf();
        }
        changed();
    }

    void deleted(int count) {
        addedSpace = false;
        if (!wanted) {
            return;
        }
        lastKey = SystemClock.uptimeMillis();
        if (passage.length() > 0 && Passage.isInWord(passage.text.charAt(passage.length() - 1))) {
            memory.aim().deleted();
        }
        shorten(count);
        changed();
    }

    private void shorten(int count) {
        if (count > passage.length()) {
            left = true;
        }
        int length = Math.max(0, passage.length() - count);
        passage = passage.with(length, "");
        typedFrom = Math.min(typedFrom, length);
        confirmed = Math.min(confirmed, length);
    }

    /**
     * Call it before a key that does something else, such as Enter or an arrow.
     *
     * @param finished whether nothing can be added to the word at the cursor anymore
     */
    void leave(boolean finished) {
        addedSpace = false;
        if (!wanted) {
            return;
        }
        if (finished) {
            read(false);
            finishTaps();
        }
        learnTyped(finished);
        left = true;
        changed();
    }

    /** Shift was pressed, or came by itself. */
    void capitalsChanged() {
        if (wanted && !left) {
            update();
        }
    }

    // What is in the field

    private void look(boolean patient) {
        if (read(patient)) {
            update();
        }
    }

    /**
     * Compares the passage with the field, and starts a new one if they differ.
     *
     * @param patient looks again a little later if the field may not know the last key yet
     * @return false if the field doesn't say, or not yet
     */
    private boolean read(boolean patient) {
        handler.removeCallbacks(look);
        handler.removeCallbacks(lookAgain);
        InputConnection field = wanted ? service.getCurrentInputConnection() : null;
        SurroundingText found = field == null ? null
                : field.getSurroundingText(Math.max(LEAD, passage.length()) + 1, 1, 0);
        if (found == null || found.getSelectionStart() < 0) {
            asked++;
            left = true;
            show(Collections.emptyList(), null);
            return false;
        }
        String all = found.getText().toString();
        int start = Math.min(found.getSelectionStart(), found.getSelectionEnd());
        int end = Math.max(found.getSelectionStart(), found.getSelectionEnd());
        String before = all.substring(0, start), after = all.substring(end);
        // It keeps the length
        String comparable = new Passage(before, true).text;
        boolean same = !left && comparable.endsWith(passage.text)
                && (!passage.startsText || comparable.length() == passage.length());
        if (!same && !left && patient && SystemClock.uptimeMillis() - lastKey < RECENT_MS) {
            handler.postDelayed(lookAgain, SECOND_LOOK_MS);
            return false;
        }
        isSelection = start != end;
        isInWord = !after.isEmpty() && Character.isLetterOrDigit(after.charAt(0));
        isBeforeSpace = !after.isEmpty() && after.charAt(0) != '\n' && Passage.isSpace(after.charAt(0));
        if (same) {
            confirmed = passage.length();
            if (!passage.startsText && passage.length() < LEAD / 2) {
                // Much was deleted, so there is more to see
                begin(before, passage.length() - typedFrom);
            }
        } else {
            // After sending a message there is nothing left. That word was finished.
            learnTyped(before.isEmpty() && after.isEmpty());
            begin(before, 0);
        }
        return true;
    }

    /** @param typed how much at the end was typed here */
    private void begin(String before, int typed) {
        int from = Math.max(0, before.length() - Math.max(LEAD, typed));
        passage = new Passage(before.substring(from), from == 0);
        typedFrom = passage.length() - typed;
        confirmed = passage.length();
        left = false;
        generation++;
        undo = null;
        made = null;
        if (typed == 0) {
            addedSpace = false;
            unclear = null;
            memory.aim().takeWord();
        }
    }

    private void forgetOlderHalf() {
        int cut = passage.length() - MOST_TYPED / 2;
        while (cut < passage.length() && !Passage.isSpace(passage.text.charAt(cut - 1))) {
            cut++;
        }
        learn(cut, false);
        passage = new Passage(passage.text.substring(cut), false);
        typedFrom = Math.max(0, typedFrom - cut);
        confirmed = Math.max(0, confirmed - cut);
        generation++;
        undo = null;
        made = null;
    }

    // Learning

    private void learnTyped(boolean finished) {
        if (wanted) {
            learn(passage.length(), finished);
        }
        typedFrom = passage.length();
    }

    /** Learns the words that were typed up to here and that the field had. Until now they could still be corrected. */
    private void learn(int to, boolean finished) {
        if (!mayLearn || !memory.isLearning()) {
            return;
        }
        List<Word> words = passage.finishedWords();
        Collections.reverse(words);
        Word last = passage.wordAtCursor();
        if (finished && last != null && !last.text.isEmpty()) {
            words.add(last);
        }
        for (Word word : words) {
            if (word.start >= typedFrom && word.end <= Math.min(to, confirmed)) {
                List<String> before = passage.sentenceBefore(word);
                learn(() -> memory.learn(before, word.text));
            }
        }
    }

    /** A word is over. Its touches were right if it is one, and otherwise a fix may tell. */
    private void finishTaps() {
        Aim.Taps taps = memory.aim().takeWord();
        String letters = taps.letters();
        unclear = null;
        if (letters.isEmpty()) {
            return;
        }
        List<Word> words = passage.finishedWords();
        Word last = passage.wordAtCursor();
        if (last == null || last.text.isEmpty()) {
            last = words.isEmpty() ? null : words.get(0);
        }
        if (last == null || !withoutMarks(last.text).equals(letters)) {
            return;
        }
        if (memory.isKnown(last.text)) {
            learnTaps(taps, last.text);
        } else {
            unclear = taps;
            unclearWord = last.text;
        }
    }

    private static String withoutMarks(String word) {
        return word.replace("'", "").toLowerCase(Locale.ROOT);
    }

    private void learnTaps(Aim.Taps taps, String meant) {
        if (mayLearn && memory.isLearning()) {
            memory.aim().learn(taps, meant);
            memory.saveSoon();
        }
    }

    // Suggestions

    /** Asks the worker about the passage. */
    private void update() {
        int number = ++asked;
        if (!wanted || notice != null || left || isSelection || !memory.isLoaded()) {
            show(Collections.emptyList(), null);
            return;
        }
        Passage passage = this.passage;
        int typedFrom = this.typedFrom, generation = this.generation;
        boolean canType = !isInWord, capital = capitals.isShiftActive(), locked = capitals.isLocked();
        worker.execute(() -> {
            if (number != asked) {
                return;
            }
            Findings findings = find(passage, typedFrom, canType, capital, locked);
            handler.post(() -> {
                if (number == asked && generation == this.generation && passage.text.equals(this.passage.text)) {
                    use(findings);
                }
            });
        });
    }

    /** Runs on the worker. */
    private Findings find(Passage passage, int typedFrom, boolean canType, boolean capital, boolean locked) {
        Findings findings = new Findings();
        for (Word word : passage.finishedWords()) {
            if (word.start < typedFrom || passage.length() - word.start > REACH || findings.wrong.size() >= MAX) {
                break;
            }
            if (accepted.contains(word.text)) {
                continue;
            }
            List<String> fixes = fixesFor(passage.sentenceBefore(word), word.text);
            if (!fixes.isEmpty() && (!WordFixer.isOnlyCase(word.text, fixes.get(0)) || passage.standsAlone(word))) {
                findings.wrong.add(word);
                findings.fixes.add(fixes);
            }
        }
        Word typing = canType ? passage.wordAtCursor() : null;
        if (typing != null) {
            List<String> before = passage.sentenceBefore(typing);
            WordPredictor.Guesses guesses = memory.predict(before, typing.text, capital, MAX);
            findings.typing = typing;
            // No word goes on like this, so something else may have been meant
            findings.likely = guesses.words.isEmpty() ? fixesFor(before, typing.text) : guesses.words;
            findings.isSure = guesses.isSure;
            if (locked && typing.text.isEmpty()) {
                findings.likely = new ArrayList<>(findings.likely);
                findings.likely.replaceAll(word -> word.toUpperCase(Locale.ROOT));
            }
        }
        return findings;
    }

    private List<String> fixesFor(List<String> before, String word) {
        // Only the last two words before it matter
        String key = (before == null ? "?" : String.join(" ", before.subList(Math.max(0, before.size() - 2), before.size())))
                + " " + word;
        List<String> known = fixes.get(key);
        if (known == null) {
            known = memory.fixes(before, word, MAX);
            fixes.put(key, known);
        }
        return known;
    }

    /** What was learned can change what is a mistake. */
    private void learn(Runnable lesson) {
        worker.execute(() -> {
            lesson.run();
            fixes.clear();
        });
    }

    private void use(Findings found) {
        for (int i = 0; i < found.wrong.size(); i++) {
            Word word = found.wrong.get(i);
            String fix = found.fixes.get(i).get(0);
            if (!WordFixer.isCertain(word.text, fix) || passage.length() - word.end > CERTAIN_REACH
                    || accepted.contains(word.text)) {
                continue;
            }
            if (made != null && made.start == word.start && made.text.equals(word.text)
                    && passage.length() <= lengthWhenMade) {
                accepted.add(word.text);
                continue;
            }
            if (replace(new Offer(word, fix, false, generation, ""))) {
                made = word;
                lengthWhenMade = passage.length();
                if (!WordFixer.isOnlyCase(word.text, fix)) {
                    moreWordsToUndo = WORDS_TO_UNDO_APOSTROPHE;
                }
            }
            // There is another passage now, which will be looked at
            return;
        }
        if (made != null && passage.length() > lengthWhenMade) {
            made = null;
        }

        int finished = passage.finishedWords().size();
        if (undo != null && (finished < wordsAtUndo || finished > wordsAtUndo + moreWordsToUndo || !passage.contains(undo.word))) {
            undo = null;
        }
        boolean isTyping = found.typing != null && !found.typing.text.isEmpty();
        int maxFixes = isTyping ? MAX_FIXES_WHILE_TYPING : MAX_FIXES;
        List<Offer> now = new ArrayList<>();
        // "I" is so common that its undo would always be in the way of the words that come next
        boolean undoLast = undo != null && WordFixer.isOnlyCase(undo.word.text, undo.fix);
        if (undo != null && !undoLast) {
            now.add(undo);
        }
        undoLast &= !isTyping;
        for (int i = 0; i < found.wrong.size(); i++) {
            Word word = found.wrong.get(i);
            if (accepted.contains(word.text)) {
                continue;
            }
            List<String> fixes = found.fixes.get(i);
            for (String fix : passage.isLast(word) ? fixes : fixes.subList(0, 1)) {
                if (now.size() < maxFixes) {
                    // It has to be clear that this isn't the next word
                    now.add(new Offer(word, fix, false, generation, word.text + " \u2192 " + fix));
                }
            }
        }
        for (String word : found.likely) {
            if (now.size() < (undoLast ? MAX - 1 : MAX)) {
                now.add(new Offer(found.typing, word, true, generation, word));
            }
        }
        if (undoLast) {
            now.add(undo);
        }
        String sureWord = found.isSure ? found.likely.get(0) : null;
        show(now, sureWord == null ? null : new Offer(found.typing, sureWord, true, generation, sureWord));
    }

    private void show(List<Offer> now, Offer nowSure) {
        boolean changed = now.size() != offers.size()
                || !Objects.equals(nowSure == null ? null : nowSure.label, sure == null ? null : sure.label);
        for (int i = 0; !changed && i < now.size(); i++) {
            changed = !now.get(i).label.equals(offers.get(i).label);
        }
        // The same words can be at other places now
        offers = now;
        sure = nowSure;
        if (changed) {
            onChange.run();
        }
    }

    /** @param notice null for suggestions again */
    void setNotice(String notice) {
        if (Objects.equals(notice, this.notice)) {
            return;
        }
        this.notice = notice;
        if (notice == null) {
            changed();
        } else {
            handler.removeCallbacks(look);
            handler.removeCallbacks(lookAgain);
            asked++;
            show(Collections.emptyList(), null);
        }
        onChange.run();
    }

    @Override
    public String notice() {
        return notice;
    }

    @Override
    public List<? extends Suggestion> all() {
        return offers;
    }

    @Override
    public Suggestion sure() {
        return sure;
    }

    @Override
    public void choose(Suggestion suggestion) {
        Offer offer = (Offer) suggestion;
        for (Offer other : offers) {
            // The list may have changed since the finger went down
            if (other.label.equals(offer.label) && other.completes == offer.completes) {
                offer = other;
            }
        }
        if (offer.completes) {
            Word typing = passage.wordAtCursor();
            // Another letter may have been typed since
            if (offer.generation != generation || typing == null || typing.start != offer.word.start
                    || !offer.fix.toLowerCase(Locale.ROOT).startsWith(typing.text.toLowerCase(Locale.ROOT))
                    && !typing.text.equals(offer.word.text)) {
                return;
            }
            offer = new Offer(typing, offer.fix, true, generation, offer.label);
        }
        replace(offer);
    }

    /** Leaves the word as it is and doesn't suggest anything for it again. */
    @Override
    public void dismiss(Suggestion suggestion) {
        Offer offer = (Offer) suggestion;
        if (offer.completes) {
            return;
        }
        if (undo != null && undo.label.equals(offer.label)) {
            undo = null;
        }
        accepted.add(offer.word.text);
        if (mayLearn && !WordFixer.isOnlyCase(offer.word.text, offer.fix)) {
            learn(() -> memory.accept(offer.word.text));
        }
        update();
    }

    /** Puts something else in place of a word, if it is still there. */
    private boolean replace(Offer offer) {
        Word word = offer.word;
        InputConnection field = service.getCurrentInputConnection();
        if (field == null || !read(false) || offer.generation != generation || !passage.contains(word)) {
            changed();
            return false;
        }
        String after = passage.text.substring(word.end);
        String added = offer.completes && !isBeforeSpace ? " " : "";
        field.beginBatchEdit();
        if (after.length() <= SHORT || !replaceInPlace(field, word, offer.fix)) {
            int same = 0;
            while (same < word.text.length() && same < offer.fix.length() && word.text.charAt(same) == offer.fix.charAt(same)) {
                same++;
            }
            int wrong = passage.length() - word.start - same;
            if (wrong > 0) {
                field.deleteSurroundingText(wrong, 0);
            }
            field.commitText(offer.fix.substring(same) + after + added, 1);
        }
        field.endBatchEdit();
        lastKey = SystemClock.uptimeMillis();

        boolean isUndo = undo != null && undo.label.equals(offer.label);
        if (isUndo && mayLearn && !WordFixer.isOnlyCase(word.text, offer.fix)) {
            learn(() -> memory.undone(offer.fix));
        }
        passage = passage.with(word.start, offer.fix + after + added);
        if (word.start < typedFrom) {
            // The start of this word was there before
            typedFrom = word.start + offer.fix.length();
        }
        confirmed = Math.min(confirmed, word.start);
        if (offer.completes) {
            Aim.Taps taps = memory.aim().takeWord();
            if (taps.letters().equals(withoutMarks(word.text))) {
                learnTaps(taps, offer.fix);
            }
            unclear = null;
            undo = null;
            addedSpace = !added.isEmpty();
            capitals.used();
        } else {
            if (unclear != null && unclearWord.equals(word.text) && !isUndo) {
                learnTaps(unclear, offer.fix);
            }
            unclear = null;
            accepted.add(offer.fix);
            Word fixed = new Word(offer.fix, word.start, word.start + offer.fix.length());
            undo = new Offer(fixed, word.text, false, generation, service.getString(R.string.undo, offer.fix));
            wordsAtUndo = passage.finishedWords().size();
            moreWordsToUndo = 0;
        }
        changed();
        return true;
    }

    /** For a word that much comes after, so that all of that keeps its formatting. */
    private boolean replaceInPlace(InputConnection field, Word word, String fix) {
        SurroundingText found = field.getSurroundingText(passage.length(), 0, 0);
        if (found == null || found.getOffset() < 0) {
            return false;
        }
        int cursor = found.getOffset() + found.getSelectionStart(), start = cursor - passage.length() + word.start;
        if (start < 0 || !field.setComposingRegion(start, start + word.text.length())) {
            return false;
        }
        field.commitText(fix, 1);
        int moved = cursor + fix.length() - word.text.length();
        field.setSelection(moved, moved);
        return true;
    }

    // Where the thumbs land

    @Override
    public double[] chances(char[] letters) {
        Word typing = !wanted || left || isSelection || isInWord || !memory.isLoaded() ? null : passage.wordAtCursor();
        return typing == null ? null : memory.nextLetters(passage.sentenceBefore(typing), typing.text, letters);
    }
}
