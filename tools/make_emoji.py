#!/usr/bin/env python3
"""Builds assets/emoji.txt from the npm package emojibase-data 18.0.0:  make_emoji.py <package folder> <assets folder>"""
import json, re, sys
src, out = sys.argv[1:]
ja = {e["hexcode"]: e for e in json.load(open(f"{src}/ja/data.json"))}
n = 0
with open(f"{out}/emoji.txt", "w") as f:
    for e in sorted((e for e in json.load(open(f"{src}/en/data.json")) if "group" in e and e["group"] != 2 and e.get("version", 0) <= 15.1), key=lambda e: e["order"]):
        j = ja.get(e["hexcode"], {})
        words = []
        for t in [e["label"], *e.get("tags", []), j.get("label", ""), *j.get("tags", [])]:
            for w in re.split(r"[\s:,|]+", t.lower()):
                if w and w not in words: words.append(w)
        f.write(e["emoji"] + "\t" + " ".join(words) + "\n"); n += 1
print(n, "emoji")
