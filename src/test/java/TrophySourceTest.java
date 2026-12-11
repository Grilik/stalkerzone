import ru.stalkerzone.sim.*;

/**
 * А51: физический источник трофеев (предпосылки 1 и 6).
 *
 * 1. Деньги при покойном — не «воздух»: сумма либо изымается из кассы фракции переводом в момент
 *    гибели, либо учитывается как часть кассы пока человек жив и изымается один раз. Дубль
 *    «касса + кошель» недопустим.
 * 2. Трофеи рядовых имеют физический источник — склад фракции (как у именных в К13, через
 *    {@code exported}), а не создаются из ничего.
 * 3. Наследство и кучи детерминированы; {@code exitBySync} по-прежнему не даёт ничего.
 *
 * Готово: audit() сходится ежедневно 365 дней kordon и zone; ни деньги, ни товар не появляются
 * из воздуха (сумма объясняется источником); пороги балансовых тестов не изменены.
 *
 * ВАЖНО (эскалация): требование 2 прямо противоречит зелёному RankDeathSignalTest.realDeathSignal,
 * который asserts «склад и учёт не тронуты (физическое изъятие — А50)» при гибели рядовых и
 * одновременно «трофеи состоялись». Оба условия вместе невыполнимы; ослаблять тест запрещено.
 * См. отчёт исполнителя А51.
 */
public class TrophySourceTest {
  static int f = 0;
  static final int G = Good.ALL.length;
  static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

  public static void main(String[] a) {
    rankTrophyFromStock();
    moneyFromTreasury();
    noDoubleCount();
    syncGivesNothing();
    determinism();
    for (long seed : new long[] {1, 7, 42}) run365("kordon", seed);
    for (long seed : new long[] {1, 7, 42}) run365("zone", seed);
    System.out.println(f == 0 ? "Все проверки пройдены" : "ПРОВАЛОВ: " + f);
    System.exit(f > 0 ? 1 : 0);
  }

  /** Требование 2: реальная гибель рядового изымает хабар со склада фракции (exported), не из воздуха. */
  static void rankTrophyFromStock() {
    Simulation s = Scenarios.create("zone", 5);
    s.step(30);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    ck(aliveAnon(reg, f.id) >= 3, "источник: у Долга есть анонимные записи");
    long[] sys0 = systemTotal(s);
    long stock0 = stockSum(f.stock);
    long exp0 = sum(s.ledger.exported);
    long destroyed0 = sum(s.ledger.destroyed);
    int field0 = reg.fieldLoot.size();
    long carry0 = carryTotal(reg);
    f.killMembers(s, 2, "А51: тестовая гибель");
    long stock1 = stockSum(f.stock);
    long exp1 = sum(s.ledger.exported);
    // физический источник: склад уменьшился, exported вырос на нетто-изъятие
    ck(stock1 < stock0, "источник: склад фракции уменьшился (хабар рядовых изъят физически)");
    ck(exp1 > exp0, "источник: изъятие учтено через exported (как у именных в К13)");
    ck(stock0 - stock1 == exp1 - exp0, "источник: нетто-изъятие склада равно приросту exported");
    ck(sum(s.ledger.destroyed) == destroyed0, "источник: ничего не сгорело (destroyed не вырос)");
    ck(reg.fieldLoot.size() > field0 || carryTotal(reg) > carry0, "источник: трофеи состоялись");
    ck(s.audit().isEmpty(), "источник: audit симуляции пуст после гибели рядовых");
    long[] sys1 = systemTotal(s);
    boolean same = true;
    for (int i = 0; i <= G; i++) if (sys0[i] != sys1[i]) same = false;
    ck(same, "источник: сумма вещей и денег в системе сохранилась (не из воздуха)");
  }

