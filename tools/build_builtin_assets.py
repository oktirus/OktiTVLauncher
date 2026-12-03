#!/usr/bin/env python3
"""Generate ultra-lightweight builtin theme assets for Okti TV Core APK."""
import json
import math
import os
import random
import struct
import wave
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BUILTIN_DIR = os.path.join(ROOT, "app", "src", "main", "assets", "builtin")
SCENES_DIR = os.path.join(BUILTIN_DIR, "scenes")
AUDIO_DIR = os.path.join(BUILTIN_DIR, "audio")


def make_gradient_scene(path_jpg, path_thumb, top_rgb, mid_rgb, bot_rgb, glow_rgb, glow_pos, seed):
    w, h = 1920, 1080
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        t = y / float(h - 1)
        if t < 0.55:
            u = t / 0.55
            r = int(top_rgb[0] * (1 - u) + mid_rgb[0] * u)
            g = int(top_rgb[1] * (1 - u) + mid_rgb[1] * u)
            b = int(top_rgb[2] * (1 - u) + mid_rgb[2] * u)
        else:
            u = (t - 0.55) / 0.45
            r = int(mid_rgb[0] * (1 - u) + bot_rgb[0] * u)
            g = int(mid_rgb[1] * (1 - u) + bot_rgb[1] * u)
            b = int(mid_rgb[2] * (1 - u) + bot_rgb[2] * u)
        for x in range(w):
            px[x, y] = (r, g, b)

    overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(overlay)
    gx, gy, gr = glow_pos
    for step in range(18, 0, -1):
        rad = int(gr * (step / 18.0))
        alpha = int(14 * (1.0 - step / 19.0))
        draw.ellipse((gx - rad, gy - rad, gx + rad, gy + rad), fill=(glow_rgb[0], glow_rgb[1], glow_rgb[2], alpha))

    # Subtle layered horizon hills on the right side (keeping left typography zone dark & clean)
    draw.polygon([
        (0, int(h * 0.86)),
        (int(w * 0.28), int(h * 0.78)),
        (int(w * 0.58), int(h * 0.68)),
        (int(w * 0.84), int(h * 0.74)),
        (w, int(h * 0.66)),
        (w, h),
        (0, h),
    ], fill=(bot_rgb[0], bot_rgb[1], bot_rgb[2], 175))

    rng = random.Random(seed)
    for _ in range(95):
        sx = rng.randint(int(w * 0.18), w - 30)
        sy = rng.randint(30, int(h * 0.65))
        sr = rng.choice([1, 1, 2, 2, 3])
        sa = rng.randint(45, 165)
        draw.ellipse((sx - sr, sy - sr, sx + sr, sy + sr), fill=(238, 245, 252, sa))

    overlay = overlay.filter(ImageFilter.GaussianBlur(radius=1.0))
    composed = Image.alpha_composite(img.convert("RGBA"), overlay).convert("RGB")
    composed.save(path_jpg, format="JPEG", quality=86, optimize=True)

    thumb = composed.resize((480, 270), Image.Resampling.LANCZOS)
    thumb.save(path_thumb, format="WEBP", quality=82)


