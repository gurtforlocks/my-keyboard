package com.gurt.keyboard;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The common English word pairs packed into the app. It gives a next-word
 * guess from the first use, before this person has typed anything, and the
 * words this person types are added on top of it.
 */
class Bigrams {
    private static final int KEEP = 4;
    private volatile Map<String, String[]> next = Collections.emptyMap();

    Bigrams(Context context, String asset) {
        new Thread(() -> {
            Map<String, List<String>> found = new HashMap<>();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    context.getAssets().open(asset), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    // "previous next", in count order
                    String[] parts = line.split(" ");
                    if (parts.length != 2) continue;
                    String key = Words.fold(parts[0]), word = parts[1];
                    if (key.isEmpty() || word.isEmpty()) continue;
                    List<String> list = found.get(key);
                    if (list == null) found.put(key, list = new ArrayList<>());
                    if (list.size() < KEEP && !list.contains(word)) list.add(word);
                }
            } catch (IOException ignored) {
            }
            Map<String, String[]> ready = new HashMap<>(found.size() * 2);
            for (Map.Entry<String, List<String>> entry : found.entrySet()) {
                ready.put(entry.getKey(), entry.getValue().toArray(new String[0]));
            }
            next = ready;
        }, "bigrams").start();
    }

    /** Up to max words that often come after the given word. */
    List<String> after(String previous, int max) {
        List<String> found = new ArrayList<>();
        String[] words = next.get(Words.fold(previous));
        if (words == null) return found;
        for (int i = 0; i < words.length && found.size() < max; i++) found.add(words[i]);
        return found;
    }
}
