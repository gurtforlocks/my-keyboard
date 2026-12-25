package com.gurt.keyboard;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The word list packed into the app, with a fast lookup.
 *
 * It loads once on a background thread. The words are sorted by a folded
 * form, so a lookup is a binary search plus a short scan. This stays cheap
 * for a list of a hundred thousand words. The first spelling of a word wins
 * and the file order is the frequency order, so the most common word of a
 * match comes first.
 */
class Words {
    private volatile String[] folded = new String[0]; // sorted, for the search
    private volatile String[] shown = new String[0];  // spelling for the strip
    private volatile int[] rank = new int[0];         // 0 is the most common

    Words(Context context, String asset, boolean shortestFirst, Runnable ready) {
        new Thread(() -> {
            List<String> list = load(context, asset, shortestFirst);
            int size = list.size();
            String[] keys = new String[size];
            int[] order = new int[size];
            for (int i = 0; i < size; i++) {
                keys[i] = fold(list.get(i));
                order[i] = i;
            }
            sortByKey(order, keys);
            String[] sortedKeys = new String[size];
            String[] sortedShown = new String[size];
            int[] sortedRank = new int[size];
            for (int i = 0; i < size; i++) {
                int at = order[i];
                sortedKeys[i] = keys[at];
                sortedShown[i] = list.get(at);
                sortedRank[i] = at;
            }
            folded = sortedKeys;
            shown = sortedShown;
            rank = sortedRank;
            ready.run();
        }, "words").start();
    }

    private static List<String> load(Context context, String asset, boolean shortestFirst) {
        List<String> list = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                context.getAssets().open(asset), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                // "word count" or Hunspell's "word/FLAGS"
                String word = line.split("[ /\t]", 2)[0];
                if (word.isEmpty() || word.length() > 30 || !Character.isLetter(word.charAt(0))) {
                    continue;
                }
                boolean clean = true;
                for (int i = 0; i < word.length(); i++) {
                    char c = word.charAt(i);
                    if (!Character.isLetter(c) && c != '\'' && c != '\u200C' && c != '-') {
                        clean = false;
                        break;
                    }
                }
                if (!clean || !seen.add(fold(word))) continue;
                list.add(word);
            }
        } catch (IOException ignored) {
        }
        // The Kurdish list has no frequencies, so offer shorter words first.
        if (shortestFirst) {
            Collections.sort(list, (a, b) -> a.length() != b.length()
                    ? a.length() - b.length() : a.compareTo(b));
        }
        return list;
    }

    /** Letters only, no accents, and the Kurdish spellings joined. */
    static String fold(String text) {
        String lower = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            if (c == '\u200C' || c == '\u0640') continue;          // non-joiner, tatweel
            if (c == '\u0643') c = '\u06A9';                       // Arabic kaf -> Kurdish kaf
            else if (c == '\u064A' || c == '\u0649') c = '\u06CC'; // Arabic yeh -> Kurdish yeh
            else if (c == '\u06BE' || c == '\u0629') c = '\u0647'; // heh goal, teh marbuta -> heh
            out.append(c);
        }
        return out.toString();
    }

    /** Up to max words that start with typed, the most common first. */
    List<String> startingWith(String typed, int max) {
        List<String> found = new ArrayList<>();
        String prefix = fold(typed);
        String[] keys = folded;
        if (prefix.isEmpty() || keys.length == 0 || max <= 0) return found;
        int[] best = new int[max];
        int count = 0;
        for (int i = lowerBound(keys, prefix); i < keys.length && keys[i].startsWith(prefix); i++) {
            int value = rank[i];
            int at = count;
            while (at > 0 && rank[best[at - 1]] > value) at--;
            if (at >= max) continue;
            if (count < max) count++;
            for (int j = count - 1; j > at; j--) best[j] = best[j - 1];
            best[at] = i;
        }
        for (int i = 0; i < count; i++) {
            String word = shown[best[i]];
            if (!fold(word).equals(prefix)) found.add(word);
        }
        return found;
    }

    /** The first place where a key is not smaller than the prefix. */
    private static int lowerBound(String[] keys, String prefix) {
        int low = 0, high = keys.length;
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (keys[mid].compareTo(prefix) < 0) low = mid + 1;
            else high = mid;
        }
        return low;
    }

    /** Stable sort of the positions, so equal keys keep the frequency order. */
    private static void sortByKey(int[] order, String[] keys) {
        int size = order.length;
        if (size < 2) return;
        int[] temp = new int[size];
        for (int width = 1; width < size; width <<= 1) {
            for (int low = 0; low < size; low += width << 1) {
                int mid = Math.min(low + width, size), high = Math.min(low + (width << 1), size);
                int i = low, j = mid, at = low;
                while (i < mid && j < high) {
                    if (keys[order[i]].compareTo(keys[order[j]]) <= 0) temp[at++] = order[i++];
                    else temp[at++] = order[j++];
                }
                while (i < mid) temp[at++] = order[i++];
                while (j < high) temp[at++] = order[j++];
            }
            System.arraycopy(temp, 0, order, 0, size);
        }
    }
}
