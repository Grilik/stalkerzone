# Выжимка: А58

Читать ТОЛЬКО этот файл. Репозиторий целиком не читать. Вывод сборки и тестов — в файл, в контекст хвост 5 строк. Файлы и правки — пакетом.

## Карточка (источник объёма)

# А58. Единая шкала денег: множитель ×8

Автор: штаб, 13.12 · **Зависит от:** — · **Спека:** `docs/spec/loot-and-turnover.md` §1
**Тест:** `src/test/java/EconomyScaleTest.java` (плоско)
**Файлы:** `sim/Good.java` (базовые цены), `sim/KordonBalance.java`, `sim/Logistics.java`, `sim/People.java`, `sim/NeutralBase.java`, `sim/ContractBoard.java`, `sim/KordonScenario.java`, `sim/ZoneScenario.java`, `sim/Simulation.java` (константы)

## Что сделать
0. **Главное: `Good.base` ← значения `prices.json`.** Без этого две шкалы останутся и контракты будут дешевле прямой продажи.
   FOOD 20→120, PARTS 25→150, AMMO 15→110, MEDS 60→500, GEAR 350→2800, ARTIFACT 900→7200,
   MATERIALS 30→240, PROTO 560→4480, AMMO_PRO 38→270, GEAR_PRO 800→6860.
   Порядок enum не менять, SAVE_VERSION не поднимать (цены в сохранение не входят — проверить).
1. Умножить все денежные константы на 8: WAGE 4→32, JOIN_FEE 30→240, DEFENSE_GRANT 300→2400, MAIN_* 12/280/45/400→96/2240/360/3200, TRADER_CASH_RESERVE 6000→48000, TRADER_MAINLAND_INCOME 3000→24000, BANDIT_START_MONEY 20000→160000, кассы деревни 5000/4000→40000/32000, зона 20000→160000.
2. Денежные константы ×8, полный список: WAGE 4→32, JOIN_FEE 30→240, взнос без шлюза 120→960,
   BUILDER_WAGE 12→96, DEFENSE_GRANT 300→2400, MAIN_AMMO/GEAR/MEDS/RECRUIT 12/280/45/400→96/2240/360/3200,
   TRADER_CASH_RESERVE 6000→48000, TRADER_MAINLAND_INCOME 3000→24000, BANDIT_START_MONEY 20000→160000,
   REWARD_ESCORT 1500→12000 (spread 500→4000), REWARD_CAPTURE 2500→20000 (spread 700→5600),
   REWARD_MILITARY_LAIR_BASE 800→6400 и per-strength 30→240, RAID_CASH_PER_MEMBER 5→40,
   Labs grant 1200×tier→9600×tier, касса деревни 5000→40000 и кошель 4000→32000, касса торговца zone 20000→160000.
   HOMELAND_MATERIALS_PER_MEMBER — это товар, не деньги: не трогать.
3. Тест проверяет соотношения, не абсолюты:
   - **жалованье / денежная нужда ≥ 10%**, где денежная нужда = ремонт 150 + ночлег 80 = 230 ₽/день
     (еда, патроны, медицина гарнизону идут в натуре со склада, в денежную нужду не входят);
   - награда контракта / прямая продажа того же товара ≥ 2×;
   - хранение / стоимость хранимого ≤ 10%/сутки для ряда от 1000 ₽.
4. **Мандат на рублёвые абсолюты в тестах:** там, где проверка утверждает конкретную сумму в рублях
   (эскроу, награда, касса), значение пересчитать под новую шкалу. **Пороги в единицах товара
   (склад 800/500, KordonPace, пожар/rout) не менять.**

## Готово, когда
- `Good.base` равен `prices.json`; все денежные константы умножены на 8.
- `EconomyScaleTest` зелёный: соотношения держатся.
- Балансовые тесты (`KordonPace`, `WarLedger`, `DestroyedFaction`) зелёные с прежними порогами (пороги в единицах товара, не денег).
- `audit()` сходится 365 дней `kordon`/`zone`.

## Эскалация обязательна
Если балансовые тесты падают из-за сдвига порогов — стоп и отчёт с числами. Пороги не двигать.

## Вне объёма
Спреды (А59), хранение (А60), ворота (А61), доли (А55).


## Спека §1 (норма)

# Оборот хабара, снаряжения, артефактов и денег в Зоне

