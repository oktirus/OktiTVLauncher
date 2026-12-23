# 2026-12-23 · Гоґвортс: заміна звуків фокусу (Freesound CC0) та раннера (Stable Audio 3 Small-SFX)

## Що зроблено
1. **Звуки мінігри «Політ над замком» (`theme-sources/hogwarts/overrides/audio/runner/`, 6 шт.):**
   - Замінено старий синтез `22.05 kHz mono` на **`44.1 kHz stereo`** фолі, згенеровані локально на GTX 1070 через **Stable Audio 3 Small-SFX** (`sa3.cpp v0.2.7`).
   - Закрито обидва відсутні слоти `RunnerCue.POINT` (`point.wav`) та `RunnerCue.HERO` (`hero.wav`, замість невикористаних `clear.wav` / `land.wav`).
2. **Звуки фокусу / навігації (`theme-sources/hogwarts/overrides/audio/hp-*-focus.wav`, 6 шт.):**
   - Знайдено й верифіковано **6 CC0 1.0 (public domain)** кліпів на **Freesound.org** (`golden_snitch`, `owl_post`, `patronus`, `lumos`, `avada_kedavra`, `time_turner`).
   - Перетворено в `44.1 kHz, 16-bit, stereo WAV`, підрізано до одного виразного імпульсу, очищено нічний шум у `owl_post` (`highpass=240,lowpass=1600,afftdn=nf=-25`), збережено подвійний механічний тік у `time_turner` (`0.36 с`), нормалізовано гучність (`peak <= -1.4 dBFS`).
3. **Не змінювались:** фонові мелодії (`music-*.ogg`), `hp-ui-chime.wav`, confirm-файли (`hp-*-confirm.wav`, `hogwarts-avada_kedavra-confirm.wav`).
4. **Провенс:** зафіксовано у `theme-sources/hogwarts/AUDIO-REFERENCES.md` (усі URL, автори, ліцензії CC0, промпти й seeds SA3).
5. **Перепаковано `theme-hogwarts-v2.zip`:** `15.66 MB` (`110 files`, `20 scenes`, `6 effects`, `sha256=9915b7fca77e...`).

## Верифікація
- Порівняння спектрограм: `verification/hogwarts-audio-qa/focus-sfx-compare.png`, `runner-sfx-compare.png`.
- Локальна збірка та тести (`OktiTV.ps1 -Action Build -VerifyThemePacksDir releases\themes`): **`85/85` PASS (`0` skipped)**, `lintDebug` = **`0` помилок / `29` попереджень**, `OktiTV-1.4.6-debug.apk` (`749 351 Б`, `SHA256=96F18449...`).
- **Залишкове:** якість звуків оцінено за спектрограмами й рівнями RMS/peak (фінальне прослуховування за користувачем); на фізичному TV не перевірялось; коміт і push не виконувались.
