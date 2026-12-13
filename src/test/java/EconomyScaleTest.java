import ru.stalkerzone.sim.*;
import ru.stalkerzone.economy.Prices;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * А58: единая шкала денег (docs/spec/loot-and-turnover.md §1). Проверяются соотношения, не абсолюты:
 * Good.base ← prices.json; жалованье покрывает ≥10% денежной нужды; награда контракта на артефакты
 * не меньше 2× прямой продажи того же товара; хранение не дороже 10% стоимости хранимого в сутки.
 */
public class EconomyScaleTest {
    static int f = 0;
    static void ck(boolean ok, String m) { System.out.println((ok ? "OK   " : "FAIL ") + m); if (!ok) f++; }

    public static void main(String[] a) throws Exception {
        // 1. Good.base ← prices.json: одна шкала для контрактов и прямой продажи
        Prices p = new Prices(Files.readString(Path.of("src/main/resources/data/stalkerzone/prices/prices.json")));
        String[] key = {"good_food", "good_parts", "good_ammo", "good_meds", "good_gear",
                "good_artifact", "good_materials", "good_proto", "good_ammo_pro", "good_gear_pro"};
        for (int i = 0; i < Good.ALL.length; i++) {
            Good g = Good.ALL[i];
            int want = p.of("stalkerzone:" + key[i]);
            ck(g.base == want, g.name() + ".base = prices.json: " + g.base + " (нужно " + want + ")");
        }

        // 2. жалованье / денежная нужда ≥ 10%: нужда = ремонт 150 + ночлег 80 = 230 ₽/день (спека §1).
        // Еда, патроны и медицина гарнизону идут в натуре со склада — в денежную нужду не входят.
        long need = 150 + 80;
        ck(Logistics.WAGE * 10 >= need, "жалованье " + Logistics.WAGE + " ₽/день ≥ 10% денежной нужды " + need + " ₽/день");

        // 3. награда контракта / прямая продажа того же товара ≥ 2× (принос артефактов, доска Кордона).
        // Берём только контракты, выставленные в текущий день: залог и цена скупки из одного момента,
        // рыночный дрейф не искажает соотношение. Касса заказчика пополняется через учёт (moneyMinted),
        // чтобы выдача заказов не упиралась в стартовый запас денег фракции.
        Simulation s = Scenarios.create("kordon_war", 7);
        Faction traders = s.traders();
        int checked = 0;
        for (int d = 0; d < 60 && checked < 3; d++) {
            if (traders.stock.money < 200000) {
                long add = 200000 - traders.stock.money;
                traders.stock.money += add;
                s.ledger.moneyMinted += add;
            }
            s.step();
            for (Contract c : s.contracts.list) {
                if (!c.active() || c.type != Contract.Type.FETCH_ARTIFACT || c.good != Good.ARTIFACT
                        || c.escrow <= 0 || c.created != s.day) continue;
                long direct = (long) c.qty * s.buyPrice(s.nodes.get(c.node), Good.ARTIFACT);
                ck(c.escrow >= 2 * direct, "контракт #" + c.id + ": награда " + c.escrow
                        + " ≥ 2× прямой продажи " + direct + " (" + c.qty + " шт.)");
                checked++;
            }
        }
        ck(checked > 0, "за 60 дней был контракт на принос артефактов для проверки (" + checked + " проверок)");

        // 4. хранение / стоимость хранимого ≤ 10%/сутки для ряда от 1000 ₽
        ck(NeutralBase.STORAGE_FEE * 10 <= 1000, "хранение " + NeutralBase.STORAGE_FEE
                + " ₽/сутки ≤ 10% стоимости ряда 1000 ₽");

        System.out.println(f == 0 ? "ALL OK" : "FAILED " + f);
        if (f > 0) System.exit(1);
    }
}