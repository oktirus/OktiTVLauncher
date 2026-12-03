# 2026-12-02 — Фази 2–6: Повна реалізація Okti TV v1.0.0, Theme Packs та перевірка Orca

## Що реалізовано
- **Фаза 2 (`game/`):** `RunnerConfig`, `RunnerPhysics`, `ThemeRunnerView` — єдина data-driven мінігра з підтримкою `grid_4x2` (Naruto), `strip_6x1` (Ghibli), `strip_5x1` (Hogwarts Гаррі/Гедвіґа), `pair_2` (Золотий снич) та `procedural` (Builtin), підключена до `MainActivity` кнопкою гри у верхній панелі.
- **Фаза 3 (`effects/`):** `NarutoTechniqueRenderer`, `GhibliSpiritRenderer`, `HogwartsSpellRenderer`, `SpriteAuraEffectDriver`, `FocusEffectRegistry` (усі завантажують асети через `ThemeAssetProvider`).
- **Фаза 4 (`tools/pack_theme.py`, `theme-sources/`, `releases/themes/`):**
  - `theme-naruto-v1.zip` (14.04 МБ, 18 сцен, 10 ефектів)
  - `theme-ghibli-v1.zip` (7.61 МБ, 8 сцен, 6 ефектів)
  - `theme-hogwarts-v1.zip` (6.66 МБ, 8 сцен, 6 ефектів)
  - `themes-index.json` + 3 прев'ю `preview-*-v1.webp`
- **Фаза 5 (`store/`, `panels/ThemeStorePanel.java`):** `ThemeCatalogEntry`, `ThemeInstaller` (Zip Slip, Zip Bomb, SHA-256, захист `builtin`, атомарний swap/rollback), `ThemeStoreClient`, `ThemeStorePanel` (завантажити/оновити/застосувати/видалити/офлайн-імпорт `.zip`).

## Верифікація та знайдені під час огляду візуальні фікси
- `Build.ps1`: `OktiTV-1.0.0-debug.apk` (**611 894 Б / 0.58 МБ**, SHA-256 `B41A555488D9C1B770F081626CD9E67801325517A8CAAAF522ABE00AA306B5ED`), `lintDebug` = 0 помилок, 15/15 тестів PASS.
- Під час огляду Skia-скріншотів виявлено та виправлено:
  1. Тег `<br>` в описі `HeroTitleView` (`heroDesc`) замінено на перенесення рядка `\n`.
  2. Спрайти Ghibli (`1536×256`) переведено на новий режим `strip_6x1` (6 кадрів в 1 рядок) — у повторному рендері Сусуватарі відображається цілим без розрізу.
  3. При відкритті `ThemeStorePanel` очищується промо-тост `ToastOverlay`.

## Перевірка запуску в Orca
- `orca status --json` підтвердив наявність Orca CLI (`v1.4.279`) з командою `orca emulator`.
- `orca emulator devices --json` повернув порожній список `[]` на `local`, `hermes` та `WS25-AI-DEV`; `adb devices` — 0 пристроїв.
- У `%LOCALAPPDATA%\Android\Sdk` відсутні пакети `emulator` та `system-images` (AVD). Для живого запуску в Orca Emulator потрібно встановити `emulator` + `system-images;android-34;android-tv;x86_64` і створити AVD (або підключити реальний TV по ADB).
