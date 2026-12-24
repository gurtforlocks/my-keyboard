package com.gurt.keyboard;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** A fixed word list packed into the app. It never changes and never learns. */
class Words {
    private volatile List<String> words = Collections.emptyList();
    private volatile List<String> keys = Collections.emptyList();

    Words(Context context, String asset, boolean shortestFirst, Runnable ready) {
        new Thread(() -> {
            List<String> list = new ArrayList<>(), match = new ArrayList<>();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    context.getAssets().open(asset), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    // "word count" or Hunspell's "word/FLAGS"
                    String word = line.split("[ /\t]", 2)[0];
                    if (word.length() > 0 && Character.isLetter(word.charAt(0))) list.add(word);
                }
            } catch (IOException ignored) {
            }
            // The Kurdish list has no frequencies, so offer shorter words first.
            if (shortestFirst) Collections.sort(list, (a, b) -> a.length() - b.length());
            for (String word : list) match.add(normal(word));
            words = list;
            keys = match;
            ready.run();
        }).start();
    }

    private static String normal(String s) {
        return s.toLowerCase(Locale.ROOT).replace('\u06BE', '\u0647').replace('\u0643', '\u06A9').replace('\u064A', '\u06CC');
    }

    /** Up to three words that start with what has been typed. */
    List<String> startingWith(String typed) {
        List<String> found = new ArrayList<>();
        List<String> all = words, match = keys;
        String prefix = normal(typed);
        for (int i = 0; i < match.size() && found.size() < 3; i++) {
            if (match.get(i).startsWith(prefix) && !match.get(i).equals(prefix)) found.add(all.get(i));
        }
        return found;
    }
}
