package com.shanshan.keyboard.words;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TypingMemoryTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    private static String understand(TypingMemory memory) {
        return memory.understand(List.of("ask", "shaun"), new float[] {1, 1}, "");
    }

    @Test
    public void keepsCorrectionsOfOlderVersions() throws Exception {
        File old = new File(context.getNoBackupFilesDir(), "heard-words.json");
        Files.write(old.toPath(), "{\"salt\":\"a\",\"known\":{\"shaun\":{\"meant\":\"shan\",\"count\":3}},\"seen\":{\"5\":true}}".getBytes());
        TypingMemory memory = new TypingMemory(context);
        memory.load();
        assertEquals("ask shan", understand(memory));
        assertFalse(old.exists());

        TypingMemory again = new TypingMemory(context);
        again.load();
        assertEquals("ask shan", understand(again));
        again.forgetNow();
        assertEquals("ask shaun", understand(again));
    }

    @Test
    public void swapsWithAnotherApp() throws Exception {
        TypingMemory memory = new TypingMemory(context);
        LearnedWords app = new LearnedWords(word -> false);
        for (int i = 0; i < 3; i++) {
            app.learn(List.of(), "zorblax");
        }
        String more = app.receive(memory.swap(app.ask()));
        assertFalse(memory.isKnown("zorblax"));
        memory.swap(more);
        assertTrue(memory.isKnown("zorblax"));
    }
}
