package com.shanshan.keyboard.words;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The words someone uses, and which ones they put after which.
 * <p>
 * Every device counts in a part of its own, which nobody else changes. Devices swap their parts through the
 * PCs they stream from, so the newest copy of a part is always the right one and there is nothing to merge.
 * All parts together say what is likely.
 * <p>
 * What someone types can hold secrets. A word that isn't in the dictionary only counts after its third use,
 * and words in a row after their second. Until then there is only a short fingerprint of them, which many
 * other words share, and it doesn't leave the device.
 * <p>
 * It also knows what a speech recognizer hears in place of what someone says, see {@link HeardWords}.
 */
final class LearnedWords {
    /** Stands for what is before the first word of a sentence. */
    static final String START = "^";
    private static final int USES_OF_NEW_WORD = 3, USES_OF_ROW = 2;
    static final int USES_OF_MEANING = 2;
    /** More don't make it any surer. */
    private static final int MAX_USES_OF_MEANING = 6;
    private static final int MAX_LENGTH = 20;
    /** After this many words, all counts are halved, so that old habits fade. */
    private static final int MAX_TOTAL = 200000;
    private static final int MAX_SEEN = 50000;

    /** The words that came after another one or two. */
    static final class Followers {
        final Map<String, Integer> counts = new HashMap<>();
        int total;

        private void add(String word, int count) {
            counts.merge(word, count, Integer::sum);
            total += count;
        }
    }

    /** What someone means when a speech recognizer hears something else. */
    static final class Meaning {
        final String words;
        /** How often they said so. */
        final int count;

        private Meaning(String words, int count) {
            this.words = words;
            this.count = count;
        }
    }

    private static final class Part {
        final String id;
        int epoch;
        /** Goes up with every change. */
        long revision;
        final Followers words = new Followers();
        /** How words are written, if not in lower case. */
        final Map<String, String> forms = new HashMap<>();
        /** By the one or two words before, with a space between them. */
        final Map<String, Followers> after = new HashMap<>();
        /**
         * What was meant when a speech recognizer heard something, and how often. That can be below 0, because a device can only
         * take back in its own part what others have counted.
         */
        final Map<String, Map<String, Integer>> heard = new HashMap<>();

        Part(String id, int epoch, long revision) {
            this.id = id;
            this.epoch = epoch;
            this.revision = revision;
        }

        Part(JSONObject json) throws JSONException {
            this(json.getString("id"), json.getInt("epoch"), json.getLong("revision"));
            read(json.getJSONObject("words"), words);
            JSONObject written = json.getJSONObject("forms");
            for (Iterator<String> i = written.keys(); i.hasNext(); ) {
                String word = i.next();
                forms.put(word, written.getString(word));
            }
            JSONObject rows = json.getJSONObject("after");
            for (Iterator<String> i = rows.keys(); i.hasNext(); ) {
                String before = i.next();
                Followers followers = new Followers();
                read(rows.getJSONObject(before), followers);
                after.put(before, followers);
            }
            // Older versions don't have it
            JSONObject meanings = json.optJSONObject("heard");
            for (Iterator<String> i = meanings == null ? Collections.emptyIterator() : meanings.keys(); i.hasNext(); ) {
                String words = i.next();
                Followers meant = new Followers();
                read(meanings.getJSONObject(words), meant);
                heard.put(words, meant.counts);
            }
        }

        private static void read(JSONObject json, Followers into) throws JSONException {
            for (Iterator<String> i = json.keys(); i.hasNext(); ) {
                String word = i.next();
                into.add(word, json.getInt(word));
            }
        }

        JSONObject toJson() throws JSONException {
            JSONObject rows = new JSONObject();
            for (Map.Entry<String, Followers> row : after.entrySet()) {
                rows.put(row.getKey(), new JSONObject(row.getValue().counts));
            }
            JSONObject meanings = new JSONObject();
            for (Map.Entry<String, Map<String, Integer>> words : heard.entrySet()) {
                meanings.put(words.getKey(), new JSONObject(words.getValue()));
            }
            return new JSONObject().put("id", id).put("epoch", epoch).put("revision", revision)
                    .put("words", new JSONObject(words.counts)).put("forms", new JSONObject(forms)).put("after", rows)
                    .put("heard", meanings);
        }

        boolean isNewerThan(Part other) {
            return epoch > other.epoch || epoch == other.epoch && revision > other.revision;
        }

        void halve() {
            List<Followers> all = new ArrayList<>(after.values());
            all.add(words);
            for (Followers followers : all) {
                followers.total = 0;
                for (Iterator<Map.Entry<String, Integer>> i = followers.counts.entrySet().iterator(); i.hasNext(); ) {
                    Map.Entry<String, Integer> entry = i.next();
                    entry.setValue(entry.getValue() / 2);
                    followers.total += entry.getValue();
                    if (entry.getValue() == 0) {
                        i.remove();
                    }
                }
            }
            after.values().removeIf(followers -> followers.total == 0);
            forms.keySet().retainAll(words.counts.keySet());
        }
    }

