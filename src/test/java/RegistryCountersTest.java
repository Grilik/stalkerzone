import ru.stalkerzone.sim.*;
import java.util.HashMap;
import java.util.Map;

/**
 * А53: счётчики населения — от живых записей реестра. Faction.members и Group.members пересчитываются
 * от живых записей в конце ежедневной сверки (PersonRegistry.sync); расхождение ловится audit().
 * Каждый день 365-дневного прогона kordon и zone (сиды 1/7/42): счётчики равны живым записям,
 * сумма по группам равна численности фракции, книга населения и аудит симуляции сходятся.
 * Переход человека между группами живую сумму и книгу не меняет. Ушедший в сторону счётчик
 * фракции сверка возвращает к живым записям реестра. Балансовые пороги не меняются.
 */
public class RegistryCountersTest {
  static int f = 0;
  static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

  public static void main(String[] a) {
    for (long seed : new long[] {1, 7, 42}) run365("kordon", seed);
    for (long seed : new long[] {1, 7, 42}) run365("zone", seed);
    derivedFromRecords();
    transferKeepsSum();
    auditCatchesDrift();
    saveLoadCounters();
    System.out.println(f == 0 ? "Все проверки пройдены" : "ПРОВАЛОВ: " + f);
    System.exit(f > 0 ? 1 : 0);
  }

  /** Каждый день: счётчики = живые записи, сумма по группам = members фракции, книга и аудит сходятся. */
  static void run365(String scenario, long seed) {
    Simulation s = Scenarios.create(scenario, seed);
    PersonRegistry reg = s.people.registry;
    boolean ok = true;
    for (int d = 0; d < 365; d++) {
      s.step();
      String problem = countersMatch(s, reg);
      if (problem == null && !s.audit().isEmpty()) problem = "audit: " + s.audit();
      if (problem == null && !reg.audit(s).isEmpty()) problem = "реестр: " + reg.audit(s);
      if (problem != null) {
        ok = false;
        System.out.println("  " + scenario + " сид " + seed + " день " + s.day + ": " + problem);
        break;
      }
    }
    ck(ok, scenario + " сид " + seed + ": счётчики = живые записи, книга и аудит сходятся (365 дней)");
  }

  /** Счётчики против живых записей одним проходом; null — расхождений нет. */
  static String countersMatch(Simulation s, PersonRegistry reg) {
    Map<Integer, Integer> byFaction = new HashMap<>();
    Map<String, Integer> byGroup = new HashMap<>();
    for (PersonRegistry.Record r : reg.records) {
      if (!r.alive()) continue;
      byFaction.merge(r.faction, 1, Integer::sum);
      if (r.group != null) byGroup.merge(r.group, 1, Integer::sum);
    }
    for (Faction x : s.factions) {
      int alive = byFaction.getOrDefault(x.id, 0);
      if (x.members != alive) return "фракция «" + x.name + "»: members " + x.members + ", живых записей " + alive;
      int sum = 0;
      for (Group g : x.groups) {
        int ga = byGroup.getOrDefault(g.id, 0);
        if (g.members != ga) return "группа «" + g.name + "»: members " + g.members + ", живых записей " + ga;
        sum += g.members;
      }
      if (!x.groups.isEmpty() && sum != x.members)
        return "фракция «" + x.name + "»: сумма по группам " + sum + " != members " + x.members;
    }
    for (Group g : s.groups) {
      if (!g.isFree()) continue;
      int ga = byGroup.getOrDefault(g.id, 0);
      if (g.members != ga) return "вольные сталкеры: members " + g.members + ", живых записей " + ga;
    }
    return null;
  }