def make_soft_chime(path_wav, freqs, duration_sec=0.22, gain=0.28):
    sr = 22050
    n = int(sr * duration_sec)
    samples = []
    for i in range(n):
        t = i / float(sr)
        env = math.sin(min(1.0, t / 0.012) * math.pi * 0.5) * math.exp(-t * (6.5 / duration_sec * 0.22))
        val = 0.0
        for idx, f in enumerate(freqs):
            val += math.sin(2.0 * math.pi * f * t) / (idx + 1.0)
        val = max(-1.0, min(1.0, val * gain * env))
        samples.append(int(val * 32767))
    with wave.open(path_wav, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(struct.pack("<" + "h" * len(samples), *samples))


def write_theme_json():
    manifest = {
        "schemaVersion": 1,
        "meta": {
            "id": "builtin",
            "version": 1,
            "minCoreVersion": 1,
            "name": "Okti · Базова",
            "subtitle": "Легка стартова тема · завантажте світи в Магазині тем",
            "effectDriver": "builtin",
            "glyphStyle": "minimal"
        },
        "palette": {
            "bg": "#0b1320",
            "ink": "#121f33",
            "paper": "#eef4fa",
            "accent": "#5bc0eb",
            "accentSecondary": "#f2c576",
            "gold": "#f2c576",
            "muted": "#8ea5ba",
            "mutedLight": "#c8d7e6",
            "panelStart": "#15253c",
            "panelEnd": "#0b1320",
            "cardBg": "#121f33",
            "cardActive": "#1d324d",
            "cardBorder": "#5bc0eb",
            "buttonBg": "#14243a",
            "buttonFocus": "#223b5c",
            "translucentBg": "#880b1320",
            "scrimLeft": ["#cc0b1320", "#6e0b1320", "#000b1320"],
            "scrimBottom": ["#ed0b1320", "#a80b1320", "#000b1320"]
        },
        "typography": {
            "uiRegular": "fonts/NunitoSans.ttf",
            "uiBold": "fonts/NunitoSans.ttf",
            "displayRegular": "fonts/NunitoSans.ttf",
            "displayBold": "fonts/NunitoSans.ttf",
            "displayItalicBold": "fonts/NunitoSans.ttf"
        },
        "strings": {
            "appTitle": "Okti TV",
            "libraryTitle": "Усі застосунки",
            "librarySubtitle": "Оберіть застосунок або закріпіть його на головному екрані",
            "scenesTitle": "Сцени",
            "scenesSubtitle": "Оберіть атмосферу головного екрана",
            "effectsTitle": "Ефекти фокусу",
            "effectsSubtitle": "Оберіть стиль підсвічування активної картки",
            "settingsTitle": "Налаштування Okti TV",
            "orderTitle": "Порядок обраного",
            "gameTitle": "Okti Runner",
            "archiveLabel": "Усі застосунки",
            "storePromoHint": "У Налаштуваннях доступний Магазин тем — завантажте улюблені світи.",
            "brandSubtitle": "КОЛЕКЦІЯ СВІТІВ",
            "dockTitle": "Улюблені застосунки",
            "archiveSubtitle": "Повний каталог",
            "footerSignature": "Okti TV · Світи"
        },
        "defaults": {
            "sceneId": "midnight_aurora",
            "techniqueId": "halo_ring",
            "musicId": "",
            "highlightSoundId": "soft_bell",
            "runnerHeroId": "spark"
        },
        "scenes": [
            {
                "id": "midnight_aurora",
                "title": "Нічне сяйво",
                "subtitle": "Спокійний нічний горизонт",
                "badge": "Базова сцена Okti TV",
                "accentHex": "#5bc0eb",
                "darkText": False,
                "heroTitle": "Тихий<br><em>горизонт.</em>",
                "heroDesc": "Усі улюблені застосунки під рукою. Відкрийте Налаштування, щоб завантажити тематичні світи.",
                "image": "scenes/scene-midnight_aurora.jpg",
                "thumb": "scenes/thumb-midnight_aurora.webp",
                "particles": "dust",
                "palette": ["#7cd4f5", "#f2c576"]
            },
            {
                "id": "warm_horizon",
                "title": "Теплі сутінки",
                "subtitle": "Бурштиновий вечір",
                "badge": "Вечірня палітра Okti TV",
                "accentHex": "#f2c576",
                "darkText": False,
                "heroTitle": "Вечірній<br><em>затишок.</em>",
                "heroDesc": "Теплі сутінки для спокійного перегляду кіно та серіалів на великому екрані.",
                "image": "scenes/scene-warm_horizon.jpg",
                "thumb": "scenes/thumb-warm_horizon.webp",
                "particles": "candle",
                "palette": ["#f5d28a", "#e89852"]
            }
        ],
        "quotes": {
            "midnight_aurora": {
                "id": "okti_1",
                "author": "Okti TV",
                "text": "Один легкий лаунчер — багато живих світів на ваш вибір."
            },
            "warm_horizon": {
                "id": "okti_2",
                "author": "Okti TV",
                "text": "Затишний вечір починається з чистого та швидкого екрана."
            }
        },
        "techniques": [
            {
                "id": "halo_ring",
                "name": "Світлове кільце",
                "subtitle": "Чистий контур Okti",
                "accentHex": "#5bc0eb",
                "mode": "halo_ring",
                "description": "М’яке бірюзове світіння та тонкий контур навколо активної картки."
            },
            {
                "id": "amber_pulse",
                "name": "Бурштиновий імпульс",
                "subtitle": "Теплий ореол",
                "accentHex": "#f2c576",
                "mode": "amber_pulse",
                "description": "Спокійна золота пульсація світла з легкими іскрами."
            }
        ],
        "musicTracks": [],
        "highlightSounds": [
            {
                "id": "soft_bell",
                "title": "М’який дзвін",
                "asset": "audio/ui-focus.wav"
            },
            {
                "id": "warm_chime",
                "title": "Теплий акорд",
                "asset": "audio/ui-chime.wav"
            }
        ],
        "audio": {
            "uiConfirm": "audio/ui-confirm.wav",
            "uiFocusFallback": "audio/ui-focus.wav"
        }
    }
    with open(os.path.join(BUILTIN_DIR, "theme.json"), "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)


def main():
    os.makedirs(SCENES_DIR, exist_ok=True)
    os.makedirs(AUDIO_DIR, exist_ok=True)

    make_gradient_scene(
        os.path.join(SCENES_DIR, "scene-midnight_aurora.jpg"),
        os.path.join(SCENES_DIR, "thumb-midnight_aurora.webp"),
        top_rgb=(11, 20, 36),
        mid_rgb=(20, 42, 68),
        bot_rgb=(9, 16, 28),
        glow_rgb=(91, 192, 235),
        glow_pos=(1440, 320, 560),
        seed=42,
    )
    make_gradient_scene(
        os.path.join(SCENES_DIR, "scene-warm_horizon.jpg"),
        os.path.join(SCENES_DIR, "thumb-warm_horizon.webp"),
        top_rgb=(20, 17, 29),
        mid_rgb=(54, 34, 42),
        bot_rgb=(16, 14, 22),
        glow_rgb=(242, 197, 118),
        glow_pos=(1460, 460, 520),
        seed=99,
    )

    make_soft_chime(os.path.join(AUDIO_DIR, "ui-focus.wav"), [523.25, 783.99], duration_sec=0.14, gain=0.22)
    make_soft_chime(os.path.join(AUDIO_DIR, "ui-chime.wav"), [440.0, 659.25, 880.0], duration_sec=0.18, gain=0.20)
    make_soft_chime(os.path.join(AUDIO_DIR, "ui-confirm.wav"), [523.25, 659.25, 1046.5], duration_sec=0.28, gain=0.24)

    write_theme_json()
    print("Builtin Okti TV assets generated successfully.")


if __name__ == "__main__":
    main()
