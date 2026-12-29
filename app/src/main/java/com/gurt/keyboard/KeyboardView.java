package com.gurt.keyboard;

import android.content.SharedPreferences;
import android.animation.ValueAnimator;
import android.content.Context;
import android.media.AudioManager;
import android.graphics.Bitmap;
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
import android.view.VelocityTracker;
import android.view.animation.LinearInterpolator;
import android.view.View;
import android.widget.OverScroller;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Draws the keys and handles touches. Nothing that is typed is saved. */
class KeyboardView extends View {
    private static final String SHIFT = "SHIFT", DEL = "DEL", ENTER = "ENTER", SPACE = "SPACE",
            NUM = "123", ABC = "ABC", EMOJI = "EMOJI", SYM = "#+=",
            GLOBE = "GLOBE";

    private static final String[][] KURDISH = {
            {"ق", "و", "ە", "ر", "ت", "ی", "ئ", "ح", "ۆ", "پ"},
            {"ا", "س", "د", "ف", "گ", "ھ", "ژ", "ک", "ل"},
            {"ز", "خ", "ج", "چ", "ب", "ن", "م", DEL},
            {NUM, SPACE, ENTER}};
    private static final String[][] ENGLISH = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {SHIFT, "z", "x", "c", "v", "b", "n", "m", DEL},
            {NUM, SPACE, ENTER}};
    private static final String[][] NUMBERS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"-", "/", ":", "؛", "(", ")", "$", "&", "@", "\""},
            {SYM, ".", "،", "؟", "!", "'", DEL},
            {ABC, SPACE, ENTER}};
    private static final String[][] NUMBERS_EN = {
            NUMBERS[0],
            {"-", "/", ":", ";", "(", ")", "$", "&", "@", "\""},
            {SYM, ".", ",", "?", "!", "'", DEL},
            NUMBERS[3]};

    private static final String[][] SYMBOLS = {
            {"[", "]", "{", "}", "#", "%", "^", "*", "+", "="},
            {"_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•"},
            {NUM, ".", "،", "؟", "؛", "\u200C", DEL},
            {ABC, SPACE, ENTER}};
    private static final String[][] SYMBOLS_EN = {
            SYMBOLS[0], SYMBOLS[1], {NUM, ".", ",", "?", "!", "'", DEL}, SYMBOLS[3]};

    private static final String[][] EMOJIS = {{ABC, DEL}};
    private static final String[][] CLIPBOARD = {{ABC, DEL}};

    /** The full-height pages with a bar at the bottom. */
    private static boolean isPanel(String[][] p) {
        return p == EMOJIS || p == CLIPBOARD;
    }
    private static final String[][] SEARCHING = {ENGLISH[0], ENGLISH[1], ENGLISH[2], ENGLISH[3]};
    private static final String[][] SEARCH_NUMBERS = {NUMBERS_EN[0], NUMBERS_EN[1],
            {".", ",", "?", "!", "'", DEL}, {ABC, SPACE, ENTER}};

    private static boolean isSearch(String[][] p) {
        return p == SEARCHING || p == SEARCH_NUMBERS;
    }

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
                if (isSearch(page)) erase();
                else service.delete();
                held = true;
                postDelayed(this, 60);
            } else if (down.code.equals(SPACE) && !isSearch(page) && prefs.getBoolean("holdSpace", true)) {
                held = true;
                english = !english;
                shift = caps = false;
                show(english ? ENGLISH : KURDISH);
                updateSuggestions();
                buzz(HapticFeedbackConstants.LONG_PRESS);
            } else if (down.code.equals(ENTER) && !isSearch(page)) {
                held = true;
                buzz(HapticFeedbackConstants.LONG_PRESS);
                show(CLIPBOARD);
            } else if (MORE.containsKey(down.code) && !isSearch(page) && prefs.getBoolean("accents", true)) {
                openPopup();
            }
        }
    };

    /** Clear strip above the keys where the letter previews are drawn. */
    final float headroom;
    private static final int ROWS = 4;
    private static final float PITCH = 47.7f, BOTTOM = 46;
    private static final int BACKGROUND = 0xFF1F1F1F, KEY = 0xFF434343;
    private final SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener onPrefs;
    private EmojiData emoji;
    private volatile EmojiData preloaded;
    private final OverScroller scroller;
    private VelocityTracker velocity;
    private float scroll, startX, startY, startScroll;
    private boolean onPanel, dragging;
    private int touchedSection = -1, touchedIndex = -1;
    private Key preview;
    private long previewShown;
    private final Runnable hidePreview = () -> { preview = null; invalidate(); };
    private static final float STRIP = 40;
    private final Words englishWords, kurdishWords;
    private final Bigrams bigrams;
    private List<String> suggestions = new ArrayList<>();
    private String typed = "", lead = "";
    private static final ExecutorService search = Executors.newSingleThreadExecutor();
    private volatile int latest;
    private String lastAsked = "";
    private final String[] barWords = {"", "", ""}, oldWords = {"", "", ""};
    private long barChanged;
    private int pressedWord = -1;
    private boolean onStrip, caps;
    private long lastShift;
    private static final float RESULTS = 46;
    private String query = "";
    private List<String> results = new ArrayList<>();
    private float resultScroll, resultStartX, resultStartScroll;
    private boolean onSearch, resultDragged;

    KeyboardView(KeyboardService service) {
        super(service);
        this.service = service;
        dp = getResources().getDisplayMetrics().density;
        headroom = 24 * dp;
        scroller = new OverScroller(service);
        Runnable ready = () -> post(() -> {
            lastAsked = ""; // the list has just loaded, so look again
            updateSuggestions();
        });
        englishWords = new Words(service, "words-en.txt", false, ready);
        kurdishWords = new Words(service, "words-ckb.txt", true, ready);
        bigrams = new Bigrams(service, "bigrams-en.txt");
        new Thread(() -> preloaded = new EmojiData(service), "emoji").start();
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
        if (next == EMOJIS && emoji == null) emoji = preloaded != null ? preloaded : new EmojiData(getContext());
        preview = null;
        stopSlide();
        // Recent emojis only change when the panel is opened again.
        if (next == EMOJIS && page != EMOJIS && !isSearch(page)) emoji.refreshRecent();
        boolean open = isPanel(next) && !isPanel(page) && !isSearch(page);
        boolean close = isPanel(page) && !isPanel(next) && !isSearch(next);
        Bitmap from = (open || close) && getWidth() > 0 && isShown() ? snapshot(0) : null;
        scroll = 0;
        clipScroll = 0;
        clipRow = -1;
        onClips = false;
        scroller.forceFinished(true);
        page = next;
        requestLayout();
        layoutKeys();
        if (from != null) startSlide(from, open);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.round(headroom + STRIP * dp + extra()
                        + Math.min(MeasureSpec.getSize(widthSpec), 480 * dp) / 376f * (ROWS * PITCH + BOTTOM)
                        * prefs.getInt("height", 100) / 100f));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        layoutKeys();
    }

    private float extra() {
        return isSearch(page) ? RESULTS * dp : 0;
    }

    /** Fixed key width in reference units, or 0 to share the space that is left. */
    private float fixedWidth(String code, String[] row) {
        switch (code) {
            case SPACE: return 0;
            case ENTER: return 87;
            case NUM: case ABC: return row.length == 3 ? 87 : 43;
            case SHIFT: case SYM: return 43;
            case DEL: return page == KURDISH ? 56 : 43;
            default: return page == ENGLISH || page == SEARCHING ? 31 : 0;
        }
    }

    private void layoutKeys() {
        keys.clear();
        float u = getWidth() / 376f, gap = 6 * u, margin = 6 * u;
        float keyTop = headroom + STRIP * dp + extra();
        float pitch = isPanel(page) ? (getHeight() - headroom) / 4f
                : (getHeight() - keyTop) * PITCH / (ROWS * PITCH + BOTTOM);
        float first = isPanel(page) ? getHeight() - pitch : keyTop;
        float keyHeight = pitch * 38 / PITCH;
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
                if (isPanel(page)) {
                    float edge = i == 0 ? 0 : getWidth() - 56 * dp;
                    key.box.set(edge, getHeight() - BAR * dp, edge + 56 * dp, getHeight());
                }
                keys.add(key);
                x += width + gap;
            }
        }
        // Emoji and language buttons sit under the keys.
        if (!isPanel(page)) {
            Key smiley = new Key(EMOJI);
            smiley.box.set(14 * u, first + ROWS * pitch, 58 * u, getHeight());
            keys.add(smiley);
            Key globe = new Key(GLOBE);
            globe.box.set(getWidth() - 58 * u, first + ROWS * pitch, getWidth() - 14 * u, getHeight());
            keys.add(globe);
        }
    }

    private String label(String code) {
        switch (code) {
            case SHIFT: return "";
            case DEL: return "⌫";
            case ENTER: return "";
            case EMOJI: return "";
            case SPACE: return "";
            case ABC: return english ? "ABC" : "کورد";
            case "\u200C": return "ZWNJ";
            default: return shift && (page == ENGLISH || page == SEARCHING) ? code.toUpperCase(java.util.Locale.ROOT) : code;
        }
    }

    private void box(Canvas canvas, RectF r, int color) {
        paint.setColor(color);
        canvas.drawRoundRect(r, 6 * getWidth() / 376f, 6 * getWidth() / 376f, paint);
    }

    private void text(Canvas canvas, String s, float x, float y, float size, int color) {
        paint.setColor(color);
        paint.setTextSize(size * dp);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(s, x, y - (paint.ascent() + paint.descent()) / 2, paint);
    }

    // ---- Emoji panel slide ----

    private Bitmap behind;       // picture of the screen we are leaving
    private Bitmap incoming;     // picture of the screen we are going to
    private boolean opening;
    private float progress = 1;
    private ValueAnimator slide;

    // Reused between slides, so no large memory is allocated while animating.
    private final Bitmap[] buffers = new Bitmap[2];
    private final Runnable startAnimation = () -> { if (slide != null) slide.start(); };
    private final Runnable startNextFrame = () -> postOnAnimation(startAnimation);

    private Bitmap snapshot(int slot) {
        Bitmap picture = buffers[slot];
        if (picture == null || picture.getWidth() != getWidth() || picture.getHeight() != getHeight()) {
            picture = buffers[slot] = Bitmap.createBitmap(getWidth(), getHeight(), Bitmap.Config.ARGB_8888);
        } else {
            picture.eraseColor(0);
        }
        drawKeyboard(new Canvas(picture));
        // Hand it to the graphics chip before the first moving frame.
        picture.prepareToDraw();
        return picture;
    }

    private void startSlide(Bitmap from, boolean open) {
        behind = from;
        // Drawing one picture per frame keeps the slide smooth.
        incoming = snapshot(1);
        opening = open;
        progress = 0;
        slide = ValueAnimator.ofFloat(0, 1);
        slide.setDuration(400);
        // Progress is plain time; the movement is eased when drawing.
        slide.setInterpolator(new LinearInterpolator());
        slide.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            if (progress >= 1) behind = incoming = null;
            invalidate();
        });
        // Let one still frame draw first, so building the pictures does not eat into the motion.
        invalidate();
        postOnAnimation(startNextFrame);
    }

    private void stopSlide() {
        removeCallbacks(startNextFrame);
        removeCallbacks(startAnimation);
        if (slide != null) slide.cancel();
        behind = incoming = null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (behind == null) {
            drawKeyboard(canvas);
            return;
        }
        // Two cards: the keys sink back while the emoji panel slides over them.
        float distance = getHeight() - headroom;
        // Spring-like glide: quick start, long soft landing, no bounce.
        float moved = (1 - (1 + 9 * progress) * (float) Math.exp(-9 * progress)) / .99877f;
        canvas.save();
        canvas.clipRect(0, headroom, getWidth(), getHeight());
        paint.setColor(BACKGROUND);
        canvas.drawRoundRect(card(0), 20 * dp, 20 * dp, paint);
        if (opening) {
            drawBackCard(canvas, behind, moved);
            drawFrontCard(canvas, incoming, distance * .55f * (1 - moved), Math.min(1, moved * 1.5f), 1 - moved);
        } else {
            drawBackCard(canvas, incoming, 1 - moved);
            drawFrontCard(canvas, behind, distance * moved, 1 - moved * moved * moved, Math.min(1, moved * 6));
        }
        canvas.restore();
    }

    private RectF card(float offset) {
        return new RectF(0, headroom + offset, getWidth(), getHeight() + offset + 20 * dp);
    }

    /** The card underneath: depth 0 is flat, 1 is pushed back, smaller and darker. */
    private void drawBackCard(Canvas canvas, Bitmap picture, float depth) {
        canvas.save();
        canvas.translate(0, getHeight() * .035f * depth);
        float scale = 1 - .06f * depth;
        canvas.scale(scale, scale, getWidth() / 2f, getHeight());
        paint.setAlpha(255);
        paint.setFilterBitmap(true);
        canvas.drawBitmap(picture, 0, 0, paint);
        paint.setColor(0xFF000000);
        paint.setAlpha(Math.round(170 * depth));
        canvas.drawRoundRect(card(0), 20 * dp, 20 * dp, paint);
        paint.setAlpha(255);
        canvas.restore();
    }

    /** The card on top, with a shadow and a fine edge so it reads as a separate layer. */
    private void drawFrontCard(Canvas canvas, Bitmap picture, float offset, float alpha, float rim) {
        float top = headroom + offset;
        paint.setColor(0xFF000000);
        paint.setShader(new LinearGradient(0, top - 18 * dp, 0, top + 6 * dp,
                0x00000000, Math.round(140 * alpha) << 24, Shader.TileMode.CLAMP));
        canvas.drawRect(0, top - 18 * dp, getWidth(), top + 6 * dp, paint);
        paint.setShader(null);
        paint.setAlpha(Math.round(255 * alpha));
        paint.setFilterBitmap(true);
        canvas.drawBitmap(picture, 0, offset, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp);
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha(Math.round(36 * alpha * rim));
        canvas.drawRoundRect(card(offset + dp / 2), 20 * dp, 20 * dp, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
    }

    private void drawKeyboard(Canvas canvas) {
        paint.setTypeface(english ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD);
        if (page == EMOJIS) drawEmoji(canvas);
        else if (page == CLIPBOARD) drawClips(canvas);
        else {
            paint.setColor(BACKGROUND);
            canvas.drawRoundRect(new RectF(0, headroom, getWidth(), getHeight() + 20 * dp), 20 * dp, 20 * dp, paint);
            if (isSearch(page)) drawSearch(canvas);
            else drawStrip(canvas);
        }
        for (Key key : keys) {
            RectF r = key.box;
            if (isPanel(page)) {
                text(canvas, key.code.equals(DEL) ? "⌫" : label(key.code), r.centerX(), r.centerY(),
                        key.code.equals(DEL) ? 22 : 14, 0xFFFFFFFF);
                continue;
            }
            boolean pressed = key == down || key == preview;
            if (key.code.equals(EMOJI) || key.code.equals(GLOBE)) {
                // Position and size follow the bar, so they grow with the height setting.
                float middle = r.top + r.height() * .52f, radius = r.height() * .27f;
                if (key.code.equals(EMOJI)) drawSmiley(canvas, r.centerX(), middle, radius, BACKGROUND);
                else drawGlobe(canvas, r.centerX(), middle, radius, pressed);
                continue;
            }
            box(canvas, r, pressed ? 0xFF6E6E6E : KEY);
            String s = label(key.code);
            float unit = Math.min(getWidth(), 480 * dp) / 376f / dp;
            text(canvas, s, r.centerX(), r.centerY(), (s.length() > 2 ? 15 : 21) * unit, 0xFFFFFFFF);
            if (key.code.equals(SHIFT)) drawShift(canvas, r.centerX(), r.centerY());
            if (key.code.equals(ENTER)) drawReturn(canvas, r.centerX(), r.centerY());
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

    private static final float CANCEL = 82, RESULT = 48;

    private void search(String next) {
        query = next;
        results = query.trim().isEmpty() ? new ArrayList<>(emoji.recent()) : emoji.search(query);
        resultScroll = 0;
        invalidate();
    }

    private void erase() {
        if (!query.isEmpty()) search(query.substring(0, query.length() - 1));
    }

    private void drawSearch(Canvas canvas) {
        RectF pill = new RectF(10 * dp, headroom + 4 * dp, getWidth() - CANCEL * dp, headroom + STRIP * dp - 2 * dp);
        paint.setColor(KEY);
        canvas.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, paint);
        drawSearchIcon(canvas, pill.left + 19 * dp, pill.centerY());
        float middle = pill.centerY();
        paint.setTextSize(16 * dp);
        paint.setTextAlign(Paint.Align.LEFT);
        float baseline = middle - (paint.ascent() + paint.descent()) / 2, start = pill.left + 36 * dp;
        paint.setColor(query.isEmpty() ? 0xFF9A979C : 0xFFFFFFFF);
        canvas.drawText(query.isEmpty() ? "Search Emoji" : query, start, baseline, paint);
        float cursor = start + paint.measureText(query);
        paint.setColor(0xFF0A84FF);
        canvas.drawRect(cursor, middle - 10 * dp, cursor + 2 * dp, middle + 10 * dp, paint);
        text(canvas, "Cancel", getWidth() - CANCEL * dp / 2, middle, 15, 0xFFFFFFFF);

        float row = headroom + (STRIP + RESULTS / 2) * dp;
        if (results.isEmpty() && !query.trim().isEmpty()) {
            text(canvas, "No emoji found", getWidth() / 2f, row, 14, 0xFF9A979C);
        }
        for (int i = Math.max(0, (int) (resultScroll / (RESULT * dp))); i < results.size(); i++) {
            float x = (i + .5f) * RESULT * dp - resultScroll;
            if (x > getWidth() + RESULT * dp) break;
            text(canvas, results.get(i), x, row, 27, 0xFFFFFFFF);
        }
    }

    private boolean touchSearch(MotionEvent e) {
        int action = e.getActionMasked();
        float top = headroom + STRIP * dp;
        if (action == MotionEvent.ACTION_DOWN) {
            onSearch = e.getY() >= headroom && e.getY() < top + RESULTS * dp;
            if (!onSearch) return false;
            resultStartX = e.getX();
            startY = e.getY();
            resultStartScroll = resultScroll;
            resultDragged = false;
            return true;
        }
        if (!onSearch) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            if (startY >= top && Math.abs(e.getX() - resultStartX) > 8 * dp) resultDragged = true;
            if (resultDragged) {
                float max = Math.max(0, results.size() * RESULT * dp - getWidth());
                resultScroll = Math.max(0, Math.min(max, resultStartScroll - (e.getX() - resultStartX)));
                invalidate();
            }
        } else if (action == MotionEvent.ACTION_UP) {
            onSearch = false;
            if (startY < top) {
                if (e.getX() > getWidth() - CANCEL * dp) show(EMOJIS);
            } else if (!resultDragged) {
                int i = (int) ((e.getX() + resultScroll) / (RESULT * dp));
                if (i < results.size()) typeEmoji(results.get(i));
            }
        } else if (action == MotionEvent.ACTION_CANCEL) {
            onSearch = false;
        }
        return true;
    }

    // ---- Clipboard panel ----

    private static final float HEAD = 40, ROW = 48;
    private float clipScroll, clipStartScroll, clipStartY;
    private int clipRow = -1;
    private boolean onClips, clipDragged;

    private float clipTop() { return headroom + HEAD * dp; }
    private float clipBottom() { return getHeight() - BAR * dp; }

    private void drawClips(Canvas canvas) {
        paint.setColor(BACKGROUND);
        canvas.drawRoundRect(new RectF(0, headroom, getWidth(), getHeight() + 20 * dp), 20 * dp, 20 * dp, paint);
        float head = headroom + HEAD * dp / 2 + 2 * dp;
        text(canvas, "Clipboard", getWidth() / 2f, head, 16, 0xFFFFFFFF);
        List<String> clips = service.clips.items();
        if (clips.isEmpty()) {
            text(canvas, "Copy some text and it shows up here",
                    getWidth() / 2f, (clipTop() + clipBottom()) / 2, 14, 0xFF9A979C);
            return;
        }
        text(canvas, "Clear", getWidth() - 36 * dp, head, 15, 0xFF0A84FF);
        canvas.save();
        canvas.clipRect(0, clipTop(), getWidth(), clipBottom());
        for (int i = 0; i < clips.size(); i++) {
            float top = clipTop() + i * ROW * dp - clipScroll;
            box(canvas, new RectF(10 * dp, top + 3 * dp, getWidth() - 10 * dp, top + (ROW - 3) * dp),
                    i == clipRow ? 0xFF6E6E6E : KEY);
            // One line for each, cut off with dots when it is long.
            String line = clips.get(i).substring(0, Math.min(200, clips.get(i).length()))
                    .replace('\n', ' ').trim();
            paint.setTextSize(15 * dp);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setColor(0xFFFFFFFF);
            float room = getWidth() - 44 * dp;
            if (paint.measureText(line) > room) {
                line = line.substring(0, paint.breakText(line, true, room - paint.measureText("…"), null)) + "…";
            }
            canvas.drawText(line, 22 * dp, top + ROW * dp / 2 - (paint.ascent() + paint.descent()) / 2, paint);
        }
        canvas.restore();
    }

    private boolean touchClips(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            onClips = e.getY() >= headroom && e.getY() < clipBottom();
            if (!onClips) return false;
            clipStartY = e.getY();
            clipStartScroll = clipScroll;
            clipDragged = false;
            int row = (int) ((e.getY() - clipTop() + clipScroll) / (ROW * dp));
            clipRow = e.getY() >= clipTop() && row < service.clips.items().size() ? row : -1;
            invalidate();
            return true;
        }
        if (!onClips) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            if (Math.abs(e.getY() - clipStartY) > 8 * dp) {
                clipDragged = true;
                clipRow = -1;
            }
            if (clipDragged) {
                float max = Math.max(0, service.clips.items().size() * ROW * dp - (clipBottom() - clipTop()));
                clipScroll = Math.max(0, Math.min(max, clipStartScroll - (e.getY() - clipStartY)));
                invalidate();
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean tap = action == MotionEvent.ACTION_UP && !clipDragged;
            List<String> clips = service.clips.items();
            if (tap && clipStartY < clipTop() && e.getX() > getWidth() - 72 * dp) {
                Clips.clear(getContext());
                clipScroll = 0;
            } else if (tap && clipRow >= 0 && clipRow < clips.size()) {
                service.paste(clips.get(clipRow));
                buzz(HapticFeedbackConstants.KEYBOARD_TAP);
                show(english ? ENGLISH : KURDISH);
                updateSuggestions();
            }
            clipRow = -1;
            onClips = false;
            invalidate();
        }
        return true;
    }

    // ---- Suggestion strip ----

    /**
     * Reads the word at the cursor and builds the strip. The word lists are
     * searched on another thread, so typing never waits for them.
     */
    void updateSuggestions() {
        if (service == null) return;
        final String word = service.wordBeforeCursor();
        final boolean on = prefs.getBoolean("suggest", true);
        final String previous = !on ? ""
                : word.isEmpty() ? service.previousWord() : service.wordBefore(word);
        // Each key press reports twice; search only once.
        String asked = on + " " + word + " " + previous;
        if (asked.equals(lastAsked)) return;
        lastAsked = asked;
        final int number = ++latest;
        search.execute(() -> {
            if (number != latest) return; // a newer key is already waiting
            List<String> found = on ? suggest(word, previous) : new ArrayList<>();
            post(() -> {
                if (number != latest) return;
                typed = on ? word : "";
                lead = !on ? "" : word.isEmpty() ? previous : word;
                suggestions = found;
                invalidate();
            });
        });
    }

    private List<String> suggest(String word, String previous) {
        List<String> next = new ArrayList<>();
        if (word.isEmpty()) {
            // After a space, offer what often comes next.
            if (!previous.isEmpty() && previous.charAt(0) < 0x250) {
                for (String other : bigrams.after(previous, 2)) next.add(other.equals("i") ? "I" : other);
            }
        } else if (word.charAt(0) < 0x250) {
            List<String> likely = previous.isEmpty() ? new ArrayList<>() : bigrams.after(previous, 4);
            boolean first = Character.isUpperCase(word.charAt(0));
            boolean all = word.length() > 1 && word.equals(word.toUpperCase(Locale.ROOT));
            for (String other : englishWords.english(word, likely, 2)) {
                if (all) other = other.toUpperCase(Locale.ROOT);
                else if (first) other = capital(other);
                if (!other.equals(word) && !next.contains(other)) next.add(other);
            }
        } else {
            next.addAll(kurdishWords.startingWith(word, 2));
        }
        return next;
    }

    private static String capital(String word) {
        return Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }

    /** What the strip shows: the word in hand, then up to two more. */
    private List<String> choices() {
        List<String> list = new ArrayList<>();
        if (lead.isEmpty()) return list;
        list.add(lead);
        for (int i = 0; i < suggestions.size() && list.size() < 3; i++) list.add(suggestions.get(i));
        return list;
    }

    private static final int WORD = 0xFFC9C9CC, FADE = 140;

    private void drawStrip(Canvas canvas) {
        List<String> list = choices();
        float cell = getWidth() / 3f, middle = headroom + STRIP * dp / 2;
        if (pressedWord >= 0 && pressedWord < list.size()) {
            box(canvas, new RectF(pressedWord * cell + 4 * dp, headroom + 4 * dp,
                    (pressedWord + 1) * cell - 4 * dp, headroom + STRIP * dp - 2 * dp), KEY);
        }
        paint.setColor(0x14FFFFFF);
        for (int i = 1; i < 3; i++) {
            canvas.drawRect(i * cell, middle - 10 * dp, i * cell + dp, middle + 10 * dp, paint);
        }
        long now = android.os.SystemClock.uptimeMillis();
        for (int i = 0; i < 3; i++) {
            String word = i < list.size() ? list.get(i) : "";
            if (i == 0 && !word.isEmpty()) word = "\"" + word + "\"";
            if (!word.equals(barWords[i])) {
                oldWords[i] = barWords[i];
                barWords[i] = word;
                barChanged = now;
            }
        }
        // Words that change melt into the new ones.
        float fade = Math.min(1, (now - barChanged) / (float) FADE);
        for (int i = 0; i < 3; i++) {
            if (fade < 1 && !oldWords[i].equals(barWords[i])) {
                barWord(canvas, oldWords[i], (i + .5f) * cell, middle, cell, 1 - fade);
                barWord(canvas, barWords[i], (i + .5f) * cell, middle, cell, fade);
            } else {
                barWord(canvas, barWords[i], (i + .5f) * cell, middle, cell, 1);
            }
        }
        if (fade < 1) postInvalidateOnAnimation();
        else System.arraycopy(barWords, 0, oldWords, 0, 3);
    }

    private void barWord(Canvas canvas, String word, float x, float y, float cell, float alpha) {
        if (word.isEmpty()) return;
        float size = 16;
        paint.setTextSize(size * dp);
        float width = paint.measureText(word);
        if (width > cell - 12 * dp) size *= (cell - 12 * dp) / width;
        text(canvas, word, x, y, size, Math.round(255 * alpha) << 24 | (WORD & 0xFFFFFF));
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
            if (action == MotionEvent.ACTION_UP && pressedWord >= 0 && pressedWord < list.size()) {
                String pick = list.get(pressedWord);
                // After a space the left word is already in the text.
                if (!typed.isEmpty()) service.replaceWord(typed, pick);
                else if (pressedWord > 0) service.type(pick + " ");
            }
            pressedWord = -1;
            onStrip = false;
            invalidate();
        }
        return true;
    }

    private void drawReturn(Canvas canvas, float x, float y) {
        float u = dp;
        Path p = new Path();
        p.moveTo(x + u, y - 7 * u);
        p.lineTo(x + 8 * u, y - 7 * u);
        p.lineTo(x + 8 * u, y + 2 * u);
        p.lineTo(x - 8 * u, y + 2 * u);
        p.moveTo(x - 4 * u, y - 2.5f * u);
        p.lineTo(x - 8.5f * u, y + 2 * u);
        p.lineTo(x - 4 * u, y + 6.5f * u);
        paint.setColor(0xFFFFFFFF);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f * u);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(p, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private void drawGlobe(Canvas canvas, float x, float y, float r, boolean pressed) {
        paint.setColor(pressed ? 0xFF8A8A8A : 0xFFFFFFFF);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * .15f);
        canvas.drawCircle(x, y, r, paint);
        canvas.drawOval(new RectF(x - r * .46f, y - r, x + r * .46f, y + r), paint);
        canvas.drawLine(x - r, y, x + r, y, paint);
        canvas.drawLine(x - r * .85f, y - r * .52f, x + r * .85f, y - r * .52f, paint);
        canvas.drawLine(x - r * .85f, y + r * .52f, x + r * .85f, y + r * .52f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void switchLanguage() {
        english = !english;
        shift = caps = false;
        show(english ? ENGLISH : KURDISH);
        updateSuggestions();
    }

    /** White grinning face with the eyes and mouth cut out in the key colour. */
    private void drawSmiley(Canvas canvas, float x, float y, float r, int backColor) {
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(x, y, r, paint);
        paint.setColor(backColor);
        canvas.drawCircle(x - r * .34f, y - r * .28f, r * .14f, paint);
        canvas.drawCircle(x + r * .34f, y - r * .28f, r * .14f, paint);
        RectF mouth = new RectF(x - r * .62f, y - r * .52f, x + r * .62f, y + r * .68f);
        canvas.drawArc(mouth, 10, 160, false, paint);
        paint.setColor(0xFFFFFFFF);
        canvas.drawRect(x - r * .48f, y + r * .2f, x + r * .48f, y + r * .32f, paint);
    }

    /** The enlarged letter: a rounded tile floating just above the pressed key. */
    private void drawPreview(Canvas canvas, Key key) {
        RectF r = key.box;
        float w = r.width() * 1.77f, h = r.height() * 1.5f;
        float left = Math.max(dp, Math.min(r.centerX() - w / 2, getWidth() - w - dp));
        float bottom = r.top - .1f * r.height();
        float top = Math.max(0, bottom - h);
        float round = w * .26f;
        paint.setColor(0x55000000);
        canvas.drawRoundRect(new RectF(left, top + 2 * dp, left + w, bottom + 2 * dp), round, round, paint);
        paint.setColor(0xFF4A4A4A);
        canvas.drawRoundRect(new RectF(left, top, left + w, bottom), round, round, paint);
        text(canvas, label(key.code), left + w / 2, (top + bottom) / 2, 32, 0xFFFFFFFF);
    }

    // ---- Emoji page: search pill, one long grid, icon bar ----

    private static final float PILL = 46, BAR = 42, GAP = .5f;

    private float gridTop() { return headroom + PILL * dp; }
    private float gridBottom() { return getHeight() - BAR * dp; }
    private float cellW() { return getWidth() / 7.6f; }
    private float cellH() { return (gridBottom() - gridTop()) / ROWS; }

    private float sectionWidth(int section) {
        int columns = (emoji.sections.get(section).size() + ROWS - 1) / ROWS;
        return columns == 0 ? 0 : (columns + GAP) * cellW();
    }

    private float sectionStart(int section) {
        float x = 0;
        for (int i = 0; i < section; i++) x += sectionWidth(i);
        return x;
    }

    private float maxScroll() {
        return Math.max(0, sectionStart(emoji.sections.size()) - getWidth());
    }

    private void drawSearchIcon(Canvas canvas, float x, float y) {
        paint.setColor(0xFF9A979C);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * dp);
        canvas.drawCircle(x - dp, y - dp, 6 * dp, paint);
        canvas.drawLine(x + 3.5f * dp, y + 3.5f * dp, x + 8 * dp, y + 8 * dp, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawEmoji(Canvas canvas) {
        // Frosted-glass look: see-through dark tint.
        RectF all = new RectF(0, headroom, getWidth(), getHeight() + 20 * dp);
        paint.setColor(BACKGROUND);
        canvas.drawRoundRect(all, 20 * dp, 20 * dp, paint);

        RectF pill = new RectF(10 * dp, headroom + 7 * dp, getWidth() - 10 * dp, headroom + 41 * dp);
        paint.setColor(0x2EFFFFFF);
        canvas.drawRoundRect(pill, 17 * dp, 17 * dp, paint);
        drawSearchIcon(canvas, pill.left + 20 * dp, pill.centerY());
        paint.setTextSize(16 * dp);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(0xFF9A979C);
        canvas.drawText("Search Emoji", pill.left + 38 * dp, pill.centerY() - (paint.ascent() + paint.descent()) / 2, paint);

        float cellW = cellW(), cellH = cellH();
        float size = Math.min(getWidth() * .075f, cellH * .76f) / dp;
        canvas.save();
        canvas.clipRect(0, gridTop(), getWidth(), gridBottom());
        float x = GAP * cellW / 2 - scroll;
        for (int n = 0; n < emoji.sections.size(); n++) {
            List<String> list = emoji.sections.get(n);
            float width = sectionWidth(n);
            if (x + width > 0 && x < getWidth()) {
                int first = Math.max(0, (int) (-x / cellW)) * ROWS;
                for (int i = first; i < list.size(); i++) {
                    float left = x + (i / ROWS) * cellW;
                    if (left > getWidth()) break;
                    text(canvas, list.get(i), left + cellW / 2, gridTop() + (i % ROWS + .5f) * cellH, size, 0xFFFFFFFF);
                }
            }
            x += width;
        }
        canvas.restore();

        int current = 0;
        for (int n = 0; n < emoji.sections.size(); n++) {
            if (sectionWidth(n) > 0 && scroll + getWidth() / 3f >= sectionStart(n)) current = n;
        }
        if (scroll < cellW && !emoji.recent().isEmpty()) current = 0;
        float tab = (getWidth() - 112 * dp) / emoji.sections.size();
        for (int i = 0; i < emoji.sections.size(); i++) {
            float cx = 56 * dp + (i + .5f) * tab, cy = getHeight() - BAR * dp / 2;
            if (i == current) {
                paint.setColor(0x38FFFFFF);
                canvas.drawCircle(cx, cy, Math.min(15 * dp, tab / 2 + 2 * dp), paint);
            }
            drawIcon(canvas, i, cx, cy, i == current ? 0xFFFFFFFF : 0xFF9A979C);
        }
    }

    /** Thin line icons: clock, face, animal, apple, ball, car, bulb, heart, flag. */
    private void drawIcon(Canvas canvas, int icon, float x, float y, int color) {
        float u = dp;
        Path p = new Path();
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f * u);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        switch (icon) {
            case 0:
                p.addCircle(x, y, 8 * u, Path.Direction.CW);
                p.moveTo(x, y - 4.5f * u); p.lineTo(x, y); p.lineTo(x - 3.5f * u, y);
                break;
            case 1:
                p.addCircle(x, y, 8 * u, Path.Direction.CW);
                p.addCircle(x - 3 * u, y - 2 * u, .5f * u, Path.Direction.CW);
                p.addCircle(x + 3 * u, y - 2 * u, .5f * u, Path.Direction.CW);
                p.moveTo(x - 4 * u, y + 2 * u); p.quadTo(x, y + 6.5f * u, x + 4 * u, y + 2 * u);
                break;
            case 2:
                p.addCircle(x, y + u, 6.5f * u, Path.Direction.CW);
                p.addCircle(x - 5.5f * u, y - 5 * u, 2.6f * u, Path.Direction.CW);
                p.addCircle(x + 5.5f * u, y - 5 * u, 2.6f * u, Path.Direction.CW);
                p.addCircle(x - 2.2f * u, y, .5f * u, Path.Direction.CW);
                p.addCircle(x + 2.2f * u, y, .5f * u, Path.Direction.CW);
                break;
            case 3:
                p.moveTo(x, y - 4 * u);
                p.cubicTo(x - 10 * u, y - 8 * u, x - 9 * u, y + 11 * u, x, y + 7 * u);
                p.cubicTo(x + 9 * u, y + 11 * u, x + 10 * u, y - 8 * u, x, y - 4 * u);
                p.quadTo(x, y - 7 * u, x + 3 * u, y - 8.5f * u);
                break;
            case 4:
                p.addCircle(x, y, 8 * u, Path.Direction.CW);
                p.addCircle(x, y, 3 * u, Path.Direction.CW);
                for (int i = 0; i < 5; i++) {
                    double a = Math.PI * 2 * i / 5 - Math.PI / 2;
                    float c = (float) Math.cos(a), d = (float) Math.sin(a);
                    p.moveTo(x + 3 * u * c, y + 3 * u * d); p.lineTo(x + 8 * u * c, y + 8 * u * d);
                }
                break;
            case 5:
                p.addRoundRect(new RectF(x - 8.5f * u, y - u, x + 8.5f * u, y + 5 * u), 2 * u, 2 * u, Path.Direction.CW);
                p.moveTo(x - 6 * u, y - u); p.lineTo(x - 3.5f * u, y - 6 * u);
                p.lineTo(x + 3.5f * u, y - 6 * u); p.lineTo(x + 6 * u, y - u);
                p.moveTo(x - 5.5f * u, y + 5 * u); p.lineTo(x - 5.5f * u, y + 7.5f * u);
                p.moveTo(x + 5.5f * u, y + 5 * u); p.lineTo(x + 5.5f * u, y + 7.5f * u);
                break;
            case 6:
                p.addCircle(x, y - 2.5f * u, 5.5f * u, Path.Direction.CW);
                p.moveTo(x - 2.5f * u, y + 3 * u); p.lineTo(x - 2.5f * u, y + 6 * u);
                p.lineTo(x + 2.5f * u, y + 6 * u); p.lineTo(x + 2.5f * u, y + 3 * u);
                p.moveTo(x - 1.5f * u, y + 8.5f * u); p.lineTo(x + 1.5f * u, y + 8.5f * u);
                break;
            case 7:
                p.moveTo(x, y + 7.5f * u);
                p.cubicTo(x - 14 * u, y - 2 * u, x - 4 * u, y - 12 * u, x, y - 3.5f * u);
                p.cubicTo(x + 4 * u, y - 12 * u, x + 14 * u, y - 2 * u, x, y + 7.5f * u);
                break;
            default:
                p.moveTo(x - 6 * u, y + 9 * u); p.lineTo(x - 6 * u, y - 7 * u);
                p.cubicTo(x - 2 * u, y - 10 * u, x + 2 * u, y - 4 * u, x + 7 * u, y - 7 * u);
                p.lineTo(x + 7 * u, y + 2 * u);
                p.cubicTo(x + 2 * u, y + 5 * u, x - 2 * u, y - u, x - 6 * u, y + 2 * u);
        }
        canvas.drawPath(p, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    @Override
    public void computeScroll() {
        if (page == EMOJIS && scroller.computeScrollOffset()) {
            scroll = scroller.getCurrX();
            invalidate();
        }
    }

    /** Finds the emoji under the finger and remembers it. */
    private void pickCell(float x, float y) {
        touchedSection = touchedIndex = -1;
        float left = GAP * cellW() / 2 - scroll;
        for (int n = 0; n < emoji.sections.size(); n++) {
            float width = sectionWidth(n);
            if (x >= left && x < left + width) {
                int column = (int) ((x - left) / cellW());
                int row = Math.max(0, Math.min(ROWS - 1, (int) ((y - gridTop()) / cellH())));
                int i = column * ROWS + row;
                if (i < emoji.sections.get(n).size()) {
                    touchedSection = n;
                    touchedIndex = i;
                }
                return;
            }
            left += width;
        }
    }

    private void typeEmoji(String picked) {
        service.type(picked);
        // Not remembered in password or incognito fields. The grid updates next time it opens.
        if (!service.isPrivate()) {
            emoji.used(picked);
        }
        invalidate();
    }

    private final Runnable emojiHold = this::showTones;

    private void showTones() {
        if (touchedIndex < 0 || dragging) return;
        String[] tones = emoji.tones.get(emoji.sections.get(touchedSection).get(touchedIndex));
        if (tones == null) return;
        popup = tones;
        choice = 0;
        float width = Math.min(getWidth(), popup.length * 44 * dp), height = 48 * dp;
        float left = Math.max(0, Math.min(startX - width / 2, getWidth() - width));
        float top = Math.max(headroom, startY - height - 16 * dp);
        popupBox.set(left, top, left + width, top + height);
        buzz(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }

    /** Returns true if the touch belongs to the search pill, grid or category icons. */
    private boolean touchEmoji(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            boolean bar = y >= gridBottom();
            onPanel = y >= headroom && !(bar && (x < 56 * dp || x > getWidth() - 56 * dp));
            if (!onPanel) return false;
            scroller.forceFinished(true);
            velocity = VelocityTracker.obtain();
            velocity.addMovement(e);
            startX = x;
            startY = y;
            startScroll = scroll;
            dragging = false;
            touchedIndex = -1;
            if (y >= gridTop() && !bar) {
                pickCell(x, y);
                postDelayed(emojiHold, 400);
            }
            return true;
        }
        if (!onPanel) return false;
        velocity.addMovement(e);
        if (action == MotionEvent.ACTION_MOVE) {
            if (popup != null) {
                float cell = popupBox.width() / popup.length;
                choice = Math.max(0, Math.min(popup.length - 1, (int) ((x - popupBox.left) / cell)));
            } else {
                if (Math.abs(x - startX) > 8 * dp && startY >= gridTop() && startY < gridBottom()) {
                    dragging = true;
                    removeCallbacks(emojiHold);
                }
                if (dragging) scroll = Math.max(0, Math.min(maxScroll(), startScroll - (x - startX)));
            }
            invalidate();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(emojiHold);
            onPanel = false;
            boolean up = action == MotionEvent.ACTION_UP;
            if (popup != null) {
                if (up) typeEmoji(popup[choice]);
                popup = null;
            } else if (dragging) {
                velocity.computeCurrentVelocity(1000);
                scroller.fling((int) scroll, 0, (int) -velocity.getXVelocity(), 0, 0, (int) maxScroll(), 0, 0);
            } else if (up && startY < gridTop()) {
                show(SEARCHING);
                search("");
            } else if (up && startY >= gridBottom()) {
                float tab = (getWidth() - 112 * dp) / emoji.sections.size();
                int n = Math.max(0, Math.min(emoji.sections.size() - 1, (int) ((x - 56 * dp) / tab)));
                scroll = Math.min(maxScroll(), sectionStart(n));
            } else if (up && touchedIndex >= 0) {
                typeEmoji(emoji.sections.get(touchedSection).get(touchedIndex));
            }
            velocity.recycle();
            touchedIndex = -1;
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
        buzz(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }

    private static boolean isCharacter(String code) {
        switch (code) {
            case SHIFT: case DEL: case ENTER: case SPACE: case NUM: case ABC: case EMOJI: case SYM: case GLOBE:
            case "\u200C": return false;
            default: return true;
        }
    }

    private Key keyAt(float x, float y) {
        if (!isPanel(page)) {
            Key smiley = keys.get(keys.size() - 2), globe = keys.get(keys.size() - 1);
            if (y > smiley.box.top + 6 * dp) {
                if (x < smiley.box.right + 10 * dp) return smiley;
                return x > globe.box.left - 10 * dp ? globe : null;
            }
        }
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

    private void buzz(int kind) {
        if (prefs.getBoolean("vibrate", true)) performHapticFeedback(kind);
    }

    private void click(String code) {
        if (!prefs.getBoolean("sound", false)) return;
        AudioManager audio = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        int sound = code.equals(DEL) ? AudioManager.FX_KEYPRESS_DELETE
                : code.equals(SPACE) ? AudioManager.FX_KEYPRESS_SPACEBAR
                : code.equals(ENTER) ? AudioManager.FX_KEYPRESS_RETURN
                : AudioManager.FX_KEYPRESS_STANDARD;
        audio.playSoundEffect(sound, .5f);
    }

    private void press(Key key) {
        if (isSearch(page)) {
            switch (key.code) {
                case EMOJI: case ENTER: show(EMOJIS); break;
                case GLOBE: switchLanguage(); break;
                case NUM: show(SEARCH_NUMBERS); break;
                case ABC: show(SEARCHING); break;
                case SHIFT: shift = !shift; invalidate(); break;
                case DEL: erase(); break;
                case SPACE: search(query + " "); break;
                default:
                    shift = false;
                    search(query + key.code);
            }
            return;
        }
        switch (key.code) {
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
            case SPACE: service.space(); break;
            case GLOBE: switchLanguage(); break;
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
        postDelayed(hidePreview, Math.max(0, previewShown + 60 - android.os.SystemClock.uptimeMillis()));
        if (picked != null) service.type(picked);
        else if (key != null && !wasHeld) press(key);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (page == EMOJIS ? touchEmoji(e) : page == CLIPBOARD ? touchClips(e)
                : isSearch(page) ? touchSearch(e) : touchStrip(e)) return true;
        int action = e.getActionMasked();
        int i = e.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                // Fast typing: finish the previous key before starting the next.
                if (down != null) finishTouch();
                pointer = e.getPointerId(i);
                down = keyAt(e.getX(i), e.getY(i));
                removeCallbacks(hidePreview);
                preview = !isPanel(page) && down != null && isCharacter(down.code)
                        && prefs.getBoolean("popups", true) ? down : null;
                previewShown = android.os.SystemClock.uptimeMillis();
                if (down != null) postDelayed(longPress, prefs.getInt("delay", 350));
                if (down != null) click(down.code);
                buzz(HapticFeedbackConstants.KEYBOARD_TAP);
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
