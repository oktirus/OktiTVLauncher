# Візуальні референси заклять для теми «Гоґвортс · Кінохроніки» (`hogwarts`)

Зафіксовано до реалізації відповідно до скілів `okti-tv-theme-art` та `canvas-technique-porting`. Усі референсні кадри завантажено локально в `references/` і переглянуто перед розробкою рендера.

---

## 1. Експекто Патронум (`patronus`)

### Референсні кадри з фільмів
1. **`references/ref_patronus_01_harry_ootp.jpg`** — *Harry Potter and the Order of the Phoenix* (2007), тунель Літл-Вінґінґа (`https://static.wikia.nocookie.net/harrypotter/images/4/4b/Harry_Patronus_OOTP.png`).
   - **Роль:** форма щита-спалаху та променистої корони.
   - **Спостереження:** жодних чітких векторних кіл чи рівних дуг; сліпуче біле ядро (`#FFFFFF` → `#E2F6FF`), від якого в усі боки нерівномірно розходяться рвані конусні промені крижано-синього світла (`#68B8FF` → `#2B62C6`), освітлюючи стіни холодним блакитним рефлексом.
2. **`references/ref_patronus_02_luna_ootp.jpg`** — *Harry Potter and the Order of the Phoenix* (2007), Виручай-кімната (`https://static.wikia.nocookie.net/harrypotter/images/f/f4/Luna%27s_casting_her_Patronus_OOTPF.jpg`).
   - **Роль:** фактура ефірного сріблястого туману й волокнистих пасом.
   - **Спостереження:** Патронус складається з тонких напівпрозорих закручених волокон сріблястого диму (як рідке світло в холодній воді), що закручуються спіральними шлейфами навколо біло-гарячого центру.
3. **`references/ref_patronus_04_stag_lake_poaf.jpg`** та **`references/ref_patronus_05_shield_poaf.jpg`** — *Harry Potter and the Prisoner of Azkaban* (2004), Чорне озеро (`https://static.wikia.nocookie.net/harrypotter/images/5/5c/Stag_Patronus_POAF.JPG`, `https://static.wikia.nocookie.net/harrypotter/images/3/38/Dementors_being_repelled_with_the_Patronus_Charm_POAF.JPG`).
   - **Роль:** світлова дифузія в темряві та ударна хвиля відбиття.
   - **Спостереження:** об'ємне підповерхневе розсіювання (bloom) у темній сцені, сріблясто-блакитна перламутрова палітра без «неонового пластику», розширення яскравої хвилі світла в момент активації.

### Рішення для `HogwartsSpellRenderer.drawPatronus()` + `drawTrail("patronus")`
- **Пре-рендерені offscreen-текстури (`ARGB_8888`, кешовані з lifecycle `clearCache()`/`release()`):**
  - `patronusMistTex`: багатооктавний закручений (swirl fBm) ефірний сріблясто-блакитний дим — два шари обертаються назустріч один одному з легким «диханням».
  - `patronusCoronaTex`: асиметрична рвана корона тонких конусних променів світла (за `ref_patronus_01`), що підсвічується при `burstLife`.
- **Динамічні шари (zero-allocation у `onDraw`):**
  - М'яка багатошарова радіальна дифузія світла (біло-блакитне ядро → крижано-синій ореол → прозорий край).
  - 4 закручені напівпрозорі ефірні волокна-пасма (криві Безьє з фазовою хвилею, за `ref_patronus_02`).
  - Хвиля-щит при приході фокусу (`burstLife`, за `ref_patronus_05`) та тонкий розліт сріблястих пилинок.
  - Перехід між картками (`drawTrail`): багатошаровий ефірний струмінь (широка димна смуга + 3 сплетені сріблясто-білі нитки-волокна + розсіяні іскри).

---

## 2. Авада Кедавра (`avada_kedavra`, замість `phoenix_flame`)

