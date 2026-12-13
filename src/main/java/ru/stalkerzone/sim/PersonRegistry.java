package ru.stalkerzone.sim;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Э6-01-К2: реестр населения Зоны. Каждый человек — запись с постоянным {@code PersonId}
 * (long, не переиспользуется), именем и кличкой, группой, ролью, ровно одним состоянием и позицией
 * (узел + сектор). А53: реестр — источник счётчиков {@link Faction#members} / {@link Group#members}:
 * в конце ежедневной сверки они перечитываются от живых записей, расхождение ловит {@link #audit}.
 * Создание записей детерминированно от {@code simSeed}, случайность симуляции
 * ({@code Simulation.rng}) не затрагивается. А49 (v29): реестр сохраняется секцией-хвостом
 * ({@link #write}/{@link #read}).
 *
 * <p>Сверка каждый день ({@link #sync}): число живых записей группы равно {@code Group.members},
 * сумма по фракции равна {@code Faction.members}. Именные сталкеры ({@link People#roster}) связаны
 * с записями ссылкой {@link Record#personRef}; их жизненный цикл вызывают хуки {@link People}
 * (рождение, гибель, уход). Анонимные бойцы-счётчики отражаются записями, которые сверка добивает
 * до численности группы. Реальная гибель рядовых (войны, расколы, мутанты) приходит сигналом
 * {@link Faction#killMembers(Simulation, int, String)} с причиной и числом (А48); прочую разницу
 * счётчиков покрывает ежедневная сверка.
 *
 * <p>К3 (книга населения) и К13 (смерть и наследование вещей) — отдельные карточки; секция
 * сохранения — А49 (v29), счётчики от реестра — А53.
 */
public final class PersonRegistry {
    /** Ровно одно состояние записи (г2, г-П4). */
    public enum State {
        NODE("на узле"), SQUAD("в отряде"), CARAVAN("в караване"), WOUNDED("ранен"),
        CAPTIVE("в плену"), SHELTER("в укрытии"), RENTED("в аренде"), MISSING("пропал"), DEAD("мёртв");
        public final String ru;
        State(String ru) { this.ru = ru; }
    }

    /** Запись населения. PersonId постоянен и не переиспользуется; мёртвые записи хранятся (архив). */
    public static final class Record {
        public final long personId;
        public String name;
        public String nickname;
        public int faction;
        /** Группа (id строкой); null — не распределён (вольный сталкер до хаба или излишек). */
        public String group;
        public Person.Role role;
        public State state;
        /** Позиция: узел. */
        public int node;
        /** Сектор на узле (−1 — нет; сектора появятся с Э2-15). */
        public int sector = -1;
        /** День появления записи. */
        public int bornDay;
        /** Ссылка на именного Person ростера (People.nextId); −1 — анонимный боец-счётчик. */
        public int personRef = -1;
        /**
         * Э6-01-К3: терминальное состояние (мёртв/пропал) выставлено сверкой {@link PersonRegistry#sync}, а не
         * реальным событием. Синтетическая гибель — учётное сведение счётчиков, не смерть: К13
         * (наследование) не даёт по ней наследства и worldLoot. Реальная гибель из People.personDied
         * и Faction.killMembers (А48) и реальный уход из фракции помечены false.
         */
        public boolean exitBySync = false;

        // ------------------------------------------------------------------ К13/А51: личное снаряжение и смерть
        /**
         * А51: личный набор — физический источник трофеев. Выдаётся со склада фракции при появлении
         * записи; при гибели перекладывается победителю/куче — склад и учёт в момент гибели не трогаются.
         * Набор статичен до А54 (расход, пополнение, износ не моделируются). Сохраняется с А49 (v29).
         * А52: выдача — внутренний перевод в учёт «на людях»: наборы входят в {@code Simulation.totals()},
         * {@code exported} не растёт.
         */
        public final long[] goods = new long[Good.ALL.length];
        /**
         * А51: деньги при себе — разметка внутри кассы фракции, не отдельная сумма в {@code totals()}.
         * При гибели — один перевод из кассы в кучу/победителю; {@code moneyBurned} не используется.
         */
        public long money;
        /** День реальной гибели (−1 — запись не умирала реальной смертью; синтетика сверки остаётся −1). */
        public int deathDay = -1;
        /** Причина реальной гибели (null — нет записи о смерти; синтетика сверки не даёт записи). */
        public String deathCause;

        Record(long personId, int faction, String group, Person.Role role, State state, int node, int bornDay) {
            this.personId = personId;
            this.faction = faction;
            this.group = group;
            this.role = role;
            this.state = state;
            this.node = node;
            this.bornDay = bornDay;
        }

        /** Живой = состоит в населении: не мёртв и не пропал без вести. */
        public boolean alive() { return state != State.DEAD && state != State.MISSING; }
    }

    /** К13: сколько единиц хабара унесёт победитель (остальное ляжет «на поле»). */
    public static final int CARRY_MAX = 20;
    /** К13: мёртвая запись доступна 60 дней, затем сворачивается в архив (id, имя, день, причина). */
    public static final int ARCHIVE_DAYS = 60;
    /** Хабар при себе: расходники, которые сталкер носит с собой (без снаряжения — оно фракционное). */
    private static final Good[] CARRY_GOODS = {Good.FOOD, Good.AMMO, Good.PARTS, Good.MEDS};
    /** Личный тайник: только FOOD/PARTS/MEDS (наследство группе не заводит патроны/снаряжение извне). */
    private static final Good[] STASH_GOODS = {Good.FOOD, Good.PARTS, Good.MEDS};
    /**
     * А51: набор при появлении (единиц по товарам); статичен до А54. Размер — балансовое ограничение:
     * темп Кордона (KordonPace) стоит ровно на порогах, и массовая выдача еды начальному составу
     * роняет готовность фракций (readiness: еда = склад / 3×members) ниже порога войны. Поэтому
     * рядовой получает только патроны, а именной — ещё и провизию: FOOD ≥ 2 нужно, чтобы тайник
     * наследника (половина припасов, К13) был ненулевым.
     */
    private static final int[] KIT_NAMED = new int[Good.ALL.length];
    private static final int[] KIT_ANON = new int[Good.ALL.length];
    static {
        KIT_NAMED[Good.FOOD.ordinal()] = 2;
        KIT_NAMED[Good.AMMO.ordinal()] = 1;
        KIT_ANON[Good.AMMO.ordinal()] = 2;
    }

    /** К13: куча «на поле» узла — вещи и деньги погибшего без победителя (г-П3: без таймера уничтожения). */
    public static final class FieldLoot {
        public int node;
        public final long[] goods = new long[Good.ALL.length];
        public long money;
        public int day;
        public long personId;

        FieldLoot(int node, long[] goods, long money, int day, long personId) {
            this.node = node;
            this.money = money;
            this.day = day;
            this.personId = personId;
            System.arraycopy(goods, 0, this.goods, 0, goods.length);
        }
    }

    /** К13: архив мёртвой записи старше 60 дней — только id, имя, день и причина. */
    public static final class Archive {
        public final long personId;
        public final String name;
        public final int day;
        public final String cause;

        Archive(long personId, String name, int day, String cause) {
            this.personId = personId;
            this.name = name;
            this.day = day;
            this.cause = cause;
        }
    }

    public final List<Record> records = new ArrayList<>();
    /** К13/А51: кучи на поле; вещи и деньги куч физически входят в totals() (А52); сохраняются с А49. */
    public final List<FieldLoot> fieldLoot = new ArrayList<>();
    /** К13: архив свёрнутых мёртвых записей. Сохраняется с А49 (v29). */
    public final List<Archive> archive = new ArrayList<>();
    private final Map<Integer, Record> linked = new HashMap<>();
    private long nextId = 1;
    private Random nameRnd;
    /** Э6-01-К3: книга населения начата — первая сверка зафиксировала начальное население. */
    private boolean bookStarted = false;

    /** Сколько PersonId выдано (монотонно, не переиспользуется). */
    public long issued() { return nextId - 1; }

    /** Запись именного сталкера по ссылке Person.id (может быть мёртвой). */
    public Record byPerson(int personRef) { return linked.get(personRef); }

    /** Число живых записей группы. */
    public int aliveOf(String group) {
        int n = 0;
        for (Record r : records) if (r.alive() && group != null && group.equals(r.group)) n++;
        return n;
    }

    /** Число живых записей фракции. */
    public int aliveOfFaction(int faction) {
        int n = 0;
        for (Record r : records) if (r.alive() && r.faction == faction) n++;
        return n;
    }

    /** Э6-01-К3: всего живых записей — сумма по живым состояниям (левая часть инварианта книги). */
    public int aliveTotal() {
        int n = 0;
        for (Record r : records) if (r.alive()) n++;
        return n;
    }

    // ------------------------------------------------------------------ книга населения (К3)

    private void bookArrived(Simulation s) { if (bookStarted) s.ledger.populationArrived++; }
    private void bookDied(Simulation s) { if (bookStarted) s.ledger.populationDied++; }
    private void bookLeft(Simulation s) { if (bookStarted) s.ledger.populationLeft++; }

    /**
     * Э6-01-К3: сверка книги населения. Пустая строка — расхождений нет (или книга ещё не начата).
     * При расхождении называет живую сумму и раскладку по состояниям.
     */
    public String auditBook(Simulation s) {
        if (!bookStarted) return "";
        long alive = 0;
        long[] byState = new long[State.values().length];
        for (Record r : records) {
            byState[r.state.ordinal()]++;
            if (r.alive()) alive++;
        }
        Ledger l = s.ledger;
        long expected = l.populationInitial + l.populationArrived - l.populationLeft - l.populationDied;
        if (alive == expected) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("книга населения: ожидали ").append(expected).append(", живых ").append(alive).append(" — ");
        for (State st : State.values()) sb.append(st.ru).append(':').append(byState[st.ordinal()]).append(' ');
        sb.append('\n');
        return sb.toString();
    }

    // ------------------------------------------------------------------ хуки People

    /** Рождение именного: запись связана с Person ростера (вызывается из People.create). */
    void birthPerson(Simulation s, Person p) {
        Record r = new Record(nextId++, p.faction, null, p.role, p.injury > 0 ? State.WOUNDED : State.NODE,
                baseOf(s, p.faction), s.day);
        r.name = p.name;
        r.nickname = nickOf(p.name);
        r.personRef = p.id;
        seedMoney(s, r, p); // К13: кошель — разметка внутри кассы фракции (А51)
        fundKit(s, r, p.faction); // А51: личный набор со склада при появлении
        records.add(r);
        linked.put(p.id, r);
        bookArrived(s);
    }

    /** К13: стартовые деньги именного — детерминированно от (seed, id, joined), всё это в сохранении. */
    private static void seedMoney(Simulation s, Record r, Person p) {
        r.money = new Random(s.seed * 1_000_003L + p.id * 31L + p.joined).nextInt(320);
    }

    /**
     * Гибель именного: запись мертва (вызывается из People.personDied). Реальная гибель, не сверка.
     * К13: только реальная гибель даёт наследство, кучу «на поле» и запись о смерти (день, причина).
     */
    void deathPerson(Simulation s, int personRef, String how) {
        Record r = linked.get(personRef);
        if (r != null && r.alive()) {
            r.state = State.DEAD;
            r.deathDay = s.day;
            r.deathCause = how;
            bookDied(s);
            inherit(s, r);
        }
    }

    /**
     * К13/А51: наследование вещей реальной гибели. Источник — личный набор, выданный при появлении
     * ({@link #fundKit}): склад фракции и {@code exported}/{@code imported} в момент гибели не меняются.
     * Личный тайник — другу (Э6-08 ещё нет), иначе группе (на склад базы; А52: внутренний перевод,
     * набор уже в totals(), {@code imported} не растёт).
     * Набор именного — победителю (сколько унесёт, {@link #CARRY_MAX}) и остатком «на поле» узла;
     * набор рядового — целиком кучей «на поле» ({@link FieldLoot}). Деньги при себе — разметка в кассе:
     * при гибели один перевод из кассы в кучу/победителю ({@code moneyBurned} не используется).
     * Ничего не уничтожается: {@code destroyed} не растёт, сумма вещей и денег в системе сохраняется.
     */
    private void inherit(Simulation s, Record dead) {
        if (dead.exitBySync) return; // А48: учётное сведение — не гибель, наследства нет ни при каком вызове
        // А51: набор уже физически изъят со склада при появлении — при гибели только перекладываем.
        long[] kit = dead.goods.clone();
        java.util.Arrays.fill(dead.goods, 0L);

        // 1. личный тайник — другу (Э6-08 ещё нет), иначе группе: половина припасов на склад базы.
        // А52: возврат в склад — внутренний перевод (набор уже в totals()), imported не растёт.
        // Рядовой — без возврата в склад: склад и учёт в момент гибели не трогаются (А48/А51).
        Stock heir = dead.personRef >= 0 ? heirStock(s, dead) : null;
        long[] carry = kit.clone();
        if (heir != null) {
            for (Good g : STASH_GOODS) {
                int n = (int) (kit[g.ordinal()] / 2);
                if (n > 0) {
                    heir.add(g, n);
                    carry[g.ordinal()] -= n;
                }
            }
        }

        // 2. деньги при себе — разметка внутри кассы: один перевод из кассы в кучу/победителю.
        // Переводится обеспеченная часть (не больше кассы); необеспеченный остаток разметки
        // не двигается — физической суммы в totals() он никогда не составлял.
        long money = dead.money;
        dead.money = 0;
        Stock treasury = treasuryOf(s, dead.faction);
        long backed = treasury != null ? Math.min(money, treasury.money) : 0;
        // А51: рядовой — куча «на поле»; именной — победитель (сколько унесёт, CARRY_MAX).
        Record winner = dead.personRef >= 0 ? winnerAt(s, dead) : null;
        long fieldMoney = backed;
        if (winner != null) {
            Stock wt = treasuryOf(s, winner.faction);
            if (treasury != null && wt != null) Stock.moveMoney(treasury, wt, backed);
            winner.money += backed; // разметка внутри кассы фракции победителя
            fieldMoney = 0;
            int room = CARRY_MAX;
            for (Good g : Good.ALL) {
                if (room <= 0) break;
                int take = (int) Math.min(carry[g.ordinal()], room);
                winner.goods[g.ordinal()] += take;
                carry[g.ordinal()] -= take;
                room -= take;
            }
        } else if (treasury != null) {
            treasury.money -= backed; // в кучу: деньги физически покидают кассу (куча в totals())
        }
        // остаток — «на поле» узла: без таймера (г-П3), найдут мародёры в фоне или игрок.
        // Куча сохраняется вместе с реестром (А49, v29); вещи куч входят в totals() (А52).
        long fieldGoods = 0;
        for (Good g : Good.ALL) fieldGoods += carry[g.ordinal()];
        if (fieldGoods > 0 || fieldMoney > 0) {
            fieldLoot.add(new FieldLoot(dead.node, carry, fieldMoney, s.day, dead.personId));
        }
    }

    /** Победитель: живой именной на узле погибшего с наибольшим боем (детерминированно, без случайности). */
    private Record winnerAt(Simulation s, Record dead) {
        Record best = null;
        int bestCombat = -1;
        for (Record r : records) {
            if (r == dead || !r.alive() || r.personRef < 0 || r.node != dead.node) continue;
            Person p = s.people.byId(r.personRef);
            int combat = p == null ? 0 : p.combat;
            if (combat > bestCombat || (combat == bestCombat && best != null && r.personId > best.personId)) {
                best = r;
                bestCombat = combat;
            }
        }
        return best;
    }

    /** Мародёр: живой именной на узле кучи с наибольшей жадностью (детерминированно). */
    private Record marauderAt(Simulation s, int node) {
        Record best = null;
        double bestGreed = -2;
        for (Record r : records) {
            if (!r.alive() || r.personRef < 0 || r.node != node) continue;
            Person p = s.people.byId(r.personRef);
            double greed = p == null ? 0 : p.greed;
            if (greed > bestGreed || (greed == bestGreed && best != null && r.personId > best.personId)) {
                best = r;
                bestGreed = greed;
            }
        }
        return best;
    }

    /** Склад наследника тайника: группа погибшего, иначе фракция, иначе вольные. */
    private static Stock heirStock(Simulation s, Record dead) {
        if (dead.group != null) for (Group g : s.groups) if (dead.group.equals(g.id)) return g.stock;
        if (dead.faction >= 0 && dead.faction < s.factions.size()) return s.factions.get(dead.faction).stock;
        Group free = freeGroup(s);
        return free != null ? free.stock : null;
    }

    /** А51: касса, обеспечивающая разметку кошелька: фракция, иначе склад вольных. */
    private static Stock treasuryOf(Simulation s, int faction) {
        if (faction >= 0 && faction < s.factions.size()) return s.factions.get(faction).stock;
        Group free = freeGroup(s);
        return free != null ? free.stock : null;
    }

    /**
     * А51: личный набор при появлении — физический источник трофеев. А52: разовый внутренний перевод
     * со склада фракции в учёт «на людях» (наборы входят в {@code Simulation.totals()}): сумма товаров
     * в системе не меняется, {@code exported} не растёт. Набор статичен до А54.
     * Выравнивание {@code sync} под счётчики набор не выдаёт (только первое построение реестра).
     */
    private void fundKit(Simulation s, Record r, int faction) {
        Stock st = faction >= 0 && faction < s.factions.size() ? s.factions.get(faction).stock : null;
        if (st == null) {
            Group free = freeGroup(s);
            st = free != null ? free.stock : null;
        }
        if (st == null) return;
        int[] kit = r.personRef >= 0 ? KIT_NAMED : KIT_ANON;
        for (Good g : CARRY_GOODS) {
            int n = st.take(g, kit[g.ordinal()]);
            r.goods[g.ordinal()] += n;
        }
    }

    /**
     * К13: ежедневное обслуживание (в конце сверки). Реальные мёртвые записи старше {@link #ARCHIVE_DAYS}
     * сворачиваются в архив (id, имя, день, причина); синтетические гибели сверки не архивируются и
     * записи о смерти не имеют. Лежащее на поле (старше дня) мародёры в фоне забирают переводом
     * в склад/кассу своей фракции (А52); пустая куча исчезает.
     */
    void maintenance(Simulation s) {
        for (Iterator<Record> it = records.iterator(); it.hasNext(); ) {
            Record r = it.next();
            if (r.deathDay >= 0 && s.day - r.deathDay > ARCHIVE_DAYS) {
                archive.add(new Archive(r.personId, r.name, r.deathDay, r.deathCause));
                if (r.personRef >= 0) linked.remove(r.personRef);
                it.remove();
            }
        }
        for (Iterator<FieldLoot> it = fieldLoot.iterator(); it.hasNext(); ) {
            FieldLoot fl = it.next();
            if (fl.day >= s.day) continue; // упавшее сегодня не трогаем в тот же день
            Record m = marauderAt(s, fl.node);
            if (m == null) continue;
            Stock t = treasuryOf(s, m.faction);
            if (t == null && fl.money > 0) continue; // деньгам некуда лечь — куча остаётся
            // А52: перевод внутренний — и кучи, и личные наборы в totals(), сумма не меняется.
            // Назначение вещей как в А51 (личный набор мародёра): перенаправление в склад фракции
            // меняет поведение и относится к А54 (жизненный цикл снаряжения).
            for (Good g : Good.ALL) m.goods[g.ordinal()] += fl.goods[g.ordinal()];
            if (t != null) t.money += fl.money;
            m.money += fl.money; // разметка кошелька внутри кассы (А51)
            it.remove(); // пустая куча исчезает
        }
    }

    /** Пополнение анонимными бойцами-счётчиками (People.join, People.reinforcements). */
    void birthAnonymous(Simulation s, Faction f, int n) {
        for (int i = 0; i < n; i++) {
            Record r = new Record(nextId++, f.id, null, Person.Role.MEMBER, State.NODE, f.baseNode, s.day);
            String nick = People.NICK[rnd(s).nextInt(People.NICK.length)];
            r.name = People.FIRST[rnd(s).nextInt(People.FIRST.length)] + " «" + nick + "» "
                    + People.LAST[rnd(s).nextInt(People.LAST.length)];
            r.nickname = nick;
            fundKit(s, r, f.id); // А51: реально новый человек получает набор со склада
            records.add(r);
            bookArrived(s);
        }
    }

    /** Уход из фракции (дезертирство, отток в People): n анонимных записей пропадают без вести. Реальный уход. */
    void leftFaction(Simulation s, int faction, int n) {
        for (int k = 0; k < n; k++) {
            Record best = null;
            for (Record r : records) {
                if (r.personRef >= 0 || !r.alive() || r.faction != faction) continue;
                if (best == null || r.personId > best.personId) best = r;
            }
            if (best == null) break;
            best.state = State.MISSING;
            bookLeft(s);
        }
    }

    /**
     * А48: реальная гибель рядовых (сигнал {@link Faction#killMembers(Simulation, int, String)}):
     * n анонимных записей фракции мертвы с днём и причиной. Реальная гибель, не сверка:
     * exitBySync=false, личный набор (А51) — кучей «на поле», склад не трогается. Если анонимных записей
     * меньше n (ростер ещё не свёрён), помечаются все доступные; остаток выравнивает сверка.
     */
    void deathAnonymous(Simulation s, Faction f, int n, String cause) {
        for (int k = 0; k < n; k++) {
            Record best = null;
            for (Record r : records) {
                if (r.personRef >= 0 || !r.alive() || r.faction != f.id) continue;
                if (best == null || r.personId > best.personId) best = r;
            }
            if (best == null) break;
            best.state = State.DEAD;
            best.exitBySync = false;
            best.deathDay = s.day;
            best.deathCause = cause;
            bookDied(s);
            inherit(s, best);
        }
    }

    // ------------------------------------------------------------------ ежедневная сверка

    /**
     * Сверка реестра со счётчиками (конец дня, после Simulation.syncGroups): записи сводятся
     * с намерением счётчиков за день, затем А53 — Group.members и Faction.members перечитываются
     * от живых записей (реестр — источник, счётчики производные). Детерминированно, без случайности симуляции.
     */
    public void sync(Simulation s) {
        rnd(s);
        Map<Integer, Person> rosterById = new HashMap<>();
        for (Person p : s.people.roster) rosterById.put(p.id, p);

        // 1. именные: живая запись на каждого Person ростера; группа сбрасывается для переназначения
        for (Person p : s.people.roster) {
            Record r = linked.get(p.id);
            if (r == null || r.state == State.DEAD) {
                r = new Record(nextId++, p.faction, null, p.role, State.NODE, baseOf(s, p.faction), s.day);
                r.personRef = p.id;
                seedMoney(s, r, p); // К13: перестроение после загрузки — те же деньги (seed, id, joined)
                fundKit(s, r, p.faction); // А51: новая запись = прибытие (после v29-загрузки записи восстановлены, хук не вызывается)
                records.add(r);
                linked.put(p.id, r);
                bookArrived(s);
            } else if (r.state == State.MISSING) {
                bookArrived(s); // пропавший именной вернулся в население
            }
            r.exitBySync = false;
            r.faction = p.faction;
            r.role = p.role;
            r.name = p.name;
            r.nickname = nickOf(p.name);
            r.group = null;
            r.state = p.injury > 0 ? State.WOUNDED : State.NODE;
        }
        // 2. именные записи, чьи Person покинули ростер → мёртв (страховка к хуку personDied).
        // Это выравнивание счётчиков (синтетическая гибель), не реальная смерть из People.personDied.
        for (Record r : records) {
            if (r.personRef >= 0 && r.alive() && !rosterById.containsKey(r.personRef)) {
                r.state = State.DEAD;
                r.exitBySync = true;
                bookDied(s);
            }
        }

        // 3. распределение именных по группам фракции: вместимость = Group.members
        for (Faction f : s.factions) {
            int n = f.groups.size();
            if (n == 0) continue;
            int[] rem = new int[n];
            for (int i = 0; i < n; i++) rem[i] = f.groups.get(i).members;
            HashSet<Integer> placed = new HashSet<>();
            // лидеры групп — в свою группу, если есть место
            for (int i = 0; i < n; i++) {
                Person l = f.groups.get(i).leader;
                if (l == null) continue;
                Record r = linked.get(l.id);
                if (r == null || !r.alive() || rem[i] <= 0) continue;
                place(r, f.groups.get(i));
                rem[i]--;
                placed.add(l.id);
            }
            // прочие именные — по группам с остатком вместимости; излишек (раскол) — пропал
            for (Person p : s.people.of(f.id)) {
                if (placed.contains(p.id)) continue;
                Record r = linked.get(p.id);
                if (r == null || !r.alive()) continue;
                int gi = -1;
                for (int i = 0; i < n; i++) if (rem[i] > 0) { gi = i; break; }
                if (gi >= 0) {
                    place(r, f.groups.get(gi));
                    rem[gi]--;
                } else {
                    r.state = State.MISSING;
                    r.group = null;
                    r.exitBySync = true;
                    bookLeft(s);
                }
            }
        }
        // вольные сталкеры: группа без фракции, хаб — деревня новичков
        Group free = freeGroup(s);
        if (free != null) {
            for (Person p : s.people.freeStalkers()) {
                Record r = linked.get(p.id);
                if (r != null && r.alive()) {
                    r.faction = Person.NONE;
                    r.group = free.id;
                    r.node = free.baseNode;
                }
            }
        }

        // 4. анонимные записи: раздать нераспределённые и добить до Group.members
        Map<String, List<Record>> anonByGroup = new HashMap<>();
        List<Record> unassigned = new ArrayList<>();
        Map<String, Integer> namedInGroup = new HashMap<>();
        for (Record r : records) {
            if (!r.alive()) continue;
            if (r.personRef >= 0) {
                if (r.group != null) namedInGroup.merge(r.group, 1, Integer::sum);
                continue;
            }
            if (r.group == null) unassigned.add(r);
            else anonByGroup.computeIfAbsent(r.group, k -> new ArrayList<>()).add(r);
        }
        for (Faction f : s.factions) {
            for (Group g : f.groups) {
                int need = g.members - namedInGroup.getOrDefault(g.id, 0);
                List<Record> anon = anonByGroup.computeIfAbsent(g.id, k -> new ArrayList<>());
                while (anon.size() < need && !unassigned.isEmpty()) {
                    Record r = unassigned.remove(unassigned.size() - 1);
                    r.faction = f.id;
                    r.group = g.id;
                    r.node = g.baseNode;
                    anon.add(r);
                }
                while (anon.size() < need) {
                    Record r = new Record(nextId++, f.id, g.id, Person.Role.MEMBER, State.NODE, g.baseNode, s.day);
                    String nick = People.NICK[nameRnd.nextInt(People.NICK.length)];
                    r.name = People.FIRST[nameRnd.nextInt(People.FIRST.length)] + " «" + nick + "» "
                            + People.LAST[nameRnd.nextInt(People.LAST.length)];
                    r.nickname = nick;
                    // А51: фондирование начального состава — разово при первом построении реестра;
                    // учётная добивка под счётчики набор не выдаёт и трофеев не даёт
                    if (!bookStarted) fundKit(s, r, f.id);
                    records.add(r);
                    anon.add(r);
                    bookArrived(s);
                }
                if (anon.size() > need) {
                    anon.sort((a, b) -> Long.compare(b.personId, a.personId));
                    while (anon.size() > need) {
                        Record r = anon.remove(0);
                        r.state = State.DEAD;
                        r.exitBySync = true;
                        bookDied(s);
                    }
                }
            }
        }
        // нераспределённые анонимные, которым не хватило места → мёртв (излишек популяции)
        for (Record r : unassigned) {
            r.state = State.DEAD;
            r.exitBySync = true;
            bookDied(s);
        }

        // А53: счётчики — от живых записей реестра. Сверка выше свела записи с намерением
        // счётчиков за день; итог перечитывается от реестра, расхождение ловит audit().
        for (Faction f : s.factions) {
            for (Group g : f.groups) g.members = aliveOf(g.id);
            f.members = aliveOfFaction(f.id);
            f.wounded = Math.min(f.wounded, f.members);
        }
        if (free != null) free.members = aliveOf(free.id);

        // Э6-01-К3: книга населения. Зомбировано — отдельный счёт (люди в пути без записей).
        // Начальное фиксируется один раз на первой сверке (реестр теневой, создаётся в первый день);
        // далее каждый переход рождения/гибели/ухода уже учтён хуками и шагами выше.
        s.ledger.populationZombified = s.people.zombified;
        if (!bookStarted) {
            s.ledger.populationInitial = aliveTotal();
            bookStarted = true;
        }
        maintenance(s); // К13: архив мёртвых записей и мародёры на поле
    }

    /** Сверка для теста/оператора: пустая строка — расхождений нет. */
    public String audit(Simulation s) {
        StringBuilder sb = new StringBuilder();
        for (Faction f : s.factions) {
            if (aliveOfFaction(f.id) != f.members) {
                sb.append("фракция «").append(f.name).append("»: записей ").append(aliveOfFaction(f.id))
                        .append(", members ").append(f.members).append('\n');
            }
            for (Group g : f.groups) {
                int a = aliveOf(g.id);
                if (a != g.members) {
                    sb.append("группа «").append(g.name).append("»: записей ").append(a)
                            .append(", members ").append(g.members).append('\n');
                }
            }
        }
        Group free = freeGroup(s);
        if (free != null && aliveOf(free.id) != free.members) {
            sb.append("вольные сталкеры: записей ").append(aliveOf(free.id)).append(", members ").append(free.members).append('\n');
        }
        HashSet<Long> ids = new HashSet<>();
        for (Record r : records) {
            if (!ids.add(r.personId)) sb.append("дубль PersonId ").append(r.personId).append('\n');
            if (r.state == null) sb.append("запись ").append(r.personId).append(" без состояния\n");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ сохранение (А49, v29)

    /**
     * А49 (v29): секция-хвост сохранения — записи реестра с трофеями, книга населения, кучи на поле
     * и архив. Пишется после существующих секций; середина потока не меняется.
     */
    void write(Simulation s, DataOutputStream out) throws IOException {
        out.writeLong(nextId);
        out.writeBoolean(bookStarted);
        // состояние генератора имён: продолжение после загрузки не расходится с непрерывным прогоном
        ByteArrayOutputStream rb = new ByteArrayOutputStream();
        ObjectOutputStream ro = new ObjectOutputStream(rb);
        ro.writeObject(rnd(s));
        ro.flush();
        byte[] rndState = rb.toByteArray();
        out.writeInt(rndState.length);
        out.write(rndState);
        out.writeInt(records.size());
        for (Record r : records) {
            out.writeLong(r.personId);
            writeStr(out, r.name);
            writeStr(out, r.nickname);
            out.writeInt(r.faction);
            writeStr(out, r.group);
            out.writeInt(r.role.ordinal());
            out.writeInt(r.state.ordinal());
            out.writeInt(r.node);
            out.writeInt(r.sector);
            out.writeInt(r.bornDay);
            out.writeInt(r.personRef);
            out.writeBoolean(r.exitBySync);
            for (long v : r.goods) out.writeLong(v);
            out.writeLong(r.money);
            out.writeInt(r.deathDay);
            writeStr(out, r.deathCause);
        }
        s.ledger.writePopulation(out);
        out.writeInt(fieldLoot.size());
        for (FieldLoot fl : fieldLoot) {
            out.writeInt(fl.node);
            for (long v : fl.goods) out.writeLong(v);
            out.writeLong(fl.money);
            out.writeInt(fl.day);
            out.writeLong(fl.personId);
        }
        out.writeInt(archive.size());
        for (Archive ar : archive) {
            out.writeLong(ar.personId);
            writeStr(out, ar.name);
            out.writeInt(ar.day);
            writeStr(out, ar.cause);
        }
    }

    /** А49 (v29): чтение секции реестра; связи с ростером восстанавливаются по personRef. */
    void read(Simulation s, DataInputStream in) throws IOException {
        nextId = in.readLong();
        bookStarted = in.readBoolean();
        byte[] rndState = new byte[in.readInt()];
        in.readFully(rndState);
        try {
            nameRnd = (Random) new ObjectInputStream(new ByteArrayInputStream(rndState)).readObject();
        } catch (ClassNotFoundException e) {
            throw new IOException(e);
        }
        records.clear();
        linked.clear();
        int n = in.readInt();
        for (int i = 0; i < n; i++) {
            long personId = in.readLong();
            String name = readStr(in);
            String nickname = readStr(in);
            int faction = in.readInt();
            String group = readStr(in);
            Person.Role role = Person.Role.values()[in.readInt()];
            State state = State.values()[in.readInt()];
            int node = in.readInt();
            int sector = in.readInt();
            int bornDay = in.readInt();
            Record r = new Record(personId, faction, group, role, state, node, bornDay);
            r.name = name;
            r.nickname = nickname;
            r.sector = sector;
            r.personRef = in.readInt();
            r.exitBySync = in.readBoolean();
            for (int k = 0; k < r.goods.length; k++) r.goods[k] = in.readLong();
            r.money = in.readLong();
            r.deathDay = in.readInt();
            r.deathCause = readStr(in);
            records.add(r);
            if (r.personRef >= 0) linked.put(r.personRef, r);
        }
        s.ledger.readPopulation(in);
        fieldLoot.clear();
        int fn = in.readInt();
        for (int i = 0; i < fn; i++) {
            int node = in.readInt();
            long[] goods = new long[Good.ALL.length];
            for (int k = 0; k < goods.length; k++) goods[k] = in.readLong();
            long money = in.readLong();
            int day = in.readInt();
            long personId = in.readLong();
            fieldLoot.add(new FieldLoot(node, goods, money, day, personId));
        }
        archive.clear();
        int an = in.readInt();
        for (int i = 0; i < an; i++) {
            long personId = in.readLong();
            String name = readStr(in);
            int day = in.readInt();
            String cause = readStr(in);
            archive.add(new Archive(personId, name, day, cause));
        }
    }

    private static void writeStr(DataOutputStream out, String v) throws IOException {
        out.writeBoolean(v != null);
        if (v != null) out.writeUTF(v);
    }

    private static String readStr(DataInputStream in) throws IOException {
        return in.readBoolean() ? in.readUTF() : null;
    }

    // ------------------------------------------------------------------ внутреннее

    private Random rnd(Simulation s) {
        if (nameRnd == null) nameRnd = new Random(s.seed * 1_000_003L + 17);
        return nameRnd;
    }

    private static void place(Record r, Group g) {
        r.faction = g.faction;
        r.group = g.id;
        r.node = g.baseNode;
    }

    private static Group freeGroup(Simulation s) {
        for (Group g : s.groups) if (g.isFree()) return g;
        return null;
    }

    private static int baseOf(Simulation s, int faction) {
        if (faction >= 0 && faction < s.factions.size()) return s.factions.get(faction).baseNode;
        Group free = freeGroup(s);
        return free != null ? free.baseNode : 0;
    }

    private static String nickOf(String name) {
        int a = name.indexOf('«'), b = name.indexOf('»');
        return a >= 0 && b > a ? name.substring(a + 1, b) : "";
    }
}
