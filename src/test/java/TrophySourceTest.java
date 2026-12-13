import ru.stalkerzone.sim.*;
import java.lang.reflect.Method;

/**
 * А51 (ред. 2): трофеи рядовых — личное снаряжение, выданное при появлении, а не изъятие при гибели.
 *
 * 1. Фондирование начального состава: при первом построении реестра (bookStarted) — разовый перевод
 *    со склада фракции в личные наборы записей; сумма товаров в системе не меняется
 *    (А52: внутренний перевод «на людях», наборы в totals(), exported не растёт).
 * 2. Выдача прибывшему: реально новый человек получает набор со склада в момент рождения записи.
 *    Учётная добивка sync набор не выдаёт и трофеев не даёт; exitBySync по-прежнему пустой.
 * 3. Гибель: личный набор → куча на поле / победителю; склад и exported/imported не меняются.
 * 4. Деньги: кошель живого — разметка внутри кассы (не отдельная сумма в totals()); при гибели —
 *    один перевод из кассы в кучу/победителю; moneyBurned не используется.
 * 5. Учёт: audit() сходится ежедневно 365 дней kordon/zone; save→load→step детерминирован.
 *
 * Ограничение карточки (штаб): набор статичен до А54 — расход боеприпасов, пополнение, износ
 * не моделируются; ветеран носит набор новичка.
 */
public class TrophySourceTest {
  static int f = 0;
  static final int G = Good.ALL.length;
  static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

  public static void main(String[] a) throws Exception {
    birthFunding();
    initialFunding();
    deathDoesNotTouchStock();
    moneyFromTreasury();
    noDoubleCount();
    syncTopUpNoKit();
    syncGivesNothing();
    determinism();
    saveLoadStep();
    for (long seed : new long[] {1, 7, 42}) run365("kordon", seed);
    for (long seed : new long[] {1, 7, 42}) run365("zone", seed);
    System.out.println(f == 0 ? "Все проверки пройдены" : "ПРОВАЛОВ: " + f);
    System.exit(f > 0 ? 1 : 0);
  }

  /** Требование 2: реально новый человек получает набор со склада (А52: внутренний перевод), сумма товаров сохраняется. */
  static void birthFunding() throws Exception {
    Simulation s = Scenarios.create("zone", 5);
    s.step(30);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    long stock0 = stockSum(f.stock);
    long exp0 = sum(s.ledger.exported);
    long[] sys0 = systemTotal(s);
    int n0 = reg.records.size();
    Method ba = PersonRegistry.class.getDeclaredMethod("birthAnonymous", Simulation.class, Faction.class, int.class);
    ba.setAccessible(true);
    ba.invoke(reg, s, f, 1);
    ck(reg.records.size() == n0 + 1, "выдача: прибывший добавил запись");
    PersonRegistry.Record r = reg.records.get(reg.records.size() - 1);
    long kit = 0;
    for (long v : r.goods) kit += v;
    ck(kit > 0, "выдача: прибывший получил личный набор со склада (" + kit + " ед.)");
    ck(stock0 - stockSum(f.stock) == kit, "выдача: склад уменьшился ровно на набор");
    ck(sum(s.ledger.exported) == exp0, "выдача: выдача — внутренний перевод «на людях», exported не растёт (А52)");
    ck(java.util.Arrays.equals(sys0, systemTotal(s)), "выдача: сумма товаров и денег в системе сохранилась");
    ck(s.audit().isEmpty(), "выдача: audit пуст после выдачи набора");
  }

  /** Требование 1: начальный состав фондирован при первом построении реестра, учёт сходится. */
  static void initialFunding() {
    Simulation s = Scenarios.create("zone", 9);
    s.step(1); // первая сверка строит реестр и фондировает начальный состав
    PersonRegistry reg = s.people.registry;
    long kits = 0;
    int funded = 0;
    for (PersonRegistry.Record r : reg.records) {
      long k = 0;
      for (long v : r.goods) k += v;
      kits += k;
      if (k > 0) funded++;
    }
    ck(kits > 0 && funded > 0, "начальный состав: наборы фондированы при первом построении ("
        + kits + " ед., " + funded + " записей)");
    ck(sum(s.ledger.exported) < kits, "начальный состав: наборы не проведены как вывоз (exported меньше суммы наборов, А52)");
    ck(s.audit().isEmpty(), "начальный состав: audit пуст после первого построения");
    ck(reg.audit(s).isEmpty(), "начальный состав: реестр сходится со счётчиками");
  }

