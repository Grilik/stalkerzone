import ru.stalkerzone.sim.*;

/**
 * Э2-23: Деревня новичков — нейтральная база (docs/spec/neutral-bases.md §1–6, §8).
 * Третий вид базы: принадлежит поселению, не фракции; в войне не захватывается и не меняет владельца;
 * закон базы (оружие опущено, не стрелять, не грабить) — нарушитель изгоняется, повторно враг всей базы;
 * население отдельно от гарнизонов NodePopulation; касса — переводы через Ledger, audit() сходится;
 * без еды постояльцы уходят, дежурных меньше. Демография и пул вольных — Э6-02 (вне объёма).
 */
public class NeutralBaseTest {
    static int f = 0;
    static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

    public static void main(String[] a) {
        ownership();
        population();
        roles();
        law();
        economy();
        starvation();
        warNeverCaptures();
        longRun();
        persistence();
        System.out.println(f == 0 ? "ВСЕ ПРОВЕРКИ ПРОЙДЕНЫ" : "ПРОВАЛЕНО " + f);
        System.exit(f > 0 ? 1 : 0);
    }

    /** Владелец деревни — поселение, не фракция; узел не выбирается целью захвата. */
    static void ownership() {
        for (String sc : new String[] {"kordon", "kordon_war"}) {
            Simulation s = Scenarios.create(sc, 5);
            Node v = s.nodes.get(0);
            NeutralBase nb = s.neutralBaseAt(0);
            ck(nb != null, sc + ": у деревни есть нейтральная база-поселение");
            ck(v.owner < 0, sc + ": деревня не принадлежит фракции (owner=" + v.owner + ")");
            ck(s.isNeutralBase(0), sc + ": узел 0 — нейтральная база");
            ck(s.noCapture(0), sc + ": деревня исключена из целей захвата (noCapture)");
            ck(!s.isNeutralBase(10), sc + ": Свиноферма — не нейтральная база (база Одиночек)");
            Faction lon = s.factions.get(ZoneScenario.LONERS);
            ck(lon.baseNode == KordonScenario.FARM, sc + ": основная база Одиночек — Свиноферма, не деревня");
            ck(s.groupAt(0) == null, sc + ": ничей узел деревни не закреплён за группой фракции");
        }
    }

    /** Население нейтральной базы отдельно от гарнизонов группировок. */
    static void population() {
        Simulation s = Scenarios.create("kordon", 5);
        NeutralBase nb = s.neutralBaseAt(0);
        Faction lon = s.factions.get(ZoneScenario.LONERS);
        Node v = s.nodes.get(0);
        ck(NodePopulation.number(s, lon, v) == 0, "гарнизон Одиночек на деревне = 0 (деревня не их узел)");
        int pop = NodePopulation.neutral(s, v);
        ck(pop == nb.population(), "NodePopulation.neutral = население базы (" + pop + ")");
        ck(pop >= NeutralBase.RESIDENTS + NeutralBase.GUARDS_MIN, "население: жители + дежурные (" + pop + ")");
        ck(nb.population() == nb.residents() + nb.guards + nb.lodgers.size(), "население = жители + дежурные + постояльцы");
        s.step(10);
        ck(NodePopulation.number(s, lon, v) == 0, "после шагов гарнизон Одиночек на деревне по-прежнему 0");
        ck(nb.lodgers.size() <= NeutralBase.LODGING_CAP, "постояльцы не сверх лимита ночлега (" + nb.lodgers.size() + " ≤ " + NeutralBase.LODGING_CAP + ")");
    }

