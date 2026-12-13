package ru.stalkerzone.sim;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Э2-23: нейтральная база — третий вид базы (docs/spec/neutral-bases.md). Принадлежит поселению,
 * не группировке: узел ничей для фракций ({@code Node.owner < 0}), владелец-поселение — эта запись.
 * В войне группировок не участвует: {@link Simulation#noCapture} исключает её из целей захвата,
 * владельца она не меняет. Опустевшая база восстанавливается притоком вольных (Э6-02), не захватом.
 *
 * <p>Закон базы: оружие опущено, не стрелять, не грабить. Нарушитель изгоняется ({@link #violateLaw}),
 * повторно — враг всей базы (огонь на месте). Население считается отдельно от гарнизонов группировок
 * ({@link NodePopulation#neutral}): постоянные жители, дежурные из вольных по очереди и постояльцы.
 *
 * <p>Касса физична: доходы (ночлег, хранение, лечение, ремонт, доля с торговли Сидоровича, заказы)
 * и расходы (привозная еда и вода через Южный блокпост с пошлиной военным, патроны, медикаменты,
 * плата дежурным едой и ночлегом) — переводы через {@link Stock#moveMoney}/{@link Stock#move} и границы
 * {@link Ledger} (imported/destroyed/moneyBurned). Деньги постояльцев — отдельный кошель {@link #purse},
 * он тоже входит в {@link Simulation#audit()}. Без еды постояльцы уходят, дежурных меньше.
 *
 * <p>Демография и пул вольных сталкеров — Э6-02 (вне объёма): пока пул пуст, дежурные и постояльцы
 * считаются данными поселения; {@link People#freeDutyPool()} — источник дежурных, когда пул наполнится.
 * Набег мутантов на базу — Э2-22; здесь гарантируется лишь неизменность владельца.
 */
public final class NeutralBase {
    /** Постоянные жители: старший, торговец (Сидорович), медик, техник, повар. */
    public static final int RESIDENTS = 5;
    /** Дежурные: вольные по очереди, за ночлег и еду. */
    public static final int GUARDS_MIN = 2, GUARDS_MAX = 4;
    /** Лимит ночлега (постояльцы): ≈ 15–20 по спеке. */
    public static final int LODGING_CAP = 18;

    /** Сектора базы как данные симуляции (постройки в мире — zonemap/build, вне объёма D4). */
    public static final String[] SECTORS = {
            "торговля (бункер Сидоровича)", "ночлег (дома)", "костёр (байки, гитара, слухи)",
            "медпункт", "мастерская (техник)", "кухня", "склад хранения (ячейки)",
            "доска заказов", "оборона (вышка, ворота)"
    };

    // --- экономика (переводы и границы Ledger) ---
    /** Плата за ночь с постояльца. */
    public static final long LODGING_FEE = 240;
    /** Плата за хранение вещей (ячейка склада). */
    public static final long STORAGE_FEE = 96;
    /** Плата за лечение у медика. */
    public static final long HEALING_FEE = 320;
    /** Плата за ремонт у техника. */
    public static final long REPAIR_FEE = 400;
    /** Плата дежурным и добровольцам за заказы с доски (возврат денег гостям). */
    public static final long ORDERS_PAY = 640;
    /** Доля кассы базы с оборота торговца Сидоровича (недельный перевод из его кассы). */
    public static final double TRADE_SHARE = 0.10;
    /** Караван с Большой земли: еды за раз, стоимость (сжигается), пошлина военным (перевод), период дней. */
    public static final int CARAVAN_FOOD = 40;
    public static final long CARAVAN_COST = 4800, CARAVAN_TOLL = 960;
    public static final int CARAVAN_PERIOD = 5;
    /** Смена дежурных (вольные по очереди). */
    public static final int GUARD_ROTATION_DAYS = 4;
    /** Постоялец живёт несколько дней и уходит. */
    public static final int LODGER_STAY_MIN = 2, LODGER_STAY_MAX = 5;
    /** Приток проходящих вольных в день (когда есть еда и место). */
    public static final double ARRIVALS_PER_DAY = 1.5;

    public final int node;
    public final String name;
    /** Узел торговца Сидоровича (бункер): отсюда доля с торговли и закупка патронов/медикаментов. */
    public int traderNode;
    /** Касса и склад базы: деньги, привозная еда, патроны, медикаменты. */
    public final Stock stock = new Stock();
    /** Кошель постояльцев: деньги, которые гости платят за ночлег и услуги (входит в audit). */
    public final Stock purse = new Stock();
    /** Дежурные (2–4 normally; без еды меньше). */
    public int guards = GUARDS_MIN + 1;
    public final List<Lodger> lodgers = new ArrayList<>();
    /** Торговец Сидорович бессмертен, как все торговцы. */
    public final String traderName = "Сидорович";
    public final boolean traderImmortal = true;

    private final Set<Integer> expelled = new HashSet<>();
    private final Set<Integer> hostile = new HashSet<>();
    private int nextGuestId = 1;
    private int rotationDay;

    // --- счётчики кассы (статистика, сохраняется) ---
    public long lodgingIncome, storageIncome, healingIncome, repairIncome, tradeShare, ordersIncome;
    public long foodImported, tollPaid, foodEaten, ammoBought, medsBought;

    /** Постоялец: имя, остаток дней проживания. */
    public static final class Lodger {
        public final int id;
        public String name;
        public int days;
        public Lodger(int id, String name, int days) { this.id = id; this.name = name; this.days = days; }
    }

    public NeutralBase(int node, String name) { this.node = node; this.name = name; }

    public int residents() { return RESIDENTS; }
    /** Население базы: жители + дежурные + постояльцы (отдельно от гарнизонов NodePopulation.number). */
    public int population() { return residents() + guards + lodgers.size(); }
    public String[] sectors() { return SECTORS.clone(); }

    /** Принять постояльца (гость под законом базы). Возвращает id или −1, если ночлег заполнен. */
    public int admit(String name) {
        if (lodgers.size() >= LODGING_CAP) return -1;
        int id = nextGuestId++;
        lodgers.add(new Lodger(id, name, LODGER_STAY_MAX));
        return id;
    }

    /**
     * Нарушение закона базы (стрельба, грабёж). Первое — изгнание; повторное — враг всей базы
     * (огонь на месте). Возвращает true, если нарушение засчитано (гость не был уже врагом).
     */
    public boolean violateLaw(int id) {
        if (hostile.contains(id)) return false;
        if (expelled.contains(id)) {
            hostile.add(id);
            return true;
        }
        expelled.add(id);
        lodgers.removeIf(l -> l.id == id);
        return true;
    }

    public boolean isExpelled(int id) { return expelled.contains(id); }
    public boolean isHostile(int id) { return hostile.contains(id); }

    /**
     * День базы: смена дежурных, постояльцы, касса, еда. Вызывается из Simulation.step().
     * Своя случайность (как seedLairs), чтобы не сдвигать общий поток симуляции: поведение
     * фракций, караванов и войн от появления нейтральной базы не меняется.
     */
    public void daily(Simulation s) {
        Random r = new Random(s.seed * 1_000_003L + s.day * 31L + node);
        boolean fed = stock.get(Good.FOOD) > 0;

        // дежурные: сытые — 2–4 по очереди; без еды редеют
        rotationDay++;
        if (fed) {
            if (rotationDay % GUARD_ROTATION_DAYS == 0) {
                guards = GUARDS_MIN + r.nextInt(GUARDS_MAX - GUARDS_MIN + 1);
                // дежурные из вольных: когда пул наполнится (Э6-02), имена берутся из People.freeDutyPool()
            }
        } else {
            guards = Math.max(0, guards - 1);
        }

        // постояльцы: срок вышел — уходят; без еды уходят быстрее, притока нет
        for (java.util.Iterator<Lodger> it = lodgers.iterator(); it.hasNext(); ) {
            Lodger l = it.next();
            l.days -= fed ? 1 : 2;
            if (l.days <= 0) it.remove();
        }
        if (fed) {
            int arrive = s.randomRoundPublic(ARRIVALS_PER_DAY);
            for (int i = 0; i < arrive && lodgers.size() < LODGING_CAP; i++) {
                int id = nextGuestId++;
                lodgers.add(new Lodger(id, "Проходящий вольный", LODGER_STAY_MIN + r.nextInt(LODGER_STAY_MAX - LODGER_STAY_MIN + 1)));
            }
        } else if (!lodgers.isEmpty()) {
            lodgers.remove(0); // голод: постояльцы покидают базу
        }

        // --- доходы: услуги гостям (кошель -> касса, переводы) ---
        long lodging = Stock.moveMoney(purse, stock, LODGING_FEE * lodgers.size());
        lodgingIncome += lodging;
        long storage = Stock.moveMoney(purse, stock, STORAGE_FEE * lodgers.size());
        storageIncome += storage;
        long healing = Stock.moveMoney(purse, stock, HEALING_FEE);
        healingIncome += healing;
        long repair = Stock.moveMoney(purse, stock, REPAIR_FEE);
        repairIncome += repair;

        // --- доля с торговли Сидоровича (недельный перевод из кассы бункера) ---
        if (s.day % 7 == 0 && traderNode >= 0 && traderNode < s.nodes.size()) {
            Stock mk = s.nodes.get(traderNode).market;
            long share = Stock.moveMoney(mk, stock, Math.round(mk.money * TRADE_SHARE));
            tradeShare += share;
        }

        // --- плата за заказы и дежурным (касса -> кошель, возврат денег гостям) ---
        long pay = Stock.moveMoney(stock, purse, ORDERS_PAY + Math.round((lodging + storage) * 0.5));
        ordersIncome += pay;

        // --- привозная еда: караван через Южный блокпост, пошлина военным ---
        if (s.day % CARAVAN_PERIOD == 0 && stock.money >= CARAVAN_COST + CARAVAN_TOLL) {
            stock.money -= CARAVAN_COST;
            s.ledger.moneyBurned += CARAVAN_COST;
            stock.add(Good.FOOD, CARAVAN_FOOD);
            s.ledger.imported[Good.FOOD.ordinal()] += CARAVAN_FOOD;
            foodImported += CARAVAN_FOOD;
            Faction mil = s.military();
            if (mil != null) {
                long toll = Stock.moveMoney(stock, mil.stock, CARAVAN_TOLL);
                tollPaid += toll;
            }
        }

        // --- патроны и медикаменты: закупка у Сидоровича (перевод денег и товара) ---
        if (traderNode >= 0 && traderNode < s.nodes.size()) {
            Stock mk = s.nodes.get(traderNode).market;
            if (stock.get(Good.AMMO) < 30 && mk.get(Good.AMMO) > 0) {
                int q = Math.min(10, mk.get(Good.AMMO));
                long price = q * 80L;
                if (stock.money >= price) {
                    Stock.move(mk, stock, Good.AMMO, q);
                    Stock.moveMoney(stock, mk, price);
                    ammoBought += q;
                }
            }
            if (stock.get(Good.MEDS) < 10 && mk.get(Good.MEDS) > 0) {
                int q = Math.min(5, mk.get(Good.MEDS));
                long price = q * 160L;
                if (stock.money >= price) {
                    Stock.move(mk, stock, Good.MEDS, q);
                    Stock.moveMoney(stock, mk, price);
                    medsBought += q;
                }
            }
        }

        // --- питание: жители, дежурные и постояльцы едят привозную еду (уничтожается) ---
        int need = residents() + guards + lodgers.size();
        int eaten = stock.take(Good.FOOD, need);
        s.ledger.destroyed[Good.FOOD.ordinal()] += eaten;
        foodEaten += eaten;
    }

    // ------------------------------------------------------------------ сохранение (v28)

    public void write(DataOutputStream out) throws IOException {
        out.writeInt(node);
        out.writeInt(traderNode);
        stock.write(out);
        purse.write(out);
        out.writeInt(guards);
        out.writeInt(nextGuestId);
        out.writeInt(rotationDay);
        out.writeInt(lodgers.size());
        for (Lodger l : lodgers) { out.writeInt(l.id); out.writeUTF(l.name); out.writeInt(l.days); }
        out.writeInt(expelled.size());
        for (int id : expelled) out.writeInt(id);
        out.writeInt(hostile.size());
        for (int id : hostile) out.writeInt(id);
        out.writeLong(lodgingIncome);
        out.writeLong(storageIncome);
        out.writeLong(healingIncome);
        out.writeLong(repairIncome);
        out.writeLong(tradeShare);
        out.writeLong(ordersIncome);
        out.writeLong(foodImported);
        out.writeLong(tollPaid);
        out.writeLong(foodEaten);
        out.writeLong(ammoBought);
        out.writeLong(medsBought);
    }

    public void read(DataInputStream in) throws IOException {
        // node и traderNode приходят из сценария; здесь читаем сохранённые значения для сверки
        in.readInt();
        traderNode = in.readInt();
        stock.read(in);
        purse.read(in);
        guards = in.readInt();
        nextGuestId = in.readInt();
        rotationDay = in.readInt();
        lodgers.clear();
        int ln = in.readInt();
        for (int i = 0; i < ln; i++) lodgers.add(new Lodger(in.readInt(), in.readUTF(), in.readInt()));
        expelled.clear();
        int en = in.readInt();
        for (int i = 0; i < en; i++) expelled.add(in.readInt());
        hostile.clear();
        int hn = in.readInt();
        for (int i = 0; i < hn; i++) hostile.add(in.readInt());
        lodgingIncome = in.readLong();
        storageIncome = in.readLong();
        healingIncome = in.readLong();
        repairIncome = in.readLong();
        tradeShare = in.readLong();
        ordersIncome = in.readLong();
        foodImported = in.readLong();
        tollPaid = in.readLong();
        foodEaten = in.readLong();
        ammoBought = in.readLong();
        medsBought = in.readLong();
    }
}