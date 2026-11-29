# Выжимка для исполнителя: Э6-01-К13

Читать ТОЛЬКО этот файл. Репозиторий целиком не читать. Файлы открывать точечно, пакетом.
Вывод сборки и тестов писать в файл, в контекст отдавать хвост 5 строк.

## Карточка (источник объёма)

# Э6-01-К13. Смерть и наследование вещей

Автор: Fable, 16.11

**Конвейер:** да
**Тест:** `src/test/java/DeathInheritanceTest.java`
**Файлы:** `sim/PersonRegistry.java`, `sim/People.java`
**Чек-лист:** нет
**Видно в игре:** вещи убитого достаются победителю или остаются лежать; ничего не «сгорает»

## Что сделать
Фоновая смерть: вещи и деньги — победителю (сколько унесёт) или «на поле» узла (`Ledger.worldLoot`). Таймеров уничтожения нет (г-П3): лежащее находят мародёры в фоне или игрок. Личный тайник — другу (после Э6-08), иначе группе. Мёртвая запись доступна 60 дней, затем архив (id, имя, день, причина).

## Готово, когда
После фоновой смерти сумма вещей и денег в системе не изменилась, счёт `destroyed` не вырос; мёртвая запись читается на 59-й день и в архиве на 61-й; `audit()` сходится 365 дней × 6 сидов.

## Уточнение штаба 27.11 (после К2, PR #242)
- Тест плоский: `src/test/java/<Имя>Test.java` (AGENTS.md); пакетные пути в прогон CI не попадают.
- Сверка К2 создаёт СИНТЕТИЧЕСКИЕ записи «мёртв»/«пропал» для подгона под счётчики. Это не реальные гибели: в книге населения (К3) и наследовании (К13) они НЕ должны порождать наследство, worldLoot и записи о смерти. Различать источник: реальная гибель из People.personDied против выравнивания sync.
- SAVE_VERSION поднимать только на шаге переключения счётчиков и секции сохранения, не в К3.

## Уточнение штаба после К3
- Источник гибели различать по `Record.exitBySync`: синтетические записи сверки не дают наследства, worldLoot и записи о смерти.
- Книга населения теневая и не сохраняется: при переключении счётчиков (шаги 5-6 Э6-01) нужна секция сохранения и подъём SAVE_VERSION, не в К13.
- `populationZombified` — снимок состояния, в инварианте не участвует.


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
        public boolean alive() { return state != State.DEAD && state != State.MISSING; }
    public final List<Record> records = new ArrayList<>();
    public long issued() { return nextId - 1; }
    public Record byPerson(int personRef) { return linked.get(personRef); }
    public int aliveOf(String group) {
    public int aliveOfFaction(int faction) {
    public int aliveTotal() {
    private void bookArrived(Simulation s) { if (bookStarted) s.ledger.populationArrived++; }
    private void bookDied(Simulation s) { if (bookStarted) s.ledger.populationDied++; }
    private void bookLeft(Simulation s) { if (bookStarted) s.ledger.populationLeft++; }
    public String auditBook(Simulation s) {
        long expected = l.populationInitial + l.populationArrived - l.populationLeft - l.populationDied;
    void birthPerson(Simulation s, Person p) {
    void deathPerson(Simulation s, int personRef) {
    void birthAnonymous(Simulation s, Faction f, int n) {
    void leftFaction(Simulation s, int faction, int n) {
    public void sync(Simulation s) {
            r.exitBySync = false;
                r.exitBySync = true;
                    r.exitBySync = true;
                        r.exitBySync = true;
            r.exitBySync = true;
        s.ledger.populationZombified = s.people.zombified;
            s.ledger.populationInitial = aliveTotal();
    public String audit(Simulation s) {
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
    void succession(Simulation s, Faction f) {
    public boolean kill(Simulation s, int personId, String how) {
    public int reinforced;
    void addZombies(int node, double n) {
    public void zombieKilled(int node) {
    void write(DataOutputStream out) throws IOException {
    void read(DataInputStream in) throws IOException {
```

## Поля книги в Ledger
```java
 * created (добыча, фермы, крафт), destroyed (еда, патроны, потери), imported / exported (Большая земля).
 * Инвариант: сумма по всем складам = начальная + created + imported - destroyed - exported.
    public final long[] destroyed = new long[Good.ALL.length];
    public long moneyBurned;
     * Σ живых записей = populationInitial + populationArrived − populationLeft − populationDied.
     * sync входят в populationDied как учётное сведение, но помечены на записи (Record.exitBySync)
    public long populationInitial;
    public long populationArrived;
    public long populationLeft;
    public long populationDied;
    public long populationZombified;
        for (long[] a : new long[][] {created, destroyed, imported, exported}) {
        out.writeLong(moneyBurned);
        for (long[] a : new long[][] {created, destroyed, imported, exported}) {
        moneyBurned = in.readLong();
```

## Правила
- Границы: sim/* и плоские src/test/java/*Test.java.
- Тест до работы (красный), затем реализация.
- НАСЛЕДСТВО И worldLoot ТОЛЬКО от реальной гибели (People.personDied). Записи с Record.exitBySync=true — учётное выравнивание сверки К2, они НЕ дают наследства, worldLoot и записи о смерти.
- Книга населения теневая и не сохраняется; SAVE_VERSION не поднимать (переключение счётчиков — отдельные шаги 5-6 Э6-01).
- populationZombified — снимок состояния, в инварианте не участвует.
- Проверки: git-bash в PATH; simtest *> test.log, в контекст хвост; ворота реестра.
- Коммит, push; PR создаёт пользователь. Отчёт: объём, проверки, отступления.