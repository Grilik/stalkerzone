# Выжимка: А51 (ред. 2)

Читать ТОЛЬКО этот файл. Репозиторий целиком не читать. Вывод сборки и тестов — в файл, в контекст хвост 5 строк. Файлы и правки — пакетом.

## Карточка (источник объёма)

# А51 (ред. 2). Личное снаряжение: источник трофеев без изъятия при гибели

Автор: штаб, 11.12 · **Решение по эскалации** `docs/prompts/escalation-a51.md`
**Тест:** `src/test/java/TrophySourceTest.java` (плоский; красный образец в ветке `agent/a51`)
**Файлы:** `sim/PersonRegistry.java`, `sim/Faction.java`, `sim/Simulation.java` (audit/totals — **мандат штаба**), при нужде `sim/Ledger.java`

## Решение штаба
Трофеи рядовых — **личное снаряжение, выданное при появлении**, а не изъятие со склада в момент гибели.

1. **Фондирование начального состава.** При первом построении реестра (флаг `bookStarted`, как в К3) — разовый перевод со склада фракции в личные наборы записей. Сумма товаров не меняется: склад уменьшился, личное выросло.
2. **Выдача прибывшему.** Реально новый человек получает набор со склада в момент рождения записи. Выравнивание `sync` (учётная добивка под счётчики) набор **не выдаёт** и трофеев не даёт — `exitBySync` по-прежнему пустой.
3. **Гибель.** Личный набор → куча на поле / победителю. **Склад фракции и `exported`/`imported` в момент гибели не меняются.** Порядок rout сохранён: пожар считается от того же склада, что и раньше.
4. **Деньги.** Кошель живого — разметка внутри кассы фракции, не отдельная сумма в `totals()`. При гибели — один перевод из кассы в кучу/победителю. `moneyBurned` не используется: деньги остаются в Зоне.
5. **Учёт.** Личные наборы и кучи входят в сумму «в мире»; `audit()` сходится ежедневно.

## Осознанное ограничение этой карточки
До отдельной карточки **А54** личный набор **статичен**: расход боеприпасов, пополнение со склада узла, износ и ремонт не моделируются. Ветеран носит набор новичка — это известный пробел, не дефект реализации. Записать в отчёт как ограничение, не пытаться закрыть здесь.

## Мандаты
- `Simulation.java` разрешён (audit/totals) — ограничение прежней редакции снято.
- **SAVE_VERSION не поднимать**: `Record.goods` уже сохраняется секцией А49; меняется только момент наполнения.
- **Тесты `RankDeathSignalTest` (А48) и `WarLedgerTest` не менять.** Ожидание штаба: новая модель их сохраняет. Если конфликт остаётся — **стоп и отчёт с числами**, пороги не двигать.

## Готово, когда
- `TrophySourceTest` зелёный; `RankDeathSignalTest`, `WarLedgerTest`, `DeathInheritanceTest`, `KordonPace` — зелёные **с прежними порогами**.
- `audit()` сходится 365 дней `kordon`/`zone`; save→load→step детерминирован.
- Ни товар, ни деньги не появляются из воздуха и не исчезают.

## Вне объёма
Кучи в `Ledger.worldLoot` (А52), счётчики от реестра (А53), жизненный цикл снаряжения (А54), набег мутантов (Э2-22).


## Прежняя попытка и почему откатили

# А51 — эскалация в штаб: физический источник трофеев несовместим с действующими тестами

Исполнитель: Qwen (ветка `agent/a51`), 11.12.2026. Основание: обязательная эскалация из брифа
`docs/prompts/brief-a51.md` («если физический источник несовместим с прежними порогами — стоп,
вернуть штабу разбор с вариантами; ослаблять тесты запрещено»).

## Что сделано

1. Написан красный тест-спецификация `src/test/java/TrophySourceTest.java` (компилируется, плоский):
   требование 2 (хабар рядовых со склада через `exported`), требование 1 (деньги при покойном из
   кассы, без дубля «касса + кошель»), требование 3 (`exitBySync` ничего не даёт, детерминизм куч),
   `audit()` 365 дней `kordon`/`zone`.