### Референсні кадри з фільмів
1. **`references/ref_avada_01_bolt.jpg`** — *Harry Potter and the Deathly Hallows – Part 2* (2011), двір Гоґвортсу (`https://static.wikia.nocookie.net/harrypotter/images/5/54/Avada_Kedavra.jpg`).
   - **Роль:** анатомія розряду, колір ядра й розліт іскор.
   - **Спостереження:** промінь не прямий, а звивисто-ламаний, як високовольтна блискавка; переекспоноване біло-лимонно-м'ятне ядро (`#F6FFF0` → `#D4FFB8`), середній шар насиченої отруйної смарагдової плазми (`#38FF64` → `#12C448`), тонкі вторинні дуги-відгалуження, що збираються в петлі, та яскраві краплі-іскри, що відриваються донизу.
2. **`references/ref_avada_03_duel_dh.jpg`** — *Harry Potter and the Deathly Hallows – Part 2* (2011), фінальна дуель (`https://static.wikia.nocookie.net/harrypotter/images/5/55/DH_-_Voldemort_VS._Harry_Final_Duel_01.jpg`).
   - **Роль:** атмосферний зелений дим, інтенсивність bloom і масивний спалах іскор.
   - **Спостереження:** широкий холодний смарагдово-бірюзовий димний шлейф (`#0D8F4E` → `#063B28` → `0x00`) навколо розряду, агресивні зиґзаґи білої плазми й рясний дощ біло-зелених іскор.
3. **`references/ref_avada_02_hbp.jpg`** — *Harry Potter and the Half-Blood Prince* (2009), Астрономічна вежа (`https://static.wikia.nocookie.net/harrypotter/images/e/e3/Albus_Dumbledore_being_struck_by_Avada_Kedavra.jpg`).
   - **Роль:** темна кінематографічна атмосфера й холодний зелено-бірюзовий відблиск у тінях.

### Рішення для `HogwartsSpellRenderer.drawAvadaKedavra()` + `drawTrail("avada_kedavra")`
- **Пре-рендерена offscreen-текстура (`avadaSmokeTex`, `ARGB_8888`, кешована):** вируюча темно-смарагдова хмара отруйного диму (swirl noise) позаду іконки.
- **Динамічні шари (zero-allocation у `onDraw`):**
  - Широке смарагдове світіння (`RadialGradient` із глибоким темно-зеленим краєм).
  - 4 високовольтні ламані електричні дуги навколо периметра + 2–3 короткі розгалужені «вусики» блискавки, що перемикають геометрію дискретно (~18 Гц, як реальний 24fps електричний розряд у кіно!) із 3-шаровим малюванням: широкий темно-зелений bloom → яскрава смарагдова плазма → тонке сліпуче біло-м'ятне ядро.
  - Ударний спалах при приході фокусу (`burstLife`): миттєве біло-смарагдове переекспонування + розліт 12 яскравих іскор-бризок назовні.
  - Перехід між картками (`drawTrail`): справжня кіношна **блискавка Авади Кедаври** від попередньої іконки до нової — широкий смарагдовий димний слід + головний зиґзаґоподібний розряд із біло-м'ятним ядром + 2 паралельні тонкі плазмові дуги + іскри, що осипаються вздовж траєкторії!
- **Зворотна сумісність:** у `HogwartsSpellRenderer` залишаємо alias `"phoenix_flame"` → `drawAvadaKedavra` (або безпечний fallback), якщо в старого користувача в `SharedPreferences` була збережена `phoenix_flame`, тоді як у каталозі `theme.json` тепер фігурує **`avada_kedavra`** («Авада Кедавра»).

---

## 3. Люмос Максима (`lumos`)

