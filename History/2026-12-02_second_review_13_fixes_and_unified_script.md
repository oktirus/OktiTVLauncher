# Протокол — 13 виправлень повторного код-рев'ю та об'єднаний скрипт `OktiTV.ps1` (2026-12-02)

## 1. Виправлені 13 пунктів код-рев'ю
1. **`ThemeStorePanel.java`:** розділено `networkExecutor` і `diskExecutor`, додано миттєвий `renderRows(cachedInstalled)` при старті завантаження й живе оновлення тексту кнопки «Скасувати (X%)» без блокування сканування.
2. **`UpdateController.java`:** додано `formatMiB(long bytes)` із точністю до 0.1 МіБ (`0.6 МіБ` замість `0 МіБ`).
3. **`AppContextMenuPanel.java`:** додано закриття по кліку на затемнення scrim, `card.setClickable(true)` та замикання країв D-pad для 4 кнопок дій.
4. **`SettingsPanel.java`:** у `showPage()` додано `wirePageFocus()`, що зв'язує `sheetContainer.getCloseButton()` із першим фокусованим рядком і замикає `DOWN` на останньому.
5. **`FocusOverlayView.java`:** `setEffectId()` подовжує `settleUntilMs` на 320 мс, щоб перемикання аура ↔ маскот плавно сходилося до нового масштабу.
6. **`MainActivity.java`:** у `onWindowFocusChanged(true)` додано відновлення фокусу Home після закриття системних діалогів.
7. **`SpriteAuraEffectDriver.java`, `BuiltinEffectDriver.java`, `FocusEffectRegistry.java`:** винесено декодування sprite-пластин у фоновий `decodeExecutor` із callback-підпискою та прибрано `new RectF()` на кожному кадрі/прев'ю.
8. **`AudioController.java`:** завантаження `SoundPool` винесено у фоновий `soundLoader` із захопленням `ThemeAssetProvider` і зупинкою в `release()`.
9. **`MainActivity.java`:** додано ліміт `MAX_IMPORT_ZIP_BYTES = 80 МБ` під час копіювання SAF-потоку в кеш.
10. **`LauncherResourceMonitor.java`:** додано `disposed`-guard проти `RejectedExecutionException` після `close()`.
11. **`ToastOverlay.java` + `MainActivity.java`:** очищення відкладеного `hideRunnable` в `onDetachedFromWindow()` і `releaseRuntimeResources()`.
12. **`HomeRedirectService.java`:** null-safe перевірка `getResolveInfo()` та `serviceInfo` в `isEnabled()`.
13. **`GitHubHttpHelper.java`, `GitHubReleaseClient.java`, `ThemeStoreClient.java`, `ThemeCatalogEntry.java`, `ThemeParser.java`, `ThemeInstaller.java`:** винесено спільний HTTPS/redirect/allowlist helper, додано fail-fast валідацію `defaults.sceneId`/`techniqueId` і canonical-перевірку асетів у `stagingDir`.

## 2. Єдиний скрипт керування
- Об'єднано `Build.ps1` і `Start-Emulator.ps1` у єдиний `OktiTV.ps1` із інтерактивним меню (`1..7`, `0`) і прямим CLI `-Action` (`Build`, `Emulator`, `BuildAndRun`, `FullDeploy`, `PushThemes`, `PackThemes`, `StopEmulator`).
- Видалено застарілі `Build.ps1` і `Start-Emulator.ps1`, оновлено посилання в `PROJECT.md`.

## 3. Верифікація
- `OktiTV.ps1`: `Parser::ParseFile` = 0 помилок, інтерактивний вихід `0` працює, preflight на неіснуючий AVD повертає exit code `1`.
- `OktiTV.ps1 -Action Build`: **PASS** — **25/25 unit-тестів PASS** (8 у `OktiBehaviorRegressionTest`), `lintDebug` = **0 помилок**.
- Артефакт: `releases/OktiTV-1.0.0-debug.apk` (**644 830 Б = 0.61 МБ**, SHA-256 `8D08F2E2AB4780275002108F977FBBA3DAB169A39557B3306CE955DD40947A6C`).
- Репозиторії `NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`: `CLEAN`.
