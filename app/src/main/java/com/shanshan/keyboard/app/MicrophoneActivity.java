package com.shanshan.keyboard.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.Toast;

/** Asks for the microphone, which a keyboard can't do itself. There is nothing to see but Android's question. */
public final class MicrophoneActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null) {
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 0);
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        // It is empty if the question was interrupted
        if (results.length > 0) {
            boolean allowed = results[0] == PackageManager.PERMISSION_GRANTED;
            Toast.makeText(this, allowed ? R.string.microphone_allowed : R.string.microphone_refused, Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
