import ru.stalkerzone.sim.*;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * А52: вещи в мире учтены — кучи на поле и личные наборы входят в сумму «в мире».
 *
 * 1. Выдача набора со склада — внутренний перевод в учёт «на людях»: склад убыл, сумма totals()
 *    не изменилась, exported/destroyed не выросли (однократный учёт, без двойного счёта).
 * 2. Гибель: набор лёг кучей/победителю — exported/imported/destroyed не тронуты, сумма сохранилась.
 * 3. Возврат тайника группе — внутренний перевод (набор уже в totals()), imported не растёт.
 * 4. Мародёр: деньги кучи — в кассу фракции, вещи — в личный набор (А52 ред.2, штаб 11.12;
 *    перенаправление в склад фракции — А54); пустая куча исчезает.
 * 5. Кучи и наборы переживают загрузку (А49) и после load находятся мародёрами; save→load→step детерминирован.
 * 6. Книга Э1-17 (worldLoot/worldRubles — добыча контейнеров игрока) по-прежнему вне инварианта audit().
 * 7. audit() сходится ежедневно 365 дней kordon/zone.
 *
 * Приватные totals/maintenance вызываются через рефлексию (прецедент: WarLedgerTest, DeathInheritanceTest).
 */
public class FieldLootLedgerTest {
  static int f = 0;
  static final int G = Good.ALL.length;
  static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

  public static void main(String[] a) throws Exception {
    issuanceInternal();
    deathPilesInWorldSum();
    stashInternal();
    marauderToStock();
    moneyOnlyPile();
    worldLootOutsideInvariant();
    saveLoadAndMarauders();
    for (long seed : new long[] {1, 7, 42}) run365("kordon", seed);
    for (long seed : new long[] {1, 7, 42}) run365("zone", seed);
    System.out.println(f == 0 ? "Все проверки пройдены" : "ПРОВАЛОВ: " + f);
    System.exit(f > 0 ? 1 : 0);
  }

  /** Выдача набора: склад убыл на набор, сумма «в мире» не изменилась, exported/destroyed не выросли. */
  static void issuanceInternal() throws Exception {
    Simulation s = Scenarios.create("zone", 5);
    s.step(30);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    long stock0 = stockSum(f.stock);
    long exp0 = sum(s.ledger.exported), des0 = sum(s.ledger.destroyed);
    long[] sys0 = systemTotal(s);
    Method ba = PersonRegistry.class.getDeclaredMethod("birthAnonymous", Simulation.class, Faction.class, int.class);
    ba.setAccessible(true);
    ba.invoke(reg, s, f, 1);
    PersonRegistry.Record r = reg.records.get(reg.records.size() - 1);
    long kit = sum(r.goods);
    ck(kit > 0, "выдача: прибывший получил набор со склада (" + kit + " ед.)");
    ck(stock0 - stockSum(f.stock) == kit, "выдача: склад убыл ровно на набор");
    ck(sum(s.ledger.exported) == exp0 && sum(s.ledger.destroyed) == des0,
        "выдача: exported/destroyed не выросли (внутренний перевод «на людях»)");
    ck(java.util.Arrays.equals(sys0, systemTotal(s)),
        "выдача: набор входит в сумму «в мире» (сумма сохранилась, однократный учёт)");
    ck(s.audit().isEmpty(), "выдача: audit пуст");
  }

  /** Гибель рядовых: куча на поле учтена в сумме «в мире», границы учёта не тронуты. */
  static void deathPilesInWorldSum() {
    Simulation s = Scenarios.create("zone", 5);
    s.step(30);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    ensureKitAnon(s, reg, f);
    long exp0 = sum(s.ledger.exported), imp0 = sum(s.ledger.imported), des0 = sum(s.ledger.destroyed);
    long[] sys0 = systemTotal(s);
    int field0 = reg.fieldLoot.size();
    f.killMembers(s, 2, "А52: тестовая гибель");
    ck(reg.fieldLoot.size() > field0, "гибель: набор рядовых лёг кучей на поле");
    long pileGoods = 0;
    for (PersonRegistry.FieldLoot fl : reg.fieldLoot) pileGoods += sum(fl.goods);
    ck(pileGoods > 0, "гибель: в кучах есть товар (" + pileGoods + " ед.)");
    ck(sum(s.ledger.exported) == exp0 && sum(s.ledger.imported) == imp0 && sum(s.ledger.destroyed) == des0,
        "гибель: exported/imported/destroyed не тронуты");
    ck(java.util.Arrays.equals(sys0, systemTotal(s)),
        "гибель: кучи входят в сумму «в мире» (сумма сохранилась, однократный учёт)");
    ck(s.audit().isEmpty(), "гибель: audit пуст");
  }

