package com.shanshan.keyboard.words;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * What this device knows about typing: the dictionary, which words follow each other in English, and what its user has
 * typed. The last is kept in a file. Nothing of it may ever get into the log.
 */
public final class TypingMemory {
    private static final String TAG = "TypingMemory";
    /** Usually it is saved earlier, when the keyboard goes away. */
    private static final int SAVE_DELAY_SECONDS = 30;
    private static TypingMemory instance;

    private final Context context;
    // Never part of a backup by Android, which would take it to Google's servers
    private final AtomicFile file;
    private final ScheduledExecutorService saver = startWorker("Typing memory");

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
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), "learned-words.json"));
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
            learned = newLearned;
            fixer = newFixer;
            predictor = newPredictor;
        } catch (IOException e) {
            Log.w(TAG, "No suggestions, the words can't be read", e);
        }
    }

    private LearnedWords readWords(WordFixer dictionary) {
        try {
            if (file.getBaseFile().exists()) {
                return new LearnedWords(dictionary::isInDictionary, new String(file.readFully(), StandardCharsets.UTF_8));
            }
        } catch (IOException | JSONException e) {
            // The message could have words in it
            Log.w(TAG, "The learned words can't be read: " + e.getClass().getSimpleName());
        }
        return new LearnedWords(dictionary::isInDictionary);
    }

    public boolean isLoaded() {
        return predictor != null;
    }

    public void setLearning(boolean learning) {
        this.learning = learning;
    }

    public boolean isLearning() {
        return learning;
    }

    // Words. All of these need the words to be loaded.

    /** See {@link WordPredictor#predict}. */
    public WordPredictor.Guesses predict(List<String> before, String start, boolean capital, int limit) {
        return predictor.predict(before, start, capital, limit);
    }

    /** See {@link WordFixer#suggest}. */
    public List<String> fixes(List<String> before, String word, int limit) {
        return fixer == null ? Collections.emptyList() : fixer.suggest(before, word, limit);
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

    // Files

    private synchronized void saveSoon() {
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

    void save() {
        synchronized (this) {
            saving = false;
        }
        if (learned == null) {
            return;
        }
        try {
            write(file, learned.save());
        } catch (IOException | JSONException e) {
            Log.w(TAG, "What was learned can't be saved: " + e.getClass().getSimpleName());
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

    /** Forgets everything that was learned. */
    public void forget() {
        saver.execute(this::forgetNow);
    }

    void forgetNow() {
        load();
        if (learned != null) {
            learned.forget();
            save();
        }
    }
}
