# Гоґвортс: інтеграція кінематографічних звуків (2026-12-24)

> **Статус:** зібрано й перевірено локально (`93/93` тестів, `lintDebug` — 0 помилок) та **встановлено на TCL Smart TV Pro (`192.168.100.23:5555`, Android 12)**, SHA-256 усіх 14 файлів (`theme.json` + 13 WAV) збіглися 1:1, `0` крашів.
> **Обмеження:** локальні кліпи з фільмів призначені **виключно для приватного використання**. Коміт, пуш і публікація у GitHub НЕ виконувалися.

## 1. Вхідні файли (`C:\Users\angel\Downloads\hp-film-sounds\hp-film-sounds`)
10 аудіофайлів (оригінали не змінено). Усі прослухано перед і після конвертації:
- `golden_snitch-focus.wav` / `golden_snitch-confirm.wav` (48 kHz stereo)
- `owl_post-focus.wav` / `owl_post-confirm.wav` (48 kHz stereo)
- `lumos-focus.wav` / `lumos-confirm.wav` («Lumos Maxima!», 48 kHz stereo)
- `time_turner-focus.wav` / `time_turner-confirm.wav` (48 kHz stereo)
- `expecto-patronum.mp3` («Expecto Patronum!», 44.1 kHz mono MP3)
- `avada-kedavra.mp3` («Avada Kedavra!» + спалах, 44.1 kHz mono MP3)

Відсутні у теці `patronus-focus.wav` і `avada_kedavra-focus.wav` → збережено наявні CC0 focus-звуки (блиск Патронуса й електричний розряд), щоб не різати голосові склади для навігації пультом.

## 2. Обробка (`44 100 Hz, 16-bit, stereo WAV`)
Резервна копія попередніх файлів: `verification/hogwarts-audio-qa/prev-overrides-backup/`.
Видалено застарілий дублікат `theme-sources/hogwarts/overrides/audio/hogwarts-avada_kedavra-confirm.wav`.

| Вихідний файл (`overrides/audio/`) | Тривалість | Розмір | `st_pk` | `st_rms` |
|---|---:|---:|---:|---:|
| `hp-golden_snitch-focus.wav` | `0.70 с` | `123 558 Б` | `-3.0 dB` | `-20.9 dB` |
| `hp-golden_snitch-confirm.wav` | `2.48 с` | `437 494 Б` | `-1.2 dB` | `-19.7 dB` |
| `hp-owl_post-focus.wav` | `0.65 с` | `114 738 Б` | `-3.0 dB` | `-18.7 dB` |
| `hp-owl_post-confirm.wav` | `2.00 с` | `352 878 Б` | `-1.2 dB` | `-17.0 dB` |
| `hp-patronus-focus.wav` (CC0, без змін) | `0.75 с` | `132 344 Б` | `-2.6 dB` | `-18.4 dB` |
| `hp-patronus-confirm.wav` | `3.84 с` | `677 622 Б` | `-2.7 dB` | `-16.5 dB` |
| `hp-lumos-focus.wav` | `0.72 с` | `126 910 Б` | `-6.4 dB` | `-19.7 dB` |
| `hp-lumos-confirm.wav` | `2.47 с` | `435 022 Б` | `-3.2 dB` | `-16.4 dB` |
| `hp-avada_kedavra-focus.wav` (CC0, без змін) | `0.55 с` | `97 064 Б` | `-1.4 dB` | `-17.2 dB` |
| `hp-avada_kedavra-confirm.wav` (trim `0.20 с`) | `2.42 с` | `427 814 Б` | `-3.2 dB` | `-19.3 dB` |
| `hp-time_turner-focus.wav` | `0.72 с` | `127 086 Б` | `-5.5 dB` | `-20.0 dB` |
| `hp-time_turner-confirm.wav` | `2.45 с` | `432 258 Б` | `-1.2 dB` | `-14.8 dB` |

Не змінено: `music-*.ogg`, `hp-ui-chime.wav`, `overrides/audio/runner/*.wav`.

## 3. Код і тести
- `app/src/main/java/ua/oktirus/tv/okti/audio/AudioController.java`:
  - `shouldPreloadTechniqueCues(themeId)`: увімкнено передзавантаження `focus`/`confirm` технік для `hogwarts` (разом із `midnight`).
  - `resolveTechniqueCueAsset(provider, themeId, techniqueId, role)`: перевіряє `audio/<themeId>-<id>-<role>.wav`, для `hogwarts` має fallback на `audio/hp-<id>-<role>.wav`, для `naruto` (`confirm`) — на `audio/v5-<id>-confirm.wav`.
  - `soundPathMap`: дедуплікує завантаження однакових WAV у `SoundPool` (не декодує `hp-*-focus.wav` двічі).
  - `confirmCueAsset(techniqueId)` делегує до `resolveTechniqueCueAsset(...)`.
- `app/src/test/java/ua/oktirus/tv/okti/audio/AudioControllerCueTest.java`: 3 нові регресійні тести.

