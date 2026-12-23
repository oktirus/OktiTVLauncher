"""Extract, color-match, foot-register and pack 20 real preening keyframes.

Uses the original 8-pose sheet (owl-preen-frames-raw.jpg) plus two targeted bridge sheets
(owl-preen-bridge-a-raw.jpg, owl-preen-bridge-b-raw.jpg) to fill ALL 20 reserved preen
slots (52..71) in effect-owl_post-poses.webp with zero extra RAM and zero alpha-morphing.
Pure Pillow implementation so it runs in the standard workspace Python environment.
"""
import argparse
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

CELL = 256
TILE = 144
COLUMNS, ROWS = 9, 8
PREEN_ROW = 52
PREEN_SLOTS = 20

# Ordered 20-frame sequence verified against pixel MAE and visual inspection:
#   0..10  smooth entry (head turn 0->45°, wing lift 0->100%, beak meets upper rim)
#   11     low-check / upper touch (B0)
#   12..16 deep preen & combing progression (F4 -> A7 -> B1 -> F5 -> F6)
#   17     comb release (B2)
#   18..19 head-lifted wing checks (B3 -> F7)
SEQUENCE_NAMES = (
    "F0", "A0", "A1", "F1", "A2",
    "A3", "F2", "A4", "A5", "A6",
    "F3", "B0", "F4", "A7", "B1",
    "F5", "F6", "B2", "B3", "F7",
)


def chroma_key_green_with_despill(img: Image.Image, low_g: float = 14.0, high_g: float = 88.0) -> Image.Image:
    """Color-difference chroma keying + analytical un-premultiply + green despill."""
    rgb = img.convert("RGB")
    w, h = rgb.size
    data = rgb.tobytes()

    def px(x: int, y: int):
        i = (y * w + x) * 3
        return data[i], data[i + 1], data[i + 2]

    corners = [px(0, 0), px(w - 1, 0), px(0, h - 1), px(w - 1, h - 1)]
    bg_r = sum(c[0] for c in corners) / 4.0
    bg_g = sum(c[1] for c in corners) / 4.0
    bg_b = sum(c[2] for c in corners) / 4.0

    out = bytearray(w * h * 4)
    for idx in range(w * h):
        si = idx * 3
        r, g, b = data[si], data[si + 1], data[si + 2]
        rb_max = r if r > b else b
        greenness = g - rb_max
        if greenness >= high_g:
            continue
        di = idx * 4
        if greenness <= low_g:
            if greenness > 4 and g > rb_max:
                ng = int(round(rb_max + (greenness - 4) * 0.25))
                out[di], out[di + 1], out[di + 2], out[di + 3] = r, ng, b, 255
            else:
                out[di], out[di + 1], out[di + 2], out[di + 3] = r, g, b, 255
            continue

        t = (high_g - greenness) / (high_g - low_g)
        alpha_f = max(0.0, min(1.0, t ** 1.15))
        a = int(round(alpha_f * 255))
        if a <= 4:
            continue

        inv = 1.0 - alpha_f
        ur = max(0.0, min(255.0, (r - bg_r * inv) / alpha_f))
        ub = max(0.0, min(255.0, (b - bg_b * inv) / alpha_f))
        # Clamp green to max(ur, ub) on semi-transparent feather fringes to eliminate green halo.
        ug = max(0.0, min(max(ur, ub), (g - bg_g * inv) / alpha_f))
        out[di] = int(round(ur))
        out[di + 1] = int(round(ug))
        out[di + 2] = int(round(ub))
        out[di + 3] = a
    return Image.frombytes("RGBA", (w, h), bytes(out))


def measure_owl(img: Image.Image):
    """Return (bbox, foot_cx, foot_y) for an RGBA owl image."""
    solid = img.getchannel("A").point(lambda v: 255 if v >= 48 else 0)
    bbox = solid.getbbox()
    if bbox is None:
        raise ValueError("Empty owl alpha mask")
    x0, y0, x1, y1 = bbox
    fh = max(4, int(round((y1 - y0) * 0.10)))
    fb = solid.crop((x0, y1 - fh, x1, y1)).getbbox()
    foot_cx = x0 + (fb[0] + fb[2]) / 2.0
    return bbox, foot_cx, float(y1)


