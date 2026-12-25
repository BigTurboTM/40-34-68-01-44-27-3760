# The word model

`word-model-en.bin` says how likely English words are after one or two others. The suggestions start from it, before they know the person who types. `build.py` makes it:

    scripts/word-model/build.py

That needs Python and about 200 MB of downloads. The result only changes when the sources, `words-en.txt` or the script do.

## Sources

| Text | From | License |
|---|---|---|
| GoEmotions, comments from Reddit | Google | CC BY 4.0 |
| Taskmaster-1, spoken and written dialogs | Google | CC BY 4.0 |
| Topical-Chat, written dialogs | Amazon | CDLA-Sharing 1.0 |

Only counts are kept, and only of words in `words-en.txt`, of pairs and of three in a row that come up at least three times. Rude words are left out, so they are only suggested to someone who types them.

## Format

All numbers are little-endian.

| Part | Size |
|---|---|
| `WM1\n` | 4 bytes |
| How many words, pairs and threes there are | 3 × u32 |
| The words, each with a `\n` after it. Number 0 is `^`, the start of a sentence, and the most common word is next. | |
| How common each word is | 1 byte each |
| How many words follow each word, and then each pair, in that order | a varint each |
| The followers of each word, by number, and then those of each pair | u16 each |
| How often they follow | 1 byte each |

A count `c` is stored as `round(12 * log2(c))`, up to 255. A pair is known by its place among the pairs, so the threes need no words of their own.

`WordModel` reads the file and weighs words, pairs and threes against each other as Witten and Bell do. `WordPredictor` adds what the person has typed.