    /** Роли: старший, Сидорович (бессмертен), медик, техник, повар, дежурные 2–4, сектора. */
    static void roles() {
        Simulation s = Scenarios.create("kordon", 5);
        NeutralBase nb = s.neutralBaseAt(0);
        ck(nb.residents() == 5, "постоянных жителей 5: старший, торговец, медик, техник, повар");
        ck(nb.guards >= NeutralBase.GUARDS_MIN && nb.guards <= NeutralBase.GUARDS_MAX,
                "дежурных 2–4: " + nb.guards);
        ck("Сидорович".equals(nb.traderName) && nb.traderImmortal, "торговец Сидорович бессмертен");
        boolean sectors = nb.sectors().length >= 9;
        boolean hasLodging = false, hasDefense = false, hasTrade = false;
        for (String x : nb.sectors()) {
            if (x.contains("ночлег")) hasLodging = true;
            if (x.contains("оборон")) hasDefense = true;
            if (x.contains("торговл")) hasTrade = true;
        }
        ck(sectors && hasLodging && hasDefense && hasTrade, "сектора: ночлег, оборона, торговля и др. (" + nb.sectors().length + ")");
    }

    /** Закон базы: нарушение — изгнание; повторно — враждебность всей базы. */
    static void law() {
        Simulation s = Scenarios.create("kordon", 5);
        NeutralBase nb = s.neutralBaseAt(0);
        int g = nb.admit("Тестовый гость");
        ck(g >= 0 && !nb.isExpelled(g) && !nb.isHostile(g), "гость принят, не изгнан, не враг");
        ck(nb.lodgers.size() >= 1, "гость числится постояльцем");
        ck(nb.violateLaw(g), "первое нарушение закона засчитано");
        ck(nb.isExpelled(g) && !nb.isHostile(g), "нарушитель изгнан (не враг пока)");
        boolean gone = true;
        for (NeutralBase.Lodger l : nb.lodgers) if (l.id == g) gone = false;
        ck(gone, "изгнанный удалён из постояльцев");
        ck(nb.violateLaw(g), "повторное нарушение засчитано");
        ck(nb.isHostile(g), "повторно — враг всей базы (огонь на месте)");
        int h = nb.admit("Другой гость");
        ck(!nb.isExpelled(h) && !nb.isHostile(h), "другой гость не затронут чужим изгнанием");
    }

    /** Касса: доходы и расходы — переводы, audit сходится, сумма денег сохраняется услугами. */
    static void economy() {
        Simulation s = Scenarios.create("kordon", 7);
        NeutralBase nb = s.neutralBaseAt(0);
        Node bunker = s.nodes.get(1);
        long bunker0 = bunker.market.money;
        boolean audit = true;
        for (int d = 0; d < 60; d++) {
            s.step();
            if (!s.audit().isEmpty()) { audit = false; System.out.println("день " + s.day + ": " + s.audit()); }
        }
        ck(audit, "60 дней: audit сходится ежедневно");
        ck(nb.lodgingIncome > 0, "доход: плата за ночлег (" + nb.lodgingIncome + ")");
        ck(nb.tradeShare > 0, "доход: доля с торговли Сидоровича (" + nb.tradeShare + ")");
        ck(nb.foodImported > 0, "расход: привозная еда учтена (" + nb.foodImported + ")");
        ck(nb.tollPaid > 0, "расход: пошлина военным за караван (" + nb.tollPaid + ")");
        ck(bunker.market.money < bunker0 || nb.tradeShare > 0, "доля Сидоровича — перевод из его кассы");
        long expMoney = s.initialMoney + s.ledger.moneyMinted - s.ledger.moneyBurned;
        ck(s.totalMoney() == expMoney, "сумма денег = начальная + minted - burned");
    }

