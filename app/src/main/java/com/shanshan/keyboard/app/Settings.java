package com.shanshan.keyboard.app;

import android.content.Context;
import android.content.SharedPreferences;

import com.shanshan.keyboard.KeyboardView;

final class Settings {
    /** Whether they are on, which all are at first. */
    static final String VIBRATE = "vibrate", SWIPE = "swipe_for_symbols", LEARN = "learn";
    /** How dark the glass is, in percent. */
    static final String DARKNESS = "darkness";

    /** How much higher the keys are than they have to be, in units. */
    static final String LIFT = "lift";

    private Settings() {
    }

    static int lift(Context context) {
        return of(context).getInt(LIFT, Math.round(KeyboardView.LIFT));
    }

    static int darkness(Context context) {
        return of(context).getInt(DARKNESS, Math.round(100 * KeyboardView.DARKNESS));
    }

    static SharedPreferences of(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
}