  /** Возврат тайника группе: склад наследника вырос, imported не вырос, сумма «в мире» сохранилась. */
  static void stashInternal() {
    Simulation s = Scenarios.create("zone", 13);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    boolean exercised = false, internal = true;
    for (Person q : new java.util.ArrayList<>(s.people.roster)) {
      if (q.faction < 0) continue;
      PersonRegistry.Record r = reg.byPerson(q.id);
      if (r == null || !r.alive()) continue;
      Stock heir = heirStock(s, r.group, r.faction);
      long g0 = stockSum(heir), i0 = sum(s.ledger.imported);
      long[] sys0 = systemTotal(s);
      s.people.kill(s, q.id, "погиб");
      long dg = stockSum(heir) - g0, di = sum(s.ledger.imported) - i0;
      if (di != 0 || !java.util.Arrays.equals(sys0, systemTotal(s))) internal = false;
      if (dg > 0) { exercised = true; break; }
    }
    ck(exercised, "тайник: группа получила долю припасов погибшего");
    ck(internal, "тайник: возврат — внутренний перевод (imported не растёт, сумма «в мире» сохранена)");
    ck(s.audit().isEmpty(), "тайник: audit пуст");
  }

  /** Мародёр: деньги — в кассу фракции, вещи — в личный набор (А52 ред.2); пустая куча исчезает. */
  static void marauderToStock() throws Exception {
    Simulation s = Scenarios.create("zone", 27);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    PersonRegistry.Record m = null;
    for (PersonRegistry.Record r : reg.records)
      if (r.alive() && r.personRef >= 0 && r.faction == f.id) { m = r; break; }
    ck(m != null, "мародёр: есть именной Долга");
    if (m == null) return;
    f.killMembers(s, 2, "А52: гибель у базы");
    ck(!reg.fieldLoot.isEmpty(), "мародёр: куча появилась");
    if (reg.fieldLoot.isEmpty()) return;
    PersonRegistry.FieldLoot fl = reg.fieldLoot.get(reg.fieldLoot.size() - 1);
    // изоляция сцены: другие кучи и именные — вне узла кучи, мародёр ровно один
    for (PersonRegistry.FieldLoot other : reg.fieldLoot) if (other != fl) other.node = -999;
    for (PersonRegistry.Record r : reg.records)
      if (r != m && r.alive() && r.personRef >= 0) r.node = -999;
    m.node = fl.node;
    fl.day = s.day - 1; // упало вчера — мародёр заберёт сегодня
    Stock t = treasuryOf(s, m.faction);
    long[] stockBefore = stockGoods(t);
    long moneyBefore = t.money;
    long[] pileGoods = fl.goods.clone();
    long pileMoney = fl.money;
    long mGoods0 = sum(m.goods), mMoney0 = m.money;
    long[] sys0 = systemTotal(s);
    int n0 = reg.fieldLoot.size();
    maintenance(reg, s);
    ck(reg.fieldLoot.size() == n0 - 1, "мародёр: пустая куча исчезла");
    // А52 ред.2 (штаб 11.12): вещи — в личный набор мародёра (как в А51), склад фракции не меняется;
    // деньги — в кассу фракции. Перенаправление лута в склад фракции отнесено к А54.
    boolean stockUntouched = true;
    for (Good g : Good.ALL) if (t.get(g) != stockBefore[g.ordinal()]) stockUntouched = false;
    ck(stockUntouched, "мародёр: склад фракции не тронут (А52 ред.2 — вещи в личный набор)");
    ck(sum(m.goods) - mGoods0 == sum(pileGoods), "мародёр: вещи кучи — в личный набор мародёра (как в А51)");
    ck(t.money - moneyBefore == pileMoney, "мародёр: деньги кучи — в кассу фракции");
    ck(m.money - mMoney0 == pileMoney, "мародёр: деньги кучи — разметка кошелька в кассе фракции");
    ck(java.util.Arrays.equals(sys0, systemTotal(s)), "мародёр: сумма «в мире» сохранилась");
    ck(s.audit().isEmpty(), "мародёр: audit пуст после подбора");
  }

