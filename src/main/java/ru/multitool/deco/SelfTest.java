package ru.multitool.deco;

import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/** Самопроверка при старте сервера: считает деньги, договоры, суд, налоги и ранги. */
final class SelfTest {

    private static int passed;
    private static int failed;

    private SelfTest() {
    }

    static void run(MinecraftServer server) {
        passed = 0;
        failed = 0;
        EconomyMod mod = EconomyMod.getInstance();
        try {
            money();
            prices(mod);
            contracts(mod);
            court(mod);
            taxes(mod);
            ranks(mod);
            phone(mod);
            legacy();
        } catch (Throwable t) {
            fail("исключение самопроверки: " + t);
            EconomyMod.LOG.error("Самопроверка упала", t);
        }
        String result = "SELF TEST: passed=" + passed + " failed=" + failed;
        EconomyMod.LOG.info(result);
        server.getPlayerList().broadcastSystemMessage(Txt.c("&8[" + result + "]"), false);
    }

    private static void money() {
        check(Money.units("1.5") == 150, "Money 1.5 = 150");
        check(Money.units("0,01") == 1, "Money 0,01 = 1");
        check(Money.fmt(1234).equals("12.34"), "fmt(1234) = 12.34");

        Store store = EconomyMod.getInstance().store();
        UUID id = UUID.nameUUIDFromBytes("selftest".getBytes());
        store.set(id, "Selftest", 0);
        store.add(id, "Selftest", 5_00);
        check(store.balance(id) == 500, "начисление 5.00 ♦");
        check(store.withdraw(id, 200), "списание 2.00 ♦");
        check(store.balance(id) == 300, "после списания 3.00 ♦");
        check(!store.withdraw(id, 10_000), "нельзя уйти в минус");
        store.set(id, "Selftest", 0);
    }

    private static void prices(EconomyMod mod) {
        check(mod.prices().catalog().size() > 800, "цен больше 800: " + mod.prices().catalog().size());
        int broken = 0;
        for (var item : mod.prices().catalog()) {
            PriceBook.Price price = mod.prices().get(item);
            if (price == null || price.buy() <= 0 || price.sell() <= 0 || price.sell() > price.buy()) broken++;
        }
        check(broken == 0, "у всех цен 0 < скупка ≤ рынок (нарушений: " + broken + ")");
        PriceBook.Price iron = mod.prices().get(
                net.minecraft.world.item.Items.IRON_INGOT);
        check(iron != null && iron.buy() > 0, "у железа есть цена");
    }

    private static void contracts(EconomyMod mod) {
        UUID author = UUID.nameUUIDFromBytes("selftest-author".getBytes());
        UUID partner = UUID.nameUUIDFromBytes("selftest-partner".getBytes());
        Store store = mod.store();
        store.set(author, "Автор", 100_00);
        store.set(partner, "Партнёр", 100_00);

        String error = mod.contracts().offer(author, "Автор", partner, "Партнёр", 20_00);
        check(error == null, "договор создаётся: " + error);
        var contract = mod.contracts().mine(author).stream()
                .filter(c -> c.author.equals(author)).findFirst().orElse(null);
        check(contract != null, "договор виден автору");
        if (contract == null) return;
        check(contract.penalty == 2_00, "неустойка 10% от 20.00 = 2.00");
        check(contract.termMinutes == mod.settings().termMinutes(), "срок из настроек");

        check(mod.contracts().accept(partner, contract.id) == null, "вторая сторона подписывает");
        check(contract.status == Contracts.Status.ACTIVE, "договор стал действующим");
        check(mod.contracts().confirm(author, contract.id) == null, "подтверждение автора");
        check(mod.contracts().confirm(partner, contract.id) == null, "подтверждение второй стороны");
        check(contract.status == Contracts.Status.CLOSED, "обе подписи закрывают договор");
        mod.contracts().delete(contract.id);
        store.set(author, "Автор", 0);
        store.set(partner, "Партнёр", 0);
    }

    private static void court(EconomyMod mod) {
        UUID plaintiff = UUID.nameUUIDFromBytes("selftest-plaintiff".getBytes());
        UUID defendant = UUID.nameUUIDFromBytes("selftest-defendant".getBytes());
        mod.store().set(plaintiff, "Истец", 0);
        mod.store().set(defendant, "Ответчик", 50_00);

        Contracts.Contract fake = new Contracts.Contract();
        fake.id = 99001;
        fake.author = plaintiff;
        fake.partner = defendant;
        fake.amount = 10_00;
        fake.penalty = 1_00;
        fake.dispute = "не отдал долг";
        mod.court().fromContract(fake, plaintiff);
        var filed = mod.court().forPlayer(defendant).stream()
                .filter(c -> c.defendant.equals(defendant) && c.status == Court.Status.OPEN)
                .findFirst().orElse(null);
        check(filed != null, "спор по договору создаёт дело");
        if (filed != null) {
            check(mod.court().verdict(UUID.nameUUIDFromBytes("judge".getBytes()), filed.id, true) == null,
                    "вердикт выносится");
            check(mod.court().isBankrupt(defendant), "виновный становится банкротом");
            check(mod.store().balance(defendant) == 49_00, "штраф списан с ответчика (1.00)");
            check(mod.court().treasury() >= 1_00, "штраф ушёл в казну");
        }
        if (filed != null) mod.court().removeCase(filed.id);
        mod.store().set(defendant, "Ответчик", 0);
        mod.store().set(plaintiff, "Истец", 0);
    }

