"""Prepare the selected ImageGen masters for the Okti TV runtime."""
from pathlib import Path
from math import cos, pi

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageOps

ROOT = Path(__file__).resolve().parent
SOURCE = ROOT / "art-source"
ASSETS = ROOT / "assets"
LANCZOS = Image.Resampling.LANCZOS


def save(image, name, **options):
    destination = ASSETS / name
    destination.parent.mkdir(parents=True, exist_ok=True)
    image.save(destination, method=6, **options)


def keyed_cells(name, columns, rows, key_channel=None):
    with Image.open(SOURCE / f"{name}.png") as source:
        sheet = source.convert("RGB")
    width, height = sheet.size
    for row in range(rows):
        for col in range(columns):
            cell = sheet.crop((col * width // columns, row * height // rows,
                               (col + 1) * width // columns, (row + 1) * height // rows))
            pixels = []
            for red, green, blue in cell.getdata():
                if key_channel == 2:
                    other = max(red, green)
                    spill = blue - other
                    if spill > 20:
                        blue = min(blue, other + 12)
                else:
                    # Magenta uses the weaker of red and blue, preserving saturated
                    # scarlet, emerald and cobalt paint on the ornaments.
                    spill = min(red, blue) - green
                    if spill > 26:
                        despill = spill - 16
                        red -= despill
                        blue -= despill
                alpha = 255 - min(255, max(0, round((spill - 24) * 255 / 66)))
                pixels.append((red, green, blue, alpha))
            result = Image.new("RGBA", cell.size)
            result.putdata(pixels)
            alpha = result.getchannel("A")
            result.putalpha(primary_silhouette(alpha))
            bounds = result.getbbox()
            if bounds is None:
                raise ValueError(f"Empty sprite: {name} ({col}, {row})")
            yield result.crop(bounds)


def primary_silhouette(alpha):
    """Remove fragments of neighboring props at a grid boundary."""
    mask = alpha.resize((alpha.width // 3, alpha.height // 3), LANCZOS).point(
        lambda value: 255 if value >= 80 else 0
    )
    largest = None
    area = 0
    for y in range(mask.height):
        for x in range(mask.width):
            if mask.getpixel((x, y)) != 255:
                continue
            ImageDraw.floodfill(mask, (x, y), 96)
            component = mask.point(lambda value: 255 if value == 96 else 0)
            mask.paste(0, mask=component)
            count = component.histogram()[255]
            if count > area:
                largest, area = component, count
    if largest is None:
        return alpha
    coverage = largest.filter(ImageFilter.MaxFilter(5)).resize(alpha.size)
    return ImageChops.multiply(alpha, coverage)


def fit_sprite(sprite, size, padding, *, baseline=False):
    width, height = size
    fitted = ImageOps.contain(sprite, (width - 2 * padding, height - 2 * padding), LANCZOS)
    output = Image.new("RGBA", size)
    y = height - padding - fitted.height if baseline else (height - fitted.height) // 2
    output.paste(fitted, ((width - fitted.width) // 2, y))
    return output


def wrap_edges(image, feather=84):
    stride = image.width - feather
    result = image.crop((0, 0, stride, image.height))
    left = image.crop((0, 0, feather, image.height))
    right = image.crop((stride, 0, image.width, image.height))
    mask_row = Image.new("L", (feather, 1))
    weights = []
    for offset in range(feather):
        weight = (1 + cos(pi * offset / (feather - 1))) / 2
        weights.append(round(255 * weight))
    mask_row.putdata(weights)
    overlap = Image.composite(right, left, mask_row.resize(left.size))
    result.paste(overlap)
    return result.resize(image.size, LANCZOS)


def main():
    for scene in ("koliada", "home", "snowman", "train", "carol",
                  "dykanka", "lviv", "klaus", "that-christmas", "elf"):
        with Image.open(SOURCE / f"{scene}.png") as master:
            wall = ImageOps.fit(master.convert("RGB"), (1664, 936), LANCZOS)
        save(wall, f"scenes/scene-{scene}.webp", quality=91)
        save(wall.resize((480, 270), LANCZOS), f"scenes/thumb-{scene}.webp", quality=85)

    props = {
        "props": (
            "uakino", "lampa", "smarttube", "kodi",
            "sweettv", "youtube", "megogo", "netflix",
            "playstore", "spotify", "settings", "archive",
        ),
        "props_extra": (
            "primevideo", "plex", "playgames", "crunchyroll",
            "tvbro", "vlc", "livetv", "kyivstar",
            "xplore", "sendfiles", "disneyplus", "jellyfin",
        ),
    }
    for sheet, names in props.items():
        for name, sprite in zip(names, keyed_cells(sheet, 4, 3), strict=True):
            icon = fit_sprite(sprite, (256, 256), 13)
            save(icon, f"icons/icon-{name}.webp", lossless=True)

    with Image.open(SOURCE / "runner.png") as master:
        backdrop = wrap_edges(ImageOps.fit(master.convert("RGB"), (1280, 540), LANCZOS))
    save(backdrop, "game/backdrop.webp", quality=91)
    ground = backdrop.crop((0, 424, 1280, 540)).convert("RGBA")
    alpha = Image.new("L", (1, ground.height))
    alpha.putdata([min(255, round(255 * y / 18)) for y in range(ground.height)])
    ground.putalpha(alpha.resize(ground.size))
    save(ground, "game/ground.webp", quality=91)

    sprites = list(keyed_cells("sprites", 3, 2, 2))
    for (name, size), sprite in zip(
        (("locomotive", (198, 146)), ("snowman", (172, 180)), ("grinch", (166, 190))),
        sprites[:3], strict=True,
    ):
        idle = fit_sprite(sprite, size, 8, baseline=True)
        jump = idle.rotate(5, Image.Resampling.BICUBIC)
        save(idle, f"game/{name}-idle.webp", lossless=True)
        save(jump, f"game/{name}-jump.webp", lossless=True)
    for name, sprite in zip(("parcels", "lantern", "bell"), sprites[3:], strict=True):
        save(sprite, f"game/obstacle-{name}.webp", lossless=True)


if __name__ == "__main__":
    main()
