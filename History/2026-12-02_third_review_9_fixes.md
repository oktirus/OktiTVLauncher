# Протокол — третє код-рев'ю та 9 виправлень (2026-12-02)

## Виявлені та виправлені дефекти
1. **`MainActivity.exitAmbientMode()` + `AmbientOverlay.java` (критичний TV-баг):** при натисканні `BACK`/`MENU`/`HOME` під час Ambient `ambientOverlay` лишався `VISIBLE` поверх `homeShell` (подвійні годинники), після `onPause()` → `onResume()` годинник Ambient завмирав, а клавіші гучності збивали Ambient і не змінювали звук. Виправлено: `hideQuietly()` у `exitAmbientMode()`, `resume()` у `MainActivity.onResume()`, пропуск `KEYCODE_VOLUME_*`, очищення `handler` у `onDetachedFromWindow()`.
2. **`SettingsPanel.wirePageFocus()` (критичний D-pad баг на підсторінках):** на підсторінках із `OktiSwitch`/`OktiSeekBar`/`Spinner` усередині нефокусованих рядків `wirePageFocus` перевіряв лише прямих дітей і міг замикати `closeButton` на себе. Переведено на `page.addFocusables(..., FOCUS_FORWARD)` із повним зв'язуванням `closeButton` ↔ контролів і замиканням `LEFT`/`RIGHT` для не-слайдерів.
3. **`OktiSwitch.java` + `OktiSeekBar.java`:** прибрано ручний `toggle()` у `OktiSwitch.onKeyUp` (що лишав `pressed`-стан і дублював стандартний clickable `performClick()`), додано `performClick()` у `OktiSeekBar`.
4. **`OrderPanel.java`:** при натисканні «Прибрати з обраного» фокус зникав; тепер переходить на сусідній рядок (або `closeButton`, якщо список порожній), зв'язано `closeButton` ↔ кнопки рядків і замкнено краї.
5. **`ThemeStorePanel.java`:** збережено фокус на кнопці «Скасувати» при старті завантаження і відновлення фокусу після скасування; зв'язано `closeButton` ↔ `refreshBtn`/`importBtn` ↔ `listHost`.
6. **`MainActivity.closeAllPanels()`:** додано скасування активної операції `themeStorePanel.cancelActiveOperation()` при закритті панелі по `BACK`/`HOME`.
7. **`ThemeManager.java`:** `tryLoadExternal()` перевіряє `minCoreVersion <= CURRENT_CORE_VERSION` (безпечний fallback на `builtin`), а `listInstalledThemes()` детерміновано сортує каталоги тем за назвою.
8. **`ThemeBackgroundView.java`:** `setMotionEnabled(false)` негайно завершує активний crossfade (просуває `nextBitmap` у `currentBitmap`), замість зависання на півдорозі.
9. **Lint & Locale:** виправлено `DefaultLocale` (`.toUpperCase(Locale.getDefault())` у `DockView`, `LibraryPanel`, `SideSheetContainer`) і видалено зайві перевірки `ObsoleteSdkInt` (`SDK_INT >= O`) у `ThemeAssetProvider`.

## Верифікація
- `OktiTV.ps1 -Action Build`: **PASS** — **27/27 тестів PASS** (10 у `OktiBehaviorRegressionTest`), `lintDebug` = **0 помилок**, попереджень знизилося з `34` до `27`.
- APK: `releases/OktiTV-1.0.0-debug.apk` (`647 534 Б = 0.62 МБ`, SHA-256 `E04891B4B50FD46385A87456503C76171C8D2BB577F2B61D4ACA7516231AA637`).
- Старі репозиторії (`NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`): `CLEAN`.
