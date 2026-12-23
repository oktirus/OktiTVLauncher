"""Bake single-image in-betweens from the original Owl Post artwork (Pillow and NumPy).

Flight is morphed between two paintings. The head turn is drawn pose by pose from
owl-rig-master.png (owl_head_turn.py) and preening uses real photographed keyframes
from owl-preen-frames-raw.jpg (owl_preen_frames.py) to avoid alpha-blend ghosting.
"""
import argparse
from pathlib import Path

import numpy as np
from PIL import Image

from owl_head_turn import HeadTurn
from owl_preen_frames import extract_preen_tiles

CELL = 256
TILE = 144
COLUMNS, ROWS = 9, 8
FLIGHT_FRAMES, LOOK_FRAMES, PREEN_FRAMES = 36, 16, 20
# Silhouette clockwise from the crown, then eyes, bill, shoulders, breast and ankles.
REST = [
    (130,25),(149,28),(162,37),(171,51),(177,69),(178,83),(191,106),(196,135),
    (189,164),(178,190),(173,211),(170,229),(156,238),(137,239),(127,228),
    (115,239),(96,237),(89,225),(86,212),(76,195),(67,176),(64,149),(66,124),
    (73,103),(83,88),(87,65),(93,47),(108,32),
    (117,55),(151,55),(133,72),(85,116),(175,117),(130,154),(111,210),(151,212),
]
# Same markers on the broadside flying body. Bring tucked talons to 19 px above the perch.
FLIGHT = [(x, y + 27) for x,y in [
    (200,63),(221,69),(232,81),(239,97),(233,113),(224,129),(212,146),(192,156),
    (170,165),(147,172),(128,185),(117,192),(105,194),(98,187),(93,192),
    (82,193),(74,185),(70,174),(66,167),(47,168),(25,166),(16,161),(31,148),
    (54,134),(77,119),(93,100),(120,81),(159,72),
    (193,98),(225,99),(213,119),(112,104),(172,135),(128,145),(83,177),(104,175),
]]
PREEN = REST.copy()
PREEN[:8] = [(131,30),(150,32),(165,42),(178,57),(181,70),(178,85),(201,102),(213,137)]
PREEN[8:11] = [(200,167),(188,193),(175,213)]
PREEN[21:28] = [(63,149),(65,124),(70,103),(82,86),(89,69),(103,47),(116,34)]
PREEN[28:34] = [(123,78),(140,82),(140,107),(80,122),(188,124),(131,157)]
BORDER = [(1,1),(128,1),(254,1),(254,128),(254,254),(128,254),(1,254),(1,128)]


def raster(image):
    pixels = np.asarray(image.convert("RGBA"), dtype=np.float32) / 255
    pixels[:, :, :3] *= pixels[:, :, 3:]
    return pixels


def radial(d2):
    return d2 * np.log(np.maximum(d2, 1e-14))


def sample(image, u, v):
    u = np.clip(u * CELL, 0, CELL - 1.001)
    v = np.clip(v * CELL, 0, CELL - 1.001)
    x, y = u.astype(int), v.astype(int)
    dx, dy = (u - x)[:, None], (v - y)[:, None]
    return ((image[y,x] * (1 - dx) + image[y,x+1] * dx) * (1 - dy)
            + (image[y+1,x] * (1 - dx) + image[y+1,x+1] * dx) * dy)


