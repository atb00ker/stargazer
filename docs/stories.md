# Stories and offline readings

Each of the 88 entries in [stories.tsv](../app/src/main/assets/stories.tsv) has an English transcript and a prerecorded synthetic reading. The UTF-8 table has four tab-separated fields per line, with no header. The fields are the case-sensitive IAU abbreviation, title, story body and source credit. A literal `\n` represents a paragraph break. Only the body is spoken. The matching recording lives at `app/src/main/assets/narration/{abbreviation}.ogg`. The app needs neither a speech engine nor a voice download.

The checked-in recordings total 1,175.5 seconds and 2,463,084 bytes. Transcripts and source fields occupy another 26,681 bytes.

## Story sources and rights

The stories are new, condensed adaptations of the [Stellarium team’s Modern sky culture](https://github.com/Stellarium/stellarium/blob/c13f4e136ecb612c7ba4ecf06a7f57fa1c6d50bf/skycultures/modern/description.md#constellations), revision `c13f4e1`. The corresponding constellation is identified in each source field. Stellarium uses English headings such as “Whale” for Cetus. See also the [catalog sources](catalog.md) for positions and star names. The transcript and its spoken adaptation share the source text’s [Creative Commons Attribution-ShareAlike 4.0 International license](../app/src/main/assets/CC-BY-SA-4.0.txt). Retain attribution and share changes under the same license.

The entries present individual versions of stories. Greek, Roman, Babylonian and biblical traditions appear alongside the history of the figures on European maps. For example, Orion retells a Greek myth, while Mensa tells how a French observer commemorated Table Mountain. Dates of European charting describe the history of those names. Other communities have their own traditions for the same stars.

Audio is generated locally with [Piper](https://github.com/OHF-Voice/piper1-gpl). Bryce Beattie lists his [US English LJ Speech medium voice](https://brycebeattie.com/files/tts/) as public domain. The [model card](https://huggingface.co/rhasspy/piper-voices/blob/c6f97394e50f7b497d4c739188a49a0f1b532767/en/en_US/ljspeech/medium/MODEL_CARD) identifies the [public-domain LJ Speech dataset](https://keithito.com/LJ-Speech-Dataset/) and training from scratch. The app packages only the readings. Neither the engine nor the model is distributed. Synthetic pronunciation of names can vary.

## Verify or regenerate

From the repository root, run `python3 tools/stories.py` with FFmpeg and ffprobe on the path. This offline check compares IDs with the sky catalog, verifies distinct entries, inspects codec and timing, decodes every file, rejects silence and checks a SHA-256 digest of each transcript stored as an audio tag. A transcript edit requires a fresh recording. These checks cannot judge pronunciation.

Regeneration requires Python 3.12, FFmpeg with libopus and the two matching voice files. The following commands use an isolated temporary environment. Only regeneration needs package and voice downloads.

```sh
voice=$(mktemp -d)
python3 -m venv "$voice/env"
"$voice/env/bin/pip" install piper-tts==1.9.2 onnxruntime==1.32.0
base=https://huggingface.co/rhasspy/piper-voices/resolve/c6f97394e50f7b497d4c739188a49a0f1b532767/en/en_US/ljspeech/medium
for file in en_US-ljspeech-medium.onnx en_US-ljspeech-medium.onnx.json
do
    curl -fsSL "$base/$file" -o "$voice/$file"
done
"$voice/env/bin/python" tools/stories.py --model "$voice/en_US-ljspeech-medium.onnx"
```

The generator verifies both model file digests, inserts a 160 ms sentence pause and encodes mono Ogg Opus at 16 kbit/s with FFmpeg. The original build used FFmpeg 7.1.5. Speech synthesis includes randomness, so recreating a reading may change its timing and bytes. Check listening quality when regenerating recordings.
