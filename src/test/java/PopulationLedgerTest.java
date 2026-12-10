import ru.stalkerzone.sim.*;

/**
 * Э6-01-К3: книга населения в Ledger. Инвариант (решение «г», закон сохранения населения):
 *   Σ живых записей реестра = начальное + пришло − ушло − умерло, каждый день.
 * Мёртвые и пропавшие записи хранятся отдельно (архив) и в живую сумму не входят; зомбировано —
 * отдельный счёт (люди в пути не получают записей), в инвариант не входит. Переход между группами
 * и фракциями сумму не меняет. Сверка К2 создаёт СИНТЕТИЧЕСКИЕ записи «мёртв»/«пропал» — они не
 * реальные гибели и помечаются источником (для К13: без наследства и worldLoot).
 *
 * Поля книги читаются по имени (reflection): пока их нет — проверка красная, но весь набор тестов
 * компилируется (в проекте один javac на все *Test.java). Договорённые имена:
 *   Ledger.populationInitial / populationArrived / populationLeft / populationDied / populationZombified (long);
 *   PersonRegistry.Record.exitBySync (boolean) — терминальное состояние выставлено сверкой, не событием.
 */
public class PopulationLedgerTest {
  static int f = 0;
  static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

  public static void main(String[] a) {
    for (long seed : new long[] {1, 7, 42}) run365("kordon", seed);
    for (long seed : new long[] {1, 7, 42}) run365("zone", seed);
    lostRecord();
    syntheticDeath();
    transition();
    zombifiedSeparate();
    System.out.println(f == 0 ? "Все проверки пройдены" : "ПРОВАЛОВ: " + f);
    System.exit(f > 0 ? 1 : 0);
  }

  /** Каждый день 365: Σ живых записей = начальное + пришло − ушло − умерло; аудит симуляции и реестра пуст. */
  static void run365(String scenario, long seed) {
    Simulation s = Scenarios.create(scenario, seed);
    PersonRegistry reg = s.people.registry;
    boolean ok = true, auditOk = true;
    for (int d = 0; d < 365; d++) {
      s.step();
      Long init = counter(s.ledger, "populationInitial");
      Long arr = counter(s.ledger, "populationArrived");
      Long left = counter(s.ledger, "populationLeft");
      Long died = counter(s.ledger, "populationDied");
      if (init == null || arr == null || left == null || died == null) {
        ck(false, scenario + " сид " + seed + ": в Ledger нет книги населения (populationInitial/Arrived/Left/Died)");
        return;
      }
      long alive = alive(reg);
      long expected = init + arr - left - died;
      if (alive != expected) {
        ok = false;
        System.out.println("  " + scenario + " сид " + seed + " день " + s.day + ": живых " + alive
            + ", ожидали " + expected + " (нач " + init + " + пришло " + arr + " − ушло " + left + " − умерло " + died + ")");
        break;
      }
      if (!s.audit().isEmpty()) { auditOk = false; System.out.println("  audit: " + s.audit()); break; }
      if (!reg.audit(s).isEmpty()) { auditOk = false; System.out.println("  реестр: " + reg.audit(s)); break; }
    }
    ck(ok, scenario + " сид " + seed + ": книга населения сходится каждый день (365 дней)");
    ck(auditOk, scenario + " сид " + seed + ": аудит симуляции и реестра пуст (365 дней)");
  }

  /** Искусственно «потерянная» запись ловится audit() книги населения. */
  static void lostRecord() {
    Simulation s = Scenarios.create("zone", 11);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    ck(s.audit().isEmpty(), "потерянная запись: до audit пуст");
    // убираем одну живую запись из реестра — книга должна заметить недостачу
    PersonRegistry.Record victim = null;
    for (PersonRegistry.Record r : reg.records) if (r.alive()) { victim = r; break; }
    ck(victim != null, "потерянная запись: есть живая запись");
    if (victim == null) return;
    reg.records.remove(victim);
    String aud = s.audit();
    ck(aud.contains("книга населения"), "потерянная запись ловится audit() книги населения: " + aud.trim());
  }

