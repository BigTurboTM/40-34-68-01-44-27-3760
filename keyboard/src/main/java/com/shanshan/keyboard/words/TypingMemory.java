package com.shanshan.keyboard.words;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import com.shanshan.keyboard.Aim;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * What this device knows about typing: the dictionary, which words follow each other in English, what its user has typed
 * and corrected after speaking, and where the user's thumbs land. The last two are kept in files. Nothing of it may ever get into
 * the log.
 */
public final class TypingMemory {
    private static final String TAG = "TypingMemory";
    /** Usually it is saved earlier, when the keyboard goes away. */
    private static final int SAVE_DELAY_SECONDS = 30;
    private static TypingMemory instance;

    private final Context context;
    // Never part of a backup by Android, which would take them to Google's servers
    private final AtomicFile wordsFile, aimFile;
    /** Corrections after speaking were in a file of their own until version 0.2.17. */
    private final File oldHeardFile;
    private final ScheduledExecutorService saver = startWorker("Typing memory");
    private final Aim aim = new Aim();

    private volatile WordFixer fixer;
    private volatile WordPredictor predictor;
    private volatile LearnedWords learned;
    private volatile boolean learning = true;
    private boolean saving;

    /** Reading the words takes a moment, so all keyboards of an app share them. */
    public static synchronized TypingMemory get(Context context) {
        if (instance == null) {
            instance = new TypingMemory(context.getApplicationContext());
        }
        return instance;
    }

    TypingMemory(Context context) {
        this.context = context;
        wordsFile = new AtomicFile(new File(context.getNoBackupFilesDir(), "learned-words.json"));
        aimFile = new AtomicFile(new File(context.getNoBackupFilesDir(), "thumbs.json"));
        oldHeardFile = new File(context.getNoBackupFilesDir(), "heard-words.json");
    }

