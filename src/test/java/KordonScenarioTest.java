import ru.stalkerzone.sim.*;

/** Проверки сценария «Кордон 1.0» (карточка 001). */
public class KordonScenarioTest {
    static int f = 0;

    static void ck(boolean ok, String m) {
        System.out.println((ok ? "OK   " : "FAIL ") + m);
        if (!ok) f++;
    }

    public static void main(String[] a) {
        nodes();
        gates();
        run();
        persistence();
        System.out.println(f == 0 ? "ВСЕ ПРОВЕРКИ ПРОЙДЕНЫ" : "ПРОВАЛЕНО " + f);
        System.exit(f > 0 ? 1 : 0);
    }

    static void nodes() {
        Simulation s = KordonWar.create(0);
        ck(s.scenario.equals(KordonWar.ID), "сценарий запомнен: " + s.scenario);
        ck(Scenarios.create(0).scenario.equals("kordon"), "сценарий по умолчанию — kordon");
        ck(s.nodes.size() >= 19, "не меньше 19 узлов Кордона (044: +3 узла «Малого Кордона»): " + s.nodes.size());

        String[] names = {"Деревня новичков", "Бункер Сидоровича", "Южный блокпост", "Выход: Большая земля",
                "Элеватор", "АТП", "Выход: Тёмная долина", "Туннель с электрами", "Разрушенный мост",
                "Дыра в заборе", "Свиноферма", "Дальний блокпост", "Выход: Свалка",
                "Холм за элеватором", "Поля у свинофермы", "Лес у дальнего блокпоста",
                "Овраг у АТП", "Луг у фермы", "Опушка у пути на Свалку"};
        NodeType[] types = {NodeType.BASE, NodeType.BASE, NodeType.BASE, NodeType.OUTPOST, NodeType.RUINS, NodeType.BASE,
                NodeType.OUTPOST, NodeType.ANOMALY, NodeType.BASE, NodeType.RUINS, NodeType.SETTLEMENT, NodeType.BASE, NodeType.OUTPOST,
                NodeType.RUINS, NodeType.RUINS, NodeType.RUINS, NodeType.RUINS, NodeType.RUINS, NodeType.RUINS};
        // Э2-23: деревня новичков (узел 0) — нейтральная база-поселение, не фракция (owner < 0)
        int[] owners = {-1, ZoneScenario.TRADERS, ZoneScenario.MILITARY, -1, -1, ZoneScenario.BANDITS, -1, -1,
                ZoneScenario.MILITARY, -1, ZoneScenario.LONERS, ZoneScenario.BANDITS, -1,
                -1, -1, -1, -1, -1, -1};
        int[] xs = {0, -4, 6, 8, 20, 33, 58, 13, 27, 43, 21, 23, 24, 24, 8, 26, 42, 35, 28};
        int[] zs = {0, -1, 22, 33, -22, -12, -8, -26, -30, -35, -42, -81, -84, -17, -36, -51, -21, -38, -76};
        boolean[] trader = {false, true, false, false, false, false, false, false, false, false, false, false, false,
                false, false, false, false, false, false};

        for (int i = 0; i < 19; i++) {
            Node n = s.nodes.get(i);
            boolean moved = i == 13 && n.name.equals("Лысый холм");   // 060: холм перенесён (место — LairMoveTest)
            ck(moved || n.name.equals(names[i]), "узел " + i + " имя: " + n.name);
            ck(n.type == types[i], "узел " + i + " тип: " + n.type);
            ck(n.owner == owners[i], "узел " + i + " владелец: " + n.owner);
            ck(moved || n.x == xs[i] && n.z == zs[i], "узел " + i + " координаты (" + n.x + "," + n.z + ")");
            ck(n.trader == trader[i], "узел " + i + " trader=" + trader[i]);
        }
        // v14: 5 стартовых логов по таблице
        ck(s.lairs.size() >= 5, "не меньше 5 стартовых логов (047: +Л3): " + s.lairs.size());
        ck(s.lairAt(13) != null && s.lairAt(13).kind == LairKind.DOGS, "холм за элеватором — DOGS");
        ck(s.lairAt(9) != null && s.lairAt(9).kind == LairKind.DOGS, "дыра в заборе — DOGS");
        ck(s.lairAt(14) != null && s.lairAt(14).kind == LairKind.FLESH, "поля у свинофермы — FLESH");
        ck(s.lairAt(15) != null && s.lairAt(15).kind == LairKind.FLESH, "лес у дальнего блокпоста — FLESH");
        ck(s.lairAt(7) == null || s.lairAt(7).kind == LairKind.RODENTS, "туннель с электрами — RODENTS или без логова (060)");
    }

