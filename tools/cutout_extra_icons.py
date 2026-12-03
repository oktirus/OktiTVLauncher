#!/usr/bin/env python3
"""
Extract the 4 extra Android TV app icons (livetv, settings, playstore, playgames)
from each theme's 2x2 magenta (#FF00FF) chroma-key sheet using analytical un-premultiplication
+ magenta despill, shared-scale normalization to 256x256 RGBA WebP, and dual-backdrop QA sheets.
"""
import os
from PIL import Image, ImageDraw

OKTI_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SOURCES_DIR = os.path.join(OKTI_ROOT, "theme-sources")
QA_DIR = os.path.join(OKTI_ROOT, "verification", "icon-qa")

THEMES = [
    ("naruto", (7, 28, 39)),
    ("ghibli", (19, 33, 27)),
    ("hogwarts", (8, 16, 24)),
]
ICON_NAMES = ["livetv", "settings", "playstore", "playgames"]


def chroma_key_magenta_with_despill(img: Image.Image) -> Image.Image:
    rgb = img.convert("RGB")
    w, h = rgb.size
    src = list(rgb.getdata())

    corners = [src[0], src[w - 1], src[(h - 1) * w], src[h * w - 1]]
    bg_r = sum(c[0] for c in corners) / 4.0
    bg_g = sum(c[1] for c in corners) / 4.0
    bg_b = sum(c[2] for c in corners) / 4.0
    bg_m = min(bg_r, bg_b) - bg_g
    high_m = max(140.0, bg_m - 26.0)
    low_m = 24.0

    out = [(0, 0, 0, 0)] * (w * h)
    for idx, (r, g, b) in enumerate(src):
        rb_min = r if r < b else b
        m = rb_min - g
        if m >= high_m:
            out[idx] = (0, 0, 0, 0)
            continue
        if m <= low_m:
            if m > 12:
                cap = g + 12
                out[idx] = (min(r, cap), g, min(b, cap), 255)
            else:
                out[idx] = (r, g, b, 255)
            continue

        alpha_f = max(0.0, min(1.0, (high_m - m) / (high_m - low_m)))
        a = int(round(alpha_f * 255))
        if a <= 6:
            out[idx] = (0, 0, 0, 0)
            continue

        inv = 1.0 - alpha_f
        ur = max(0.0, min(255.0, (r - bg_r * inv) / alpha_f))
        ug = max(0.0, min(255.0, (g - bg_g * inv) / alpha_f))
        ub = max(0.0, min(255.0, (b - bg_b * inv) / alpha_f))
        if min(ur, ub) > ug + 6:
            cap = ug + 6
            ur = min(ur, cap)
            ub = min(ub, cap)
        out[idx] = (int(round(ur)), int(round(ug)), int(round(ub)), a)

    rgba = Image.new("RGBA", (w, h))
    rgba.putdata(out)
    return rgba


