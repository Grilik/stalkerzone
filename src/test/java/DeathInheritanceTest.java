import ru.stalkerzone.sim.*;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Э6-01-К13: смерть и наследование вещей. Фоновая (реальная) гибель из People.personDied не уничтожает
 * вещи и деньги: хабар и деньги при себе — победителю (сколько унесёт, CARRY_MAX) или «на поле» узла
 * (Ledger.worldLoot / worldRubles); личный тайник — другу (после Э6-08), иначе группе (на склад базы).
 * Таймеров уничтожения нет (г-П3): лежащее находят мародёры в фоне. Мёртвая запись доступна 60 дней,
 * затем сворачивается в архив (id, имя, день, причина). Синтетические гибели сверки (Record.exitBySync)
 * наследства, worldLoot и записи о смерти НЕ дают.
 *
 * Поля и методы К13 читаются по имени (reflection): пока их нет — проверка красная, но весь набор
 * компилируется (один javac на все *Test.java). Договорённые имена:
 *   Record.goods (long[]), Record.money (long) — теневые трофеи;
 *   Record.deathDay (int, -1 до гибели), Record.deathCause (String);
 *   PersonRegistry.fieldLoot (List), PersonRegistry.archive (List), PersonRegistry.CARRY_MAX (int).
 * Вещи при гибели берутся со склада фракции (физический источник, через exported/imported); деньги
 * при себе и кучи «на поле» — теневые (реестр не сохраняется до шага 5–6, SAVE_VERSION не поднимается).
 */
public class DeathInheritanceTest {
  static int f = 0;
  static final int G = Good.ALL.length;
  static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

  public static void main(String[] a) {
    for (long seed : new long[] {1, 7, 42}) run365("kordon", seed);
    for (long seed : new long[] {1, 7, 42}) run365("zone", seed);
    conservation();
    winnerAndField();
    stashToGroup();
    syntheticNoInheritance();
    archiveTiming();
    marauders();
    System.out.println(f == 0 ? "Все проверки пройдены" : "ПРОВАЛОВ: " + f);
    System.exit(f > 0 ? 1 : 0);
  }

  /** 365 дней × 6 сидов: аудит симуляции и реестра пуст, книга населения сходится. */
  static void run365(String scenario, long seed) {
    Simulation s = Scenarios.create(scenario, seed);
    PersonRegistry reg = s.people.registry;
    boolean ok = true;
    for (int d = 0; d < 365; d++) {
      s.step();
      if (!s.audit().isEmpty()) { ok = false; System.out.println("  audit " + scenario + " " + seed + " д" + s.day + ": " + s.audit()); break; }
      if (!reg.audit(s).isEmpty()) { ok = false; System.out.println("  реестр " + scenario + " " + seed + ": " + reg.audit(s)); break; }
    }
    ck(ok, scenario + " сид " + seed + ": audit() сходится 365 дней (наследование не ломает закон сохранения)");
  }

  /** После реальной фоновой гибели сумма вещей и денег в системе не изменилась, destroyed не вырос. */
  static void conservation() {
    Simulation s = Scenarios.create("zone", 5);
    s.step(30);
    Person p = s.people.leader(ZoneScenario.DUTY);
    ck(p != null, "сохранение: у Долга есть лидер");
    if (p == null) return;
    long[] before = systemTotal(s);
    long destroyed0 = sum(s.ledger.destroyed);
    s.people.kill(s, p.id, "погиб");
    long[] after = systemTotal(s);
    boolean same = true;
    for (int i = 0; i <= G; i++) if (before[i] != after[i]) same = false;
    ck(same, "сохранение: сумма вещей и денег в системе не изменилась после фоновой гибели");
    ck(sum(s.ledger.destroyed) == destroyed0, "сохранение: счёт destroyed не вырос (ничего не сгорело)");
    ck(s.audit().isEmpty(), "сохранение: audit пуст после гибели");
    // наследство состоялось: что-то ушло победителю или легло на поле
    long field = sum(fieldTotal(s));
    ck(field > 0 || carryTotal(s) > 0, "сохранение: наследство состоялось (куча на поле или хабар победителя)");
  }