  /** Источник гибели: реальная (People.kill) не помечена сверкой; синтетическая (выравнивание sync) помечена. */
  static void syntheticDeath() {
    Simulation s = Scenarios.create("zone", 3);
    s.step(180);
    PersonRegistry reg = s.people.registry;
    // А48: анонимные записи умирают и реально (сигнал killMembers: exitBySync=false, deathDay/cause),
    // и синтетически (выравнивание sync: exitBySync=true, без записи о смерти). Источник различает оба.
    int synth = 0, real = 0; boolean synthMarked = true, realMarked = true;
    for (PersonRegistry.Record r : reg.records) {
      if (r.state == PersonRegistry.State.DEAD && r.personRef < 0) {
        Boolean flag = boolFlag(r, "exitBySync");
        if (flag == null) { synthMarked = false; continue; }
        if (flag) {
          synth++;
          if (r.deathDay != -1 || r.deathCause != null) synthMarked = false;
        } else {
          real++;
          if (r.deathDay < 0 || r.deathCause == null) realMarked = false;
        }
      }
    }
    ck(synth > 0, "синтетическая гибель: за 180 дней есть синтетические мёртвые записи (" + synth + ")");
    ck(synthMarked, "синтетические гибели помечены источником exitBySync (не реальные, без наследства для К13)");
    ck(real > 0, "А48: за 180 дней есть реальные гибели рядовых (" + real + ")");
    ck(realMarked, "А48: реальные гибели рядовых не помечены сверкой (exitBySync=false, deathDay/cause)");
    // реальная гибель именного через хук People.kill — не помечена сверкой
    Person p = s.people.leader(ZoneScenario.DUTY);
    ck(p != null, "реальная гибель: у Долга есть лидер");
    if (p != null) {
      int id = p.id;
      s.people.kill(s, id, "убит игроком");
      PersonRegistry.Record dead = reg.byPerson(id);
      Boolean flag = dead == null ? null : boolFlag(dead, "exitBySync");
      ck(dead != null && dead.state == PersonRegistry.State.DEAD, "реальная гибель: запись мертва");
      ck(flag != null && !flag, "реальная гибель не помечена сверкой (exitBySync = false)");
    }
  }

  /** Переход между группами/фракциями не меняет живую сумму и книгу. */
  static void transition() {
    Simulation s = Scenarios.create("kordon", 5);
    s.step(30);
    PersonRegistry reg = s.people.registry;
    // ищем фракцию с двумя группами и именным участником для перехода
    Person mover = null; Group from = null, to = null;
    for (Faction f : s.factions) {
      if (f.groups.size() < 2) continue;
      for (Person p : s.people.of(f.id)) {
        Group g0 = f.groups.get(0), g1 = f.groups.get(1);
        if (g0.members > 0 && g1.members > 0) { mover = p; from = g0; to = g1; break; }
      }
      if (mover != null) break;
    }
    if (mover == null) { ck(false, "переход: не найдена фракция с двумя группами и именным"); return; }
    long aliveBefore = alive(reg);
    Long sumBefore = bookSum(s.ledger);
    boolean moved = s.transferPerson(mover, from, to);
    ck(moved, "переход: transferPerson состоялся");
    reg.sync(s);
    long aliveAfter = alive(reg);
    Long sumAfter = bookSum(s.ledger);
    ck(aliveBefore == aliveAfter, "переход: живая сумма не изменилась (" + aliveBefore + " = " + aliveAfter + ")");
    ck(sumBefore != null && sumBefore.equals(sumAfter), "переход: книга населения не изменилась");
    ck(s.audit().isEmpty(), "переход: audit пуст");
  }

  /** Зомбировано — отдельный счёт, равный People.zombified, и не входит в инвариант живой суммы. */
  static void zombifiedSeparate() {
    Simulation s = Scenarios.create("zone", 7);
    s.step(120);
    Long z = counter(s.ledger, "populationZombified");
    ck(z != null, "зомбировано: в Ledger есть отдельный счёт populationZombified");
    if (z != null) ck(z == s.people.zombified, "зомбировано: счёт книги = People.zombified (" + z + " = " + s.people.zombified + ")");
  }

  // ------------------------------------------------------------------ вспомогательные

  static long alive(PersonRegistry reg) {
    long n = 0;
    for (PersonRegistry.Record r : reg.records) if (r.alive()) n++;
    return n;
  }

  static Long bookSum(Ledger l) {
    Long init = counter(l, "populationInitial"), arr = counter(l, "populationArrived");
    Long left = counter(l, "populationLeft"), died = counter(l, "populationDied");
    if (init == null || arr == null || left == null || died == null) return null;
    return init + arr - left - died;
  }

  /** Значение long-поля по имени или null, если поля ещё нет. */
  static Long counter(Object target, String name) {
    try {
      java.lang.reflect.Field fld = target.getClass().getDeclaredField(name);
      fld.setAccessible(true);
      return fld.getLong(target);
    } catch (NoSuchFieldException e) { return null; }
    catch (IllegalAccessException e) { throw new RuntimeException(e); }
  }

  /** Значение boolean-поля по имени или null, если поля ещё нет. */
  static Boolean boolFlag(Object target, String name) {
    try {
      java.lang.reflect.Field fld = target.getClass().getDeclaredField(name);
      fld.setAccessible(true);
      return fld.getBoolean(target);
    } catch (NoSuchFieldException e) { return null; }
    catch (IllegalAccessException e) { throw new RuntimeException(e); }
  }
}