2. Реализовано требование 2 в `PersonRegistry.inherit()`: анонимная ветвь берёт хабар
   `f.stock.take(...)` и учитывает `ledger.exported` (как у именных в К13).
3. Полный прогон `tools/simtest.ps1` (bash в PATH, список `tools/ci/test_sources.sh`, 223 исходника,
   110 тестов). Вывод: `test.log`.

## Результат прогона: упали 3 из 110

```
Упали (3 из 110): RankDeathSignalTest, TrophySourceTest, WarLedgerTest
```

Производственная правка **откачена** (`git checkout PersonRegistry.java`) — сломанный баланс не
оставлен. В ветке остаётся только красный тест-спецификация и этот разбор.

### Конфликт 1 (логический, неустраним без правки теста): RankDeathSignalTest

`RankDeathSignalTest.realDeathSignal()` (А48, PR #248; при разбиении А50 на А51/А52/А53 не обновлён)
после `f.killMembers(s, 2, cause)` требует ОДНОВРЕМЕННО:

```java
ck(reg.fieldLoot.size() > field0 || carryTotal(reg) > carry0, "сигнал: трофеи состоялись");
ck(stockSum(f.stock) == stock0 && sum(s.ledger.exported) == exported0
   && sum(s.ledger.imported) == imported0, "сигнал: склад и учёт не тронуты (физическое изъятие — А50)");
```

А51 требует, чтобы трофеи рядовых изымались со склада фракции через `exported`. «Трофеи состоялись»
+ «склад и exported не тронуты» вместе невыполнимы: хабар > 0 ⇒ склад уменьшился и exported вырос.
FAIL: `сигнал: склад и учёт не тронуты (физическое изъятие — А50)`. Ослаблять/переворачивать эту
проверку запрещено правилами.

### Конфликт 2 (балансовый порог, «пожар/rout»): WarLedgerTest

`WarLedgerTest.routBase()` выставляет склад `forceStock(..., 1000, ...)`, затем `rout` убивает 35%
(у учёных 70%) через `killMembers → deathAnonymous → inherit`. С физическим изъятием хабар берётся
со склада **до** расчёта сгорания 20%/50%, база сгорания уменьшается, абсолютные пороги плывут:

```
FAIL разгром: сгорело 20% «Еда» / «Детали» / «Патроны кустарные» / «Медикаменты»   (8 проверок)
FAIL разгром учёных: сгорело 50% «Еда» / «Детали» / «Патроны кустарные» / «Медикаменты» (4 проверки)
```

`audit()` при этом пуст (изъятие учтено через exported) — т.е. учёт согласован, но защищённые
карточкой пороги «пожар/rout» нарушены. Это ровно сценарий из брифа: «в А48 первая попытка уронила
13 тестов», «изъятие со склада меняло плату за вступление и маршруты новичков» (`JOIN_FEE = 30`,
проверка `f.stock.money < fee` в `People.join`).

### Требование 1 (деньги) — нерешённая развилка учёта

`seedMoney()` создаёт деньги именного из воздуха (`r.money = Random.nextInt(40)`, тень). Варианты
физического источника денег и их последствия:

- **M1 — изъятие из кассы в момент гибели** (`f.stock.money -= M`, `moneyBurned += M`, победителю/куче
  теневой M). Ломает `DeathInheritanceTest.conservation`: сумма системы (склады + кошельки + кучи)
  падает на M (касса списана, а кошель погибшего уже был учтён) → «сумма денег не изменилась» FAIL.
  Семантически `moneyBurned` = «ушло из Зоны», но трофей остаётся в Зоне.
- **M2 — кошель как часть кассы при рождении** (`seedMoney` переводит из кассы, при гибели один раз).
  Требует расширить `Simulation.audit()` на кошельки записей + кучи (иначе инвариант денег не сойдётся),
  т.е. трогать `Simulation` вне заявленных файлов и менять инвариант. Плюс риск save/load: `seedMoney`
  вызывается и при перестроении записи в `sync()` — повторное списание с кассы после загрузки ломает
  идентичность. Плюс баланс: списание с кассы при рождении сдвигает `JOIN_FEE`-платёжеспособность.

Оба варианта требуют решения штаба; «в лоб» без изменения инварианта/тестов не проходят.

## Варианты для штаба (из брифа) и оценка

1. **Личный набор при рождении.** Хабар рядового изымается со склада в момент рождения записи
   (`birthAnonymous`/`sync`), при гибели перекладывается из личного набора победителю/куче — склад в
   момент гибели не трогается. Снимает конфликт 1 (проверка вокруг гибели) и конфликт 2 (rout не
   изымает со склада). НО: изъятие при каждом рождении (включая `sync`-добивку) массово дренирует склад
   → балансовые пороги (KordonPace, WarLedger soak, JOIN_FEE) всё равно плывут; нужен отдельный прогон.
   Требует нового поля/семантики `Record.goods` (личный набор ≠ витрина трофеев) → SAVE_VERSION.
2. **Отдельный фонд трофеев.** Завести фонд (склад/счёт), из которого берутся трофеи, пополняемый по
   правилу (не из кассы фракции напрямую). Обходит `f.stock`-проверки RankDeathSignalTest и rout, но
   требует нового учёта в Ledger и источника пополнения фонда (иначе «воздух» переезжает в фонд).
   Вне заявленных файлов; нужен дизайн штаба.
3. **Пересмотр баланса / обновление тестов.** Штаб явно обновляет `RankDeathSignalTest` (снимает
   устаревшее «склад не тронут — А50») и пороги `WarLedgerTest` под физический источник, принимает сдвиг
   JOIN_FEE/маршрутов. Это НЕ ослабление исполнителем, а решение штаба о новых порогах. Наиболее
   прямой путь, но требует явного мандата штаба на изменение защищённых проверок.

## Рекомендация

Конфликт 1 — логический и не обходится балансом: тест А48 кодифицирует «изъятие — А50», а А51 и есть
изъятие. Без явного решения штаба (вариант 3: обновить А48-тест и пороги rout, либо вариант 1/2:
сменить источник/тайминг) карточка не может быть закрыта зелёной. Исполнитель тесты не ослаблял,
производственный код откатил, красный спецификационный тест и разбор оставил в ветке.

## Проверки исполнителя

- `simtest` (bash в PATH, список CI): 110 тестов, упали 3 (см. выше) — `test.log`.
- Производственный код после отката = исходный (А49 TESTS_PASSED).
- Ворота реестра: см. отчёт (реестр не изменялся).

## PersonRegistry
```java
public final class PersonRegistry {
    public enum State {
        public final String ru;
    public static final class Record {
        public final long personId;
        public String name;
        public String nickname;
        public int faction;
        public String group;
        public Person.Role role;
        public State state;
        public int node;
        public int sector = -1;
        public int bornDay;
        public int personRef = -1;
        public boolean exitBySync = false;
        public final long[] goods = new long[Good.ALL.length];
        public long money;
        public int deathDay = -1;
        public String deathCause;
        public boolean alive() { return state != State.DEAD && state != State.MISSING; }
    public static final int CARRY_MAX = 20;
    public static final int ARCHIVE_DAYS = 60;
    public static final class FieldLoot {
        public int node;
        public final long[] goods = new long[Good.ALL.length];
        public long money;
        public int day;
        public long personId;
        FieldLoot(int node, long[] goods, long money, int day, long personId) {
            System.arraycopy(goods, 0, this.goods, 0, goods.length);
    public static final class Archive {
        public final long personId;
        public final String name;
        public final int day;
        public final String cause;
    public final List<Record> records = new ArrayList<>();
    public final List<FieldLoot> fieldLoot = new ArrayList<>();
    public final List<Archive> archive = new ArrayList<>();
    private boolean bookStarted = false;
    public long issued() { return nextId - 1; }
    public Record byPerson(int personRef) { return linked.get(personRef); }
    public int aliveOf(String group) {
    public int aliveOfFaction(int faction) {
    public int aliveTotal() {
    private void bookArrived(Simulation s) { if (bookStarted) s.ledger.populationArrived++; }
    private void bookDied(Simulation s) { if (bookStarted) s.ledger.populationDied++; }
    private void bookLeft(Simulation s) { if (bookStarted) s.ledger.populationLeft++; }
    public String auditBook(Simulation s) {
        if (!bookStarted) return "";
    void birthPerson(Simulation s, Person p) {
        seedMoney(s, r, p); // К13: деньги при себе (тень; не трогают кассу фракции)
    private static void seedMoney(Simulation s, Record r, Person p) {
    void deathPerson(Simulation s, int personRef, String how) {
            inherit(s, r);
     * унесёт, {@link #CARRY_MAX}) или «на поле» узла (теневая куча {@link FieldLoot}; счёт
    private void inherit(Simulation s, Record dead) {
        if (dead.exitBySync) return; // А48: учётное сведение — не гибель, наследства нет ни при каком вызове
                winner.goods[g.ordinal()] += take;
            fieldLoot.add(new FieldLoot(dead.node, carry, fieldMoney, s.day, dead.personId));
                    && !r.exitBySync && r.state == State.DEAD) n++;
    void maintenance(Simulation s) {
        for (Iterator<FieldLoot> it = fieldLoot.iterator(); it.hasNext(); ) {
            FieldLoot fl = it.next();
            for (Good g : Good.ALL) m.goods[g.ordinal()] += fl.goods[g.ordinal()];
    void birthAnonymous(Simulation s, Faction f, int n) {
    void leftFaction(Simulation s, int faction, int n) {
     * exitBySync=false, наследство и куча «на поле» — как у именных. Если анонимных записей
    void deathAnonymous(Simulation s, Faction f, int n, String cause) {
            best.exitBySync = false;
            inherit(s, best);
    public void sync(Simulation s) {
                seedMoney(s, r, p); // К13: перестроение после загрузки — те же деньги (seed, id, joined)
            r.exitBySync = false;
                r.exitBySync = true;
                    r.exitBySync = true;
                        r.exitBySync = true;
            r.exitBySync = true;
        if (!bookStarted) {
            bookStarted = true;
    public String audit(Simulation s) {
    void write(Simulation s, DataOutputStream out) throws IOException {
        out.writeBoolean(bookStarted);
            out.writeBoolean(r.exitBySync);
            for (long v : r.goods) out.writeLong(v);
        for (FieldLoot fl : fieldLoot) {
            for (long v : fl.goods) out.writeLong(v);
    void read(Simulation s, DataInputStream in) throws IOException {
        bookStarted = in.readBoolean();
            r.exitBySync = in.readBoolean();
            for (int k = 0; k < r.goods.length; k++) r.goods[k] = in.readLong();
            long[] goods = new long[Good.ALL.length];
            for (int k = 0; k < goods.length; k++) goods[k] = in.readLong();
            fieldLoot.add(new FieldLoot(node, goods, money, day, personId));
```

## Faction
```java
public final class Faction {
    public final int id;
    public final String name;
    public final int baseNode;
    public final double aggression;
    public final boolean raider;
    public boolean service;
    public Doctrine doctrine;
    public boolean passive;
    public boolean scientist;
    public boolean military;
    public boolean fanatic;
    public boolean mercenary;
    public boolean garrisonOnly;
    public int members;
    /** Э2-17 (К10): группы фракции; members — сумма по группам (синхронизация в конце дня). */
    public final List<Group> groups = new ArrayList<>();
    public double exp = 20;
    public double stress = 15;
    /** Раненые (входят в members, но не воюют): их лечит медпункт. */
    public int wounded;
    public double unity = 0.85;
    public double idealLoyalty, idealGreed;
    public boolean takesNewcomers;
    public final Stock stock = new Stock();
    public int matWant;
    public double eliteShare = 0.08;
    public boolean protoBuyer;
    public Phase phase = Phase.ACCUMULATE;
    public int phaseDays;
    public int target = -1;
    public int warNode = -1;
    public double siege;
    public int lastDispatch = -100;
    public FactionBrain brain;
    public Goal goal = Goal.FORTIFY;
    public int goalTarget = -1;
    public int goalSince = -100;
    public boolean fightMonolith;
    public final double[] prio = {1, 1, 1};
    public double[] grudge;
    public double[] nodeFailure;
    public double[] hubRisk;
    public int deaths;
    public int warsStarted;
    public int nodesCaptured;
    public int nodesLost;
    public int caravansLost;
     * при загрузке восстанавливается из members, чтобы уничтожение не регистрировалось повторно.
    public Faction(int id, String name, int baseNode, double aggression, boolean raider, int members, Doctrine doctrine) {
        this.members = members;
    void initMemory(int nodeCount, int factionCount) {
    public boolean isService() { return service; }
     * К2 (правило B HQ): группировка с нулевой численностью уничтожена. Состояние производное от members,
    public boolean isDestroyed() { return !service && members <= 0; }
    public int killMembers(Simulation s, int n, String cause) {
        int actual = killMembers(n);
     * потери сверх численности не завышают deaths); раненые входят в members и не могут пережить
    int killMembers(int n) {
        int actual = Math.min(Math.max(0, n), members);
        members -= actual;
        wounded = Math.min(wounded, members);
    public int groupMembers() {
        for (Group g : groups) s += g.members;
     * сумма по группам равна members. Поведение ежедневных циклов фракции не меняется —
    public void syncGroupMembers() {
        int delta = members - total;
            groups.get(0).members = members;
            double exact = (double) delta * groups.get(i).members / total;
        for (int i = 0; i < n; i++) groups.get(i).members += base[i];
    void decayMemory() {
    public void resent(int other, double amount) {
    public int targetOf(Good g) {
            case FOOD: return members * 6;
            case PARTS: return members * 12;
            case AMMO: return military ? members * 6 : members * 45;
            case MEDS: return members * 3;
            case GEAR: return military ? 0 : (int) Math.ceil(members * (protoBuyer ? 0.5 : 0.7));
            case MATERIALS: return matWant + members / 2;
            case PROTO: return scientist ? 3 : protoBuyer ? (int) Math.ceil(members * 0.2) : 0;
            case AMMO_PRO: return military ? members * 22 : need ? elite * 40 : 0;
            case GEAR_PRO: return military ? (int) Math.ceil(members * 0.35) : need ? (int) Math.ceil(elite * 0.8) : 0;
```

## Stock
```java
/** Склад: количество каждого товара + деньги. Все переносы идут через move/moveMoney, чтобы ничего не появлялось из воздуха. */
public final class Stock {
    public final int[] qty = new int[Good.ALL.length];
    public long money;
    public int get(Good g) {
    public void add(Good g, int n) {
    public int take(Good g, int n) {
    public static int move(Stock from, Stock to, Good g, int n) {
        int t = from.take(g, n);
    public static long moveMoney(Stock from, Stock to, long amount) {
    public void write(DataOutputStream out) throws IOException {
    public void read(DataInputStream in) throws IOException {
```

## Simulation: суммы и аудит
```java
 * между складами фракций, рынками торговцев и грузом караванов. См. {@link #audit()}.
    public static final int SAVE_VERSION = 29; // v29 (А49): секция-хвост реестра населения (записи, книга, трофеи, кучи, архив); Кордон v<29 пересоздаётся
    public long initialMoney;
        long m = totals(g);
        initialMoney = m;
     * Книга отдельная: в инвариант audit() по товарам и деньгам не входит.
        people.registry.sync(this); // Э6-01-К2: теневой реестр — сверка живых записей со счётчиками
    private long totals(long[] out) {
        money += logistics.totals(out);
    public String audit() {
        long money = totals(now);
        long expMoney = initialMoney + ledger.moneyMinted - ledger.moneyBurned;
        sb.append(people.registry.auditBook(this)); // Э6-01-К3: книга населения
        return totals(new long[G]);
            out.writeInt(SAVE_VERSION); // v22 (карточка 054): военные Кордона — гарнизон, мост ничей; отдельный сценарий kordon_war
            out.writeLong(initialMoney);
            people.registry.write(this, out);
            if (version < 3 || version > SAVE_VERSION) throw new IOException("unknown save version " + version);
            sim.initialMoney = in.readLong();
            if (version >= 29) sim.people.registry.read(sim, in);
            if (version < 29) sim.people.registry.sync(sim);
```
