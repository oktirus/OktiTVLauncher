"""Render original instrumental arrangements and cues from note data."""
from array import array
from functools import lru_cache
from math import exp, pi, sin
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import wave

RATE = 32000
OUT = Path(__file__).resolve().parent / "assets/audio"
SEMITONES = dict(zip("CDEFGAB", (0, 2, 4, 5, 7, 9, 11)))
VOICES = {
    "bell": ((1, .70, 2.4), (2.01, .24, 4), (3.47, .10, 6), (5.2, .05, 8)),
    "keys": ((1, .76, 2.1), (2.0, .21, 4), (3.0, .10, 6), (4.0, .04, 8)),
    "warm": ((1, .82, 1.5), (2.0, .13, 2.1), (3.0, .06, 3.0)),
}


@lru_cache(maxsize=140)
def tone(note, count, voice):
    pitch = SEMITONES[note[0]] + 12 * (int(note[-1]) + 1)
    pitch += 1 if "#" in note else -1 if "b" in note else 0
    omega = 2 * pi * 440 * 2 ** ((pitch - 69) / 12)
    partials = VOICES[voice]
    attack = .032 if voice == "warm" else .008
    return array("f", (
        min(1, t / attack) * min(1, (count - i) / (RATE * .075))
        * sum(level * sin(omega * ratio * t) * exp(-decay * t)
              for ratio, level, decay in partials)
        for i in range(count)
        for t in [i / RATE]
    ))


class Mix:
    def __init__(self, seconds):
        self.left = array("f", [0]) * round(RATE * seconds)
        self.right = array("f", [0]) * len(self.left)

    def note(self, when, note, length, gain, voice="keys", pan=0.0):
        start = round(RATE * when)
        samples = tone(note, round(RATE * length), voice)
        volume_l, volume_r = gain * (1 - pan * .34), gain * (1 + pan * .34)
        for i, value in enumerate(samples):
            pos = start + i
            if pos >= len(self.left):
                break
            self.left[pos] += value * volume_l
            self.right[pos] += value * volume_r

    def write(self, path):
        peak = max(max(map(abs, self.left)), max(map(abs, self.right)))
        gain = .66 / peak
        data = array("h")
        release = min(RATE * .72, len(self.left) * .4)
        for i, (left, right) in enumerate(zip(self.left, self.right)):
            edge = min(1, i / (RATE * .035), (len(self.left) - i) / release)
            data.extend((round(left * gain * edge * 32767), round(right * gain * edge * 32767)))
        with wave.open(str(path), "wb") as stream:
            stream.setparams((2, 2, RATE, 0, "NONE", "not compressed"))
            stream.writeframes(data.tobytes())