  /** Победитель забирает сколько унесёт (CARRY_MAX), остаток — на поле узла. */
  static void winnerAndField() {
    Simulation s = Scenarios.create("zone", 9);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    Integer cap = (Integer) fld(reg, "CARRY_MAX");
    ck(cap != null && cap > 0, "победитель: есть предел переносимого CARRY_MAX");
    // два именных на одном узле: один гибнет, второй — победитель
    PersonRegistry.Record a = null, b = null;
    for (PersonRegistry.Record r : reg.records) {
      if (!r.alive() || r.personRef < 0) continue;
      if (a == null) { a = r; continue; }
      if (r.node == a.node) { b = r; break; }
    }
    if (a == null || b == null) {
      // принудительно ставим двух именных на один узел
      PersonRegistry.Record first = null;
      for (PersonRegistry.Record r : reg.records) if (r.alive() && r.personRef >= 0) { first = r; break; }
      for (PersonRegistry.Record r : reg.records) if (r.alive() && r.personRef >= 0 && r != first) { a = first; b = r; break; }
      if (a != null && b != null) { a.node = 0; b.node = 0; }
    }
    ck(a != null && b != null, "победитель: найдены два именных на одном узле");
    if (a == null || b == null) return;
    long bMoney0 = recMoney(b);
    long bGoods0 = recGoodsSum(b);
    long field0 = sum(fieldTotal(s));
    s.people.kill(s, a.personRef, "погиб");
    long bMoney1 = recMoney(b);
    long bGoods1 = recGoodsSum(b);
    ck(bMoney1 > bMoney0 || bGoods1 > bGoods0, "победитель: хабар/деньги погибшего достались победителю");
    if (cap != null) ck(bGoods1 - bGoods0 <= cap, "победитель: унёс не больше CARRY_MAX единиц");
    // остаток (если был) — на поле
    long field1 = sum(fieldTotal(s));
    ck(field1 >= field0, "победитель: остаток трофеев не исчез (на поле или у победителя)");
    ck(s.audit().isEmpty(), "победитель: audit пуст");
  }

  /** Личный тайник — другу (Э6-08 нет), иначе группе: доля припасов и денег на склад базы, через учёт. */
  static void stashToGroup() {
    Simulation s = Scenarios.create("zone", 13);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    boolean exercised = false, accounted = true;
    for (Person q : new java.util.ArrayList<>(s.people.roster)) {
      if (q.faction < 0) continue;
      PersonRegistry.Record r = reg.byPerson(q.id);
      if (r == null || !r.alive()) continue;
      Stock heir = heirStock(s, r.group, r.faction);
      long g0 = stockSum(heir), m0 = heir.money, i0 = sum(s.ledger.imported), mm0 = s.ledger.moneyMinted;
      s.people.kill(s, q.id, "погиб");
      long dg = stockSum(heir) - g0, dm = heir.money - m0;
      long di = sum(s.ledger.imported) - i0, dmm = s.ledger.moneyMinted - mm0;
      if (dg != di || dm != dmm) accounted = false;
      if (dg > 0 || dm > 0) exercised = true;
      if (exercised) break;
    }
    ck(accounted, "тайник: приход группе учтён (imported = прирост склада наследника)");
    ck(exercised, "тайник: группа реально получила долю погибшего (друга нет — Э6-08)");
    ck(s.audit().isEmpty(), "тайник: audit пуст");
  }

