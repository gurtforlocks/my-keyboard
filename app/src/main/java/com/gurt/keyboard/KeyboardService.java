package com.gurt.keyboard;

import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

public class KeyboardService extends InputMethodService {
    private KeyboardView view;

    @Override
    public View onCreateInputView() {
        view = new KeyboardView(this);
        return view;
    }

    /** Colours the system bar under the keyboard to match it, with light icons. */
    @SuppressWarnings("deprecation")
    private void darkNavigationBar() {
        Window window = getWindow().getWindow();
        if (window == null) return;
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setNavigationBarColor(0xFF1F1F1F);
        if (Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = window.getInsetsController();
            if (bars != null) {
                bars.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
        } else if (Build.VERSION.SDK_INT >= 26) {
            View decor = window.getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        darkNavigationBar();
        if (view != null) {
            view.reset();
            autoShift();
        }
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

    /** The letters just before the cursor; empty in password and no-suggestion fields. */
    String wordBeforeCursor() {
        InputConnection ic = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        if (ic == null || info == null || !allowsSuggestions(info.inputType)) return "";
        CharSequence before = ic.getTextBeforeCursor(32, 0);
        if (before == null) return "";
        int start = before.length();
        while (start > 0) {
            char c = before.charAt(start - 1);
            if (!Character.isLetter(c) && c != '\'' && c != '\u200C') break;
            start--;
        }
        return before.subSequence(start, before.length()).toString();
    }

    /** True in password and incognito fields, where nothing should be remembered. */
    boolean isPrivate() {
        EditorInfo info = getCurrentInputEditorInfo();
        if (info == null) return true;
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return true;
        int kind = info.inputType & InputType.TYPE_MASK_VARIATION;
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        if (type == InputType.TYPE_CLASS_NUMBER) return kind == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        return type == InputType.TYPE_CLASS_TEXT && (kind == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || kind == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || kind == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD);
    }

    private static boolean allowsSuggestions(int type) {
        if ((type & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        if ((type & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) return false;
        int kind = type & InputType.TYPE_MASK_VARIATION;
        return kind != InputType.TYPE_TEXT_VARIATION_PASSWORD
                && kind != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                && kind != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
    }

    void replaceWord(String typed, String word) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || !typed.equals(wordBeforeCursor())) return;
        ic.beginBatchEdit();
        ic.deleteSurroundingText(typed.length(), 0);
        ic.commitText(word + " ", 1);
        ic.endBatchEdit();
    }

    @Override
    public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd, int from, int to) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, from, to);
        if (view != null) {
            view.updateSuggestions();
            autoShift();
        }
    }

    private void autoShift() {
        InputConnection ic = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        if (ic != null && info != null) view.autoShift(ic.getCursorCapsMode(info.inputType) != 0);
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
