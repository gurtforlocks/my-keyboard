#!/usr/bin/env python3
"""Build the English word-pair list the keyboard reads from its assets.

Each line is "previous next". The lines are in count order, from the Google
Web 1T bigram counts, so the first next word for a word is the most common.
The app keeps the first few for each word.

Run it from the project root:  python3 tools/build-bigrams.py
It writes app/src/main/assets/bigrams-en.txt. If the download fails, the
list already in the assets folder is kept.
"""

import os
import re
import sys
import urllib.request

ASSETS = os.path.join("app", "src", "main", "assets")
SOURCE = "https://norvig.com/ngrams/count_2w.txt"

PER_WORD = 4        # next words kept for each word
MAX_LINES = 250000  # guard against a bigger source file

WORD = re.compile(r"^[a-z']+$")


def fetch(url):
    with urllib.request.urlopen(url, timeout=120) as answer:
        return answer.read().decode("utf-8-sig")


def pairs():
    try:
        text = fetch(SOURCE)
    except Exception as problem:            # no network, or the file moved
        print("download failed:", problem)
        return []
    ranked = []
    for line in text.splitlines():
        parts = line.split()
        if len(parts) != 3:                 # "first second count"
            continue
        first, second, count = parts
        first, second = first.lower(), second.lower()
        if not WORD.match(first) or not WORD.match(second) or first == second:
            continue
        try:
            ranked.append((int(count), first, second))
        except ValueError:
            continue
    # The source file is in alphabetical order, so rank it by count first.
    ranked.sort(reverse=True)
    known, lines, seen = {}, [], set()
    for _, first, second in ranked:
        if (first, second) in seen:         # the source has repeated lines
            continue
        seen.add((first, second))
        known.setdefault(first, 0)
        known[first] += 1
        if known[first] > PER_WORD:
            continue
        lines.append("%s %s" % (first, second))
        if len(lines) >= MAX_LINES:
            break
    return lines


def main():
    lines = pairs()
    path = os.path.join(ASSETS, "bigrams-en.txt")
    if not lines:
        # The list in the repo is good until the next success, so a download
        # that the build machine cannot do must not stop the build.
        have = os.path.exists(path)
        print("no download, keeping the list in the repo:", have)
        return 0 if have else 1
    os.makedirs(ASSETS, exist_ok=True)
    with open(path, "w", encoding="utf-8") as out:
        out.write("\n".join(lines) + "\n")
    print("wrote %s word pairs to %s" % (len(lines), path))
    return 0


if __name__ == "__main__":
    sys.exit(main())
