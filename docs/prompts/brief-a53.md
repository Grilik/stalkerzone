# Выжимка: А53

Читать ТОЛЬКО этот файл. Вывод сборки и тестов — в файл, в контекст хвост 5 строк. Файлы и правки — пакетом.

## Карточка (источник объёма)

# А53. Счётчики населения от реестра

Автор: штаб, 11.12 · **Конвейер:** нет · **Зависит от:** А51, А52 · **Тест:** `src/test/java/RegistryCountersTest.java`
**Файлы:** `sim/Faction.java`, `sim/Group.java`, `sim/PersonRegistry.java`, `sim/Simulation.java`

## Что сделать
1. `Faction.members` и `Group.members` считаются от живых записей реестра; расхождение ловится `audit()`.
2. Книга населения и реестр сходятся ежедневно; переход между группами сумму не меняет.
3. Требование R-NPC-01 («PersonId у каждого») получает основание для GAME_VERIFIED после плейтеста.

## Готово, когда
- `audit()` сходится 365 дней `kordon`/`zone`, сиды 1/7/42.
- Балансовые пороги не изменены; `DestroyedFactionTest` и возродительные тесты зелёные.
- Все предыдущие тесты зелёные.

## Вне объёма
Демография (Э6-02), возрождение (А17), набег мутантов (Э2-22).


