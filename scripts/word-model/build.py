#!/usr/bin/env python3
"""Builds word-model-en.bin, which says how likely English words are after one or two others.

    scripts/word-model/build.py [folder for the downloads]

WordModel reads the file. See README.md for the sources and the format. Needs nothing but Python and about 200 MB.
"""
import collections
import csv
import html
import json
import math
import pathlib
import re
import struct
import sys
import tempfile
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[2]
ASSETS = ROOT / "keyboard/src/main/assets"
WORDS = ASSETS / "words-en.txt"
OUTPUT = ASSETS / "word-model-en.bin"

GITHUB = "https://raw.githubusercontent.com/"
GOEMOTIONS = [f"https://storage.googleapis.com/gresearch/goemotions/data/full_dataset/goemotions_{i}.csv" for i in (1, 2, 3)]
TOPICAL_CHAT = GITHUB + "alexa/Topical-Chat/master/conversations/train.json"
TASKMASTER = [GITHUB + f"google-research-datasets/Taskmaster/master/TM-1-2019/{n}-dialogs.json" for n in ("self", "woz")]

MAX_WORDS = 30000
# A pair or three words in a row have to be this common to be kept
MIN_COUNT = 3
START, UNKNOWN = "^", "?"
# Never suggested unless someone types them; this is matched against the start of a word
RUDE = re.compile(r"(fuck|shit|bullshit|cunt|bitch|asshole|dick(s|head)?$|cock(s|sucker)?$|puss(y|ies)$|whor|slut|fag|nigg|retard|"
                  r"rape|rapist|porn|penis|vagina|tits?$|boobs?$|bastard|motherf|dumbass|jackass|ass$|asses$|cum$|wank|twat|"
                  r"tranny|kike|spic$|chink|jizz|dildo|blowjob|goddamn|crap|piss)")

WORD = re.compile(r"[a-z]+(?:'[a-z]+)*$")
TOKEN = re.compile(r"[.!?;:\n()\"\u2026]+|[^\s.!?;:()\"\u2026,]+")


def download(url, folder):
    path = folder / url.rsplit("/", 1)[1]
    if not path.exists():
        print("Downloading", url)
        part = path.with_suffix(".part")
        urllib.request.urlretrieve(url, part)
        part.rename(path)
    return path


def texts(folder):
    seen = set()
    for url in GOEMOTIONS:
        with open(download(url, folder), encoding="utf-8", newline="") as file:
            for row in csv.DictReader(file):
                if row["id"] not in seen:
                    seen.add(row["id"])
                    yield row["text"]
    for chat in json.loads(download(TOPICAL_CHAT, folder).read_text("utf-8")).values():
        for message in chat["content"]:
            yield message["message"]
    for url in TASKMASTER:
        for dialog in json.loads(download(url, folder).read_text("utf-8")):
            for utterance in dialog["utterances"]:
                yield utterance["text"]


def sentences(text, known):
    """Lists of words that start with START. Names, numbers and the like are UNKNOWN."""
    text = html.unescape(text).replace("\u2019", "'").replace("\u2018", "'").lower()
    sentence = [START]
    for token in TOKEN.findall(text):
        if token[0] in ".!?;:\n()\"\u2026":
            yield sentence
            sentence = [START]
        else:
            token = token.strip("'*_~-")
            if token:
                sentence.append(token if WORD.match(token) and token in known else UNKNOWN)
    yield sentence


def quantized(count):
    return round(12 * math.log2(count))


def varint(number):
    result = bytearray()
    while number > 127:
        result.append(number & 127 | 128)
        number >>= 7
    result.append(number)
    return result


def main():
    folder = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else tempfile.gettempdir() + "/word-model")
    folder.mkdir(parents=True, exist_ok=True)
    known = {word for word in WORDS.read_text("ascii").split() if not RUDE.match(word)}

    ones, twos, threes = collections.Counter(), collections.Counter(), collections.Counter()
    for text in texts(folder):
        for words in sentences(text, known):
            ones.update(words)
            twos.update(zip(words, words[1:]))
            threes.update(zip(words, words[1:], words[2:]))
    for word in (START, UNKNOWN):
        del ones[word]

    # The start of a sentence is number 0, the most common word 1
    vocabulary = [START] + [word for word, _ in sorted(ones.items(), key=lambda item: (-item[1], item[0]))[:MAX_WORDS]]
    number = {word: i for i, word in enumerate(vocabulary)}

    def grouped(counts):
        groups = collections.defaultdict(list)
        for words, count in counts.items():
            if count >= MIN_COUNT and all(word in number for word in words):
                *before, word = (number[word] for word in words)
                groups[tuple(before)].append((word, count))
        return {before: sorted(followers) for before, followers in groups.items()}

    after_one, after_two = grouped(twos), grouped(threes)
    counts, followers, follower_counts = bytearray(), bytearray(), bytearray()

    def put(group):
        counts.extend(varint(len(group)))
        for word, count in group:
            followers.extend(struct.pack("<H", word))
            follower_counts.append(quantized(count))

    pairs = [(before, word) for before in range(len(vocabulary)) for word, _ in after_one.get((before,), [])]
    for before in range(len(vocabulary)):
        put(after_one.get((before,), []))
    for pair in pairs:
        put(after_two.get(pair, []))

    result = b"WM1\n" + struct.pack("<III", len(vocabulary), len(pairs), len(follower_counts) - len(pairs))
    result += "\n".join(vocabulary).encode("ascii") + b"\n"
    result += bytes([0] + [quantized(ones[word]) for word in vocabulary[1:]])
    result += counts + followers + follower_counts
    OUTPUT.write_bytes(result)
    print(f"{len(vocabulary) - 1} words, {len(pairs)} pairs, {len(follower_counts) - len(pairs)} threes, {len(result)} bytes")


if __name__ == "__main__":
    main()
