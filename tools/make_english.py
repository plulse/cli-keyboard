#!/usr/bin/env python3
"""Builds app/src/main/assets/en.txt and en2.txt, the English words and word pairs.

Usage: make_english.py <folder>, holding, unpacked:
  wordfreq/data/large_en.msgpack.gz                    (PyPI wordfreq 3.1.1)   how common each word is
  symspellpy/frequency_bigramdictionary_en_243_342.txt (PyPI symspellpy 6.10.2) how common each pair is
  en-au/index.{aff,dic}, en-us/index.{aff,dic}         (npm dictionary-en-au 3.0.0, dictionary-en 4.0.0)
Needs: pip install spylls msgpack
"""
import gzip, math, re, sys, collections
import msgpack
from spylls.hunspell import Dictionary
src = sys.argv[1]; out = sys.argv[2]
au, us = (Dictionary.from_files(f"{src}/{d}/index") for d in ("en-au", "en-us"))
bins = msgpack.load(gzip.open(f"{src}/wordfreq/data/large_en.msgpack.gz"), raw=False)[1:]
RUDE = {"nigger", "niggers", "nigga", "niggas", "faggot", "faggots", "retard", "retards", "kike", "chink", "spic", "tranny", "wetback", "coon"}
OK1 = {"a", "i"}
words = {}
for i, words_at in enumerate(bins):          # bin i means a frequency of 10 ** (-i / 100)
    zipf = 9 - i / 100
    if zipf < 1.3: break
    for w in words_at:
        w = w.replace("\u2019", "'")
        if not re.fullmatch(r"[a-z]+('[a-z]+)?", w) or w in RUDE: continue
        if len(w) == 1 and w not in OK1: continue
        forms = [w] if au.lookup(w) else []
        if not forms:
            for f in (w.capitalize(), w.upper(), "Mc" + w[2:].capitalize() if w.startswith("mc") else w):
                if au.lookup(f): forms = [f]; break
        # Hunspell takes some lower-case names; the short ones are mostly abbreviations nobody types.
        if not forms:
            if us.lookup(w) or zipf < 3.6 or len(w) < 4: continue   # American spellings stay out, so they get corrected
            continue
        f = forms[0]
        if f.isupper() and len(f) > 1 and zipf < 3.0: continue
        if len(w) == 2 and zipf < 4.6: continue
        if len(w) == 3 and zipf < 2.9: continue
        words.setdefault(f, zipf)
for w, z in {"I'm": 6.2, "I'll": 5.6, "I've": 5.8, "I'd": 5.6, "I": 7.1, "gonna": 5.0, "wanna": 4.7, "yeah": 5.4, "ok": 5.3, "okay": 5.3, "arvo": 3.6, "servo": 3.2, "ute": 3.4, "Obtainium": 2.5, "Anki": 3.0}.items():
    words.pop(w.lower(), None) if w != w.lower() else None
    words[w] = max(z, words.get(w, 0))
with open(f"{out}/en.txt", "w") as f:
    for w, z in sorted(words.items(), key=lambda x: -x[1]): f.write(f"{w}\t{round(z * 100)}\n")
low = {w.lower(): w for w in sorted(words, key=lambda w: words[w])}
nxt = collections.defaultdict(list)
for line in open(f"{src}/symspellpy/frequency_bigramdictionary_en_243_342.txt", encoding="utf-8-sig"):
    a, b, n = line.split()
    if a in low and b in low: nxt[a].append((int(n), low[b]))
tot = {a: sum(n for n, _ in v) for a, v in nxt.items()}
with open(f"{out}/en2.txt", "w") as f:
    for a, v in sorted(nxt.items()):
        v.sort(reverse=True)
        f.write(a + "\t" + " ".join(f"{b}:{max(1, round(100 + 25 * math.log10(n / tot[a])))}" for n, b in v[:40]) + "\n")
print(len(words), "words,", sum(min(40, len(v)) for v in nxt.values()), "pairs")
