"""Validate the offline story collection or recreate its bundled Ogg readings."""

import argparse
from concurrent.futures import ProcessPoolExecutor
from dataclasses import dataclass
import hashlib
import io
from itertools import islice
import json
from pathlib import Path
import re
import subprocess
import tempfile
from urllib.parse import urlsplit
import wave

ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets"
AUDIO = ASSETS.parents[1] / "offline/assets/narration"
MODEL = "6f52a751e2349abe7a76735eb09dc1875298c77ea2342ffd2fef79ff81b87f22"
CONFIG = "141d612cc0a95ed7efc1ca936b845c2364967f2e9217c5dbfcf69fc4d6c65860"

CRC = []
for value in range(256):
    value <<= 24
    for _ in range(8):
        value = value << 1 ^ (0x104C11DB7 if value >> 31 else 0)
    CRC.append(value)


@dataclass(frozen=True)
class Story:
    code: str
    slug: str
    title: str
    body: str
    source: str
    address: str

    @property
    def recording(self):
        return f"{self.code}-{self.slug}"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def signature(body):
    return hashlib.sha256(body.encode("utf-8")).hexdigest()


def read_stories(path=ASSETS / "stories.tsv"):
    entries = {}
    titles = set()
    bodies = set()
    for number, row in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
        fields = row.split("\t")
        require(len(fields) == 6, f"{path.name} line {number} has the wrong number of columns")
        story = Story(*fields)
        key = story.recording
        require(re.fullmatch(r"[A-Za-z]{3}", story.code), key)
        require(re.fullmatch(r"[a-z0-9]+(?:-[a-z0-9]+)*", story.slug) and key not in entries, key)
        require(story.title and (story.code, story.title) not in titles, key)
        paragraphs = story.body.split(r"\n\n")
        require(len(paragraphs) >= 2 and all(part.strip() for part in paragraphs)
                and len(story.body.split()) >= 80 and story.body not in bodies,
                f"Story needs a distinct, substantial account: {key}")
        if story.slug == "chapter":
            headings = [part[3:] for part in paragraphs if part.startswith("## ")]
            prose = [part for part in paragraphs if not part.startswith("## ")]
            require(len(headings) >= 4 and len(headings) == len(set(headings))
                    and all(title.strip() for title in headings)
                    and len(prose) >= 12 and sum(len(part.split()) for part in prose) >= 650,
                    f"Chapter must have a sustained narrative and distinct sections: {key}")
        address = urlsplit(story.address)
        require(story.source.strip() and address.scheme == "https" and address.hostname and not address.username, key)
        entries[key] = story
        titles.add((story.code, story.title))
        bodies.add(story.body)
    return entries


def matches_recording(path, story):
    if not path.is_file():
        return False
    recording = path.read_bytes()
    return recording.startswith(b"OggS") and signature(story.body).encode("ascii") in recording


def checksum(page):
    crc = 0
    for byte in page:
        crc = (crc << 8 & 0xFFFFFFFF) ^ CRC[crc >> 24 ^ byte]
    return crc


def pages(recording):
    """Yield the header, packets and segment sizes of each Ogg page."""
    start = 0
    while start < len(recording):
        require(recording[start:start + 4] == b"OggS", "Damaged Ogg page")
        body = start + 27 + recording[start + 26]
        sizes = recording[start + 27:body]
        end = body + sum(sizes)
        yield recording[start:start + 27], sizes, recording[body:end]
        start = end


def packets(sizes, body):
    require(max(sizes) < 255, "An audio packet spans several segments")
    start = 0
    for size in sizes:
        yield body[start:start + size]
        start += size


def is_plain(recording):
    return all(packet[0] & 3 == 0 for _, sizes, body in islice(pages(recording), 2, None)
               for packet in packets(sizes, body))


def plain_packet(packet):
    if packet[0] & 3 == 0:
        return packet
    require(packet[0] & 3 == 3 and packet[1] & 63 == 1, "Expected one frame in each audio packet")
    start, padding = 2, 0
    if packet[1] & 64:
        while packet[start] == 255:
            padding += 254
            start += 1
        padding += packet[start]
        start += 1
    return bytes([packet[0] & 252]) + packet[start:len(packet) - padding]


def plain_recording(recording):
    """Store each frame without padding: Android 8 and 9 misread the frame count of padded packets."""
    output = bytearray()
    for index, (header, sizes, body) in enumerate(pages(recording)):
        if index >= 2:
            plain = [plain_packet(packet) for packet in packets(sizes, body)]
            sizes, body = bytes(map(len, plain)), b"".join(plain)
        page = bytearray(header + sizes + body)
        page[22:26] = bytes(4)
        page[22:26] = checksum(page).to_bytes(4, "little")
        output += page
    return bytes(output)


