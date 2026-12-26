package com.shanshan.keyboard.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.Selection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;

import androidx.test.core.app.ApplicationProvider;

import com.shanshan.keyboard.Suggestions.Paste;
import com.shanshan.keyboard.Suggestions.Suggestion;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ClipboardTest {
    private static final Uri PICTURE = Uri.parse("content://gallery/1");

    private final Context context = ApplicationProvider.getApplicationContext();
    private final InputMethodService service = mock(InputMethodService.class);
    private final FieldWords words = mock(FieldWords.class);
    private final ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
    private final List<InputContentInfo> images = new ArrayList<>();
    private final List<Integer> flags = new ArrayList<>(), menu = new ArrayList<>();
    private final Field field = new Field(context) {
        @Override
        public boolean commitContent(InputContentInfo content, int flag, Bundle options) {
            images.add(content);
            flags.add(flag);
            return true;
        }

        @Override
        public boolean performContextMenuAction(int id) {
            menu.add(id);
            return true;
        }
    };
    private int changes;
    private Clipboard copied;
    private Bar bar;

    @Before
    public void create() {
        when(service.getCurrentInputConnection()).thenReturn(field);
        when(service.getContentResolver()).thenReturn(context.getContentResolver());
        when(service.getString(anyInt())).thenAnswer(call -> context.getString(call.getArgument(0)));
        when(service.getSystemService(ClipboardManager.class)).thenReturn(clipboard);
        // Robolectric's clipboard has the time since the start
        copied = new Clipboard(service, () -> { }, () -> changes++, SystemClock::uptimeMillis);
        bar = new Bar(words, copied);
        suggest("the", "I", "it");
        open();
    }

    private void suggest(String... labels) {
        List<Suggestion> all = new ArrayList<>();
        for (String label : labels) {
            all.add(new Suggestion(label));
        }
        doReturn(all).when(words).all();
    }

    private void open(String... imageTypes) {
        EditorInfo info = new EditorInfo();
        info.inputType = InputType.TYPE_CLASS_TEXT;
        info.contentMimeTypes = imageTypes;
        copied.start(info);
    }

    private void copy(ClipData data) {
        // So that no two have the same time
        pass(10);
        clipboard.setPrimaryClip(data);
    }

    private void copy(String text) {
        copy(ClipData.newPlainText(null, text));
    }

    private static ClipData picture(String type) {
        return new ClipData(null, new String[] {type}, new ClipData.Item(PICTURE));
    }

    private static void pass(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
    }

    private void shows(String... labels) {
        List<String> shown = new ArrayList<>();
        for (Suggestion suggestion : bar.all()) {
            shown.add(suggestion == null ? null : suggestion.label);
        }
        assertEquals(Arrays.asList(labels), shown);
    }

    @Test
    public void copiedTextTakesTheMiddle() {
        shows("the", "I", "it");
        copy("some text");
        assertEquals(1, changes);
        shows("the", "Paste", "I");
        bar.choose(bar.all().get(1));
        assertEquals("some text", field.text.toString());
        shows("the", "I", "it");
        open();
        shows("the", "I", "it");
        copy("some text");
        shows("the", "Paste", "I");
    }

    @Test
    public void itIsInTheMiddleWithoutWords() {
        suggest();
        copy("text");
        shows(null, "Paste");
        suggest("one");
        shows("one", "Paste");
    }

    @Test
    public void itReplacesTheSelection() {
        field.commitText("one two", 1);
        Selection.setSelection(field.text, 0, 3);
        copy("three");
        copied.paste();
        assertEquals("three two", field.text.toString());
    }

    @Test
    public void typingBringsTheWordsBack() {
        copy("text");
        copied.typed();
        shows("the", "I", "it");
        pass(1000);
        shows("the", "I", "it");
        open();
        shows("the", "Paste", "I");
        // Words are often taken one after the other, and the next one must not paste
        bar.choose(bar.all().get(0));
        shows("the", "I", "it");
        copy("more");
        shows("the", "Paste", "I");
    }

    @Test
    public void itIsOnlyThereForAWhile() {
        copy("text");
        pass(Clipboard.RECENT_MS - 1000);
        shows("the", "Paste", "I");
        pass(2000);
        shows("the", "I", "it");
        open();
        shows("the", "I", "it");
    }

    @Test
    public void swipedAwayItStaysAway() {
        copy("text");
        bar.dismiss(bar.all().get(1));
        shows("the", "I", "it");
        open();
        shows("the", "I", "it");
        assertEquals("", field.text.toString());
    }

    @Test
    public void imagesGoToFieldsThatTakeThem() {
        copy(picture("image/png"));
        shows("the", "I", "it");
        open("image/gif");
        shows("the", "I", "it");
        open("image/*");
        shows("the", "Paste image", "I");
        copied.paste();
        assertEquals(PICTURE, images.get(0).getContentUri());
        assertEquals("image/png", images.get(0).getDescription().getMimeType(0));
        assertEquals(InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, (int) flags.get(0));
        assertEquals("", field.text.toString());
        shows("the", "I", "it");
    }

    @Test
    public void anImageWithAVagueTypeIsOffered() {
        open("image/png");
        copy(picture("image/*"));
        shows("the", "Paste image", "I");
    }

    @Test
    public void whatItCantPasteIsLeftToTheApp() {
        copy(new ClipData(null, new String[] {ClipDescription.MIMETYPE_TEXT_PLAIN}, new ClipData.Item(PICTURE)));
        shows("the", "Paste", "I");
        copied.paste();
        assertEquals(Arrays.asList(android.R.id.paste), menu);
    }

    @Test
    public void otherThingsAreNotOffered() {
        copy(new ClipData(null, new String[] {ClipDescription.MIMETYPE_TEXT_INTENT}, new ClipData.Item(PICTURE)));
        assertNull(copied.offer());
    }
}
