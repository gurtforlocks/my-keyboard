package com.gurt.keyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Paint;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The Unicode emoji list packed into the app, plus the recently used ones. */
class EmojiData {
    private static final int MAX_RECENT = 28;
    // Order matches the icons in the bottom bar (after the clock).
    private static final String[] GROUPS = {"Smileys & Emotion", "Animals & Nature", "Food & Drink",
            "Activities", "Travel & Places", "Objects", "Symbols", "Flags"};

    /** Section 0 is "recently used", then one section for each group. */
    final List<List<String>> sections = new ArrayList<>();
    final Map<String, String[]> tones = new HashMap<>();
    private final List<String[]> names = new ArrayList<>(); // emoji, " english name"
    private final SharedPreferences store, settings;

    EmojiData(Context context) {
        store = context.getSharedPreferences("recent", 0);
        settings = context.getSharedPreferences("settings", 0);
        List<String> recent = new ArrayList<>();
        String saved = store.getString("emoji", "");
        if (!saved.isEmpty()) recent.addAll(Arrays.asList(saved.split(" ")));
        sections.add(recent);
        for (int i = 0; i < GROUPS.length; i++) sections.add(new ArrayList<>());

        Map<String, String> bases = new HashMap<>();
        Map<String, List<String>> variants = new HashMap<>();
        Paint paint = new Paint();
        int section = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                context.getAssets().open("emoji-test.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.startsWith("# group:")) {
                    String group = line.substring(8).trim();
                    if (group.equals("People & Body")) group = GROUPS[0];
                    section = Arrays.asList(GROUPS).indexOf(group) + 1;
                }
                int semi = line.indexOf(';');
                if (section == 0 || line.startsWith("#") || semi < 0
                        || !line.substring(semi + 1).trim().startsWith("fully-qualified")) continue;
                StringBuilder text = new StringBuilder(), plain = new StringBuilder();
                int tone = 0;
                boolean mixed = false;
                for (String hex : line.substring(0, semi).trim().split(" +")) {
                    int c = Integer.parseInt(hex, 16);
                    text.appendCodePoint(c);
                    if (c >= 0x1F3FB && c <= 0x1F3FF) {
                        mixed |= tone != 0 && tone != c;
                        tone = c;
                    } else if (c != 0xFE0F) {
                        plain.appendCodePoint(c);
                    }
                }
                String emoji = text.toString(), key = plain.toString();
                // Skip emojis this phone's font cannot draw.
                if (!paint.hasGlyph(emoji)) continue;
                if (tone == 0) {
                    bases.put(key, emoji);
                    sections.get(section).add(emoji);
                    String name = line.substring(line.indexOf('#') + 1).replaceFirst("^.*? E\\d+\\.\\d+ ", "");
                    names.add(new String[] {emoji, " " + name.toLowerCase(java.util.Locale.ROOT)
                            .replace('-', ' ').replace(":", "")});
                } else if (!mixed) {
                    List<String> list = variants.get(key);
                    if (list == null) variants.put(key, list = new ArrayList<>());
                    list.add(emoji);
                }
            }
        } catch (IOException ignored) {
        }
        for (Map.Entry<String, List<String>> v : variants.entrySet()) {
            String base = bases.get(v.getKey());
            if (base == null) continue;
            v.getValue().add(0, base);
            tones.put(base, v.getValue().toArray(new String[0]));
        }
    }

    List<String> recent() {
        return sections.get(0);
    }

    void used(String emoji) {
        if (!settings.getBoolean("emojiHistory", true)) return;
        List<String> latest = saved();
        latest.remove(emoji);
        latest.add(0, emoji);
        while (latest.size() > MAX_RECENT) latest.remove(latest.size() - 1);
        store.edit().putString("emoji", android.text.TextUtils.join(" ", latest)).apply();
    }

    /** Shows what has been used since the panel was last opened. */
    void refreshRecent() {
        recent().clear();
        recent().addAll(saved());
    }

    private List<String> saved() {
        String text = store.getString("emoji", "");
        List<String> list = new ArrayList<>();
        if (!text.isEmpty()) list.addAll(Arrays.asList(text.split(" ")));
        return list;
    }

    /** Emojis whose English name has words starting with each typed word. */
    List<String> search(String query) {
        List<String> found = new ArrayList<>();
        String[] words = query.trim().toLowerCase(java.util.Locale.ROOT).split(" +");
        if (words[0].isEmpty()) return found;
        for (String[] entry : names) {
            boolean all = true;
            for (String word : words) all &= entry[1].contains(" " + word);
            if (all) found.add(entry[0]);
        }
        return found;
    }
}
