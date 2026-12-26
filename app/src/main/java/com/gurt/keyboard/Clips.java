package com.gurt.keyboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.ArrayList;
import java.util.List;

/**
 * The last few things that were copied. They are held in memory only, so they
 * are gone when the phone restarts, and nothing is written to storage.
 * Passwords and text marked as sensitive are left out. The list is shared with
 * the settings screen, which runs in the same process.
 */
class Clips {
    private static final int LONGEST = 5000;

    private final KeyboardService service;
    private final ClipboardManager board;
    private final Runnable changed;
    private static final List<String> items = new ArrayList<>();
    private final ClipboardManager.OnPrimaryClipChangedListener listener = this::read;
    private static String cleared; // what was on the clipboard when the list was cleared

    Clips(KeyboardService service, Runnable changed) {
        this.service = service;
        this.changed = changed;
        board = (ClipboardManager) service.getSystemService(Context.CLIPBOARD_SERVICE);
        board.addPrimaryClipChangedListener(listener);
    }

    /** Newest first. */
    List<String> items() {
        return items;
    }

    /** Adds what is on the clipboard now, if it is plain text that may be kept. */
    void read() {
        SharedPreferences prefs = service.getSharedPreferences("settings", 0);
        if (!prefs.getBoolean("clips", true)) return;
        ClipData data = board.getPrimaryClip();
        if (data == null || data.getItemCount() == 0) return;
        ClipDescription about = data.getDescription();
        if (Build.VERSION.SDK_INT >= 24 && about != null && about.getExtras() != null
                && about.getExtras().getBoolean("android.content.extra.IS_SENSITIVE")) return;
        if (service.isInputViewShown() && service.isPrivate()) return;
        CharSequence value = data.getItemAt(0).getText();
        if (value == null || value.toString().trim().isEmpty() || value.length() > LONGEST) return;
        String text = value.toString();
        if (text.equals(cleared)) return;
        cleared = null;
        items.remove(text);
        items.add(0, text);
        int keep = prefs.getInt("clipMax", 15);
        while (items.size() > keep) items.remove(items.size() - 1);
        changed.run();
    }

    static void clear(Context context) {
        ClipboardManager board = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData data = board.getPrimaryClip();
        CharSequence value = data == null || data.getItemCount() == 0 ? null : data.getItemAt(0).getText();
        cleared = value == null ? null : value.toString();
        items.clear();
    }

    static int size() {
        return items.size();
    }

    void close() {
        board.removePrimaryClipChangedListener(listener);
    }
}
