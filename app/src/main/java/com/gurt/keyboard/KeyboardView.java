package com.gurt.keyboard;

import android.animation.ValueAnimator;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.inputmethod.EditorInfo;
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
            NUM = "123", ABC = "ABC", EMOJI = "EMOJI", SYM = "#+=",
            SEARCH = "SEARCH", CLOSE = "CLOSE";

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
    private static final String[][] NUMBERS_EN = {
            NUMBERS[0],
            {"-", "/", ":", ";", "(", ")", "$", "&", "@", "\""},
            {SYM, ".", ",", "?", "!", "'", DEL},
            NUMBERS[3]};

    private static final String[][] SYMBOLS = {
            {"[", "]", "{", "}", "#", "%", "^", "*", "+", "="},
            {"_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•"},
            {NUM, ".", "،", "؟", "؛", "\u200C", DEL},
            {ABC, EMOJI, SPACE, ENTER}};
    private static final String[][] SYMBOLS_EN = {
            SYMBOLS[0], SYMBOLS[1], {NUM, ".", ",", "?", "!", "'", DEL}, SYMBOLS[3]};

    private static final String[][] EMOJIS = {{ABC, SEARCH, SPACE, DEL}};
    private static final String[][] SEARCHING = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {"z", "x", "c", "v", "b", "n", "m", DEL},
            {CLOSE, SPACE}};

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
                if (page == SEARCHING) erase();
                else service.delete();
                held = true;
                postDelayed(this, 60);
            } else if (down.code.equals(SPACE) && page != SEARCHING) {
                held = true;
                english = !english;
                shift = caps = false;
                show(english ? ENGLISH : KURDISH);
                updateSuggestions();
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            } else if (MORE.containsKey(down.code)) {
                openPopup();
            }
        }
    };

    /** Clear strip above the keys where the letter previews are drawn. */
    final float headroom;
    private static final int COLUMNS = 8, ROWS = 4;
    private final SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener onPrefs;
    private EmojiData emoji;
    private int emojiPage, touchedEmoji = -1;
    private float scroll, startX, startY;
    private boolean onGrid, dragging;
    private ValueAnimator slide;
    private Key preview;
    private static final float STRIP = 40;
    private final Words englishWords, kurdishWords;
    private List<String> suggestions = new ArrayList<>();
    private String typed = "";
    private int pressedWord = -1;
    private boolean onStrip, caps;
    private long lastShift;
    private static final float RESULTS = 46;
    private String query = "";
    private List<String> results = new ArrayList<>();
    private int resultStart, pressedResult = -1;
    private float resultX;

    KeyboardView(KeyboardService service) {
        super(service);
        this.service = service;
        dp = getResources().getDisplayMetrics().density;
        headroom = 24 * dp;
        Runnable ready = () -> post(this::updateSuggestions);
        englishWords = new Words(service, "words-en.txt", false, ready);
        kurdishWords = new Words(service, "words-ckb.txt", true, ready);
        prefs = service.getSharedPreferences("settings", 0);
        onPrefs = (p, key) -> requestLayout();
        prefs.registerOnSharedPreferenceChangeListener(onPrefs);
    }

    void reset() {
        release();
        shift = false;
        caps = false;
        preview = null;
        requestLayout();
        show(english ? ENGLISH : KURDISH);
        updateSuggestions();
    }

    private void show(String[][] next) {
        if (next == EMOJIS && emoji == null) emoji = new EmojiData(getContext(), COLUMNS * ROWS);
        preview = null;
        scroll = 0;
        if (slide != null) slide.cancel();
        page = next;
        requestLayout();
        layoutKeys();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.round(headroom + STRIP * dp + extra()
                        + Math.min(MeasureSpec.getSize(widthSpec), 480 * dp) * 632 / 1280f * prefs.getInt("height", 100) / 100f));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        layoutKeys();
    }

    private float extra() {
        return page == SEARCHING ? RESULTS * dp : 0;
    }

    /** Fixed key width in reference units, or 0 to share the space that is left. */
    private float fixedWidth(String code, String[] row) {
        switch (code) {
            case SPACE: return 0;
            case ENTER: return 299;
            case NUM: case ABC:
                return row[0].equals(code) && row.length < 6 ? 172 : 147;
            case EMOJI: return 109;
            case SEARCH: return 109;
            case CLOSE: return 172;
            case SHIFT: case SYM: return 147;
            case DEL: return page == KURDISH ? 199 : 147;
            default: return page == ENGLISH || page == SEARCHING ? 109 : 0;
        }
    }

    private void layoutKeys() {
        keys.clear();
        float u = getWidth() / 1280f, gap = 17.8f * u, margin = 15 * u;
        float keyTop = headroom + STRIP * dp + extra();
        float pitch = (getHeight() - (page == EMOJIS ? headroom : keyTop)) / 4f;
        float first = page == EMOJIS ? getHeight() - pitch : keyTop;
        float keyHeight = pitch * 127 / 158;
        for (int r = 0; r < page.length; r++) {
            String[] row = page[r];
            float used = gap * (row.length - 1);
            int flexible = 0;
            for (String code : row) {
                float width = fixedWidth(code, row) * u;
                used += width;
                if (width == 0) flexible++;
            }
            float room = getWidth() - 2 * margin;
            float share = flexible > 0 ? (room - used) / flexible : 0;
            float x = flexible > 0 ? margin : margin + (room - used) / 2;
            float top = first + r * pitch + (pitch - keyHeight) / 2;
            for (int i = 0; i < row.length; i++) {
                float width = fixedWidth(row[i], row) * u;
                if (width == 0) width = share;
                float left = x;
                // Shift and delete sit at the edges, apart from the letters.
                if (row[0].equals(SHIFT) && i == 0) left = margin;
                if (row[0].equals(SHIFT) && i == row.length - 1) left = getWidth() - margin - width;
                Key key = new Key(row[i]);
                key.box.set(left, top, left + width, top + keyHeight);
                keys.add(key);
                x += width + gap;
            }
        }
    }

    private String enterLabel() {
        EditorInfo info = service.getCurrentInputEditorInfo();
        if (info == null || (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return "↵";
        switch (info.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_DONE: return "Done";
            case EditorInfo.IME_ACTION_GO: return "Go";
            case EditorInfo.IME_ACTION_SEARCH: return "Search";
            case EditorInfo.IME_ACTION_SEND: return "Send";
            case EditorInfo.IME_ACTION_NEXT: return "Next";
            default: return "↵";
        }
    }

    private String label(String code) {
        switch (code) {
            case SHIFT: return "";
            case DEL: return "⌫";
            case ENTER:
                String enter = enterLabel();
                return english && enter.equals("↵") ? "Enter" : enter;
            case EMOJI: return "";
            case SEARCH: return "🔍";
            case CLOSE: return "✕";
            case SPACE: return english || page == SEARCHING ? "space" : "";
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
        paint.setTypeface(english ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
        if (page == EMOJIS) drawEmoji(canvas);
        else {
            paint.setColor(0xFF1A171A);
            canvas.drawRect(0, headroom, getWidth(), getHeight(), paint);
            if (page == SEARCHING) drawSearch(canvas);
            else drawStrip(canvas);
        }
        for (Key key : keys) {
            RectF r = key.box;
            RectF shadow = new RectF(r.left, r.top + dp, r.right, r.bottom + dp);
            box(canvas, shadow, page == EMOJIS ? 0x40000000 : 0xFF080708);
            int color = page == EMOJIS ? 0x2EFFFFFF : 0xFF3D3B3E;
            String s = label(key.code);
            if (key.code.equals(ENTER) && !s.equals("↵")) color = 0xFF0A84FF;
            if ((key == down && key != preview) || (shift && key.code.equals(SHIFT))) color = 0xFF6A676C;
            box(canvas, r, color);
            text(canvas, s, r.centerX(), r.centerY(), s.length() > 2 ? 16 : 23, 0xFFFFFFFF);
            if (key.code.equals(SHIFT)) drawShift(canvas, r.centerX(), r.centerY());
            if (key.code.equals(EMOJI)) drawSmiley(canvas, r.centerX(), r.centerY(), color);
            if (key.code.equals(SPACE) && !english && page != SEARCHING) {
                text(canvas, "ک", r.right - 14 * dp, r.bottom - 10 * dp, 12, 0xFF9A979C);
            }
        }
        if (popup != null) {
            box(canvas, popupBox, 0xFF5A575C);
            float cell = popupBox.width() / popup.length;
            for (int i = 0; i < popup.length; i++) {
                float left = popupBox.left + i * cell;
                if (i == choice) box(canvas, new RectF(left, popupBox.top, left + cell, popupBox.bottom), 0xFF0A84FF);
                text(canvas, popup[i], left + cell / 2, popupBox.centerY(), 24, 0xFFFFFFFF);
            }
        } else if (preview != null) {
            drawPreview(canvas, preview);
        }
    }

    /** Outlined arrow; filled for one capital, filled with a bar for caps lock. */
    private void drawShift(Canvas canvas, float x, float y) {
        float u = dp;
        float up = caps ? 2 * u : 0;
        Path arrow = new Path();
        arrow.moveTo(x, y - 10 * u - up);
        arrow.lineTo(x + 11 * u, y + u - up);
        arrow.lineTo(x + 5 * u, y + u - up);
        arrow.lineTo(x + 5 * u, y + 9 * u - up);
        arrow.lineTo(x - 5 * u, y + 9 * u - up);
        arrow.lineTo(x - 5 * u, y + u - up);
        arrow.lineTo(x - 11 * u, y + u - up);
        arrow.close();
        paint.setColor(0xFFFFFFFF);
        paint.setStrokeWidth(2.4f * u);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStyle(shift || caps ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
        canvas.drawPath(arrow, paint);
        paint.setStyle(Paint.Style.FILL);
        if (caps) canvas.drawRect(x - 6 * u, y + 10 * u, x + 6 * u, y + 12.4f * u, paint);
    }

    // ---- Emoji search (typing stays inside the keyboard) ----

    private void search(String next) {
        query = next;
        results = emoji.search(query);
        resultStart = 0;
        invalidate();
    }

    private void erase() {
        if (!query.isEmpty()) search(query.substring(0, query.length() - 1));
    }

    private void drawSearch(Canvas canvas) {
        RectF field = new RectF(8 * dp, headroom + 5 * dp, getWidth() - 8 * dp, headroom + STRIP * dp - 3 * dp);
        box(canvas, field, 0xFF3D3B3E);
        text(canvas, query.isEmpty() ? "Search emoji in English" : query + "|", field.centerX(), field.centerY(),
                16, query.isEmpty() ? 0xFF9A979C : 0xFFFFFFFF);
        float cell = getWidth() / 8f, middle = headroom + (STRIP + RESULTS / 2) * dp;
        if (results.isEmpty() && !query.trim().isEmpty()) {
            text(canvas, "No emoji found", getWidth() / 2f, middle, 14, 0xFF9A979C);
        }
        for (int i = 0; i < 8 && resultStart + i < results.size(); i++) {
            text(canvas, results.get(resultStart + i), (i + .5f) * cell, middle, 27, 0xFFFFFFFF);
        }
    }

    private boolean touchSearch(MotionEvent e) {
        int action = e.getActionMasked();
        float top = headroom + STRIP * dp;
        if (action == MotionEvent.ACTION_DOWN) {
            if (e.getY() < headroom || e.getY() >= top + RESULTS * dp) return false;
            pressedResult = e.getY() < top ? 8 : Math.max(0, Math.min(7, (int) (e.getX() / (getWidth() / 8f))));
            resultX = e.getX();
            return true;
        }
        if (pressedResult < 0) return false;
        if (action == MotionEvent.ACTION_UP) {
            float moved = e.getX() - resultX;
            if (pressedResult < 8 && Math.abs(moved) > 30 * dp) {
                int next = resultStart + (moved < 0 ? 8 : -8);
                if (next >= 0 && next < results.size()) resultStart = next;
            } else if (resultStart + pressedResult < results.size() && pressedResult < 8) {
                service.type(results.get(resultStart + pressedResult));
            }
            pressedResult = -1;
            invalidate();
        } else if (action == MotionEvent.ACTION_CANCEL) {
            pressedResult = -1;
        }
        return true;
    }

    // ---- Suggestion strip ----

    void updateSuggestions() {
        typed = service.wordBeforeCursor();
        List<String> next = new ArrayList<>();
        if (!typed.isEmpty()) {
            boolean latin = typed.charAt(0) < 0x250;
            for (String word : (latin ? englishWords : kurdishWords).startingWith(typed)) {
                if (latin && Character.isUpperCase(typed.charAt(0))) {
                    word = Character.toUpperCase(word.charAt(0)) + word.substring(1);
                }
                next.add(word);
            }
        }
        suggestions = next;
        invalidate();
    }

    /** What the strip shows: exactly what was typed, then the completions. */
    private List<String> choices() {
        List<String> list = new ArrayList<>();
        if (typed.isEmpty()) return list;
        list.add(typed);
        for (int i = 0; i < suggestions.size() && list.size() < 3; i++) list.add(suggestions.get(i));
        return list;
    }

    private void drawStrip(Canvas canvas) {
        List<String> list = choices();
        float cell = getWidth() / 3f, middle = headroom + STRIP * dp / 2;
        if (pressedWord >= 0 && pressedWord < list.size()) {
            box(canvas, new RectF(pressedWord * cell + 4 * dp, headroom + 4 * dp,
                    (pressedWord + 1) * cell - 4 * dp, headroom + STRIP * dp - 2 * dp), 0xFF3D3B3E);
        }
        paint.setColor(0x33FFFFFF);
        for (int i = 1; i < 3 && !list.isEmpty(); i++) {
            canvas.drawRect(i * cell, middle - 10 * dp, i * cell + dp, middle + 10 * dp, paint);
        }
        for (int i = 0; i < list.size(); i++) {
            String word = list.get(i);
            float size = 17;
            paint.setTextSize(size * dp);
            float width = paint.measureText(word);
            if (width > cell - 12 * dp) size *= (cell - 12 * dp) / width;
            text(canvas, word, (i + .5f) * cell, middle, size, 0xFFFFFFFF);
        }
    }

    private boolean touchStrip(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            onStrip = e.getY() >= headroom && e.getY() < headroom + STRIP * dp;
            if (!onStrip) return false;
            pressedWord = Math.max(0, Math.min(2, (int) (e.getX() / (getWidth() / 3f))));
            invalidate();
            return true;
        }
        if (!onStrip) return false;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            List<String> list = choices();
            if (action == MotionEvent.ACTION_UP && pressedWord < list.size()) {
                service.replaceWord(typed, list.get(pressedWord));
            }
            pressedWord = -1;
            onStrip = false;
            invalidate();
        }
        return true;
    }

    /** White grinning face with the eyes and mouth cut out in the key colour. */
    private void drawSmiley(Canvas canvas, float x, float y, int keyColor) {
        float r = 11 * dp;
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(x, y, r, paint);
        paint.setColor(keyColor | 0xFF000000);
        if (page == EMOJIS) paint.setColor(0xFF3D3B3E);
        canvas.drawCircle(x - r * .34f, y - r * .28f, r * .14f, paint);
        canvas.drawCircle(x + r * .34f, y - r * .28f, r * .14f, paint);
        RectF mouth = new RectF(x - r * .62f, y - r * .52f, x + r * .62f, y + r * .68f);
        canvas.drawArc(mouth, 10, 160, false, paint);
        paint.setColor(0xFFFFFFFF);
        canvas.drawRect(x - r * .48f, y + r * .2f, x + r * .48f, y + r * .32f, paint);
    }

    /** The enlarged letter that grows out of the pressed key. */
    private void drawPreview(Canvas canvas, Key key) {
        RectF r = key.box;
        float width = Math.max(r.width() * 1.5f, 48 * dp);
        float left = Math.max(dp, Math.min(r.centerX() - width / 2, getWidth() - width - dp));
        RectF head = new RectF(left, r.top - 52 * dp, left + width, r.top - 2 * dp);
        Path shape = new Path();
        shape.addRoundRect(head, 11 * dp, 11 * dp, Path.Direction.CW);
        Path stem = new Path();
        stem.addRoundRect(r, 9 * dp, 9 * dp, Path.Direction.CW);
        shape.op(stem, Path.Op.UNION);
        Path neck = new Path();
        neck.moveTo(head.left, head.bottom - 11 * dp);
        neck.cubicTo(head.left, head.bottom + 4 * dp, r.left, r.top - 4 * dp, r.left, r.top + 12 * dp);
        neck.lineTo(r.right, r.top + 12 * dp);
        neck.cubicTo(r.right, r.top - 4 * dp, head.right, head.bottom + 4 * dp, head.right, head.bottom - 11 * dp);
        neck.close();
        shape.op(neck, Path.Op.UNION);
        paint.setColor(0xFF5A575C);
        paint.setShadowLayer(6 * dp, 0, 2 * dp, 0x80000000);
        canvas.drawPath(shape, paint);
        paint.clearShadowLayer();
        text(canvas, label(key.code), head.centerX(), head.centerY(), 32, 0xFFFFFFFF);
    }

    // ---- Emoji page ----

    private float gridTop() { return headroom + 24 * dp; }
    private float tabsTop() { return getHeight() - (getHeight() - headroom) / 4f - 30 * dp; }

    private void drawEmoji(Canvas canvas) {
        // Frosted-glass look: see-through dark tint with a soft light sheen.
        RectF all = new RectF(0, headroom, getWidth(), getHeight() + 20 * dp);
        paint.setShader(new LinearGradient(0, headroom, 0, getHeight(), 0xD03A363E, 0xE61A171C, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(all, 18 * dp, 18 * dp, paint);
        paint.setShader(null);
        paint.setColor(0x33FFFFFF);
        canvas.drawRect(18 * dp, headroom, getWidth() - 18 * dp, headroom + dp, paint);

        text(canvas, emoji.titles.get(emojiPage), getWidth() / 2f, headroom + 13 * dp, 12, 0xFFB9B5BE);

        float cellW = (float) getWidth() / COLUMNS, cellH = (tabsTop() - gridTop()) / ROWS;
        float size = Math.min(cellW, cellH) * 0.66f / dp;
        canvas.save();
        canvas.clipRect(0, gridTop(), getWidth(), tabsTop());
        for (int p = Math.max(0, emojiPage - 1); p <= Math.min(emoji.pages.size() - 1, emojiPage + 1); p++) {
            List<String> list = emoji.pages.get(p);
            float shift = (p - emojiPage) * getWidth() + scroll;
            for (int i = 0; i < list.size(); i++) {
                text(canvas, list.get(i), shift + (i % COLUMNS + .5f) * cellW,
                        gridTop() + (i / COLUMNS + .5f) * cellH, size, 0xFFFFFFFF);
            }
        }
        canvas.restore();

        float tab = (float) getWidth() / emoji.firstPage.size();
        int current = emoji.category(emojiPage);
        for (int i = 0; i < emoji.firstPage.size(); i++) {
            float x = (i + .5f) * tab, y = tabsTop() + 15 * dp;
            if (i == current) {
                paint.setColor(0x33FFFFFF);
                canvas.drawCircle(x, y, 14 * dp, paint);
            }
            text(canvas, emoji.icons.get(i), x, y, 17, 0xFFFFFFFF);
        }
    }

    private int emojiAt(float x, float y) {
        float cellW = (float) getWidth() / COLUMNS, cellH = (tabsTop() - gridTop()) / ROWS;
        int column = Math.max(0, Math.min(COLUMNS - 1, (int) (x / cellW)));
        int row = Math.max(0, Math.min(ROWS - 1, (int) ((y - gridTop()) / cellH)));
        int i = row * COLUMNS + column;
        return i < emoji.pages.get(emojiPage).size() ? i : -1;
    }

    private void goTo(int next, float from) {
        emojiPage = next;
        scroll = from;
        if (slide != null) slide.cancel();
        slide = ValueAnimator.ofFloat(from, 0);
        slide.setDuration(180);
        slide.addUpdateListener(a -> { scroll = (float) a.getAnimatedValue(); invalidate(); });
        slide.start();
    }

    private final Runnable emojiHold = this::showTones;

    private void showTones() {
        if (touchedEmoji < 0 || dragging) return;
        String picked = emoji.pages.get(emojiPage).get(touchedEmoji);
        String[] tones = emoji.tones.get(picked);
        if (tones == null) return;
        popup = tones;
        choice = 0;
        float cellW = (float) getWidth() / COLUMNS, cellH = (tabsTop() - gridTop()) / ROWS;
        float width = Math.min(getWidth(), popup.length * 44 * dp), height = 48 * dp;
        float centre = (touchedEmoji % COLUMNS + .5f) * cellW;
        float left = Math.max(0, Math.min(centre - width / 2, getWidth() - width));
        float top = gridTop() + (touchedEmoji / COLUMNS) * cellH - height;
        popupBox.set(left, top, left + width, top + height);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }

    /** Returns true if the touch belongs to the emoji grid or the category tabs. */
    private boolean touchEmoji(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            float bottom = tabsTop() + 30 * dp;
            onGrid = y >= headroom && y < bottom;
            if (!onGrid) return false;
            if (slide != null) slide.cancel();
            scroll = 0;
            startX = x;
            startY = y;
            dragging = false;
            touchedEmoji = y >= gridTop() && y < tabsTop() ? emojiAt(x, y) : -1;
            postDelayed(emojiHold, 400);
            invalidate();
            return true;
        }
        if (!onGrid) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            if (popup != null) {
                float cell = popupBox.width() / popup.length;
                choice = Math.max(0, Math.min(popup.length - 1, (int) ((x - popupBox.left) / cell)));
            } else {
                if (Math.abs(x - startX) > 12 * dp) {
                    dragging = true;
                    removeCallbacks(emojiHold);
                }
                if (dragging) scroll = x - startX;
            }
            invalidate();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(emojiHold);
            onGrid = false;
            boolean up = action == MotionEvent.ACTION_UP;
            if (popup != null) {
                if (up) service.type(popup[choice]);
                popup = null;
            } else if (dragging) {
                int next = emojiPage;
                if (up && scroll < -getWidth() / 6f) next++;
                if (up && scroll > getWidth() / 6f) next--;
                next = Math.max(0, Math.min(emoji.pages.size() - 1, next));
                goTo(next, scroll + (next - emojiPage) * getWidth());
            } else if (up && startY >= tabsTop()) {
                int tab = (int) (x / ((float) getWidth() / emoji.firstPage.size()));
                goTo(emoji.firstPage.get(Math.max(0, Math.min(emoji.firstPage.size() - 1, tab))), 0);
            } else if (up && touchedEmoji >= 0) {
                service.type(emoji.pages.get(emojiPage).get(touchedEmoji));
            }
            touchedEmoji = -1;
            invalidate();
        }
        return true;
    }

    private void openPopup() {
        popup = MORE.get(down.code);
        choice = 0;
        held = true;
        float width = popup.length * 44 * dp, height = 46 * dp;
        float left = Math.max(0, Math.min(down.box.centerX() - width / 2, getWidth() - width));
        // Above the key, or below it on the top row.
        float top = down.box.top - height - 4 * dp;
        popupBox.set(left, top, left + width, top + height);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }

    private static boolean isCharacter(String code) {
        switch (code) {
            case SHIFT: case DEL: case ENTER: case SPACE: case NUM: case ABC: case EMOJI: case SYM: case SEARCH: case CLOSE:
            case "\u200C": return false;
            default: return true;
        }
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
        if (page == SEARCHING) {
            switch (key.code) {
                case CLOSE: show(EMOJIS); break;
                case DEL: erase(); break;
                case SPACE: search(query + " "); break;
                default: search(query + key.code);
            }
            return;
        }
        switch (key.code) {
            case SEARCH: show(SEARCHING); search(""); break;
            case SHIFT:
                long now = android.os.SystemClock.uptimeMillis();
                if (caps) {
                    caps = shift = false;
                } else if (now - lastShift < 350) {
                    caps = shift = true;
                } else {
                    shift = !shift;
                }
                lastShift = now;
                break;
            case DEL: service.delete(); break;
            case ENTER: service.enter(); break;
            case SPACE: service.type(" "); break;
            case NUM: show(english ? NUMBERS_EN : NUMBERS); break;
            case SYM: show(english ? SYMBOLS_EN : SYMBOLS); break;
            case EMOJI: show(EMOJIS); break;
            case ABC: show(english ? ENGLISH : KURDISH); break;
            default:
                service.type(page == ENGLISH ? label(key.code) : key.code);
                shift = caps;
        }
        invalidate();
    }

    private void finishTouch() {
        Key key = down;
        String picked = popup != null ? popup[choice] : null;
        boolean wasHeld = held;
        release();
        preview = null;
        if (picked != null) service.type(picked);
        else if (key != null && !wasHeld) press(key);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (page == EMOJIS ? touchEmoji(e) : page == SEARCHING ? touchSearch(e) : touchStrip(e)) return true;
        int action = e.getActionMasked();
        int i = e.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                // Fast typing: finish the previous key before starting the next.
                if (down != null) finishTouch();
                pointer = e.getPointerId(i);
                down = keyAt(e.getX(i), e.getY(i));
                preview = page != EMOJIS && down != null && isCharacter(down.code) ? down : null;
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
                preview = null;
                release();
                break;
        }
        return true;
    }
}
