package com.gurt.keyboard;

import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.text.InputType;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

public class KeyboardService extends InputMethodService {
    private KeyboardView view;

    Clips clips;

    @Override
    public void onCreate() {
        super.onCreate();
        // Older builds saved typed words. Wipe them.
        getSharedPreferences("learned", 0).edit().clear().apply();
        getSharedPreferences("settings", 0).edit().remove("learn").apply();
        clips = new Clips(this, () -> {
            if (view != null) view.invalidate();
        });
    }

    @Override
    public void onDestroy() {
        clips.close();
        super.onDestroy();
    }

    @Override
    public View onCreateInputView() {
        view = new KeyboardView(this);
        return view;
    }

    /** Asks for the screen's highest refresh rate while the keyboard is up. */
    @SuppressWarnings("deprecation")
    private void fastRefresh() {
        Window window = getWindow().getWindow();
        if (window == null) return;
        float fastest = 0;
        WindowManager screen = (WindowManager) getSystemService(WINDOW_SERVICE);
        for (Display.Mode mode : screen.getDefaultDisplay().getSupportedModes()) {
            fastest = Math.max(fastest, mode.getRefreshRate());
        }
        WindowManager.LayoutParams params = window.getAttributes();
        if (params.preferredRefreshRate != fastest) {
            params.preferredRefreshRate = fastest;
            window.setAttributes(params);
        }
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
        fastRefresh();
        clips.read();
        if (view != null) {
            view.reset();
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

    /** Puts text into the app and moves the strip on. */
    void type(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        ic.commitText(text, 1);
        if (view != null) view.updateSuggestions();
    }

    private long lastSpace;

    /** A space, or a full stop when space is tapped twice and that is turned on. */
    void space() {
        InputConnection ic = getCurrentInputConnection();
        long now = android.os.SystemClock.uptimeMillis();
        boolean twice = now - lastSpace < 500;
        lastSpace = now;
        if (ic != null && twice && getSharedPreferences("settings", 0).getBoolean("period", false)) {
            CharSequence before = ic.getTextBeforeCursor(2, 0);
            if (before != null && before.length() == 2 && before.charAt(1) == ' '
                    && Character.isLetterOrDigit(before.charAt(0))) {
                ic.deleteSurroundingText(1, 0);
                type(". ");
                return;
            }
        }
        type(" ");
    }

    /** Puts a clipboard item into the app. */
    void paste(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(text, 1);
    }

    /** The letters just before the cursor; empty in password and no-suggestion fields. */
    String wordBeforeCursor() {
        CharSequence before = textBeforeCursor();
        return before == null ? "" : lastWord(before, before.length());
    }

    /** The last finished word before the cursor, for the next-word row. */
    String previousWord() {
        CharSequence before = textBeforeCursor();
        return before == null ? "" : lastWord(before, before.length());
    }

    /** The word typed just before the one at the cursor. */
    String wordBefore(String current) {
        CharSequence before = textBeforeCursor();
        if (before == null) return "";
        return lastWord(before, before.length() - current.length());
    }

    private CharSequence textBeforeCursor() {
        InputConnection ic = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        if (ic == null || info == null || !allowsSuggestions(info.inputType)) return null;
        return ic.getTextBeforeCursor(64, 0);
    }

    /** Reads the last run of word characters that ends before the given place. */
    private static String lastWord(CharSequence text, int end) {
        int stop = Math.max(0, Math.min(end, text.length()));
        while (stop > 0 && !isWordChar(text.charAt(stop - 1))) stop--;
        int start = stop;
        while (start > 0 && isWordChar(text.charAt(start - 1))) start--;
        return text.subSequence(start, stop).toString();
    }

    private static boolean isWordChar(char c) {
        return Character.isLetter(c) || c == '\'' || c == '\u200C';
    }

    /** True in password and incognito fields, where the clipboard list is not added to. */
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

    /** Puts the chosen word in place of the word at the cursor. */
    void replaceWord(String typed, String word) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        // The app may have moved on since the strip was drawn, so read the
        // word again and use its real length.
        String current = wordBeforeCursor();
        int count = current.isEmpty() ? typed.length() : current.length();
        if (count == 0) return;
        ic.beginBatchEdit();
        ic.deleteSurroundingText(count, 0);
        ic.commitText(word + " ", 1);
        ic.endBatchEdit();
        if (view != null) view.updateSuggestions();
    }

    @Override
    public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd, int from, int to) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, from, to);
        if (view != null) {
            view.updateSuggestions();
        }
    }

    void delete() {
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        if (view != null) view.post(view::updateSuggestions);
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