  /** Синтетические гибели сверки (exitBySync) не дают наследства, worldLoot и записи о смерти. */
  static void syntheticNoInheritance() {
    Simulation s = Scenarios.create("zone", 3);
    s.step(180);
    PersonRegistry reg = s.people.registry;
    int synth = 0;
    boolean noDeathRecord = true;
    List<?> field = (List<?>) fld(reg, "fieldLoot");
    for (PersonRegistry.Record r : reg.records) {
      Boolean sync = (Boolean) fld(r, "exitBySync");
      if (r.state == PersonRegistry.State.DEAD && sync != null && sync) {
        synth++;
        Integer dd = (Integer) fld(r, "deathDay");
        String cause = (String) fld(r, "deathCause");
        if (dd == null || dd != -1 || cause != null) noDeathRecord = false;
      }
    }
    ck(synth > 0, "синтетика: за 180 дней есть синтетические мёртвые записи (" + synth + ")");
    ck(noDeathRecord, "синтетика: нет записи о смерти (deathDay=-1, cause=null)");
    // выравнивание счётчиков создаёт синтетические гибели — у них нет записи о смерти и наследства
    Faction f = s.factions.get(ZoneScenario.DUTY);
    int synthBefore = 0;
    for (PersonRegistry.Record r : reg.records) {
      Boolean sync = (Boolean) fld(r, "exitBySync");
      if (r.state == PersonRegistry.State.DEAD && sync != null && sync) synthBefore++;
    }
    if (!f.groups.isEmpty()) f.groups.get(0).members = Math.max(0, f.groups.get(0).members - 5);
    reg.sync(s); // излишек анонимных записей сверка добьёт синтетически
    int synthAfter = 0;
    boolean newSynthClean = true;
    for (PersonRegistry.Record r : reg.records) {
      Boolean sync = (Boolean) fld(r, "exitBySync");
      if (r.state == PersonRegistry.State.DEAD && sync != null && sync) {
        synthAfter++;
        Integer dd = (Integer) fld(r, "deathDay");
        String cause = (String) fld(r, "deathCause");
        if (dd == null || dd != -1 || cause != null) newSynthClean = false;
      }
    }
    ck(synthAfter > synthBefore, "синтетика: сверка создала синтетические гибели (" + synthBefore + " -> " + synthAfter + ")");
    ck(newSynthClean, "синтетика: новые синтетические гибели без записи о смерти и наследства");
    // все кучи на поле — только от реальных гибели (deathDay >= 0 у владельца)
    if (field != null) {
      boolean realOnly = true;
      for (Object o : field) {
        Long pid = (Long) fld(o, "personId");
        if (pid == null) { realOnly = false; continue; }
        PersonRegistry.Record owner = byPersonId(reg, pid);
        Integer dd = owner == null ? null : (Integer) fld(owner, "deathDay");
        if (dd == null || dd < 0) realOnly = false;
      }
      ck(realOnly, "синтетика: кучи на поле только от реальных гибели");
    } else {
      ck(false, "синтетика: нет списка fieldLoot (К13 не реализован)");
    }
  }

  /** Мёртвая запись читается на 59-й день, в архиве на 61-й (id, имя, день, причина). */
  static void archiveTiming() {
    Simulation s = Scenarios.create("zone", 21);
    s.step(20);
    Person p = s.people.leader(ZoneScenario.DUTY);
    ck(p != null, "архив: у Долга есть лидер");
    if (p == null) return;
    int id = p.id;
    String name = p.name;
    s.people.kill(s, id, "убит в засаде");
    PersonRegistry reg = s.people.registry;
    PersonRegistry.Record dead = reg.byPerson(id);
    Integer dd = (Integer) fld(dead, "deathDay");
    ck(dead != null && dd != null && dd == s.day, "архив: день гибели записан");
    int deathDay = s.day;
    // 59-й день после гибели — запись ещё читается
    while (s.day - deathDay < 59) s.step();
    PersonRegistry.Record r59 = reg.byPerson(id);
    ck(r59 != null && r59.state == PersonRegistry.State.DEAD && name.equals(r59.name),
        "архив: на 59-й день мёртвая запись читается (имя, состояние)");
    // 61-й день — в архиве
    while (s.day - deathDay < 61) s.step();
    PersonRegistry.Record r61 = reg.byPerson(id);
    List<?> arch = (List<?>) fld(reg, "archive");
    ck(r61 == null, "архив: на 61-й день полная запись свёрнута (byPerson=null)");
    boolean found = false;
    if (arch != null) {
      for (Object o : arch) {
        Long pid = (Long) fld(o, "personId");
        String nm = (String) fld(o, "name");
        Integer day = (Integer) fld(o, "day");
        String cause = (String) fld(o, "cause");
        if (pid != null && dead != null && pid == dead.personId && name.equals(nm)
            && day != null && day == deathDay && "убит в засаде".equals(cause)) found = true;
      }
    }
    ck(found, "архив: на 61-й день запись в архиве (id, имя, день, причина)");
    ck(s.audit().isEmpty(), "архив: audit пуст после сворачивания");
  }

