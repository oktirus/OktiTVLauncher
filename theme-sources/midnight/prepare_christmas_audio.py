"""Prepare the full vocal recordings and holiday UI cues from CREDITS.txt."""

from argparse import ArgumentParser
from pathlib import Path
from shutil import copyfile
import subprocess

RATE = 32000
OUT = Path(__file__).resolve().parent / "assets/audio"
NEW_CAROLS = ("sviatyi-vechir.mp3", "oi-vysoko.mp3", "shcho-to-za-predivo.mp3",
              "boh-rozhdaietsia.mp3", "nebo-i-zemlia.mp3")
ENCODE = ("nova-radist.mp3", "dobryi-vechir.mp3", "silent-night.ogg", *NEW_CAROLS)
PRESERVE_MP3 = ("carol-of-the-bells", "jingle-bells")


def ffmpeg(*args):
    subprocess.run(["ffmpeg", "-v", "error", "-y", *map(str, args)], check=True)


def prepare_vocals(sources):
    for filename in ENCODE:
        source = sources / filename
        ffmpeg("-i", source, "-map_metadata", "-1",
               "-af", "loudnorm=I=-21:TP=-2:LRA=10", "-ar", "44100",
               "-c:a", "libvorbis", "-q:a", "4", OUT / f"{source.stem}.ogg")
    for name in PRESERVE_MP3:
        copyfile(sources / f"{name}.mp3", OUT / f"{name}.mp3")


def recorded_cues(sources):
    navigation_cues(sources)
    ffmpeg("-ss", 0.088, "-i", sources / "santa.ogg", "-t", 0.39, "-ac", 1, "-ar", RATE,
           "-af", "highpass=f=350,lowpass=f=6300,volume=-8dB,"
                  "afade=d=0.012,afade=t=out:st=0.325:d=0.065",
           "-c:a", "pcm_s16le", OUT / "confirm.wav")

    clip = "[0:a]aresample=32000,aformat=channel_layouts=mono,atrim=start=0.088:duration=0.39,asetpts=PTS-STARTPTS"
    ffmpeg("-i", sources / "330415.mp3", "-filter_complex",
           clip + ",asplit=3[a][b][c];"
           "[a]volume=0.66[a1];"
           "[b]asetrate=40000,aresample=32000,adelay=96,volume=0.53[b1];"
           "[c]asetrate=48000,aresample=32000,adelay=202,volume=0.43[c1];"
           "[a1][b1][c1]amix=inputs=3:normalize=0,alimiter=limit=0.56:level=0",
           "-c:a", "pcm_s16le", OUT / "midnight-christmas_star-confirm.wav")
    ffmpeg("-i", sources / "110641.mp3", "-ac", 1, "-ar", RATE,
           "-af", "highpass=f=110,atempo=1.28,volume=-2dB,afade=d=0.015,afade=t=out:st=1.88:d=0.20",
           "-c:a", "pcm_s16le", OUT / "midnight-midnight_express-confirm.wav")


def navigation_cues(sources):
    # A complete isolated strike up to the next hit. Keep the metallic decay audible.
    bell = OUT / "focus.wav"
    ffmpeg("-ss", 0.148, "-t", 0.50, "-i", sources / "bronze-bell.ogg", "-ac", 1, "-ar", RATE,
           "-af", "highpass=f=440,lowpass=f=8500,volume=3dB,afade=d=0.006,"
                  "afade=t=out:st=0.36:d=0.14",
           "-c:a", "pcm_s16le", bell)
    chime = OUT / "chime.wav"
    ffmpeg("-i", bell, "-ss", 0.735, "-t", 0.63, "-i", sources / "windchime.ogg",
           "-filter_complex", "[1:a]aresample=32000,aformat=channel_layouts=mono,"
                              "highpass=f=540,volume=0.52,afade=d=0.022,"
                              "afade=t=out:st=0.46:d=0.17,adelay=24[chimes];"
                              "[0:a][chimes]amix=inputs=2:normalize=0,alimiter=limit=0.62:level=0",
           "-c:a", "pcm_s16le", chime)
    copyfile(chime, OUT / "midnight-christmas_star-focus.wav")
    ffmpeg("-i", bell, "-ss", 5.2, "-t", 0.71, "-i", sources / "719561.mp3",
           "-filter_complex", "[1:a]aresample=32000,aformat=channel_layouts=mono,"
                              "highpass=f=190,lowpass=f=4200,volume=9dB,"
                              "afade=d=0.045,afade=t=out:st=0.46:d=0.25[wind];"
                              "[0:a][wind]amix=inputs=2:normalize=0",
           "-c:a", "pcm_s16le", OUT / "midnight-christmas_blizzard-focus.wav")


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("source_dir", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--vocals-only", action="store_true")
    mode.add_argument("--cues-only", action="store_true")
    mode.add_argument("--navigation-only", action="store_true")
    args = parser.parse_args()
    if args.navigation_only:
        navigation_cues(args.source_dir)
        return
    if not args.cues_only:
        prepare_vocals(args.source_dir)
    if not args.vocals_only:
        recorded_cues(args.source_dir)


if __name__ == "__main__":
    main()