  /** Требование 3: гибель рядовых не трогает склад и учёт; набор лёг кучей, сумма системы сохранилась. */
  static void deathDoesNotTouchStock() {
    Simulation s = Scenarios.create("zone", 5);
    s.step(30);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    ck(aliveAnon(reg, f.id) >= 3, "гибель: у Долга есть анонимные записи");
    ensureKitAnon(s, reg, f);
    long[] sys0 = systemTotal(s);
    long stock0 = stockSum(f.stock);
    long exp0 = sum(s.ledger.exported), imp0 = sum(s.ledger.imported);
    long destroyed0 = sum(s.ledger.destroyed);
    long treasury0 = f.stock.money;
    int field0 = reg.fieldLoot.size();
    f.killMembers(s, 2, "А51: тестовая гибель");
    ck(stockSum(f.stock) == stock0 && sum(s.ledger.exported) == exp0 && sum(s.ledger.imported) == imp0,
        "гибель: склад и учёт не тронуты (набор выдан при появлении)");
    ck(f.stock.money == treasury0, "гибель: касса не тронута (у рядовых кошель пуст)");
    ck(sum(s.ledger.destroyed) == destroyed0, "гибель: ничего не сгорело (destroyed не вырос)");
    ck(reg.fieldLoot.size() > field0, "гибель: личный набор рядовых лёг кучей на поле");
    ck(java.util.Arrays.equals(sys0, systemTotal(s)), "гибель: сумма товаров и денег в системе сохранилась");
    ck(s.audit().isEmpty(), "гибель: audit пуст после гибели рядовых");
  }

