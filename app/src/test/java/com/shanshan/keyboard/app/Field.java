package com.shanshan.keyboard.app;

import android.content.Context;
import android.text.Editable;
import android.text.Selection;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;

import java.util.ArrayList;
import java.util.List;

/** A text field that keeps its text. */
class Field extends BaseInputConnection {
    final Editable text = Editable.Factory.getInstance().newEditable("");
    final List<Integer> actions = new ArrayList<>();
    final List<Integer> codes = new ArrayList<>();

    Field(Context context) {
        super(new View(context), true);
        Selection.setSelection(text, 0);
    }

    @Override
    public Editable getEditable() {
        return text;
    }

    @Override
    public int getCursorCapsMode(int reqModes) {
        return TextUtils.getCapsMode(text, Selection.getSelectionStart(text), reqModes);
    }

    @Override
    public boolean performEditorAction(int action) {
        actions.add(action);
        return true;
    }

    @Override
    public boolean sendKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            codes.add(event.getKeyCode());
        }
        return true;
    }
}
