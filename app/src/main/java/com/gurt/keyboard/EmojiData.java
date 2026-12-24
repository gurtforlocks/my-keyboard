package com.gurt.keyboard;

import android.content.Context;
import android.graphics.Paint;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads the Unicode emoji list packed into the app and splits it into pages. */
class EmojiData {
    final List<List<String>> pages = new ArrayList<>();
    final List<String> titles = new ArrayList<>();
    final List<String> icons = new ArrayList<>();
    final List<Integer> firstPage = new ArrayList<>();
    final Map<String, String[]> tones = new HashMap<>();

    int category(int page) {
        int i = firstPage.size() - 1;
        while (i > 0 && firstPage.get(i) > page) i--;
        return i;
    }

    EmojiData(Context context, int perPage) {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        Map<String, String> bases = new HashMap<>();
        Map<String, List<String>> variants = new HashMap<>();
        Paint paint = new Paint();
        String group = "";
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                context.getAssets().open("emoji-test.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.startsWith("# group:")) group = line.substring(8).trim();
                int semi = line.indexOf(';');
                if (line.startsWith("#") || semi < 0 || group.equals("Component")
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
                    List<String> list = groups.get(group);
                    if (list == null) groups.put(group, list = new ArrayList<>());
                    list.add(emoji);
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
        for (Map.Entry<String, List<String>> g : groups.entrySet()) {
            List<String> all = g.getValue();
            firstPage.add(pages.size());
            icons.add(all.get(0));
            for (int i = 0; i < all.size(); i += perPage) {
                pages.add(all.subList(i, Math.min(all.size(), i + perPage)));
                titles.add(g.getKey());
            }
        }
        if (pages.isEmpty()) {
            pages.add(new ArrayList<>());
            titles.add("No emojis found");
            firstPage.add(0);
            icons.add("?");
        }
    }
}