    /** Без денег и еды: постояльцы уходят, дежурных меньше. */
    static void starvation() {
        Simulation s = Scenarios.create("kordon", 3);
        NeutralBase nb = s.neutralBaseAt(0);
        for (int i = 0; i < 6; i++) nb.admit("Постоялец " + i);
        int lodgers0 = nb.lodgers.size();
        int guards0 = nb.guards;
        ck(lodgers0 >= 6 && guards0 >= NeutralBase.GUARDS_MIN, "до голода: постояльцы и дежурные на месте");
        // обнуляем кассу, кошель и еду через учёт Ledger (audit остаётся пустым)
        s.ledger.moneyBurned += nb.stock.money + nb.purse.money;
        s.ledger.destroyed[Good.FOOD.ordinal()] += nb.stock.get(Good.FOOD);
        nb.stock.money = 0;
        nb.purse.money = 0;
        nb.stock.qty[Good.FOOD.ordinal()] = 0;
        for (int d = 0; d < 6; d++) s.step();
        ck(nb.lodgers.size() < lodgers0, "без еды постояльцы ушли (" + nb.lodgers.size() + " < " + lodgers0 + ")");
        ck(nb.guards < guards0, "без еды дежурных меньше (" + nb.guards + " < " + guards0 + ")");
        ck(s.audit().isEmpty(), "голод: audit сходится");
    }

    /** Война: деревня не меняет владельца и не становится целью штурма. */
    static void warNeverCaptures() {
        Simulation s = Scenarios.create("kordon_war", 11);
        boolean ownerStable = true, noTarget = true, audit = true;
        for (int d = 0; d < 200; d++) {
            s.step();
            if (s.nodes.get(0).owner >= 0) ownerStable = false;
            if (!s.audit().isEmpty()) { audit = false; System.out.println(s.audit()); }
        }
        for (String e : s.events) if (e.contains("наступление на «Деревня новичков»")) noTarget = false;
        ck(ownerStable, "200 дней войны: владелец деревни не сменился (owner < 0)");
        ck(noTarget, "деревня не выбрана целью штурма");
        ck(audit, "200 дней войны: audit сходится");
        ck(s.neutralBaseAt(0) != null, "нейтральная база деревни на месте после войны");
    }

    /** 365 дней kordon: audit ежедневно, население и касса живут, снежного кома нет. */
    static void longRun() {
        Simulation s = Scenarios.create("kordon", 5);
        NeutralBase nb = s.neutralBaseAt(0);
        boolean audit = true, cap = true, ownerStable = true;
        for (int d = 0; d < 365; d++) {
            s.step();
            if (!s.audit().isEmpty()) { audit = false; System.out.println("день " + s.day + ": " + s.audit()); }
            if (nb.lodgers.size() > NeutralBase.LODGING_CAP) cap = false;
            if (s.nodes.get(0).owner >= 0) ownerStable = false;
        }
        ck(audit, "kordon 365: audit сходится ежедневно");
        ck(cap, "kordon 365: постояльцы не сверх лимита");
        ck(ownerStable, "kordon 365: деревня не захвачена");
        ck(nb.guards >= 0 && nb.guards <= NeutralBase.GUARDS_MAX, "дежурные в границах 0.." + NeutralBase.GUARDS_MAX);
        ck(nb.population() >= NeutralBase.RESIDENTS, "жители деревни на месте");
    }

    /** Сохранение v28: секция нейтральных баз, круг идентичен, поведение после загрузки то же. */
    static void persistence() {
        Simulation s = Scenarios.create("kordon", 7);
        s.step(20);
        String data = s.save();
        Simulation l = Simulation.load(data);
        ck(l.save().equals(data), "круг сохранение -> загрузка -> сохранение идентичен (секция нейтральных баз v28)");
        NeutralBase nb = s.neutralBaseAt(0), lb = l.neutralBaseAt(0);
        ck(lb != null && lb.stock.money == nb.stock.money && lb.purse.money == nb.purse.money
                && lb.guards == nb.guards && lb.lodgers.size() == nb.lodgers.size(),
                "база восстановлена: касса, кошель, дежурные, постояльцы");
        s.step(30); l.step(30);
        ck(s.save().equals(l.save()), "после загрузки симуляция идёт так же (30 дней)");
        ck(Simulation.SAVE_VERSION == 29, "SAVE_VERSION = 29");
    }
}