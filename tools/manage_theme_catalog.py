#!/usr/bin/env python3
"""
Remote theme visibility manager for Okti TV (oktirus/OktiTVThemes).

Allows enabling/disabling themes without rebuilding or touching the client APK:
  - status                     Show current local visibility config (+ optional --remote live check)
  - enable <id...>             Mark theme(s) enabled=true in theme-sources/theme-visibility.json
  - disable <id...>            Mark theme(s) enabled=false in theme-sources/theme-visibility.json
  - export --out <dir>         Generate full (main branch) and legacy-filtered (release asset) themes-index.json
  - publish --confirm          Push themes-index.json to oktirus/OktiTVThemes main & update latest release asset
"""
import argparse
import base64
import json
import os
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request

OKTI_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
VISIBILITY_PATH = os.path.join(OKTI_ROOT, "theme-sources", "theme-visibility.json")
LOCAL_INDEX_PATH = os.path.join(OKTI_ROOT, "releases", "themes", "themes-index.json")

REPO_THEMES = "oktirus/OktiTVThemes"
RAW_INDEX_URL = f"https://raw.githubusercontent.com/{REPO_THEMES}/main/themes-index.json"
RELEASE_INDEX_URL = f"https://github.com/{REPO_THEMES}/releases/latest/download/themes-index.json"


def load_visibility() -> dict:
    if not os.path.isfile(VISIBILITY_PATH):
        return {}
    with open(VISIBILITY_PATH, encoding="utf-8") as f:
        data = json.load(f)
    return {k: bool(v) for k, v in data.get("enabled", {}).items()}


def save_visibility(enabled_map: dict) -> None:
    os.makedirs(os.path.dirname(VISIBILITY_PATH), exist_ok=True)
    with open(VISIBILITY_PATH, "w", encoding="utf-8", newline="\n") as f:
        json.dump({"enabled": enabled_map}, f, ensure_ascii=False, indent=2)
        f.write("\n")


def fetch_json(url: str) -> dict:
    req = urllib.request.Request(url, headers={"User-Agent": "Oktirus-OktiTV-CatalogManager"})
    with urllib.request.urlopen(req, timeout=20) as resp:
        return json.loads(resp.read().decode("utf-8"))


def read_catalog_file(path: str) -> dict:
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def load_base_catalog(source_path: str | None = None) -> dict:
    if source_path:
        return read_catalog_file(source_path)
    try:
        return fetch_json(RAW_INDEX_URL)
    except urllib.error.HTTPError as error:
        if error.code != 404:
            raise
    if os.path.isfile(LOCAL_INDEX_PATH):
        return read_catalog_file(LOCAL_INDEX_PATH)
    raise RuntimeError("Потрібен повний каталог main або локальний каталог через --source.")


def build_catalogs(base_catalog: dict, visibility: dict) -> tuple[dict, dict]:
    full_themes = []
    legacy_themes = []
    for raw in base_catalog.get("themes", []):
        entry = dict(raw)
        tid = entry["id"]
        is_enabled = visibility.get(tid, bool(entry.get("enabled", True)))
        entry["enabled"] = is_enabled
        full_themes.append(entry)
        if is_enabled:
            legacy_themes.append(entry)

    full_index = {
        "schemaVersion": base_catalog.get("schemaVersion", 1),
        "repository": base_catalog.get("repository", REPO_THEMES),
        "themes": full_themes,
    }
    legacy_index = {
        "schemaVersion": base_catalog.get("schemaVersion", 1),
        "repository": base_catalog.get("repository", REPO_THEMES),
        "themes": legacy_themes,
    }
    return full_index, legacy_index


def sync_local_index(visibility: dict) -> None:
    if not os.path.isfile(LOCAL_INDEX_PATH):
        return
    with open(LOCAL_INDEX_PATH, encoding="utf-8") as f:
        local = json.load(f)
    full_index, _ = build_catalogs(local, visibility)
    with open(LOCAL_INDEX_PATH, "w", encoding="utf-8", newline="\n") as f:
        json.dump(full_index, f, ensure_ascii=False, indent=2)
        f.write("\n")


