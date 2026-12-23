# Okti TV (`OktiTVLauncher`) — План об'єднаного нативного Android TV лаунчера з магазином тем

> **Статус:** Затверджені рішення зафіксовано (2026-12-02). Стартує Фаза 1 — вертикальний зріз Core APK з вбудованою базовою темою. Існуючі проєкти (`NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`) залишаються повністю недоторканими.

### Затверджені рішення
1. **Ідентичність:** Назва на TV — **Okti TV** (відображувану назву та банер можна змінити у будь-який момент без втрати сумісності оновлень), тека та Core-репозиторій — `OktiTVLauncher`, `applicationId` / namespace — `ua.oktirus.tv.okti`.
2. **Перший запуск без інтернету:** Ультралегка вбудована базова тема `builtin` (~0.7–1.2 МБ) + ненав'язлива підказка відкрити Магазин тем при першому старті.
3. **Хостинг тем:** Окремий публічний GitHub-репозиторій `oktirus/OktiTVThemes` для `themes-index.json` і `.zip`-паків тем (незалежно від релізів Core APK `oktirus/OktiTVLauncher`).
4. **Шрифти:** Базовий `NunitoSans.ttf` живе у Core APK (`assets/fonts/NunitoSans.ttf`) як спільний UI-fallback; декоративні та тематичні шрифти (`Caveat`, `Philosopher` тощо) пакуються у відповідні `.zip`-теми.

---

## 1. Мета та архітектурний принцип (Варіант A)

Об'єднати технічно спільну платформу трьох тематичних лаунчерів (**Naruto · Коноха**, **Долина Ghibli**, **Гоґвортс · Кінохроніки**) в **один самостійний Android TV застосунок**, не роздуваючи APK асетами всіх тем одразу:

- **Core APK (~0.6–1.8 МБ):** містить єдиний нативний рушій (Android Views + Custom Canvas, чистий Android SDK без сторонніх бібліотек), легкі процедурні драйвери ефектів (~100 КБ у DEX), уніфікований раннер, вбудований **Магазин тем** у Налаштуваннях та одну ультралегку вбудовану базову тему (щоб лаунчер гарантовано запускався офлайн на чистому TV).
- **Зовнішні Theme Packs (`.zip`):** усі важкі асети (~97–98.7% ваги нинішніх APK — шпалери, мініатюри, іконки, OST/SFX аудіо, шрифти, спрайти мінігри) + декларативний `theme.json` завантажуються на вимогу через **Налаштування → Теми** (або локально з `.zip`) і зберігаються у внутрішньому сховищі `filesDir/themes/<themeId>/`. Користувач може тримати 1 або кілька тем, миттєво перемикати їх без втрати HOME/обраного й видаляти непотрібні.

---

## 2. Базова кодова база та вирівнювання відмінностей між 3 лаунчерами

За результатами аудиту `git log`, `git status` і коду трьох проєктів:

1. **Фундамент — `NarutoLauncher/native-parity` (актуальний робочий стан):**
   - Це батьківська кодова база, яка містить найсвіжіші локальні напрацювання (17 файлів у робочому дереві: `RunnerCue`, runner audio, фікси `AppManager`, `HomeRedirectService`, `ChakraFocusView`, `UpdateController`, `RunnerHudLayout`), а також найповніший `TechniqueRenderer` (10 технік із перевіреним паритетом).
2. **Точкове підтягування покращень із `StudioGhibliLauncher` (`v1.1.0–1.1.1`) та `HogwartsCinemaLauncher` (`v1.0.0`):**
   - `LauncherResourceMonitor` (опційний індикатор CPU/RAM у кутку, вмикається в Налаштуваннях).
   - `musicRotation` + плавний crossfade фонової музики в `AudioController`.
   - Згрупований `SettingsPanel` (секції + новий розділ «Теми / Магазин тем»).
   - Фікси гонок кешу й діалогів у `UpdateController` (`v1.1.1`) та зупинка audio preview при виході/паузі.
   - Універсальна підтримка **N героїв** у `RunnerPhysics` (2 у Naruto, 3 у Ghibli, 3 у Hogwarts, довільна кількість у майбутніх темах).
   - Перевірка монотонного часу (`SystemClock.uptimeMillis()`) у всіх анімаціях і `BackgroundView`.

