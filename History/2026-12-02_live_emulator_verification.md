# 2026-12-02 — Живий запуск і верифікація Okti TV в Android TV Emulator + Orca

## Середовище
- Хост: Windows 11, AMD Ryzen 5 3600 (`VirtualizationFirmwareEnabled = True`), `WHPX(10.0.26300)` активний (`emulator -accel-check` → `0`).
- AVD: `OktiTV_AndroidTV` (`system-images;android-36;android-tv;x86_64`, 1920×1080, 320 dpi, `hw.cpu.ncore=2`, `hw.gpu.mode=swiftshader_indirect`).
- Підключення в Orca: `orca emulator attach emulator-5554 --focus` (`attached: true`, `scrcpy://emulator-5554`, H264).

## Діагностика старту на WHPX
- Виявлено, що `qemu-system-x86_64-headless` (який `orca emulator attach <avd>` підіймає самостійно) зависає під час старту на AMD Ryzen + WHPX, тоді як звичайний GUI `emulator.exe -avd OktiTV_AndroidTV -no-snapshot-load -no-boot-anim -gpu swiftshader_indirect` із `hw.cpu.ncore=2` і чистим `userdata` завантажується до `sys.boot_completed=1` за **65 с** і авторизує `emulator-5554` автоматично.
- Після завантаження `orca emulator attach emulator-5554 --focus` без проблем підключає потік у вікно Orca.

## Встановлення та живі перевірки
- Встановлено `releases/OktiTV-1.0.0-debug.apk` (`628 794 Б = 0.60 МБ`).
- Завантажено всі 3 `.zip`-паки тем у `/sdcard/Download/` і розпаковано в `files/themes/{naruto,ghibli,hogwarts}/`.
- Перевірено наживо:
  - Cold start `ua.oktirus.tv.okti/.MainActivity`: `Status: ok`, 0 помилок `AndroidRuntime:E`.
  - D-pad навігація: закриття first-run діалогу, перехід по доку, відкриття **Налаштування → Оформлення та теми → Магазин тем** (`Встановлено тем: 4 • Зайнято на TV: 30.1 МБ`), живий стрибок Гамабунти з `Live TV` на `Settings` із димовою хмарою приземлення.
  - Живі скріншоти збережено у `verification/emulator/`: `live-builtin-home.png`, `live-builtin-clean.png`, `live-theme-store.png`, `live-naruto-home.png`, `live-naruto-hopped.png`, `live-ghibli-home.png`, `live-hogwarts-home.png`.
- Реальний **TOTAL PSS** (`dumpsys meminfo ua.oktirus.tv.okti`, Android TV 16 / 1920×1080):
  - Builtin: **56.2 MiB** (`57 579 KiB`)
  - Naruto: **61.4 MiB** (`62 848 KiB`)
  - Ghibli: **58.6 MiB** (`59 968 KiB`)
  - Hogwarts: **58.2 MiB** (`59 577 KiB`)

## 12 нових тематичних іконок для системних додатків Android TV
- Додано в `CatalogData.KNOWN_APPS` розпізнавання для `Live TV` (`livetv`), `Settings` (`settings`), `Play Store` (`playstore`) та `Play Games` (`playgames`).
- Згенеровано 3 style-locked аркуші `2×2` на `#FF00FF`, вирізано `tools/cutout_extra_icons.py` з аналітичним despill у `256×256` RGBA `.webp` (`theme-sources/{naruto,ghibli,hogwarts}/icons/icon-{livetv,settings,playstore,playgames}.webp`), перевірено двофонові QA-аркуші у `verification/icon-qa/`.
- Оновлено `tools/pack_theme.py` (оверлей `theme-sources/<id>/icons/` поверх read-only джерел старих репо), перепаковано всі 3 `.zip`-паки (`14.09 / 7.67 / 6.73 МБ`) та `Build.ps1` (**PASS**, 16/16 тестів, `0.60 МБ`, SHA-256 `04AC9292...`).
- Перевірено наживо на Android TV 16 (`1920×1080`, `rotation=0`): `verification/emulator/live-{naruto,ghibli,hogwarts}-themed-icons.png`, 0 крашів. Старі репозиторії залишилися без жодної зміни (`git status --short` порожній).

