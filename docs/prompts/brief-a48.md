# Выжимка для исполнителя: А48-rank-death-signal

Читать ТОЛЬКО этот файл. Репозиторий целиком не читать. Файлы открывать точечно, пакетом.
Вывод сборки и тестов писать в файл, в контекст отдавать хвост 5 строк.

## Карточка (источник объёма)

# А48. Сигнал реальной гибели рядовых

Автор: штаб, 30.11 (предпосылки 4 и 5 из ревью К13)
**Конвейер:** нет · **Тест:** `src/test/java/RankDeathSignalTest.java` (плоско)
**Файлы:** `sim/Faction.java` (killMembers), `sim/People.java`, `sim/PersonRegistry.java`

## Что сделать
1. `killMembers` передаёт в реестр **причину и число** погибших; реестр помечает столько же анонимных записей мёртвыми с `exitBySync=false` и `deathCause`.
2. Выравнивание `sync` по-прежнему помечает излишек `exitBySync=true` — это учётное сведение, не гибель.
3. Явный guard в `inherit()`: `if (dead.exitBySync) return;` — защита больше не держится только на месте вызова.

## Готово, когда
- Реальные боевые потери рядовых дают трофеи и кучи; выравнивание — нет.
- `audit()` сходится ежедневно, 365 дней `kordon` и `zone`.
- Все существующие тесты зелёные, пороги балансовых не изменены.

## Вне объёма
Учёт `worldLoot` (А50), секция сохранения (А49), изъятие денег из кассы (А50).


## Сигнатуры Faction (killMembers)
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
     * потери сверх численности не завышают deaths); раненые входят в members и не могут пережить
    public int killMembers(int n) {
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

## Сигнатуры People
```java
public final class People {
    public static final int ROSTER_MAX = 14;
    public static double ARRIVALS_PER_DAY = 2.4;
    public static final class Walker {
        public int dest;
        public int[] path;
        public int leg;
        public double bravery, greed, loyalty;
        public boolean deserter;
    public final List<Person> roster = new ArrayList<>();
    public final List<Walker> transit = new ArrayList<>();
    public double[] zombies = new double[0];
    public int nextId = 1;
    public int arrived, joined, diedOnRoad, zombified, deserted, leftZone, woundedSaved, woundedDied;
    public final PersonRegistry registry = new PersonRegistry();
    public void init(int nodeCount) {
        registry.birthPerson(s, p); // Э6-01-К2: рождение именного — запись реестра
    public List<Person> of(int faction) {
    public List<Person> freeStalkers() {
    public List<Person> freeDutyPool() {
    public Person leader(int faction) {
    public Person byId(int id) {
    public int count(int faction, Person.Role role) {
    public double combatQuality(Faction f) {
    public int bestMedic(int faction) {
    public int medics(int faction) {
    void daily(Simulation s, Random r) {
    void personDied(Simulation s, Faction f, Person x, String how) {
        registry.deathPerson(s, x.id, how); // Э6-01-К2/К13: гибель именного — запись мертва, наследство
    void succession(Simulation s, Faction f) {
    public boolean kill(Simulation s, int personId, String how) {
    public int reinforced;
        registry.birthAnonymous(s, m, add); // Э6-01-К2: пополнение армии — анонимные записи
            registry.leftFaction(s, f.id, leaving); // Э6-01-К2: отток из Зоны — записи пропадают без вести
        if (!namedCreated) registry.birthAnonymous(s, f, 1);
                    registry.leftFaction(s, f.id, 1); // Э6-01-К2: дезертир — запись пропала без вести
    void addZombies(int node, double n) {
    public void zombieKilled(int node) {
    void write(DataOutputStream out) throws IOException {
    void read(DataInputStream in) throws IOException {
```

## Сигнатуры PersonRegistry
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
    void deathPerson(Simulation s, int personRef, String how) {
            inherit(s, r);
    private void inherit(Simulation s, Record dead) {
    void maintenance(Simulation s) {
    void birthAnonymous(Simulation s, Faction f, int n) {
    void leftFaction(Simulation s, int faction, int n) {
    public void sync(Simulation s) {
            r.exitBySync = false;
                r.exitBySync = true;
                    r.exitBySync = true;
                        r.exitBySync = true;
            r.exitBySync = true;
        maintenance(s); // К13: архив мёртвых записей и мародёры на поле
    public String audit(Simulation s) {
```

## Правила
- Границы: sim/* и плоские src/test/java/*Test.java.
- Тест до работы (красный), затем реализация.
- Реальные потери рядовых: killMembers передаёт причину и число; записи мертвы с exitBySync=false и deathCause.
- Выравнивание sync по-прежнему exitBySync=true и трофеев не даёт.
- Явный guard в inherit(): if (dead.exitBySync) return;
- SAVE_VERSION не поднимать. А49 и А50 не трогать.
- Проверки: git-bash в PATH; simtest *> test.log, в контекст хвост; ворота реестра.
- Коммит, push; PR создаёт пользователь. Отчёт: объём, проверки, отступления.