    private final Predicate<String> dictionary;
    private Part own;
    private final Map<String, Part> others = new HashMap<>();
    /** All parts together. */
    private Part all;

    /** How often something was used that doesn't count yet, by its fingerprint. The oldest first. */
    private final Map<Integer, Integer> seen = new LinkedHashMap<>();
    private String salt = UUID.randomUUID().toString();

    /** @param dictionary whether a word in lower case is an ordinary one */
    LearnedWords(Predicate<String> dictionary) {
        this.dictionary = dictionary;
        own = new Part(UUID.randomUUID().toString(), 0, 0);
        addUp();
    }

    /** Reads what {@link #save} wrote. */
    LearnedWords(Predicate<String> dictionary, String saved) throws JSONException {
        this.dictionary = dictionary;
        JSONObject json = new JSONObject(saved);
        own = new Part(json.getJSONObject("own"));
        JSONArray parts = json.getJSONArray("others");
        for (int i = 0; i < parts.length(); i++) {
            Part part = new Part(parts.getJSONObject(i));
            others.put(part.id, part);
        }
        salt = json.getString("salt");
        JSONArray marks = json.getJSONArray("seen");
        for (int i = 0; i + 1 < marks.length(); i += 2) {
            seen.put(marks.getInt(i), marks.getInt(i + 1));
        }
        addUp();
    }

    synchronized String save() throws JSONException {
        JSONArray parts = new JSONArray(), marks = new JSONArray();
        for (Part part : others.values()) {
            parts.put(part.toJson());
        }
        for (Map.Entry<Integer, Integer> mark : seen.entrySet()) {
            marks.put(mark.getKey().intValue()).put(mark.getValue().intValue());
        }
        return new JSONObject().put("own", own.toJson()).put("others", parts).put("salt", salt).put("seen", marks).toString();
    }

    private void addUp() {
        all = new Part("", own.epoch, 0);
        List<Part> parts = new ArrayList<>(others.values());
        parts.add(own);
        for (Part part : parts) {
            for (Map.Entry<String, Integer> word : part.words.counts.entrySet()) {
                all.words.add(word.getKey(), word.getValue());
            }
            all.forms.putAll(part.forms);
            for (Map.Entry<String, Followers> row : part.after.entrySet()) {
                Followers followers = all.after.computeIfAbsent(row.getKey(), key -> new Followers());
                for (Map.Entry<String, Integer> word : row.getValue().counts.entrySet()) {
                    followers.add(word.getKey(), word.getValue());
                }
            }
            for (Map.Entry<String, Map<String, Integer>> heard : part.heard.entrySet()) {
                for (Map.Entry<String, Integer> meant : heard.getValue().entrySet()) {
                    all.heard.computeIfAbsent(heard.getKey(), key -> new HashMap<>()).merge(meant.getKey(), meant.getValue(), Integer::sum);
                }
            }
        }
    }

    /**
     * Counts a word that was typed.
     *
     * @param before the words before it in this sentence, oldest first, or null if they aren't known
     */
    synchronized void learn(List<String> before, String typed) {
        String word = typed.toLowerCase(Locale.ROOT);
        if (word.length() > MAX_LENGTH) {
            return;
        }
        boolean ordinary = isOrdinary(word);
        if (!ordinary && !all.words.counts.containsKey(word)) {
            if (!isEnough(word, USES_OF_NEW_WORD)) {
                return;
            }
            addWord(word, USES_OF_NEW_WORD);
        } else {
            addWord(word, 1);
        }
        // The first word of a sentence has a capital letter anyway
        if (before != null && !before.isEmpty()) {
            if (typed.equals(word)) {
                own.forms.remove(word);
                all.forms.remove(word);
            } else if (!ordinary || typed.equals(all.forms.get(word)) || isEnough("form " + typed, USES_OF_NEW_WORD)) {
                own.forms.put(word, typed);
                all.forms.put(word, typed);
            }
        }

        if (before != null) {
            String last = before.isEmpty() ? START : before.get(before.size() - 1).toLowerCase(Locale.ROOT);
            if (before.isEmpty() || isKnown(last)) {
                addRow(last, word);
                if (!before.isEmpty()) {
                    String first = before.size() == 1 ? START : before.get(before.size() - 2).toLowerCase(Locale.ROOT);
                    if (before.size() == 1 || isKnown(first)) {
                        addRow(first + " " + last, word);
                    }
                }
            }
        }
        own.revision++;
        if (own.words.total > MAX_TOTAL) {
            own.halve();
            addUp();
        }
    }

