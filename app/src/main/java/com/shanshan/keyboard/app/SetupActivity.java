package com.shanshan.keyboard.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Bundle;
import android.provider.Settings.Secure;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.CompoundButton;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.shanshan.keyboard.words.TypingMemory;

/** Helps to turn the keyboard on, and has its settings and a place to try it. */
public final class SetupActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.setup);
        getWindow().setDecorFitsSystemWindows(false);
        findViewById(R.id.scroller).setOnApplyWindowInsetsListener((view, insets) -> {
            Insets edges = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime());
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom);
            return WindowInsets.CONSUMED;
        });
        findViewById(R.id.turn_on).setOnClickListener(view ->
                startActivity(new Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)));
        findViewById(R.id.choose).setOnClickListener(view ->
                getSystemService(InputMethodManager.class).showInputMethodPicker());
        connect(R.id.vibrate, Settings.VIBRATE);
        connect(R.id.swipe, Settings.SWIPE);
        connect(R.id.learn, Settings.LEARN);
        findViewById(R.id.forget).setOnClickListener(view -> new AlertDialog.Builder(this)
                .setMessage(R.string.forget_ask)
                .setPositiveButton(R.string.forget_yes, (dialog, button) -> {
                    TypingMemory.get(this).forget();
                    Toast.makeText(this, R.string.forget_done, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
        connect(R.id.darkness, Settings.DARKNESS, Settings.darkness(this));
        connect(R.id.lift, Settings.LIFT, Settings.lift(this));
    }

    private void connect(int id, String setting, int value) {
        SeekBar bar = findViewById(id);
        bar.setProgress(value);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean byUser) {
                if (byUser) {
                    Settings.of(SetupActivity.this).edit().putInt(setting, value).apply();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
    }

    private void connect(int id, String setting) {
        CompoundButton button = this.<Switch>findViewById(id);
        button.setChecked(Settings.of(this).getBoolean(setting, true));
        button.setOnCheckedChangeListener((view, on) -> Settings.of(this).edit().putBoolean(setting, on).apply());
    }

    /** Also after the system's dialog with the keyboards closes, which only takes the focus away. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            showProgress();
            showGlass();
        }
    }

    /** Says why nothing can be seen through the keyboard, if it was open since the app started. */
    private void showGlass() {
        TextView why = findViewById(R.id.glass_why);
        Backdrop.State state = Backdrop.state();
        if (state == Backdrop.State.BATTERY_SAVER) {
            why.setText(R.string.glass_battery_saver);
        } else if (state == Backdrop.State.LESS_TRANSPARENCY) {
            why.setText(R.string.glass_less_transparency);
        } else if (state == Backdrop.State.NOT_OFFERED) {
            why.setText(getString(R.string.glass_not_offered, Backdrop.problem()));
        } else {
            why.setText(R.string.glass_why);
        }
    }

    private void showProgress() {
        boolean isOn = false;
        for (InputMethodInfo keyboard : getSystemService(InputMethodManager.class).getEnabledInputMethodList()) {
            isOn |= keyboard.getPackageName().equals(getPackageName());
        }
        String chosen = Secure.getString(getContentResolver(), Secure.DEFAULT_INPUT_METHOD);
        ComponentName name = chosen == null ? null : ComponentName.unflattenFromString(chosen);
        boolean isChosen = isOn && name != null && name.getPackageName().equals(getPackageName());
        findViewById(R.id.turn_on).setEnabled(!isOn);
        findViewById(R.id.choose).setEnabled(isOn && !isChosen);
        findViewById(R.id.steps).setVisibility(isChosen ? View.GONE : View.VISIBLE);
        findViewById(R.id.done).setVisibility(isChosen ? View.VISIBLE : View.GONE);
    }
}
