package com.shanshan.keyboard.app;

import android.app.WallpaperManager;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;

import com.shanshan.keyboard.KeyboardView;
import com.shanshan.keyboard.Pages;
import com.shanshan.keyboard.speech.Ear;
import com.shanshan.keyboard.words.TypingMemory;

import java.util.concurrent.Executor;

/** What Android sees as the keyboard. */
public final class KeyboardService extends InputMethodService {
    private final WallpaperManager.OnColorsChangedListener onWallpaper = (colors, which) -> this.colors.show();
    private AppColors colors;
    private Backdrop backdrop;
    private TypingMemory memory;
    private FieldWords words;
    private TextKeys keys;
    private Dictation dictation;
    private Clipboard clipboard;
    private Bar bar;
    private FieldSpeech speech;
    private SpeechModel speechModel;
    private KeyboardView view;
    /** So that the keyboard follows the sliders in the settings. Android only keeps a weak reference to it. */
    private final SharedPreferences.OnSharedPreferenceChangeListener onSetting = (settings, name) -> {
        if (view != null) {
            view.setLift(Settings.lift(this));
            view.setDarkness(Settings.darkness(this) / 100f);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        memory = TypingMemory.get(this);
        Executor worker = TypingMemory.newWorker();
        words = new FieldWords(this, memory, worker, () -> {
            if (view != null && words.areWanted()) {
                view.showSuggestions();
            }
        });
        speechModel = new SpeechModel(this);
        speech = new FieldSpeech(this, memory, words, worker);
        dictation = new Dictation(this, words, speech, new Dictation.Listening() {
            @Override
            public Ear start(Ear.Listener listener) {
                return speechModel.listen(listener);
            }

            @Override
            public void release() {
                speechModel.release();
            }
        }, () -> {
            if (view != null) {
                view.invalidate();
            }
        });
        memory.aim().setLanguage(words);
        clipboard = new Clipboard(this, () -> {
            dictation.interrupt();
            words.leave(true);
        }, () -> {
            if (view != null) {
                view.showSuggestions();
            }
        }, System::currentTimeMillis);
        bar = new Bar(words, clipboard);
        keys = new TextKeys(this, words, () -> {
            dictation.interrupt();
            clipboard.typed();
        }, () -> {
            if (view != null) {
                view.invalidate();
            }
        });
        colors = new AppColors(this, tint -> {
            if (view != null) {
                view.setTint(tint);
            }
        });
        backdrop = new Backdrop(this);
        WallpaperManager.getInstance(this).addOnColorsChangedListener(onWallpaper, new Handler(Looper.getMainLooper()));
        Settings.of(this).registerOnSharedPreferenceChangeListener(onSetting);
    }

    @Override
    public void onDestroy() {
        dictation.interrupt();
        speech.finish();
        speechModel.stop();
        words.finish();
        clipboard.stop();
        Settings.of(this).unregisterOnSharedPreferenceChangeListener(onSetting);
        WallpaperManager.getInstance(this).removeOnColorsChangedListener(onWallpaper);
        colors.stop();
        backdrop.stop();
        super.onDestroy();
    }

    @Override
    public View onCreateInputView() {
        // The glass goes on under the system's buttons
        Window window = getWindow().getWindow();
        window.setDecorFitsSystemWindows(false);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setNavigationBarContrastEnforced(false);

        view = new KeyboardView(this, keys);
        view.setLift(Settings.lift(this));
        view.setDarkness(Settings.darkness(this) / 100f);
        backdrop.show(window, view);
        leaveRoom(getSystemService(WindowManager.class).getCurrentWindowMetrics().getWindowInsets());
        view.setOnApplyWindowInsetsListener((v, insets) -> {
            leaveRoom(insets);
            return insets;
        });
        colors.show();
        return view;
    }

    /** For the system's buttons, the swipe up from the edge that leaves the app, and the camera. */
    private void leaveRoom(WindowInsets insets) {
        android.graphics.Insets edges = insets.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout());
        // Without the line at the lower edge there is no navigation bar, but the swipe still starts there
        int bottom = Math.max(edges.bottom, insets.getInsets(WindowInsets.Type.mandatorySystemGestures()).bottom);
        if (edges.left != view.getPaddingLeft() || edges.right != view.getPaddingRight() || bottom != view.getPaddingBottom()) {
            view.setPadding(edges.left, 0, edges.right, bottom);
            // The window can be in the middle of a layout, which would keep the old height and squeeze the keys
            view.post(view::requestLayout);
        }
    }

    @Override
    public void onStartInput(EditorInfo field, boolean restarting) {
        super.onStartInput(field, restarting);
        keys.start(field);
    }

    @Override
    public void onStartInputView(EditorInfo field, boolean restarting) {
        super.onStartInputView(field, restarting);
        SharedPreferences settings = Settings.of(this);
        view.setVibrate(settings.getBoolean(Settings.VIBRATE, true));
        view.setSwipeForSymbols(settings.getBoolean(Settings.SWIPE, true));
        colors.show(field.packageName);
        backdrop.update();
        if (!restarting) {
            dictation.interrupt();
            speech.finish();
            // An app can restart the field with every letter, and the page has to stay then
            view.setPages(pagesFor(field));
            clipboard.start(field);
        } else {
            clipboard.restart(field);
        }
        memory.setLearning(settings.getBoolean(Settings.LEARN, true));
        view.setSuggestions(FieldWords.areWantedIn(field) ? bar : null);
        view.setMicrophone(FieldWords.areWantedIn(field) ? dictation : null);
        // Passwords are typed with care, and nothing is known about their letters
        view.setAim(FieldWords.areWantedIn(field) ? memory.aim() : null);
        keys.start(field);
    }

    static Pages pagesFor(EditorInfo field) {
        int variation = field.inputType & InputType.TYPE_MASK_VARIATION;
        switch (field.inputType & InputType.TYPE_MASK_CLASS) {
            case InputType.TYPE_CLASS_NUMBER:
                return Pages.number();
            case InputType.TYPE_CLASS_PHONE:
                return Pages.phone();
            case InputType.TYPE_CLASS_DATETIME:
                return Pages.date();
            case InputType.TYPE_CLASS_TEXT:
                if (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                        || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) {
                    return Pages.email();
                }
                return variation == InputType.TYPE_TEXT_VARIATION_URI ? Pages.address() : Pages.text();
            default:
                return Pages.text();
        }
    }

    @Override
    public void onFinishInputView(boolean finishing) {
        view.releaseAll();
        dictation.interrupt();
        speech.finish();
        words.finish();
        super.onFinishInputView(finishing);
    }

    @Override
    public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd, int composingStart, int composingEnd) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, composingStart, composingEnd);
        keys.cursorMoved();
        dictation.cursorMoved(newStart, newEnd, composingStart, composingEnd);
        speech.changed();
        if (isInputViewShown()) {
            words.changed();
        }
    }

    /** The app stays visible, also when the phone is turned. */
    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }
}
