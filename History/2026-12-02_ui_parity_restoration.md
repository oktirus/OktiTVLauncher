# 2026-12-02 — Відновлення 1:1 візуального паритету UI з оригінальними лаунчерами

## Мета
Усунути візуальні розбіжності прототипного UI `OktiTVLauncher` порівняно з оригінальними `NarutoLauncher`, `StudioGhibliLauncher` і `HogwartsCinemaLauncher`, зберігши ультралегкий Core APK (~0.6 МБ), зовнішні `.zip`-паки тем, Магазин тем і повну ізоляцію старих репозиторіїв.

## Зміни
1. **Схема тем та перепаковка паків:**
   - Додано опційні зворотньо-сумісні поля у `ThemeStrings` та `ThemeParser`: `brandSubtitle`, `dockTitle`, `archiveSubtitle`, `footerSignature`.
   - У `tools/pack_theme.py` додано експорт і валідацію `meta.brandLogoAsset` (`branding/naruto-logo.webp` для Naruto) та нові поля для Naruto, Ghibli, Hogwarts; оновлено `tools/build_builtin_assets.py`.
   - Перегенеровано `app/src/main/assets/builtin/theme.json` і всі 3 `.zip`-паки + `releases/themes/themes-index.json`.
2. **Home, TopBar, Hero, Dock, FocusOverlay, Glyphs:**
   - `GlyphIconView`: підтримка `glyphStyle` (`naruto`, `ghibli`, `hogwarts`, `minimal`) із точними векторними контурами оригіналів (сюрiкен/сувій/пов'язка, ліхтар/листок/іскра, крилатий снич/гримуар/герб/воскова печатка).
   - `OutlinedGlyphButton` і `EffectShortcutButton`: безрамковий режим для верхніх іконок, пігулка для вибору сцен, м'яка напівпрозора пігулка для перемикача ефекту.
   - `HeroTitleView`: 1:1 дворядковий дисплейний заголовок (`74–78dp`, нахилений Caveat для Naruto/Ghibli, Philosopher Bold + BoldItalic для Hogwarts).
   - `DockView`: переведено на безрамковий `HorizontalScrollView` зі вільними `116dp` іконками, підписом `13sp` + підзаголовком `10sp`, анімацією підйому й масштабу іконки.
   - `FocusOverlayView` + `FocusEffectRegistry` + `FocusEffectDriver`: прив'язка центру ефекту строго до `ImageView` іконки, динамічний Z-order (`elevation` + індекс дочірнього View відносно `homeShell`) для маскотів (`gamabunta`, `soot_sprites`, `golden_snitch`), виправлено синхронізацію відносного годинника при стрибках маскотів (усунуто баг стрибка з `(0, 0)`).
   - `MainActivity`: відновлено точний склад шапки (растровий логотип або герб + 2-рядковий wordmark, годинник + українська дата, 2 безрамкові кнопки), Hero (заголовок + цитата в лапках + золотий автор + пігулка сцени), заголовок доку з тематичною печаткою та футер із підказками пульта й підписом світу.
   - `ToastOverlay`: зменшено `topMargin` до `14dp`, щоб сповіщення не зачіпало Hero на компактному екрані `800×450`.
3. **SideSheet, Settings, Runner:**
   - `SideSheetContainer`: додано 2dp акцентну ліву межу (`dispatchDraw`), `34sp` заголовок, `40dp` кнопку `×`, ширини `680dp` / `1050dp`.
   - `SettingsPanel`: плоскі горизонтальні рядки перемикачів/повзунків/списків із золотим фокусом, зі збереженням групи «Оформлення та теми» → «Магазин тем».
   - `ThemeRunnerView`: вкладки героїв зліва під заголовком, `Відстань` / `Рекорд` + `Старт` + `×` справа, центральна напівпрозора плашка (`580×292`) замість суцільного затемнення.

## Верифікація
- `pwsh -NoProfile -File E:\файли\Робота\Launchers\OktiTVLauncher\Build.ps1`: **PASS** (15/15 тестів, `lintDebug` = 0 помилок).
- APK: `releases/OktiTV-1.0.0-debug.apk` (**625 226 Б = 0.60 МБ**, SHA-256 `737E39B9A227A04068377A6C06B1FFAF14D76EC76488E3A3DAFB8DD0FC6252C2`).
- Візуально перевірено всі Skia-скріншоти у `verification/native-ui/`: Home (Builtin, Naruto з Гамабунтою на UAKino, Ghibli із Сусуватарі на UAKino, Hogwarts із Золотим сничем на UAKino), Settings (Naruto), Theme Store, Runner (Naruto / Ghibli / Hogwarts), Compact `800×450`.
- Перевірено `git status --short` у `NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`: жодних змін.
- Перевірено `emulator -accel-check` і `Win32_Processor.VirtualizationFirmwareEnabled`: досі `False` (очікує увімкнення `SVM Mode` у BIOS для запуску `OktiTV_AndroidTV` в Orca).

## Доопрацювання 1:1 динаміки всіх 22 технік навігації в Home
- Розширено `FocusEffectDriver` і `FocusEffectRegistry`:
  - Повернуто точні індивідуальні коефіцієнти `getTechniqueScale` для всіх 22 технік (`Naruto`: `1.00..1.40f`, `Ghibli`: `1.00..1.36f`, `Hogwarts`: `1.06..1.38f`).
  - Підключено `drawTrail()`, `burstLife` (фокус + запуск `OK`), `hopGamabuntaTo` / `hopSootTo` / `hopSnitchTo` із `nearby`-guard та скиданням стану на паузі/зміні техніки, `preloadEffect()` і `trimMemoryKeep()`.
- У `FocusOverlayView` відтворено 1:1 цикл анімації (`0.35f` lerp центру/радіуса, `0.25f` alpha-fade, черга до 6 шлейфів із `life = 0.45 с`).
- `Build.ps1`: **PASS** (16/16 тестів, включно з `verifiesAll22TechniqueScalesAndZOrderParity`, `lintDebug` = 0 помилок), APK `releases/OktiTV-1.0.0-debug.apk` (**628 794 Б = 0.60 МБ**, SHA-256 `1F77034F1E2D6A03A71720862FF3CF70C330B70F92898582032C9E421D6C9476`).
- Візуально перевірено додаткові рендери аур позаду іконки UAKino: `okti-theme-naruto-rasengan-1280x720.png`, `okti-theme-ghibli-calcifer-1280x720.png`, `okti-theme-hogwarts-patronus-1280x720.png` та оновлений `okti-theme-hogwarts-home-1280x720.png` (`1.06f`).