def frame(first, last, marks_a, marks_b, t):
    # Interpolate the geometry, then sample each pose in that same geometry.
    # This yields one silhouette instead of overlaying differently positioned images.
    a, b = [np.array(m + BORDER, dtype=np.float64) / CELL for m in (marks_a, marks_b)]
    controls = (1 - t) * a + t * b
    affine = np.column_stack((np.ones(len(a)), controls))
    d2 = ((controls[:,None] - controls[None,:]) ** 2).sum(axis=2)
    weights = np.linalg.solve(
        np.block([[radial(d2), affine], [affine.T, np.zeros((3,3))]]),
        np.vstack((np.column_stack((a,b)), np.zeros((3,4)))))
    axis = (np.arange(TILE) + 0.5) / TILE - 0.5 / CELL
    xx, yy = np.meshgrid(axis, axis)
    grid = np.column_stack((xx.ravel(), yy.ravel()))
    kernel = radial(((grid[:,None] - controls[None,:]) ** 2).sum(axis=2))
    maps = np.column_stack((kernel, np.ones(len(grid)), grid)) @ weights
    pixels = (1-t) * sample(first, maps[:,0], maps[:,1]) + t * sample(last, maps[:,2], maps[:,3])
    alpha = pixels[:, 3:]
    pixels[:, :3] /= np.maximum(alpha, 1e-7)
    # Suppress doubled feather fringes in the in-betweens without changing the endpoints.
    shape = np.clip((alpha - 0.16) / 0.83, 0, 1)
    alpha += 4*t*(1-t) * (shape*shape*(3 - 2*shape) - alpha)
    return Image.fromarray(np.uint8(np.clip(pixels * 255 + 0.5, 0, 255).reshape(TILE,TILE,4)))


def bake(original, output, preview):
    atlas = Image.open(original).convert("RGBA")
    rest = atlas.crop((0,0,CELL,CELL))
    fly = Image.new("RGBA",(CELL,CELL))
    fly.paste(atlas.crop((0,CELL,CELL,CELL*2)),(0,27))
    clips = [
        (fly, FLIGHT, FLIGHT_FRAMES), (None, REST, LOOK_FRAMES),
        (atlas.crop((CELL*2,0,CELL*3,CELL)), PREEN, PREEN_FRAMES),
    ]
    sheet = Image.new("RGBA",(TILE*COLUMNS,TILE*ROWS))
    still = raster(rest)
    head = HeadTurn(Image.open(Path(__file__).with_name("owl-rig-master.png")))
    preen_raw = Path(__file__).with_name("owl-preen-frames-raw.jpg")
    preen_a = Path(__file__).with_name("owl-preen-bridge-a-raw.jpg")
    preen_b = Path(__file__).with_name("owl-preen-bridge-b-raw.jpg")
    preen_tiles = extract_preen_tiles(preen_raw, original, preen_a, preen_b) if preen_raw.exists() else None
    slot = 0
    for end, marks, count in clips:
        last = None if end is None else raster(end)
        for i in range(count):
            t = i / (count - 1)
            if marks is PREEN and preen_tiles is not None:
                image = preen_tiles[i] if i < len(preen_tiles) else preen_tiles[-1]
            elif last is None:
                pose = head.cell(t, still) if i else still
                image = frame(pose, pose, REST, REST, 0)
            else:
                image = frame(still, last, REST, marks, t)
            alpha = image.getchannel("A").getbbox()
            if alpha is None or alpha[0] == 0 or alpha[1] == 0 or alpha[2] == TILE or alpha[3] == TILE:
                raise ValueError(f"Frame {slot} touches a tile boundary: {alpha}")
            sheet.paste(image,(slot % COLUMNS * TILE, slot // COLUMNS * TILE))
            slot += 1
    if slot != COLUMNS*ROWS:
        raise ValueError(f"Expected {COLUMNS*ROWS} tiles, baked {slot}")
    sheet.save(output,lossless=True,quality=90,method=6,exact=True)
    if preview:
        swatches = Image.new("RGBA",(TILE*8,TILE*3),"#121e2a")
        for row, slots in enumerate(((0,5,10,15,20,25,30,35),(36,38,40,42,44,46,49,51),(52,55,57,60,63,66,68,71))):
            for col, j in enumerate(slots):
                x,y=j%COLUMNS*TILE,j//COLUMNS*TILE
                swatches.alpha_composite(sheet.crop((x,y,x+TILE,y+TILE)),(col*TILE,row*TILE))
        swatches.convert("RGB").save(preview,quality=95)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("original", type=Path)
    cli.add_argument("output", type=Path)
    cli.add_argument("--preview", type=Path)
    args = cli.parse_args()
    bake(args.original, args.output, args.preview)
