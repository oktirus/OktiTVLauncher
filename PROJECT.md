# Контракт продукту — Okti TV (`OktiTVLauncher`)

> Затверджено (2026-12-02). Детальна архітектура — у [docs/PLAN.md](docs/PLAN.md).

- **Назва і концепція:** **Okti TV** — єдиний нативний Android TV лаунчер із модульним Магазином тем (Core APK + зовнішні Theme Packs `.zip`: Naruto · Коноха, Долина Ghibli, Гоґвортс · Кінохроніки та майбутні теми).
- **Режим роботи:** Об'єднання наявних нативних лаунчерів на базі `NarutoLauncher/native-parity` (актуальний робочий стан) із точковим переносом покращень `StudioGhibliLauncher v1.1.1` / `HogwartsCinemaLauncher v1.0.0`.
- **Мова, назва, package/namespace:** Українська; відображувана назва — **Okti TV**; namespace та `applicationId` — `ua.oktirus.tv.okti` (повністю ізольовано від усіх наявних інсталяцій).
- **Хостинг релізів:** Core APK — `oktirus/OktiTVLauncher`; каталог і паки тем — окремий репозиторій `oktirus/OktiTVThemes` (публікація лише за окремим дозволом).
- **Шрифти і стартова тема:** Ультралегка вбудована тема `builtin` + спільний fallback-шрифт `NunitoSans.ttf` у Core APK; декоративні шрифти — у паках тем.
- **Android API/ABI, платформа:** Android TV / Google TV, Java 17, `minSdk 26`, `targetSdk 34`, 0 сторонніх runtime-залежностей, Views + hardware-accelerated Custom Canvas.
- **Scope:** Home, обрані застосунки та reorder пультом, бібліотека всіх застосунків, шпалери з ротацією, навігаційні ефекти фокусу, ambient-режим, OST/SFX аудіо з crossfade, уніфікована data-driven мінігра (`UnifiedRunner`), монітор ресурсів, **Магазин тем у Налаштуваннях** (завантаження, застосування, оновлення, видалення, офлайн-імпорт `.zip`), HOME setup + `HomeRedirectService`, GitHub Core updater.
- **Defaults та update policy:** Глобальні налаштування (`pins`, звук, гучність, `motion`, `rotation`, `idle`, `activeThemeId`) зберігаються незалежно від теми; тематичні (`scene`, `technique`, `music`, `highlightSound`, рекорди раннера) — ізольовано per-theme (`theme.<id>.*`).
- **Бюджет розміру:** Core APK < 2 МБ (з ультралегкою вбудованою базовою темою); зовнішні Theme Packs `.zip` (~7–15 МБ кожен) завантажуються і видаляються користувачем на вимогу.
- **Lifecycle / пам'ять:** При перемиканні теми виконується повний `release()` усіх `Bitmap`, `SoundPool`, `MediaPlayer`, `Typeface` кешів і `recreate()` Activity; stale async результати відкидаються за поколінням; Zip Slip / SHA-256 / атомарна заміна директорії для всіх паків тем.
- **Збірка та перевірки:** `pwsh -NoProfile -File OktiTV.ps1 -Action Build` (ASCII staging, або інтерактивне меню `.\OktiTV.ps1`), `testDebugUnitTest`, `lintDebug`, `assembleDebug`, Robolectric UI-скріни compact/wide, пакування тем `python tools/pack_theme.py`; перевірка на реальному TV — окремо за прямим дозволом.
- **Git remote / release channel / signing:** Ще не авторизовано (затверджується окремо перед публікацією; приватний signing key поза Git).