def measure_left_body(img: Image.Image) -> float:
    """Left flank X (median of lower-body rows y=0.55..0.82) unaffected by raised right wing."""
    solid = img.getchannel("A").point(lambda v: 255 if v >= 48 else 0)
    x0, y0, x1, y1 = solid.getbbox()
    h = y1 - y0
    lefts = []
    for y in range(int(y0 + h * 0.55), int(y0 + h * 0.82)):
        row = solid.crop((0, y, img.width, y + 1)).getbbox()
        if row is not None:
            lefts.append(row[0])
    lefts.sort()
    return float(lefts[len(lefts) // 2])


def channel_stats(img: Image.Image, y_lo_frac: float = 0.45, y_hi_frac: float = 0.85):
    """Mean and std of R, G, B on opaque pixels inside the chest/belly band."""
    w, h = img.size
    y0, y1 = int(h * y_lo_frac), int(h * y_hi_frac)
    px = img.crop((0, y0, w, y1)).tobytes()
    sums = [0.0, 0.0, 0.0]
    sq = [0.0, 0.0, 0.0]
    n = 0
    for i in range(0, len(px), 4):
        if px[i + 3] >= 220:
            r, g, b = px[i], px[i + 1], px[i + 2]
            sums[0] += r; sums[1] += g; sums[2] += b
            sq[0] += r * r; sq[1] += g * g; sq[2] += b * b
            n += 1
    means = [s / n for s in sums]
    stds = [max(1.0, (q / n - m * m) ** 0.5) for q, m in zip(sq, means)]
    return means, stds


def apply_color_match(img: Image.Image, src_stats, dst_stats) -> Image.Image:
    """Gentle per-channel luminance/white-balance match from generated sheet to REST."""
    src_m, src_s = src_stats
    dst_m, dst_s = dst_stats
    gains = [1.0 + 0.65 * (ds / ss - 1.0) for ss, ds in zip(src_s, dst_s)]
    lut = []
    for c in range(3):
        g = gains[c]
        sm, dm = src_m[c], dst_m[c]
        lut.append([max(0, min(255, int(round((v - sm) * g + dm)))) for v in range(256)])
    data = bytearray(img.tobytes())
    l0, l1, l2 = lut
    for i in range(0, len(data), 4):
        if data[i + 3] > 0:
            data[i] = l0[data[i]]
            data[i + 1] = l1[data[i + 1]]
            data[i + 2] = l2[data[i + 2]]
    return Image.frombytes("RGBA", img.size, bytes(data))


def _place_in_256(cell: Image.Image, scale: float, target_fcx: float, target_fy: float) -> Image.Image:
    nw = max(1, int(round(cell.width * scale)))
    nh = max(1, int(round(cell.height * scale)))
    scaled = cell.resize((nw, nh), Image.LANCZOS)
    _, s_fcx, s_fy = measure_owl(scaled)
    dx = int(round(target_fcx - s_fcx))
    dy = int(round(target_fy - s_fy))
    canvas = Image.new("RGBA", (CELL, CELL), (0, 0, 0, 0))
    canvas.alpha_composite(scaled, (dx, dy))
    return canvas


def _refine_lower_body_shift(img: Image.Image, ref: Image.Image) -> Image.Image:
    """Sub-pixel integer nudge (-2..+2 px X, -1..+1 px Y) to lock the talons onto REST."""
    y0, y1 = 196, 244
    x0, x1 = 60, 198
    ref_a = ref.getchannel("A").crop((x0, y0, x1, y1)).tobytes()
    best_score = None
    best_shift = (0, 0)
    for dy in (-1, 0, 1):
        for dx in (-2, -1, 0, 1, 2):
            cur_a = img.getchannel("A").crop((x0 - dx, y0 - dy, x1 - dx, y1 - dy)).tobytes()
            score = sum(abs(a - b) for a, b in zip(ref_a, cur_a))
            if best_score is None or score < best_score:
                best_score = score
                best_shift = (dx, dy)
    if best_shift == (0, 0):
        return img
    canvas = Image.new("RGBA", (CELL, CELL), (0, 0, 0, 0))
    canvas.alpha_composite(img, best_shift)
    return canvas


def extract_sheet_cells(path: Path, cols: int, rows: int) -> list[Image.Image]:
    cut = chroma_key_green_with_despill(Image.open(path))
    w, h = cut.size
    cw, ch = w // cols, h // rows
    return [cut.crop((c * cw, r * ch, (c + 1) * cw, (r + 1) * ch)) for r in range(rows) for c in range(cols)]


def extract_preen_tiles(raw_sheet_path: Path, rig_atlas_path: Path,
                        bridge_a_path: Path | None = None,
                        bridge_b_path: Path | None = None) -> list[Image.Image]:
    """Return 8 (legacy) or 20 (with bridge A & B) aligned 144x144 RGBA tiles."""
    rig = Image.open(rig_atlas_path).convert("RGBA")
    rest_256 = rig.crop((0, 0, CELL, CELL))
    rest_bbox, rest_fcx, rest_fy = measure_owl(rest_256)
    rest_h = rest_bbox[3] - rest_bbox[1]
    dst_stats = channel_stats(rest_256)

    orig_cells = extract_sheet_cells(raw_sheet_path, 4, 2)
    orig_c0_h = measure_owl(orig_cells[0])[0][3] - measure_owl(orig_cells[0])[0][1]
    orig_scale = rest_h / float(orig_c0_h)
    orig_c0_256 = _place_in_256(orig_cells[0], orig_scale, rest_fcx, rest_fy)
    orig_stats = channel_stats(orig_c0_256)

    orig_256 = [rest_256]
    for cell in orig_cells[1:]:
        aligned = _refine_lower_body_shift(_place_in_256(cell, orig_scale, rest_fcx, rest_fy), rest_256)
        orig_256.append(apply_color_match(aligned, orig_stats, dst_stats))

    if bridge_a_path is None or bridge_b_path is None or not bridge_a_path.exists() or not bridge_b_path.exists():
        frames_256 = orig_256
    else:
        ba_cells = extract_sheet_cells(bridge_a_path, 4, 2)
        ba_c0_h = measure_owl(ba_cells[0])[0][3] - measure_owl(ba_cells[0])[0][1]
        ba_scale = rest_h / float(ba_c0_h)
        ba_c0_256 = _place_in_256(ba_cells[0], ba_scale, rest_fcx, rest_fy)
        ba_stats = channel_stats(ba_c0_256)
        ba_256 = [
            apply_color_match(
                _refine_lower_body_shift(_place_in_256(cell, ba_scale, rest_fcx, rest_fy), rest_256),
                ba_stats, dst_stats
            )
            for cell in ba_cells
        ]

        bb_cells = extract_sheet_cells(bridge_b_path, 2, 2)
        ref_preen_h = sum(measure_owl(orig_256[k])[0][3] - measure_owl(orig_256[k])[0][1] for k in (3, 4, 5, 6)) / 4.0
        bb_h = sum(measure_owl(c)[0][3] - measure_owl(c)[0][1] for c in bb_cells[:3]) / 3.0
        bb_scale = ref_preen_h / bb_h
        bb_c0_256 = _place_in_256(bb_cells[0], bb_scale, rest_fcx, rest_fy)
        bb_stats = channel_stats(bb_c0_256)
        bb_256 = [
            apply_color_match(
                _refine_lower_body_shift(_place_in_256(cell, bb_scale, rest_fcx, rest_fy), rest_256),
                bb_stats, dst_stats
            )
            for cell in bb_cells
        ]

        lookup = {f"F{i}": orig_256[i] for i in range(8)}
        lookup.update({f"A{i}": ba_256[i] for i in range(8)})
        lookup.update({f"B{i}": bb_256[i] for i in range(4)})
        frames_256 = [lookup[name] for name in SEQUENCE_NAMES]

    tiles = []
    for idx, frame_256 in enumerate(frames_256):
        tile = frame_256.resize((TILE, TILE), Image.LANCZOS)
        alpha_bbox = tile.getchannel("A").getbbox()
        if alpha_bbox is None or alpha_bbox[0] == 0 or alpha_bbox[1] == 0 or alpha_bbox[2] == TILE or alpha_bbox[3] == TILE:
            raise ValueError(f"Preen tile {idx} touches a tile boundary: {alpha_bbox}")
        tiles.append(tile)
    return tiles


def save_dual_backdrop_qa(tiles: list[Image.Image], out_path: Path, cols: int = 10):
    """Render checkerboard + dark TV UI (#0b1a22) QA sheet (chroma-sprite-cutout step 4)."""
    rows = (len(tiles) + cols - 1) // cols
    qa = Image.new("RGB", (TILE * cols, TILE * 2 * rows), (11, 26, 34))
    draw = ImageDraw.Draw(qa)
    sq = 16
    for r in range(rows):
        y0 = r * TILE * 2
        for y in range(y0, y0 + TILE, sq):
            for x in range(0, TILE * cols, sq):
                c = (190, 190, 190) if ((x // sq + (y - y0) // sq) % 2 == 0) else (150, 150, 150)
                draw.rectangle((x, y, x + sq - 1, y + sq - 1), fill=c)
    for i, tile in enumerate(tiles):
        r, c = divmod(i, cols)
        x, y0 = c * TILE, r * TILE * 2
        qa.paste(tile, (x, y0), tile)
        qa.paste(tile, (x, y0 + TILE), tile)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    qa.save(out_path)


def save_labeled_strip(tiles: list[Image.Image], names: list[str], out_path: Path, cols: int = 5):
    rows = (len(tiles) + cols - 1) // cols
    lbl_h = 24
    sheet = Image.new("RGB", (TILE * cols, (TILE + lbl_h) * rows), (11, 26, 34))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype(r"C:\Windows\Fonts\segoeuib.ttf", 14)
    except OSError:
        font = ImageFont.load_default()
    for i, (tile, name) in enumerate(zip(tiles, names)):
        r, c = divmod(i, cols)
        x, y = c * TILE, r * (TILE + lbl_h)
        sheet.paste(tile, (x, y), tile)
        draw.text((x + 6, y + TILE + 3), f"{i:02d}: {name}", fill=(216, 240, 228), font=font)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(out_path)


def splice_into_poses_atlas(poses_path: Path, tiles: list[Image.Image], out_path: Path):
    """Replace slots 52..71 in effect-owl_post-poses.webp with real keyframes."""
    atlas = Image.open(poses_path).convert("RGBA")
    if atlas.size != (TILE * COLUMNS, TILE * ROWS):
        raise ValueError(f"Unexpected poses atlas size: {atlas.size}")
    if len(tiles) not in (8, PREEN_SLOTS):
        raise ValueError(f"Expected 8 or {PREEN_SLOTS} keyframes, got {len(tiles)}")
    clear = Image.new("RGBA", (TILE, TILE), (0, 0, 0, 0))
    for i in range(PREEN_SLOTS):
        slot = PREEN_ROW + i
        x = (slot % COLUMNS) * TILE
        y = (slot // COLUMNS) * TILE
        tile = tiles[i] if i < len(tiles) else tiles[-1]
        atlas.paste(clear, (x, y))
        atlas.paste(tile, (x, y))
    # Lossless WebP prevents generational 4:2:0 chroma decay on the tiny yellow iris tiles.
    atlas.save(out_path, lossless=True, quality=90, method=6, exact=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("raw_sheet", type=Path)
    cli.add_argument("rig_atlas", type=Path)
    cli.add_argument("poses_atlas", type=Path)
    cli.add_argument("--bridge-a", type=Path, help="4x2 bridge sheet bridging F0..F3")
    cli.add_argument("--bridge-b", type=Path, help="2x2 bridge sheet bridging F3..F7")
    cli.add_argument("--qa", type=Path, help="Output dual-backdrop QA PNG")
    cli.add_argument("--strip", type=Path, help="Output labeled ordered strip PNG")
    cli.add_argument("--write", action="store_true", help="Write updated poses atlas in place")
    args = cli.parse_args()

    tiles = extract_preen_tiles(args.raw_sheet, args.rig_atlas, args.bridge_a, args.bridge_b)
    print(f"Extracted {len(tiles)} aligned 144x144 preen tiles.")
    if args.qa:
        save_dual_backdrop_qa(tiles, args.qa)
    if args.strip:
        names = list(SEQUENCE_NAMES) if len(tiles) == PREEN_SLOTS else [f"F{i}" for i in range(len(tiles))]
        save_labeled_strip(tiles, names, args.strip)
    if args.write:
        splice_into_poses_atlas(args.poses_atlas, tiles, args.poses_atlas)
        print(f"Wrote {len(tiles)} frames into {args.poses_atlas}")


if __name__ == "__main__":
    main()