def make_checkerboard(w: int, h: int, tile: int = 16) -> Image.Image:
    bg = Image.new("RGBA", (w, h), (150, 150, 150, 255))
    draw = ImageDraw.Draw(bg)
    for y in range(0, h, tile):
        for x in range(0, w, tile):
            if ((x // tile) + (y // tile)) % 2 == 0:
                draw.rectangle([x, y, x + tile - 1, y + tile - 1], fill=(192, 192, 192, 255))
    return bg


def process_theme(tid: str, dark_rgb: tuple):
    sheet_path = os.path.join(SOURCES_DIR, tid, "raw-extra-icons-sheet.png")
    if not os.path.isfile(sheet_path):
        raise FileNotFoundError(sheet_path)

    raw = Image.open(sheet_path)
    rgba = chroma_key_magenta_with_despill(raw)
    w, h = rgba.size
    hw, hh = w // 2, h // 2
    quads = [
        rgba.crop((0, 0, hw, hh)),
        rgba.crop((hw, 0, w, hh)),
        rgba.crop((0, hh, hw, h)),
        rgba.crop((hw, hh, w, h)),
    ]

    out_icons_dir = os.path.join(SOURCES_DIR, tid, "icons")
    os.makedirs(out_icons_dir, exist_ok=True)
    os.makedirs(QA_DIR, exist_ok=True)

    target = 256
    final_icons = []
    for name, cell in zip(ICON_NAMES, quads):
        solid = cell.getchannel("A").point(lambda v: 255 if v >= 48 else 0)
        bbox = solid.getbbox()
        if not bbox:
            raise RuntimeError(f"{tid}/{name}: empty alpha bbox")
        pad = 6
        x0 = max(0, bbox[0] - pad)
        y0 = max(0, bbox[1] - pad)
        x1 = min(cell.width, bbox[2] + pad)
        y1 = min(cell.height, bbox[3] + pad)
        crop = cell.crop((x0, y0, x1, y1))

        if name == "livetv":
            # Measure the TV cabinet body (excluding thin rabbit-ear antennas at the top)
            # so the TV body sits dead-center inside the circular focus ring with equal top/bottom clearance.
            crop_a = crop.getchannel("A")
            cw, ch = crop.size
            cpx = crop_a.load()
            row_w = [sum(1 for x in range(cw) if cpx[x, y] >= 48) for y in range(ch)]
            max_rw = max(row_w) if row_w else 1
            body_ys = [y for y, cnt in enumerate(row_w) if cnt >= max_rw * 0.45]
            body_top = min(body_ys) if body_ys else 0
            body_bot = max(body_ys) if body_ys else (ch - 1)
            body_h = max(1, body_bot - body_top + 1)
            body_cy_src = (body_top + body_bot) / 2.0

            # Keep TV body height ~142px (so even square/ornate Hogwarts corners sit comfortably inside the focus ring)
            # and keep total width <= 0.80 * target (<= 205px) and antennas inside y >= 4.
            scale_by_body = 142.0 / body_h
            scale_by_w = (target * 0.80) / cw
            scale_by_top = (target / 2.0 - 4.0) / max(1.0, body_cy_src)
            scale = min(scale_by_body, scale_by_w, scale_by_top)

            nw = max(1, int(round(cw * scale)))
            nh = max(1, int(round(ch * scale)))
            resized = crop.resize((nw, nh), Image.Resampling.LANCZOS)

            paste_x = (target - nw) // 2
            paste_y = int(round((target / 2.0) - body_cy_src * scale))
            paste_y = max(4, min(target - nh - 4, paste_y))
        else:
            scale = (target * 0.88) / max(crop.width, crop.height)
            nw = max(1, int(round(crop.width * scale)))
            nh = max(1, int(round(crop.height * scale)))
            resized = crop.resize((nw, nh), Image.Resampling.LANCZOS)
            paste_x = (target - nw) // 2
            paste_y = (target - nh) // 2

        canvas = Image.new("RGBA", (target, target), (0, 0, 0, 0))
        canvas.paste(resized, (paste_x, paste_y), resized)

        out_path = os.path.join(out_icons_dir, f"icon-{name}.webp")
        canvas.save(out_path, format="WEBP", quality=92, method=6)
        final_icons.append((name, canvas))
        print(f"Saved {tid}/icons/icon-{name}.webp ({nw}x{nh} inside 256x256)")

    # Dual-backdrop QA sheet (top row checkerboard, bottom row dark theme bg)
    qa_w = target * 4
    qa_h = target * 2
    qa = Image.new("RGBA", (qa_w, qa_h), (0, 0, 0, 255))
    checker = make_checkerboard(qa_w, target)
    dark = Image.new("RGBA", (qa_w, target), (*dark_rgb, 255))
    qa.paste(checker, (0, 0))
    qa.paste(dark, (0, target))
    for i, (_, ic) in enumerate(final_icons):
        qa.alpha_composite(ic, (i * target, 0))
        qa.alpha_composite(ic, (i * target, target))
    qa_path = os.path.join(QA_DIR, f"qa-{tid}-extra-icons.png")
    qa.save(qa_path, format="PNG")
    print(f"Saved QA sheet: {qa_path}")


if __name__ == "__main__":
    for tid, dark_rgb in THEMES:
        process_theme(tid, dark_rgb)
