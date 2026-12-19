package ru.multitool.deco;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Денежные операции и действия разделов: покупка, продажа, ставки, договоры, налоги, суд. */
public final class Actions {

    public record CasinoResult(boolean win, long bet, long payout, double roll) {
    }

    private static final Random RANDOM = new Random();
    private static final Map<UUID, CasinoResult> LAST = new ConcurrentHashMap<>();

    private Actions() {
    }

    private static EconomyMod mod() {
        return EconomyMod.getInstance();
    }

    // ------------------------------------------------------------------ рынок

    public static String buy(ServerPlayer player, Item item, int amount) {
        PriceBook.Price price = mod().prices().get(item);
        if (price == null) return "&cЭтот предмет не продаётся.";
        if (amount <= 0) amount = 1;
        long cost = price.buy() * amount;
        if (mod().store().balance(player.getUUID()) < cost) {
            return "&cНе хватает алмазов: нужно " + Txt.b(cost);
        }
        if (!mod().store().withdraw(player.getUUID(), cost)) return "&cНе хватает алмазов.";
        give(player, new ItemStack(item, amount));
        return "&aКуплено &f" + amount + " × " + PriceBook.pretty(item) + " &aза &b" + Txt.b(cost);
    }

    public static long sellAll(ServerPlayer player, Item item) {
        PriceBook.Price price = mod().prices().get(item);
        if (price == null || price.sell() <= 0) return 0;
        int count = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || stack.getItem() != item) continue;
            count += stack.getCount();
            inventory.setItem(i, ItemStack.EMPTY);
        }
        if (count == 0) return 0;
        long earned = price.sell() * count;
        mod().store().add(player.getUUID(), player.getName().getString(), earned);
        mod().store().save();
        return earned;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    // ---------------------------------------------------------------- кошелёк

    public static String deposit(ServerPlayer player, int diamonds) {
        if (diamonds <= 0) return "&cНет алмазов для пополнения.";
        int removed = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && removed < diamonds; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.getItem() != Items.DIAMOND) continue;
            int take = Math.min(stack.getCount(), diamonds - removed);
            stack.shrink(take);
            if (stack.isEmpty()) inventory.setItem(i, ItemStack.EMPTY);
            removed += take;
        }
        if (removed == 0) return "&cНет алмазов для пополнения.";
        long units = (long) removed * Money.SCALE;
        mod().store().add(player.getUUID(), player.getName().getString(), units);
        mod().store().save();
        return "&aПополнено на &b" + Txt.b(units) + " &7(баланс: &b"
                + Txt.b(mod().store().balance(player.getUUID())) + "&7)";
    }

    public static String withdraw(ServerPlayer player, int diamonds) {
        if (diamonds <= 0) return "&cНужна сумма больше нуля.";
        long units = (long) diamonds * Money.SCALE;
        if (!mod().store().withdraw(player.getUUID(), units)) {
            return "&cНа счёте меньше: " + Txt.b(mod().store().balance(player.getUUID()));
        }
        give(player, new ItemStack(Items.DIAMOND, diamonds));
        mod().store().save();
        return "&bВыведено &f" + diamonds + " ♦ &7(остаток: &b"
                + Txt.b(mod().store().balance(player.getUUID())) + "&7)";
    }

    public static String transfer(ServerPlayer from, ServerPlayer to, long units) {
        if (to == null) return "&cИгрок уже вышел.";
        if (units <= 0) return "&cСумма должна быть больше нуля.";
        if (!mod().store().withdraw(from.getUUID(), units)) {
            return "&cНе хватает алмазов: на счёте " + Txt.b(mod().store().balance(from.getUUID()));
        }
        mod().store().add(to.getUUID(), to.getName().getString(), units);
        mod().store().save();
        to.sendSystemMessage(Txt.c("&a+" + Txt.b(units) + " &7от &f" + from.getName().getString()));
        return "&aПереведено &f" + Txt.b(units) + " &7игроку &f" + to.getName().getString();
    }

    // ----------------------------------------------------------------- казино

    public static String casino(ServerPlayer player, long bet) {
        Settings settings = mod().settings();
        if (!settings.casinoEnabled) return "&cКазино выключено.";
        if (bet < settings.minBet()) return "&cМинимальная ставка: " + Txt.b(settings.minBet());
        if (bet > settings.maxBet()) return "&cМаксимальная ставка: " + Txt.b(settings.maxBet());
        if (mod().court().isBankrupt(player.getUUID())) return "&cБанкротам ставки недоступны.";
        if (!mod().store().withdraw(player.getUUID(), bet)) {
            return "&cНе хватает алмазов: нужно " + Txt.b(bet);
        }

        double roll = RANDOM.nextDouble() * 100.0;
        boolean win = roll < settings.casinoWinChance;
        long payout = win ? Math.round(bet * settings.casinoPayout) : 0;
        if (win) mod().store().add(player.getUUID(), player.getName().getString(), payout);
        LAST.put(player.getUUID(), new CasinoResult(win, bet, payout, roll));
        mod().store().save();

        return win
                ? "&aПобеда! &7ставка &f" + Txt.b(bet) + "&7 → выплата &b" + Txt.b(payout)
                : "&cПроигрыш. &7ставка &f" + Txt.b(bet) + "&7, случайное число &f"
                + String.format(java.util.Locale.ROOT, "%.1f", roll);
    }

    public static CasinoResult lastCasino(UUID id) {
        return LAST.get(id);
    }

    // ---------------------------------------------------------------- договоры

    public static String contractOffer(ServerPlayer player, UUID partnerId, long amount) {
        var target = mod().server().getPlayerList().getPlayer(partnerId);
        if (target == null) return "&cИгрок уже вышел.";
        return mod().contracts().offer(player.getUUID(), player.getName().getString(),
                target.getUUID(), target.getName().getString(), amount);
    }

    public static String taxRun() {
        Taxes.Result result = mod().taxes().run();
        return "&6Налог: собрано &b" + Txt.b(result.total()) + " &6с " + result.payers() + " счёт(ов) в казну.";
    }

    public static String verdict(ServerPlayer judge, int caseId, boolean guilty) {
        if (!EconomyMod.isAdmin(judge)) return "&cВердикт выносит только администрация.";
        String error = mod().court().verdict(judge.getUUID(), caseId, guilty);
        if (error != null) return error;
        return guilty ? "&cДело #" + caseId + " признано виновным, штраф в казну."
                : "&aДело #" + caseId + " отклонено.";
    }
}