Автор: штаб, 13.12.2026 · **Статус: УТВЕРЖДЕНО.** Числа — норма, не проект.

## 1. Единая шкала (А58)

Якорь — прожиточный минимум сталкера ≈ 600 ₽/день (еда 120 + 20 патронов 140 + аптечка 100 + ремонт 150 + ночлег 80).

**Множитель ×8 ко всем денежным константам:**

| Константа | Было | Стало |
|---|---|---|
| `WAGE` (гарнизон/день) | 4 | 32 |
| `JOIN_FEE` | 30 | 240 |
| взнос без шлюза | 120 | 960 |
| `DEFENSE_GRANT` | 300 | 2400 |
| `MAIN_AMMO/GEAR/MEDS/RECRUIT` | 12/280/45/400 | 96/2240/360/3200 |
| `TRADER_CASH_RESERVE` | 6000 | 48000 |
| `TRADER_MAINLAND_INCOME`/день | 3000 | 24000 |
| `BANDIT_START_MONEY` | 20000 | 160000 |
| касса деревни / кошель | 5000 / 4000 | 40000 / 32000 |
| касса торговца (`zone`) | 20000 | 160000 |

**Награды за контракты (канон Anomaly `tm_escape.ltx`):**

| Класс | Награда | Дней жизни |
|---|---|---|
| Новичок (принести, разведать) | 800–2500 | 1,3–4,2 |
| Середина (зачистка, доставка) | 4000–12000 | 6,7–20 |
| Сложный (лаборатория, лидер) | 20000–60000 | 33–100 |

**Тест на соотношения** (не абсолюты):
- жалованье/минимум ≥ 5%
- награда/риск ≥ 2×
- хранение/стоимость ≤ 10%/сутки



## Good: товары и базовые цены
```java
    FOOD("Еда", 20, true),
    PARTS("Детали", 25, true),
    AMMO("Патроны кустарные", 15, false),
    MEDS("Медикаменты", 60, true),
    GEAR("Снаряжение кустарное", 350, false),
    ARTIFACT("Артефакты", 900, true),
    MATERIALS("Стройматериалы", 30, true),
    PROTO("Прототипы снаряжения", 560, false),
    AMMO_PRO("Патроны заводские", 38, true),
    GEAR_PRO("Снаряжение с Большой земли", 800, true);
    public final int base;
```

## KordonBalance
```java
    public static final long JOIN_FEE = 30;
    public static final long BANDIT_START_MONEY = 20000;
    public static final long TRADER_CASH_RESERVE = 6000;
    public static final long TRADER_MAINLAND_INCOME = 3000;
    public static final long REWARD_ESCORT = 1500, REWARD_CAPTURE = 2500;
    public static final int REWARD_ESCORT_SPREAD = 500, REWARD_CAPTURE_SPREAD = 700;
    public static final long REWARD_MILITARY_LAIR_BASE = 800;
    public static final double REWARD_MILITARY_LAIR_PER_STRENGTH = 30;
    public static final long REWARD_AMBUSH = REWARD_ESCORT, REWARD_RAID = REWARD_ESCORT;
    public static final int REWARD_AMBUSH_SPREAD = REWARD_ESCORT_SPREAD, REWARD_RAID_SPREAD = REWARD_ESCORT_SPREAD;
    public static final long RAID_CASH_PER_MEMBER = 5;
```

## Logistics
```java
    public static final int WAGE = 4;
    public static final int DEFENSE_GRANT = 300;
    static final int MAIN_AMMO = 12, MAIN_GEAR = 280, MAIN_MEDS = 45, MAIN_RECRUIT = 400;
```

## People: взносы
```java
    public static double ARRIVALS_PER_DAY = 2.4;
        double mean = People.ARRIVALS_PER_DAY * factor * (1 + 0.35 * Math.sin(s.day / 37.0));
        long fee = s.gatewayNode > 0 ? KordonBalance.JOIN_FEE : 120;
        if (!room || f.stock.money < fee || !f.takesNewcomers || f.members < 1) {
        f.stock.money -= fee;
        s.ledger.moneyBurned += fee;
```

## Labs: грант за данные
```java
        long grant = 1200L * l.tier;
        f.stock.money += grant;
        s.ledger.moneyMinted += grant;
        s.log("«" + f.name + "» добыли данные в «" + l.name + "» (" + l.recoveredCount() + "/" + l.parts + ") и продали учёным за " + grant + " руб.");
```

