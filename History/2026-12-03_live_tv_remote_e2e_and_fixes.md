# Протокол живого E2E-тестування виключно кнопками TV-пульта та виправлень (2026-12-03)

## Мета і середовище
- **Ціль:** `OktiTVLauncher` (`ua.oktirus.tv.okti`), емулятор `OktiTV_AndroidTV` (`emulator-5554`, Android TV 16 / API 36, `1920×1080`, 320 dpi, `-gpu host` / GTX 1070, `user_rotation = 0`).
- **Обмеження тесту:** жодного кліку мишею чи touch tap — усі дії виконані виключно апаратними подіями TV-пульта через `adb shell input keyevent` (`DPAD_LEFT`, `DPAD_RIGHT`, `DPAD_UP`, `DPAD_DOWN`, `DPAD_CENTER`, `--longpress 23`, `BACK`, `MENU`, `VOLUME_UP`, `KEYCODE_P`).
- **Скріншоти доказів:** `verification/tv-remote-e2e/` (`48` PNG-знімків усіх екранів, станів і всіх 4 тем).

## Перевірені сценарії TV-пульта
1. **Холодний старт і просторова навігація Home:** фокус при холодному запуску на слоті #0 (`Settings` після першого `reloadAppsAsync()`), перехід `UP` із лівої частини дока на кнопку сцени `[🖼 Саске]` → `UP` на верхній бар (`Налаштування`), перехід `UP` із правої частини дока на `[● Расенсюрикен ✦]` → симетричний `DOWN` назад на `Весь архів` (`01`–`06`, `40`).
2. **Панель сцен (`ScenesPanel`):** відкриття по `OK`, початковий фокус на активній сцені, навігація стрілками, перемикання на `Гаара`, `BACK` повертає фокус на кнопку сцени в Home (`07`–`09`).
3. **Панель ефектів (`EffectsPanel`):** усі статичні прев'ю-бітмапи промальовані чітко, початковий фокус на активній техніці, перемикання на `Расенґан`, `BACK` повертає Home із живим світінням (`10`–`12`).
4. **Бібліотека (`LibraryPanel`), контекстне меню (`--longpress 23`) і порядок (`OrderPanel`):** відкриття `Весь архів`, відкриття контекстного меню картки по довгому `OK`, перехід у `Порядок у швидкому доступі`, пропуск вимкненої стрілки `↑` на першому рядку, переміщення позиції в реальному часі зі збереженням фокусу (`13`–`16`).
5. **Налаштування (`KEYCODE_MENU`), аудіо-підсторінка (`OktiSwitch` + `OktiSeekBar`) та `AmbientOverlay`:** перемикання на підсторінку `Звук`, регулювання гучності стрілками `DPAD_RIGHT × 2` (`45% → 55%`) із золотим контуром фокусу; вхід у `Режим спокою` (Home приховано), натискання `VOLUME_UP` змінює системну гучність Android TV БЕЗ закриття Ambient, `BACK` чисто закриває Ambient без дублювання годинника (`17`–`22`).
6. **Мінігра (`ThemeRunnerView`):** вибір героя стрілкою `DPAD_RIGHT` у стані `ready` (Наруто → Гамабунта), старт по `OK`, стрибок по `DPAD_UP`, пауза по `KEYCODE_P` (`Зупинка в лісі.`), повернення в Home по `BACK` (`25`–`29`).
7. **Магазин тем (`ThemeStorePanel`) та живе перемикання всіх 4 світів виключно пультом (`Builtin` → `Ghibli` → `Hogwarts` → `Naruto`):** перевірено graceful-банер при офлайн/404 GitHub-каталогу, підтвердження видалення активної теми, та чисте живе перемикання всіх 4 тем одним `DPAD_DOWN → OK` з коректним фокусом слота #0 (`41`, `42b`, `47-live-ghibli-ok.png`, `48-live-hogwarts-ok.png`, `49-live-naruto-ok.png`).

## 5 реальних багів, виявлених на живому Android TV 16 і виправлених
1. **`FOCUSABLE_AUTO` на backdrop scrims (`SideSheetContainer.java`, `AppContextMenuPanel.java`) та `ScrollView` панелей:** на API 26–36 виклик `setClickable(true)` автоматично робить view focusable. Коли `ThemeStorePanel.rebuild()` очищав `listHost`, фокус переходив на повноекранний `SideSheetContainer` scrim (`[0,0][1920,1080]`), через що `DPAD_DOWN` не рухався, а `OK` закривав Магазин тем.
   - **Фікс:** явні `setFocusable(false); setFocusableInTouchMode(false);` у `SideSheetContainer`, `AppContextMenuPanel` та всіх `ScrollView` (`ScenesPanel`, `EffectsPanel`, `LibraryPanel`, `OrderPanel`, `SettingsPanel`, `ThemeStorePanel`), плюс утримання фокусу в `ThemeStorePanel.rebuild()` та висококонтрастний фокус-стан `styleChip()` (`pal.paper` + `2.5dp` золота рамка + `scale 1.04f`).
2. **Випадковий перехід `DPAD_DOWN` на кнопку «Видалити» у `ThemeStorePanel.java`:** оскільки вбудована тема не має кнопки «Видалити», її кнопка «Застосувати» розташована праворуч над «Видалити» наступного рядка.
   - **Фікс:** `wireStoreFocus()` задає явний вертикальний ланцюжок `nextFocusDownId`/`nextFocusUpId` виключно по першій (основній) кнопці кожного рядка (`Застосувати`/`Завантажити`); «Видалити» досягається лише свідомим `DPAD_RIGHT`.
3. **Фокус на «Весь архів» замість слота #0 при холодному старті (`MainActivity.java`):** `bindInitialState()` відпрацьовував до завершення `reloadAppsAsync()` і знімав `coldHomePendingFocus` на порожньому доці.
   - **Фікс:** додано прапорець `initialInventoryLoaded`, який скидає `coldHomePendingFocus = true; lastFocusedPackageId = null;` при першому реальному завантаженні списку застосунків.
4. **`OktiTV.ps1` `Publish-ThemePacks`:** звертався до `$manifest.id` замість `$manifest.meta.id` (помилка під `Set-StrictMode -Version Latest`). Виправлено.
5. **`OktiTV.ps1` `PushThemes`:** при холодному ADB-демоні `adb devices` не бачив запущений емулятор. Додано `adb start-server` + паузу 400 мс перед `Get-OnlineEmulatorSerial`.

## Підсумок верифікації
- **Збірка та тести:** `OktiTV.ps1 -Action Build` — **PASS**, **30/30** unit-тестів PASS (включно з новими тестами на non-focusable scrims і вертикальний фокус `ThemeStorePanel`), `lintDebug` = **0 помилок**.
- **APK:** `releases/OktiTV-1.0.0-debug.apk` (`649 146` Б = `0.62` МБ, SHA-256 `E8EBCCC990F9F14DB88B8322D4E9B2A9C466E7FDE650E2C70F76312C11B6F743`).
- **Стабільність і пам'ять на живому TV:** **0 крашів** (`AndroidRuntime:E` порожній), **TOTAL PSS = 70 969 KiB (69.3 MiB)** після 3 послідовних живих перемикань світів.
- **Старі репозиторії:** `NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher` — `CLEAN`.
