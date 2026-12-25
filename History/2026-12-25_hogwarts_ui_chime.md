# Гоґвортс: однонотний звук меню `hp-ui-chime.wav` (2026-12-25)

- Проаналізовано оригінальний двонотний `hp-ui-chime.wav` (`0.34 с`, `22 050 Hz mono` у `HogwartsCinemaLauncher`, не змінювався): перша нота `0–150 мс` (~1.2–1.35 кГц), друга `160–340 мс` (~1.55–1.6 кГц).
- За вибором користувача (`hp-ui-chime-single-soft.wav`) замінено звук меню теми через оверлей `theme-sources/hogwarts/overrides/audio/hp-ui-chime.wav` (`0.125 с`, `22 340 Б`, `44 100 Hz / 16-bit / stereo WAV`, експоненційне затухання `55–125 мс`, SHA-256 `b1e5016361bd71f0917b8b7dc3f2806c5dd11d851268df7734fb9d028a399c7b`).
- Перепаковано `releases/themes/theme-hogwarts-v2.zip` (`17.73 MB`, `110 files`, SHA-256 `f80b529a7205e05c48acb54e7c587910158f1fe5850e29469727ab45e98a53af`), перевірено `sha_match=True` усередині ZIP.
- Залито на `TCL Smart TV Pro` (`192.168.100.23:5555`) у `files/themes/hogwarts/audio/hp-ui-chime.wav`, SHA-256 readback `OK`, перезапуск через `HOME`, `0` крашів.
- Коміт / пуш / публікація не виконувалися.
