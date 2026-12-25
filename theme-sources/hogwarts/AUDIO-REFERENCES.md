# Джерела звуків теми «Гоґвортс · Кінохроніки» (`hogwarts`)

Оновлено: 2026-12-24.

> **Важливо:** Локальні кліпи з фільмів (надані користувачем із `C:\Users\angel\Downloads\hp-film-sounds\hp-film-sounds`) призначені **виключно для приватного використання на телевізорі**. **НЕ комітити, НЕ пушити та НЕ публікувати** у `OktiTVLauncher` чи `OktiTVThemes`.

## 1. Звуки фокусу / навігації (`hp-*-focus.wav`, `44 100 Hz, 16-bit, stereo WAV`)
| Файл (`overrides/audio/`) | Джерело | Тривалість | Примітка |
|---|---|---|---|
| `hp-deluminator-focus.wav` | Локальний файл користувача (`C:\Users\angel\Downloads\deluminator.mp3`) | `0.80 с` | **Основний звук навігації** (`defaults.highlightSoundId = deluminator`, `uiFocusFallback`), trim `0.25..1.05 с`, `st_pk = -2.5 dB`, `st_rms = -19.7 dB` |
| `hp-golden_snitch-focus.wav` | Локальний фрагмент із фільму (`golden_snitch-focus.wav`, clip.cafe) | `0.70 с` | Доступно у «Звук виділення» |
| `hp-owl_post-focus.wav` | Локальний фрагмент із фільму (`owl_post-focus.wav`, clip.cafe) | `0.65 с` | Приватне використання, нормалізовано під focus |
| `hp-lumos-focus.wav` | Локальний фрагмент із фільму (`lumos-focus.wav`, clip.cafe) | `0.72 с` | Приватне використання, нормалізовано під focus |
| `hp-time_turner-focus.wav` | Локальний фрагмент із фільму (`time_turner-focus.wav`, clip.cafe) | `0.72 с` | Приватне використання, нормалізовано під focus |
| `hp-patronus-focus.wav` | Freesound.org — *Whoosh Magic Sparkle* — Qvantor (CC0 1.0) | `0.75 с` | Залишено: окремого `patronus-focus.wav` не було в теці |
| `hp-avada_kedavra-focus.wav` | Freesound.org — *Electrical Shock (Zap).wav* — BigKahuna360 (CC0 1.0) | `0.55 с` | Залишено: окремого `avada_kedavra-focus.wav` не було в теці |

## 2. Звуки підтвердження / запуску (`hp-*-confirm.wav`, `44 100 Hz, 16-bit, stereo WAV`)
| Файл (`overrides/audio/`) | Джерело | Тривалість | Вміст / обробка |
|---|---|---|---|
| `hp-golden_snitch-confirm.wav` | Локальний фрагмент із фільму (`golden_snitch-confirm.wav`) | `2.48 с` | Політ/тріпотіння снича, підсилення + м'який limiter |
| `hp-owl_post-confirm.wav` | Локальний фрагмент із фільму (`owl_post-confirm.wav`) | `2.00 с` | Мотив Гедвіґи / совиної пошти |
| `hp-patronus-confirm.wav` | Локальний фрагмент із фільму (`expecto-patronum.mp3`) | `3.84 с` | Фраза «Expecto Patronum!» |
| `hp-lumos-confirm.wav` | Локальний фрагмент із фільму (`lumos-confirm.wav`) | `2.47 с` | Фраза «Lumos Maxima!» |
| `hp-avada_kedavra-confirm.wav` | Локальний фрагмент із фільму (`avada-kedavra.mp3`) | `2.42 с` | Обрізано `0.20 с` початкової тиші, фраза «Avada Kedavra!» + спалах |
| `hp-time_turner-confirm.wav` | Локальний фрагмент із фільму (`time_turner-confirm.wav`) | `2.45 с` | Кільця та дзвін Часовороту |

Застарілий дублікат `hogwarts-avada_kedavra-confirm.wav` перенесено у `verification/hogwarts-audio-qa/prev-overrides-backup/` і вилучено з `overrides/audio/`.

## 3. Звуки мінігри «Політ над замком» (`overrides/audio/runner/`, локальний Stable Audio 3 Small-SFX)
Незмінені (`start.wav`, `jump.wav`, `slide.wav`, `hit.wav`, `point.wav`, `hero.wav`, `44 100 Hz, 16-bit, stereo WAV`).

## 4. Системний клік меню (`overrides/audio/hp-ui-chime.wav`)
- `hp-ui-chime.wav` (`0.125 с`, `22 340 Б`, `44 100 Hz, 16-bit, stereo WAV`) — обрізана перша м’яка нота (`0–125 мс`, експоненційне затухання `55–125 мс`) з оригінального `hp-ui-chime.wav` (`HogwartsCinemaLauncher`, не змінювався).

## 5. Незмінені базові файли
- Фонові мелодії (`music-castle_twilight.ogg`, `music-great_hall_candles.ogg`, `music-hogsmeade_snow.ogg`)
