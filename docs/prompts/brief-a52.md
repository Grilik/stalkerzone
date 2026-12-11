# Выжимка: А52 (ред. 2)

Читать ТОЛЬКО этот файл. Вывод сборки и тестов — в файл, в контекст хвост 5 строк. Файлы и правки — пакетом.

## Карточка

# А52 (ред. 2). Вещи в мире учтены: кучи на поле и личные наборы

Автор: штаб, 11.12 · **Зависит от:** А49, А51 · **Тест:** `src/test/java/FieldLootLedgerTest.java` (плоско)
**Файлы:** `sim/PersonRegistry.java`, `sim/Ledger.java`, `sim/Simulation.java` (totals/audit)

## Основание
Ревью А51: выдача личного набора со склада проведена как `exported`, возврат тайника — `imported`. Товар физически остаётся в Зоне (наборы живых, кучи на поле), а учтён как покинувший её. `audit()` сходится, но требование R-ECO-01 «физическая сумма = учёт» нарушено на величину всех наборов и куч.

## Что сделать
1. **Кучи на поле** переходят в `Ledger.worldLoot` вместо `exported`: товар остаётся в Зоне и учтён.
2. **Личные наборы живых** перестают быть «вывозом»: выдача со склада — внутренний перевод в учёт «на людях», а не `exported`.
3. **Мародёр** забирает кучу переводом в склад/кассу своей фракции; пустая куча исчезает.
4. Кучи и наборы переживают загрузку (секция А49) и после load находятся мародёрами.
5. **Формула `systemTotal` в защищённых тестах**: сейчас она складывает `totals()` + реестр, поэтому включение наборов в `totals()` даёт двойной счёт. Формулу привести к однократному учёту.

## Мандат штаба
- Правка **формулы** `systemTotal` в защищённых тестах разрешена — это устранение двойного счёта, не ослабление.
- **Пороги балансовых проверок не менять** (`WarLedgerTest` 800/500, `KordonPace`, пожар/rout). Если конфликт неустраним — **стоп и отчёт с числами**.
- `SAVE_VERSION` поднимать только если появятся новые сериализуемые поля; секция А49 уже сохраняет наборы и кучи.

## Готово, когда
- Товар в кучах и личных наборах входит в сумму «в мире»; ни `exported`, ни `destroyed` не растут от выдачи набора или гибели.
- `audit()` сходится ежедневно, 365 дней `kordon` и `zone`; save→load→step детерминирован.
- Все существующие тесты зелёные, пороги прежние.

## Вне объёма
Счётчики от реестра (А53), жизненный цикл снаряжения (А54), набег мутантов (Э2-22).


