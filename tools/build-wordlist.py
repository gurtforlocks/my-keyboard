#!/usr/bin/env python3
"""Build the English word list the keyboard reads from its assets.

The list holds the most common English words, most common first, so the
suggestion strip can rank a match by how often people use it.

Run it from the project root:  python3 tools/build-wordlist.py
It writes app/src/main/assets/words-en.txt. If the download fails, the list
already in the assets folder is kept.
"""

import os
import sys
import urllib.request

ASSETS = os.path.join("app", "src", "main", "assets")
EN_URL = "https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/en/en_full.txt"

EN_LIMIT = 100000      # most common words, about 800 KB of text
MAX_LEN = 30


def fetch(url):
    with urllib.request.urlopen(url, timeout=90) as answer:
        return answer.read().decode("utf-8-sig")


def keep(word):
    if not word or len(word) > MAX_LEN:
        return False
    return all(c.isalpha() or c == "'" for c in word)


def english():
    try:
        text = fetch(EN_URL)
    except Exception as problem:            # no network, or the file moved
        print("download failed:", problem)
        return []
    words, seen = [], set()
    for line in text.splitlines():
        parts = line.split()
        if len(parts) < 2:                  # "word count"
            continue
        word = parts[0].lower()
        if not keep(word) or not word[0].isalpha() or word in seen:
            continue
        seen.add(word)
        words.append(word)
        if len(words) >= EN_LIMIT:
            break
    return words


def main():
    words = english()
    path = os.path.join(ASSETS, "words-en.txt")
    if not words:
        print("no English words, keeping", path)
        return 1
    os.makedirs(ASSETS, exist_ok=True)
    with open(path, "w", encoding="utf-8") as out:
        out.write("\n".join(words) + "\n")
    print("wrote %s words to %s" % (len(words), path))
    return 0


if __name__ == "__main__":
    sys.exit(main())