    private static void taxes(EconomyMod mod) {
        UUID rich = UUID.nameUUIDFromBytes("selftest-rich".getBytes());
        mod.store().set(rich, "Богач", 100_00);
        long expected = mod.settings().tax(100_00);
        check(expected == 0, "с 100.00 при пороге 100 налога нет");
        mod.store().set(rich, "Богач", 1000_00);
        long tax = mod.settings().tax(1000_00);
        check(tax == 18_00, "налог 2% выше 100 с 1000.00 = 18.00 (получено: " + Txt.money(tax) + ")");
        mod.store().set(rich, "Богач", 0);
    }

    private static void ranks(EconomyMod mod) {
        check(mod.ranks().colorError("#00FFAA") == null, "HEX-цвет принимается");
        check(mod.ranks().colorError("&a") == null, "код &a принимается");
        check(mod.ranks().colorError("зелёный") != null, "слово вместо цвета отклоняется");

        String error = mod.ranks().create("SimVip", "#00FFAA", 5);
        check(error == null, "ранг создаётся: " + error);
        UUID id = UUID.nameUUIDFromBytes("selftest-rank".getBytes());
        check(mod.ranks().assign(id, "Тест", "simvip") == null, "ранг выдаётся");
        check(mod.ranks().has(id, "simvip"), "ранг числится за игроком");
        check(mod.ranks().assign(id, "Тест", "simvip") != null, "повторная выдача отклоняется");
        check(mod.ranks().chatPrefix(id).getString().contains("SimVip"), "префикс чата собирается");
        check(mod.ranks().delete("simvip") == null, "ранг удаляется");
        check(!mod.ranks().has(id, "simvip"), "после удаления ранга нет");
    }

    private static void phone(EconomyMod mod) {
        check(EconomyMod.PHONE != null, "предмет телефона зарегистрирован");
        var stack = ru.multitool.deco.phone.PhoneItem.create(ru.multitool.deco.phone.Texture.DEFAULT);
        check(ru.multitool.deco.phone.PhoneItem.isPhone(stack), "телефон узнаётся по предмету");
        check(ru.multitool.deco.phone.PhoneLock.SLOT == 8, "телефон закреплён на 9-м слоте хотбара");
        var texture = new ru.multitool.deco.phone.Texture(2, 3, 1);
        var custom = ru.multitool.deco.phone.PhoneItem.create(texture);
        check(ru.multitool.deco.phone.PhoneItem.textureOf(custom).equals(texture), "вид телефона сохраняется");
        check(mod.settings().casinoWinChance > 0 && mod.settings().casinoPayout > 1.0,
                "казино: шанс и выплата настроены");
        boolean hasUse = false;
        for (var method : ru.multitool.deco.phone.PhoneItem.class.getDeclaredMethods()) {
            if (method.getParameterCount() == 3 && method.getReturnType() == net.minecraft.world.InteractionResult.class) {
                hasUse = true;
                break;
            }
        }
        check(hasUse, "ПКМ по телефону открывает меню (обработчик use есть)");
        for (String id : new String[] { "wallet", "market", "buyer", "transfer", "contracts", "court",
                "taxes", "ranks", "casino", "look", "flappy", "vpn", "faceid", "youtube",
                "telegram", "facetime", "admin", "gos" }) {
            check(id.equals(PhoneService.appId(id)), "иконка открывает приложение: " + id);
        }
        check(PhoneService.giftCount() == 8, "в ТГ восемь подарков");
        check(PhoneService.giftPrice("teddy") == 15L, "мишка стоит 15 звёзд");
        check(PhoneService.giftPrice("crown") == 250L, "корона стоит 250 звёзд");
        check(PhoneService.giftPrice("nonsense") < 0L, "неизвестного подарка нет");
        check(PhoneService.starPackCount() == 4, "четыре пакета звёзд");
        check(PhoneService.starPriceOf(50L) == 2500L, "1 звезда = 0.50 алмаза (50★ = 25 ♦)");
        check(PhoneService.starPriceOf(1200L) == 60000L, "1200 звёзд стоят 600 алмазов");
    }

    private static void legacy() {
        var yaml = LegacyYaml.parse("taxes:\n  rate-percent: 2.5\n  threshold: \"100\"\ncasino:\n  enabled: false\n");
        check("2.5".equals(yaml.get("taxes.rate-percent")), "Старый YAML: числа читаются");
        check("100".equals(yaml.get("taxes.threshold")), "Старый YAML: кавычки снимаются");
        check("false".equals(yaml.get("casino.enabled")), "Старый YAML: секции собираются");
    }

    private static void check(boolean condition, String what) {
        if (condition) {
            passed++;
            EconomyMod.LOG.info("OK: {}", what);
        } else {
            fail(what);
        }
    }

    private static void fail(String what) {
        failed++;
        EconomyMod.LOG.warn("SELF FAIL: {}", what);
    }
}