  /** Требование 4: деньги покойного — один перевод из кассы, без moneyBurned, сумма денег сохраняется. */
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
    ck(wallet > 0, "деньги: при покойном есть кошель (разметка в кассе)");
    long burned0 = s.ledger.moneyBurned, minted0 = s.ledger.moneyMinted;
    long treasury0 = f.stock.money;
    long[] sys0 = systemTotal(s);
    s.people.kill(s, p.id, "погиб");
    ck(r.money == 0, "деньги: кошель покойного обнулён");
    ck(s.ledger.moneyBurned == burned0 && s.ledger.moneyMinted == minted0,
        "деньги: moneyBurned/moneyMinted не использованы (деньги остаются в Зоне)");
    ck(java.util.Arrays.equals(sys0, systemTotal(s)), "деньги: сумма денег в системе не изменилась");
    long dTreasury = treasury0 - f.stock.money;
    ck(dTreasury == wallet || dTreasury == 0,
        "деньги: один перевод из кассы (в кучу/чужую фракцию — касса убыла на кошель; "
            + "победитель своей фракции — разметка перешла внутри кассы)");
    ck(s.audit().isEmpty(), "деньги: audit пуст после гибели именного");
  }

  /** Дубль «касса + кошель» недопустим: рождение не создаёт деньги и не двигает totals(). */
  static void noDoubleCount() throws Exception {
    Simulation s = Scenarios.create("zone", 13);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    long totalMoney0 = s.totalMoney();
    long minted0 = s.ledger.moneyMinted, burned0 = s.ledger.moneyBurned;
    int before = reg.records.size();
    Method cr = People.class.getDeclaredMethod("create", Simulation.class, Faction.class,
        java.util.Random.class, Person.Cls.class);
    cr.setAccessible(true);
    cr.invoke(s.people, s, f, new java.util.Random(123), null);
    ck(reg.records.size() == before + 1, "дубль: рождение именного добавило запись");
    PersonRegistry.Record r = reg.records.get(reg.records.size() - 1);
    ck(r.money <= f.stock.money, "дубль: кошель обеспечен кассой (разметка, не отдельная сумма)");
    ck(s.totalMoney() == totalMoney0, "дубль: кошель живого не добавлен в totals() отдельной суммой");
    ck(s.ledger.moneyMinted == minted0 && s.ledger.moneyBurned == burned0,
        "дубль: рождение не создаёт деньги (minted/burned не тронуты)");
    ck(s.audit().isEmpty(), "дубль: audit пуст после рождения");
  }

  /** Требование 2: учётная добивка sync набор не выдаёт; её реальная гибель трофеев не даёт. */
  static void syncTopUpNoKit() {
    Simulation s = Scenarios.create("zone", 3);
    s.step(180);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    ck(!f.groups.isEmpty(), "добивка: у Долга есть группы");
    if (f.groups.isEmpty()) return;
    long maxId = 0;
    for (PersonRegistry.Record r : reg.records) maxId = Math.max(maxId, r.personId);
    long stock0 = stockSum(f.stock);
    long exp0 = sum(s.ledger.exported);
    int field0 = reg.fieldLoot.size();
    long carry0 = carryTotal(reg);
    f.groups.get(0).members += 5;
    f.members += 5;
    reg.sync(s);
    int added = 0;
    boolean empty = true;
    for (PersonRegistry.Record r : reg.records) {
      if (r.personId <= maxId) continue;
      added++;
      for (long v : r.goods) if (v != 0) empty = false;
      if (r.money != 0) empty = false;
    }
    ck(added >= 5, "добивка: сверка создала записи под счётчики (" + added + ")");
    ck(empty, "добивка: учётная добивка набор не выдаёт");
    ck(stockSum(f.stock) == stock0 && sum(s.ledger.exported) == exp0,
        "добивка: склад и exported не тронуты");
    f.killMembers(s, 1, "А51: гибель учётной добивки"); // старший personId — новая пустая запись
    ck(reg.fieldLoot.size() == field0 && carryTotal(reg) == carry0,
        "добивка: реальная гибель учётной добивки трофеев не даёт (набор пуст)");
    ck(s.audit().isEmpty(), "добивка: audit пуст");
  }

  /** Требование 2: exitBySync не даёт наследства и куч ни при каком вызове. */
  static void syncGivesNothing() throws Exception {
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
    Method inh = PersonRegistry.class.getDeclaredMethod("inherit", Simulation.class, PersonRegistry.Record.class);
    inh.setAccessible(true);
    inh.invoke(reg, s, r);
    ck(reg.fieldLoot.size() == field0 && carryTotal(reg) == carry0,
        "синтетика: exitBySync не даёт куч и трофеев");
    ck(stockSum(f.stock) == stock0 && sum(s.ledger.exported) == exp0,
        "синтетика: exitBySync не трогает склад и учёт");
    r.state = PersonRegistry.State.NODE;
    r.exitBySync = false;
  }

  /** Наследство и кучи детерминированы: два прогона одного сида дают одинаковые кучи. */
  static void determinism() {
    ck(signature("zone", 21).equals(signature("zone", 21)),
        "детерминизм: кучи и наследство совпадают при одном сиде");
    ck(signature("kordon", 7).equals(signature("kordon", 7)),
        "детерминизм: kordon совпадает при одном сиде");
  }

  /** save→load→step детерминирован: продолжение после загрузки идентично непрерывному прогону. */
  static void saveLoadStep() {
    Simulation a = Scenarios.create("zone", 21);
    a.step(120);
    Simulation b = Simulation.load(a.save());
    b.step(30);
    a.step(30);
    ck(signatureOf(a).equals(signatureOf(b)), "save→load→step: zone детерминирован (кучи, наборы, кошельки)");
    Simulation c = Scenarios.create("kordon", 7);
    c.step(90);
    Simulation d = Simulation.load(c.save());
    d.step(30);
    c.step(30);
    ck(signatureOf(c).equals(signatureOf(d)), "save→load→step: kordon детерминирован");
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
    ck(ok, scenario + " сид " + seed + ": audit() сходится 365 дней (личное снаряжение не ломает учёт)");
  }

  // ------------------------------------------------------------------ вспомогательные

  static String signature(String scenario, long seed) {
    Simulation s = Scenarios.create(scenario, seed);
    s.step(120);
    return signatureOf(s);
  }

  static String signatureOf(Simulation s) {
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

  /**
   * Полная сумма системы (А52, однократный учёт): totals() уже включает склады, наборы «на людях»
   * и кучи на поле; отдельно добавляется только книга Э1-17 (worldLoot/worldRubles).
   * Кошель живого — разметка в кассе, отдельной суммой не входит.
   */
  static long[] systemTotal(Simulation s) {
    long[] stocks = new long[G];
    long stockMoney;
    try {
      Method m = Simulation.class.getDeclaredMethod("totals", long[].class);
      m.setAccessible(true);
      stockMoney = (Long) m.invoke(s, stocks);
    } catch (Exception e) { throw new RuntimeException(e); }
    long[] out = new long[G + 1];
    for (Good g : Good.ALL) out[g.ordinal()] = stocks[g.ordinal()] + s.ledger.worldLoot[g.ordinal()];
    out[G] = stockMoney + s.ledger.worldRubles;
    return out;
  }

  static long stockSum(Stock st) { long n = 0; for (Good g : Good.ALL) n += st.get(g); return n; }
  static long sum(long[] a) { long n = 0; for (long v : a) n += v; return n; }

  /** А58: рядовой с личным набором для проверки гибели. После смены шкалы последние анонимные записи
   *  могут оказаться учётной добивкой (набор пуст) — оформляем реальное прибытие через birthAnonymous,
   *  пополняя склад через учёт; все проверки гибели сохраняются. */
  static void ensureKitAnon(Simulation s, PersonRegistry reg, Faction f) {
    PersonRegistry.Record last = null;
    for (PersonRegistry.Record r : reg.records)
      if (r.alive() && r.personRef < 0 && r.faction == f.id && (last == null || r.personId > last.personId)) last = r;
    long kit = 0;
    if (last != null) for (long v : last.goods) kit += v;
    if (kit > 0) return;
    if (f.stock.get(Good.AMMO) < 2) { f.stock.add(Good.AMMO, 2); s.ledger.created[Good.AMMO.ordinal()] += 2; }
    f.members++;
    try {
      java.lang.reflect.Method ba = PersonRegistry.class.getDeclaredMethod("birthAnonymous", Simulation.class, Faction.class, int.class);
      ba.setAccessible(true);
      ba.invoke(reg, s, f, 1);
    } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
  }
}
