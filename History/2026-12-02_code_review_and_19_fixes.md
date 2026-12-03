# 2026-12-02 — Повний код-рев'ю Okti TV та виправлення всіх 19 знайдених проблем

## Виконані виправлення (1–19)
1. **Візуальний фокус кнопок і контролів (#1, #2):** `OutlinedGlyphButton`, `EffectShortcutButton`, `OktiSwitch`, `OktiSeekBar` переведено з перезатираних конструкторних `OnFocusChangeListener` на нативні `isFocused()` + `onFocusChanged()`. У `MainActivity` очищення `FocusOverlayView` перенесено на `ViewTreeObserver.OnGlobalFocusChangeListener`.
2. **Focus trap у панелях (#3):** `showPanel()` блокує `homeShell.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS)`, `closeAllPanels()` повертає `FOCUS_AFTER_DESCENDANTS`; `PickerGrid.wireGridFocus(grid, closeButton)` та `SideSheetContainer` замикають краї навігації.
3. **Навігація дока та `MENU` (#4):** `DockView.wireUpNavigation()` прив'язує `nextFocusUpId` для кожної картки дока; у `MainActivity.dispatchKeyEvent()` додано перемикання Налаштувань по `KeyEvent.KEYCODE_MENU`.
4. **Сцени та Ефекти (#5):** `ScenesPanel.rebuild(focusId)` і `EffectsPanel.rebuild(focusId)` зберігають фокус; `FocusEffectDriver` отримав `addBitmapLoadedListener`/`removeBitmapLoadedListener` для оновлення прев'ю в `EffectsPanel`; `trimMemoryToCurrentEffect()` перенесено на закриття `EffectsPanel`.
5. **Магазин тем (#6):** `ThemeStorePanel.focusInitial()` шукає першу реально focusable кнопку по всіх рядках (фолбек `refreshBtn` / `closeButton`), фокус відновлюється після `rebuild()`, видалений preview `Bitmap` коректно звільняється `recycle()`.
6. **Безпечний `recreate()` (#7):** `switchThemeAndRecreate()` більше не ресайклить бітмапи прикріплених View до `recreate()`; `brandLogoView` очищується перед `brandLogoBitmap.recycle()` у `onDestroy()`.
7. **`Spinner` у Налаштуваннях (#8) та оновлення стану (#15):** у `getDropDownView()` додано `StateListDrawable` з акцентною підсвіткою для `state_focused`/`state_selected`/`state_pressed`; додано `SettingsPanel.refreshState()` (оновлює підписи «Ефекти фокусу» і «Звук і музика» та повертає на головне меню).
8. **`TVKeyHelper` (#9):** `setOnFocusChangeListener` перенесено ДО `TVKeyHelper.attach()` у `DockView` та `LibraryPanel`, щоб втрата фокусу скасовувала таймер довгого `OK`.
9. **Повноекранний TV-режим, `configChanges`, `onResume()` (#10):** `Theme.Material.NoActionBar.Fullscreen`, `configChanges`, `applyImmersiveFullscreen()` та відновлення фокусу в `onResume()`.
10. **Асинхронний I/O off-UI-thread (#11) та захоплення `ThemeAssetProvider` (#14):** асинхронне декодування в `DockView` (`iconExecutor`), `ScenesPanel` (`thumbExecutor`), `LibraryPanel` (`iconExecutor`), фонове сканування й прев'ю в `ThemeStorePanel` (`worker`); локальне захоплення `ThemeAssetProvider` перед `execute(...)` у всіх рендерерах та ранері.
11. **Зменшення 60 FPS навантаження (#12):** об'єднано `decorRunnable` + `crossfadeRunnable` в один `frameRunnable` у `ThemeBackgroundView`; додано `FocusEffectDriver.isEffectIdle()` для зупинки 60 FPS циклу `FocusOverlayView` у спокої (Гамабунта).
12. **Fallback запуску додатків (#13), `OrderPanel` (#16), `ThemeRunnerView` (#17), reuse `GradientDrawable` (#19):** збережено `activityName` в `AppItem` як fallback у `AppManager.launchApp()`; вимкнені стрілки `OrderPanel` стали `focusable=false`; у `ThemeRunnerView` ігнорується key-repeat і заблокована зміна героя під час бігу; картки й рядки перевикористовують `GradientDrawable`.
13. **Регресійні тести (#18):** додано `OktiBehaviorRegressionTest` (5 нових тестів на всі ключові інваріанти).

## Верифікація
- `Build.ps1`: **PASS** — **22/22 тестів PASS**, `lintDebug` = 0 помилок.
- APK: `releases/OktiTV-1.0.0-debug.apk` (**640 254 Б = 0.61 МБ**, SHA-256 `FF8E214C7E52795900C574A1FBC846FDC0CF7C4B58C588665207D5CA2780DAD9`).
- `compare_frames.py` (`verification/parity-compare/post-review-1827/`): **Ghibli 98.8%** (`MAE 2.47`), **Naruto 97.4%** (`MAE 2.73`), **Hogwarts 97.1%** (`MAE 2.93`) — жодних візуальних регресій.
- `NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`: `CLEAN`.
