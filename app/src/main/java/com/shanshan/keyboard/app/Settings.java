package com.shanshan.keyboard.app;

import android.content.Context;
import android.content.SharedPreferences;

import com.shanshan.keyboard.KeyboardView;

final class Settings {
    /** Whether they are on, which both are at first. */
    static final String VIBRATE = "vibrate", SWIPE = "swipe_for_symbols";

    /** The room below the last row, in units. */
    static final String ROOM = "room_below";

    private Settings() {
    }

    static int room(Context context) {
        return of(context).getInt(ROOM, Math.round(KeyboardView.ROOM_BELOW));
    }

    static SharedPreferences of(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }
}