def shchedryk():
    beat = .50
    mix = Mix(51)
    bass = ("G2", "Eb3", "C3", "D3")
    for bar in range(32):
        when = bar * 3 * beat
        for slot, (offset, note) in enumerate(zip((0, .5, 1, 2), ("Bb5", "C6", "Bb5", "G5"))):
            mix.note(when + offset * beat, note, .85, (.34, .22, .28, .25)[slot], "bell", -.2)
            if 8 <= bar < 24:
                mix.note(when + offset * beat + .022, note.replace("5", "4").replace("6", "5"),
                         .85, .14, "keys", .2)
        if bar > 2:
            root = bass[bar // 2 % 4] if bar < 30 else "G2"
            mix.note(when, root, 1.45, .26, "warm")
            mix.note(when + beat, ("D4", "Bb3", "G3", "A3")[bar // 2 % 4],
                     .95, .12, "keys", .34)
        if bar in (8, 16, 24):
            mix.note(when + 2 * beat, "G6", 1.6, .12, "bell", .34)
    mix.note(48, "G5", 2.7, .37, "bell")
    return mix


SONGS = {
    "jingle-bells": (
        .35, 4,
        "E5 E5 E5:2 E5 E5 E5:2 E5 G5 C5 D5 E5:4 "
        "F5 F5 F5 F5 F5 E5 E5 E5 E5 D5 D5 E5 D5:2 G5:2 "
        "E5 E5 E5:2 E5 E5 E5:2 E5 G5 C5 D5 E5:4 "
        "F5 F5 F5 F5 F5 E5 E5 E5 G5 G5 F5 D5 C5:4",
        ("C3 G3 E4", "C3 G3 E4", "C3 G3 E4", "C3 G3 E4",
         "F3 C4 A4", "C3 G3 E4", "G2 D3 B3", "G2 D3 B3",
         "C3 G3 E4", "C3 G3 E4", "C3 G3 E4", "C3 G3 E4",
         "F3 C4 A4", "C3 G3 E4", "G2 D3 B3", "C3 G3 E4"),
        2,
    ),
    "auld-lang-syne": (
        .50, 4,
        "G4 C5:1.5 C5:.5 C5 E5 D5:1.5 C5:.5 D5 E5 "
        "C5:1.5 C5:.5 E5 G5 A5:3 A5 G5:1.5 E5:.5 E5 C5 "
        "D5:1.5 C5:.5 D5 E5 C5:1.5 A4:.5 A4 G4 C5:3 "
        "A5 G5:1.5 E5:.5 E5 C5 D5:1.5 C5:.5 D5 A5 G5:1.5 E5:.5 E5 G5 "
        "A5:3 A5 G5:1.5 E5:.5 E5 C5 D5:1.5 C5:.5 D5 E5 C5:1.5 A4:.5 A4 G4 C5:3",
        ("C3 G3 E4", "G2 D3 G4", "C3 G3 E4", "F3 C4 A4",
         "C3 G3 E4", "G2 D3 B3", "A2 E3 C4", "C3 G3 E4"),
        2,
    ),
}


def carol(beat, meter, melody, chords, verses):
    scoring = []
    position = 0.0
    for event in melody.split():
        note, _, duration = event.partition(":")
        length = float(duration) if duration else 1.0
        scoring.append((position, note, length))
        position += length
    mix = Mix(beat * (position * verses + 5))
    for verse in range(verses):
        origin = verse * position
        for i, (offset, note, length) in enumerate(scoring):
            when = (origin + offset + (i % 3 - 1) * .018) * beat + .035
            mix.note(when, note, min(2.4, length * beat + .47), .36, "keys", -.19)
            if verse or i % 4 == 0:
                mix.note(when + .025, note, min(1.4, length * beat + .32), .13, "bell", .36)
        for bar, offset in enumerate(range(1, int(position), meter)):
            chord = chords[bar % len(chords)].split()
            for step, note in enumerate((chord[0], chord[1], chord[2], chord[1])):
                tick = offset + step
                if tick >= position - 1:
                    break
                mix.note((origin + tick) * beat, note, 1.3, .21 if step == 0 else .13, "warm", .2)
    return mix


def main():
    (OUT / "runner").mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(prefix="midnight-audio-") as temp:
        wave_file = Path(temp) / "track.wav"
        for name in ("shchedryk", *SONGS):
            track = shchedryk() if name == "shchedryk" else carol(*SONGS[name])
            track.write(wave_file)
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(wave_file),
                            "-c:a", "libvorbis", "-q:a", "4", str(OUT / f"{name}.ogg")], check=True)
    cues = {
        "focus": ("E6",), "chime": ("D5", "G5"), "confirm": ("C5", "G5", "C6"),
        "runner/start": ("G4", "C5", "E5"), "runner/jump": ("C6", "G6"),
        "runner/slide": ("G4", "E4"), "runner/hit": ("D4", "Bb3"),
        "runner/point": ("E6", "G6"), "runner/hero": ("G5", "D6"),
    }
    for name, notes in cues.items():
        cue = Mix(.28 + .045 * len(notes))
        for i, note in enumerate(notes):
            cue.note(i * .055, note, .24, .45 / (1 + i * .15), "bell" if name != "runner/hit" else "keys")
        cue.write(OUT / f"{name}.wav")


if __name__ == "__main__":
    main()