    /** Someone said that a word is right the way it is, so it doesn't need more uses. */
    synchronized void accept(String typed) {
        String word = typed.toLowerCase(Locale.ROOT);
        if (word.length() <= MAX_LENGTH && !all.words.counts.containsKey(word)) {
            addWord(word, USES_OF_NEW_WORD);
            if (!typed.substring(1).equals(word.substring(1))) {
                own.forms.put(word, typed);
                all.forms.put(word, typed);
            }
            own.revision++;
        }
    }

    /** Someone took back a fix. The second time, the word is right the way it is. */
    synchronized void undone(String typed) {
        if (isEnough("undone " + typed.toLowerCase(Locale.ROOT), 2)) {
            accept(typed);
        }
    }

    /** Someone changed a few words that a speech recognizer heard into others. It counts from the second time on. */
    synchronized void correct(String heard, String meant) {
        Map<String, Integer> known = all.heard.get(heard);
        Integer counted = known == null ? null : known.get(meant);
        int count = counted == null ? 0 : counted;
        if (count >= USES_OF_MEANING) {
            if (count < MAX_USES_OF_MEANING) {
                addMeaning(heard, meant, 1);
            }
        } else if (isEnough("heard " + heard + " > " + meant, USES_OF_MEANING)) {
            // It takes the place of what was meant before
            for (Map.Entry<String, Integer> other : new ArrayList<>(known == null ? Collections.emptySet() : known.entrySet())) {
                if (!other.getKey().equals(meant) && other.getValue() > 0) {
                    addMeaning(heard, other.getKey(), -other.getValue());
                }
            }
            addMeaning(heard, meant, USES_OF_MEANING - count);
        }
    }

    /** Someone changed them back. */
    synchronized void uncorrect(String heard) {
        Meaning wrong = meaning(heard);
        if (wrong != null) {
            addMeaning(heard, wrong.words, wrong.count > USES_OF_MEANING ? -1 : -wrong.count);
        }
    }

    private void addMeaning(String heard, String meant, int count) {
        own.heard.computeIfAbsent(heard, key -> new HashMap<>()).merge(meant, count, Integer::sum);
        all.heard.computeIfAbsent(heard, key -> new HashMap<>()).merge(meant, count, Integer::sum);
        own.revision++;
    }

    /** What someone means when a speech recognizer hears this, or null if nothing is known. All in lower case. */
    synchronized Meaning meaning(String heard) {
        String best = null;
        int most = USES_OF_MEANING - 1;
        Map<String, Integer> known = all.heard.get(heard);
        if (known != null) {
            for (Map.Entry<String, Integer> meant : known.entrySet()) {
                int count = meant.getValue();
                // Always the same one if devices don't agree
                if (count > most || count == most && best != null && meant.getKey().compareTo(best) < 0) {
                    best = meant.getKey();
                    most = count;
                }
            }
        }
        return best == null ? null : new Meaning(best, Math.min(most, MAX_USES_OF_MEANING));
    }

    /** Everything that is heard wrong. */
    synchronized List<String> misheard() {
        List<String> words = new ArrayList<>();
        for (String heard : all.heard.keySet()) {
            if (meaning(heard) != null) {
                words.add(heard);
            }
        }
        return words;
    }

    private void addWord(String word, int count) {
        own.words.add(word, count);
        all.words.add(word, count);
    }

    private void addRow(String before, String word) {
        Followers known = own.after.get(before);
        int count = 1;
        if (known == null || !known.counts.containsKey(word)) {
            if (!isEnough(before + " " + word, USES_OF_ROW)) {
                return;
            }
            count = USES_OF_ROW;
        }
        own.after.computeIfAbsent(before, key -> new Followers()).add(word, count);
        all.after.computeIfAbsent(before, key -> new Followers()).add(word, count);
    }

