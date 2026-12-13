import ru.stalkerzone.sim.*;
import java.lang.reflect.Method;

/**
 * А48: сигнал реальной гибели рядовых. killMembers передаёт в реестр причину и число погибших:
 * столько же анонимных записей фракции мертвы с exitBySync=false, deathDay и deathCause — боевые
 * потери дают теневые трофеи и кучи «на поле». Склад и касса фракции не трогаются: физическое
 * изъятие — А50 (вне объёма). Выравнивание sync — по-прежнему exitBySync=true, без наследства и
 * записи о смерти. Guard в inherit() явный: exitBySync не даёт наследства.
 * Гибель именного (People.kill) анонимных записей не трогает — её пишет хук deathPerson.
 *
 * Новый API читается по имени (reflection): пока его нет — проверки красные, но весь набор
 * компилируется (один javac на все *Test.java). Договорённая сигнатура:
 *   Faction.killMembers(Simulation, int, String) — счётчик + сигнал в реестр.
 */
public class RankDeathSignalTest {
  static int f = 0;
  static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

  public static void main(String[] a) {
    realDeathSignal();
    namedKillNoAnonymous();
    syncStillSynthetic();
    inheritGuard();
    for (long seed : new long[] {1, 7, 42}) run365("kordon", seed);
    for (long seed : new long[] {1, 7, 42}) run365("zone", seed);
    System.out.println(f == 0 ? "Все проверки пройдены" : "ПРОВАЛОВ: " + f);
    System.exit(f > 0 ? 1 : 0);
  }

  /** killMembers(s, n, cause): n анонимных записей мертвы с причиной, теневые трофеи и кучи; склад не тронут. */
  static void realDeathSignal() {
    Simulation s = Scenarios.create("zone", 5);
    s.step(30);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    ensureKitAnon(s, reg, f);
    int anon0 = aliveAnon(reg, f.id);
    ck(anon0 >= 3, "сигнал: у Долга есть анонимные записи (" + anon0 + ")");
    int members0 = f.members, deaths0 = f.deaths;
    long exported0 = sum(s.ledger.exported), imported0 = sum(s.ledger.imported);
    long stock0 = stockSum(f.stock);
    int field0 = reg.fieldLoot.size();
    long carry0 = carryTotal(reg);
    Method m = kill3();
    ck(m != null, "сигнал: есть killMembers(Simulation, int, String)");
    if (m == null || anon0 < 3) return;
    int actual;
    try { actual = (Integer) m.invoke(f, s, 2, "А48: тестовая гибель"); }
    catch (Exception e) { throw new RuntimeException(e); }
    ck(actual == 2 && f.members == members0 - 2 && f.deaths == deaths0 + 2,
        "сигнал: счётчик погибших уменьшился на 2 (members и deaths)");
    int marked = 0; boolean clean = true;
    for (PersonRegistry.Record r : reg.records) {
      if (r.personRef >= 0 || r.faction != f.id) continue;
      if (r.state == PersonRegistry.State.DEAD && "А48: тестовая гибель".equals(r.deathCause)) {
        marked++;
        if (r.exitBySync || r.deathDay != s.day) clean = false;
      }
    }
    ck(marked == 2, "сигнал: ровно 2 анонимные записи мертвы с переданной причиной (" + marked + ")");
    ck(clean, "сигнал: реальная гибель не помечена сверкой (exitBySync=false, deathDay=день)");
    ck(aliveAnon(reg, f.id) == anon0 - 2, "сигнал: живых анонимных стало на 2 меньше");
    ck(reg.fieldLoot.size() > field0 || carryTotal(reg) > carry0,
        "сигнал: трофеи состоялись (куча на поле или хабар победителя)");
    ck(stockSum(f.stock) == stock0 && sum(s.ledger.exported) == exported0 && sum(s.ledger.imported) == imported0,
        "сигнал: склад и учёт не тронуты (физическое изъятие — А50)");
    ck(s.audit().isEmpty(), "сигнал: audit симуляции и книги пуст после гибели");
    f.syncGroupMembers();
    reg.sync(s);
    ck(reg.audit(s).isEmpty(), "сигнал: реестр сходится со счётчиками после сверки");
  }

  /** Гибель именного (People.kill) не трогает анонимные записи — её пишет хук deathPerson. */
  static void namedKillNoAnonymous() {
    Simulation s = Scenarios.create("zone", 11);
    s.step(25);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    Person l = s.people.leader(f.id);
    ck(l != null, "именной: у Долга есть лидер");
    if (l == null) return;
    int anon0 = aliveAnon(reg, f.id);
    int members0 = f.members;
    s.people.kill(s, l.id, "убит игроком");
    ck(aliveAnon(reg, f.id) == anon0, "именной: гибель лидера не трогает анонимные записи");
    ck(f.members == members0 - 1, "именной: members уменьшился на 1");
    PersonRegistry.Record dead = reg.byPerson(l.id);
    ck(dead != null && dead.state == PersonRegistry.State.DEAD && !dead.exitBySync,
        "именной: запись лидера мертва, не помечена сверкой");
    ck(s.audit().isEmpty(), "именной: audit пуст после гибели лидера");
  }

