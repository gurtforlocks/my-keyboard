package com.gurt.keyboard;

import android.inputmethodservice.InputMethodService;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

public class KeyboardService extends InputMethodService {
    private KeyboardView view;

    @Override
    public View onCreateInputView() {
        view = new KeyboardView(this);
        return view;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (view != null) view.reset();
    }

    // The strip used by letter previews stays see-through and does not push the app up.
    @Override
    public void onComputeInsets(Insets out) {
        super.onComputeInsets(out);
        if (view == null || !view.isShown()) return;
        int[] at = new int[2];
        view.getLocationInWindow(at);
        int top = at[1] + Math.round(view.headroom);
        out.contentTopInsets = top;
        out.visibleTopInsets = top;
        out.touchableInsets = Insets.TOUCHABLE_INSETS_VISIBLE;
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    void type(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(text, 1);
    }

    void delete() {
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
    }

    void enter() {
        InputConnection ic = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        if (ic == null || info == null) return;
        int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        boolean plain = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
                || action == EditorInfo.IME_ACTION_NONE
                || action == EditorInfo.IME_ACTION_UNSPECIFIED;
        if (plain) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        else ic.performEditorAction(action);
    }
}
