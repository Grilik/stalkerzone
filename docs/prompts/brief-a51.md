# Выжимка для исполнителя: А51

Читать ТОЛЬКО этот файл. Репозиторий целиком не читать. Файлы открывать точечно, пакетом.
Вывод сборки и тестов писать в файл, в контекст отдавать хвост 5 строк.

## Карточка (источник объёма)

# А51. Физический источник трофеев (предпосылки 1 и 6)

Автор: штаб, 11.12 · **Конвейер:** нет · **Тест:** `src/test/java/TrophySourceTest.java` (плоско)
**Файлы:** `sim/PersonRegistry.java`, `sim/Faction.java`, `sim/People.java`, `sim/Ledger.java`

## Что сделать
1. Деньги при покойном перестают быть «воздухом»: сумма либо изымается из кассы фракции **переводом** в момент гибели, либо учитывается как часть кассы, пока человек жив, и изымается один раз. Дубль «касса + кошель» недопустим.
2. Трофеи рядовых получают физический источник — склад фракции, как у именных в К13 (`exported`), а не создаются из ничего.
3. Наследство и кучи остаются детерминированными; `exitBySync` по-прежнему не даёт ничего.

## Готово, когда
- `audit()` сходится ежедневно, 365 дней `kordon` и `zone`.
- Ни деньги, ни товар не появляются из воздуха: сумма объясняется источником.
- **Пороги балансовых тестов не изменены**, `DestroyedFactionTest`, `KordonPace`, пожар/rout и save/load-идентичность зелёные.

## Эскалация (обязательна)
В К13 изъятие со склада меняло плату за вступление и маршруты новичков, в А48 первая попытка уронила 13 тестов. Если физический источник **несовместим** с прежними порогами — остановиться и вернуть штабу разбор с вариантами (личный набор при рождении / отдельный фонд трофеев / пересмотр баланса). Ослаблять тесты запрещено.

## Вне объёма
`worldLoot` (А52), переключение счётчиков (А53), набег мутантов (Э2-22).


## PersonRegistry: наследство и трофеи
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
            this.money = money;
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
        r.money = new Random(s.seed * 1_000_003L + p.id * 31L + p.joined).nextInt(40);
    void deathPerson(Simulation s, int personRef, String how) {
            inherit(s, r);
     * унесёт, {@link #CARRY_MAX}) или «на поле» узла (теневая куча {@link FieldLoot}; счёт
    private void inherit(Simulation s, Record dead) {
        if (dead.exitBySync) return; // А48: учётное сведение — не гибель, наследства нет ни при каком вызове
        long money = dead.money;
        dead.money = 0;
        long fieldMoney = money;
            winner.money += money; // теневые трофеи победителя (витрина, не источник наследства)
                winner.goods[g.ordinal()] += take;
            fieldLoot.add(new FieldLoot(dead.node, carry, fieldMoney, s.day, dead.personId));
                    && !r.exitBySync && r.state == State.DEAD) n++;
    void maintenance(Simulation s) {
        for (Iterator<FieldLoot> it = fieldLoot.iterator(); it.hasNext(); ) {
            FieldLoot fl = it.next();
            for (Good g : Good.ALL) m.goods[g.ordinal()] += fl.goods[g.ordinal()];
            m.money += fl.money;
    void birthAnonymous(Simulation s, Faction f, int n) {
    void leftFaction(Simulation s, int faction, int n) {
     * exitBySync=false, наследство и куча «на поле» — как у именных. Если анонимных записей
    void deathAnonymous(Simulation s, Faction f, int n, String cause) {
            best.exitBySync = false;
            inherit(s, best);
    public void sync(Simulation s) {
            r.exitBySync = false;
                r.exitBySync = true;
                    r.exitBySync = true;
                        r.exitBySync = true;
            r.exitBySync = true;
    public String audit(Simulation s) {
    void write(Simulation s, DataOutputStream out) throws IOException {
            out.writeBoolean(r.exitBySync);
            for (long v : r.goods) out.writeLong(v);
            out.writeLong(r.money);
        for (FieldLoot fl : fieldLoot) {
            for (long v : fl.goods) out.writeLong(v);
            out.writeLong(fl.money);
    void read(Simulation s, DataInputStream in) throws IOException {
            r.exitBySync = in.readBoolean();
            for (int k = 0; k < r.goods.length; k++) r.goods[k] = in.readLong();
            r.money = in.readLong();
            long[] goods = new long[Good.ALL.length];
            for (int k = 0; k < goods.length; k++) goods[k] = in.readLong();
            long money = in.readLong();
            fieldLoot.add(new FieldLoot(node, goods, money, day, personId));
```

## Faction: касса, склад, потери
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

## Stock: переводы
```java
/** Склад: количество каждого товара + деньги. Все переносы идут через move/moveMoney, чтобы ничего не появлялось из воздуха. */
public final class Stock {
    public final int[] qty = new int[Good.ALL.length];
    public long money;
    public int get(Good g) {
    public void add(Good g, int n) {
    public int take(Good g, int n) {
    public static int move(Stock from, Stock to, Good g, int n) {
    public static long moveMoney(Stock from, Stock to, long amount) {
    public void write(DataOutputStream out) throws IOException {
    public void read(DataInputStream in) throws IOException {
```

## Ledger: границы учёта
```java
 * created (добыча, фермы, крафт), destroyed (еда, патроны, потери), imported / exported (Большая земля).
 * Инвариант: сумма по всем складам = начальная + created + imported - destroyed - exported.
    public final long[] destroyed = new long[Good.ALL.length];
    public final long[] imported = new long[Good.ALL.length];
    public final long[] exported = new long[Good.ALL.length];
    public long moneyMinted;
    public long moneyBurned;
     * Попадает к игроку, а не на склады симуляции, поэтому в инвариант не входит; продажа торговцу — как обычно, imported.
     * Σ живых записей = populationInitial + populationArrived − populationLeft − populationDied.
     * sync входят в populationDied как учётное сведение, но помечены на записи (Record.exitBySync)
    public long populationInitial;
    public long populationArrived;
    public long populationLeft;
    public long populationDied;
    public long populationZombified;
        for (long[] a : new long[][] {created, destroyed, imported, exported}) {
        out.writeLong(moneyMinted);
        out.writeLong(moneyBurned);
        for (long[] a : new long[][] {created, destroyed, imported, exported}) {
        moneyMinted = in.readLong();
        moneyBurned = in.readLong();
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

## Правила
- Границы: sim/* и плоские src/test/java/*Test.java.
- Тест до работы (красный), затем реализация.
- Деньги при покойном — перевод из кассы фракции, не создание; дубль «касса + кошель» недопустим.
- Трофеи рядовых — со склада фракции (как у именных в К13), не из ничего.
- exitBySync по-прежнему не даёт наследства и куч.
- SAVE_VERSION 29 не поднимать, если новых полей не появилось.
- А52 и А53 не трогать.
- ЭСКАЛАЦИЯ ОБЯЗАТЕЛЬНА: если физический источник несовместим с прежними порогами балансовых тестов — стоп и вернуть штабу варианты. Ослаблять тесты запрещено.
- Проверки: git-bash в PATH; simtest *> test.log, хвост; ворота реестра.
- Коммит, push; PR создаёт пользователь. Отчёт: объём, проверки, отступления.