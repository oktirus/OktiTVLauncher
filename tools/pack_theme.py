#!/usr/bin/env python3
"""
Deterministic Theme Pack builder & validator for Okti TV (OktiTVLauncher).
Builds legacy imports and self-contained sources under theme-sources/<id>/.
Packs theme-<id>-v<version>.zip and a store preview,
verifies every referenced asset path, computes SHA-256, and writes releases/themes/themes-index.json.
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import tempfile
import urllib.request
import zipfile
from PIL import Image

OKTI_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WORKSHOP_ROOT = os.path.dirname(OKTI_ROOT)
THEMES_OUT = os.path.join(OKTI_ROOT, "releases", "themes")
SOURCES_OUT = os.path.join(OKTI_ROOT, "theme-sources")
VISIBILITY_CONFIG = os.path.join(SOURCES_OUT, "theme-visibility.json")
CORE_SHARED_ASSETS = os.path.join(OKTI_ROOT, "app", "src", "main", "assets")

REPO_THEMES = "oktirus/OktiTVThemes"
RELEASE_TAG = "v1"
PUBLISHED_LEGACY_SHA256 = {
    "naruto": "a1b1de2a06160b2d3f489a6409f05b4493c47098f60da881d7d2fee029b654ba",
    "ghibli": "45b4e89d269e67bc8ef72c9349bf2e188c2bef7e437c2101b95ec12a5ac2dde5",
    "hogwarts": "0258745680da9025a531153b05831ff5736ba1bdba7e1e8da002b454ac5ec519",
}


def load_theme_visibility():
    if not os.path.isfile(VISIBILITY_CONFIG):
        return {}
    with open(VISIBILITY_CONFIG, encoding="utf-8") as f:
        data = json.load(f)
    enabled = data.get("enabled", {})
    return {k: bool(v) for k, v in enabled.items() if isinstance(k, str)}


def unescape_java(s: str) -> str:
    return s.replace('\\"', '"').replace("\\n", "\n").replace("\\\\", "\\")


def parse_java_catalog(java_path: str):
    txt = open(java_path, encoding="utf-8").read()

    scenes = []
    for m in re.finditer(
        r'new\s+Scene\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*'
        r'"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*(true|false)\s*,\s*'
        r'"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*'
        r'"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*'
        r'new\s+int\[\]\s*\{([^}]*)\}\s*\)',
        txt,
        re.S,
    ):
        pal = re.findall(r'#[0-9a-fA-F]{6,8}', m.group(12))
        scenes.append({
            "id": unescape_java(m.group(1)),
            "title": unescape_java(m.group(2)),
            "subtitle": unescape_java(m.group(3)),
            "badge": unescape_java(m.group(4)),
            "accentHex": unescape_java(m.group(5)),
            "darkText": m.group(6) == "true",
            "heroTitle": unescape_java(m.group(7)),
            "heroDesc": unescape_java(m.group(8)),
            "image": unescape_java(m.group(9)),
            "thumb": unescape_java(m.group(10)),
            "particles": unescape_java(m.group(11)),
            "palette": pal if pal else ["#ffffff", "#f2c576"],
        })

    quotes = {}
    for m in re.finditer(
        r'QUOTES\.put\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*new\s+Quote\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*'
        r'"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*\)\s*\)',
        txt,
        re.S,
    ):
        quotes[unescape_java(m.group(1))] = {
            "id": unescape_java(m.group(2)),
            "author": unescape_java(m.group(3)),
            "text": unescape_java(m.group(4)),
        }

    # Resolve any DEFAULT_TECHNIQUE_ID literal
    def_tech_m = re.search(r'DEFAULT_TECHNIQUE_ID\s*=\s*"([^"]+)"', txt)
    def_tech_id = def_tech_m.group(1) if def_tech_m else ""

    techniques = []
    for m in re.finditer(
        r'new\s+Technique\(\s*(DEFAULT_TECHNIQUE_ID|"(?:[^"\\]|\\.)*")\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*'
        r'"((?:[^"\\]|\\.)*)"\s*,\s*parseColor\("([^"]+)"\)\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*\)',
        txt,
        re.S,
    ):
        raw_id = m.group(1)
        tid = def_tech_id if raw_id == "DEFAULT_TECHNIQUE_ID" else unescape_java(raw_id[1:-1])
        techniques.append({
            "id": tid,
            "name": unescape_java(m.group(2)),
            "subtitle": unescape_java(m.group(3)),
            "accentHex": m.group(4),
            "mode": unescape_java(m.group(5)),
            "description": unescape_java(m.group(6)),
        })

    music_tracks = []
    for m in re.finditer(
        r'new\s+MusicTrack\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*\)',
        txt,
        re.S,
    ):
        music_tracks.append({
            "id": unescape_java(m.group(1)),
            "title": unescape_java(m.group(2)),
            "asset": unescape_java(m.group(3)),
        })

    highlight_sounds = []
    for m in re.finditer(
        r'new\s+HighlightSound\(\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*,\s*"((?:[^"\\]|\\.)*)"\s*\)',
        txt,
        re.S,
    ):
        highlight_sounds.append({
            "id": unescape_java(m.group(1)),
            "title": unescape_java(m.group(2)),
            "asset": unescape_java(m.group(3)),
        })

    return scenes, quotes, techniques, music_tracks, highlight_sounds


THEME_SPECS = [
    {
        "id": "naruto",
        "version": 2,
        "name": "Наруто · Коноха",
        "subtitle": "Селище Схованого Листа · 10 технік чакри та біг лісом",
        "effectDriver": "naruto",
        "glyphStyle": "naruto",
        "brandLogoAsset": "branding/naruto-logo.webp",
        "catalogJava": os.path.join(WORKSHOP_ROOT, "NarutoLauncher", "native-parity", "app", "src", "main", "java", "ua", "konoha", "tv", "nativepreview", "model", "CatalogData.java"),
        "assetsDir": os.path.join(WORKSHOP_ROOT, "NarutoLauncher", "native-parity", "app", "src", "main", "assets"),
        "previewScene": "scenes/scene-dusk.jpg",
        "palette": {
            "bg": "#071c27",
            "ink": "#102b38",
            "paper": "#f5e3b6",
            "accent": "#ed943f",
            "accentSecondary": "#f2c576",
            "gold": "#f2c576",
            "muted": "#92aaa4",
            "mutedLight": "#d3d3bc",
            "panelStart": "#173b47",
            "panelEnd": "#0d2936",
            "cardBg": "#102b38",
            "cardActive": "#2e2618",
            "cardBorder": "#f2c576",
            "buttonBg": "#122b36",
            "buttonFocus": "#234a59",
            "translucentBg": "#77071c27",
            "scrimLeft": ["#c9071c27", "#77071c27", "#00071c27"],
            "scrimBottom": ["#f0071c27", "#cc071c27", "#00071c27"],
        },
        "typography": {
            "uiRegular": "fonts/NunitoSans.ttf",
            "uiBold": "fonts/NunitoSans.ttf",
            "displayRegular": "fonts/Caveat.ttf",
            "displayBold": "fonts/Caveat.ttf",
            "displayItalicBold": "fonts/Caveat.ttf",
        },
        "strings": {
            "appTitle": "Коноха",
            "libraryTitle": "Архів застосунків",
            "librarySubtitle": "Усі застосунки телевізора",
            "scenesTitle": "Сцени Конохи",
            "scenesSubtitle": "Обери атмосферу селища",
            "effectsTitle": "Техніки чакри",
            "effectsSubtitle": "10 технік навігації",
            "settingsTitle": "Налаштування",
            "orderTitle": "Порядок обраного",
            "gameTitle": "Ліс Конохи",
            "archiveLabel": "Весь архів",
            "storePromoHint": "",
            "brandSubtitle": "",
            "dockTitle": "Сувої розваг",
            "archiveSubtitle": "Усі застосунки",
            "footerSignature": "Коноха · Воля вогню",
        },
        "defaults": {
            "sceneId": "dusk",
            "techniqueId": "gamabunta",
            "musicId": "1584791975",
            "highlightSoundId": "sharingan",
            "runnerHeroId": "naruto",
        },
        "audio": {
            "uiConfirm": "audio/v5-ui-confirm.wav",
            "uiFocusFallback": "audio/v5-sharingan-focus.wav",
        },
        "runner": {
            "title": "Ліс Конохи",
            "readyTitle": "Ліс кличе.",
            "readyDesc": "Перестрибуй колоди й тренувальні стовпи.\nРоби підкат під летючими сюрікенами.",
            "readyCta": "OK · Рушай",
            "pauseTitle": "Зупинка в лісі.",
            "overTitle": "Забіг завершено.",
            "footerHint": "↑ / OK — стрибок  •  ↓ — підкат  •  ←/→ — герой  •  Back — вихід",
            "backdropAsset": "game/konoha-forest.webp",
            "backdropScrollFactor": 0.0,
            "groundAsset": "",
            "stageBgColor": "#425957",
            "roadColor": "#977948",
            "roadTrimColor": "#dac18c",
            "roadDashColor": "#342d25",
            "dustColor": "#ddcba2",
            "heroes": [
                {
                    "id": "naruto", "name": "Наруто", "shortName": "Наруто",
                    "motto": "Ніколи не здаватися.",
                    "width": 48.0, "height": 84.0, "cadence": 11.0,
                    "hopStyle": "none", "hopAmplitude": 0.0, "shadowWidth": 35.0,
                    "spriteFormat": "grid_4x2",
                    "motionAsset": "game/game-naruto-motion.webp",
                    "slideAsset": "game/game-naruto-slide.webp",
                    "drawW": 116.0, "drawH": 116.0, "slideDrawW": 142.0, "slideDrawH": 142.0,
                    "baselineRatio": 0.9726, "primaryColor": "#ed943f", "accentColor": "#f2c576"
                },
                {
                    "id": "gamabunta", "name": "Гамабунта", "shortName": "Гамабунта",
                    "motto": "Один стрибок — ціла пригода.",
                    "width": 80.0, "height": 65.0, "cadence": 6.4,
                    "hopStyle": "steps", "hopAmplitude": 9.0, "shadowWidth": 58.0,
                    "spriteFormat": "grid_4x2",
                    "motionAsset": "game/game-gamabunta-motion.webp",
                    "slideAsset": "game/game-gamabunta-slide.webp",
                    "drawW": 142.0, "drawH": 142.0, "slideDrawW": 145.6, "slideDrawH": 145.6,
                    "baselineRatio": 0.9726, "primaryColor": "#c94c38", "accentColor": "#f2c576"
                },
            ],
            "obstacles": {
                "low": {"kind": "log", "width": 64.0, "height": 48.0, "frames": [], "spinDegPerSec": 0.0, "padPx": 0.0, "fallbackShape": "log", "primaryColor": "#785a37", "secondaryColor": "#cbab70"},
                "tall": {"kind": "stake", "width": 40.0, "height": 74.0, "frames": [], "spinDegPerSec": 0.0, "padPx": 0.0, "fallbackShape": "stake", "primaryColor": "#a98a54", "secondaryColor": "#dfc58d"},
                "aerial": {"kind": "shuriken", "width": 42.0, "height": 34.0, "frames": [], "spinDegPerSec": 500.0, "padPx": 0.0, "fallbackShape": "shuriken", "primaryColor": "#bfd0cf", "secondaryColor": "#28443d"},
            },
        },
    },
    {
        "id": "ghibli",
        "version": 1,
        "name": "Долина Ghibli",
        "subtitle": "Вітер над долиною · 8 краєвидів, 6 духів та 3-геройний забіг",
        "effectDriver": "ghibli",
        "glyphStyle": "ghibli",
        "catalogJava": os.path.join(WORKSHOP_ROOT, "StudioGhibliLauncher", "app", "src", "main", "java", "ua", "ghibli", "tv", "launcher", "model", "CatalogData.java"),
        "assetsDir": os.path.join(WORKSHOP_ROOT, "StudioGhibliLauncher", "app", "src", "main", "assets"),
        "previewScene": "scenes/scene-totoro_forest.jpg",
        "palette": {
            "bg": "#13211b",
            "ink": "#1b2e25",
            "paper": "#f6eed8",
            "accent": "#e8b858",
            "accentSecondary": "#94c684",
            "gold": "#efd18c",
            "muted": "#a4b8a6",
            "mutedLight": "#dcd7c2",
            "panelStart": "#233a2e",
            "panelEnd": "#15251d",
            "cardBg": "#1c3127",
            "cardActive": "#352f1d",
            "cardBorder": "#e8b858",
            "buttonBg": "#21382c",
            "buttonFocus": "#335342",
            "translucentBg": "#8813211b",
            "scrimLeft": ["#cc13211b", "#7a13211b", "#0013211b"],
            "scrimBottom": ["#ec13211b", "#bf13211b", "#0013211b"],
        },
        "typography": {
            "uiRegular": "fonts/NunitoSans.ttf",
            "uiBold": "fonts/NunitoSans.ttf",
            "displayRegular": "fonts/Caveat.ttf",
            "displayBold": "fonts/Caveat.ttf",
            "displayItalicBold": "fonts/Caveat.ttf",
        },
        "strings": {
            "appTitle": "Долина Ghibli",
            "libraryTitle": "Усі застосунки",
            "librarySubtitle": "Каталог застосунків телевізора",
            "scenesTitle": "Краєвиди",
            "scenesSubtitle": "8 живописних краєвидів долини",
            "effectsTitle": "Духи та магія",
            "effectsSubtitle": "6 духів навігації",
            "settingsTitle": "Налаштування",
            "orderTitle": "Порядок обраного",
            "gameTitle": "Стежка долини",
            "archiveLabel": "Усі застосунки",
            "storePromoHint": "",
            "brandSubtitle": "ВІТЕР НАД ДОЛИНОЮ",
            "dockTitle": "Улюблені застосунки",
            "archiveSubtitle": "Повний каталог",
            "footerSignature": "Долина Ghibli · Вітер змін",
        },
        "defaults": {
            "sceneId": "totoro_forest",
            "techniqueId": "soot_sprites",
            "musicId": "meadow_morning",
            "highlightSoundId": "soot_sprites",
            "runnerHeroId": "soot",
        },
        "audio": {
            "uiConfirm": "audio/ghibli-ui-chime.wav",
            "uiFocusFallback": "audio/ghibli-soot_sprites-focus.wav",
        },
        "runner": {
            "title": "Стежка долини",
            "readyTitle": "Вітер долини.",
            "readyDesc": "Перестрибуй каміння та пні.\nПригинайся під гірськими птахами.",
            "readyCta": "OK · У дорогу",
            "pauseTitle": "Перепочинок у долині.",
            "overTitle": "Прогулянку завершено.",
            "footerHint": "↑ / OK — стрибок  •  ↓ — пригнутися  •  ←/→ — герой  •  Back — вихід",
            "backdropAsset": "game/ghibli-valley.webp",
            "backdropScrollFactor": 0.3,
            "groundAsset": "game/ghibli-ground.webp",
            "stageBgColor": "#1b2e25",
            "roadColor": "#3d5940",
            "roadTrimColor": "#94c684",
            "roadDashColor": "#233a2e",
            "dustColor": "#efd18c",
            "heroes": [
                {
                    "id": "soot", "name": "Сусуватарі", "shortName": "Сусуватарі",
                    "motto": "Маленькі лапки долають велику дорогу.",
                    "width": 56.0, "height": 74.0, "cadence": 10.2,
                    "hopStyle": "sine", "hopAmplitude": 7.0, "shadowWidth": 36.0,
                    "spriteFormat": "strip_6x1",
                    "motionAsset": "game/game-soot-motion.webp",
                    "slideAsset": "game/game-soot-slide.webp",
                    "drawW": 116.0, "drawH": 116.0, "slideDrawW": 134.0, "slideDrawH": 134.0,
                    "baselineRatio": 0.9726, "primaryColor": "#2a2a2e", "accentColor": "#e8b858"
                },
                {
                    "id": "kodama", "name": "Кодама", "shortName": "Кодама",
                    "motto": "Шепіт пралісу веде вперед.",
                    "width": 64.0, "height": 78.0, "cadence": 9.4,
                    "hopStyle": "sine", "hopAmplitude": 6.0, "shadowWidth": 38.0,
                    "spriteFormat": "strip_6x1",
                    "motionAsset": "game/game-kodama-motion.webp",
                    "slideAsset": "game/game-kodama-slide.webp",
                    "drawW": 120.0, "drawH": 120.0, "slideDrawW": 138.0, "slideDrawH": 138.0,
                    "baselineRatio": 0.9726, "primaryColor": "#dceee2", "accentColor": "#94c684"
                },
                {
                    "id": "totoro", "name": "Тоторо", "shortName": "Тоторо",
                    "motto": "Велике серце й легкі кроки лісу.",
                    "width": 64.0, "height": 78.0, "cadence": 7.8,
                    "hopStyle": "steps", "hopAmplitude": 8.0, "shadowWidth": 48.0,
                    "spriteFormat": "strip_6x1",
                    "motionAsset": "game/game-totoro-motion.webp",
                    "slideAsset": "game/game-totoro-slide.webp",
                    "drawW": 132.0, "drawH": 132.0, "slideDrawW": 144.0, "slideDrawH": 144.0,
                    "baselineRatio": 0.9726, "primaryColor": "#8b8e85", "accentColor": "#efd18c"
                },
            ],
            "obstacles": {
                "low": {"kind": "stone", "width": 64.0, "height": 48.0, "frames": ["game/obs-stone.webp"], "spinDegPerSec": 0.0, "padPx": 8.0, "fallbackShape": "log", "primaryColor": "#59635d", "secondaryColor": "#94c684"},
                "tall": {"kind": "stump", "width": 44.0, "height": 74.0, "frames": ["game/obs-stump.webp"], "spinDegPerSec": 0.0, "padPx": 8.0, "fallbackShape": "stake", "primaryColor": "#6e513b", "secondaryColor": "#a48263"},
                "aerial": {"kind": "bird", "width": 48.0, "height": 36.0, "frames": ["game/obs-bird-up.webp", "game/obs-bird-down.webp"], "spinDegPerSec": 0.0, "padPx": 8.0, "fallbackShape": "shuriken", "primaryColor": "#f6eed8", "secondaryColor": "#d96b4b"},
            },
        },
    },
    {
        "id": "hogwarts",
        "version": 1,
        "name": "Гоґвортс · Кінохроніки",
        "subtitle": "35mm кінематографія · 8 сцен замку, 6 заклять і політ над замком",
        "effectDriver": "hogwarts",
        "glyphStyle": "hogwarts",
        "catalogJava": os.path.join(WORKSHOP_ROOT, "HogwartsCinemaLauncher", "app", "src", "main", "java", "ua", "hogwarts", "tv", "launcher", "model", "CatalogData.java"),
        "assetsDir": os.path.join(WORKSHOP_ROOT, "HogwartsCinemaLauncher", "app", "src", "main", "assets"),
        "previewScene": "scenes/scene-hogwarts_lake.jpg",
        "palette": {
            "bg": "#081018",
            "ink": "#0c1722",
            "paper": "#e6eff7",
            "accent": "#e6b655",
            "accentSecondary": "#6bc5ff",
            "gold": "#f3d68b",
            "muted": "#8ea5ba",
            "mutedLight": "#c2d4e4",
            "panelStart": "#111e2b",
            "panelEnd": "#081018",
            "cardBg": "#0f1b27",
            "cardActive": "#1a2d40",
            "cardBorder": "#e6b655",
            "buttonBg": "#122130",
            "buttonFocus": "#1e354a",
            "translucentBg": "#8c081018",
            "scrimLeft": ["#be071018", "#62071018", "#00071018"],
            "scrimBottom": ["#e8071018", "#92071018", "#00071018"],
        },
        "typography": {
            "uiRegular": "fonts/Montserrat.ttf",
            "uiBold": "fonts/Montserrat.ttf",
            "displayRegular": "fonts/Philosopher-Regular.ttf",
            "displayBold": "fonts/Philosopher-Bold.ttf",
            "displayItalicBold": "fonts/Philosopher-BoldItalic.ttf",
        },
        "strings": {
            "appTitle": "Гоґвортс",
            "libraryTitle": "Архів замку",
            "librarySubtitle": "Усі застосунки телевізора",
            "scenesTitle": "Кінохроніки",
            "scenesSubtitle": "8 кінематографічних сцен Гоґвортсу",
            "effectsTitle": "Закляття",
            "effectsSubtitle": "6 чарівних ефектів навігації",
            "settingsTitle": "Налаштування",
            "orderTitle": "Порядок обраного",
            "gameTitle": "Політ над замком",
            "archiveLabel": "Бібліотека",
            "storePromoHint": "",
            "brandSubtitle": "КІНОХРОНІКИ",
            "dockTitle": "Улюблені застосунки",
            "archiveSubtitle": "Усі застосунки",
            "footerSignature": "Гоґвортс · Кінохроніки",
        },
        "defaults": {
            "sceneId": "hogwarts_lake",
            "techniqueId": "golden_snitch",
            "musicId": "castle_twilight",
            "highlightSoundId": "lumos_chime",
            "runnerHeroId": "harry",
        },
        "audio": {
            "uiConfirm": "audio/hp-ui-chime.wav",
            "uiFocusFallback": "audio/hp-lumos-focus.wav",
        },
        "runner": {
            "title": "Політ над замком",
            "readyTitle": "Нічний політ.",
            "readyDesc": "Оминай котли й вежі Гоґвортсу.\nПригинайся під летючим бладжером.",
            "readyCta": "OK · Злетіти",
            "pauseTitle": "Пауза польоту.",
            "overTitle": "Політ завершено.",
            "footerHint": "↑ / OK — зліт  •  ↓ — нахил  •  ←/→ — герой  •  Back — вихід",
            "backdropAsset": "game/hogwarts-skyline.webp",
            "backdropScrollFactor": 0.35,
            "groundAsset": "",
            "stageBgColor": "#081018",
            "roadColor": "#0c1722",
            "roadTrimColor": "#e6b655",
            "roadDashColor": "#1e354a",
            "dustColor": "#6bc5ff",
            "heroes": [
                {
                    "id": "harry", "name": "Гаррі на мітлі", "shortName": "Гаррі",
                    "motto": "Ловець Гріфіндору летить крізь ніч.",
                    "width": 62.0, "height": 74.0, "cadence": 9.2,
                    "hopStyle": "sine", "hopAmplitude": 5.0, "shadowWidth": 38.0,
                    "spriteFormat": "strip_5x1",
                    "motionAsset": "game/game-harry-motion.webp",
                    "slideAsset": "game/game-harry-slide.webp",
                    "drawW": 122.0, "drawH": 112.0, "slideDrawW": 126.0, "slideDrawH": 68.0,
                    "baselineRatio": 0.94, "primaryColor": "#a83232", "accentColor": "#e6b655"
                },
                {
                    "id": "hedwig", "name": "Гедвіґа", "shortName": "Гедвіґа",
                    "motto": "Біла сова несе лист із Гоґвортсу.",
                    "width": 60.0, "height": 68.0, "cadence": 8.8,
                    "hopStyle": "sine", "hopAmplitude": 6.5, "shadowWidth": 36.0,
                    "spriteFormat": "strip_5x1",
                    "motionAsset": "game/game-hedwig-motion.webp",
                    "slideAsset": "game/game-hedwig-slide.webp",
                    "drawW": 122.0, "drawH": 112.0, "slideDrawW": 126.0, "slideDrawH": 68.0,
                    "baselineRatio": 0.94, "primaryColor": "#e6eff7", "accentColor": "#f3d68b"
                },
                {
                    "id": "snitch", "name": "Золотий снич", "shortName": "Снич",
                    "motto": "Невловимий помах золотих крил.",
                    "width": 54.0, "height": 68.0, "cadence": 10.5,
                    "hopStyle": "sine", "hopAmplitude": 7.5, "shadowWidth": 32.0,
                    "spriteFormat": "pair_2",
                    "idleAsset": "effects/effect-golden_snitch-idle.webp",
                    "jumpAsset": "effects/effect-golden_snitch-jump.webp",
                    "drawW": 90.0, "drawH": 90.0, "slideDrawW": 80.0, "slideDrawH": 70.0,
                    "baselineRatio": 0.94, "primaryColor": "#e6b655", "accentColor": "#fff3c4"
                },
            ],
            "obstacles": {
                "low": {"kind": "cauldron", "width": 62.0, "height": 50.0, "frames": ["game/obstacle-cauldron.webp"], "spinDegPerSec": 0.0, "padPx": 10.0, "fallbackShape": "log", "primaryColor": "#241f2a", "secondaryColor": "#58a878"},
                "tall": {"kind": "tower", "width": 44.0, "height": 74.0, "frames": ["game/obstacle-tower.webp"], "spinDegPerSec": 0.0, "padPx": 10.0, "fallbackShape": "stake", "primaryColor": "#3b2c3d", "secondaryColor": "#e6b84c"},
                "aerial": {"kind": "bludger", "width": 42.0, "height": 36.0, "frames": ["game/obstacle-bludger.webp"], "spinDegPerSec": -320.0, "padPx": 8.0, "fallbackShape": "shuriken", "primaryColor": "#3a2730", "secondaryColor": "#b83b3b"},
            },
        },
    },
]


def sha256_file(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def pack_one(spec: dict):
    tid = spec["id"]
    ver = spec["version"]
    scenes, quotes, techniques, music_tracks, highlight_sounds = parse_java_catalog(spec["catalogJava"])
    assert scenes, f"{tid}: no scenes parsed"
    assert techniques, f"{tid}: no techniques parsed"

    manifest = {
        "schemaVersion": 1,
        "meta": {
            "id": tid,
            "version": ver,
            "minCoreVersion": 1,
            "name": spec["name"],
            "subtitle": spec["subtitle"],
            "effectDriver": spec["effectDriver"],
            "glyphStyle": spec["glyphStyle"],
            "brandLogoAsset": spec.get("brandLogoAsset", ""),
        },
        "palette": spec["palette"],
        "typography": spec["typography"],
        "strings": spec["strings"],
        "defaults": spec["defaults"],
        "scenes": scenes,
        "quotes": quotes,
        "techniques": techniques,
        "musicTracks": music_tracks,
        "highlightSounds": highlight_sounds,
        "audio": spec["audio"],
        "runner": spec["runner"],
    }

    src_manifest_dir = os.path.join(SOURCES_OUT, tid)
    os.makedirs(src_manifest_dir, exist_ok=True)
    src_manifest_path = os.path.join(src_manifest_dir, "theme.json")
    if os.path.isfile(src_manifest_path):
        # Preserve curated source manifests (e.g. expanded 20-scene hogwarts, custom effect order/names).
        with open(src_manifest_path, encoding="utf-8") as f:
            manifest_json = f.read()
        manifest = json.loads(manifest_json)
        spec_preview = next(
            (scene["image"] for scene in manifest["scenes"]
             if scene["id"] == manifest["defaults"]["sceneId"]),
            spec["previewScene"],
        )
    else:
        manifest_json = json.dumps(manifest, ensure_ascii=False, indent=2)
        with open(src_manifest_path, "w", encoding="utf-8") as f:
            f.write(manifest_json)
        spec_preview = spec["previewScene"]

    assets_dir = spec["assetsDir"]
    files = collect_assets(assets_dir)
    # Okti-specific icons and asset overrides overlaid on the existing launcher assets.
    icons = os.path.join(src_manifest_dir, "icons")
    if os.path.isdir(icons):
        for name in os.listdir(icons):
            if name.lower().endswith(".webp"):
                files[f"icons/{name}"] = os.path.join(icons, name)
    overrides = os.path.join(src_manifest_dir, "overrides")
    if os.path.isdir(overrides):
        files.update(collect_assets(overrides))
    return pack_manifest(manifest, manifest_json, files, spec_preview)


def collect_assets(directory):
    files = {}
    for folder, _, names in os.walk(directory):
        for name in names:
            full = os.path.join(folder, name)
            rel = os.path.relpath(full, directory).replace("\\", "/")
            if rel != "fonts/NunitoSans.ttf":
                files[rel] = full
    return files


def pack_manifest(manifest, manifest_json, files, preview_scene, output_dir=THEMES_OUT):
    meta = manifest["meta"]
    tid, ver = meta["id"], meta["version"]
    scenes, techniques = manifest["scenes"], manifest["techniques"]
    choices = {
        "sceneId": scenes, "techniqueId": techniques, "musicId": manifest["musicTracks"],
        "highlightSoundId": manifest["highlightSounds"], "runnerHeroId": manifest["runner"]["heroes"],
    }
    unknown = {
        key: value for key, value in manifest["defaults"].items()
        if key in choices and value and value not in {item["id"] for item in choices[key]}
    }
    if unknown:
        raise RuntimeError(f"Theme '{tid}' defaults name items it does not have: {unknown}")
    refs = [meta.get("brandLogoAsset"), *manifest["typography"].values(), *manifest["audio"].values()]
    for scene in scenes:
        refs.extend((scene["image"], scene["thumb"]))
    for track in manifest["musicTracks"] + manifest["highlightSounds"]:
        refs.append(track["asset"])
    runner = manifest["runner"]
    refs.extend(runner.get(key) for key in ("backdropAsset", "groundAsset"))
    for hero in runner["heroes"]:
        refs.extend(hero.get(key) for key in ("motionAsset", "slideAsset", "idleAsset", "jumpAsset"))
    for obstacle in runner["obstacles"].values():
        refs.extend(obstacle.get("frames", []))
    missing = sorted({
        ref for ref in refs if ref and ref not in files
        and not os.path.isfile(os.path.join(CORE_SHARED_ASSETS, ref.replace("/", os.sep)))
    })
    if missing:
        raise RuntimeError(f"Theme '{tid}' missing referenced assets: {missing}")

    preview_src = files[preview_scene]
    preview_name = f"preview-{tid}-v{ver}.webp"
    preview_out = os.path.join(output_dir, preview_name)
    with Image.open(preview_src) as im:
        im.convert("RGB").resize((640, 360), Image.Resampling.LANCZOS).save(preview_out, format="WEBP", quality=84)

    # Pack deterministic ZIP (skipping shared fonts/NunitoSans.ttf already bundled in Core APK)
    zip_name = f"theme-{tid}-v{ver}.zip"
    zip_out = os.path.join(output_dir, zip_name)
    packed_files = set()

    with zipfile.ZipFile(zip_out, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
        def add_bytes(arcname: str, data: bytes, compress=True):
            zi = zipfile.ZipInfo(arcname, date_time=(2026, 12, 2, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED if compress else zipfile.ZIP_STORED
            zf.writestr(zi, data)
            packed_files.add(arcname)

        add_bytes("theme.json", manifest_json.encode("utf-8"), compress=True)
        add_bytes("preview.webp", open(preview_out, "rb").read(), compress=False)

        for rel, full in sorted(files.items()):
            ext = os.path.splitext(rel)[1].lower()
            compress = ext not in (".jpg", ".jpeg", ".webp", ".png", ".ogg", ".mp3")
            add_bytes(rel, open(full, "rb").read(), compress=compress)

    size = os.path.getsize(zip_out)
    digest = sha256_file(zip_out)
    print(f"Packed {zip_name:<24} {size/1024/1024:6.2f} MB  ({len(packed_files):3d} files, {len(scenes):2d} scenes, {len(techniques):2d} effects)  sha256={digest[:12]}...")

    visibility = load_theme_visibility()
    return {
        "id": tid,
        "name": meta["name"],
        "subtitle": meta["subtitle"],
        "version": ver,
        "minCoreVersion": meta["minCoreVersion"],
        "enabled": visibility.get(tid, True),
        "bytes": size,
        "sha256": digest,
        "zipUrl": f"https://github.com/{REPO_THEMES}/releases/download/{RELEASE_TAG}/{zip_name}",
        "previewUrl": f"https://github.com/{REPO_THEMES}/releases/download/{RELEASE_TAG}/{preview_name}",
        "localZip": zip_name,
        "localPreview": preview_name,
    }


def pack_source(directory, output_dir=THEMES_OUT, legacy_assets=None):
    path = os.path.join(directory, "theme.json")
    with open(path, encoding="utf-8") as f:
        manifest_json = f.read()
    manifest = json.loads(manifest_json)
    theme_id = os.path.basename(directory)
    if not re.fullmatch(r"[a-z0-9_-]{2,40}", theme_id) or manifest["meta"]["id"] != theme_id:
        raise ValueError(f"ID must match the theme source directory: {path}")
    preview_scene = next(
        scene["image"] for scene in manifest["scenes"]
        if scene["id"] == manifest["defaults"]["sceneId"]
    )
    if legacy_assets is None:
        files = collect_assets(os.path.join(directory, "assets"))
    else:
        files = collect_assets(legacy_assets)
        files.pop("theme.json", None)
        files.pop("preview.webp", None)
        files.update({f"icons/{name}": path for name, path in collect_assets(os.path.join(directory, "icons")).items()})
        overrides = os.path.join(directory, "overrides")
        if os.path.isdir(overrides):
            files.update(collect_assets(overrides))
    return pack_manifest(manifest, manifest_json, files, preview_scene, output_dir)


def prepare_deploy(output_dir, sources):
    os.makedirs(output_dir, exist_ok=True)
    for theme_id, digest in PUBLISHED_LEGACY_SHA256.items():
        zip_name = f"theme-{theme_id}-v1.zip"
        with tempfile.TemporaryDirectory(prefix="okti-legacy-") as work:
            legacy_zip = os.path.join(THEMES_OUT, zip_name)
            if not os.path.isfile(legacy_zip):
                url = f"https://github.com/{REPO_THEMES}/releases/download/{RELEASE_TAG}/{zip_name}"
                print(f"Downloading {zip_name} from {REPO_THEMES}")
                legacy_zip = os.path.join(work, zip_name)
                with urllib.request.urlopen(url, timeout=60) as response, open(legacy_zip, "wb") as target:
                    shutil.copyfileobj(response, target)
                if sha256_file(legacy_zip) != digest:
                    raise RuntimeError(f"Published {zip_name} SHA-256 mismatch")
            legacy_assets = os.path.join(work, "assets")
            with zipfile.ZipFile(legacy_zip) as archive:
                archive.extractall(legacy_assets)
            pack_source(os.path.join(SOURCES_OUT, theme_id), output_dir, legacy_assets)
    for directory in sources.values():
        pack_source(directory, output_dir)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--theme", help="Build one self-contained theme without repacking the other themes")
    mode.add_argument("--prepare-deploy", metavar="DIR", help="Build fresh emulator packs without sibling repositories")
    args = parser.parse_args()
    index_path = os.path.join(THEMES_OUT, "themes-index.json")
    sources = {
        name: os.path.join(SOURCES_OUT, name)
        for name in sorted(os.listdir(SOURCES_OUT))
        if os.path.isdir(os.path.join(SOURCES_OUT, name, "assets"))
    }
    if args.prepare_deploy:
        prepare_deploy(args.prepare_deploy, sources)
        return
    os.makedirs(THEMES_OUT, exist_ok=True)
    if args.theme:
        if args.theme not in sources:
            parser.error(f"No self-contained source for {args.theme!r}")
        entries = []
        if os.path.isfile(index_path):
            with open(index_path, encoding="utf-8") as f:
                entries = json.load(f)["themes"]
        entry = pack_source(sources[args.theme])
        # Retain existing catalog order and any independently built packs.
        by_id = {item["id"]: item for item in entries}
        by_id[entry["id"]] = entry
        entries = list(by_id.values())
    else:
        entries = [pack_one(spec) for spec in THEME_SPECS]
        entries.extend(pack_source(directory) for directory in sources.values())
    visibility = load_theme_visibility()
    for item in entries:
        item["enabled"] = visibility.get(item["id"], item.get("enabled", True))
    index = {
        "schemaVersion": 1,
        "repository": REPO_THEMES,
        "themes": entries,
    }
    with open(index_path, "w", encoding="utf-8") as f:
        json.dump(index, f, ensure_ascii=False, indent=2)
    print(f"Wrote catalog index: {index_path}")


if __name__ == "__main__":
    main()