## PersonRegistry: наборы, кучи, наследство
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
    public long issued() { return nextId - 1; }
    public Record byPerson(int personRef) { return linked.get(personRef); }
    public int aliveOf(String group) {
    public int aliveOfFaction(int faction) {
    public int aliveTotal() {
    public String auditBook(Simulation s) {
    void birthPerson(Simulation s, Person p) {
        fundKit(s, r, p.faction); // А51: личный набор со склада при появлении
    void deathPerson(Simulation s, int personRef, String how) {
            inherit(s, r);
     * ({@link #fundKit}): склад фракции и {@code exported}/{@code imported} в момент гибели не меняются.
     * набор рядового — целиком кучей «на поле» ({@link FieldLoot}). Деньги при себе — разметка в кассе:
    private void inherit(Simulation s, Record dead) {
        if (dead.exitBySync) return; // А48: учётное сведение — не гибель, наследства нет ни при каком вызове
        long[] kit = dead.goods.clone();
        java.util.Arrays.fill(dead.goods, 0L);
                winner.goods[g.ordinal()] += take;
            fieldLoot.add(new FieldLoot(dead.node, carry, fieldMoney, s.day, dead.personId));
    private void fundKit(Simulation s, Record r, int faction) {
            r.goods[g.ordinal()] += n;
    void maintenance(Simulation s) {
        for (Iterator<FieldLoot> it = fieldLoot.iterator(); it.hasNext(); ) {
            FieldLoot fl = it.next();
            for (Good g : Good.ALL) m.goods[g.ordinal()] += fl.goods[g.ordinal()];
    void birthAnonymous(Simulation s, Faction f, int n) {
            fundKit(s, r, f.id); // А51: реально новый человек получает набор со склада
    void leftFaction(Simulation s, int faction, int n) {
     * exitBySync=false, личный набор (А51) — кучей «на поле», склад не трогается. Если анонимных записей
    void deathAnonymous(Simulation s, Faction f, int n, String cause) {
            best.exitBySync = false;
            inherit(s, best);
    public void sync(Simulation s) {
                fundKit(s, r, p.faction); // А51: новая запись = прибытие (после v29-загрузки записи восстановлены, хук не вызывается)
            r.exitBySync = false;
                r.exitBySync = true;
                    r.exitBySync = true;
                    if (!bookStarted) fundKit(s, r, f.id);
                        r.exitBySync = true;
            r.exitBySync = true;
    public String audit(Simulation s) {
    void write(Simulation s, DataOutputStream out) throws IOException {
            out.writeBoolean(r.exitBySync);
            for (long v : r.goods) out.writeLong(v);
        for (FieldLoot fl : fieldLoot) {
            for (long v : fl.goods) out.writeLong(v);
    void read(Simulation s, DataInputStream in) throws IOException {
            r.exitBySync = in.readBoolean();
            for (int k = 0; k < r.goods.length; k++) r.goods[k] = in.readLong();
            long[] goods = new long[Good.ALL.length];
            for (int k = 0; k < goods.length; k++) goods[k] = in.readLong();
            fieldLoot.add(new FieldLoot(node, goods, money, day, personId));
    private static void writeStr(DataOutputStream out, String v) throws IOException {
```

## Ledger: границы учёта
```java
 * created (добыча, фермы, крафт), destroyed (еда, патроны, потери), imported / exported (Большая земля).
 * Инвариант: сумма по всем складам = начальная + created + imported - destroyed - exported.
    public final long[] destroyed = new long[Good.ALL.length];
    public final long[] imported = new long[Good.ALL.length];
    public final long[] exported = new long[Good.ALL.length];
     * Попадает к игроку, а не на склады симуляции, поэтому в инвариант не входит; продажа торговцу — как обычно, imported.
    public final long[] worldLoot = new long[Good.ALL.length];
     * Σ живых записей = populationInitial + populationArrived − populationLeft − populationDied.
     * sync входят в populationDied как учётное сведение, но помечены на записи (Record.exitBySync)
     * и не порождают наследство/worldLoot (К13).
    public long populationInitial;
    public long populationArrived;
    public long populationLeft;
    public long populationDied;
    public long populationZombified;
        for (long[] a : new long[][] {created, destroyed, imported, exported}) {
        for (long v : worldLoot) out.writeLong(v); // v23
        for (long[] a : new long[][] {created, destroyed, imported, exported}) {
            for (int i = 0; i < worldLoot.length; i++) worldLoot[i] = i < Good.readCount ? in.readLong() : 0;
        out.writeLong(populationInitial);
        out.writeLong(populationArrived);
        out.writeLong(populationLeft);
        out.writeLong(populationDied);
        out.writeLong(populationZombified);
        populationInitial = in.readLong();
        populationArrived = in.readLong();
        populationLeft = in.readLong();
        populationDied = in.readLong();
        populationZombified = in.readLong();
```

## Simulation: суммы и аудит
```java
 * между складами фракций, рынками торговцев и грузом караванов. См. {@link #audit()}.
    public static final int SAVE_VERSION = 29; // v29 (А49): секция-хвост реестра населения (записи, книга, трофеи, кучи, архив); Кордон v<29 пересоздаётся
    public long initialMoney;
        long m = totals(g);
        initialMoney = m;
     * Книга отдельная: в инвариант audit() по товарам и деньгам не входит.
    private long totals(long[] out) {
        for (PersonRegistry.FieldLoot fl : people.registry.fieldLoot) money += fl.money;
        money += logistics.totals(out);
    public String audit() {
        long money = totals(now);
        long expMoney = initialMoney + ledger.moneyMinted - ledger.moneyBurned;
        return totals(new long[G]);
            out.writeInt(SAVE_VERSION); // v22 (карточка 054): военные Кордона — гарнизон, мост ничей; отдельный сценарий kordon_war
            out.writeLong(initialMoney);
            if (version < 3 || version > SAVE_VERSION) throw new IOException("unknown save version " + version);
            sim.initialMoney = in.readLong();
```

## Формула systemTotal в защищённых тестах (править можно, пороги — нет)
```java
// WarLedgerTest
// DeathInheritanceTest
    long[] before = systemTotal(s);
    long[] after = systemTotal(s);
    ck(field > 0 || carryTotal(s) > 0, "сохранение: наследство состоялось (куча на поле или хабар победителя)");
      long g0 = stockSum(heir), m0 = heir.money, i0 = sum(s.ledger.imported), mm0 = s.ledger.moneyMinted;
      long dg = stockSum(heir) - g0, dm = heir.money - m0;
  static long[] systemTotal(Simulation s) {
  static long carryTotal(Simulation s) {
  static long stockSum(Stock st) {
// RankDeathSignalTest
    long stock0 = stockSum(f.stock);
    long carry0 = carryTotal(reg);
    ck(reg.fieldLoot.size() > field0 || carryTotal(reg) > carry0,
    ck(stockSum(f.stock) == stock0 && sum(s.ledger.exported) == exported0 && sum(s.ledger.imported) == imported0,
    long carry0 = carryTotal(reg);
    ck(reg.fieldLoot.size() == field0 && carryTotal(reg) == carry0,
  static long carryTotal(PersonRegistry reg) {
  static long stockSum(Stock st) { long n = 0; for (Good g : Good.ALL) n += st.get(g); return n; }
// AmbushLedgerTest
```