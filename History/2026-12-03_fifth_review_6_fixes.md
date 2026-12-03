# Протокол — п'яте код-рев'ю та 6 виправлень (2026-12-03)

## Виявлені та виправлені дефекти
1. **`MainActivity.onAppsInventoryReady()`:** фонове оновлення списку застосунків перезбирало `LibraryPanel`/`OrderPanel` без відновлення фокусу, якщо одна з цих панелей була відкрита. Додано `focusInitial()` для активної відкритої панелі.
2. **`MainActivity.wireSpatialNavigation()`:** `effectShortcutButton` (справа над доком) по `DOWN` перекидав фокус на крайній лівий слот (`firstCard`) замість правого краю дока (`archiveCard`). Виправлено на `archiveCard` (симетрично з `DockView.wireUpNavigation`).
3. **`MainActivity` (`UpdateController.canPrompt`):** автоматичний діалог оновлення міг спливти поверх `AmbientOverlay`. Додано перевірку `ambientOverlay.getVisibility() != View.VISIBLE`.
4. **`UpdateController.showReady()` / `install()`:** додано захист від `NullPointerException` / видаленого кеш-файлу (`readyUpdate == null || readyApk == null || !readyApk.isFile()`) при поверненні з системних налаштувань дозволу.
5. **`SettingsPanel.refreshMusicCountdown()`:** 1-секундний таймер зворотного відліку треку запускався при відкритті *будь-якої* групи налаштувань, навіть якщо `audioPage` не на екрані. Тепер працює лише коли `activePage == audioPage`.
6. **Shutdown-захист і cleanup:** `HomeScreenSetup.close()` тепер чистить `mainHandler.removeCallbacksAndMessages(null)` і `prompt = null`; додано `isShutdown()`/`RejectedExecutionException` guards у `DockView`, `ThemeBackgroundView`, `ScenesPanel`, `LibraryPanel`, `ThemeStorePanel`.

## Верифікація
- `OktiTV.ps1 -Action Build`: **PASS** — **29/29 тестів PASS** (`12` у `OktiBehaviorRegressionTest`), `lintDebug` = **0 помилок** (`26` попереджень).
- APK: `releases/OktiTV-1.0.0-debug.apk` (`649 106 Б = 0.62 МБ`, SHA-256 `60B03B43CBE6AEC1C3AE4785FE0F5239F17E6F7DF5FBF762B34E90F3756DF842`).
- Старі репозиторії (`NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`): `CLEAN`.
