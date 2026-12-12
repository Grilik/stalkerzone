import ru.stalkerzone.sim.*;
import java.util.Arrays;
import java.util.Base64;
import java.util.Objects;

/**
 * А49: секция сохранения реестра населения (SAVE_VERSION 29). Записи (PersonId, имя, группа, роль,
 * состояние, позиция, день), книга населения, трофеи, кучи на поле и архив переживают загрузку;
 * save → load → step детерминирован (побайтово равен непрерывному прогону). После загрузки кучи
 * находят мародёров, дни и причины гибели сохранены. Старые версии без секции (Зона v28) не
 * сбрасываются: реестр перестраивается сверкой в load() прежним порядком.
 */
public class RegistrySaveTest {
  static int f = 0;
  static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

  public static void main(String[] a) {
    roundTrip("kordon", 7);
    roundTrip("zone", 3);
    lootAndMarauders();
    archiveAndDeathDays();
    oldVersionRebuild();
    System.out.println(f == 0 ? "Все проверки пройдены" : "ПРОВАЛОВ: " + f);
    System.exit(f > 0 ? 1 : 0);
  }

  /** save → load: секция восстановлена побайтово; продолжение на 30 дней равно непрерывному прогону. */
  static void roundTrip(String scenario, long seed) {
    Simulation s = Scenarios.create(scenario, seed);
    s.step(60);
    String data = s.save();
    Simulation t = Simulation.load(data);
    ck(t.resetFromVersion == -1 && t.day == s.day, scenario + ": своя версия загружается без сброса");
    ck(t.save().equals(data), scenario + ": круг save → load → save идентичен (секция реестра)");
    ck(sameRegistry(s.people.registry, t.people.registry), scenario + ": записи, трофеи, кучи и архив восстановлены");
    ck(sameBook(s.ledger, t.ledger), scenario + ": книга населения восстановлена");
    s.step(30); t.step(30);
    ck(s.save().equals(t.save()), scenario + ": save → load → 30 шагов побайтово равно непрерывному прогону");
    ck(t.audit().isEmpty() && t.people.registry.audit(t).isEmpty(), scenario + ": аудит симуляции и реестра пуст после загрузки");
  }

  /** Куча «на поле» переживает загрузку, и после загрузки её находит мародёр. */
  static void lootAndMarauders() {
    Simulation s = Scenarios.create("zone", 27);
    s.step(40);
    PersonRegistry reg = s.people.registry;
    PersonRegistry.Record victim = null, marauder = null;
    for (PersonRegistry.Record r : reg.records) {
      if (!r.alive() || r.personRef < 0) continue;
      if (victim == null) victim = r;
      else if (marauder == null) { marauder = r; break; }
    }
    ck(victim != null && marauder != null, "кучи: есть два именных");
    if (victim == null || marauder == null) return;
    // гибель без победителя: на узле жертвы никого кроме неё; куча ляжет у базы мародёра
    int base = marauder.node;
    victim.node = base;
    for (PersonRegistry.Record r : reg.records)
      if (r != victim && r.alive() && r.personRef >= 0) r.node = -999;
    victim.money = Math.max(victim.money, 50); // деньги при себе гарантируют непустую кучу
    long pilesBefore = reg.fieldLoot.size();
    s.people.kill(s, victim.personRef, "погиб в аномалии");
    ck(reg.fieldLoot.size() > pilesBefore, "кучи: гибель без победителя оставила кучу на поле");
    String data = s.save();
    Simulation t = Simulation.load(data);
    PersonRegistry tr = t.people.registry;
    ck(tr.fieldLoot.size() == reg.fieldLoot.size(), "кучи: число куч после загрузки то же");
    boolean samePile = false;
    for (PersonRegistry.FieldLoot fl : tr.fieldLoot)
      if (fl.personId == victim.personId && fl.node == base && fl.money >= 50 && fl.day == s.day) samePile = true;
    ck(samePile, "кучи: куча погибшего восстановлена (узел, деньги, день, PersonId)");
    PersonRegistry.Record dead = tr.byPerson(victim.personRef);
    ck(dead != null && dead.state == PersonRegistry.State.DEAD && dead.deathDay == s.day
        && "погиб в аномалии".equals(dead.deathCause), "кучи: день и причина гибели сохранены");
    // на следующий день мародёр у своей базы забирает лежащее (г-П3: таймера уничтожения нет)
    int piles0 = tr.fieldLoot.size();
    boolean picked = false;
    for (int d = 0; d < 5 && !picked; d++) {
      t.step();
      if (tr.fieldLoot.size() < piles0) picked = true;
    }
    ck(picked, "кучи: после загрузки лежащее найдено мародёром");
    ck(t.audit().isEmpty() && tr.audit(t).isEmpty(), "кучи: аудит пуст после подбора");
  }