def initialize_voice(model):
    import onnxruntime as ort
    from piper_tts import PiperVoice
    from piper_tts.config import PiperConfig
    from piper_tts.voice import ESPEAK_DATA_DIR

    # Keep each process on one inference thread so parallel recordings do not oversubscribe the host.
    options = ort.SessionOptions()
    options.intra_op_num_threads = 1
    config = PiperConfig.from_dict(json.loads(Path(f"{model}.json").read_text(encoding="utf-8")))
    global voice
    voice = PiperVoice(
        config=config, session=ort.InferenceSession(str(model), sess_options=options,
                                                   providers=["CPUExecutionProvider"]),
        espeak_data_dir=ESPEAK_DATA_DIR, download_dir=model.parent,
    )


def render_story(task):
    from piper_tts import SynthesisConfig

    story, temporary = task
    settings = SynthesisConfig(sentence_silence=0.16, noise_scale=0.5, noise_w_scale=0.4)
    speech = io.BytesIO()
    if story.slug == "chapter":
        sections = story.body.split(r"\n\n")
        text = " ".join(section[3:] + "." if section.startswith("## ") else section for section in sections)
    else:
        text = story.body.replace(r"\n", " ")
    with wave.open(speech, "wb") as target:
        voice.synthesize_wav(text, target, syn_config=settings)
    output = temporary / f"{story.recording}.ogg"
    subprocess.run([
        "ffmpeg", "-v", "error", "-i", "pipe:0", "-ar", "16000", "-ac", "1",
        "-c:a", "libopus", "-application", "voip", "-b:a", "16k", "-vbr", "off",
        "-metadata", f"transcript={signature(story.body)}", str(output),
    ], input=speech.getvalue(), check=True)
    output.write_bytes(plain_recording(output.read_bytes()))
    output.replace(AUDIO / output.name)


def render(entries, model, jobs=1):
    for path, digest in [(model, MODEL), (Path(str(model) + ".json"), CONFIG)]:
        require(hashlib.sha256(path.read_bytes()).hexdigest() == digest, f"Unexpected voice file: {path}")
    AUDIO.mkdir(exist_ok=True)
    pending = [story for story in entries.values() if not matches_recording(AUDIO / f"{story.recording}.ogg", story)]
    if not pending:
        return
    with tempfile.TemporaryDirectory(prefix=".narration-", dir=ASSETS.parents[3]) as temporary:
        tasks = [(story, Path(temporary)) for story in pending]
        with ProcessPoolExecutor(max_workers=jobs, initializer=initialize_voice, initargs=(model,)) as workers:
            for _ in workers.map(render_story, tasks):
                pass


def validate(entries, quick=False):
    catalog = (ASSETS / "constellations.tsv").read_text(encoding="utf-8").splitlines()
    codes = {row.split("\t")[0] for row in catalog}
    require({story.code for story in entries.values()} == codes, "Some constellations have no story")
    require({story.code for story in entries.values() if story.slug == "chapter"} == codes,
            "Some constellations have no chapter")
    require({path.stem for path in AUDIO.glob("*.ogg")} == set(entries), "Narration coverage differs from story coverage")
    seconds = 0.0
    size = 0
    for key, story in entries.items():
        path = AUDIO / f"{key}.ogg"
        require(matches_recording(path, story), f"Missing or stale narration: {key}")
        require(is_plain(path.read_bytes()), f"Narration that Android 8 cannot play: {key}")
        size += path.stat().st_size
        if quick:
            continue
        probe = subprocess.check_output(["ffprobe", "-v", "error", "-show_streams", "-of", "json", str(path)])
        stream, = json.loads(probe)["streams"]
        require(stream["codec_name"] == "opus" and stream["channels"] == 1, key)
        require(stream["tags"]["transcript"] == signature(story.body), f"Stale recording: {key}")
        duration = float(stream["duration"])
        require(duration > 0 and 55 < len(story.body.split()) * 60 / duration < 300,
                f"Narration timing does not match transcript length: {key}")
        seconds += duration
        samples = subprocess.check_output([
            "ffmpeg", "-v", "error", "-xerror", "-i", str(path), "-ar", "8000", "-f", "u8", "-",
        ])
        require(abs(len(samples) / 8000 - duration) < 0.1, f"Truncated audio: {key}")
        require(max(samples) - min(samples) > 40, f"Silent audio: {key}")
    timing = "" if quick else f", {seconds:.1f} seconds"
    print(f"{len(entries)} stories{timing}, {size} bytes of audio")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", type=Path, help="Render missing or changed transcripts using the local Piper model")
    parser.add_argument("--quick", action="store_true", help="Check coverage, transcript tags and packet layout without FFmpeg")
    parser.add_argument("--jobs", type=int, default=1, help="Number of parallel synthesis processes")
    options = parser.parse_args()
    if options.jobs < 1:
        parser.error("--jobs must be positive")
    stories = read_stories()
    if options.model:
        render(stories, options.model, jobs=options.jobs)
    validate(stories, quick=options.quick)