## PersonRegistry
```java
public final class PersonRegistry {
    public enum State {
        public final String ru;
        State(String ru) { this.ru = ru; }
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
        Record(long personId, int faction, String group, Person.Role role, State state, int node, int bornDay) {
        public boolean alive() { return state != State.DEAD && state != State.MISSING; }
    public static final int CARRY_MAX = 20;
    public static final int ARCHIVE_DAYS = 60;
    public static final class FieldLoot {
        public int node;
        public final long[] goods = new long[Good.ALL.length];
        public long money;
        public int day;
        public long personId;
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
        for (Record r : records) if (r.alive() && group != null && group.equals(r.group)) n++;
    public int aliveOfFaction(int faction) {
        for (Record r : records) if (r.alive() && r.faction == faction) n++;
    public int aliveTotal() {
        for (Record r : records) if (r.alive()) n++;
    private void bookArrived(Simulation s) { if (bookStarted) s.ledger.populationArrived++; }
    private void bookDied(Simulation s) { if (bookStarted) s.ledger.populationDied++; }
    private void bookLeft(Simulation s) { if (bookStarted) s.ledger.populationLeft++; }
    public String auditBook(Simulation s) {
        if (!bookStarted) return "";
        long[] byState = new long[State.values().length];
            byState[r.state.ordinal()]++;
            if (r.alive()) alive++;
        for (State st : State.values()) sb.append(st.ru).append(':').append(byState[st.ordinal()]).append(' ');
    void birthPerson(Simulation s, Person p) {
        Record r = new Record(nextId++, p.faction, null, p.role, p.injury > 0 ? State.WOUNDED : State.NODE,
    void deathPerson(Simulation s, int personRef, String how) {
        if (r != null && r.alive()) {
            r.state = State.DEAD;
        if (dead.exitBySync) return; // А48: учётное сведение — не гибель, наследства нет ни при каком вызове
            if (r == dead || !r.alive() || r.personRef < 0 || r.node != dead.node) continue;
            if (!r.alive() || r.personRef < 0 || r.node != node) continue;
    void maintenance(Simulation s) {
    void birthAnonymous(Simulation s, Faction f, int n) {
            Record r = new Record(nextId++, f.id, null, Person.Role.MEMBER, State.NODE, f.baseNode, s.day);
    void leftFaction(Simulation s, int faction, int n) {
                if (r.personRef >= 0 || !r.alive() || r.faction != faction) continue;
            best.state = State.MISSING;
     * exitBySync=false, личный набор (А51) — кучей «на поле», склад не трогается. Если анонимных записей
    void deathAnonymous(Simulation s, Faction f, int n, String cause) {
                if (r.personRef >= 0 || !r.alive() || r.faction != f.id) continue;
            best.state = State.DEAD;
            best.exitBySync = false;
    public void sync(Simulation s) {
            if (r == null || r.state == State.DEAD) {
                r = new Record(nextId++, p.faction, null, p.role, State.NODE, baseOf(s, p.faction), s.day);
            } else if (r.state == State.MISSING) {
            r.exitBySync = false;
            r.state = p.injury > 0 ? State.WOUNDED : State.NODE;
            if (r.personRef >= 0 && r.alive() && !rosterById.containsKey(r.personRef)) {
                r.state = State.DEAD;
                r.exitBySync = true;
                if (r == null || !r.alive() || rem[i] <= 0) continue;
                if (r == null || !r.alive()) continue;
                    r.state = State.MISSING;
                    r.exitBySync = true;
                if (r != null && r.alive()) {
            if (!r.alive()) continue;
                    Record r = new Record(nextId++, f.id, g.id, Person.Role.MEMBER, State.NODE, g.baseNode, s.day);
                    if (!bookStarted) fundKit(s, r, f.id);
                        r.state = State.DEAD;
                        r.exitBySync = true;
            r.state = State.DEAD;
            r.exitBySync = true;
        if (!bookStarted) {
            bookStarted = true;
    public String audit(Simulation s) {
    void write(Simulation s, DataOutputStream out) throws IOException {
        out.writeBoolean(bookStarted);
        byte[] rndState = rb.toByteArray();
        out.writeInt(rndState.length);
        out.write(rndState);
            out.writeBoolean(r.exitBySync);
    void read(Simulation s, DataInputStream in) throws IOException {
        bookStarted = in.readBoolean();
        byte[] rndState = new byte[in.readInt()];
        in.readFully(rndState);
            nameRnd = (Random) new ObjectInputStream(new ByteArrayInputStream(rndState)).readObject();
            State state = State.values()[in.readInt()];
            r.exitBySync = in.readBoolean();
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

## Group
```java
public final class Group {
    public final String id;
    public String name;
    public final int faction;
    public int baseNode;
    public final List<Integer> nodes = new ArrayList<>();
    public final Stock stock = new Stock();
    public int members;
    public Person leader;
    public String dependsOn;
    public double aggression;
    public double expansion;
    public double discipline;
    public double cohesion;
    public double caution;
    public double morale;
    public double leaderInfluence;
    public Group(String id, String name, int faction, int baseNode, int members) {
        this.members = members;
    public boolean isFree() { return faction == Person.NONE; }
    public Group traits(double aggression, double expansion, double discipline, double cohesion,
    public static Group defaultFor(Faction f) {
        Group g = new Group("faction-" + f.id, f.name, f.id, f.baseNode, f.members);
```

## Simulation
```java
 * между складами фракций, рынками торговцев и грузом караванов. См. {@link #audit()}.
    public static final int SAVE_VERSION = 29; // v29 (А49): секция-хвост реестра населения (записи, книга, трофеи, кучи, архив); Кордон v<29 пересоздаётся
        long m = totals(g);
     * Книга отдельная: в инвариант audit() по товарам и деньгам не входит.
        people.registry.sync(this); // Э6-01-К2: теневой реестр — сверка живых записей со счётчиками
    private long totals(long[] out) {
        for (PersonRegistry.Record r : people.registry.records)
        for (PersonRegistry.FieldLoot fl : people.registry.fieldLoot) {
        money += logistics.totals(out);
    public String audit() {
        long money = totals(now);
        sb.append(people.registry.auditBook(this)); // Э6-01-К3: книга населения
        return totals(new long[G]);
            out.writeInt(SAVE_VERSION); // v22 (карточка 054): военные Кордона — гарнизон, мост ничей; отдельный сценарий kordon_war
            people.registry.write(this, out);
            if (version < 3 || version > SAVE_VERSION) throw new IOException("unknown save version " + version);
            if (version >= 29) sim.people.registry.read(sim, in);
            if (version < 29) sim.people.registry.sync(sim);
```

## Ledger: книга населения
```java
     * Σ живых записей = populationInitial + populationArrived − populationLeft − populationDied.
     * sync входят в populationDied как учётное сведение, но помечены на записи (Record.exitBySync)
    public long populationInitial;
    public long populationArrived;
    public long populationLeft;
    public long populationDied;
    public long populationZombified;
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
- Faction.members и Group.members считаются от живых записей реестра; расхождение ловит audit().
- Переход человека между группами сумму не меняет; книга населения сходится ежедневно.
- Пороги балансовых не менять (KordonPace, WarLedger, DestroyedFaction).
- SAVE_VERSION поднимать только при новых сериализуемых полях.
- А54/А55/А56/А57 не трогать.
- ЭСКАЛАЦИЯ ОБЯЗАТЕЛЬНА при конфликте с порогами: стоп и отчёт с числами.
- Проверки: git-bash в PATH; simtest *> test.log, хвост; ворота реестра.
- Коммит, push; PR создаёт пользователь. Отчёт: объём, проверки, отступления.