  /** Архив (id, имя, день, причина) переживает загрузку; счётчик PersonId не откатывается. */
  static void archiveAndDeathDays() {
    Simulation s = Scenarios.create("zone", 21);
    s.step(20);
    Person p = s.people.leader(ZoneScenario.DUTY);
    ck(p != null, "архив: у Долга есть лидер");
    if (p == null) return;
    int id = p.id;
    String name = p.name;
    s.people.kill(s, id, "убит в засаде");
    int deathDay = s.day;
    PersonRegistry reg = s.people.registry;
    long deadId = reg.byPerson(id).personId;
    while (s.day - deathDay < 61) s.step();
    ck(reg.byPerson(id) == null && !reg.archive.isEmpty(), "архив: запись свёрнута до сохранения");
    Simulation t = Simulation.load(s.save());
    PersonRegistry tr = t.people.registry;
    ck(tr.byPerson(id) == null, "архив: после загрузки свёрнутая запись не воскресла");
    boolean found = false;
    for (PersonRegistry.Archive ar : tr.archive)
      if (ar.personId == deadId && name.equals(ar.name) && ar.day == deathDay && "убит в засаде".equals(ar.cause)) found = true;
    ck(found, "архив: id, имя, день и причина гибели пережили загрузку");
    ck(tr.issued() == reg.issued(), "архив: счётчик PersonId не откатился");
    t.step(10);
    ck(t.audit().isEmpty() && tr.audit(t).isEmpty(), "архив: после загрузки симуляция идёт, аудит пуст");
  }

  /** Зона v28 (без секции реестра) не сбрасывается: реестр перестраивается сверкой в load(). */
  static void oldVersionRebuild() {
    Simulation z = Scenarios.create("zone", 3);
    z.step(30);
    // А52: наборы и кучи входят в totals(); подлинная v28 их не содержит (реестр появился в v29).
    // Возвращаем их в склад/кассу внутренним переводом — иначе гибрид «новые товары в старом формате»
    // теряет товар при перестроении реестра и аудит не сходится.
    PersonRegistry zr = z.people.registry;
    for (PersonRegistry.Record r : zr.records) {
      Stock st = stockOfFaction(z, r.faction);
      for (Good g : Good.ALL) { st.add(g, (int) r.goods[g.ordinal()]); r.goods[g.ordinal()] = 0; }
    }
    for (PersonRegistry.FieldLoot fl : zr.fieldLoot) {
      int faction = 0;
      for (PersonRegistry.Record r : zr.records) if (r.personId == fl.personId) { faction = r.faction; break; }
      Stock st = stockOfFaction(z, faction);
      for (Good g : Good.ALL) st.add(g, (int) fl.goods[g.ordinal()]);
      st.money += fl.money;
    }
    zr.fieldLoot.clear();
    Simulation t = Simulation.load(withVersion(z.save(), 28));
    ck(t.resetFromVersion == -1 && t.day == 30, "старая версия: Зона v28 не сбрасывается");
    ck(!t.people.registry.records.isEmpty(), "старая версия: реестр перестроен из счётчиков (записи есть)");
    ck(t.people.registry.audit(t).isEmpty(), "старая версия: перестроенный реестр сходится со счётчиками");
    t.step(10);
    ck(t.audit().isEmpty() && t.people.registry.audit(t).isEmpty(), "старая версия: после загрузки симуляция идёт, аудит пуст");
  }

  // ------------------------------------------------------------------ вспомогательные

  /** Склад/касса фракции, иначе вольные (как PersonRegistry.treasuryOf). */
  static Stock stockOfFaction(Simulation s, int faction) {
    if (faction >= 0 && faction < s.factions.size()) return s.factions.get(faction).stock;
    for (Group g : s.groups) if (g.isFree()) return g.stock;
    return s.factions.get(0).stock;
  }

  static String withVersion(String data, int v) {
    byte[] b = Base64.getDecoder().decode(data);
    b[0] = (byte) (v >>> 24); b[1] = (byte) (v >>> 16); b[2] = (byte) (v >>> 8); b[3] = (byte) v;
    return Base64.getEncoder().encodeToString(b);
  }

  /** Записи (со всеми полями и трофеями), кучи, архив, счётчик id и связи с ростером совпадают. */
  static boolean sameRegistry(PersonRegistry x, PersonRegistry y) {
    if (x.issued() != y.issued() || x.records.size() != y.records.size()
        || x.fieldLoot.size() != y.fieldLoot.size() || x.archive.size() != y.archive.size()) return false;
    for (int i = 0; i < x.records.size(); i++) {
      PersonRegistry.Record a = x.records.get(i), b = y.records.get(i);
      if (a.personId != b.personId || !Objects.equals(a.name, b.name) || !Objects.equals(a.nickname, b.nickname)
          || a.faction != b.faction || !Objects.equals(a.group, b.group) || a.role != b.role || a.state != b.state
          || a.node != b.node || a.sector != b.sector || a.bornDay != b.bornDay || a.personRef != b.personRef
          || a.exitBySync != b.exitBySync || !Arrays.equals(a.goods, b.goods) || a.money != b.money
          || a.deathDay != b.deathDay || !Objects.equals(a.deathCause, b.deathCause)) return false;
      if (a.personRef >= 0 && y.byPerson(a.personRef) != b) return false;
    }
    for (int i = 0; i < x.fieldLoot.size(); i++) {
      PersonRegistry.FieldLoot a = x.fieldLoot.get(i), b = y.fieldLoot.get(i);
      if (a.node != b.node || !Arrays.equals(a.goods, b.goods) || a.money != b.money
          || a.day != b.day || a.personId != b.personId) return false;
    }
    for (int i = 0; i < x.archive.size(); i++) {
      PersonRegistry.Archive a = x.archive.get(i), b = y.archive.get(i);
      if (a.personId != b.personId || !Objects.equals(a.name, b.name) || a.day != b.day
          || !Objects.equals(a.cause, b.cause)) return false;
    }
    return true;
  }

  static boolean sameBook(Ledger x, Ledger y) {
    return x.populationInitial == y.populationInitial && x.populationArrived == y.populationArrived
        && x.populationLeft == y.populationLeft && x.populationDied == y.populationDied
        && x.populationZombified == y.populationZombified;
  }
}