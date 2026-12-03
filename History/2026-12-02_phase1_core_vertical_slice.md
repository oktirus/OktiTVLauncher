# 2026-12-02 — Фаза 1: Вертикальний зріз Core APK Okti TV (`OktiTVLauncher`)

## Що виконано
1. Перейменовано `ThemeTVLauncher/` → `OktiTVLauncher/`, зафіксовано затверджені рішення в `docs/PLAN.md`, `PROJECT.md`, `AGENTS.md`:
   - Назва: **Okti TV**, `applicationId`: `ua.oktirus.tv.okti`.
   - Ультралегка вбудована стартова тема `builtin` + спільний fallback-шрифт `assets/fonts/NunitoSans.ttf`.
   - Окремий репозиторій тем `oktirus/OktiTVThemes`.
2. Розгорнуто ізольований Gradle-проєкт (`Java 17`, `AGP 8.5.2`, `minSdk 26`, `targetSdk 34`, 0 runtime-залежностей), `Build.ps1` з ASCII-staging.
3. Реалізовано ядро `ua.oktirus.tv.okti`:
   - `theme/`: `ThemeAssetProvider`, `ThemePalette`, `ThemeStrings`, `ThemeDescriptor`, `ThemeParser`, `ActiveTheme`, `ThemeManager`.
   - `prefs/`: `PreferencesManager` (глобальні налаштування + ізольовані per-theme ключі `theme.<id>.*`).
   - `effects/`: `FocusEffectDriver`, `BuiltinEffectDriver`.
   - `apps/`: `AppManager`, `HomeRedirectService`, `HomeScreenSetup`.
   - `audio/`: `AudioController` на базі `ThemeAssetProvider` із `musicRotation` + crossfade.
   - `updates/`: `ReleaseUpdate`, `GitHubReleaseClient`, `UpdateInstaller`, `InstallResultReceiver`, `UpdateController` (`oktirus/OktiTVLauncher` + `ua.oktirus.tv.okti`).
   - `views/` & `panels/`: `ThemeBackgroundView`, `DockView`, `FocusOverlayView`, `GlyphIconView`, `HeroTitleView`, `LauncherResourceMonitor`, `EffectShortcutButton`, `OutlinedGlyphButton`, `OktiSeekBar`, `OktiSwitch`, `ToastOverlay`, `TVKeyHelper`, `SideSheetContainer`, `AmbientOverlay`, `ScenesPanel`, `EffectsPanel`, `LibraryPanel`, `OrderPanel`, `AppContextMenuPanel`, згрупований `SettingsPanel`, `MainActivity`.
4. Згенеровано вбудовані асети через `tools/build_builtin_assets.py`.

## Верифікація
- `pwsh -NoProfile -File Build.ps1`:
  - `ThemeSystemTest`: 4/4 PASS (builtin тема, shared font, path traversal rejection, зовнішня тема з per-theme ізоляцією та fallback при видаленні).
  - `ReleaseUpdateTest`: 2/2 PASS (перевірка `oktirus/OktiTVLauncher` + `ua.oktirus.tv.okti`, відхилення чужих репо/пакетів).
  - `OktiUiRenderTest` (`@GraphicsMode(NATIVE)` Skia): 2/2 PASS (`1280×720` Home/Settings/Scenes/Library + `800×450` compact Home).
  - `lintDebug`: 0 помилок (`abortOnError true`).
  - Зібрано `releases/OktiTV-0.1.0-debug.apk` (**531 662 Б / 0.51 МБ**, SHA-256 `CB2FA8BBF5093CDB76086F6550134FC604259B73F352EE9F0F31279120A145AD`).
- Візуально оглянуто всі PNG у `verification/native-ui/`: після 1-го прогону виправлено ширину компактного доку (`DockView`) та перенесено `ToastOverlay` у верхню зону.
- Перевірено ізоляцію: жодних змін у `NarutoLauncher/`, `StudioGhibliLauncher/`, `HogwartsCinemaLauncher/`.

## Межі перевірки
- Перевірено на хості (JUnit + Robolectric Skia + lint + APK assembly). Реальний Android TV (GPU FPS, динаміки, фізичний пульт, системний HOME, реальний PSS RAM) на цій фазі не тестувався.
