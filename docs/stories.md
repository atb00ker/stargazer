# Stories and narration

The Field Guide has 88 constellation chapters and 144 companion stories. Observing Notes, Notable Stars and Nearby Constellations come first on the constellation page. Open a chapter for a continuous narrative, use **Contents** to jump to a section, or listen to the English reading. The app remembers where you left off. When a chapter is rewritten, the revised text and recording open at the beginning. Companion stories give individual figures, traditions and stars their own space.

[stories.tsv](../app/src/main/assets/stories.tsv) is a UTF-8 table with no header. Each row contains the case-sensitive IAU abbreviation, stable slug, title, body, source label and HTTPS reference. A literal `\n\n` separates paragraphs. The corresponding reading is `app/src/offline/assets/narration/{abbreviation}-{slug}.ogg`. Each constellation’s chapter uses the slug `chapter` and standalone paragraphs beginning with `## ` for section headings. The reading includes the body and its headings. The offline edition plays the bundled file directly. The streaming edition reads the same recording from the source commit used to build the APK.

## Story sources and rights

The stories are original retellings and historical accounts. Each records a reference, including classical sources such as [Hyginus via ToposText](https://topostext.org/work/207), astronomical references such as [NASA’s Messier catalog](https://science.nasa.gov/mission/hubble/science/explore-the-night-sky/hubble-messier-catalog/), [Constellation Guide](https://www.constellation-guide.com/) and the [Stellarium team’s Modern sky culture](https://github.com/Stellarium/stellarium/blob/c13f4e136ecb612c7ba4ecf06a7f57fa1c6d50bf/skycultures/modern/description.md#constellations), revision `c13f4e1`. In the app, reference links are grouped under **About Stargazer**, then **Sources and Credits** and **Story References**. Opting to open a link uses the browser.

The ancient plots are in the public domain. Stargazer's original text and its spoken readings use [Creative Commons Attribution-ShareAlike 4.0 International](../app/src/main/assets/CC-BY-SA-4.0.txt). Retain attribution and apply ShareAlike to revisions. See the [catalog sources](catalog.md) for positions and star names.

Every chapter starts from its own beginning. It introduces the people and places as they enter the story, explains what is at stake and follows the consequences through to the sky. Carina starts with Phrixus and Helle and follows Jason and Medea through the voyage, their return and the history of the Argo on star charts. Perseus, Andromeda, Cassiopeia, Cepheus and Cetus tell related events from different viewpoints. The prose identifies variant traditions and distinguishes myth from the naming and discovery histories of later figures.

Audio is generated locally with [Piper](https://github.com/OHF-Voice/piper1-gpl). Bryce Beattie lists his [US English LJ Speech medium voice](https://brycebeattie.com/files/tts/) as public domain. The [model card](https://huggingface.co/rhasspy/piper-voices/blob/c6f97394e50f7b497d4c739188a49a0f1b532767/en/en_US/ljspeech/medium/MODEL_CARD) identifies the [public-domain LJ Speech dataset](https://keithito.com/LJ-Speech-Dataset/) and training from scratch. The app packages only the readings. Neither the engine nor the model is distributed. Synthetic pronunciation of names can vary.

## Verify or regenerate

From the repository root, run `python3 tools/stories.py` with FFmpeg and ffprobe on the path. This offline check compares IDs with the sky catalog, verifies distinct multi-paragraph entries and source links, inspects codec and timing, decodes every file, rejects silence and checks a SHA-256 digest of each transcript stored as an audio tag. A transcript edit requires a fresh recording. CI uses `--quick` to verify coverage, transcript tags and packet layout without decoding audio. These checks cannot judge pronunciation.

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
"$voice/env/bin/python" tools/stories.py --model "$voice/en_US-ljspeech-medium.onnx" --jobs 4
```

The generator verifies both model file digests, reuses recordings whose transcript tags match, inserts a 160 ms sentence pause and encodes mono Ogg Opus at 16 kbit/s with FFmpeg. It then stores each audio frame without the encoder's padding, because the media service of Android 8 and 9 misreads the frame count of padded packets and stops. The sound is unchanged. The original build used FFmpeg 7.1.5. Speech synthesis includes randomness, so recreating a reading may change its timing and bytes. Check listening quality when regenerating recordings.