def cmd_status(args) -> int:
    vis = load_visibility()
    print("Локальна конфігурація видимості (theme-sources/theme-visibility.json):")
    print(f"  {'builtin':<12} ON   (вбудована у Core APK, завжди доступна)")
    for tid, state in vis.items():
        flag = "ON " if state else "OFF"
        print(f"  {tid:<12} {flag}")
    if args.remote:
        print("\nЖивий каталог на GitHub:")
        for label, url in (("main/themes-index.json", RAW_INDEX_URL), ("releases/latest", RELEASE_INDEX_URL)):
            try:
                data = fetch_json(url)
                summary = ", ".join(
                    f"{t['id']}={'ON' if t.get('enabled', True) else 'OFF'}"
                    for t in data.get("themes", [])
                )
                print(f"  {label:<24} -> {summary or '(порожньо)'}")
            except urllib.error.HTTPError as e:
                print(f"  {label:<24} -> HTTP {e.code}")
    return 0


def cmd_set(ids: list[str], value: bool, force: bool = False) -> int:
    vis = load_visibility()
    known = set(vis.keys())
    sources_dir = os.path.join(OKTI_ROOT, "theme-sources")
    if os.path.isdir(sources_dir):
        for name in os.listdir(sources_dir):
            if os.path.isdir(os.path.join(sources_dir, name)):
                known.add(name)
    for tid in ids:
        clean = tid.strip().lower()
        if clean == "builtin":
            print("Помилка: вбудовану тему 'builtin' не можна вимикати.", file=sys.stderr)
            return 2
        if not force and known and clean not in known:
            print(f"Помилка: невідома тема '{clean}' (відомі: {', '.join(sorted(known))}). Додайте --force, якщо це нова тема.", file=sys.stderr)
            return 2
        vis[clean] = value
    save_visibility(vis)
    sync_local_index(vis)
    action = "Увімкнено" if value else "Вимкнено"
    print(f"{action}: {', '.join(ids)}")
    print("Щоб застосувати на телевізорах без оновлення APK, виконайте:")
    print("  python tools/manage_theme_catalog.py publish --confirm")
    return 0


def cmd_export(args) -> int:
    vis = load_visibility()
    base = load_base_catalog(args.source)
    full_index, legacy_index = build_catalogs(base, vis)
    os.makedirs(args.out, exist_ok=True)
    main_path = os.path.join(args.out, "themes-index-main.json")
    rel_path = os.path.join(args.out, "themes-index-release.json")
    for path, payload in ((main_path, full_index), (rel_path, legacy_index)):
        with open(path, "w", encoding="utf-8", newline="\n") as f:
            json.dump(payload, f, ensure_ascii=False, indent=2)
            f.write("\n")
    enabled_ids = [t["id"] for t in legacy_index["themes"]]
    disabled_ids = [t["id"] for t in full_index["themes"] if not t["enabled"]]
    print(f"Експортовано:\n  main    : {main_path}\n  release : {rel_path}")
    print(f"Активні у каталозі: builtin, {', '.join(enabled_ids) if enabled_ids else '(немає)'}")
    print(f"Приховані         : {', '.join(disabled_ids) if disabled_ids else '(немає)'}")
    return 0


def run_gh(cmd: list[str], input_bytes: bytes | None = None) -> str:
    proc = subprocess.run(cmd, input=input_bytes, capture_output=True, check=False)
    if proc.returncode != 0:
        err = proc.stderr.decode("utf-8", errors="replace").strip()
        raise RuntimeError(f"Команда {' '.join(cmd)} завершилася з кодом {proc.returncode}: {err}")
    return proc.stdout.decode("utf-8", errors="replace").strip()