**Результат:** жодна фіча жодного з трьох лаунчерів не губиться; новий лаунчер одразу стартує з найчистішою об'єднаною базою.

---

## 3. Структура єдиного рушія та межа «Код vs Theme Pack»

### 3.1. Що живе в Core APK
| Шар | Призначення |
|---|---|
| `core/theme/ThemeAssetProvider` | Єдина точка доступу до файлів теми (`openStream`, `openAudioSource`, `loadTypeface`, `exists`). Працює прозоро для вбудованої теми (`AssetManager`) і встановлених тем (`File` у `filesDir/themes/<id>/`). Замінює прямі `getAssets()` у всіх 9 класах. |
| `core/theme/ThemeDescriptor` + `ThemeParser` | Парсинг і строга валідація `theme.json` (кольори, шрифти, рядки, каталог сцен/цитат/ефектів/музики/звуків, конфіг раннера, `schemaVersion`, перевірка наявності обов'язкових файлів). |
| `core/theme/ThemeManager` | Зберігання активної теми, перелік встановлених тем, перемикання, безпечний fallback на `builtin` при пошкодженні паку. |
| `core/theme/ThemeStoreController` + `ThemeRepositoryClient` | **Магазин тем:** завантаження `themes-index.json` з GitHub Releases (HTTPS allowlist, SHA-256, bounded stream, cancel), розпакування `.zip` із захистом від Zip Slip, атомарна заміна директорії, видалення тем, офлайн-імпорт `.zip`. |
| `core/theme/ActiveTheme` | Runtime-токени (кольори, градієнти scrim, кешовані `Typeface` із `clearCache()` при перемиканні теми). |
| `effects/FocusEffectDriver` + `FocusEffectRegistry` | Легкі процедурні драйвери ефектів фокусу: `builtin` (мінімальний), `naruto` (10 технік), `ghibli` (6 духів), `hogwarts` (6 заклять) + універсальний data-driven `sprite_aura` для нових тем без оновлення Core APK. |
| `game/RunnerPhysics` + `game/ThemeRunnerView` + `game/RunnerHudLayout` | **Єдина уніфікована мінігра**, на 100% керована конфігом `runner` із `theme.json` + асетами теми. |
| `views/ThemeBackgroundView` | Спільний фон із crossfade 1.6 с, паралаксом, налаштовуваними scrim-градієнтами та єдиним набором частинок (`leaf`, `rain`, `snow`, `dust`, `ember`, `candle`, `owl_feather`, `petal`, `mist`). |
| `views/GlyphIconView` | 9 фіксованих слотів ролей (`GAME`, `SETTINGS`, `SCENES`, `EFFECTS`, `CLOSE`, `EMBLEM`, `UP`, `DOWN`, `PIN`): спочатку завантажує `glyphs/<role>.webp` із теми (якщо є), інакше малює векторний стиль (`glyphStyle`: `minimal` / `naruto` / `ghibli` / `hogwarts`). |
| `apps/`, `audio/`, `panels/`, `prefs/`, `updates/` | Усі наявні механізми лаунчера, очищені від хардкоду конкретного твору. |

### 3.2. Що живе у зовнішньому `theme-<id>-v<n>.zip`
```text
theme-naruto-v1.zip
├── theme.json                 # Маніфест, палітра, шрифти, каталог, рядки UI, конфіг мінігри
├── preview.webp               # Прев'ю 640×360 для картки у Магазині тем
├── fonts/                     # TTF-шрифти теми (якщо потрібні відмінні від базового)
├── scenes/                    # scene-<id>.jpg + thumb-<id>.webp
├── icons/                     # 20 тематичних іконок застосунків (icon-<kind>.webp, icon-archive.webp)
├── effects/                   # Спрайти ефектів (effect-*.webp)
├── glyphs/                    # Опційно: кастомні іконки для 9 кнопок інтерфейсу
├── game/                      # Фон раннера, дорога (опц.), спрайти героїв та 3 перешкод
└── audio/                     # OST (.ogg), focus/confirm/ui звуки (.wav), audio/runner/* (.wav)
```

---

## 4. Уніфікація мінігри (`UnifiedRunner`)

### 4.1. Фактичне порівняння трьох ігор (підтверджено по коду)
Усі три мінігри **вже мають ідентичну математичну модель і керування**:
- Координатний простір: `W = 1280.0`, `H = 540.0`, `GROUND = 440.0`.
- Фізика: `speed = min(760, 360 + distance * 0.012)`, `jump vy = -810`, `gravity = 2100`, `crouch = 0.72s` (або fast-fall `vy >= 400` у повітрі), hitbox `x = 185`, `duckHeight = 28`, дистанція спавну `1.28 + rand * 0.72`, `score = floor(distance / 10)`.
- Рівно **3 слоти перешкод** за роллю:
  1. `low` (низька наземна, 50% шанс) — Naruto: `log` (64×48), Ghibli: `stone` (64×48), Hogwarts: `cauldron` (62×50).
  2. `tall` (висока наземна) — Naruto: `stake` (40×74), Ghibli: `stump` (40×74), Hogwarts: `tower` (44×74).
  3. `aerial` (повітряна після `distance > 900`, `y = GROUND - 96`, треба присісти/підкат) — Naruto: `shuriken` (42×34, обертається), Ghibli: `bird` (2-кадровий помах крил), Hogwarts: `bludger` (42×36, обертається).

### 4.2. Як звести все в ОДИН `ThemeRunnerView` + `RunnerPhysics` (0 тематичних Java-класів)
1. **`RunnerPhysics` стає повністю data-driven:**
   - Приймає `RunnerConfig` (список `List<HeroDef>` та `ObstacleSlot[3]`) замість жорстких констант `HERO_NARUTO` / `HERO_HARRY`.
   - `HeroDef` описує: `id`, `name`, `shortName`, `motto`, `width`, `height`, `cadence`, `hopCurve` (`none` / `steps` / `sine`), `hopAmplitude`, `shadowWidth`, `spriteSpec`.
   - Одинакова фізика, однакові хітбокси (з точністю до `width`/`height` героя), однакові правила спавну та підрахунку очок.
2. **Уніфікація візуалу та спрайтів у `ThemeRunnerView`:**
   - **HUD і керування:** єдина сучасна адаптивна верстка (`RunnerHudLayout`, динамічна кількість кнопок героїв `1..N`, однакові підказки D-pad `OK/↑`, `↓`, `←/→`, `Back`, однаковий overlay `ready`/`paused`/`over` з текстами й кольорами з `theme.json`).
   - **Фон і дорога:**
     - `backdropAsset` (панорама з налаштовуваним `scrollFactor`: `0.0` статика або `0.35` безшовний тайл) + опційний `groundAsset` (тайл землі, як у Ghibli) або параметризована дорога (`roadColor`, `roadTrimColor`, `dashColor`, `dustColor`).
   - **Перешкоди (3 слоти `low`, `tall`, `aerial`):**
     - Для кожного слоту в `theme.json` задаються `width`, `height`, `frames[]` (1 або 2 `.webp` спрайти, напр. `obs-bird-up` + `obs-bird-down` для анімації птаха), `spinDegPerSec` (для сюрікена / блаждера), `padPx`, і `fallbackShape` (`rect` / `circle` / `star` / `tower`) + кольори на випадок відсутності спрайта.
     - *Порада:* для Naruto можна додатково підготувати 3 чисті `.webp`-спрайти (`log`, `stake`, `shuriken`) або лишити `fallbackShape` + `shuriken` процедурним — обидва варіанти підтримуються одним кодом.
   - **Атласи героїв (без перемальовування існуючих асетів):**
     - Підтримуємо в `spriteSpec` 3 прості режими читання кадрів, щоб миттєво перенести всі наявні спрайти Naruto, Ghibli та Hogwarts 1-в-1:
       - `grid_4x2` (`motion`: 4×2 по 256px, `slide`: 2×2 — як у Naruto та Ghibli),
       - `strip_5x1` (`motion`: 5×1, `slide`: 2×1 — як у Гаррі та Гедвіґи),
       - `pair_2` (`idle` + `active` окремі спрайти — як у Золотого снича).
     - А при пакуванні `pack_theme.py` за бажанням можна уніфікувати всі нові теми в єдиний стандарт `grid_4x2` або `strip_6x1`.
3. **Рекорди:** зберігаються за ключем `theme_<themeId>_runner_best_<heroId>`, останній герой — `theme_<themeId>_runner_last_hero`.

---

## 5. Магазин тем (`Theme Store`) у Налаштуваннях

### 5.1. UX і навігація з пульта (D-pad)
У `SettingsPanel` додається головна секція **«Оформлення та теми»**:
- Рядок поточної активної теми + кнопка **«Магазин тем…»**, яка відкриває повноекранну або широку бічну панель `ThemeStorePanel` (з повним D-pad фокусом, без подвійного курсора, Back повертає в Settings).
- **Елементи `ThemeStorePanel`:**
  1. **Шапка:** кількість встановлених тем, зайнятий простір на TV (МБ), кнопка **«Оновити каталог»**, кнопка **«Імпорт .zip»** (офлайн).
  2. **Сітка / список карток тем** (прев'ю 16:9, назва, короткий опис, версія, розмір `.zip` у МБ, бейдж статусу):
     - `Активна` — кнопки: *Оновити* (якщо в каталозі вища `version`), *Інфо*.
     - `Встановлена` — кнопки: **«Застосувати»**, *Оновити* (якщо є), **«Видалити»**.
     - `Доступна в каталозі` — кнопка **«Завантажити (X.X МБ)»**.
  3. **Прогрес завантаження:** індикатор `%`, статус (`Завантаження…` → `Перевірка SHA-256…` → `Розпакування…` → `Готово`), кнопка **«Скасувати»** (і `Back` коректно обриває стрім та прибирає `.part` / `.staging`).
  4. **Застосування теми:**
     - Підтвердження або одразу застосування → повне звільнення ресурсів (`BackgroundView.release()`, `AudioController.release()`, `EffectRenderer.release()`, `ThemeRunnerView.release()`, скидання `ActiveTheme` шрифтів) → запис `activeThemeId` у `SharedPreferences` → `MainActivity.recreate()`.
     - Після пересоздання `MainActivity` автоматично підхоплює per-theme сцену, техніку, трек, палітру, шрифти та іконки, а глобальні `pins`, гучність, `motion`, `HOME` та `HomeRedirectService` залишаються недоторканими.
  5. **Видалення теми:**
     - Діалог підтвердження із зазначенням обсягу, що звільниться.
     - Якщо користувач видаляє **активну** тему — лаунчер спершу автоматично перемикається на іншу встановлену тему (або на вбудовану базову `builtin`), і тільки після цього видаляє файли старої теми.
     - Вбудовану базову тему (`builtin`) видалити не можна — це гарантія, що лаунчер ніколи не залишиться «голим».

### 5.2. Безпека, транспорт і формат `themes-index.json`
Перевикористовується перевірена архітектура `GitHubReleaseClient` (без PAT у APK, лише HTTPS `github.com` / `api.github.com` / `*.githubusercontent.com`):
- Каталог `themes-index.json` лежить у релізі окремого GitHub-репозиторію (напр., `oktirus/ThemeTVLauncher` або `oktirus/LauncherThemes`, остаточну назву затверджуємо окремо).
- Приклад запису в `themes-index.json`:
```json
{
  "schemaVersion": 1,
  "themes": [
    {
      "id": "naruto",
      "name": "Наруто · Коноха",
      "subtitle": "Селище Схованого Листа · 10 технік чакри",
      "version": 1,
      "minCoreVersion": 1,
      "bytes": 15200000,
      "sha256": "<64-hex>",
      "zipUrl": "https://github.com/.../theme-naruto-v1.zip",
      "previewUrl": "https://github.com/.../preview-naruto-v1.webp"
    }
  ]
}
```
- **Захисні інваріанти встановлення паку:**
  1. Перевірка `usableSpace >= zipBytes * 2.5 + 10 MB` (на `.part` + розпакування).
  2. Стримінг без буферизації в RAM у `themes/_downloads/<id>.zip.part`, жорсткий ліміт розміру (напр. max 80 МБ на пак), перевірка `Content-Length` і `SHA-256`.
  3. Захист від **Zip Slip**: кожен запис архіву нормалізується через `getCanonicalPath()` і мусить лежати суворо всередині `themes/<id>.staging/`, без симлінків і без `..`; ліміт кількості файлів (напр. max 500) та сумарного розпакованого розміру (захист від Zip Bomb).
  4. Валідація `theme.json` **до** коміту (перевірка `schemaVersion`, `minCoreVersion`, обов'язкових полів і існування ключових асетів).
  5. Атомарне перемикання: `themes/<id>` → `themes/<id>.old`, `themes/<id>.staging` → `themes/<id>`, потім видалення `.old` і `.zip`. При будь-якій помилці — чистий rollback.
  6. Кеш прев'юшок каталогу (`cacheDir/theme-previews/`) обмежений за розміром і чиститься на `onTrimMemory()`.

---

## 6. Контракт `theme.json` (Schema v1)

Мінімальний повний набір секцій:
- `schemaVersion`: `1`
- `meta`: `id`, `version`, `minCoreVersion`, `name`, `subtitle`, `effectDriver` (`builtin` | `naruto` | `ghibli` | `hogwarts` | `sprite_aura`), `glyphStyle`, `brandLogoAsset` (опц.)
- `palette`: `bg`, `ink`, `paper`, `accent`, `accentSecondary`, `gold`, `muted`, `mutedLight`, `panelStart`, `panelEnd`, `cardBg`, `cardActive`, `cardBorder`, `buttonBg`, `buttonFocus`, `translucentBg`, `scrimLeft[]`, `scrimBottom[]`
- `typography`: `uiRegular`, `uiBold` (`file` + опц. `variationWght`), `displayRegular`, `displayBold`, `displayItalicBold`
- `strings`: тематичні назви розділів (`appTitle`, `libraryTitle`, `scenesTitle`, `effectsTitle`, `effectsSubtitle`, `settingsTitle`, `gameTitle`, `ambientHint`, `emptyFavoritesHint`, тощо)
- `defaults`: `sceneId`, `techniqueId`, `musicId`, `highlightSoundId`, `runnerHeroId`
- `scenes[]`: `id`, `title`, `subtitle`, `badge`, `accentHex`, `darkText`, `heroTitleHtml`, `heroDesc`, `image`, `thumb`, `particles`, `particlePalette[]`
- `quotes{}`: `sceneId -> { id, author, text }`
- `techniques[]`: `id`, `name`, `subtitle`, `accentHex`, `mode`, `description`, `confirmAudio`, `focusAudio`
- `musicTracks[]`: `id`, `title`, `asset`
- `highlightSounds[]`: `id`, `title`, `asset`
- `audio`: `uiConfirm`, `uiFocusFallback`, `runnerJump`, `runnerSlide`, `runnerHit`, `runnerPoint`, `runnerHeroSwitch`
- `runner`: `title`, `readyTitle`, `readyDesc`, `readyCta`, `pauseTitle`, `overTitle`, `footerHint`, `backdropAsset`, `backdropScrollFactor`, `groundAsset`, `roadColors{}`, `heroes[]`, `obstacles{ low, tall, aerial }`

---

## 7. Схема зберігання `SharedPreferences`

Один файл `theme_tv_launcher_prefs_v1` із чітким розділенням:
- **Глобальні ключі (зберігаються при зміні теми):**
  `active_theme_id`, `pins`, `audio`, `ambience`, `volume`, `musicVolume`, `musicRotation`, `motion`, `rotation`, `idle`, `showResources`, `installed_themes_meta`
- **Персональні per-theme ключі (`theme.<id>.*`):**
  `theme.<id>.scene`, `theme.<id>.technique`, `theme.<id>.music`, `theme.<id>.highlightSound`, `theme.<id>.runner_last_hero`, `theme.<id>.runner_best.<heroId>`

---

## 8. Структура нового проєкту `ThemeTVLauncher/`

```text
ThemeTVLauncher/
├── AGENTS.md                         # Правила розробки проєкту
├── PROJECT.md                        # Контракт продукту
├── README.md                         # Опис, збірка Core APK і Theme Packs
├── Build.ps1                         # Збірка + unit/Robolectric тести + lint (ASCII staging)
├── build.gradle / settings.gradle    # Gradle (Java 17, AGP, API 26–34, 0 runtime deps)
├── app/
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # Новий applicationId (напр. ua.oktirus.tv.launcher)
│       │   ├── assets/builtin/       # Ультралегка вбудована тема (~0.8–1.5 МБ)
│       │   ├── res/                  # Іконка, банер, strings, ids, home_redirect.xml
│       │   └── java/ua/oktirus/tv/launcher/
│       │       ├── MainActivity.java
│       │       ├── theme/            # ActiveTheme, ThemeAssetProvider, ThemeDescriptor, ThemeParser, ThemeManager
│       │       ├── store/            # ThemeStoreClient, ThemeStoreController, ThemeInstaller (ZIP/SHA-256)
│       │       ├── effects/          # FocusEffectDriver, FocusEffectRegistry, Builtin/Naruto/Ghibli/Hogwarts/SpriteAura
│       │       ├── game/             # RunnerPhysics, RunnerConfig, RunnerHudLayout, RunnerCue, ThemeRunnerView
│       │       ├── apps/             # AppManager, HomeScreenSetup, HomeRedirectService
│       │       ├── audio/            # AudioController (працює через ThemeAssetProvider)
│       │       ├── model/            # AppItem, Scene, Technique, MusicTrack, HighlightSound, Quote
│       │       ├── panels/           # SettingsPanel, ThemeStorePanel, ScenesPanel, EffectsPanel, LibraryPanel, ...
│       │       ├── prefs/            # PreferencesManager (global + per-theme)
│       │       ├── updates/          # Core APK GitHub updater
│       │       └── views/            # ThemeBackgroundView, DockView, FocusOverlayView, GlyphIconView, ...
│       └── test/                     # JUnit + Robolectric тести (включно з ThemeStore, ZipSlip, SwitchTheme, UnifiedRunner)
├── theme-sources/                    # Маніфести theme.json для пакування тем (naruto, ghibli, hogwarts)
├── tools/
│   ├── pack_theme.py                 # Пакувальник .zip тем із валідацією, SHA-256 і генерацією themes-index.json
│   └── audit_public_tree.py          # Перевірка на відсутність секретів/приватних файлів
├── docs/
│   └── PLAN.md                       # Цей план
├── History/
├── Memory/
│   └── MEMORY.md
├── verification/                     # Логи тестів, Robolectric скріни (compact/wide, 3 теми + Store)
└── releases/                         # Зібрані Core APK та Theme Pack .zip + themes-index.json
```

---

## 9. Поетапний план реалізації (Фази)

### Фаза 1 — Скелет проєкту + `ThemeAssetProvider` + `ActiveTheme` + вбудована тема
- Перенести базове ядро з `NarutoLauncher/native-parity` (усі 45 класів) у новий namespace `ua.oktirus.tv.launcher` + точково інтегрувати 4 покращення з Ghibli/Hogwarts (`LauncherResourceMonitor`, `musicRotation`, згрупований `SettingsPanel`, фікси `UpdateController`).
- Замінити всі 9 точок `getAssets()` на `ThemeAssetProvider`.
- Замінити статичні константи `*Theme` та `CatalogData` на динамічні `ActiveTheme` + `ThemeDescriptor` (`theme.json`).
- Зібрати мінімальну вбудовану тему `assets/builtin/` (~1 МБ) і довести робочий вертикальний зріз: `testDebugUnitTest` + `lintDebug` + `assembleDebug` + Robolectric скріни Home/Settings.

### Фаза 2 — Уніфікація мінігри (`UnifiedRunner`) та фонових частинок
- Реалізувати data-driven `RunnerConfig` + `RunnerPhysics` (довільні 1..N героїв, 3 слоти перешкод `low`/`tall`/`aerial`) і єдиний `ThemeRunnerView` з `RunnerHudLayout` та підтримкою `grid_4x2` / `strip_5x1` / `pair_2`.
- Об'єднати режими частинок у `ThemeBackgroundView` (`leaf`, `rain`, `snow`, `dust`, `ember`, `candle`, `owl_feather`, `petal`, `mist`).
- Покрити unit-тестами `RunnerPhysicsTest` (для 2-геройної та 3-геройної конфігурацій) і `RunnerHudLayoutTest`.

### Фаза 3 — Реєстр ефектів фокусу (`FocusEffectRegistry`) та гліфів
- Винести інтерфейс `FocusEffectDriver` (`drawEffect`, `drawStaticPreview`, `onFocusMoved`, `preload`, `clearCache`, `release`).
- Підключити 4 драйвери: `BuiltinEffectDriver`, `NarutoEffectDriver` (з `TechniqueRenderer`), `GhibliEffectDriver` (з `SpiritRenderer`), `HogwartsEffectDriver` (з `SpellRenderer`) + `SpriteAuraEffectDriver` для майбутніх тем.
- Перевести `GlyphIconView` на 9 універсальних ролей із підтримкою `glyphs/*.webp` із теми + векторні стилі.

### Фаза 4 — Пакувальник `tools/pack_theme.py` та перші 3 Theme Packs (`.zip`)
- Написати `theme-sources/{naruto,ghibli,hogwarts}/theme.json`.
- Створити `tools/pack_theme.py`, що бере перевірені асети з `NarutoLauncher`, `StudioGhibliLauncher`, `HogwartsCinemaLauncher`, перевіряє цілісність усіх шляхів у `theme.json`, пакує `theme-naruto-v1.zip`, `theme-ghibli-v1.zip`, `theme-hogwarts-v1.zip`, рахує SHA-256 і формує `themes-index.json`.
- Заміряти фінальні розміри: Core APK (ціль < 2 МБ) та кожного `.zip`-паку.

### Фаза 5 — Магазин тем (`ThemeStorePanel` + `ThemeStoreController` + `ThemeInstaller`)
- Реалізувати HTTPS-клієнт каталогу (`themes-index.json`), завантаження зі стрімінгом, перевірку SHA-256, захищене розпакування (Zip Slip / Zip Bomb), атомарну установку, видалення тем і офлайн-імпорт `.zip`.
- Додати UI-панель **«Магазин тем»** у `SettingsPanel` з повним D-pad керуванням, прогресом, скасуванням та перемиканням теми з повним `release()` + `recreate()`.
- Написати unit/Robolectric тести: Zip Slip rejection, SHA-256 mismatch, cancel cleanup, видалення активної теми (fallback на `builtin`), перемикання між 3 темами зі збереженням `pins` і per-theme налаштувань.

### Фаза 6 — Верифікація (Host + реальний Android TV)
- Host: `testDebugUnitTest`, `lintDebug`, `assembleDebug`, Robolectric рендери compact/wide для кожної з 3 тем + Магазину тем + уніфікованої мінігри.
- Real TV (тільки після прямого дозволу Майстра Іллі): встановлення Core APK паралельно зі старими лаунчерами, тест завантаження теми через Магазин, тест перемикання Naruto ↔ Ghibli ↔ Hogwarts, тест видалення теми, перевірка PSS RAM до/після перемикання, перевірка пульта, звуку й мінігри.

### Фаза 7 — Прибрати програмну різницю між темами (заплановано 2026-12-23, не розпочато)
- Мета: один код для всіх тем, а вся різниця описана в `theme.json`.
- Перелік відмінностей, три знайдені помилки, порядок і завдання з умовами готовності: [THEME_CODE_DIFFERENCES.md](THEME_CODE_DIFFERENCES.md).
- Починати лише після прямого доручення Майстра Іллі.

---

## 10. Відкриті питання перед стартом Фази 1

1. **Назва застосунку та `applicationId`**: чи підходить технічна назва папки `ThemeTVLauncher`, пакет `ua.oktirus.tv.launcher` і відображувана назва на TV (напр., **«Atlas TV»** / **«Колекція TV»** / **«Oktirus TV»** — запропонуйте бажану)?
2. **Вбудована базова тема в Core APK**: робимо ультралегку нейтральну міні-тему (~1 МБ, 1–2 темні шпалери + базовий шрифт), чи при першому запуску одразу пропонуємо екран вибору й завантаження однієї з 3 тем (із fallback на базову, якщо немає інтернету)? *(Рекомендація: нейтральна міні-тема + банер/підказка відкрити Магазин тем при першому старті.)*
3. **Хостинг каталогу `themes-index.json` і `.zip`-паків**: один новий публічний GitHub-репозиторій (напр., `oktirus/ThemeTVLauncher` для Core APK + релізів тем, або окремий `oktirus/TVLauncherThemes`)? *(На етапі розробки магазин також можна тестувати з локального HTTP-сервера або офлайн-імпорту `.zip`.)*
4. **Спільні шрифти (`NunitoSans.ttf` / `Caveat.ttf`)**: тримати базовий `NunitoSans.ttf` у Core APK (0.48 МБ стиснуто) як системний fallback, щоб темам Naruto/Ghibli не дублювати його в `.zip`, чи пакувати шрифти повністю автономно в кожен `.zip`? *(Рекомендація: `NunitoSans` у Core як fallback, специфічні дисплейні шрифти на кшталт `Caveat`/`Philosopher` — у паку теми.)*
