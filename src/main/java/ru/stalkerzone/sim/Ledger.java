package ru.stalkerzone.sim;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Учёт границ системы. Единственные места, где товары и деньги появляются или исчезают:
 * created (добыча, фермы, крафт), destroyed (еда, патроны, потери), imported / exported (Большая земля).
 * Инвариант (А52): склады + личные наборы («на людях») + кучи на поле = начальная + created
 * + imported - destroyed - exported. Выдача набора и гибель — внутренние переводы, границ не пересекают.
 */
public final class Ledger {
    public final long[] created = new long[Good.ALL.length];
    public final long[] destroyed = new long[Good.ALL.length];
    public final long[] imported = new long[Good.ALL.length];
    public final long[] exported = new long[Good.ALL.length];
    /** Деньги, пришедшие в Зону (экспорт артефактов и излишков). */
    public long moneyMinted;
    /** Деньги, ушедшие из Зоны (импорт, плата за вербовку). */
    public long moneyBurned;
    /**
     * Э1-17: приход из мира — добыча контейнеров мира (генерируется один раз, при первом открытии ящика игроком).
     * Попадает к игроку, а не на склады симуляции, поэтому в инвариант не входит; продажа торговцу — как обычно, imported.
     * А52: кучи на поле сюда НЕ входят — они учтены в Simulation.totals() через реестр (в сумме «в мире»).
     */
    public final long[] worldLoot = new long[Good.ALL.length];
    /** Э1-17: рубли (физические) из контейнеров мира. */
    public long worldRubles;
    /** Э8-10 (К16): книга мутантов — сколько родилось и погибло за историю мира. Отдельная книга: в инвариант audit() не входит. */
    public long mutantsBorn;
    public long mutantsDied;
    /**
     * Э6-01 (К3): книга населения — теневая книга реестра людей. А49 (v29): сохраняется секцией-хвостом
     * реестра ({@link #writePopulation}/{@link #readPopulation}); середина write/read не меняется. Инвариант:
     * Σ живых записей = populationInitial + populationArrived − populationLeft − populationDied.
     * Мёртвые и пропавшие записи — архив, в живую сумму не входят. Зомбировано — отдельный счёт
     * (люди в пути не получают записей), в инвариант не входит. Синтетические гибели выравнивания
     * sync входят в populationDied как учётное сведение, но помечены на записи (Record.exitBySync)
     * и не порождают наследство/worldLoot (К13).
     */
    public long populationInitial;
    public long populationArrived;
    public long populationLeft;
    public long populationDied;
    public long populationZombified;

    public void write(DataOutputStream out) throws IOException {
        for (long[] a : new long[][] {created, destroyed, imported, exported}) {
            for (long v : a) out.writeLong(v);
        }
        out.writeLong(moneyMinted);
        out.writeLong(moneyBurned);
        for (long v : worldLoot) out.writeLong(v); // v23
        out.writeLong(worldRubles);
        out.writeLong(mutantsBorn); // v24
        out.writeLong(mutantsDied);
    }

    public void read(DataInputStream in) throws IOException { read(in, Simulation.SAVE_VERSION); }

    public void read(DataInputStream in, int version) throws IOException {
        for (long[] a : new long[][] {created, destroyed, imported, exported}) {
            for (int i = 0; i < a.length; i++) a[i] = i < Good.readCount ? in.readLong() : 0;
        }
        moneyMinted = in.readLong();
        moneyBurned = in.readLong();
        if (version >= 23) {
            for (int i = 0; i < worldLoot.length; i++) worldLoot[i] = i < Good.readCount ? in.readLong() : 0;
            worldRubles = in.readLong();
        }
        if (version >= 24) {
            mutantsBorn = in.readLong();
            mutantsDied = in.readLong();
        }
    }

    /** А49 (v29): книга населения — часть секции-хвоста реестра (PersonRegistry.write/read). */
    public void writePopulation(DataOutputStream out) throws IOException {
        out.writeLong(populationInitial);
        out.writeLong(populationArrived);
        out.writeLong(populationLeft);
        out.writeLong(populationDied);
        out.writeLong(populationZombified);
    }

    public void readPopulation(DataInputStream in) throws IOException {
        populationInitial = in.readLong();
        populationArrived = in.readLong();
        populationLeft = in.readLong();
        populationDied = in.readLong();
        populationZombified = in.readLong();
    }
}
