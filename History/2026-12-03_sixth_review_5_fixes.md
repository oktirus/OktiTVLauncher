# Протокол — шосте код-рев'ю та 5 виправлень (2026-12-03)

## Виявлені та виправлені дефекти
1. **Hot-path `Color.parseColor("#...")` у всіх трьох 60-FPS рендерерах (`NarutoTechniqueRenderer`: 69, `GhibliSpiritRenderer`: 19, `HogwartsSpellRenderer`: 35 — разом 123 виклики):** замінено на compile-time ARGB-літерали (`0xFF...` / `0xAA...`), прибрано парсинг рядків на кожному кадрі без жодної візуальної зміни; DEX зменшився на 536 Б.
2. **`HogwartsSpellRenderer.drawGoldenSnitch()`:** додано `% TAU` wrap для кутів частинок перед `Math.cos`/`Math.sin`.
3. **`AppManager.launchApp()` / `openSettings()`:** додано `disposed`-guard і розділено повідомлення: `(демо)` із читабельною назвою лише для `preview.*`, а для видаленого/недоступного реального застосунку — «Застосунок недоступний або видалений».
4. **`ThemeRunnerView.java`:** додано перевірку `stageRect.width() <= 1f || stageRect.height() <= 1f` перед `canvas.scale(...)` (захист від сингулярної матриці на тісному в'юпорті) та `isShutdown()`/`RejectedExecutionException`-guard у `loadBitmapAsync()`.
5. **`RunnerConfig.java`:** клампінг розмірів і каденції героїв/перешкод до безпечних додатних мінімумів у `parse()` / `parseObstacle()`, щоб пошкоджений сторонній `theme.json` не міг зламати фізику раннера.

## Верифікація
- `OktiTV.ps1 -Action Build`: **PASS** — **30/30 тестів PASS** (`13` у `OktiBehaviorRegressionTest`), `lintDebug` = **0 помилок** (`26` попереджень).
- APK: `releases/OktiTV-1.0.0-debug.apk` (`648 570 Б = 0.62 МБ`, SHA-256 `1FE83ED3ADC9EDD364C8BAF0A5954579B702E0E3C3757BA81456C7E5C7C6DECA`).
- Старі репозиторії (`NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`): `CLEAN`.
