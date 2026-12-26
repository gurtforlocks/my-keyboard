package com.gurt.keyboard;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The app: a main list and one page for each group of settings. */
public class SetupActivity extends Activity {
    private static final int MAIN = 0, LAYOUT = 1, KEYBOARD = 2, GESTURES = 3, SPELLING = 4,
            EMOJIS = 5, CLIPBOARD = 6, SOUNDS = 7, OTHER = 8;
    private static final int TOP = 0xFF0B0E17, BASE = 0xFF050507, CARD = 0xFF262930,
            WHITE = 0xFFFFFFFF, GREY = 0xFF9598A1, BLUE = 0xFF0A84FF, RED = 0xFFFF453A;

    private SharedPreferences prefs;
    private FrameLayout holder;
    private LinearLayout body, card;
    private TextView status, dot;
    private int page = MAIN, mainScroll;
    private ScrollView scroll;

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("settings", 0);
        Window window = getWindow();
        window.setStatusBarColor(TOP);
        window.setNavigationBarColor(BASE);
        window.setBackgroundDrawable(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {TOP, BASE, BASE}));

        FrameLayout root = new FrameLayout(this);
        holder = new FrameLayout(this);
        root.addView(holder, new FrameLayout.LayoutParams(-1, -1));
        root.addView(tryOut());
        setContentView(root);
        if (state != null) page = state.getInt("page", MAIN);
        show(page);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("page", page);
    }

    /** The keyboard picker is a window over this one, so check again when it closes. */
    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) updateStatus();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (page == MAIN) super.onBackPressed();
        else open(MAIN);
    }

    /** The floating field for testing, always at the bottom. */
    private View tryOut() {
        EditText test = new EditText(this);
        test.setHint("⌨   Try out the keyboard");
        test.setHintTextColor(GREY);
        test.setTextColor(WHITE);
        test.setTextSize(16);
        test.setMaxLines(3);
        test.setBackground(rounded(0xF2202229, 28));
        test.setPadding(dp(24), dp(16), dp(24), dp(16));
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        at.setMargins(dp(20), 0, dp(20), dp(16));
        test.setLayoutParams(at);
        return test;
    }

    private void open(int next) {
        if (page == MAIN) mainScroll = scroll.getScrollY();
        boolean back = next == MAIN;
        show(next);
        scroll.setAlpha(0);
        scroll.setTranslationX(dp(back ? -40 : 40));
        scroll.animate().alpha(1).translationX(0).setDuration(220).start();
    }

    private void show(int next) {
        page = next;
        status = dot = null;
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(16), dp(14), dp(100));
        // Stops the test field from taking the cursor when a page opens.
        body.setFocusableInTouchMode(true);
        scroll.addView(body);
        holder.removeAllViews();
        holder.addView(scroll);
        build(next);
        body.requestFocus();
        if (next == MAIN) {
            int to = mainScroll;
            ScrollView view = scroll;
            view.post(() -> view.scrollTo(0, to));
        }
    }

    private void build(int which) {
        switch (which) {
            case MAIN: main(); break;
            case LAYOUT:
                title("Layout");
                card();
                info("English", "QWERTY");
                info("کوردی", "Central Kurdish");
                note("Tap the globe key, or hold the space bar, to switch between them.");
                break;
            case KEYBOARD:
                title("Keyboard");
                section("Size");
                card();
                slider("Keyboard height", "height", 80, 140, 1, 100, "%");
                section("Key behavior");
                card();
                toggle("Key press popups", "Shows a bubble above the key you press", "popups", true);
                slider("Long press delay", "delay", 200, 700, 10, 350, " ms");
                break;
            case GESTURES:
                title("Gestures");
                card();
                toggle("Hold space to switch", "Hold the space bar to change language", "holdSpace", true);
                toggle("Double space period", "Tap space twice to type a full stop", "period", false);
                break;
            case SPELLING:
                title("Spelling & Typing");
                section("Suggestions");
                card();
                toggle("Suggestions", "Show words in the bar above the keyboard", "suggest", true);
                toggle("Long-press for accents", "Hold a key for more letters and symbols", "accents", true);
                note("Suggestions come from word lists inside the app. What you type is never saved.");
                break;
            case EMOJIS:
                title("Emojis");
                section("Emoji history");
                card();
                toggle("Enable history", "Show recently used emojis in the emoji panel", "emojiHistory", true);
                action("Clear history", RED, () -> {
                    getSharedPreferences("recent", 0).edit().clear().apply();
                    toast("Emoji history cleared");
                });
                note("Hold a hand or person in the emoji panel to pick a skin tone.");
                break;
            case CLIPBOARD:
                title("Clipboard");
                section("Clipboard history");
                card();
                toggle("Enable clipboard history", "Keep copied text ready to paste", "clips", true);
                slider("Maximum items", "clipMax", 5, 30, 1, 15, "");
                action("Clear clipboard history", RED, () -> {
                    Clips.clear(this);
                    toast("Clipboard history cleared");
                });
                note("Open it with the clipboard button at the left of the top bar. It is held in memory "
                        + "only, so a restart empties it. Text marked as a password is left out.");
                break;
            case SOUNDS:
                title("Sounds & Haptics");
                card();
                toggle("Key press sound", "Play a click when you type", "sound", false);
                toggle("Vibration", "Uses your phone's touch feedback setting", "vibrate", true);
                break;
            default:
                title("Other Settings");
                card();
                action("Keyboard Settings", WHITE, this::enable);
                action("Switch Keyboard", WHITE, this::pick);
                section("App information");
                card();
                value("Version", versionName());
                value("Build", String.valueOf(versionCode()));
                value("Package name", getPackageName());
                note("This app has no internet permission, so nothing you type can leave your phone through it.");
        }
    }

    private void main() {
        text(body, "My Keyboard", 34, WHITE).setPadding(dp(6), dp(48), 0, 0);
        text(body, "Keyboard · Version " + versionName(), 14, GREY).setPadding(dp(6), 0, 0, dp(18));

        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(16), dp(18), dp(16), dp(18));
        box.setBackground(pressable(CARD, 30));
        dot = text(box, "●  ", 14, 0xFF34C759);
        status = text(box, "", 16, WHITE);
        box.setOnClickListener(v -> {
            if (!enabled()) enable();
            else if (!selected()) pick();
        });
        body.addView(box);
        updateStatus();

        section("Typing");
        card();
        link(Widgets.Icon.GLOBE, 0xFF2F8CFF, 0xFF0A5FF0, "Layout", "EN · کوردی", LAYOUT);
        link(Widgets.Icon.GEAR, 0xFF5AC8FA, 0xFF2E9BE6, "Keyboard", "", KEYBOARD);
        link(Widgets.Icon.WAVES, 0xFF2F8CFF, 0xFF0A5FF0, "Gestures", "", GESTURES);
        link(Widgets.Icon.LETTERS, 0xFFB0B2BA, 0xFF85878F, "Spelling & Typing", "", SPELLING);
        section("Personalise");
        card();
        link(Widgets.Icon.SMILE, 0xFFFFB02E, 0xFFF58A07, "Emojis", "", EMOJIS);
        link(Widgets.Icon.CLIP, 0xFFB0B2BA, 0xFF85878F, "Clipboard", "", CLIPBOARD);
        section("Input");
        card();
        link(Widgets.Icon.SOUND, 0xFFFF5470, 0xFFF0284A, "Sounds & Haptics", "", SOUNDS);
        section("Advanced");
        card();
        link(Widgets.Icon.DOTS, 0xFFB0B2BA, 0xFF85878F, "Other", "", OTHER);
    }

    // ---- Building blocks ----

    private void title(String name) {
        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(30);
        back.setTextColor(WHITE);
        back.setGravity(Gravity.CENTER);
        back.setIncludeFontPadding(false);
        back.setPadding(0, 0, dp(3), dp(5));
        back.setBackground(pressable(CARD, 23));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> open(MAIN));
        body.addView(back, new LinearLayout.LayoutParams(dp(46), dp(46)));
        text(body, name, 30, WHITE).setPadding(dp(6), dp(24), 0, dp(14));
    }

    private void section(String name) {
        TextView label = text(body, name.toUpperCase(java.util.Locale.ROOT), 13, GREY);
        label.setPadding(dp(18), dp(22), 0, dp(8));
        label.setLetterSpacing(.04f);
    }

    private void card() {
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(CARD, 24));
        card.setClipToOutline(true);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.topMargin = body.getChildCount() > 0 && !(body.getChildAt(body.getChildCount() - 1) instanceof TextView)
                ? dp(14) : 0;
        body.addView(card, at);
    }

    /** A new line in the card, with a thin divider above all but the first. */
    private LinearLayout row(int indent) {
        if (card.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(0x1FFFFFFF);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1) / 2));
            at.leftMargin = dp(indent);
            card.addView(line, at);
        }
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(13), dp(16), dp(13));
        row.setMinimumHeight(dp(56));
        card.addView(row);
        return row;
    }

    /** A name, with a smaller explanation under it, filling the free width. */
    private void names(LinearLayout row, String name, String about, int color) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        text(column, name, 16, color);
        if (about != null) text(column, about, 13, GREY);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void link(int icon, int top, int bottom, String name, String value, int to) {
        LinearLayout row = row(66);
        row.addView(new Widgets.Icon(this, icon, top, bottom));
        row.addView(new View(this), new LinearLayout.LayoutParams(dp(16), 1));
        names(row, name, null, WHITE);
        text(row, value, 15, GREY);
        text(row, "  ›", 22, GREY);
        clickable(row, () -> open(to));
    }

    private void toggle(String name, String about, String key, boolean start) {
        LinearLayout row = row(18);
        names(row, name, about, WHITE);
        Widgets.Toggle toggle = new Widgets.Toggle(this, prefs.getBoolean(key, start), on -> {
            prefs.edit().putBoolean(key, on).apply();
            // Turning history off also forgets what was kept.
            if (!on && key.equals("clips")) Clips.clear(this);
            if (!on && key.equals("emojiHistory")) getSharedPreferences("recent", 0).edit().clear().apply();
        });
        toggle.setContentDescription(name);
        row.addView(toggle);
        row.setOnClickListener(v -> toggle.performClick());
    }

    private void slider(String name, String key, int min, int max, int step, int start, String unit) {
        LinearLayout row = row(18);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(this);
        TextView label = text(head, name, 16, WHITE);
        label.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        TextView shown = text(head, prefs.getInt(key, start) + unit, 15, GREY);
        row.addView(head, new LinearLayout.LayoutParams(-1, -2));
        row.addView(new Widgets.Slider(this, min, max, step, prefs.getInt(key, start), value -> {
            shown.setText(value + unit);
            prefs.edit().putInt(key, value).apply();
        }), new LinearLayout.LayoutParams(-1, -2));
    }

    private void action(String name, int color, Runnable run) {
        LinearLayout row = row(18);
        names(row, name, null, color);
        clickable(row, run);
    }

    private void info(String name, String about) {
        names(row(18), name, about, WHITE);
    }

    private void value(String name, String value) {
        LinearLayout row = row(18);
        names(row, name, null, WHITE);
        text(row, value, 14, GREY);
    }

    private void note(String words) {
        text(body, words, 13, GREY).setPadding(dp(18), dp(8), dp(18), 0);
    }

    private TextView text(LinearLayout parent, String words, int size, int color) {
        TextView view = new TextView(this);
        view.setText(words);
        view.setTextSize(size);
        view.setTextColor(color);
        parent.addView(view);
        return view;
    }

    private void clickable(View row, Runnable run) {
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, new ColorDrawable(WHITE)));
        row.setOnClickListener(v -> run.run());
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private RippleDrawable pressable(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), rounded(color, radius), null);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String words) {
        android.widget.Toast.makeText(this, words, android.widget.Toast.LENGTH_SHORT).show();
    }

    // ---- The keyboard's state on this phone ----

    private InputMethodManager manager() {
        return (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    private boolean enabled() {
        for (InputMethodInfo method : manager().getEnabledInputMethodList()) {
            if (method.getPackageName().equals(getPackageName())) return true;
        }
        return false;
    }

    private boolean selected() {
        String current = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        return current != null && current.startsWith(getPackageName() + "/");
    }

    private void updateStatus() {
        if (status == null) return;
        boolean on = enabled(), using = on && selected();
        dot.setTextColor(using ? 0xFF34C759 : 0xFFFF9F0A);
        status.setText(using ? "Keyboard works successfully!"
                : on ? "Tap to switch to My Keyboard" : "Tap to turn on My Keyboard");
    }

    private void enable() {
        startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
    }

    private void pick() {
        manager().showInputMethodPicker();
    }

    private PackageInfo packageInfo() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException gone) {
            return null;
        }
    }

    private String versionName() {
        PackageInfo info = packageInfo();
        return info == null ? "" : info.versionName;
    }

    @SuppressWarnings("deprecation")
    private int versionCode() {
        PackageInfo info = packageInfo();
        return info == null ? 0 : info.versionCode;
    }
}