    private static ScheduledExecutorService startWorker(String name) {
        return Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    /** A thread for {@link #load}, {@link #predict} and {@link #fixes}, which take too long between two pictures. */
    public static Executor newWorker() {
        return startWorker("Words");
    }

    /** Takes a moment the first time. Until then there are no suggestions. */
    public synchronized void load() {
        if (predictor != null) {
            return;
        }
        try (InputStream words = context.getAssets().open("words-en.txt");
             InputStream model = context.getAssets().open("word-model-en.bin")) {
            WordFixer newFixer = new WordFixer(words);
            LearnedWords newLearned = readWords(newFixer);
            WordPredictor newPredictor = new WordPredictor(new WordModel(model), newLearned);
            newFixer.setContext(newLearned, newPredictor);
            readAim();
            boolean isOld = takeOverHeard(newLearned);
            learned = newLearned;
            fixer = newFixer;
            predictor = newPredictor;
            if (isOld && save()) {
                oldHeardFile.delete();
            }
        } catch (IOException e) {
            Log.w(TAG, "No suggestions, the words can't be read", e);
        }
    }

    private LearnedWords readWords(WordFixer dictionary) {
        try {
            if (wordsFile.getBaseFile().exists()) {
                return new LearnedWords(dictionary::isInDictionary, new String(wordsFile.readFully(), StandardCharsets.UTF_8));
            }
        } catch (IOException | JSONException e) {
            // The message could have words in it
            Log.w(TAG, "The learned words can't be read: " + e.getClass().getSimpleName());
        }
        return new LearnedWords(dictionary::isInDictionary);
    }

    private void readAim() {
        try {
            if (aimFile.getBaseFile().exists()) {
                aim.read(new JSONObject(new String(aimFile.readFully(), StandardCharsets.UTF_8)));
            }
        } catch (IOException | JSONException e) {
            Log.w(TAG, "Where the thumbs land can't be read: " + e.getClass().getSimpleName());
        }
    }

    /** Returns whether there were any. */
    private boolean takeOverHeard(LearnedWords into) {
        if (!oldHeardFile.exists()) {
            return false;
        }
        try {
            JSONObject known = new JSONObject(new String(new AtomicFile(oldHeardFile).readFully(), StandardCharsets.UTF_8)).getJSONObject("known");
            for (Iterator<String> i = known.keys(); i.hasNext(); ) {
                String heard = i.next();
                into.takeOver(heard, known.getJSONObject(heard).getString("meant"), known.getJSONObject(heard).getInt("count"));
            }
        } catch (IOException | JSONException e) {
            Log.w(TAG, "The corrected speech can't be read: " + e.getClass().getSimpleName());
        }
        return true;
    }

    public boolean isLoaded() {
        return predictor != null;
    }

    /** Where the thumbs land. Call {@link #saveSoon} after it has learned something. */
    public Aim aim() {
        return aim;
    }

    public void setLearning(boolean learning) {
        this.learning = learning;
    }

    public boolean isLearning() {
        return learning;
    }

    // Words. All of these need the words to be loaded.

    /** See {@link WordPredictor#predict}. */
    public List<String> predict(List<String> before, String start, boolean capital, int limit) {
        return predictor.predict(before, start, capital, limit);
    }

    /** See {@link WordPredictor#nextLetters}. */
    public double[] nextLetters(List<String> before, String start, char[] letters) {
        return predictor.nextLetters(before, start, letters);
    }

    /** See {@link WordFixer#suggest}. */
    public List<String> fixes(List<String> before, String word, int limit) {
        return fixer == null ? Collections.emptyList() : fixer.suggest(before, word, limit);
    }

    /** Whether this is a word, or one of the user's own. */
    public boolean isKnown(String word) {
        return fixer != null && fixer.isKnown(word.toLowerCase(Locale.ROOT));
    }

    /** @param before the words before it in this sentence, oldest first, or null if they aren't known */
    public void learn(List<String> before, String word) {
        if (learned != null && learning) {
            learned.learn(before, word);
            saveSoon();
        }
    }

    /** A word is right the way it is, although it looked like a mistake. */
    public void accept(String word) {
        if (learned != null && learning) {
            learned.accept(word);
            saveSoon();
        }
    }

    /** A fix was taken back, and this is the word again. */
    public void undone(String word) {
        if (learned != null && learning) {
            learned.undone(word);
            saveSoon();
        }
    }

    // Speech

    /**
     * What was probably said.
     *
     * @param heard       the words that a recognizer heard
     * @param certainties how certain each of them is, from 0 to 1
     * @param before      the text in front of them
     */
    public String understand(List<String> heard, float[] certainties, String before) {
        if (predictor == null) {
            return String.join(" ", heard);
        }
        List<String> words = new ArrayList<>();
        List<String> own = null;
        for (int i = 0; i < heard.size(); i++) {
            if (certainties[i] < 0.9 && own == null) {
                own = learned.rareWords(predictor);
            }
            words.add(certainties[i] < 0.9 ? HeardWords.own(heard.get(i), certainties[i], own, predictor) : heard.get(i));
        }
        List<String> last = HeardWords.words(before);
        last = last.subList(Math.max(0, last.size() - 2), last.size());
        return HeardWords.fix(learned, String.join(" ", words), last, predictor);
    }

    /** Learns from corrections. See {@link HeardWords#learn}. */
    public void learnSpeech(String heard, String written, String before, String field) {
        if (learned != null && learning) {
            HeardWords.learn(learned, heard, written, before, field);
            saveSoon();
        }
    }

    // Other devices

    /**
     * Swaps learned words with another app of the user, which brings them to other devices. See {@link LearnedWords#answer}. It
     * takes a moment, so don't call it on the main thread.
     *
     * @return the answer, or null if there are no words
     */
    public String swap(String message) throws JSONException {
        load();
        if (learned == null) {
            return null;
        }
        String answer = learned.answer(message);
        saveSoon();
        saveNow();
        return answer;
    }

    // Files

    public synchronized void saveSoon() {
        if (!saving) {
            saving = true;
            saver.schedule(this::save, SAVE_DELAY_SECONDS, TimeUnit.SECONDS);
        }
    }

    /** Saves at once if there is something to save, because the app may not run for much longer. */
    public synchronized void saveNow() {
        if (saving) {
            saver.execute(this::save);
        }
    }

    /** Returns whether everything is saved. */
    boolean save() {
        synchronized (this) {
            saving = false;
        }
        if (learned == null) {
            return false;
        }
        try {
            write(wordsFile, learned.save());
            write(aimFile, aim.toJson().toString());
            return true;
        } catch (IOException | JSONException e) {
            Log.w(TAG, "What was learned can't be saved: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private static void write(AtomicFile file, String content) throws IOException {
        FileOutputStream out = file.startWrite();
        try {
            out.write(content.getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException e) {
            file.failWrite(out);
            throw e;
        }
    }

    /** Forgets everything that was learned, also on other devices as soon as they hear about it. */
    public void forget() {
        aim.forget();
        saver.execute(this::forgetNow);
    }

    void forgetNow() {
        load();
        aim.forget();
        if (learned != null) {
            learned.forget();
            save();
        }
    }
}
