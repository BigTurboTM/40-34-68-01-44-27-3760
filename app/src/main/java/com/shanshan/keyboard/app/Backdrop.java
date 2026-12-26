package com.shanshan.keyboard.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.PowerManager;
import android.util.Log;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import com.shanshan.keyboard.KeyboardView;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Has the system blur what the app draws behind the keyboard, so that the keyboard can be frosted glass. The system does it for
 * every picture of the screen, and the keyboard never gets to see it. It takes no permission.
 *
 * Android's own way is turned off on Samsung phones, which have another one. That one isn't documented, so it is only used
 * where it is found, and the keyboard isn't see-through if anything about it is different.
 */
final class Backdrop {
    enum State { SEE_THROUGH, BATTERY_SAVER, LESS_TRANSPARENCY, NOT_OFFERED }

    private static final String TAG = "Backdrop";
    /** Of the keyboard's narrow side. */
    private static final float RADIUS = .09f;
    /** Samsung's accessibility setting. */
    private static final String LESS_TRANSPARENCY = "accessibility_reduce_transparency";

    /** What the last keyboard was like, for the settings. Null before the first one. */
    private static State state;
    /** Why it isn't offered, or null. */
    private static String problem;

    private final Context context;
    private final WindowManager windows;
    private final Consumer<Boolean> onAndroidBlur = enabled -> update();
    private Window window;
    private KeyboardView view;

    Backdrop(Context context) {
        this.context = context;
        windows = context.getSystemService(WindowManager.class);
        windows.addCrossWindowBlurEnabledListener(context.getMainExecutor(), onAndroidBlur);
    }

    static State state() {
        return state;
    }

    static String problem() {
        return problem;
    }

    void stop() {
        windows.removeCrossWindowBlurEnabledListener(onAndroidBlur);
        view = null;
    }

    /** @param window of the keyboard, and as large as the view */
    void show(Window window, KeyboardView view) {
        this.window = window;
        this.view = view;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        update();
    }

    /** Also every time the keyboard opens, because the battery saver and the settings can have changed. */
    void update() {
        if (view == null) {
            return;
        }
        int radius = Math.round(RADIUS * Math.min(context.getResources().getDisplayMetrics().widthPixels,
                context.getResources().getDisplayMetrics().heightPixels));
        boolean android = windows.isCrossWindowBlurEnabled();
        window.setBackgroundBlurRadius(android ? radius : 0);
        problem = null;
        if (android) {
            state = State.SEE_THROUGH;
        } else if (context.getSystemService(PowerManager.class).isPowerSaveMode()) {
            // Without the blur the app would be sharp behind the letters
            state = State.BATTERY_SAVER;
        } else if (isLessTransparent()) {
            state = State.LESS_TRANSPARENCY;
        } else {
            state = SamsungBlur.set(view, radius) ? State.SEE_THROUGH : State.NOT_OFFERED;
        }
        if (android || state != State.SEE_THROUGH) {
            SamsungBlur.clear(view);
        }
        view.setSeeThrough(state == State.SEE_THROUGH);
    }

    private boolean isLessTransparent() {
        return android.provider.Settings.System.getInt(context.getContentResolver(), LESS_TRANSPARENCY, 0) == 1
                || android.provider.Settings.Global.getInt(context.getContentResolver(), LESS_TRANSPARENCY, 0) == 1;
    }

    /** View.semSetBlurInfo(SemBlurInfo), with a view that is as large as the blur. */
    private static final class SamsungBlur {
        private static final String INFO = "android.view.SemBlurInfo";
        /** Blurs what is behind the window. */
        private static final int MODE_WINDOW = 0;

        static boolean set(View view, int radius) {
            try {
                Class<?> type = Class.forName(INFO + "$Builder");
                Object builder = type.getConstructor(int.class).newInstance(MODE_WINDOW);
                method(type, "setRadius", int.class).invoke(builder, radius);
                setInfo(view, method(type, "build").invoke(builder));
                return true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                problem = e.getClass().getSimpleName() + ": " + e.getMessage();
                Log.w(TAG, "No blur from Samsung", e);
                return false;
            }
        }

        static void clear(View view) {
            try {
                setInfo(view, null);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                // There was none
            }
        }

        private static void setInfo(View view, Object info) throws ReflectiveOperationException {
            method(View.class, "semSetBlurInfo", Class.forName(INFO)).invoke(view, info);
        }

        /** Newer versions put "hidden_" in front of some names. */
        private static Method method(Class<?> type, String name, Class<?>... parameters) throws NoSuchMethodException {
            try {
                return type.getMethod(name, parameters);
            } catch (NoSuchMethodException e) {
                Method method = type.getDeclaredMethod("hidden_" + name, parameters);
                method.setAccessible(true);
                return method;
            }
        }
    }
}