  /** Выравнивание sync: излишек анонимных — синтетические гибели, без записи о смерти и наследства. */
  static void syncStillSynthetic() {
    Simulation s = Scenarios.create("zone", 3);
    s.step(180);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    ck(!f.groups.isEmpty(), "синтетика: у Долга есть группы");
    if (f.groups.isEmpty()) return;
    int synth0 = 0, real0 = 0;
    for (PersonRegistry.Record r : reg.records) {
      if (r.state != PersonRegistry.State.DEAD || r.personRef >= 0) continue;
      if (r.exitBySync) synth0++; else real0++;
    }
    ck(real0 > 0, "синтетика: за 180 дней есть реальные гибели рядовых (" + real0 + ")");
    f.groups.get(0).members = Math.max(0, f.groups.get(0).members - 5);
    reg.sync(s);
    int synth1 = 0; boolean clean = true;
    for (PersonRegistry.Record r : reg.records) {
      if (r.state != PersonRegistry.State.DEAD || r.personRef >= 0 || !r.exitBySync) continue;
      synth1++;
      if (r.deathDay != -1 || r.deathCause != null) clean = false;
    }
    ck(synth1 > synth0, "синтетика: сверка создала синтетические гибели (" + synth0 + " -> " + synth1 + ")");
    ck(clean, "синтетика: синтетические гибели без записи о смерти (deathDay=-1, cause=null)");
  }

  /** Явный guard в inherit(): запись с exitBySync=true наследства не даёт, даже при прямом вызове. */
  static void inheritGuard() {
    Simulation s = Scenarios.create("zone", 7);
    s.step(20);
    PersonRegistry reg = s.people.registry;
    Faction f = s.factions.get(ZoneScenario.DUTY);
    PersonRegistry.Record r = null;
    for (PersonRegistry.Record x : reg.records)
      if (x.alive() && x.personRef < 0 && x.faction == f.id) { r = x; break; }
    ck(r != null, "guard: есть живая анонимная запись Долга");
    if (r == null) return;
    r.state = PersonRegistry.State.DEAD;
    r.exitBySync = true;
    int field0 = reg.fieldLoot.size();
    long carry0 = carryTotal(reg);
    try {
      Method inh = PersonRegistry.class.getDeclaredMethod("inherit", Simulation.class, PersonRegistry.Record.class);
      inh.setAccessible(true);
      inh.invoke(reg, s, r);
    } catch (Exception e) { throw new RuntimeException(e); }
    ck(reg.fieldLoot.size() == field0 && carryTotal(reg) == carry0,
        "guard: exitBySync=true не даёт наследства ни при каком вызове inherit()");
    r.state = PersonRegistry.State.NODE;
    r.exitBySync = false;
  }

  /** 365 дней × 6 сидов: аудит симуляции, реестра и книги населения сходится ежедневно. */
  static void run365(String scenario, long seed) {
    Simulation s = Scenarios.create(scenario, seed);
    PersonRegistry reg = s.people.registry;
    boolean ok = true;
    for (int d = 0; d < 365; d++) {
      s.step();
      if (!s.audit().isEmpty()) { ok = false; System.out.println("  audit " + scenario + " " + seed + " д" + s.day + ": " + s.audit()); break; }
      if (!reg.audit(s).isEmpty()) { ok = false; System.out.println("  реестр " + scenario + " " + seed + " д" + s.day + ": " + reg.audit(s)); break; }
    }
    ck(ok, scenario + " сид " + seed + ": audit() сходится 365 дней (сигнал гибели не ломает учёт)");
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
    for (PersonRegistry.Record r : reg.records) {
      for (long v : r.goods) n += v;
      n += r.money;
    }
    return n;
  }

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

  static long stockSum(Stock st) { long n = 0; for (Good g : Good.ALL) n += st.get(g); return n; }

  /** killMembers(Simulation, int, String) по имени; null — метода ещё нет (красная проверка). */
  static Method kill3() {
    for (Method m : Faction.class.getDeclaredMethods())
      if (m.getName().equals("killMembers") && m.getParameterCount() == 3
          && m.getParameterTypes()[0] == Simulation.class
          && m.getParameterTypes()[1] == int.class
          && m.getParameterTypes()[2] == String.class) return m;
    return null;
  }
}