## 4. Артефакти та верифікація
- `releases/themes/theme-hogwarts-v2.zip`: `17.73 MB`, `110 files`, `20 scenes`, `6 effects`, SHA-256 `3A7CC9CB80FFA7A9A375CE3F24F85C699F26562171BABF3F8649725B43D36AC8`.
- `releases/OktiTV-1.4.6-debug.apk`: `746 631 Б`, SHA-256 `CE9D98E9ACE6EAB79EA2D6F4CEDAE530E3E3D39569BF7F8BA6BBA81F2F458788`.
- `testDebugUnitTest`: **93/93 PASS**, `0` failures, `0` errors, `0` skipped.
- `lintDebug`: **0 помилок**, `29` попереджень.
- Сусідні репозиторії (`NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`): `CLEAN`.

## 5. Додавання Deluminator і деплой на TCL TV (12:10–12:15)
- `C:\Users\angel\Downloads\deluminator.mp3` (`1.30 с`, стерео, `pk=-18.0 dB`) → `theme-sources/hogwarts/overrides/audio/hp-deluminator-focus.wav` (`0.80 с`, trim `0.25..1.05 с`, `44 100 Hz / 16-bit / stereo WAV`, `141 198 Б`, `st_pk=-2.5 dB`, `st_rms=-19.7 dB`, SHA-256 `40FA25182E81EA7B738DAA5238899E0371648AB3BA823D296A5D48B0681965C4`).
- `theme-sources/hogwarts/theme.json`: `deluminator` («Делюмінатор») додано першим у `highlightSounds`, встановлено `defaults.highlightSoundId = "deluminator"` і `audio.uiFocusFallback = "audio/hp-deluminator-focus.wav"`.
- `AudioController.java`: додано `preferHighlightSoundForFocus(themeId)` (`hogwarts` → спочатку обраний `highlightSound`, `midnight` → як раніше `technique-focus`). У `AudioControllerCueTest` додано 4-й тест.
- **TCL TV (`192.168.100.23:5555`, `G10_4K_GB`, `Smart_TV_Pro`, Android 12):**
  - Бекап prefs: `verification/tcl-deploy-20261224/prefs-before-deluminator.xml` (`2 119 Б`).
  - `adb install -r releases/OktiTV-1.4.6-debug.apk` → `Success` (усі піни/налаштування/рекорди збережено).
  - Видалено застарілий `files/themes/hogwarts/audio/hogwarts-avada_kedavra-confirm.wav`, залито `theme.json` + усі 13 WAV у `files/themes/hogwarts/audio/`, readback `sha256sum` → **14/14 OK**.
  - Оновлено `theme.hogwarts.highlightSound`: `snitch_flutter` → `deluminator` (`active_theme_id=hogwarts`, `technique=golden_snitch`).
  - Перезапуск через `HOME` intent (`t5101`), `logcat -d -s AndroidRuntime:E` → **0 крашів**.

## 6. Скорочення звуків виділення і міні-іконки меню (12:27–12:40)
- `theme-sources/hogwarts/theme.json`: із `highlightSounds` прибрано `patronus_shimmer` («Подих Патронуса»), `page_turn` («Шелест пергаменту») і `avada_bolt` («Спалах Авади Кедаври»). Залишено 4: `deluminator`, `lumos_chime`, `snitch_flutter`, `time_tick`. Перепаковано `theme-hogwarts-v2.zip` (`17.73 MB`, SHA-256 `4a8762a9d8c0...`).
- `AudioController.java`: додано `techniqueCueRolesForPreload(themeId)` (`hogwarts` → лише `confirm`, `midnight` → `focus` і `confirm`) та прибрано fallback на `technique-focus` для `hogwarts` у `playFocusSound()`. Per-spell `confirm`-фрази не змінено.
- `MainActivity.java`: із трьох кнопок меню навігації праворуч (`sceneChoiceBtn`, `effectShortcutButton`, `libraryButton`) прибрано текстові підписи, залишено компактні круглі міні-іконки (`38dp` / `32dp` у compact, гліфи `18dp` / `16dp`, збережено `contentDescription` і колір активного ефекту).
- Збірка `releases/OktiTV-1.4.6-debug.apk`: `746 675 Б`, SHA-256 `02A5EBC9C1E06F1C5F8DB0E755C50DFBD8C4CFCD70693BF3F8460A97A13A5144`, **93/93 тестів PASS** (`0` skipped), `lintDebug` = `0` помилок (`29` попереджень).
- Деплой + SHA-256 readback `theme.json` (`816a0fae800a21b5...`) **OK на обох пристроях**:
  - `emulator-5554`: `0` крашів, візуально підтверджено [emu-home.png](file:///E:/файли/Робота/Launchers/OktiTVLauncher/verification/ui-mini-icons-20261224/emu-home.png) (3 круглі міні-іконки) та [emu-sound-dropdown.png](file:///E:/файли/Робота/Launchers/OktiTVLauncher/verification/ui-mini-icons-20261224/emu-sound-dropdown.png) (рівно 4 звуки, **Делюмінатор** вибраний автоматично замість видаленого `avada_bolt`).
  - `TCL Smart TV Pro` (`192.168.100.23:5555`): перша спроба `exec-in` записала `0 Б` (зловлено SHA-256 readback), перезалито через `adb push` + `run-as cat` → `OK`, `0` крашів.
