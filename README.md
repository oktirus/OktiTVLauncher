<h1 align="center">Okti TV</h1>

<p align="center">
  <strong>Домашній екран для Android TV і Google TV з українським інтерфейсом</strong><br>
  Перемикайся між Конохою та українським Різдвом. Обрані застосунки залишаться на своїх місцях.
</p>

<p align="center">
  <a href="https://oktitv.oktirus.site/"><strong>Сайт Okti TV</strong></a>
  · <a href="https://github.com/oktirus/OktiTVLauncher/releases/download/v1.4.4/OktiTV-1.4.4-debug.apk"><strong>Завантажити APK 1.4.4</strong></a>
  · <a href="https://github.com/oktirus/OktiTVLauncher/releases/latest">Останній реліз</a>
  · <a href="#install">Встановлення</a>
  · <a href="#home">Кнопка Home</a>
  · <a href="#themes">Магазин тем</a>
</p>

## Відео

[![Дивитися огляд Okti TV — на головному екрані колядники з різдвяною зіркою та обрані застосунки](docs/media/christmas.webp)](docs/media/okti-tv.mp4)

**[▶ Дивитися огляд зі звуком · 1 хв 17 с](docs/media/okti-tv.mp4)** · [Завантажити MP4](https://raw.githubusercontent.com/oktirus/OktiTVLauncher/main/docs/media/okti-tv.mp4)

**00:00** Коноха · **00:09** Техніки навігації · **00:19** Вибір шпалер · **00:25** Ліс Конохи<br>
**00:37** Магазин тем · **00:41** Українське Різдво · **00:59** Зимові сцени · **01:04** Різдвяний забіг

Запис із демонстраційної збірки 1.4.2. Увімкни звук, щоб почути, як разом із темою змінюються музика й звуки пульта.

## Можливості

- **Обране й бібліотека.** На головному екрані видно перші шість обраних застосунків. У бібліотеці можна знайти решту й змінити порядок карток.
- **Керування пультом.** Стрілки переміщують фокус, **OK** відкриває застосунок, довге **OK** викликає меню картки. **Menu** відкриває налаштування, **Back** повертає назад.
- **Власний вигляд кожної теми.** Обери сцену, ефект навігації та музику. Коли повернешся до теми, лаунчер згадає твій вибір.
- **Режим спокою.** Після паузи на екрані залишаються шпалери, годинник і цитата. Час очікування можна змінити.
- **Мініігри.** Натисни значок гри на головному екрані. Обери героя стрілками **← →**, почни забіг кнопкою **OK**, стрибай **↑** і ковзай **↓**.

## Скриншоти

| Наруто · Коноха | Техніки навігації |
| --- | --- |
| [![Гамабунта над обраним застосунком на тлі Конохи](docs/media/konoha.webp)](docs/media/konoha.webp) | [![Вибір техніки для переміщення між картками](docs/media/techniques.webp)](docs/media/techniques.webp) |

| Магазин тем | Зимові сцени |
| --- | --- |
| [![Вибір між базовою темою, Українським Різдвом і Конохою](docs/media/store.webp)](docs/media/store.webp) | [![Галерея різдвяних шпалер](docs/media/scenes.webp)](docs/media/scenes.webp) |

<a name="install"></a>

## Встановлення

Потрібен телевізор або приставка з **Android TV чи Google TV на Android 8.0 або новішому**. Базова тема входить до APK. Інші теми можна завантажити після запуску.

<a name="ai-install"></a>

### Спосіб 1. З ШІ на комп’ютері

1. Під’єднай телевізор і комп’ютер до однієї домашньої мережі. На телевізорі ввімкни бездротове налагодження в параметрах розробника й запиши модель, IP-адресу та порт, якщо його показано.
2. На комп’ютері відкрий Google Antigravity (підійде безкоштовний тариф), Codex або Claude Code у застосунку чи терміналі. Скопіюй промпт нижче. Підтвердь підключення пультом, коли телевізор покаже запит.
3. Після запуску Okti TV обери його домашнім екраном, якщо Android запропонує вибір. Відкрий інший застосунок і натисни **Home** на пульті. Вимкнення штатного лаунчера погоджуй окремо. Після остаточної перевірки вимкни налагодження.

Промпт для агента англійською

```text
Ask for the TV model and address, then connect over ADB using
https://github.com/Gathin23/cleanyourtv. Clean up apps only on request and with
package-by-package approval. Download the latest stable Okti TV APK from
https://github.com/oktirus/OktiTVLauncher/releases/latest, verify its SHA-256 against
update.json, then install or update it without clearing data. Launch Okti TV and verify
the installed version. Set it as the default Home app through Android settings.
Ask the user to test the Home button from another app. If the TV blocks the Home setting,
offer Okti TV’s Home redirect and keep the stock launcher enabled. Otherwise, disable the
stock launcher only after the user explicitly approves the exact package and you confirm
you can re-enable it over ADB. Test Home again and restore the stock launcher if it fails.
```

### Відеоінструкції

Обери, як тобі зручніше встановити Okti TV. Кожен ролик охоплює також налаштування **Home**, вибір теми й перевірку оновлень.

| Спосіб встановлення | Відео зі звуком · 1080p | Українські субтитри |
| --- | --- | --- |
| Браузер на телевізорі | [▶ Дивитися · 2:02](https://raw.githubusercontent.com/oktirus/OktiTVLauncher/main/docs/media/install-tv-browser.mp4) | [SRT](docs/media/install-tv-browser.srt) |
| USB-накопичувач | [▶ Дивитися · 2:04](https://raw.githubusercontent.com/oktirus/OktiTVLauncher/main/docs/media/install-usb.mp4) | [SRT](docs/media/install-usb.srt) |
| Телефон через Wi-Fi | [▶ Дивитися · 2:05](https://raw.githubusercontent.com/oktirus/OktiTVLauncher/main/docs/media/install-phone.mp4) | [SRT](docs/media/install-phone.srt) |
| Комп’ютер через ADB | [▶ Дивитися · 2:16](https://raw.githubusercontent.com/oktirus/OktiTVLauncher/main/docs/media/install-adb.mp4) | [SRT](docs/media/install-adb.srt) |

Коротка адреса з відео [oktirus.site/tv](https://oktirus.site/tv) завантажує APK останнього стабільного релізу. Повна інструкція доступна на [сайті Okti TV](https://oktitv.oktirus.site/#install).

У ролику про ADB додатково показано вимкнення штатного лаунчера Google TV. Для звичайного встановлення цей крок можна пропустити й налаштувати [кнопку Home](#home) через меню Okti TV.

### Спосіб 2. Прямо з телевізора

1. У браузері на телевізорі відкрий [останній реліз Okti TV](https://github.com/oktirus/OktiTVLauncher/releases/latest).
2. У розділі **Assets** вибери файл із розширенням **.apk**.
3. Відкрий завантажений файл. Якщо Android запитає дозвіл на встановлення з цього джерела, надай його браузеру й повернися до інсталятора.
4. Натисни **Встановити → Відкрити**. Після інсталяції дозвіл для браузера можна вимкнути.

### Спосіб 3. З USB-накопичувача або телефона

Завантаж [APK для телевізора](https://github.com/oktirus/OktiTVLauncher/releases/latest) на комп’ютер або телефон.

- **Через USB.** Скопіюй APK на флешку, під’єднай її до телевізора й відкрий файл у файловому менеджері.
- **Через Wi-Fi.** Під’єднай телефон і телевізор до однієї мережі. У Send Files to TV вибери **Receive** на телевізорі та **Send** на телефоні. Надішли APK й відкрий його на телевізорі.

Підтвердь встановлення в Android і запусти **Okti TV** зі списку застосунків.

<details>
<summary><strong>Спосіб 4. Через ADB з комп’ютера</strong></summary>

Завантаж [Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools) і [Okti TV 1.4.4](https://github.com/oktirus/OktiTVLauncher/releases/download/v1.4.4/OktiTV-1.4.4-debug.apk). Поклади APK у теку `platform-tools` і відкрий у ній PowerShell.

У параметрах розробника телевізора ввімкни мережеве налагодження. Якщо потрібне сполучення, виконай `.\adb.exe pair IP:ПОРТ_СПОЛУЧЕННЯ` з адресою з екрана сполучення й введи код. Для підключення використай адресу з основного екрана налагодження. Нижче наведено приклад.

```powershell
.\adb.exe connect 192.168.1.50:5555
.\adb.exe devices -l
```

Підтвердь підключення на телевізорі. Підстав ідентифікатор свого пристрою зі статусом `device`.

```powershell
.\adb.exe -s 192.168.1.50:5555 install -r .\OktiTV-1.4.4-debug.apk
.\adb.exe -s 192.168.1.50:5555 shell am start -n ua.oktirus.tv.okti/.MainActivity
```

Після запуску [налаштуй і перевір кнопку Home](#home), якщо хочеш відкривати Okti TV цією кнопкою. Потім вимкни налагодження на телевізорі.

</details>

<a name="home"></a>

## Кнопка Home

1. У базовій темі відкрий **Налаштування Okti TV → Телевізор і HOME → Домашній екран**.
2. Якщо Android пропонує вибрати домашній екран, обери **Okti TV** та підтвердь вибір для постійного використання.
3. Відкрий інший застосунок і натисни **Home** на пульті.

**Якщо відкривається Google TV**, залиш штатний лаунчер активним і повернися в Okti TV через список застосунків. У розділі **Телевізор і HOME** вибери **Okti TV після Home** й увімкни однойменну службу в системному меню **Спеціальні можливості**. Вона повертає тебе в Okti TV, коли з’являється домашній екран Google TV. Під час переходу його може бути коротко видно.

Якщо Android дозволив призначити Okti TV домашнім екраном, штатний лаунчер можна залишити активним. Якщо вирішиш його вимкнути, погодь з агентом точний пакет, переконайся, що його можна знову ввімкнути через ADB, і повтори перевірку **Home** перед вимкненням налагодження.

Щоб повернути штатний екран, знову ввімкни його через ADB, якщо вимикав. Вимкни службу **Okti TV після Home**, якщо вмикав її, й обери штатний лаунчер у системних налаштуваннях домашнього екрана.

<a name="themes"></a>

## Магазин тем

Натисни **Menu → Оформлення та теми → Магазин тем**. Вибери тему, натисни **Завантажити**, а після встановлення — **Застосувати**. У Конохі магазин розташований у розділі **Вигляд**.

| Тема | Шпалери | Навігація | Мінігра |
| --- | ---: | ---: | --- |
| Наруто · Коноха | 18 | 10 технік | Ліс Конохи |
| Українське Різдво | 25 | 7 ефектів | Різдвяний забіг |

[![Забіг лісовою стежкою Конохи](docs/media/runner.webp)](docs/media/runner.webp)

Склад магазину залежить від [каталогу тем](https://github.com/oktirus/OktiTVThemes). Якщо маєш сумісний ZIP, відкрий **Магазин тем → Імпорт .zip** і вибери архів без розпакування.

## Налаштування й оновлення

- **Шпалери й навігація.** На головному екрані вибери назву сцени під цитатою або назву ефекту праворуч над застосунками.
- **Звук і музика.** У налаштуваннях можна окремо змінити гучність музики та звуків навігації.
- **Оновлення лаунчера.** Коли є нова версія, Okti TV пропонує її на головному екрані. Вибери **Завантажити → Встановити** й підтвердь дію в Android. Для ручної перевірки відкрий **Система й оновлення → Оновлення Okti TV**.
- **Оновлення тем.** Лаунчер у фоні перевіряє встановлені теми з каталогу. Якщо нова анімація потребує новішої версії Okti TV, спочатку онови лаунчер.

## Розробка й авторство

Okti TV побудовано на Android Views і Custom Canvas. Для локальної збірки потрібні JDK 17, Android SDK 34 і PowerShell 7. У корені репозиторію виконай команду, яка запускає тести, lint і збірку APK.

```powershell
pwsh -NoProfile -File .\OktiTV.ps1 -Action Build
```

[Архітектура](docs/PLAN.md) · [Вихідні матеріали тем](theme-sources) · [Повідомити про проблему](https://github.com/oktirus/OktiTVLauncher/issues)

Розробник — **Oktirus**. Okti TV — фанатський проєкт. Права на оригінальні твори, персонажів і музику належать їхнім правовласникам.