  /** Куча только с деньгами: деньги — в кассу фракции мародёра, пустая куча исчезает. */
  static void moneyOnlyPile() throws Exception {
    Simulation s = Scenarios.create("zone", 27);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    PersonRegistry.Record m = null;
    for (PersonRegistry.Record r : reg.records)
      if (r.alive() && r.personRef >= 0) { m = r; break; }
    ck(m != null, "куча денег: есть именной мародёр");
    if (m == null) return;
    for (PersonRegistry.Record r : reg.records)
      if (r != m && r.alive() && r.personRef >= 0) r.node = -999;
    for (PersonRegistry.FieldLoot other : reg.fieldLoot) other.node = -999;
    Stock t = treasuryOf(s, m.faction);
    t.money -= 15; // куча обеспечена кассой: деньги физически покидают кассу (как inherit)
    Constructor<PersonRegistry.FieldLoot> c = PersonRegistry.FieldLoot.class.getDeclaredConstructor(
        int.class, long[].class, long.class, int.class, long.class);
    c.setAccessible(true);
    PersonRegistry.FieldLoot fl = c.newInstance(m.node, new long[G], 15L, s.day - 1, -1L);
    reg.fieldLoot.add(fl);
    long money0 = t.money;
    long[] sys0 = systemTotal(s);
    maintenance(reg, s);
    ck(!reg.fieldLoot.contains(fl), "куча денег: пустая куча исчезла");
    ck(t.money - money0 == 15, "куча денег: деньги переведены в кассу фракции мародёра");
    ck(java.util.Arrays.equals(sys0, systemTotal(s)), "куча денег: сумма «в мире» сохранилась");
    ck(s.audit().isEmpty(), "куча денег: audit пуст");
  }

  /** Э1-17: книга добычи контейнеров игрока (worldLoot/worldRubles) по-прежнему вне инварианта. */
  static void worldLootOutsideInvariant() {
    Simulation s = Scenarios.create("kordon", 5);
    long[] sys0 = systemTotal(s);
    s.ledger.worldLoot[Good.AMMO.ordinal()] = 37;
    s.ledger.worldRubles = 1234;
    ck(java.util.Arrays.equals(sys0, systemTotal(s)),
        "worldLoot: добыча контейнеров игрока не входит в totals() (отдельная книга Э1-17)");
    ck(s.audit().isEmpty(), "worldLoot: приход из мира не ломает закон сохранения");
  }

