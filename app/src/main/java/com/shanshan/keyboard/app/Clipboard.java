package com.shanshan.keyboard.app;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.inputmethodservice.InputMethodService;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputContentInfo;

import com.shanshan.keyboard.Suggestions.Paste;

import java.util.function.LongSupplier;

/**
 * Offers to paste what was copied a moment ago: text, or images where the text field takes them.
 * <p>
 * The offer goes away as soon as something is typed, so that it is never in the way of the words that are chosen one after the
 * other. It comes back in another field, when the keyboard is opened again, and when something else is copied.
 * <p>
 * Until it is taken, only the kind of content is looked at, not the content.
 */
final class Clipboard {
    static final int RECENT_MS = 5 * 60_000;

    private final InputMethodService service;
    private final Runnable beforePaste, onChange;
    private final LongSupplier clock;
    private final ClipboardManager clipboard;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look;
    private final ClipboardManager.OnPrimaryClipChangedListener onCopy = this::allow;

    private EditorInfo field = new EditorInfo();
    /** Something was typed since. */
    private boolean isTyping;
    /** When the content was copied that was pasted or dismissed last. */
    private long done = -1;
    private Paste offer;

    /**
     * @param beforePaste called before the field changes
     * @param onChange    called when there is another offer or none anymore
     * @param clock       tells the time as the clipboard does, in milliseconds since 1970
     */
    Clipboard(InputMethodService service, Runnable beforePaste, Runnable onChange, LongSupplier clock) {
        this.service = service;
        this.beforePaste = beforePaste;
        this.onChange = onChange;
        this.clock = clock;
        clipboard = service.getSystemService(ClipboardManager.class);
        clipboard.addPrimaryClipChangedListener(onCopy);
    }

    void stop() {
        clipboard.removePrimaryClipChangedListener(onCopy);
        handler.removeCallbacks(look);
    }

    /** The keyboard was opened for this field. */
    void start(EditorInfo field) {
        this.field = field;
        allow();
    }

    /** An app can restart the same field at any time, and it can take other content then. */
    void restart(EditorInfo field) {
        this.field = field;
        look();
    }

    private void allow() {
        isTyping = false;
        look();
    }

    void typed() {
        if (!isTyping) {
            isTyping = true;
            look();
        }
    }

    /** What can be pasted, or null. */
    Paste offer() {
        return offer;
    }

    private void look() {
        handler.removeCallbacks(look);
        ClipDescription copied = isTyping ? null : clipboard.getPrimaryClipDescription();
        Paste now = null;
        if (copied != null && copied.getTimestamp() != done) {
            long left = copied.getTimestamp() + RECENT_MS - clock.getAsLong();
            // The clock can have been changed
            if (left > 0 && left <= RECENT_MS) {
                now = offerFor(copied);
                handler.postDelayed(look, left);
            }
        }
        if (now == null ? offer != null : offer == null || !now.label.equals(offer.label)) {
            offer = now;
            onChange.run();
        }
    }

    private Paste offerFor(ClipDescription copied) {
        if (imageType(copied) != null) {
            return new Paste(service.getString(R.string.paste_image));
        }
        return isText(copied) ? new Paste(service.getString(R.string.paste)) : null;
    }

    private static boolean isText(ClipDescription copied) {
        return copied.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) || copied.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML);
    }

    /** The type of the image that was copied, if the field takes it, or null. It can be as vague as "image/*". */
    private String imageType(ClipDescription copied) {
        for (int i = 0; i < copied.getMimeTypeCount(); i++) {
            String type = copied.getMimeType(i);
            if (type.startsWith("image/") && takes(type)) {
                return type;
            }
        }
        return null;
    }

    private boolean takes(String type) {
        if (field.contentMimeTypes != null) {
            for (String taken : field.contentMimeTypes) {
                if (ClipDescription.compareMimeTypes(type, taken) || ClipDescription.compareMimeTypes(taken, type)) {
                    return true;
                }
            }
        }
        return false;
    }

    void paste() {
        ClipData copied = clipboard.getPrimaryClip();
        InputConnection to = service.getCurrentInputConnection();
        if (copied == null || to == null) {
            look();
            return;
        }
        beforePaste.run();
        String imageType = imageType(copied.getDescription());
        if (!(imageType != null ? pasteImages(to, copied, imageType) : pasteText(to, copied))) {
            // The app may know what to do
            to.performContextMenuAction(android.R.id.paste);
        }
        finish(copied.getDescription());
    }

    void dismiss() {
        finish(clipboard.getPrimaryClipDescription());
    }

    private void finish(ClipDescription copied) {
        if (copied != null) {
            done = copied.getTimestamp();
        }
        look();
    }

    private static boolean pasteText(InputConnection to, ClipData copied) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < copied.getItemCount(); i++) {
            CharSequence part = copied.getItemAt(i).getText();
            if (!TextUtils.isEmpty(part)) {
                text.append(text.length() == 0 ? "" : "\n").append(part);
            }
        }
        return text.length() > 0 && to.commitText(text.toString(), 1);
    }

    /** Hands them to the app, which may read them from then on. */
    private boolean pasteImages(InputConnection to, ClipData copied, String type) {
        boolean pasted = false;
        for (int i = 0; i < copied.getItemCount(); i++) {
            Uri image = copied.getItemAt(i).getUri();
            // Android refuses anything else
            if (image == null || !ContentResolver.SCHEME_CONTENT.equals(image.getScheme())) {
                continue;
            }
            String exact = service.getContentResolver().getType(image);
            ClipDescription description = new ClipDescription(service.getString(R.string.pasted_image),
                    new String[] {exact != null && exact.startsWith("image/") ? exact : type});
            pasted |= to.commitContent(new InputContentInfo(image, description),
                    InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null);
        }
        return pasted;
    }
}