## Simulation: стройка
```java
    public static final int[] UP_MAT = {0, 30, 90, 220};
    public static final int[] UP_PARTS = {0, 12, 40, 100};
    public static final int[] UP_WORK = {0, 6, 14, 28};
    public static final int[] UP_GEAR = {0, 0, 0, 3};
    static final int BUILDER_WAGE = 12;
            long wage = Math.round(crew * BUILDER_WAGE);
            long payroll = (long) UP_WORK[target] * BUILDER_WAGE * 2;
            if (Arms.gearUnits(f.stock) < UP_GEAR[target]) continue;
        if (UP_GEAR[target] > 0) Arms.loseGear(this, f.stock, UP_GEAR[target]);
        best.needMat = UP_MAT[target];
        best.needParts = UP_PARTS[target];
        best.workNeed = UP_WORK[target];
```

## Кассы Кордона
```java
        villageBase.stock.money = 5000;
        villageBase.purse.money = 4000;
```

## Кассы Зоны
```java
            n.market.money = 20000;
```

## Правила
- Границы: sim/* и плоские src/test/java/*Test.java.
- Тест до работы (красный), затем реализация.
- Good.base ← prices.json обязательно; порядок enum не менять; SAVE_VERSION не поднимать.
- Денежные константы ×8; пороги в единицах товара не двигать.
- Рублёвые абсолюты в тестах пересчитать по мандату и перечислить в отчёте; товарные пороги — нет.
- Хранение не трогать (А60), спреды не трогать (А59), А60/А61/А55 не трогать.
- ЭСКАЛАЦИЯ ОБЯЗАТЕЛЬНА при конфликте с товарными порогами: стоп и отчёт с числами.
- Проверки: git-bash в PATH; simtest *> test.log, хвост; ворота реестра.
- Коммит, push; PR создаёт пользователь. Отчёт: объём, проверки, отступления.

## РЕШЕНИЕ ШТАБА ПО МНОЖИТЕЛЮ (вариант 1 с уточнением)

**×8 — фиксированные рублёвые литералы** (число само по себе деньги):
- именованные константы шага 2 карточки;
- стартовые кассы ВСЕХ фракций и сценариев;
- захардкоженные награды ContractBoard: `700`, `сила×35`, `+900` за лабораторию,
  `1500L×tier` фонд LAB_DATA, `450` SCOUT, `2000+rand(1000)` AMBUSH_MEETING;
- `Crossings.BASE_TOLL = 120`; резервы казны `members*8 + 200` и `members*8L`;
- бюджет учёных в GlobalMarket `- 800`; цены услуг NeutralBase.

**×1 — НЕ трогать:**
- коэффициенты-множители: `1.6`, `1.45`, `0.6`, `0.5`, `TOLL_PER_RUB 0.02`, `TOLL_POOR 0.5`,
  `exp(0.6*qty/DEPTH)` — безразмерные;
- формулы от `Good.base`: `price*q*1.6`, `pq*pg.base`, `b.qty()*b.good().base` —
  цена уже уйдёт ×8 через базу, множитель не трогать, иначе удвоение;
- товарные пороги: склад `800`/`500`, `UP_MAT`, пожар 20%/50%, `KordonPace`;
- обнуления (`escrow = 0`, `rewardQty = 0`) и строки форматирования.

Проще: **×8 там, где число — рубли; ×1 там, где число — множитель или товар.**

## РЕШЕНИЕ ШТАБА ПО СЕРИАЛИЗАЦИИ

Деньги сериализуются: `GlobalMarket.price[]` пишется через `writeDouble`. При подъёме базы
старое сохранение загрузится со старыми ценами рынка, а новые товары получат новую базу —
рассинхрон внутри массива. Поэтому: **SAVE_VERSION 29 → 30, сброс симуляции по D3**
(лог + уведомление игроку, мир TheZone не трогать). Миграция 41 денежного места рискованнее.
`SaveResetTest` обновить в ОБЕИХ копиях (пин 30 + сброс v29), копии идентичны — правило Э0-13.

## Порядок работы

Сначала выпиши список «что ×8, что ×1» по всем кандидатам и покажи его в отчёте, потом правь.
Рублёвые абсолюты в тестах пересчитать по мандату и перечислить; товарные пороги не двигать.
Эскалация обязательна при конфликте с товарными порогами: стоп и отчёт с числами.