    static void gates() {
        int[][] tunnel = {{0, 7}, {7, 10}};
        int[][] bridge = {{4, 8}, {8, 10}};
        int[][] hole = {{5, 9}, {9, 11}};

        Simulation none = KordonWar.create(0);
        close(none, tunnel);
        // 059: у туннеля заставы у входов (узлы 22, 23) — закрываем все дороги через туннель
        for (int o = 0; o < none.nodes.size(); o++) if (none.graph.edgeDays(7, o) > 0) none.graph.setClosed(7, o, true);
        none.graph.build();
        close(none, bridge);
        close(none, hole);
        ck(!none.graph.reachable(0, 10) && !none.graph.reachable(0, 11) && !none.graph.reachable(0, 12),
                "без трёх проходов юг и север не связаны");
        ck(none.graph.reachable(0, 6), "южная часть остаётся связной");
        ck(none.graph.reachable(10, 12), "северная часть остаётся связной");

        Simulation t = KordonWar.create(0);
        close(t, bridge);
        close(t, hole);
        ck(t.graph.reachable(0, 12), "через туннель юг и север связаны");
        Simulation b = KordonWar.create(0);
        close(b, tunnel);
        close(b, hole);
        ck(b.graph.reachable(0, 12), "через мост юг и север связаны");
        Simulation h = KordonWar.create(0);
        close(h, tunnel);
        close(h, bridge);
        ck(h.graph.reachable(0, 12), "через дыру юг и север связаны");

        Simulation all = KordonWar.create(0);
        boolean full = true;
        for (int i = 0; i < 19; i++)
            for (int j = 0; j < 19; j++)
                if (i != j && !all.graph.reachable(i, j)) full = false;
        ck(full, "все узлы достижимы без закрытых проходов");
    }

    static void close(Simulation s, int[][] edges) {
        for (int[] e : edges) s.graph.setClosed(e[0], e[1], true);
        s.graph.build();
    }

    static void run() {
        boolean auditOk = true;
        for (long seed : new long[] {1, 2, 3}) {
            Simulation s = KordonWar.create(seed);
            for (int d = 0; d < 10; d++) {
                s.step();
                String a = s.audit();
                if (!a.isEmpty()) {
                    auditOk = false;
                    System.out.println("FAIL аудит seed " + seed + " день " + s.day + ":\n" + a);
                    break;
                }
            }
            Faction lon = s.factions.get(ZoneScenario.LONERS);
            Faction ban = s.factions.get(ZoneScenario.BANDITS);
            Faction mil = s.factions.get(ZoneScenario.MILITARY);
            ck(lon.members >= 1 && ban.members >= 1 && mil.members >= 1, "у трёх группировок есть люди (seed " + seed + ")");
            ck(s.ownedCount(lon) >= 1 && s.ownedCount(ban) >= 1 && s.ownedCount(mil) >= 1, "у трёх группировок есть узлы (seed " + seed + ")");
            ck(!s.people.of(ZoneScenario.LONERS).isEmpty() && !s.people.of(ZoneScenario.BANDITS).isEmpty()
                    && !s.people.of(ZoneScenario.MILITARY).isEmpty(), "у трёх группировок есть именные (seed " + seed + ")");
            for (Faction x : s.factions) {
                if (x.id == ZoneScenario.LONERS || x.id == ZoneScenario.BANDITS || x.id == ZoneScenario.MILITARY || x.id == ZoneScenario.TRADERS) continue;
                ck(x.members == 0 && s.ownedCount(x) == 0 && s.people.of(x.id).isEmpty(), "фракция «" + x.name + "» без людей и узлов");
            }
        }
        ck(auditOk, "10 дней без расхождений аудита на трёх сидах");
    }

    static void persistence() {
        Simulation s1 = KordonWar.create(7);
        s1.step(5);
        Simulation s2 = Simulation.load(s1.save());
        ck(s2.scenario.equals(KordonWar.ID), "после загрузки сценарий kordon: " + s2.scenario);
        ck(s2.nodes.size() == s1.nodes.size(), "число узлов сохранилось: " + s2.nodes.size());
        ck(s2.save().equals(s1.save()), "повторное сохранение идентично");

        Simulation z1 = Scenarios.create("zone", 3);
        z1.step(3);
        Simulation z2 = Simulation.load(z1.save());
        ck(z2.scenario.equals("zone"), "сохранение zone грузится как zone: " + z2.scenario);
        ck(z2.nodes.size() == 29, "у zone 29 узлов: " + z2.nodes.size());
    }
}
