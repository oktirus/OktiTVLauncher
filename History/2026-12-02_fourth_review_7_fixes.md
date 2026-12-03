# Протокол — четверте код-рев'ю та 7 виправлень (2026-12-02)

## Виявлені та виправлені дефекти
1. **`AudioController.java` (UI-потік + lifecycle):** винесено `prepareRunnerSounds()` і fallback-завантаження в `playFocusSound()` у фоновий `soundLoader` із захопленням `ThemeAssetProvider`; додано `mainHandler.removeCallbacksAndMessages(null)` у `release()`.
2. **`AudioController.java` (NPE / race при crossfade):** додано перевірки `disposed` і `musicPlayer == null` у `OnPreparedListener` методів `startTrack()` і `triggerLoopOverlap()`.
3. **`ThemeRunnerView.java`:** заблоковано `selectHero()` під час активного бігу (`"running"`) і для touch/миші; додано збереження рекорду `persistBestIfScored()` при `onPauseLifecycle()` і `release()` (ранній вихід більше не втрачає побитий рекорд); додано `performClick()` та `onDetachedFromWindow()`.
4. **`NarutoTechniqueRenderer.java`, `GhibliSpiritRenderer.java`, `HogwartsSpellRenderer.java`:** додано `mainHandler.removeCallbacksAndMessages(null)` у `release()` і `RejectedExecutionException`-guard у `ensureBitmap()`.
5. **`PickerGrid.java`:** коли сітка порожня, `topEscape` (`closeButton`) замикається сам на себе (`topEscape.getId()`), а не зберігає застарілий ID видаленої картки.
6. **`TVKeyHelper.java`:** `longPressRunnable` перевіряє `view.isAttachedToWindow() && view.hasWindowFocus()` перед викликом `onLongClick`, щоб контекстне меню не спливало після втрати вікна.
7. **`OktiTV.ps1`:** додано перевірку `$null -eq $rawChoice` перед `.Trim()` у `Show-InteractiveMenu` (чистий вихід на EOF без винятку).

## Верифікація
- `OktiTV.ps1` EOF check: exit code `0`, AST parse errors `0`.
- `OktiTV.ps1 -Action Build`: **PASS** — **28/28 тестів PASS** (11 у `OktiBehaviorRegressionTest`), `lintDebug` = **0 помилок**, `26` попереджень (знижено з `34` до `26`).
- APK: `releases/OktiTV-1.0.0-debug.apk` (`648 542 Б = 0.62 МБ`, SHA-256 `50E22C5492E90A63F874ED286861954BC1F4B7DBE6B5DA9AAB2E4586C8C23B8E`).
- Старі репозиторії (`NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`): `CLEAN`.
