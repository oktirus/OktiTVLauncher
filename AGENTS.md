# Правила проєкту — Okti TV (`OktiTVLauncher`)

Спілкуйся українською, звертання — «Майстер Ілля». Прочитай `PROJECT.md`, `docs/PLAN.md`, `Memory/MEMORY.md` та батьківський `../AGENTS.md` перед змінами.

## Ідентичність і межі проєкту

- Назва застосунку на TV: **Okti TV** (`ua.oktirus.tv.okti`), тека: `OktiTVLauncher/`.
- Це **окремий самостійний Android TV лаунчер** із модульним Магазином тем (Core APK + завантажувані `.zip` Theme Packs із окремого репозиторію `oktirus/OktiTVThemes`).
- **Сувора ізоляція:** ніколи не модифікуй файли в сусідніх репозиторіях (`NarutoLauncher/`, `StudioGhibliLauncher/`, `HogwartsCinemaLauncher/`) — вони читаються лише в режимі read-only.
- Кожен Theme Pack має бути повністю описаний у `theme.json` і перевірений пакувальником `tools/pack_theme.py` (валідація файлів, SHA-256).
- Мінігра (`ThemeRunnerView` + `RunnerPhysics`) має бути **єдиною і data-driven**: жодних окремих Java-класів гри під конкретну тему.

## Повноваження і верифікація

- Аналіз і планування — read-only. Код, збірка й тести — після прямого доручення на реалізацію.
- `git init`, commit, push, GitHub Release, а також встановлення APK / зміна HOME на фізичному TV потребують окремого прямого дозволу.
- Не зберігай signing keys, паролі, токени або app-private backups у репозиторії чи архівах тем.
- Після реалізації кожної фази запускай `testDebugUnitTest`, `lintDebug`, `assembleDebug` і перевіряй UI/RAM-життєвий цикл. Не називай Robolectric-тести доказом роботи на фізичному TV.
