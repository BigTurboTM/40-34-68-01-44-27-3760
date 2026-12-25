package com.shanshan.keyboard;

import android.content.Context;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.VibratorManager;

/**
 * A light tap from the device for a touch. Views have something like it, but that depends on the system's setting for touch
 * feedback, which is easily off, and this has a setting of its own.
 */
final class KeyTap {
    private static final VibrationEffect TICK = VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK);
    /** As touch feedback, it would be dropped with the system's setting. */
    private static final VibrationAttributes MEDIA = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA);

    private final VibratorManager vibrators;

    KeyTap(Context context) {
        vibrators = context.getSystemService(VibratorManager.class);
    }

    void play() {
        vibrators.getDefaultVibrator().vibrate(TICK, MEDIA);
    }
}
