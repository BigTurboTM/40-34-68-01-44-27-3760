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
import com.shanshan.keyboard.words.TypingMemory;

/** What Android sees as the keyboard. */
public final class KeyboardService extends InputMethodService {
    private final WallpaperManager.OnColorsChangedListener onWallpaper = (colors, which) -> this.colors.show();
    private AppColors colors;
    private TypingMemory memory;
    private FieldWords words;
    private TextKeys keys;
    private Dictation dictation;
    private KeyboardView view;
    /** So that the keyboard moves with the slider in the settings. Android only keeps a weak reference to it. */
    private final SharedPreferences.OnSharedPreferenceChangeListener onSetting = (settings, name) -> {
        if (Settings.LIFT.equals(name) && view != null) {
            view.setLift(Settings.lift(this));
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        memory = TypingMemory.get(this);
        words = new FieldWords(this, memory, TypingMemory.newWorker(), () -> {
            if (view != null && words.areWanted()) {
                view.showSuggestions();
            }
        });
        dictation = new Dictation(this, words, () -> {
            if (view != null) {
                view.invalidate();
            }
        });
        memory.aim().setLanguage(words);
        keys = new TextKeys(this, words, dictation::interrupt, () -> {
            if (view != null) {
                view.invalidate();
            }
        });
        colors = new AppColors(this, tint -> {
            if (view != null) {
                view.setTint(tint);
            }
        });
        WallpaperManager.getInstance(this).addOnColorsChangedListener(onWallpaper, new Handler(Looper.getMainLooper()));
        Settings.of(this).registerOnSharedPreferenceChangeListener(onSetting);
    }

    @Override
    public void onDestroy() {
        dictation.interrupt();
        words.finish();
        Settings.of(this).unregisterOnSharedPreferenceChangeListener(onSetting);
        WallpaperManager.getInstance(this).removeOnColorsChangedListener(onWallpaper);
        colors.stop();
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
        ScreenLight.showOn(view);
        if (settings.getBoolean(Settings.SCREEN_LIGHT, false)) {
            ScreenLight.startQuietly(this);
        }
        if (!restarting) {
            dictation.interrupt();
            // An app can restart the field with every letter, and the page has to stay then
            view.setPages(pagesFor(field, shouldOfferSwitchingToNextInputMethod()));
        }
        memory.setLearning(settings.getBoolean(Settings.LEARN, true));
        view.setSuggestions(FieldWords.areWantedIn(field) ? words : null);
        view.setMicrophone(FieldWords.areWantedIn(field) ? dictation : null);
        dictation.setField(field);
        // Passwords are typed with care, and nothing is known about their letters
        view.setAim(FieldWords.areWantedIn(field) ? memory.aim() : null);
        keys.start(field);
    }

    static Pages pagesFor(EditorInfo field, boolean canSwitch) {
        int variation = field.inputType & InputType.TYPE_MASK_VARIATION;
        switch (field.inputType & InputType.TYPE_MASK_CLASS) {
            case InputType.TYPE_CLASS_NUMBER:
                return Pages.number(canSwitch);
            case InputType.TYPE_CLASS_PHONE:
                return Pages.phone(canSwitch);
            case InputType.TYPE_CLASS_DATETIME:
                return Pages.date(canSwitch);
            case InputType.TYPE_CLASS_TEXT:
                if (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                        || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) {
                    return Pages.email(canSwitch);
                }
                return variation == InputType.TYPE_TEXT_VARIATION_URI ? Pages.address(canSwitch) : Pages.text(canSwitch);
            default:
                return Pages.text(canSwitch);
        }
    }

    @Override
    public void onFinishInputView(boolean finishing) {
        view.releaseAll();
        dictation.interrupt();
        ScreenLight.showOn(null);
        words.finish();
        super.onFinishInputView(finishing);
    }

    @Override
    public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd, int composingStart, int composingEnd) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, composingStart, composingEnd);
        keys.cursorMoved();
        dictation.cursorMoved(newStart, newEnd, composingStart, composingEnd);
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
