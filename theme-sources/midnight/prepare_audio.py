"""Render the original runner cues. Use prepare_christmas_audio.py for the theme audio."""
from array import array
from functools import lru_cache
from math import exp, pi, sin
from pathlib import Path
import wave

RATE = 32000
OUT = Path(__file__).resolve().parent / "assets/audio"
SEMITONES = dict(zip("CDEFGAB", (0, 2, 4, 5, 7, 9, 11)))
VOICES = {
    "bell": ((1, .70, 2.4), (2.01, .24, 4), (3.47, .10, 6), (5.2, .05, 8)),
    "keys": ((1, .76, 2.1), (2.0, .21, 4), (3.0, .10, 6), (4.0, .04, 8)),
}


@lru_cache(maxsize=140)
def tone(note, count, voice):
    pitch = SEMITONES[note[0]] + 12 * (int(note[-1]) + 1)
    pitch += 1 if "#" in note else -1 if "b" in note else 0
    omega = 2 * pi * 440 * 2 ** ((pitch - 69) / 12)
    partials = VOICES[voice]
    attack = .008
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


def main():
    (OUT / "runner").mkdir(parents=True, exist_ok=True)
    cues = {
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
