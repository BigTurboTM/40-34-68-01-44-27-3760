package com.shanshan.keyboard.app;

import android.content.Context;
import android.content.SharedPreferences;

final class Settings {
    /** Whether they are on, which all are at first. */
    static final String VIBRATE = "vibrate", SWIPE = "swipe_for_symbols", LEARN = "learn";

    private Settings() {
    }

    static SharedPreferences of(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
}
