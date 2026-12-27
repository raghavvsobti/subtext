# How Subtext's autocorrect was trained

These scripts build the four files in `app/src/main/assets`:

- `words.txt`: 116,000 words with how common each is in English and in Hindi typed with English letters.
- `lm.bin`: the language model. How likely a word is after the two before it, from 490 million words.
- `names.txt`: names, places, brands and festivals with their capitals. `~` marks words with a second meaning.
- `pairs.txt`: likely next words for the strip.

Order: `chat_text.py`, `uni`, `phr`, `vocab.py`, `build_proper.py`, `mkvocab.py`, `lm 150 60`, `assets.py`. Paths point at a local folder, `/home/claude/train`.

## Sources

| Source | Used for | Licence |
|---|---|---|
| OpenSubtitles 2018 (OPUS) | English counts, capitals | see opus.nlpl.eu |
| Tatoeba | English counts, capitals | CC BY 2.0 |
| wordfreq | word frequencies | CC BY-SA 4.0 |
| Google Dakshina | Hindi in English letters | CC BY-SA 4.0 |
| AI4Bharat Aksharantar | Hindi spelling variants | see the dataset card |
| Hinglish Everyday Conversations 1M | Hinglish counts | MIT |
| english-to-hinglish, English-Hinglish-TOP | Hinglish counts | Apache 2.0 |
| IB-Emper hinglish-translit-v2 | texting spellings, chat Hinglish | CC BY 4.0 |
| CMU Hinglish DoG | Hinglish counts | CC BY-SA 3.0, GFDL |
| Hinglish YouTube comments | Hinglish counts | CC BY 4.0 |
| Wikidata | people's names | CC0 |
| GeoNames | cities, states, countries | CC BY 4.0 |

`verbs.py` builds every form of every Hindi verb. `variants.py` counts how people spell each word. `chat_words.py` holds the hand-kept texting list.

`LiveEval` types whole messages with shaky thumbs through the same steps as the keyboard. `BrainEval` in the unit tests measures the result on held-out lines. It skips itself when they are absent.