- [Кадр під ковдрою, «В’язень Азкабану» (2004)](https://static.wikia.nocookie.net/harrypotter/images/1/10/Lumos_Maxima_POAF.jpg) · `references/ref_lumos_01_bed.jpg`. Білий пересвіт біля кінчика палички переходить у блакитний на краях, а тканина зберігає теплий відтінок у відбитому світлі.
- [Кадр із печери, «Напівкровний Принц» (2009)](https://static.wikia.nocookie.net/harrypotter/images/c/c8/Lumos_Maxima_HBPF.jpg) · `references/ref_lumos_02_cave.jpg`. Маленьке нерухоме ядро над силуетом, туман розмиває край променя, бліки на камені значно слабші за джерело.
- **Рендер.** Зміщене біло-крижане джерело, текстурований конус розсіювання та теплий пил. Анаморфотна смуга й слабкі зміщені спектральні привиди — оптична інтерпретація для ТВ. Перехід переносить джерело дугою, залишаючи коротку об’ємну експозицію. Для статичного прев’ю амплітуда спалаху фіксована, ширина смуги обмежена.
- **Концептуальна переробка (23 грудня 2026).** Замість кутового діагонального променя-конуса, який на Home губився як розмита пляма збоку, введено **360° світлову сферу *Lumos Maxima*** за мотивами печери «Напівкровного Принца» (`ref_lumos_02_cave.jpg`) та кулі під ковдрою у «В’язні Азкабану» (`ref_lumos_01_bed.jpg`): симетричний перлинно-золотий і блакитний ореол навколо всієї іконки, два зустрічні шари об’ємних радіальних променів (`256×256` процедурний `lumosBeam`), палаюча сфера над верхівкою з 8-променевим оптичним зірковим бліком, тонкою горизонтальною анаморфотною смугою, спалахом-кільцем `burstLife` при фокусі й 14 піднятими пилинками; у переході сама сфера летить по дузі зі світловим кометним хвостом. Палітра (перлинно-білий + шампань + крижаний обідок) чітко відрізняється від холодного сапфірового вихору Патронуса.

## 4. Часоворот (`time_turner`)

- [Крупний план повороту, «В’язень Азкабану» (2004)](https://static.wikia.nocookie.net/harrypotter/images/b/be/Time-Turner.gif) · `references/ref_time_01_turn.gif`. Тонкі металеві ободи перекриваються, на їх кривих переміщуються вузькі бліки; у центрі на мить світлішають колби пісочного годинника.
- [Лікарняне крило, «В’язень Азкабану» (2004)](https://static.wikia.nocookie.net/harrypotter/images/2/29/Hermione_and_Harry_preparing_to_time_travel_POA.jpg) · `references/ref_time_02_hospital.jpg`. Камінь і одяг мають приглушені відтінки; ланцюг і підвіска тримають точкові світлі відблиски.
- [Ескізи кінореквізиту WB](https://static.wikia.nocookie.net/harrypotter/images/6/6e/TimeTurner_WB_F3_TimeTurner_V1_Illust_100615_Port.jpg) · `references/ref_time_03_prop.jpg`. Допоміжний матеріал для вкладеності, кріплень та вузької центральної колби.
- **Рендер.** Текстура з фаскою й розміткою на трьох ободах, окремі просторові осі та перспективна проєкція, скляна колба з тонким потоком піску. Для переходу — призматичне двоїння через зміщені фази проєкції та короткі сліди піску.

## 5. Совина пошта (`owl_post`)

- [Сова в польоті у Великій залі, «Філософський камінь» (2001)](https://www.seventeen.com/celebrity/movies-tv/news/a36964/this-new-fact-about-owls-will-ruin-harry-potter-for-you/) · `references/ref_owl_06_in_flight.jpg`. Пір’я у світлі свічок теплішає на краях, крила розкриваються під різними кутами до камери.
- [Гедвіґа перед зльотом, засніжений двір, «Філософський камінь» (2001)](https://t-j.ru/list/harry-potter-places/) · `references/ref_owl_07_snow.jpg`. Холодне розсіяне світло, м’які пухові краї та сірі тіні на світлому пір’ї.
- [Вихор листів у Дурслів, «Філософський камінь» (2001)](https://www.espinof.com/seleccion/mejores-regalos-para-fans-harry-potter) · `references/ref_owl_08_letters.jpg`. Кремовий папір із червоними печатками повертається в повітрі й міняє видиму ширину; аркуші мають різну різкість і масштаб.
- [Гедвіґа з листом](https://static.wikia.nocookie.net/harrypotter/images/a/a8/Hedwig_1994.gif), `references/ref_owl_02_letter.gif`, та [крупний план із конвертом](https://static.wikia.nocookie.net/harrypotter/images/7/7b/Harry_giving_Hedwig_a_letter.jpg), `references/ref_owl_05_hedwig_letter.jpg`. Допоміжні кінокадри для контрасту оперення й пергаменту.
- **Рендер.** Кешовані текстури пір’їн із борідками, асиметрією, цятками й пухом та конверта з фактурою й сургучем. У спокої вони повільно обертаються в теплому розсіяному світлі. При переході рухаються по спіралі, перевертаючись у потоці, з м’якою повітряною експозицією позаду.

Матеріали переглянуто до написання коду. Вони лежать поза шляхом пакування і слугують візуальними джерелами для процедурного рендера.

## 6. Попередня спроба змінити композицію Патронуса й Авади

### Патронус

- [Срібна лань у лісі, «Смертельні реліквії. Частина 1»](https://www.slashfilm.com/1939469/harry-potter-severus-snape-patronus-explained/) · `references/ref_patronus_06_doe.jpg`. Найщільніша частина майже біла. Холодний колір лишається в навколишній імлі. Силует з’являється через різницю в густині, з м’якими краями.
- [Спалах у тунелі, «Орден Фенікса»](https://static.wikia.nocookie.net/harrypotter/images/d/de/Order_of_Phoenix_-_Patronus.gif) · `references/ref_patronus_08_room.gif`. Різкий пік експозиції виходить із точки й зникає в розсіяному світлі, яке на мить заповнює простір.
- [Спроба Рона у Виручай-кімнаті, «Орден Фенікса»](https://static.wikia.nocookie.net/harrypotter/images/e/e4/Ron%27s_Patronus.gif) · `references/ref_patronus_09_ron.gif`. Короткі напівпрозорі згини мають різну товщину, щільність і глибину, тоншають і розчиняються на кінцях.
- [Пояснення Double Negative](https://www.awn.com/vfxworld/order-phoenix-escalating-potter-vfx-part-1), [ретроспектива Cinesite](https://cinesite.com/the-magic-continues/) і [проби ILM у збірці Ентоні Шейфера](https://vimeo.com/34495506) описують спіральні м’які сліди, шари об’єму й пошук характеру сріблястого світла. Для ТВ використати складені напівпрозорі текстури з різною товщиною, сріблястою серцевиною і холодним розсіюванням. Під час переходу яскраве пасмо рухається разом із фокусом і розпадається на серпанок та пил. Блакитні дуги та кругову ударну хвилю вилучити.

### Авада Кедавра

- [Заборонений ліс, «Смертельні реліквії. Частина 2»](https://scalar.usc.edu/works/the-wizarding-world-of-self-sacrifice/media/avada-kedavra) · `references/ref_avada_04_forest.png`. Один тонкий струмінь із короткими нерівностями закінчується яскравим спалахом і освітлює широкий об’єм туману.
- [Цвинтар, «Кубок вогню», 00:05](https://clip.cafe/harry-potter-the-goblet-of-fire-2005/who-are-you-what-do-want-kill-the-spare/) · `references/ref_avada_05_graveyard.jpg`. М’ятно-білий пересвіт у точці контакту, широке зелене розсіювання й темні паузи між імпульсами.
- [Виручай-кімната, «Смертельні реліквії. Частина 2», 00:03](https://clip.cafe/harry-potter-the-deathly-hallows-part-2-2011/avada-kedavra-s4/) · `references/ref_avada_06_room.jpg`. Сильний відблиск займає малу ділянку. Далі видно слабке зеленувате світло, що розсіюється в повітрі.
- [Розбір Double Negative у fxguide](https://www.fxguide.com/fxfeatured/harry_potter_the_magic_of_double_negative/) описує, як турбулентність і деформація підсилюють розряд. Для ТВ використати один спрямований, нерівномірний струмінь із короткими відгалуженнями, м’ятною серцевиною й темною смарагдовою домішкою. Після удару лишається дим і небагато іскор. Замкнений зелений контур вилучити.

### Перевірка рендера

Чотири процедурні текстури кешуються й вивільняються в наявному lifecycle рендера. Обидва ефекти перевірено на `emulator-5554` (1920×1080) у галереї, на Home і під час переходів у двох напрямках. Порівняння попередньої й нової збірок, два записи та контакт-листи з вибіркою 15 кадрів/с збережено в `verification/hogwarts-spells-qa/phase3/`. Збірка пройшла 58 тестів, lint без помилок, журнал `AndroidRuntime:E` порожній.

## 7. Повернення вихідної композиції та книжкові описи

Для наступної версії повернули сріблястий вихор Патронуса та зелений дим із розрядами по краю Авади. Контури тепер мають м’яке розсіювання, змінну ширину, локальні піки яскравості й прозорі кінці. У галереї композиції трохи компактніші, а фокус на Home зберігає вихідний масштаб.

- **Експекто Патронум.** У *«Гаррі Поттері і в’язні Азкабану»*, розділ 12, Люпин пояснює, що Патронус служить захисником між людиною й дементором. Гаррі зосереджується на щасливому спогаді, а перші спроби дають сріблясту імлу. У розділі 21 біля озера повноцінний Патронус Гаррі набуває форми срібного оленя. Візуалізація Okti TV бере за основу саме безтілесну сріблясту імлу й захисне сяйво. [Bloomsbury, розділ 12](https://www.bloomsbury.com/media/vlsdlm0o/read-professor-extracts.pdf#page=1), [Wizarding World](https://www.harrypotter.com/features/what-is-a-patronus), [Harry Potter Lexicon, розділ 21](https://www.hp-lexicon.org/source/the-harry-potter-novels/pa/pa21/).
- **Авада Кедавра.** У *«Гаррі Поттері і келиху вогню»*, розділ 14, закляття описано як сліпучий зелений спалах і шум, наче повз пронеслося щось величезне й невидиме. Павук гине одразу, без видимих слідів. Книга описує короткий спалах. Смарагдовий дим і розгалужені дуги в Okti TV походять із кінореференсів, а шлейф під час переходу коротко спалахує біля цілі. [Уривок на Wizarding World](https://www.harrypotter.com/features/ranking-the-hogwarts-lessons), [Harry Potter Lexicon, розділ 14](https://www.hp-lexicon.org/source/the-harry-potter-novels/gf/gf14/).

Збірку встановлено на `emulator-5554`. Переглянуто обидва прев’ю та переходи в обох напрямках. Порівняння з вихідною версією, відео й контакт-листи є в `verification/hogwarts-spells-qa/phase4/`. Усі 58 тестів пройшли, lint без помилок, `AndroidRuntime:E` порожній.

## 8. Сова для «Совиної пошти»

Поточна реалізація знову використовує перший WebP-атлас сови та його оригінальні пози. Асети пізнішої 3D-спроби збережено серед локальних матеріалів перевірки.

- [Гедвіґа з листом](https://static.wikia.nocookie.net/harrypotter/images/7/7b/Harry_giving_Hedwig_a_letter.jpg) · `references/ref_owl_05_hedwig_letter.jpg`. Майже біла голова, жовті очі, теплий боковий відблиск. Ці ознаки беру для стану спокою.
- [Сова в польоті у Великій залі](https://www.seventeen.com/celebrity/movies-tv/news/a36964/this-new-fact-about-owls-will-ruin-harry-potter-for-you/) · `references/ref_owl_06_in_flight.jpg`. Широкі крила вгору, тепле світло на краях пір’я. Воно має читатися у темному доку.
- [Посадка снігової сови](https://commons.wikimedia.org/wiki/File:Snowy_owl_landing.jpg) · `verification/hogwarts-owl/ref-landing.jpg`. Первинні пера розведені, короткий підйом крил перед контактом, лапи подані вниз. Для анімації потрібні окремі крила й опорна точка лап.
- [Догляд за пір’ям і лапами, Kim Smith Films](https://kimsmithdesigns.com/snowy-owl-film/) · `verification/hogwarts-owl/ref-grooming.jpg`. Голова нахиляється всередину, корпус і опора залишаються на місці. Поворот голови й чистка мають спільну позицію лап.

Розкадрування зберігає сталий масштаб героя. Переліт має відрив, плавний набір висоти й гальмування перед посадкою. Галерея показує статичний кадр. Майстер атласу створюється вбудованим генератором зображень.

Майстер збережено в [owl-rig-master.png](references/owl-rig-master.png). Робочий [WebP-атлас](overrides/effects/effect-owl_post-rig.webp) має шість комірок 256×256 та альфа-канал. Пози в спокої вирівняні за серединою між лапами в координатах 128×241 від початку комірки. У польоті крила кріпляться до різних точок плеча й мають зміщені фази маху. Поворот, моргання й чистка пір’я використовують власні пози. При зміні цілі посеред польоту нова дуга починається з поточною позицією й швидкістю. Коли анімацію вимкнено, показується поза на іконці.

На `emulator-5554` переглянуто посадку, оглядання, чистку пір’я, повторні перельоти та розворот після швидкого натискання. Положення заголовка перевірено в 1920×1080 і 1280×720. Кадри й запис лежать у `verification/hogwarts-owl/`. У фінальній збірці 59 тестів пройшли, lint без помилок, журнал `AndroidRuntime:E` порожній.

**Промпт атласу**

Use case: photorealistic-natural. Original production sprite sheet for a cinematic Android TV launcher. Six isolated cutouts on fully transparent background, strictly in a 3 columns by 2 rows regular grid, wide landscape canvas. No labels, panels, marks, floor, shadows, decorations, branches or props. Leave generous transparent margins within and between cells. The same naturalistic adult snowy owl (Bubo scandiacus) throughout, recognizable white plumage with sparse charcoal bars, fine feather edges and yellow eyes; soft wintry light from above with a slight warm side rim. Top left: entire owl facing the camera, compact perched silhouette, folded wings, two visible furry talons at the same horizontal level, head upright. Top middle: that exact same perched owl with identical body shape, leg placement, scale and proportions, turning ONLY its head to its own right, one eye in profile. Top right: same perched body and feet with head tucked under its nearer shoulder, beak gently combing wing feathers. Bottom left: isolated entire snowy owl body in flight, three-quarter front moving towards the viewer-right, long horizontal chest and trailing tail, head slightly forward, talons near belly, no extended wings; shoulder silhouette visible for attaching separate wings. Bottom middle: just one isolated broad white snowy owl wing in full extension viewed from above and slightly forward, shoulder ROOT explicitly on the LEFT of the cell, primaries fan to the RIGHT, sparse charcoal bars on tips, no body or head. Bottom right: same entire front-facing perched owl as top left, same body and positioning, with eyelids closed for blink. Real wildlife anatomy, feature film creature compositing, highly readable in 96px UI, no illustration styling, clean natural alpha.

### Доробка першої версії

Початкові ілюстрації та шарніри крил збережено. Пози спокою тепер композитяться у спільному шарі зі сталою сумарною непрозорістю. Під час моргання змінюється тільки ділянка очей. Перехід у польотну позу зберігає поточну позу, а при посадці сова повертається до опорної.

Сова зберігає масштаб атласу під час перельоту. У звичайному доку сусідній переліт триває близько 1,2 с. При зміні цілі зберігаються позиція, швидкість і фаза маху. Точка посадки визначається за непрозорою частиною малюнка іконки. Окремий декор і шлейф вилучено.

На `emulator-5554` у 1080p і 720p переглянуто зліт, посадку, розворот за повторним натисканням і зміни поз на іконці. Записи й контакт-листи збережено в `verification/hogwarts-owl/first-refined/`. Пройшло 60 тестів, lint без помилок, `AndroidRuntime:E` порожній.

### Виправлення після рев’ю Opus 5.5

Оригінальний атлас збережено. `references/bake_owl_poses.py` будує 72 проміжні пози з наявних зображень за контрольними точками силуету, голови й лап. На кожному кадрі малюється один корпус, а розворот проходить через фронтальну позу. Моргання змінює тільки ділянку очей. Малювання крил і корпусу використовує один Canvas без проміжних шарів.

Верхню межу польоту визначає положення заголовка доку. Поки сова летить, екранні межі враховують поворот і розмах крил. Під час посадки лапи повертаються до точки опори на іконці. На емуляторі в 1080p і 720p перевірено зліт, посадку, швидкі натискання пульта, розворот і пози спокою. Записи та контакт-листи збережено в `verification/hogwarts-owl/opus-fixes/`.

### Поворот голови, 22 грудня 2026

Фронтальна й бокова пози не переходять одна в одну простим морфом: у першій два ока й дзьоб посередині, у другій одне око й дзьоб на контурі. Через це посередині руху дзьоб розтягувався, а друге око розчинялося. Проміжні пози намальовано заново. Перед роботою переглянуто три фотографії снігової сови з різним кутом голови.

- [Garst, Warren, Snowy owl sitting in tree](https://commons.wikimedia.org/wiki/File:Snowy_owl_sitting_in_tree_close_up_-_DPLA_-_b275313ee7036922d34db699310101e2.jpg), CC BY-SA 4.0 · `references/ref_owl_12_head_20.jpg`. Поворот приблизно на 20°. Видно обидва ока, дальнє вужче й ближче до контуру. Дзьоб зміщений у бік повороту, його ближня грань ширша.
- [James St. John, Nyctea scandiaca 1](https://commons.wikimedia.org/wiki/File:Nyctea_scandiaca_(snowy_owl)_1.jpg), CC BY 2.0 · `references/ref_owl_10_head_45.jpg`. Приблизно 45°. Дальнє око вже закрите пір'ям перенісся, дзьоб біля краю.
- [Jin Kemoole, Snowy owl, Tennōji Zoo](https://commons.wikimedia.org/wiki/File:Snowy_owl,_Tenn%C5%8Dji_Zoo_(33784072751).jpg), CC BY 2.0 · `references/ref_owl_09_head_55.jpg`. Приблизно 55°. Одне око, дзьоб вузький і частково схований у пір'ї, темні цятки потилиці видно цілком.

Кути оцінено на око. Фотографії використано лише для форми, у графіку вони не потрапили.

**Рішення.** Генератор зображень не застосовувався, тому промпту немає. `references/owl_head_turn.py` малює голову з двох поз `owl-rig-master.png`. Оперення повертається як поверхня голови. Ближнє око рухається разом із нею. Дальнє око звужується й ховається за переніссям приблизно до 26°. Дзьоб є окремим шаром із власною глибиною. Тіло в усіх шістнадцяти кадрах взято з пози спокою. `references/bake_owl_poses.py` складає ці кадри в той самий атлас 9×8, його розмір і порядок плиток не змінилися.

Для повторного запуску потрібні Pillow і NumPy: `python references/bake_owl_poses.py overrides/effects/effect-owl_post-rig.webp overrides/effects/effect-owl_post-poses.webp`.

### Реальні проміжні кадри чищення пір’я (`PREEN`), 23 грудня 2026

2D TPS-морфінг із прозорим змішуванням `(1 - t) * REST + t * PREEN` давав помітне «злиття» (подвійні розмиті очі й напівпрозоре крило, що проявляється крізь груди), оскільки при чищенні змінюється 3D-топологія та перекриття шарів. Для заміни морфінгу на справжні проміжні фази переглянуто три фотореференси живої снігової сови (*Bubo scandiacus*):

- [Ingrid Taylar, Bubo scandiacus Boundary Bay 2](https://commons.wikimedia.org/wiki/File:Bubo_scandiacus_Boundary_Bay_2.jpg), CC BY 2.0 · `references/ref_owl_13_preen_boundary.jpg`. Природна посадка корпусу, тепле бокове освітлення, чітка межа між головою і плечовим оперенням при повороті голови.
- [Wikimedia Commons, Ma - Bubo scandiacus - 10](https://commons.wikimedia.org/wiki/File:Ma_-_Bubo_scandiacus_-_10.jpg), CC BY-SA 4.0 · `references/ref_owl_14_preen_veszprem.jpg`. Сова глибоко нахиляє голову до плеча/крила під час чищення: округла верхівка голови плавно схиляється вниз, дзьоб входить у пір’я плеча, нижня частина корпусу залишається компактною й вертикальною.
- [Kim Smith Films, Snowy Owl grooming](https://kimsmithdesigns.com/snowy-owl-film/) · `verification/hogwarts-owl/ref-grooming.jpg`. Положення темних цяток на тімені при сильному нахилі голови вперед-вниз, м’яке лицеве пір’я біля дзьоба і стабільна опора лап.

**Рішення.** На базі двох еталонних поз (`REST` та `PREEN`) із `owl-rig-master.png` генерується єдиний 8-кадровий спрайт-аркуш (`4×2`) на однорідному chroma-фоні `#00FF00` (`chroma-sprite-cutout`) із реальними послідовними фазами нахилу голови, підйому правого крила поверх грудей і живого прочісування пір’я дзьобом. Після chroma-key + green despill, перевірки на двох фонах (шахівниця + темний UI) та вирівнювання по лапах/масштабу `REST` кадри запікаються у `effect-owl_post-poses.webp`, а в `HogwartsOwl.java` для `PREEN` вимикається alpha-crossfade (`drawBetween`).

**Промпт проміжних кадрів чищення (`owl-preen-frames-raw.png`)**

Photorealistic wildlife animation sprite sheet (4 columns by 2 rows, 8 isolated poses in a clean regular grid) of the EXACT SAME adult snowy owl (Bubo scandiacus) shown in the provided reference image (matching its white plumage, sparse charcoal chest bars, crown speckles, bright yellow eyes, dark beak, two furry talons at the exact same horizontal perch level, and soft cool-wintry light with warm right-side rim). Solid flat pure chroma-key green background (#00FF00) everywhere with generous clean green margins between cells; NO shadows, NO floor, NO perch, NO text, NO borders, NO grid lines. Keep the owl's lower body, left flank, and both furry feet IDENTICAL in scale, position, and stance across all 8 cells while smoothly animating ONLY the head, neck, and the owl's right wing (viewer's right side) transitioning from the left reference pose (upright front-facing) into the right reference pose (deep wing preening) and combing its feathers:
Row 1, Cell 1: Head begins turning 15 degrees right and tilting slightly downward toward its right shoulder; both yellow eyes still visible glancing down-right; right wing still folded against flank.
Row 1, Cell 2: Head turned 30 degrees right and dipped downward 25 degrees; viewer-left eye narrowing near nose bridge; right wing shoulder puffing outward and lifting slightly off the flank.
Row 1, Cell 3: Head bowed 40 degrees downward toward the right wing; viewer-left eye hidden behind face contour, only viewer-right yellow eye visible looking down; right wing lifted 40 percent forward over the right chest with feathers starting to fan out.
Row 1, Cell 4: Head dipped 55 degrees downward with dark beak aiming at the raised wing edge; right wing raised 70 percent forward across the right side of the chest, white wing feathers clearly fanned out in front of the body.
Row 2, Cell 5: Head tucked close to the lifted right wing, beak just touching and parting the upper fanned wing feathers, single yellow eye glancing at the feathers; wing 90 percent raised.
Row 2, Cell 6: Full deep preening pose closely matching the right reference pose, beak nestled into the upper-middle fanned feathers of the fully raised arched right wing, soft crown speckles curving smoothly on top.
Row 2, Cell 7: Active combing motion — beak draws gently slightly lower along the fanned white wing feathers, head tucked a touch deeper and forward, right wing feathers slightly ruffled/shifted from the comb stroke.
Row 2, Cell 8: Brief grooming check — head lifts slightly off the feathers with beak pulling just clear of the wing edge while still angled down looking at the raised wing, ready to comb again or return upright.
Sharp photographic feather detail, zero motion blur, zero double-exposure, crisp opaque silhouettes against flat #00FF00 green.

### Розширення до 20 реальних кадрів (мости A та B), 23 грудня 2026

Після першої перевірки 8 кадрів у `preen-v3` було виміряно найбільші стрибки `MAE` на вході (`0→1: 23.45`, `1→2: 23.88`, `2→3: 19.50`) та на переході до огляду крила (`6→7: 19.44`). Щоб заповнити **всі 20 наявних слотів (`52..71`)** у `effect-owl_post-poses.webp` без збільшення RAM (`+0 MiB`), на базі вирівняних опорних смуг `owl-preen-bridge-a-ref.png` (`F0..F3`) та `owl-preen-bridge-b-ref.png` (`F3..F7`) згенеровано два додаткові аркуші на `#00FF00`:

- `references/owl-preen-bridge-a-raw.jpg` (`4×2`, 8 проміжних поз `A0..A7` між `F0..F3`);
- `references/owl-preen-bridge-b-raw.jpg` (`2×2`, 4 проміжні пози `B0..B3` між `F3..F7`).

`references/owl_preen_frames.py` витягує обидва мости через `chroma_key_green_with_despill`, додає точну фіксацію лап до `REST` (`_refine_lower_body_shift`) і складає впорядковану послідовність `F0, A0, A1, F1, A2, A3, F2, A4, A5, A6, F3, B0, F4, A7, B1, F5, F6, B2, B3, F7` (середній `MAE` між сусідніми кадрами знижено до `13.95`, вхідний крок `0→1` удвічі менший — `12.45`). `HogwartsOwl.preenFrame()` відтворює послідовність ~19–21 FPS без alpha-crossfade.