  /** Кучи и наборы переживают загрузку (А49); после load мародёры находят кучи; save→load→step детерминирован. */
  static void saveLoadAndMarauders() throws Exception {
    Simulation a = Scenarios.create("zone", 21);
    a.step(120);
    Faction f = a.factions.get(ZoneScenario.DUTY);
    f.killMembers(a, 2, "А52: кучи перед сохранением");
    ck(!a.people.registry.fieldLoot.isEmpty(), "загрузка: кучи есть перед сохранением");
    Simulation b = Simulation.load(a.save());
    ck(signatureOf(a).equals(signatureOf(b)), "загрузка: кучи и наборы пережили save→load (секция А49)");
    // после загрузки мародёр находит кучу: деньги — в кассу, вещи — в личный набор (А52 ред.2)
    PersonRegistry reg = b.people.registry;
    PersonRegistry.FieldLoot fl = reg.fieldLoot.get(reg.fieldLoot.size() - 1);
    PersonRegistry.Record m = null;
    for (PersonRegistry.Record r : reg.records)
      if (r.alive() && r.personRef >= 0) { m = r; break; }
    ck(m != null, "загрузка: есть именной мародёр");
    if (m != null) {
      for (PersonRegistry.Record r : reg.records)
        if (r != m && r.alive() && r.personRef >= 0) r.node = -999;
      for (PersonRegistry.FieldLoot other : reg.fieldLoot) if (other != fl) other.node = -999;
      m.node = fl.node;
      fl.day = b.day - 1;
      Stock t = treasuryOf(b, m.faction);
      long[] before = stockGoods(t);
      long[] pileGoods = fl.goods.clone();
      int n0 = reg.fieldLoot.size();
      long mGoods0 = sum(m.goods);
      maintenance(reg, b);
      ck(reg.fieldLoot.size() == n0 - 1, "загрузка: куча найдена мародёром после load");
      // А52 ред.2 (штаб 11.12): вещи — в личный набор мародёра, склад фракции не тронут.
      boolean stockUntouched = true;
      for (Good g : Good.ALL) if (t.get(g) != before[g.ordinal()]) stockUntouched = false;
      ck(stockUntouched, "загрузка: склад фракции не тронут (А52 ред.2 — вещи в личный набор)");
      ck(sum(m.goods) - mGoods0 == sum(pileGoods), "загрузка: вещи кучи — в личный набор мародёра после load");
      ck(b.audit().isEmpty(), "загрузка: audit пуст после подбора");
    }
    // save→load→step: продолжение после загрузки идентично непрерывному прогону
    Simulation c = Scenarios.create("zone", 21);
    c.step(120);
    Simulation d = Simulation.load(c.save());
    d.step(30);
    c.step(30);
    ck(signatureOf(c).equals(signatureOf(d)), "save→load→step: детерминирован (кучи, наборы, кошельки)");
  }

  /** 365 дней × 6 сидов: аудит симуляции и реестра пуст ежедневно. */
  static void run365(String scenario, long seed) {
    Simulation s = Scenarios.create(scenario, seed);
    PersonRegistry reg = s.people.registry;
    boolean ok = true;
    for (int d = 0; d < 365; d++) {
      s.step();
      if (!s.audit().isEmpty()) { ok = false; System.out.println("  audit " + scenario + " " + seed + " д" + s.day + ": " + s.audit()); break; }
      if (!reg.audit(s).isEmpty()) { ok = false; System.out.println("  реестр " + scenario + " " + seed + " д" + s.day + ": " + reg.audit(s)); break; }
    }
    ck(ok, scenario + " сид " + seed + ": audit() сходится 365 дней (кучи и наборы учтены в мире)");
  }

  // ------------------------------------------------------------------ вспомогательные

  /** Сумма «в мире» (А52): totals() включает склады, наборы и кучи; [0..G) товары, [G] деньги. */
  static long[] systemTotal(Simulation s) {
    long[] goods = new long[G];
    long money;
    try {
      Method m = Simulation.class.getDeclaredMethod("totals", long[].class);
      m.setAccessible(true);
      money = (Long) m.invoke(s, goods);
    } catch (Exception e) { throw new RuntimeException(e); }
    long[] out = new long[G + 1];
    System.arraycopy(goods, 0, out, 0, G);
    out[G] = money;
    return out;
  }

  static void maintenance(PersonRegistry reg, Simulation s) throws Exception {
    Method m = PersonRegistry.class.getDeclaredMethod("maintenance", Simulation.class);
    m.setAccessible(true);
    m.invoke(reg, s);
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

  /** Склад наследника тайника: группа, иначе фракция, иначе вольные (как PersonRegistry.heirStock). */
  static Stock heirStock(Simulation s, String group, int faction) {
    if (group != null) for (Group g : s.groups) if (group.equals(g.id)) return g.stock;
    if (faction >= 0 && faction < s.factions.size()) return s.factions.get(faction).stock;
    for (Group g : s.groups) if (g.isFree()) return g.stock;
    return s.factions.get(0).stock;
  }

  /** Касса/склад фракции мародёра (как PersonRegistry.treasuryOf). */
  static Stock treasuryOf(Simulation s, int faction) {
    if (faction >= 0 && faction < s.factions.size()) return s.factions.get(faction).stock;
    for (Group g : s.groups) if (g.isFree()) return g.stock;
    return null;
  }

  static long[] stockGoods(Stock st) {
    long[] out = new long[G];
    for (Good g : Good.ALL) out[g.ordinal()] = st.get(g);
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
