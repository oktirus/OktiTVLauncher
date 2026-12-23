# 2026-12-23 · Гоґвортс («Совина пошта»): заміна 2D-морфінгу чищення пір’я на 8 реальних проміжних кадрів

## Проблема
У записі `verification/hogwarts-owl/flight-qa/idle-v2/idle-review.mp4` (`0:06.7`) під час переходу сови у чищення пір’я (`PREEN`) виникало помітне «злиття»: подвійні розмиті очі, змазаний дзьоб та напівпрозоре крило поверх грудей.

**Першопричина:**
1. У `theme-sources/hogwarts/references/bake_owl_poses.py` усі 20 тайлів `PREEN` (`52..71`) будувалися лінійним TPS-морфінгом `(1 - t) * REST + t * PREEN` між двома крайніми позами, що не працює при 3D-повороті голови й перекритті грудей піднятим крилом.
2. У `HogwartsOwl.java` метод `drawBetween()` додатково змішував сусідні тайли через alpha-crossfade, а `drawIdle()` накладав `REST` з альфою на початку переходу.

## Референси та рішення (Варіант A)
- Завантажено й переглянуто фотореференси чищення снігової сови: `ref_owl_13_preen_boundary.jpg` (Wikimedia Commons, CC BY 2.0), `ref_owl_14_preen_veszprem.jpg` (Wikimedia Commons, CC BY-SA 4.0) і `verification/hogwarts-owl/ref-grooming.jpg` (зафіксовано в `theme-sources/hogwarts/SPELL-REFERENCES.md` до генерації).
- Згенеровано єдиний style-locked спрайт-аркуш `4×2` (`theme-sources/hogwarts/references/owl-preen-frames-raw.jpg`) на чистому `#00FF00` за еталоном `REST + PREEN` із `owl-rig-master.png`.
- Створено `theme-sources/hogwarts/references/owl_preen_frames.py`:
  - `chroma_key_green_with_despill` (чистий край без зеленого ореолу);
  - вирівнювання всіх 8 кадрів (`0=REST, 1..5=вхід, 6=активне прочісування, 7=огляд крила`) за спільним масштабом і лапами `REST` (`foot_cx = 73.5 px`, похибка `0.0 px` у 144px тайлах);
  - узгодження балансу/яскравості до `REST` і двофонова перевірка (`verification/hogwarts-owl/flight-qa/preen-v3/dual-backdrop-qa.png`);
  - вшивання в слоти `52..71` атласу `effect-owl_post-poses.webp` (`447 730 Б`, SHA-256 `f819195be306...`) без зміни розміру атласу (`1296×1152`) і без збільшення RAM; інтегровано в `bake_owl_poses.py`.
- У `HogwartsOwl.java` додано дискретну хореографію `preenFrame(t, seed, gestureWeight)` і параметр `blend=false` у `drawArticulated()` для `PREEN` (нульовий alpha-crossfade між позами, плавний відкат під час зльоту, збережено м’яке дихання й прочісування).
- Додано регресійний тест `preenKeyframesAreOpaqueSharpAndKeepFeetFixed()` у `HogwartsOwlRenderTest.java`.

## Верифікація
- Перепаковано теми (`OktiTV.ps1 -Action PackThemes`): `theme-hogwarts-v1.zip` (`14.22 MB`, `108 files`, `sha256=2b8c51a856e7...`).
- Збірка `OktiTV.ps1 -Action Build` + `-VerifyThemePacksDir releases\themes`: `OktiTV-1.4.6-debug.apk`, `lintDebug` = 0 помилок / 29 попереджень, юніт-тести `85/85` (перевірка ZIP-паків включена).
- Жива перевірка на `emulator-5554` (`1920×1080`, `-gpu host`):
  - підтверджено SHA-256 розгорнутого `effect-owl_post-poses.webp` (`f819195be306...`);
  - записано 60 FPS відео (`idle-preen-v3.mp4`) та синхронізоване порівняння До/Після (`comparison-before-after.mp4`, `comparison-before-after.png`, `comparison-closeup.png`);
  - `gfxinfo` без запису: `1441` кадрів, `8` затриманих (`0.56%`), p50 `23 ms`, p95 `34 ms`, `TOTAL PSS = 70 830 KiB (69.2 MiB)`;
  - тест перельоту `RIGHT → LEFT` через D-pad, `AndroidRuntime:E` порожній (`0` крашів).
- Сусідні репозиторії (`NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`) — `CLEAN`. На фізичному TCL TV не перевірялось; коміт, push і реліз не виконувались.

## Розширення до 20 реальних кадрів (`preen-v4`, lossless WebP)
- Додано два точкові `#00FF00` аркуші-мости: `owl-preen-bridge-a-raw.jpg` (`4×2`, 8 поз між `F0..F3`) та `owl-preen-bridge-b-raw.jpg` (`2×2`, 4 пози між `F3..F7`).
- Заповнено **усі 20 слотів `52..71`** у впорядкованій послідовності `F0, A0, A1, F1, A2, A3, F2, A4, A5, A6, F3, B0, F4, A7, B1, F5, F6, B2, B3, F7` (`_refine_lower_body_shift` фіксує лапи до `REST`; середній `MAE` знижено до `13.95`, вхід `0→1`: `23.45 → 12.45`).
- Виявлено й усунено деградацію райдужки `everyHeadTurnPoseHasAClearEye` від подвійного lossy WebP (`q=93` двічі: `t36=21→16→6`, `t51=18→15→3`): перезібрано поверх чистого резерву до `preen-v3` у **`lossless` WebP** (`1 114 868 Б`, `t36=21, t51=18, min36..51=17`, `+0 Б` декодованої RAM).
- Оновлено `HogwartsOwl.preenFrame()` (`PREEN_SEQ` / `PREEN_DT`, ~19–21 FPS без alpha-crossfade, плавний відкат при зльоті) та `HogwartsOwlRenderTest.preenKeyframesAreOpaqueSharpAndKeepFeetFixed()` (перевіряє всі 20 слотів).
- **Перевірка:** `theme-hogwarts-v1.zip` (`14.86 MB`, `sha256=d7a4fb178d06...`), `OktiTV-1.4.6-debug.apk` (`748 115 Б`, `SHA256=C7070162...`), **`85/85` тестів PASS (`0` skipped)**, `lintDebug` = `0` помилок / `29` попереджень.
- **Емулятор (`emulator-5554`, `1920×1080`, `-gpu host`):** SHA-256 розгорнутого атласу збігся 1:1 (`3b7d2e8e5c6a...`), тихий `gfxinfo`: `1447` кадрів, **`1` затриманий (`0.07%`)**, p50 `22 ms`, p95 **`24 ms`**, `TOTAL PSS = 71 298 KiB (69.6 MiB)`, `0` крашів.
- Порівняння 3 версій: `verification/hogwarts-owl/flight-qa/preen-v4/comparison-morph-vs-8f-vs-20f.mp4` (`1.18 MB`), `comparison-8f-vs-20f-strip.png`, `dual-backdrop-qa-20.png`.
