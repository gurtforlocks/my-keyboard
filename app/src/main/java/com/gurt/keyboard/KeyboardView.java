package com.gurt.keyboard;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Draws the keys and handles touches. Nothing typed is stored. */
class KeyboardView extends View {
    private static final String SHIFT = "SHIFT", DEL = "DEL", ENTER = "ENTER", SPACE = "SPACE",
            NUM = "123", ABC = "ABC", EMOJI = "EMOJI", SYM = "#+=";

    private static final String[][] KURDISH = {
            {"ق", "و", "ە", "ر", "ت", "ی", "ئ", "ح", "ۆ", "پ"},
            {"ا", "س", "د", "ف", "گ", "ھ", "ژ", "ک", "ل"},
            {"ز", "خ", "ج", "چ", "ب", "ن", "م", DEL},
            {NUM, EMOJI, SPACE, ENTER}};
    private static final String[][] ENGLISH = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {SHIFT, "z", "x", "c", "v", "b", "n", "m", DEL},
            {NUM, EMOJI, SPACE, ENTER}};
    private static final String[][] NUMBERS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"-", "/", ":", "؛", "(", ")", "$", "&", "@", "\""},
            {SYM, ".", "،", "؟", "!", "'", DEL},
            {ABC, EMOJI, SPACE, ENTER}};
    private static final String[][] SYMBOLS = {
            {"[", "]", "{", "}", "#", "%", "^", "*", "+", "="},
            {"_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•"},
            {NUM, ".", ",", "?", ";", "\u200C", DEL},
            {ABC, EMOJI, SPACE, ENTER}};
    private static final String[][] EMOJIS = {
            {"😀", "😂", "🤣", "😊", "😍", "😘", "😎", "🤔"},
            {"😢", "😭", "😡", "😴", "🙄", "😅", "🥰", "😉"},
            {"👍", "👎", "🙏", "👏", "💪", "❤️", "💔", "🔥"},
            {ABC, "🎉", SPACE, DEL, ENTER}};

    // Hold a key to get these.
    private static final Map<String, String[]> MORE = new HashMap<>();
    static {
        add("و", "وو"); add("ر", "ڕ"); add("ت", "ط"); add("ی", "ێ"); add("ئ", "ء");
        add("ح", "ع"); add("ۆ", "ؤ"); add("پ", "ث"); add("ا", "أ", "إ", "آ");
        add("س", "ش", "ص"); add("د", "ذ", "ض"); add("ف", "ڤ"); add("گ", "غ");
        add("ھ", "ه", "ة"); add("ک", "ك"); add("ل", "ڵ"); add("ز", "ظ"); add("خ", "غ");
        for (int i = 0; i < 10; i++) add(String.valueOf(i), String.valueOf((char) ('٠' + i)));
    }
    private static void add(String key, String... more) { MORE.put(key, more); }

    private static class Key {
        final String code;
        final RectF box = new RectF();
        Key(String code) { this.code = code; }
    }

    private final KeyboardService service;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final List<Key> keys = new ArrayList<>();
    private String[][] page = KURDISH;
    private boolean english, shift, held;
    private Key down;
    private int pointer = -1, choice;
    private String[] popup;
    private final RectF popupBox = new RectF();

    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            if (down == null) return;
            if (down.code.equals(DEL)) {
                service.delete();
                held = true;
                postDelayed(this, 60);
            } else if (down.code.equals(SPACE)) {
                held = true;
                english = !english;
                show(english ? ENGLISH : KURDISH);
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            } else if (MORE.containsKey(down.code)) {
                openPopup();
            }
        }
    };

    KeyboardView(KeyboardService service) {
        super(service);
        this.service = service;
        dp = getResources().getDisplayMetrics().density;
    }

    void reset() {
        release();
        shift = false;
        show(english ? ENGLISH : KURDISH);
    }

    private void show(String[][] next) {
        page = next;
        layoutKeys();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.round(232 * dp));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        layoutKeys();
    }

    private static float weight(String code) {
        switch (code) {
            case SPACE: return 4.2f;
            case ENTER: return 1.6f;
            case DEL: case SHIFT: case SYM: return 1.4f;
            case NUM: case ABC: return 1.1f;
            default: return 1f;
        }
    }

    private void layoutKeys() {
        keys.clear();
        float gap = 6 * dp, rowHeight = getHeight() / 4f;
        for (int r = 0; r < page.length; r++) {
            float total = 0;
            for (String code : page[r]) total += weight(code);
            float unit = (getWidth() - gap) / total;
            float x = gap / 2;
            for (String code : page[r]) {
                Key key = new Key(code);
                float width = unit * weight(code);
                key.box.set(x + gap / 2, r * rowHeight + 6 * dp, x + width - gap / 2, (r + 1) * rowHeight - 6 * dp);
                keys.add(key);
                x += width;
            }
        }
    }

    private String label(String code) {
        switch (code) {
            case SHIFT: return "⇧";
            case DEL: return "⌫";
            case ENTER: return "↵";
            case EMOJI: return "☺";
            case SPACE: return "";
            case ABC: return english ? "ABC" : "کورد";
            case "\u200C": return "ZWNJ";
            default: return shift && page == ENGLISH ? code.toUpperCase(java.util.Locale.ROOT) : code;
        }
    }

    private void box(Canvas canvas, RectF r, int color) {
        paint.setColor(color);
        canvas.drawRoundRect(r, 9 * dp, 9 * dp, paint);
    }

    private void text(Canvas canvas, String s, float x, float y, float size, int color) {
        paint.setColor(color);
        paint.setTextSize(size * dp);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(s, x, y - (paint.ascent() + paint.descent()) / 2, paint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(0xFF1A171A);
        paint.setTypeface(Typeface.DEFAULT);
        for (Key key : keys) {
            RectF r = key.box;
            RectF shadow = new RectF(r.left, r.top + dp, r.right, r.bottom + dp);
            box(canvas, shadow, 0xFF080708);
            box(canvas, r, key == down || (shift && key.code.equals(SHIFT)) ? 0xFF6A676C : 0xFF3D3B3E);
            String s = label(key.code);
            text(canvas, s, r.centerX(), r.centerY(), s.length() > 2 ? 17 : 23, 0xFFFFFFFF);
            if (key.code.equals(SPACE)) {
                text(canvas, english ? "EN" : "ک", r.right - 14 * dp, r.bottom - 10 * dp, 12, 0xFF9A979C);
            }
        }
        if (popup != null) {
            box(canvas, popupBox, 0xFF5A575C);
            float cell = popupBox.width() / popup.length;
            for (int i = 0; i < popup.length; i++) {
                float left = popupBox.left + i * cell;
                if (i == choice) box(canvas, new RectF(left, popupBox.top, left + cell, popupBox.bottom), 0xFF0A7AFF);
                text(canvas, popup[i], left + cell / 2, popupBox.centerY(), 24, 0xFFFFFFFF);
            }
        }
    }

    private void openPopup() {
        popup = MORE.get(down.code);
        choice = 0;
        held = true;
        float width = popup.length * 44 * dp, height = 46 * dp;
        float left = Math.max(0, Math.min(down.box.centerX() - width / 2, getWidth() - width));
        // Above the key, or below it on the top row.
        float top = down.box.top >= height ? down.box.top - height : down.box.bottom;
        popupBox.set(left, top, left + width, top + height);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }

    private Key keyAt(float x, float y) {
        Key best = null;
        float bestDistance = Float.MAX_VALUE;
        for (Key key : keys) {
            float dx = Math.max(0, Math.max(key.box.left - x, x - key.box.right));
            float dy = Math.max(0, Math.max(key.box.top - y, y - key.box.bottom));
            float d = dx * dx + dy * dy;
            if (d < bestDistance) { bestDistance = d; best = key; }
        }
        return best;
    }

    private void release() {
        removeCallbacks(longPress);
        down = null;
        popup = null;
        held = false;
        pointer = -1;
        invalidate();
    }

    private void press(Key key) {
        switch (key.code) {
            case SHIFT: shift = !shift; break;
            case DEL: service.delete(); break;
            case ENTER: service.enter(); break;
            case SPACE: service.type(" "); break;
            case NUM: show(NUMBERS); break;
            case SYM: show(SYMBOLS); break;
            case EMOJI: show(EMOJIS); break;
            case ABC: show(english ? ENGLISH : KURDISH); break;
            default:
                service.type(page == ENGLISH ? label(key.code) : key.code);
                shift = false;
        }
        invalidate();
    }

    private void finishTouch() {
        Key key = down;
        String picked = popup != null ? popup[choice] : null;
        boolean wasHeld = held;
        release();
        if (picked != null) service.type(picked);
        else if (key != null && !wasHeld) press(key);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        int i = e.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                // Fast typing: finish the previous key before starting the next.
                if (down != null) finishTouch();
                pointer = e.getPointerId(i);
                down = keyAt(e.getX(i), e.getY(i));
                if (down != null) postDelayed(longPress, 350);
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
                int p = e.findPointerIndex(pointer);
                if (p >= 0 && popup != null) {
                    float cell = popupBox.width() / popup.length;
                    choice = Math.max(0, Math.min(popup.length - 1, (int) ((e.getX(p) - popupBox.left) / cell)));
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getPointerId(i) == pointer) finishTouch();
                break;
            case MotionEvent.ACTION_CANCEL:
                release();
                break;
        }
        return true;
    }
}