def cmd_publish(args) -> int:
    if not args.confirm:
        print("Для публікації змін у GitHub передайте прапорець --confirm.", file=sys.stderr)
        return 2
    vis = load_visibility()
    path = f"repos/{REPO_THEMES}/contents/themes-index.json"
    try:
        meta = json.loads(run_gh(["gh", "api", "--method", "GET", path, "-f", "ref=main"]))
    except RuntimeError as error:
        if "(HTTP 404)" not in str(error):
            raise
        meta = None
    if args.source:
        base = read_catalog_file(args.source)
    elif meta is None:
        if not os.path.isfile(LOCAL_INDEX_PATH):
            raise RuntimeError("Каталог main відсутній. Передайте повний локальний каталог через --source.")
        base = read_catalog_file(LOCAL_INDEX_PATH)
    else:
        base = json.loads(base64.b64decode(meta["content"]))
    missing = set(vis) - {entry["id"] for entry in base["themes"]}
    if missing:
        raise RuntimeError("У базовому каталозі бракує тем: " + ", ".join(sorted(missing)))

    tag = json.loads(run_gh(["gh", "release", "view", "--repo", REPO_THEMES, "--json", "tagName"]))["tagName"]
    full_index, legacy_index = build_catalogs(base, vis)

    full_bytes = (json.dumps(full_index, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    legacy_bytes = (json.dumps(legacy_index, ensure_ascii=False, indent=2) + "\n").encode("utf-8")

    # 1. Commit full themes-index.json (with enabled flags) to oktirus/OktiTVThemes main branch
    enabled_list = ", ".join(t["id"] for t in legacy_index["themes"]) or "none"
    payload = {
        "message": f"Update theme visibility (enabled: {enabled_list})",
        "content": base64.b64encode(full_bytes).decode("ascii"),
        "branch": "main",
    }
    if meta is not None:
        payload["sha"] = meta["sha"]
    run_gh(
        ["gh", "api", "-X", "PUT", path, "--input", "-"],
        input_bytes=json.dumps(payload).encode("utf-8"),
    )
    print(f"Оновлено {REPO_THEMES}/main/themes-index.json")

    # 2. Update latest release asset themes-index.json with filtered enabled themes for older TV clients
    with tempfile.TemporaryDirectory(prefix="okti-catalog-pub-") as tmp:
        rel_file = os.path.join(tmp, "themes-index.json")
        with open(rel_file, "wb") as f:
            f.write(legacy_bytes)
        run_gh(["gh", "release", "upload", tag, rel_file, "--repo", REPO_THEMES, "--clobber"])
    print(f"Оновлено реліз {REPO_THEMES}@{tag} (themes-index.json, доступні: builtin, {enabled_list})")

    # Both endpoints can briefly serve the previous catalog after publication.
    for label, url, expected in (
        ("main/themes-index.json", RAW_INDEX_URL, full_index),
        ("releases/latest", RELEASE_INDEX_URL, legacy_index),
    ):
        for attempt in range(5):
            try:
                if fetch_json(f"{url}?okti={time.time_ns()}") == expected:
                    print(f"Перевірено опублікований каталог {label}")
                    break
            except urllib.error.URLError:
                if attempt == 4:
                    raise
            if attempt < 4:
                time.sleep(2)
        else:
            raise RuntimeError(f"Опублікований каталог {label} відрізняється від очікуваного.")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)

    p_status = sub.add_parser("status", help="Показати статус видимості тем")
    p_status.add_argument("--remote", action="store_true", help="Також перевірити живий GitHub каталог")

    p_en = sub.add_parser("enable", help="Увімкнути одну або кілька тем")
    p_en.add_argument("ids", nargs="+")
    p_en.add_argument("--force", action="store_true", help="Дозволити ще не описаний id")

    p_dis = sub.add_parser("disable", help="Вимкнути одну або кілька тем")
    p_dis.add_argument("ids", nargs="+")
    p_dis.add_argument("--force", action="store_true", help="Дозволити ще не описаний id")

    p_exp = sub.add_parser("export", help="Згенерувати main та release JSON-каталоги локально")
    p_exp.add_argument("--out", required=True, help="Тека виводу")
    p_exp.add_argument("--source", help="Локальний базовий themes-index.json замість GitHub")

    p_pub = sub.add_parser("publish", help="Опублікувати оновлений каталог у oktirus/OktiTVThemes")
    p_pub.add_argument("--confirm", action="store_true", help="Явне підтвердження запису у GitHub")
    p_pub.add_argument("--source", help="Локальний базовий themes-index.json замість GitHub")

    args = parser.parse_args()
    if args.command == "status":
        return cmd_status(args)
    if args.command == "enable":
        return cmd_set(args.ids, True, args.force)
    if args.command == "disable":
        return cmd_set(args.ids, False, args.force)
    if args.command == "export":
        return cmd_export(args)
    if args.command == "publish":
        return cmd_publish(args)
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
