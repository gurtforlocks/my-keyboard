package com.gurt.keyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The words this person types, and the words that often come after them.
 * It stays on this phone and is never sent anywhere. Password and private
 * fields are never added, and the setting in the setup screen turns it off.
 */
class Learned {
    private static final int MAX_WORDS = 2000, MAX_PAIRS = 1000, SAVE_DELAY = 2000;

    private final SharedPreferences store;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Integer> counts = new HashMap<>();   // folded word -> count
    private final Map<String, String> spelling = new HashMap<>();  // folded word -> as typed
    private final Map<String, Map<String, Integer>> next = new HashMap<>(); // word -> next words
    private boolean loaded;

    Learned(Context context) {
        store = context.getSharedPreferences("learned", 0);
    }

    /** Remembers a finished word, and the word typed before it. */
    synchronized void add(String word, String previous) {
        if (word == null) return;
        String text = word.trim();
        if (text.length() < 2 || text.length() > 30 || !Character.isLetter(text.charAt(0))) return;
        String key = Words.fold(text);
        if (key.isEmpty()) return;
        load();
        counts.put(key, Math.min(99, countOf(counts, key) + 1));
        spelling.put(key, text);
        if (previous != null) {
            String before = Words.fold(previous.trim());
            if (!before.isEmpty() && !before.equals(key)) {
                Map<String, Integer> after = next.get(before);
                if (after == null) next.put(before, after = new HashMap<>());
                after.put(key, Math.min(99, countOf(after, key) + 1));
            }
        }
        trim();
        saveSoon();
    }

    /** Words this person has typed that start with the text, best first. */
    synchronized List<String> startingWith(String typed, int max) {
        load();
        String prefix = Words.fold(typed);
        List<String> found = new ArrayList<>();
        if (prefix.isEmpty()) return found;
        List<Map.Entry<String, Integer>> best = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getKey().startsWith(prefix) && !entry.getKey().equals(prefix)) {
                best.add(entry);
            }
        }
        Collections.sort(best, (a, b) -> b.getValue() - a.getValue());
        for (int i = 0; i < best.size() && found.size() < max; i++) {
            String word = spelling.get(best.get(i).getKey());
            if (word != null) found.add(word);
        }
        return found;
    }

    /** Words this person often types after the given word, best first. */
    synchronized List<String> after(String previous, int max) {
        load();
        List<String> found = new ArrayList<>();
        Map<String, Integer> after = next.get(Words.fold(previous));
        if (after == null) return found;
        List<Map.Entry<String, Integer>> best = new ArrayList<>(after.entrySet());
        Collections.sort(best, (a, b) -> b.getValue() - a.getValue());
        for (int i = 0; i < best.size() && found.size() < max; i++) {
            String word = spelling.get(best.get(i).getKey());
            if (word != null) found.add(word);
        }
        return found;
    }

    private static int countOf(Map<String, Integer> map, String key) {
        Integer count = map.get(key);
        return count == null ? 0 : count;
    }

    /** Keeps the tables small on a phone that is used for years. */
    private void trim() {
        if (counts.size() > MAX_WORDS) {
            List<String> keys = new ArrayList<>(counts.keySet());
            Collections.sort(keys, (a, b) -> {
                int byCount = countOf(counts, b) - countOf(counts, a);
                return byCount != 0 ? byCount : a.compareTo(b);
            });
            for (int i = MAX_WORDS * 3 / 4; i < keys.size(); i++) {
                String dropped = keys.get(i);
                counts.remove(dropped);
                spelling.remove(dropped);
                next.remove(dropped);
            }
        }
        if (next.size() > MAX_PAIRS) {
            List<String> keys = new ArrayList<>(next.keySet());
            Collections.sort(keys);
            for (int i = MAX_PAIRS * 3 / 4; i < keys.size(); i++) next.remove(keys.get(i));
        }
    }

    private synchronized void load() {
        if (loaded) return;
        loaded = true;
        for (String line : store.getString("words", "").split("\n")) {
            String[] parts = line.split("\t");
            if (parts.length != 3) continue;
            try {
                counts.put(parts[0], Integer.parseInt(parts[2]));
                spelling.put(parts[0], parts[1]);
            } catch (NumberFormatException ignored) {
            }
        }
        for (String line : store.getString("pairs", "").split("\n")) {
            String[] parts = line.split("\t");
            if (parts.length != 3) continue;
            try {
                Map<String, Integer> after = next.get(parts[0]);
                if (after == null) next.put(parts[0], after = new HashMap<>());
                after.put(parts[1], Integer.parseInt(parts[2]));
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private final Runnable save = () -> {
        synchronized (this) {
            flush();
        }
    };

    private void saveSoon() {
        handler.removeCallbacks(save);
        handler.postDelayed(save, SAVE_DELAY);
    }

    private void flush() {
        StringBuilder words = new StringBuilder();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            words.append(entry.getKey()).append('\t')
                    .append(spelling.get(entry.getKey())).append('\t')
                    .append(entry.getValue()).append('\n');
        }
        StringBuilder pairs = new StringBuilder();
        for (Map.Entry<String, Map<String, Integer>> from : next.entrySet()) {
            for (Map.Entry<String, Integer> to : from.getValue().entrySet()) {
                pairs.append(from.getKey()).append('\t').append(to.getKey())
                        .append('\t').append(to.getValue()).append('\n');
            }
        }
        store.edit().putString("words", words.toString())
                .putString("pairs", pairs.toString()).apply();
    }
}