  /** Требование 1: деньги при покойном объясняются кассой фракции, а не создаются из ничего. */
  static void moneyFromTreasury() {
    Simulation s = Scenarios.create("zone", 9);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    Person p = s.people.leader(ZoneScenario.DUTY);
    ck(p != null, "деньги: у Долга есть лидер");
    if (p == null) return;
    PersonRegistry.Record r = reg.byPerson(p.id);
    Faction f = s.factions.get(p.faction);
    long wallet = r.money;
    ck(wallet > 0, "деньги: при покойном есть сумма (кошель)");
    long treasury0 = f.stock.money;
    long burned0 = s.ledger.moneyBurned;
    long minted0 = s.ledger.moneyMinted;
    long sysMoney0 = systemTotal(s)[G];
    s.people.kill(s, p.id, "погиб");
    long sysMoney1 = systemTotal(s)[G];
    ck(sysMoney1 == sysMoney0, "деньги: сумма денег в системе не изменилась (не из воздуха)");
    // источник — касса: либо перевод в момент гибели (касса уменьшилась), либо кошель был частью
    // кассы и изъят один раз при рождении (касса уже уменьшена ранее, при гибели не дублируется).
    long treasury1 = f.stock.money;
    boolean backedAtDeath = treasury0 - treasury1 >= wallet && s.ledger.moneyBurned - burned0 >= wallet;
    boolean backedAtBirth = treasury1 == treasury0 && s.ledger.moneyBurned == burned0
        && s.ledger.moneyMinted == minted0;
    ck(backedAtDeath || backedAtBirth,
        "деньги: сумма объясняется кассой (перевод при гибели либо изъятие при рождении, один раз)");
    ck(s.audit().isEmpty(), "деньги: audit пуст после гибели именного");
  }

  /** Дубль «касса + кошель» недопустим: одна и та же сумма не числится и в кассе, и в кошеле. */
  static void noDoubleCount() {
    Simulation s = Scenarios.create("zone", 13);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    // пока жив: кошель либо часть кассы (изъят при рождении), либо тень без двойного счёта.
    // проверяем, что рождение именного не создаёт деньги из ничего: система денег сохраняется.
    long sys0 = systemTotal(s)[G];
    long minted0 = s.ledger.moneyMinted, burned0 = s.ledger.moneyBurned;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    int before = reg.records.size();
    try {
      java.lang.reflect.Method cr = People.class.getDeclaredMethod(
          "create", Simulation.class, Faction.class, java.util.Random.class, Person.Cls.class);
      cr.setAccessible(true);
      cr.invoke(s.people, s, f, new java.util.Random(123), null);
    } catch (Exception e) { throw new RuntimeException(e); }
    ck(reg.records.size() == before + 1, "дубль: рождение именного добавило запись");
    long sys1 = systemTotal(s)[G];
    long dMint = s.ledger.moneyMinted - minted0, dBurn = s.ledger.moneyBurned - burned0;
    // прирост денег системы должен объясняться minted/burned, а не воздухом
    ck(sys1 - sys0 == dMint - dBurn, "дубль: рождение не создаёт деньги из воздуха (учёт minted/burned)");
    ck(s.audit().isEmpty(), "дубль: audit пуст после рождения");
  }

  /** Требование 3: exitBySync не даёт наследства и куч ни при каком вызове. */
  static void syncGivesNothing() {
    Simulation s = Scenarios.create("zone", 3);
    s.step(180);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    PersonRegistry.Record r = null;
    for (PersonRegistry.Record x : reg.records)
      if (x.alive() && x.personRef < 0 && x.faction == f.id) { r = x; break; }
    ck(r != null, "синтетика: есть живая анонимная запись");
    if (r == null) return;
    long stock0 = stockSum(f.stock);
    long exp0 = sum(s.ledger.exported);
    int field0 = reg.fieldLoot.size();
    long carry0 = carryTotal(reg);
    r.state = PersonRegistry.State.DEAD;
    r.exitBySync = true;
    try {
      java.lang.reflect.Method inh = PersonRegistry.class.getDeclaredMethod(
          "inherit", Simulation.class, PersonRegistry.Record.class);
      inh.setAccessible(true);
      inh.invoke(reg, s, r);
    } catch (Exception e) { throw new RuntimeException(e); }
    ck(reg.fieldLoot.size() == field0 && carryTotal(reg) == carry0,
        "синтетика: exitBySync не даёт куч и трофеев");
    ck(stockSum(f.stock) == stock0 && sum(s.ledger.exported) == exp0,
        "синтетика: exitBySync не трогает склад и учёт");
    r.state = PersonRegistry.State.NODE;
    r.exitBySync = false;
  }

