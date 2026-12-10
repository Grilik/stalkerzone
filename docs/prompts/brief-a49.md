# Выжимка для исполнителя: А49-registry-save-section

Читать ТОЛЬКО этот файл. Репозиторий целиком не читать. Файлы открывать точечно, пакетом.
Вывод сборки и тестов писать в файл, в контекст отдавать хвост 5 строк.

## Карточка (источник объёма)

# А49. Секция сохранения реестра населения

Автор: штаб, 30.11 (предпосылка 3 из ревью К13)
**Конвейер:** нет · **Тест:** `src/test/java/RegistrySaveTest.java` + `SaveResetTest` (обе копии)
**Файлы:** `sim/PersonRegistry.java`, `sim/Ledger.java`, `sim/Simulation.java`, `src/test/java/SaveResetTest.java`, `docs/tasks/tests/SaveResetTest.java`

## Что сделать
1. Секция-хвост после существующих: записи реестра (PersonId, имя, группа, роль, состояние, позиция, день), книга населения, трофеи, кучи на поле, архив.
2. `SAVE_VERSION` 28→29; Кордон v<29 пересоздаётся с тем же сидом, Зона не сбрасывается; середина потока не меняется.
3. После загрузки кучи находят мародёров, архив и дни смерти сохранены; перестроение реестра в `load()` остаётся только как путь для старых версий.

## Готово, когда
- save → load → step детерминирован; кучи и архив переживают загрузку.
- `SaveResetTest`: пин 29 **и добавлена** проверка сброса v28; старые проверки целы; копии идентичны.
- 365 дней `kordon` и `zone`, `audit()` ежедневно; существующие тесты зелёные.

## Вне объёма
Переключение счётчиков и `worldLoot` (А50), сигнал гибели рядовых (А48).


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
        FieldLoot(int node, long[] goods, long money, int day, long personId) {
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
     * унесёт, {@link #CARRY_MAX}) или «на поле» узла (теневая куча {@link FieldLoot}; счёт
            fieldLoot.add(new FieldLoot(dead.node, carry, fieldMoney, s.day, dead.personId));
    void maintenance(Simulation s) {
        for (Iterator<FieldLoot> it = fieldLoot.iterator(); it.hasNext(); ) {
            FieldLoot fl = it.next();
    void birthAnonymous(Simulation s, Faction f, int n) {
    void leftFaction(Simulation s, int faction, int n) {
    public void sync(Simulation s) {
            r.exitBySync = false;
                r.exitBySync = true;
                    r.exitBySync = true;
                        r.exitBySync = true;
            r.exitBySync = true;
    public String audit(Simulation s) {
```

## Поля книги в Ledger
```java
    public long moneyMinted;
    public long moneyBurned;
    public long worldRubles;
    public long mutantsBorn;
    public long mutantsDied;
     * Σ живых записей = populationInitial + populationArrived − populationLeft − populationDied.
     * sync входят в populationDied как учётное сведение, но помечены на записи (Record.exitBySync)
    public long populationInitial;
    public long populationArrived;
    public long populationLeft;
    public long populationDied;
    public long populationZombified;
    public void write(DataOutputStream out) throws IOException {
    public void read(DataInputStream in) throws IOException { read(in, Simulation.SAVE_VERSION); }
    public void read(DataInputStream in, int version) throws IOException {
```

## Точки сохранения в Simulation
```java
    public static final int SAVE_VERSION = 28; // v28 (Э2-23): нейтральные базы-поселения (секция-хвост после связей); состав без секции — из сценария
    public int resetFromVersion = -1;
        people.registry.sync(this); // Э6-01-К2: теневой реестр — сверка живых записей со счётчиками
    public String save() {
            out.writeInt(SAVE_VERSION); // v22 (карточка 054): военные Кордона — гарнизон, мост ничей; отдельный сценарий kordon_war
        sim.resetFromVersion = version;
    public static Simulation load(String data) {
            if (version < 3 || version > SAVE_VERSION) throw new IOException("unknown save version " + version);
            sim.people.registry.sync(sim);
```

## Правила
- Границы: sim/*, плоские src/test/java/*Test.java и копия docs/tasks/tests/SaveResetTest.java.
- Тест до работы (красный), затем реализация.
- Секция-хвост после существующих; середина потока не меняется; старые версии читаются прежним порядком.
- SAVE_VERSION 28->29; Кордон v<29 пересоздаётся с тем же сидом, Зона не сбрасывается.
- SaveResetTest: пин 29 И ДОБАВИТЬ проверку сброса v28; старые проверки не удалять; копии идентичны.
- А48 и А50 не трогать.
- Проверки: git-bash в PATH; simtest *> test.log, хвост; ворота реестра.
- Коммит, push; PR создаёт пользователь. Отчёт: объём, проверки, отступления.