  /** А53: ушедший в сторону счётчик фракции сверка пересчитывает от живых записей реестра. */
  static void derivedFromRecords() {
    Simulation s = Scenarios.create("kordon", 5);
    s.step(30);
    PersonRegistry reg = s.people.registry;
    Faction x = null;
    for (Faction cand : s.factions)
      if (!cand.isService() && cand.members > 0 && !cand.groups.isEmpty()) { x = cand; break; }
    ck(x != null, "пересчёт: есть живая фракция с группами");
    if (x == null) return;
    int correct = x.members;
    int[] groupsBefore = new int[x.groups.size()];
    for (int i = 0; i < groupsBefore.length; i++) groupsBefore[i] = x.groups.get(i).members;
    long bookBefore = bookSum(s.ledger);
    x.members = correct + 7; // счётчик ушёл в сторону — реестр должен вернуть его к живым записям
    reg.sync(s);
    ck(x.members == correct, "счётчик фракции пересчитан от живых записей реестра (ожидали " + correct
        + ", после сверки " + x.members + ")");
    boolean groupsSame = true;
    for (int i = 0; i < groupsBefore.length; i++) if (x.groups.get(i).members != groupsBefore[i]) groupsSame = false;
    ck(groupsSame, "пересчёт не меняет численность групп (сверка идемпотентна)");
    ck(bookSum(s.ledger) == bookBefore, "пересчёт не двигает книгу населения");
    ck(reg.audit(s).isEmpty() && s.audit().isEmpty(), "после пересчёта аудит реестра и симуляции пуст");
  }

  /** Переход между группами: живая сумма, книга и сумма счётчиков не меняются. */
  static void transferKeepsSum() {
    Simulation s = Scenarios.create("kordon", 5);
    s.step(30);
    PersonRegistry reg = s.people.registry;
    Person mover = null; Group from = null, to = null;
    for (Faction x : s.factions) {
      if (x.groups.size() < 2) continue;
      Group g0 = x.groups.get(0), g1 = x.groups.get(1);
      if (g0.members <= 0 || g1.members <= 0) continue;
      for (Person p : s.people.of(x.id)) { mover = p; from = g0; to = g1; break; }
      if (mover != null) break;
    }
    ck(mover != null, "переход: найдена фракция с двумя группами и именным");
    if (mover == null) return;
    long aliveBefore = reg.aliveTotal();
    long bookBefore = bookSum(s.ledger);
    int countersBefore = totalCounters(s);
    ck(s.transferPerson(mover, from, to), "переход: transferPerson состоялся");
    reg.sync(s);
    ck(reg.aliveTotal() == aliveBefore, "переход: живая сумма не изменилась (" + aliveBefore + ")");
    ck(bookSum(s.ledger) == bookBefore, "переход: книга населения не изменилась");
    ck(totalCounters(s) == countersBefore, "переход: сумма счётчиков не изменилась (" + countersBefore + ")");
    ck(countersMatch(s, reg) == null && reg.audit(s).isEmpty() && s.audit().isEmpty(),
        "переход: счётчики = живые записи, аудит пуст");
  }

  /** Расхождение счётчика с живыми записями ловится audit() реестра. */
  static void auditCatchesDrift() {
    Simulation s = Scenarios.create("zone", 3);
    s.step(20);
    PersonRegistry reg = s.people.registry;
    Faction x = null;
    for (Faction cand : s.factions)
      if (!cand.isService() && cand.members > 0 && !cand.groups.isEmpty()) { x = cand; break; }
    ck(x != null, "расхождение: есть живая фракция с группами");
    if (x == null) return;
    int fm = x.members;
    x.members = fm + 3;
    ck(reg.audit(s).contains("фракция «" + x.name + "»"), "расхождение счётчика фракции ловится audit() реестра");
    x.members = fm;
    Group g = x.groups.get(0);
    int gm = g.members;
    g.members = gm + 2;
    ck(reg.audit(s).contains("группа «" + g.name + "»"), "расхождение счётчика группы ловится audit() реестра");
    g.members = gm;
    ck(reg.audit(s).isEmpty(), "после восстановления счётчиков аудит реестра пуст");
  }

  /** После загрузки счётчики равны живым записям восстановленного реестра. */
  static void saveLoadCounters() {
    Simulation s = Scenarios.create("zone", 7);
    s.step(40);
    Simulation t = Simulation.load(s.save());
    ck(countersMatch(t, t.people.registry) == null, "загрузка: счётчики равны живым записям реестра");
    ck(t.people.registry.audit(t).isEmpty() && t.audit().isEmpty(), "загрузка: аудит реестра и симуляции пуст");
  }

  static int totalCounters(Simulation s) {
    int n = 0;
    for (Faction x : s.factions) n += x.members;
    for (Group g : s.groups) if (g.isFree()) n += g.members;
    return n;
  }

  static long bookSum(Ledger l) {
    return l.populationInitial + l.populationArrived - l.populationLeft - l.populationDied;
  }
}