  /** Наследство и кучи детерминированы: два прогона одного сида дают одинаковые кучи. */
  static void determinism() {
    ck(signature("zone", 21).equals(signature("zone", 21)), "детерминизм: кучи и наследство совпадают при одном сиде");
    ck(signature("kordon", 7).equals(signature("kordon", 7)), "детерминизм: kordon совпадает при одном сиде");
  }

  static String signature(String scenario, long seed) {
    Simulation s = Scenarios.create(scenario, seed);
    s.step(120);
    StringBuilder sb = new StringBuilder();
    for (PersonRegistry.FieldLoot fl : s.people.registry.fieldLoot) {
      sb.append(fl.node).append(':').append(fl.day).append(':').append(fl.personId).append(':').append(fl.money);
      for (long v : fl.goods) sb.append(',').append(v);
      sb.append(';');
    }
    for (PersonRegistry.Record r : s.people.registry.records) {
      sb.append(r.personId).append('=').append(r.money);
      for (long v : r.goods) sb.append(',').append(v);
      sb.append(';');
    }
    return sb.toString();
  }

  /** 365 дней: audit симуляции, реестра и книги населения сходится ежедневно. */
  static void run365(String scenario, long seed) {
    Simulation s = Scenarios.create(scenario, seed);
    PersonRegistry reg = s.people.registry;
    boolean ok = true;
    for (int d = 0; d < 365; d++) {
      s.step();
      if (!s.audit().isEmpty()) { ok = false; System.out.println("  audit " + scenario + " " + seed + " д" + s.day + ": " + s.audit()); break; }
      if (!reg.audit(s).isEmpty()) { ok = false; System.out.println("  реестр " + scenario + " " + seed + ": " + reg.audit(s)); break; }
    }
    ck(ok, scenario + " сид " + seed + ": audit() сходится 365 дней (физический источник не ломает учёт)");
  }

  // ------------------------------------------------------------------ вспомогательные

  static int aliveAnon(PersonRegistry reg, int faction) {
    int n = 0;
    for (PersonRegistry.Record r : reg.records)
      if (r.alive() && r.personRef < 0 && r.faction == faction) n++;
    return n;
  }

  static long carryTotal(PersonRegistry reg) {
    long n = 0;
    for (PersonRegistry.Record r : reg.records) { for (long v : r.goods) n += v; n += r.money; }
    return n;
  }

  /** Полная сумма системы: склады + worldLoot + хабар/кошель записей + кучи на поле. */
  static long[] systemTotal(Simulation s) {
    long[] stocks = new long[G];
    long stockMoney;
    try {
      java.lang.reflect.Method m = Simulation.class.getDeclaredMethod("totals", long[].class);
      m.setAccessible(true);
      stockMoney = (Long) m.invoke(s, stocks);
    } catch (Exception e) { throw new RuntimeException(e); }
    long[] out = new long[G + 1];
    for (Good g : Good.ALL) out[g.ordinal()] = stocks[g.ordinal()] + s.ledger.worldLoot[g.ordinal()];
    out[G] = stockMoney + s.ledger.worldRubles;
    for (PersonRegistry.Record r : s.people.registry.records) {
      for (Good g : Good.ALL) out[g.ordinal()] += r.goods[g.ordinal()];
      out[G] += r.money;
    }
    for (PersonRegistry.FieldLoot fl : s.people.registry.fieldLoot) {
      for (Good g : Good.ALL) out[g.ordinal()] += fl.goods[g.ordinal()];
      out[G] += fl.money;
    }
    return out;
  }

  static long stockSum(Stock st) { long n = 0; for (Good g : Good.ALL) n += st.get(g); return n; }
  static long sum(long[] a) { long n = 0; for (long v : a) n += v; return n; }
}