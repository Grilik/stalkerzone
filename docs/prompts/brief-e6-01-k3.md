# Выжимка для исполнителя: Э6-01-К3

Читать ТОЛЬКО этот файл. Репозиторий целиком не читать. Файлы открывать точечно, пакетом, по необходимости.
Вывод сборки и тестов писать в файл, в контекст отдавать хвост 5 строк.

## Карточка (источник объёма)

# Э6-01-К3. Книга населения

Автор: Fable, 16.11

**Конвейер:** да
**Тест:** `src/test/java/PopulationLedgerTest.java`
**Файлы:** `sim/PersonRegistry.java`, `sim/Ledger.java`
**Чек-лист:** нет
**Видно в игре:** нет (`/zone audit` показывает книгу населения)

## Что сделать
В `Ledger` — счётчики населения: начальное, пришло, ушло из Зоны, умерло, зомбировано (отдельный счёт). Переход между группами и фракциями сумму не меняет. `audit()` сверяет книгу каждый день и называет расхождение по состояниям.

## Готово, когда
365 дней × 6 сидов: Σ записей по состояниям = начальное + пришло − ушло − умерло на каждый день; искусственно «потерянная» запись в тесте ловится `audit()`.

## Уточнение штаба 27.11 (после К2, PR #242)
- Тест плоский: `src/test/java/<Имя>Test.java` (AGENTS.md); пакетные пути в прогон CI не попадают.
- Сверка К2 создаёт СИНТЕТИЧЕСКИЕ записи «мёртв»/«пропал» для подгона под счётчики. Это не реальные гибели: в книге населения (К3) и наследовании (К13) они НЕ должны порождать наследство, worldLoot и записи о смерти. Различать источник: реальная гибель из People.personDied против выравнивания sync.
- SAVE_VERSION поднимать только на шаге переключения счётчиков и секции сохранения, не в К3.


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
        public boolean alive() { return state != State.DEAD && state != State.MISSING; }
    public final List<Record> records = new ArrayList<>();
    public long issued() { return nextId - 1; }
    public Record byPerson(int personRef) { return linked.get(personRef); }
    public int aliveOf(String group) {
    public int aliveOfFaction(int faction) {
    void birthPerson(Simulation s, Person p) {
    void deathPerson(int personRef) {
    void birthAnonymous(Simulation s, Faction f, int n) {
    void leftFaction(int faction, int n) {
    public void sync(Simulation s) {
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

## Правила
- Границы: sim/* и плоские src/test/java/*Test.java.
- Тест до работы (красный), затем реализация.
- Синтетические записи сверки К2 не порождают наследство, worldLoot и записи о гибели.
- SAVE_VERSION не поднимать, если карточка не требует.
- К13 не трогать.
- Проверки: git-bash в PATH; simtest *> test.log, в контекст хвост; ворота реестра.
- Коммит, push; PR создаёт пользователь. Отчёт: объём, проверки, отступления.