## Попіксельний аудит `tools/compare_frames.py` (1366×768) і фінальне 1:1 центрування
- Запущено `tools/compare_frames.py` у зіставній роздільності `1366×768` (`w1366dp-h768dp-land-mdpi`) проти еталонних `home-1366.png` кожного оригінального лаунчера (`verification/parity-compare/after-145421/{naruto,ghibli,hogwarts}/overlay-50.png`).
- Знайдено й усунено всі розходження до 1:1 оригінальних констант:
  - `MainActivity`: `footer` padding `0, 14dp, 0, 4dp`; Ghibli top-left badge `40dp`, `padding(6,4,12,4)`, `19sp`, `letterSpacing 0.12f`; Hogwarts quote `maxWidth 410dp`, `— Автор`, dock heading `padStart 4dp, marginEnd 8dp`, повна підказка пульта у футері.
  - `DockView`: прибрано зайвий вертикальний `4dp` padding контейнера (усі константи 1:1 з оригіналами).
  - `FocusOverlayView`: центр кільця за масштабованою емблемою (`left + width * scaleX / 2f`, `top + height * scaleY / 2f`), радіус `baseR` за немасштабованим `min(w, h) * 0.45f`.
  - `tools/cutout_extra_icons.py`: оптичне центрування `icon-livetv.webp` (`scale 0.93`, зсув `-10px` вгору), щоб корпус ТВ стояв по центру фокусу попри високі антени.
  - `tools/pack_theme.py`: точні рядки архіву (`Весь архів` для Naruto, `Бібліотека` / `Усі застосунки` для Hogwarts).
- Фінальний білд `Build.ps1`: **PASS** (17/17 тестів, `lintDebug` = 0 помилок), APK `630 026 Б = 0.60 МБ` (SHA-256 `19D6D03E290EC5F984308FD5BAD6CE4E7C6E021275D4A5F00AB8ECD8CC9F923E`).
- Метрики `compare_frames.py` (`after-145421`):
  - **Ghibli:** `1.20%` пікселів з дельтою > 16 (**98.8% ідентичні**), `MAE = 2.48/255`.
  - **Hogwarts:** `4.72%`, `MAE = 4.73/255`.
  - **Naruto:** `4.55%`, `MAE = 4.70/255`.
- Розгорнуто оновлений APK + 3 `.zip`-паки на `emulator-5554` і візуально підтверджено оновлені `1920×1080` скріншоти (`live-{naruto,ghibli,hogwarts}-themed-icons.png`): `Live TV` стоїть по центру кільця фокусу в усіх трьох світах.

## Докрутка всіх 4 пунктів аудиту (16:00–16:06)
1. **`tools/cutout_extra_icons.py` (`icon-livetv.webp`):** центровано строго по **корпусу ТВ** (рядки з шириною `>= 45%` від макс., ігноруючи антени), масштаб `body_h ≈ 142 px` у `256×256` → **`body_cy = 128.0 px`** (похибка `0.5 px`) у всіх 3 світах; перевірено QA-аркуші у `verification/icon-qa/`.
2. **`OutlinedGlyphButton.java` + `MainActivity.java`:** per-style 1:1 константи (`naruto` `10/6dp, 11sp, ui, 6dp borderless, 1dp stroke`; `ghibli` `12/7dp, 11.5sp, ui`; `hogwarts` `12/7dp, 11sp, uiBold`, футер `12dp`), кольори цитати/автора Naruto (`#d9d7bf` / `#b9cac1`).
3. **`NarutoTechniqueRenderer.java`:** посадку Гамабунти опущено до `perchY = cy - r * 0.08f`, розмір `r * 1.24f` (у `triggerGamabuntaJump`, `hopGamabuntaTo`, `drawGamabunta`, `drawStaticPreview`) — більше не перекриває `Сувої розваг`.
4. **Чесний `compare_frames.py` (`verification/parity-compare/final-1601/`):** Naruto порівняно проти свіжого еталону `2026-12-02` з актуальної гілки `NarutoLauncher`. Метрики:
   - **Ghibli:** **98.8% ідентичні** (`delta>16 = 1.20%`, `MAE = 2.47/255`).
   - **Naruto:** **97.4% ідентичні** (`delta>16 = 2.62%`, `MAE = 2.73/255`).
   - **Hogwarts:** **97.1% ідентичні** (`delta>16 = 2.93%`, `MAE = 2.94/255`).
- Фінальний білд `Build.ps1`: **PASS** (17/17 тестів, `lintDebug` = 0 помилок), APK `630 354 Б = 0.60 МБ` (SHA-256 `DBDE1D7648E30ABCF5EDA6860B80FB673C5FA352E856C84F869ABC92AAA56F18`).
- Розгорнуто на живому Android TV 16 (`emulator-5554`, підключено в Orca `scrcpy://emulator-5554`, 0 крашів), візуально перевірено всі 3 оновлені `1920×1080` скріншоти. Старі репозиторії залишилися `CLEAN`.
