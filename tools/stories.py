"""Validate the bundled readings offline, or recreate Ogg Opus files with Piper."""

import argparse
import hashlib
import io
import json
from pathlib import Path
import subprocess
import tempfile
import wave

ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets"
AUDIO = ASSETS / "narration"
MODEL = "6f52a751e2349abe7a76735eb09dc1875298c77ea2342ffd2fef79ff81b87f22"
CONFIG = "141d612cc0a95ed7efc1ca936b845c2364967f2e9217c5dbfcf69fc4d6c65860"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def signature(body):
    return hashlib.sha256(body.encode()).hexdigest()


def read_stories():
    entries = {}
    titles = set()
    for row in (ASSETS / "stories.tsv").read_text(encoding="utf-8").splitlines():
        code, title, body, source = row.split("\t")
        require(code.isascii() and code.isalpha() and code not in entries, code)
        require(title and title not in titles and len(source) > 20, code)
        require(len(body.split()) >= 20 and body not in entries.values(), code)
        entries[code] = body
        titles.add(title)
    return entries


def render(entries, model):
    from piper_tts import PiperVoice, SynthesisConfig

    for path, digest in [(model, MODEL), (Path(str(model) + ".json"), CONFIG)]:
        require(hashlib.sha256(path.read_bytes()).hexdigest() == digest, f"Unexpected voice file {path}")
    voice = PiperVoice.load(model)
    settings = SynthesisConfig(sentence_silence=0.16, noise_scale=0.5, noise_w_scale=0.4)
    AUDIO.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory() as temporary:
        for code, body in entries.items():
            speech = io.BytesIO()
            with wave.open(speech, "wb") as target:
                voice.synthesize_wav(body.replace(r"\n", " "), target, syn_config=settings)
            output = Path(temporary) / f"{code}.ogg"
            subprocess.run([
                "ffmpeg", "-v", "error", "-i", "pipe:0", "-ar", "16000", "-ac", "1",
                "-c:a", "libopus", "-application", "voip", "-b:a", "16k", "-vbr", "off",
                "-metadata", f"transcript={signature(body)}", str(output),
            ], input=speech.getvalue(), check=True)
            (AUDIO / output.name).write_bytes(output.read_bytes())


def validate(entries):
    catalog = (ASSETS / "constellations.tsv").read_text(encoding="utf-8").splitlines()
    require(len(entries) == 88 and set(entries) == {row.split("\t")[0] for row in catalog}, "Missing story")
    require({path.stem for path in AUDIO.glob("*.ogg")} == set(entries), "Narration coverage")
    seconds = 0.0
    size = 0
    for code, body in entries.items():
        path = AUDIO / f"{code}.ogg"
        size += path.stat().st_size
        probe = subprocess.check_output([
            "ffprobe", "-v", "error", "-show_streams", "-of", "json", str(path),
        ])
        stream, = json.loads(probe)["streams"]
        require(stream["codec_name"] == "opus" and stream["channels"] == 1, code)
        require(stream["tags"]["transcript"] == signature(body), f"Stale recording for {code}")
        duration = float(stream["duration"])
        require(5 < duration < 35, f"Check duration for {code}")
        seconds += duration
        samples = subprocess.check_output([
            "ffmpeg", "-v", "error", "-xerror", "-i", str(path), "-ar", "8000", "-f", "u8", "-",
        ])
        require(abs(len(samples) / 8000 - duration) < 0.1, f"Truncated audio for {code}")
        require(max(samples) - min(samples) > 40, f"Silent audio for {code}")
    require(size < 3 * 1024 * 1024, "Audio exceeds 3 MiB")
    print(f"{len(entries)} stories, {seconds:.1f} seconds, {size} bytes of audio")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", type=Path, help="Rebuild using the local Piper model (.onnx)")
    options = parser.parse_args()
    stories = read_stories()
    if options.model:
        render(stories, options.model)
    validate(stories)