    /** Notes one more use, and forgets about it once there were enough. */
    private boolean isEnough(String text, int uses) {
        int mark;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest((salt + text).getBytes(StandardCharsets.UTF_8));
            // Short enough that other words have the same one, long enough that they are rarely typed
            mark = (hash[0] & 0xFF) << 16 | (hash[1] & 0xFF) << 8 | hash[2] & 0xFF;
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
        Integer before = seen.remove(mark);
        int count = before == null ? 1 : before + 1;
        if (count >= uses) {
            return true;
        }
        seen.put(mark, count);
        if (seen.size() > MAX_SEEN) {
            Iterator<Integer> oldest = seen.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
        return false;
    }

    private boolean isOrdinary(String word) {
        return dictionary.test(word) || word.endsWith("'s") && dictionary.test(word.substring(0, word.length() - 2));
    }

    private boolean isKnown(String word) {
        return isOrdinary(word) || all.words.counts.containsKey(word);
    }

    /** Whether someone uses this word, in lower case. */
    synchronized boolean contains(String word) {
        return all.words.counts.containsKey(word);
    }

    /** Someone's words that the dictionary doesn't have. */
    synchronized List<String> newWords() {
        List<String> words = new ArrayList<>();
        for (String word : all.words.counts.keySet()) {
            if (!dictionary.test(word)) {
                words.add(word);
            }
        }
        return words;
    }

    /** Someone's words that aren't common in English. */
    synchronized List<String> rareWords(WordPredictor predictor) {
        List<String> words = new ArrayList<>();
        for (String word : all.words.counts.keySet()) {
            if (!predictor.areCommon(Collections.singletonList(word), HeardWords.COMMON)) {
                words.add(word);
            }
        }
        return words;
    }

    // Hold the lock while using what these return

    Followers words() {
        return all.words;
    }

    /** The words that came after this one or these two, or null. */
    Followers after(String before) {
        return all.after.get(before);
    }

    /** How someone writes a word in the middle of a sentence. */
    synchronized String form(String word) {
        String form = all.forms.get(word);
        return form == null ? word : form;
    }

    /** Forgets everything, here and on every device that hears about it. */
    synchronized void forget() {
        startEpoch(own.epoch + 1);
    }

    private void startEpoch(int epoch) {
        own = new Part(own.id, epoch, own.revision + 1);
        others.clear();
        seen.clear();
        addUp();
    }

    // Two copies of the parts, here and on a PC, become the same with two messages each way. The first says
    // which parts there are, and the answer has the parts that are newer there and names those that are older.

    /** The first message for a PC. */
    synchronized String ask() throws JSONException {
        JSONObject revisions = new JSONObject().put(own.id, own.revision);
        for (Part part : others.values()) {
            revisions.put(part.id, part.revision);
        }
        return new JSONObject().put("epoch", own.epoch).put("revisions", revisions).toString();
    }

    /**
     * Takes over what a PC has.
     *
     * @return the second message for the PC, or null if it has everything
     */
    synchronized String receive(String answer) throws JSONException {
        JSONObject json = new JSONObject(answer);
        takeIn(json.getInt("epoch"), json.getJSONArray("parts"));

        JSONArray wanted = json.getJSONArray("wanted"), sent = new JSONArray();
        Map<String, Part> known = new HashMap<>(others);
        known.put(own.id, own);
        for (int i = 0; i < wanted.length(); i++) {
            Part part = known.get(wanted.getString(i));
            if (part != null) {
                sent.put(part.toJson());
            }
        }
        return sent.length() == 0 ? null : new JSONObject().put("epoch", own.epoch).put("parts", sent).toString();
    }

    private void takeIn(int epoch, JSONArray parts) throws JSONException {
        if (epoch > own.epoch) {
            startEpoch(epoch);
        }
        for (int i = 0; i < parts.length(); i++) {
            Part part = new Part(parts.getJSONObject(i));
            if (part.epoch != own.epoch) {
                continue;
            }
            if (part.id.equals(own.id)) {
                // Ours is older if it couldn't be saved the last time
                if (part.isNewerThan(own)) {
                    own = part;
                }
            } else if (!others.containsKey(part.id) || part.isNewerThan(others.get(part.id))) {
                others.put(part.id, part);
            }
        }
        if (parts.length() > 0) {
            addUp();
        }
    }

    /**
     * The other side of {@link #ask} and {@link #receive}, for an app on this device that brings the words to other devices.
     *
     * @param message the first or second one
     */
    synchronized String answer(String message) throws JSONException {
        JSONObject json = new JSONObject(message);
        int epoch = json.getInt("epoch");
        JSONArray parts = json.optJSONArray("parts");
        takeIn(epoch, parts == null ? new JSONArray() : parts);

        JSONArray newer = new JSONArray(), wanted = new JSONArray();
        JSONObject revisions = json.optJSONObject("revisions");
        if (revisions != null) {
            Map<String, Part> known = new HashMap<>(others);
            known.put(own.id, own);
            for (Part part : known.values()) {
                if (epoch < own.epoch || part.revision > revisions.optLong(part.id, -1)) {
                    newer.put(part.toJson());
                }
            }
            for (Iterator<String> i = revisions.keys(); epoch == own.epoch && i.hasNext(); ) {
                String id = i.next();
                if (!known.containsKey(id) || known.get(id).revision < revisions.getLong(id)) {
                    wanted.put(id);
                }
            }
        }
        return new JSONObject().put("epoch", own.epoch).put("parts", newer).put("wanted", wanted).toString();
    }

    /** Takes over a correction that was counted before, see {@link HeardWords}. */
    synchronized void takeOver(String heard, String meant, int count) {
        addMeaning(heard, meant, Math.min(count, MAX_USES_OF_MEANING));
    }

    synchronized boolean isEmpty() {
        return all.words.total == 0;
    }
}
