package com.shanshan.keyboard.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.SharedMemory;
import android.system.ErrnoException;
import android.util.Log;

import com.shanshan.keyboard.speech.Ear;
import com.shanshan.keyboard.words.TypingMemory;

import org.json.JSONException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Shares learned words and the speech model with the user's own Moonlight app on this phone, which has a keyboard of its own.
 * This app has no access to the internet, so Moonlight also brings the words to other devices and back.
 * <p>
 * Only apps with the same key get anything. The messages are described in docs/sharing.md.
 */
public final class ShareProvider extends ContentProvider {
    private static final String TAG = "ShareProvider";
    static final String WORDS = "words", SPEECH = "speech", ANSWER = "answer";

    private SharedSpeech speech;

    @Override
    public boolean onCreate() {
        speech = new SharedSpeech(new SharedSpeech.Listening() {
            @Override
            public Ear start(Ear.Sound sound, Ear.Listener listener) {
                return SpeechModel.get(getContext()).listen(() -> sound, listener);
            }

            @Override
            public void release() {
                SpeechModel.get(getContext()).release();
            }
        });
        return true;
    }

    /** Null if it doesn't know the method. */
    @Override
    public Bundle call(String method, String arg, Bundle question) {
        // A permission would depend on which app was installed first
        String caller = getCallingPackage();
        if (caller == null || getContext().getPackageManager().checkSignatures(caller, getContext().getPackageName())
                != PackageManager.SIGNATURE_MATCH) {
            throw new SecurityException("This is only for apps with the same key");
        }
        Bundle answer = new Bundle();
        switch (method) {
            case WORDS:
                answer.putParcelable(ANSWER, swapWords(question.getParcelable("message", SharedMemory.class)));
                return answer;
            case SPEECH:
                answer.putString(ANSWER, speech.hear(question.getString("speaker"), question.getBoolean("start"),
                        question.getBoolean("end"), question.getByteArray("sound")));
                return answer;
            default:
                return null;
        }
    }

    private SharedMemory swapWords(SharedMemory message) {
        try (message) {
            String answer = TypingMemory.get(getContext()).swap(read(message));
            return answer == null ? null : write(answer);
        } catch (JSONException | ErrnoException e) {
            // The message could have words in it
            Log.w(TAG, "Can't share the learned words: " + e.getClass().getSimpleName());
            return null;
        }
    }

    // A year of words is too large for a normal message between two apps

    static SharedMemory write(String text) throws ErrnoException {
        byte[] content = text.getBytes(StandardCharsets.UTF_8);
        SharedMemory memory = SharedMemory.create(null, content.length);
        ByteBuffer buffer = memory.mapReadWrite();
        buffer.put(content);
        SharedMemory.unmap(buffer);
        return memory;
    }

    static String read(SharedMemory memory) throws ErrnoException {
        byte[] content = new byte[memory.getSize()];
        ByteBuffer buffer = memory.mapReadOnly();
        buffer.get(content);
        SharedMemory.unmap(buffer);
        return new String(content, StandardCharsets.UTF_8);
    }

    // It has no data to look through

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] arguments, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] arguments) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] arguments) {
        return 0;
    }
}