  /** Лежащее на поле находят мародёры в фоне (г-П3: таймеров уничтожения нет). */
  static void marauders() {
    Simulation s = Scenarios.create("zone", 27);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    PersonRegistry.Record victim = null, marauder = null;
    for (PersonRegistry.Record r : reg.records) {
      if (!r.alive() || r.personRef < 0) continue;
      if (victim == null) victim = r;
      else if (marauder == null) { marauder = r; break; }
    }
    ck(victim != null && marauder != null, "мародёры: есть два именных");
    if (victim == null || marauder == null) return;
    // гибель без победителя: на узле жертвы никого кроме неё; куча ляжет у базы мародёра
    int base = marauder.node;
    victim.node = base;
    for (PersonRegistry.Record r : reg.records)
      if (r != victim && r.alive() && r.personRef >= 0) r.node = -999;
    int pilesBefore = fieldCount(s);
    s.people.kill(s, victim.personRef, "погиб в аномалии");
    int piles0 = fieldCount(s);
    ck(piles0 > pilesBefore, "мародёры: вещи погибшего без победителя легли на поле (куча появилась)");
    // на следующий день мародёр у своей базы забирает лежащее (г-П3: таймера уничтожения нет)
    boolean picked = false;
    for (int d = 0; d < 5 && !picked; d++) {
      s.step();
      if (fieldCount(s) < piles0) picked = true;
    }
    ck(picked, "мародёры: лежащее найдено в фоне (куча подобрана)");
    ck(s.audit().isEmpty(), "мародёры: audit пуст после подбора");
  }

  // ------------------------------------------------------------------ вспомогательные

  /** Полная сумма системы: склады + worldLoot + хабар и тайник записей (деньги: склады + worldRubles + при себе). */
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
    for (PersonRegistry.Record r : s.people.registry.records) {
      long[] cg = (long[]) fld(r, "goods");
      if (cg != null) for (Good g : Good.ALL) out[g.ordinal()] += cg[g.ordinal()];
      Long cm = (Long) fld(r, "money");
      if (cm != null) out[G] += cm;
    }
    long[] field = fieldTotal(s);
    for (int i = 0; i <= G; i++) out[i] += field[i];
    return out;
  }

  /** Сумма куч «на поле» (теневая деталь реестра): [0..G) товары, [G] деньги. */
  static long[] fieldTotal(Simulation s) {
    long[] out = new long[G + 1];
    List<?> field = (List<?>) fld(s.people.registry, "fieldLoot");
    if (field == null) return out;
    for (Object o : field) {
      long[] g = (long[]) fld(o, "goods");
      if (g != null) for (Good gd : Good.ALL) out[gd.ordinal()] += g[gd.ordinal()];
      Long m = (Long) fld(o, "money");
      if (m != null) out[G] += m;
    }
    return out;
  }

  static int fieldCount(Simulation s) {
    List<?> field = (List<?>) fld(s.people.registry, "fieldLoot");
    return field == null ? 0 : field.size();
  }

  static long carryTotal(Simulation s) {
    long n = 0;
    for (PersonRegistry.Record r : s.people.registry.records) n += recGoodsSum(r) + recMoney(r);
    return n;
  }

  static long recGoodsSum(PersonRegistry.Record r) {
    long[] g = (long[]) fld(r, "goods");
    return g == null ? 0 : sum(g);
  }

  static long recMoney(PersonRegistry.Record r) {
    Long m = (Long) fld(r, "money");
    return m == null ? 0 : m;
  }

  static PersonRegistry.Record byPersonId(PersonRegistry reg, long personId) {
    for (PersonRegistry.Record r : reg.records) if (r.personId == personId) return r;
    return null;
  }

  static long stockSum(Stock st) {
    long n = 0;
    for (Good g : Good.ALL) n += st.get(g);
    return n;
  }

  /** Склад наследника тайника: группа, иначе фракция, иначе вольные (как PersonRegistry.heirStock). */
  static Stock heirStock(Simulation s, String group, int faction) {
    if (group != null) for (Group g : s.groups) if (group.equals(g.id)) return g.stock;
    if (faction >= 0 && faction < s.factions.size()) return s.factions.get(faction).stock;
    for (Group g : s.groups) if (g.isFree()) return g.stock;
    return s.factions.get(0).stock;
  }

  static long sum(long[] a) { long n = 0; for (long v : a) n += v; return n; }

  /** Значение поля по имени (public static для констант — тоже), null если поля ещё нет. */
  static Object fld(Object target, String name) {
    if (target == null) return null;
    try {
      Field fl = target.getClass().getDeclaredField(name);
      fl.setAccessible(true);
      return fl.get(target);
    } catch (NoSuchFieldException e) { return null; }
    catch (IllegalAccessException e) { throw new RuntimeException(e); }
  }
}
