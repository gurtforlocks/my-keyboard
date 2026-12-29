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
    private volatile Common common = new Common(0);    // the words typos are fixed to

    private static class Common {
        final String[] key, word;
        final int[] rank, letters;
        Common(int size) {
            key = new String[size];
            word = new String[size];
            rank = new int[size];
            letters = new int[size];
        }
    }

    /** One bit for each letter from a to z that the word has. */
    private static int letters(String word) {
        int bits = 0;
        for (int i = 0; i < word.length(); i++) {
            int c = word.charAt(i) - 'a';
            if (c >= 0 && c < 26) bits |= 1 << c;
        }
        return bits;
    }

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
            if (!shortestFirst) {
                Common picked = new Common(Math.min(size, FIX_FROM));
                for (int i = 0, n = 0; i < size; i++) {
                    if (sortedRank[i] >= FIX_FROM) continue;
                    picked.key[n] = sortedKeys[i];
                    picked.word[n] = sortedShown[i];
                    picked.rank[n] = sortedRank[i];
                    picked.letters[n++] = letters(sortedKeys[i]);
                }
                common = picked;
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

    // ---- English: completions and typo fixes, ranked together ----

    private static final int FIX_FROM = 30000;  // only offer fixes to common words
    private static final int KNOWN = 20000;     // a typed word this common is not a typo
    private static final String[] ROWS_OF_KEYS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};

    private static final String[] SHORTHAND = {
            "i", "I", "im", "I'm", "ive", "I've", "ill", "I'll", "id", "I'd",
            "dont", "don't", "doesnt", "doesn't", "didnt", "didn't", "cant", "can't",
            "wont", "won't", "isnt", "isn't", "arent", "aren't", "wasnt", "wasn't",
            "werent", "weren't", "couldnt", "couldn't", "wouldnt", "wouldn't",
            "shouldnt", "shouldn't", "havent", "haven't", "hasnt", "hasn't",
            "hadnt", "hadn't", "youre", "you're", "youve", "you've", "youll", "you'll",
            "theyre", "they're", "thats", "that's", "whats", "what's",
            "theres", "there's", "heres", "here's", "lets", "let's"};

    private static class Guess {
        final String word;
        final double score; // lower is better
        Guess(String word, double score) { this.word = word; this.score = score; }
    }

    /**
     * The best words for what has been typed so far. likely holds the words
     * that often follow the previous one, and those are moved up.
     */
    List<String> english(String typed, List<String> likely, int max) {
        List<String> found = new ArrayList<>();
        String prefix = fold(typed);
        String[] keys = folded, words = shown;
        int[] ranks = rank;
        if (prefix.isEmpty()) return found;

        // "dont" becomes "don't" before anything else.
        for (int i = 0; i < SHORTHAND.length; i += 2) {
            if (SHORTHAND[i].equals(prefix) && !SHORTHAND[i + 1].equals(typed)) {
                found.add(SHORTHAND[i + 1]);
                break;
            }
        }

        int at = lowerBound(keys, prefix);
        boolean known = at < keys.length && keys[at].equals(prefix) && ranks[at] < KNOWN;
        List<Guess> guesses = new ArrayList<>();
        // Words that start with what was typed.
        for (int i = at; i < keys.length && keys[i].startsWith(prefix); i++) {
            if (keys[i].equals(prefix)) continue;
            double extra = Math.min(4, keys[i].length() - prefix.length()) * .25;
            offer(guesses, words[i], extra * 2 + Math.log(ranks[i] + 10));
        }
        // Words one or two slips away, when what was typed does not look like a word.
        if (!known && prefix.length() >= 2) {
            double allowed = prefix.length() <= 2 ? .8 : prefix.length() <= 4 ? 1.2 : 2;
            Common near = common;
            int has = letters(prefix), missing = (int) (allowed / .6);
            double[][] space = new double[3][64];
            for (int i = 0; i < near.key.length; i++) {
                String key = near.key[i];
                // Skip quickly past words that cannot be close enough.
                if (Math.abs(key.length() - prefix.length()) > 2 || key.length() > 60
                        || Integer.bitCount(has & ~near.letters[i]) > missing
                        || key.startsWith(prefix)) continue;
                double cost = slips(prefix, key, allowed, space);
                if (cost <= allowed) offer(guesses, near.word[i], cost * 4 + Math.log(near.rank[i] + 10));
            }
        }
        for (String word : likely) {
            if (word.length() > prefix.length() && fold(word).startsWith(prefix)) {
                for (int i = guesses.size() - 1; i >= 0; i--) {
                    if (guesses.get(i).word.equals(word)) guesses.remove(i);
                }
                guesses.add(new Guess(word, -1));
            }
        }
        Collections.sort(guesses, (a, b) -> Double.compare(a.score, b.score));
        for (int i = 0; i < guesses.size() && found.size() < max; i++) {
            String word = guesses.get(i).word;
            if (!found.contains(word)) found.add(word);
        }
        return found;
    }

    /** Keeps only a short list of the best guesses. */
    private static void offer(List<Guess> best, String word, double score) {
        int at = best.size();
        while (at > 0 && best.get(at - 1).score > score) at--;
        if (at >= 6) return;
        best.add(at, new Guess(word, score));
        if (best.size() > 6) best.remove(6);
    }

    /**
     * How far apart two words are as typing mistakes: a neighbouring key,
     * two letters swapped or a doubled letter count for less than other changes.
     */
    static double slips(String typed, String word, double limit, double[][] space) {
        int n = typed.length(), m = word.length();
        double[] older = space[0], last = space[1], row = space[2];
        for (int j = 0; j <= m; j++) last[j] = j;
        for (int i = 1; i <= n; i++) {
            char a = typed.charAt(i - 1);
            row[0] = i;
            double lowest = row[0];
            for (int j = 1; j <= m; j++) {
                char b = word.charAt(j - 1);
                double change = a == b ? 0 : neighbours(a, b) ? .8 : 1.3;
                double extra = i > 1 && typed.charAt(i - 2) == a ? .6 : 1;
                double missed = b == '\'' ? .2 : j > 1 && word.charAt(j - 2) == b ? .6 : 1;
                double cost = Math.min(last[j - 1] + change,
                        Math.min(last[j] + extra, row[j - 1] + missed));
                if (i > 1 && j > 1 && a != b && a == word.charAt(j - 2) && typed.charAt(i - 2) == b) {
                    cost = Math.min(cost, older[j - 2] + .7);
                }
                // The first letter is rarely the wrong one.
                if (i == 1 && j == 1 && a != b) cost += .4;
                row[j] = cost;
                lowest = Math.min(lowest, cost);
            }
            if (lowest > limit) return lowest;
            double[] spare = older;
            older = last;
            last = row;
            row = spare;
        }
        return last[m];
    }

    private static boolean neighbours(char a, char b) {
        int rowA = -1, rowB = -1;
        float x = 0, y = 0;
        for (int r = 0; r < ROWS_OF_KEYS.length; r++) {
            int i = ROWS_OF_KEYS[r].indexOf(a), j = ROWS_OF_KEYS[r].indexOf(b);
            float shift = r == 0 ? 0 : r == 1 ? .5f : 1.5f;
            if (i >= 0) { rowA = r; x = i + shift; }
            if (j >= 0) { rowB = r; y = j + shift; }
        }
        return rowA >= 0 && rowB >= 0 && Math.abs(rowA - rowB) <= 1 && Math.abs(x - y) <= 1;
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
