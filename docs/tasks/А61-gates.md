# А61. Ворота Зоны: все потоки через Южный блокпост

Автор: штаб, 13.12 · **Зависит от:** А58, А59 · **Спека:** `docs/spec/loot-and-turnover.md` §4
**Тест:** `src/test/java/ZoneZoneGateTest.java` (плоско)
**Файлы:** `sim/Logistics.java`, `sim/People.java`, `sim/GlobalMarket.java`, `sim/NeutralBase.java`, `sim/ContractBoard.java`, `sim/Ledger.java`

## Что сделать
1. Все 24 точки пересечения границы свести в один узел `SOUTH_POST` (2).
2. Каждый `imported`/`exported`/`moneyMinted`/`moneyBurned` проверяет "прошло через ворота".
3. `gatewayNode` остаётся `BIG_LAND` (3), но все потоки идут через `SOUTH_POST`.

## Готово, когда
- Все потоки привязаны к `SOUTH_POST`.
- `ZoneGateTest` зелёный: нет потоков мимо ворот.
- `audit()` сходится 365 дней.
- Отчёт "таможня за день" показывает все пересечения.

## Вне объёма
Шкала (А58), спреды (А59), хранение (А60).
