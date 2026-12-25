package com.shanshan.keyboard.app;

import android.content.Context;
import android.content.SharedPreferences;

final class Settings {
    /** Whether they are on, which both are at first. */
    static final String VIBRATE = "vibrate", SWIPE = "swipe_for_symbols";
    /** Off at first, because it lets the app see the screen. */
    static final String SCREEN_LIGHT = "screen_light";

    private Settings() {
    }

    static SharedPreferences of(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
}
