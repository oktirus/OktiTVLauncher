# Джерела звуків теми «Гоґвортс · Кінохроніки» (`hogwarts`)

Оновлено: 2026-12-23.

## 1. Звуки фокусу / навігації (`highlightSounds`, Freesound.org — CC0 / Public Domain)
Усі файли перетворено в `44 100 Hz, 16-bit, stereo WAV`, підрізано до одного виразного звукового імпульсу, додано плавні fade-in/out та нормалізацію гучності (`peak <= -1.4 dBFS`).

| Файл (`overrides/audio/`) | Назва та автор | Джерело | Ліцензія | Тривалість | Обробка |
|---|---|---|---|---:|---|
| `hp-golden_snitch-focus.wav` | *Whoosh Flutter Wings* — Qvantor | https://freesound.org/people/Qvantor/sounds/877979/ | CC0 1.0 | `0.65 с` | зріз `0.18..0.83 с`, fade, norm |
| `hp-owl_post-focus.wav` | *owl at night* — opalmirage | https://freesound.org/people/opalmirage/sounds/666760/ | CC0 1.0 | `0.72 с` | `highpass=240`, `lowpass=1600`, `afftdn=-25`, зріз `3.34..4.06 с` |
| `hp-patronus-focus.wav` | *Whoosh Magic Sparkle* — Qvantor | https://freesound.org/people/Qvantor/sounds/877981/ | CC0 1.0 | `0.75 с` | зріз `0.14..0.89 с`, fade, norm |
| `hp-lumos-focus.wav` | *SFX Magic* — renatalmar | https://freesound.org/people/renatalmar/sounds/264981/ | CC0 1.0 | `0.68 с` | зріз `0.00..0.68 с`, fade, norm |
| `hp-avada_kedavra-focus.wav` | *Electrical Shock (Zap).wav* — BigKahuna360 | https://freesound.org/people/BigKahuna360/sounds/160421/ | CC0 1.0 | `0.55 с` | зріз `0.00..0.55 с`, fade, norm |
| `hp-time_turner-focus.wav` | *front tick.wav* — Alexsani | https://freesound.org/people/Alexsani/sounds/117280/ | CC0 1.0 | `0.36 с` | зріз `0.14..0.50 с`, подвійна механіка, norm |

## 2. Звуки мінігри «Політ над замком» (`overrides/audio/runner/`, локальний Stable Audio 3 Small-SFX)
Згенеровано локально на GTX 1070 (Vulkan, `sa3.cpp v0.2.7`, `44 100 Hz, 16-bit, stereo WAV`). Додатково закрито обидва раніше відсутні слоти `RunnerCue.POINT` (`point.wav`) та `RunnerCue.HERO` (`hero.wav`).

| Файл | Seed | Тривалість | Промпт |
|---|---:|---:|---|
| `start.wav` | `101` | `0.85 с` | `single energetic broomstick takeoff air whoosh with bright golden magical chime twinkle, cinematic fantasy game start sound, clean dry foley` |
| `jump.wav` | `202` | `0.30 с` | `single quick crisp upward wind whoosh sweeping air fast, light wooden broom leap sound effect, clean dry recording, no music` |
| `slide.wav` | `303` | `0.46 с` | `single fast downward cloth cloak rustle and soft low air swoosh ducking quickly, clean dry foley sound effect, no reverb` |
| `hit.wav` | `404` | `0.55 с` | `single heavy iron cauldron thud impact with short dull metallic clang, dark stone courtyard bump, clean dry foley sound effect` |
| `point.wav` | `505` | `0.52 с` | `single bright delicate golden bell chime sparkle, tiny crisp magical pickup twinkle, clean short game score sound effect` |
| `hero.wav` | `609` | `0.55 с` | `single crisp feathered owl wing whoosh flap, short clean fantasy character select sound effect, dry studio foley` |

## 3. Незмінені групи
- Фонові мелодії (`music-castle_twilight.ogg`, `music-great_hall_candles.ogg`, `music-hogsmeade_snow.ogg`)
- Системний клік меню (`hp-ui-chime.wav`)
- Confirm-файли (`hp-*-confirm.wav`, `hogwarts-avada_kedavra-confirm.wav`)
