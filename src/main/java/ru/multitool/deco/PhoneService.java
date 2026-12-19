package ru.multitool.deco;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import ru.multitool.deco.phone.PhoneItem;
import ru.multitool.deco.phone.PhoneLock;
import ru.multitool.deco.phone.Texture;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Приложения телефона: сервер считает состояние и действия, клиент рисует свои экраны. */
public final class PhoneService {

    private static final long VPN_PRICE = 100L;
    private static final long VPN_PERIOD = 24L * 60L * 60L * 1000L;
    private static final int MESSAGE_LIMIT = 600;
    private static final long[] STAR_PACKS = {50L, 150L, 500L, 1200L};
    private static final long STAR_UNIT = 50L;
    private static final long[] STAR_COSTS = {
            STAR_PACKS[0] * STAR_UNIT, STAR_PACKS[1] * STAR_UNIT,
            STAR_PACKS[2] * STAR_UNIT, STAR_PACKS[3] * STAR_UNIT};
    private static final long GOS_INCOME = 300L;
    private static final long GOS_STATEMENT = 100L;
    private static final long GOS_SLOT = 200L;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final EconomyMod mod;
    private final Map<UUID, View> views = new ConcurrentHashMap<>();
    private final Map<UUID, Long> vpnUntil = new java.util.HashMap<>();
    private final Map<UUID, Long> stars = new java.util.HashMap<>();
    private final List<Msg> messages = new ArrayList<>();
    private final List<SentGift> gifts = new ArrayList<>();
    private final List<Doc> docs = new ArrayList<>();
    private final java.util.Set<UUID> banned = new java.util.HashSet<>();
    private final Path socialFile = FabricLoader.getInstance().getConfigDir()
            .resolve("diamondeconomy").resolve("social.json");

    PhoneService(EconomyMod mod) {
        this.mod = mod;
        loadSocial();
    }

    private record Msg(String from, String to, String fromName, String text, long time, String kind) {
    }

    private record GiftItem(String id, String name, long price, int color) {
    }

    private record SentGift(String from, String to, String fromName, String gift, long time) {
    }

    private record Doc(String owner, String kind, String title, String body, long time) {
    }

    private static final List<GiftItem> GIFT_CATALOG = List.of(
            new GiftItem("teddy", "\u041C\u0438\u0448\u043A\u0430", 15L, 0xFFB07A4A),
            new GiftItem("cake", "\u0422\u043E\u0440\u0442", 25L, 0xFFF2A7C3),
            new GiftItem("flower", "\u0411\u0443\u043A\u0435\u0442", 35L, 0xFFE86A8A),
            new GiftItem("rocket", "\u0420\u0430\u043A\u0435\u0442\u0430", 50L, 0xFF7C93F5),
            new GiftItem("cup", "\u041A\u0443\u0431\u043E\u043A", 75L, 0xFFF5C542),
            new GiftItem("star", "\u0417\u0432\u0435\u0437\u0434\u0430", 100L, 0xFFFBBF24),
            new GiftItem("ring", "\u041A\u043E\u043B\u044C\u0446\u043E", 150L, 0xFF9BE3B4),
            new GiftItem("crown", "\u041A\u043E\u0440\u043E\u043D\u0430", 250L, 0xFFF59E0B));

    static final class View {
        String app = "home";
        String toast = "";
        String marketQuery = "";
        String marketCat = "all";
        String marketSort = "name";
        boolean marketStack;
        int marketPage;
        String transferId = "";
        String transferName = "";
        String bankMode = "deposit";
        String contractPartner = "";
        String tgPeer = "";
        String tgTab = "chats";
        String adminTarget = "";
        String gosResult = "";
        long amount = 0;
        long casinoBet = 100;
    }

    private void loadSocial() {
        try {
            if (!Files.exists(socialFile)) return;
            JsonObject root = JsonParser.parseString(Files.readString(socialFile, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("vpn")) {
                JsonObject vpn = root.getAsJsonObject("vpn");
                for (String key : vpn.keySet()) vpnUntil.put(UUID.fromString(key), vpn.get(key).getAsLong());
            }
            if (root.has("messages")) {
                for (var element : root.getAsJsonArray("messages")) {
                    JsonObject row = element.getAsJsonObject();
                    messages.add(new Msg(row.get("from").getAsString(), row.get("to").getAsString(),
                            row.get("name").getAsString(), row.get("text").getAsString(), row.get("time").getAsLong(),
                            row.has("kind") ? row.get("kind").getAsString() : "text"));
                }
            }
            if (root.has("stars")) {
                JsonObject saved = root.getAsJsonObject("stars");
                for (String key : saved.keySet()) stars.put(UUID.fromString(key), saved.get(key).getAsLong());
            }
            if (root.has("gifts")) {
                for (var element : root.getAsJsonArray("gifts")) {
                    JsonObject row = element.getAsJsonObject();
                    gifts.add(new SentGift(row.get("from").getAsString(), row.get("to").getAsString(),
                            row.get("name").getAsString(), row.get("gift").getAsString(), row.get("time").getAsLong()));
                }
            }
            if (root.has("banned")) {
                for (var element : root.getAsJsonArray("banned")) {
                    banned.add(UUID.fromString(element.getAsString()));
                }
            }
            if (root.has("docs")) {
                for (var element : root.getAsJsonArray("docs")) {
                    JsonObject row = element.getAsJsonObject();
                    docs.add(new Doc(row.get("owner").getAsString(), row.get("kind").getAsString(),
                            row.get("title").getAsString(), row.get("body").getAsString(), row.get("time").getAsLong()));
                }
            }
        } catch (RuntimeException | IOException ignored) {
        }
    }

    private void saveSocial() {
        JsonObject root = new JsonObject();
        JsonObject vpn = new JsonObject();
        vpnUntil.forEach((id, until) -> vpn.addProperty(id.toString(), until));
        root.add("vpn", vpn);
        JsonArray array = new JsonArray();
        for (Msg msg : messages) {
            JsonObject row = new JsonObject();
            row.addProperty("from", msg.from());
            row.addProperty("to", msg.to());
            row.addProperty("name", msg.fromName());
            row.addProperty("text", msg.text());
            row.addProperty("time", msg.time());
            row.addProperty("kind", msg.kind());
            array.add(row);
        }
        root.add("messages", array);

        JsonObject starSave = new JsonObject();
        stars.forEach((id, count) -> starSave.addProperty(id.toString(), count));
        root.add("stars", starSave);

        JsonArray giftSave = new JsonArray();
        for (SentGift gift : gifts) {
            JsonObject row = new JsonObject();
            row.addProperty("from", gift.from());
            row.addProperty("to", gift.to());
            row.addProperty("name", gift.fromName());
            row.addProperty("gift", gift.gift());
            row.addProperty("time", gift.time());
            giftSave.add(row);
        }
        root.add("gifts", giftSave);

        JsonArray banSave = new JsonArray();
        for (UUID id : banned) banSave.add(id.toString());
        root.add("banned", banSave);

        JsonArray docSave = new JsonArray();
        for (Doc doc : docs) {
            JsonObject row = new JsonObject();
            row.addProperty("owner", doc.owner());
            row.addProperty("kind", doc.kind());
            row.addProperty("title", doc.title());
            row.addProperty("body", doc.body());
            row.addProperty("time", doc.time());
            docSave.add(row);
        }
        root.add("docs", docSave);
        try {
            Util.writeAtomic(socialFile, root.toString());
        } catch (IOException ignored) {
        }
    }

    private static String timeOf(long millis) {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime().format(CLOCK);
    }

    // ------------------------------------------------------------------ вход

    public void open(ServerPlayer player) {
        View view = new View();
        views.put(player.getUUID(), view);
        send(player, view);
    }

    void handle(ServerPlayer player, String action, String arg) {
        View view = views.computeIfAbsent(player.getUUID(), id -> new View());
        view.toast = "";
        String value = arg == null ? "" : arg.trim();
        try {
            dispatch(player, view, action, value);
        } catch (RuntimeException wrong) {
            view.toast = "Не получилось: " + wrong.getMessage();
        }
        send(player, view);
    }

    private void dispatch(ServerPlayer player, View view, String action, String value) {
        switch (action) {
            case "open" -> {
                String next = appId(value);
                if ("admin".equals(next) && !isAdmin(player)) {
                    view.toast = "Только для админов";
                    next = "home";
                }
                view.app = next;
                view.tgPeer = "";
                view.amount = 0;
                view.contractPartner = "";
                view.transferId = "";
                view.toast = "";
            }
            case "back" -> view.app = "home";
            case "bank" -> {
                view.app = "bank";
                view.bankMode = value.isEmpty() ? "deposit" : value;
            }
            case "bank.do" -> {
                int whole = whole(value);
                if (whole <= 0) {
                    view.toast = "Сумма должна быть больше нуля";
                    return;
                }
                view.toast = "deposit".equals(view.bankMode)
                        ? Actions.deposit(player, whole)
                        : Actions.withdraw(player, whole);
            }
            case "transfer.pick" -> {
                ServerPlayer target = find(player, value);
                if (target == null) {
                    view.toast = "Игрок не в сети";
                    return;
                }
                view.transferId = target.getUUID().toString();
                view.transferName = target.getName().getString();
                view.app = "transfer.send";
            }
            case "transfer.send" -> {
                ServerPlayer target = find(player, view.transferId);
                if (target == null) {
                    view.toast = "Игрок не в сети";
                    view.app = "transfer";
                    return;
                }
                long units;
                try {
                    units = Money.units(value);
                } catch (RuntimeException wrong) {
                    view.toast = "Нужно число, например 2.5";
                    return;
                }
                view.toast = Actions.transfer(player, target, units);
                view.app = "wallet";
            }
            case "market.query" -> {
                view.marketQuery = value;
                view.marketPage = 0;
            }
            case "market.cat" -> {
                view.marketCat = value.isEmpty() ? "all" : value;
                view.marketPage = 0;
            }
            case "market.sort" -> {
                view.marketSort = value.isEmpty() ? "name" : value;
                view.marketPage = 0;
            }
            case "market.page" -> view.marketPage = Math.max(0, (int) number(value, 0));
            case "market.stack" -> {
                view.marketStack = !view.marketStack;
                view.toast = view.marketStack ? "\u041f\u043e\u043a\u0443\u043f\u043a\u0430 \u0441\u0442\u0430\u043a\u043e\u043c" : "\u041f\u043e\u043a\u0443\u043f\u043a\u0430 \u043f\u043e\u0448\u0442\u0443\u0447\u043d\u043e";
            }
            case "market.buy" -> {
                Item item = PriceBook.itemOf(value);
                if (item == null) {
                    view.toast = "Такого предмета нет";
                    return;
                }
                int count = 1;
                if (view.marketStack) {
                    count = Math.max(1, Math.min(64, new ItemStack(item).getMaxStackSize()));
                }
                view.toast = Actions.buy(player, item, count);
            }
            case "buyer.sell" -> {
                int slot = (int) number(value, -1);
                view.toast = sellSlot(player, slot);
            }
            case "casino.bet" -> view.casinoBet = Math.max(1, Money.units(value));
            case "casino.spin" -> view.toast = Actions.casino(player, view.casinoBet);
            case "contract.partner" -> {
                ServerPlayer target = find(player, value);
                if (target == null) {
                    view.toast = "Игрок не в сети";
                    return;
                }
                view.contractPartner = target.getUUID().toString();
            }
            case "contract.send" -> {
                if (view.contractPartner.isEmpty()) {
                    view.toast = "Выбери, с кем договор";
                    return;
                }
                long units = Money.units(value);
                UUID partner = UUID.fromString(view.contractPartner);
                view.toast = mod.contracts().offer(player.getUUID(), player.getName().getString(),
                        partner, nameOf(partner), units);
                view.contractPartner = "";
            }
            case "contract.accept" -> view.toast = mod.contracts().accept(player.getUUID(), (int) number(value, 0));
            case "contract.deny" -> view.toast = mod.contracts().deny(player.getUUID(), (int) number(value, 0));
            case "contract.withdraw" -> view.toast = mod.contracts().withdraw(player.getUUID(), (int) number(value, 0));
            case "contract.confirm" -> view.toast = mod.contracts().confirm(player.getUUID(), (int) number(value, 0));
            case "court.verdict" -> {
                int id = (int) number(part(value, 0), 0);
                boolean guilty = "guilty".equals(part(value, 1));
                view.toast = Actions.verdict(player, id, guilty);
            }
            case "taxes.run" -> view.toast = Actions.taxRun();
            case "ranks.assign" -> {
                UUID id = UUID.fromString(part(value, 0));
                String key = part(value, 1);
                Ranks.Rank rank = mod.ranks().byKey(key);
                if (rank == null) {
                    view.toast = "Такого ранга нет";
                    return;
                }
                view.toast = mod.ranks().assign(id, nameOf(id), key);
            }
            case "ranks.take" -> {
                UUID id = UUID.fromString(part(value, 0));
                view.toast = mod.ranks().unassign(id, part(value, 1));
            }
            case "look.bump" -> {
                Texture texture = texture(player);
                int delta = (int) number(part(value, 1), 0);
                Texture next = switch (part(value, 0)) {
                    case "hundreds" -> texture.bumpHundreds(delta);
                    case "units" -> texture.bumpUnits(delta);
                    default -> texture.bumpTens(delta);
                };
                mod.phoneLock().applyTexture(player, next);
            }
            case "vpn.pay" -> {
                long now = System.currentTimeMillis();
                long until = vpnUntil.getOrDefault(player.getUUID(), 0L);
                if (until > now) {
                    view.toast = "Уже оплачено до " + timeOf(until);
                    return;
                }
                if (!mod.store().withdraw(player.getUUID(), VPN_PRICE)) {
                    view.toast = "Нужен 1 алмаз на счёте";
                    return;
                }
                vpnUntil.put(player.getUUID(), now + VPN_PERIOD);
                saveSocial();
                view.toast = "VPN оплачен на сутки";
            }
            case "tg.open" -> {
                if (banned.contains(player.getUUID())) {
                    view.toast = "Вы забанены в ТГ";
                    return;
                }
                ServerPlayer peer = find(player, value);
                if (peer == null) {
                    view.toast = "Игрок не в сети";
                    return;
                }
                view.tgPeer = peer.getUUID().toString();
            }
            case "tg.back" -> view.tgPeer = "";
            case "tg.send" -> {
                if (banned.contains(player.getUUID())) {
                    view.toast = "Вы забанены в ТГ";
                    return;
                }
                if (view.tgPeer.isEmpty()) {
                    view.toast = "Выбери, кому писать";
                    return;
                }
                ServerPlayer peer = find(player, view.tgPeer);
                if (peer == null) {
                    view.toast = "Игрок не в сети";
                    return;
                }
                String text = value.length() > 120 ? value.substring(0, 120) : value;
                if (text.isBlank()) {
                    view.toast = "Пустое сообщение";
                    return;
                }
                messages.add(new Msg(player.getUUID().toString(), peer.getUUID().toString(),
                        player.getName().getString(), text, System.currentTimeMillis(), "text"));
                if (messages.size() > MESSAGE_LIMIT) {
                    messages.subList(0, messages.size() - MESSAGE_LIMIT).clear();
                }
                saveSocial();
            }
            case "tg.tab" -> {
                view.tgTab = switch (value) {
                    case "stars", "gifts" -> value;
                    default -> "chats";
                };
                if (!"chats".equals(view.tgTab)) view.tgPeer = "";
            }
            case "tg.stars.buy" -> {
                int index = (int) number(value, -1);
                if (index < 0 || index >= STAR_PACKS.length) return;
                long cost = STAR_COSTS[index];
                if (!mod.store().withdraw(player.getUUID(), cost)) {
                    view.toast = "Не хватает " + Money.fmt(cost) + " на счёте";
                    return;
                }
                UUID me = player.getUUID();
                stars.merge(me, STAR_PACKS[index], Long::sum);
                saveSocial();
                view.toast = "Куплено " + STAR_PACKS[index] + " \u2605";
            }
            case "tg.stars.send" -> {
                if (banned.contains(player.getUUID())) {
                    view.toast = "Вы забанены в ТГ";
                    return;
                }
                if (view.tgPeer.isEmpty()) {
                    view.toast = "Открой чат";
                    return;
                }
                long amount = whole(value);
                if (amount <= 0) {
                    view.toast = "Сколько звёзд?";
                    return;
                }
                UUID me = player.getUUID();
                long have = stars.getOrDefault(me, 0L);
                if (have < amount) {
                    view.toast = "Мало звёзд: есть " + have;
                    return;
                }
                stars.put(me, have - amount);
                stars.merge(UUID.fromString(view.tgPeer), amount, Long::sum);
                remember(new Msg(me.toString(), view.tgPeer, player.getName().getString(),
                        String.valueOf(amount), System.currentTimeMillis(), "stars"));
                saveSocial();
                view.toast = "\u2605 " + amount + " отправлено";
            }
            case "tg.gift" -> {
                if (banned.contains(player.getUUID())) {
                    view.toast = "Вы забанены в ТГ";
                    return;
                }
                if (view.tgPeer.isEmpty()) {
                    view.toast = "Открой чат";
                    return;
                }
                GiftItem gift = giftById(value);
                if (gift == null) return;
                UUID me = player.getUUID();
                long have = stars.getOrDefault(me, 0L);
                if (have < gift.price()) {
                    view.toast = "Мало звёзд: нужно " + gift.price();
                    return;
                }
                stars.put(me, have - gift.price());
                gifts.add(new SentGift(me.toString(), view.tgPeer, player.getName().getString(),
                        gift.id(), System.currentTimeMillis()));
                if (gifts.size() > MESSAGE_LIMIT) gifts.subList(0, gifts.size() - MESSAGE_LIMIT).clear();
                remember(new Msg(me.toString(), view.tgPeer, player.getName().getString(),
                        gift.name(), System.currentTimeMillis(), "gift:" + gift.id()));
                saveSocial();
                view.toast = gift.name() + " подарен";
            }
            case "gos.doc" -> {
                UUID me = player.getUUID();
                String time = timeOf(System.currentTimeMillis());
                String balance = Money.fmt(mod.store().balance(me));
                switch (value) {
                    case "income" -> {
                        if (!mod.store().withdraw(me, GOS_INCOME)) {
                            view.toast = "Нужно " + Money.fmt(GOS_INCOME) + " \u2666";
                            return;
                        }
                        String body = "Доход: " + balance + " \u2666. Выдана " + time + ".";
                        addDoc(me, "income", "Справка о доходах", body);
                        view.gosResult = body;
                        view.toast = "Справка готова";
                        saveSocial();
                    }
                    case "statement" -> {
                        if (!mod.store().withdraw(me, GOS_STATEMENT)) {
                            view.toast = "Нужно " + Money.fmt(GOS_STATEMENT) + " \u2666";
                            return;
                        }
                        String body = "Остаток на счёте: " + balance + " \u2666 на " + time + ".";
                        addDoc(me, "statement", "Выписка по счёту", body);
                        view.gosResult = body;
                        view.toast = "Выписка выдана";
                        saveSocial();
                    }
                    case "fines" -> {
                        long sum = finesOf(me);
                        view.gosResult = sum <= 0
                                ? "Штрафов нет. Проверено " + time + "."
                                : "\u0428\u0442\u0440\u0430\u0444\u043e\u0432 \u043d\u0430 " + Money.fmt(sum) + " \u2666";
                        view.toast = sum <= 0 ? "Штрафов нет" : "Есть штрафы: " + Money.fmt(sum) + " \u2666";
                    }
                    case "slot" -> {
                        if (!mod.store().withdraw(me, GOS_SLOT)) {
                            view.toast = "Нужно " + Money.fmt(GOS_SLOT) + " \u2666";
                            return;
                        }
                        int number = 1;
                        for (Doc row : docs) {
                            if (row.kind().equals("slot") && row.owner().equals(me.toString())) number++;
                        }
                        String body = "Приём сегодня в "
                                + timeOf(System.currentTimeMillis() + 2L * 3600L * 1000L) + ".";
                        addDoc(me, "slot", String.format("Талон №%03d", number), body);
                        view.gosResult = String.format("Талон №%03d. ", number) + body;
                        view.toast = "Записан на приём";
                        saveSocial();
                    }
                    default -> {
                    }
                }
            }
            case "admin.focus" -> {
                ServerPlayer target = find(player, value);
                view.adminTarget = target == null ? "" : target.getUUID().toString();
                if (target == null) view.toast = "Игрок не в сети";
            }
            case "admin.give", "admin.take" -> {
                if (!isAdmin(player)) return;
                ServerPlayer target = find(player, view.adminTarget);
                if (target == null) {
                    view.toast = "Выбери игрока";
                    return;
                }
                long units = whole(value) * Money.SCALE;
                if (units <= 0) {
                    view.toast = "Сумма больше нуля";
                    return;
                }
                if ("admin.give".equals(action)) {
                    mod.store().add(target.getUUID(), target.getName().getString(), units);
                    view.toast = "Начислено " + Money.fmt(units) + " \u2666 " + target.getName().getString();
                } else if (mod.store().withdraw(target.getUUID(), units)) {
                    view.toast = "Списано " + Money.fmt(units) + " \u2666";
                } else {
                    view.toast = "У игрока меньше";
                }
            }
            case "admin.stars" -> {
                if (!isAdmin(player)) return;
                ServerPlayer target = find(player, view.adminTarget);
                if (target == null) {
                    view.toast = "Выбери игрока";
                    return;
                }
                long amount = whole(value);
                if (amount <= 0) {
                    view.toast = "Сколько звёзд?";
                    return;
                }
                stars.merge(target.getUUID(), amount, Long::sum);
                saveSocial();
                view.toast = "\u2605 " + amount + " выдано " + target.getName().getString();
            }
            case "admin.ban", "admin.unban" -> {
                if (!isAdmin(player)) return;
                ServerPlayer target = find(player, view.adminTarget);
                if (target == null) {
                    view.toast = "Выбери игрока";
                    return;
                }
                if ("admin.ban".equals(action)) {
                    banned.add(target.getUUID());
                    view.toast = target.getName().getString() + " забанен в ТГ";
                } else {
                    banned.remove(target.getUUID());
                    view.toast = target.getName().getString() + " разбанен";
                }
                saveSocial();
            }
            default -> {
            }
        }
    }

    private void remember(Msg msg) {
        messages.add(msg);
        if (messages.size() > MESSAGE_LIMIT) {
            messages.subList(0, messages.size() - MESSAGE_LIMIT).clear();
        }
    }

    private static GiftItem giftById(String id) {
        for (GiftItem gift : GIFT_CATALOG) {
            if (gift.id().equals(id)) return gift;
        }
        return null;
    }

    static int giftCount() {
        return GIFT_CATALOG.size();
    }

    static long giftPrice(String id) {
        GiftItem gift = giftById(id);
        return gift == null ? -1L : gift.price();
    }

    static int starPackCount() {
        return STAR_PACKS.length;
    }

    static long starPriceOf(long amount) {
        for (int i = 0; i < STAR_PACKS.length; i++) {
            if (STAR_PACKS[i] == amount) return STAR_COSTS[i];
        }
        return -1L;
    }

    private String sellSlot(ServerPlayer player, int slot) {
        if (slot < 0 || slot >= player.getInventory().getContainerSize()) return "Нечего продавать";
        ItemStack stack = player.getInventory().getItem(slot);
        if (stack.isEmpty() || PhoneItem.isPhone(stack)) return "Нечего продавать";
        if (!mod.prices().tradable(stack)) return "Этот предмет не покупают";
        long payout = Actions.sellAll(player, stack.getItem());
        return "Скупщик заплатил " + Money.fmt(payout) + " \u2666";
    }

    private void send(ServerPlayer player, View view) {
        JsonObject json = build(player, view);
        ServerPlayNetworking.send(player, new PhoneStatePayload(view.app, json.toString()));
    }

    // ------------------------------------------------------------- состояния

    private JsonObject build(ServerPlayer player, View view) {
        JsonObject root = switch (view.app) {
            case "wallet" -> wallet(player);
            case "bank" -> bank(player, view);
            case "transfer" -> transfer(player, view);
            case "transfer.send" -> transferSend(player, view);
            case "market" -> market(player, view);
            case "buyer" -> buyer(player);
            case "casino" -> casino(player, view);
            case "contracts" -> contracts(player, view);
            case "court" -> court(player);
            case "taxes" -> taxes(player);
            case "ranks" -> ranks(player);
            case "look" -> look(player);
            case "flappy" -> base("flappy", "\u0424\u043B\u0430\u043F\u043F\u0438", "#22C55E");
            case "vpn" -> vpn(player);
            case "faceid" -> {
                JsonObject json = base("faceid", "Face ID", "#38BDF8");
                json.addProperty("name", player.getName().getString());
                yield json;
            }
            case "youtube" -> base("youtube", "\u0412\u0438\u0434\u0435\u043E", "#EF4444");
            case "telegram" -> telegram(player, view);
            case "gos" -> gosuslugi(player, view);
            case "facetime" -> facetime(player);
            case "admin" -> admin(player, view);
            default -> home(player);
        };
        if (!view.toast.isEmpty()) root.addProperty("toast", view.toast);
        return root;
    }

    private JsonObject base(String app, String title, String accent) {
        JsonObject json = new JsonObject();
        json.addProperty("app", app);
        json.addProperty("title", title);
        json.addProperty("accent", accent);
        return json;
    }

    private JsonObject home(ServerPlayer player) {
        JsonObject json = base("home", "Телефон", "#5B8CFF");
        json.addProperty("name", player.getName().getString());
        json.addProperty("balance", Money.fmt(mod.store().balance(player.getUUID())));
        JsonArray apps = new JsonArray();
        apps.add(app("wallet", "\u041A\u043E\u0448\u0435\u043B\u0451\u043A", "#5B8CFF", "wallet"));
        apps.add(app("market", "\u0420\u044B\u043D\u043E\u043A", "#34D399", "market"));
        apps.add(app("buyer", "\u0421\u043A\u0443\u043F\u0449\u0438\u043A", "#22D3EE", "buyer"));
        apps.add(app("transfer", "\u041F\u0435\u0440\u0435\u0432\u043E\u0434", "#A78BFA", "transfer"));
        apps.add(app("contracts", "\u0414\u043E\u0433\u043E\u0432\u043E\u0440\u044B", "#F472B6", "contracts"));
        apps.add(app("court", "\u0421\u0443\u0434", "#FB7185", "court"));
        apps.add(app("taxes", "\u041D\u0430\u043B\u043E\u0433\u0438", "#FBBF24", "taxes"));
        apps.add(app("ranks", "\u0420\u0430\u043D\u0433\u0438", "#F59E0B", "ranks"));
        apps.add(app("casino", "\u041A\u0430\u0437\u0438\u043D\u043E", "#EF4444", "casino"));
        apps.add(app("look", "\u0412\u0438\u0434", "#94A3B8", "look"));
        apps.add(app("flappy", "\u0424\u043B\u0430\u043F\u043F\u0438", "#22C55E", "flappy"));
        apps.add(app("vpn", "VPN", "#14B8A6", "vpn"));
        apps.add(app("faceid", "Face ID", "#38BDF8", "faceid"));
        apps.add(app("youtube", "\u0412\u0438\u0434\u0435\u043E", "#EF4444", "youtube"));
        apps.add(app("telegram", "\u0422\u0413", "#29A9EB", "telegram"));
        apps.add(app("facetime", "FaceTime", "#3BD07A", "facetime"));
        apps.add(app("gos", "\u0413\u043e\u0441\u0443\u0441\u043b\u0443\u0433\u0438", "#2B6BE4", "gos"));
        if (isAdmin(player)) {
            apps.add(app("admin", "\u0410\u0434\u043c\u0438\u043d", "#EF4444", "admin"));
        }
        json.add("apps", apps);
        json.addProperty("vpnUntil", vpnUntil.getOrDefault(player.getUUID(), 0L));
        EconomyMod.LOG.info("phone home: apps=" + apps.size() + " name=" + player.getName().getString());
        return json;
    }

    private JsonObject vpn(ServerPlayer player) {
        JsonObject json = base("vpn", "VPN", "#14B8A6");
        long until = vpnUntil.getOrDefault(player.getUUID(), 0L);
        json.addProperty("until", until);
        json.addProperty("untilText", until > System.currentTimeMillis() ? timeOf(until) : "");
        json.addProperty("price", Money.fmt(VPN_PRICE));
        json.addProperty("balance", Money.fmt(mod.store().balance(player.getUUID())));
        return json;
    }

    private JsonObject telegram(ServerPlayer player, View view) {
        JsonObject json = base("telegram", "\u0422\u0413", "#29A9EB");
        String me = player.getUUID().toString();
        json.addProperty("tab", view.tgTab);
        json.addProperty("stars", stars.getOrDefault(player.getUUID(), 0L));
        json.addProperty("tgBanned", banned.contains(player.getUUID()));

        JsonArray packs = new JsonArray();
        for (int i = 0; i < STAR_PACKS.length; i++) {
            JsonObject row = new JsonObject();
            row.addProperty("i", i);
            row.addProperty("stars", STAR_PACKS[i]);
            row.addProperty("cost", Money.fmt(STAR_COSTS[i]));
            row.addProperty("can", mod.store().balance(player.getUUID()) >= STAR_COSTS[i]);
            packs.add(row);
        }
        json.add("packs", packs);

        JsonArray catalog = new JsonArray();
        for (GiftItem gift : GIFT_CATALOG) {
            JsonObject row = new JsonObject();
            row.addProperty("id", gift.id());
            row.addProperty("name", gift.name());
            row.addProperty("price", gift.price());
            row.addProperty("color", String.format("#%06X", gift.color() & 0xFFFFFF));
            row.addProperty("can", stars.getOrDefault(player.getUUID(), 0L) >= gift.price());
            catalog.add(row);
        }
        json.add("catalog", catalog);

        JsonArray box = new JsonArray();
        for (SentGift gift : gifts) {
            boolean mine = gift.from().equals(me);
            boolean theirs = gift.to().equals(me);
            if (!mine && !theirs) continue;
            JsonObject row = new JsonObject();
            row.addProperty("gift", gift.gift());
            row.addProperty("name", giftName(gift.gift()));
            row.addProperty("color", String.format("#%06X", giftColor(gift.gift()) & 0xFFFFFF));
            row.addProperty("mine", mine);
            row.addProperty("peer", nameOf(UUID.fromString(mine ? gift.to() : gift.from())));
            row.addProperty("time", timeOf(gift.time()));
            box.add(row);
        }
        json.add("gifts", box);

        if ("gifts".equals(view.tgTab) || "stars".equals(view.tgTab)) return json;

        if (view.tgPeer.isEmpty()) {
            JsonArray contacts = new JsonArray();
            for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
                if (online == player) continue;
                JsonObject row = new JsonObject();
                row.addProperty("id", online.getUUID().toString());
                row.addProperty("name", online.getName().getString());
                row.addProperty("last", lastLine(me, online.getUUID().toString()));
                row.addProperty("gifts", giftsCount(me, online.getUUID().toString()));
                contacts.add(row);
            }
            json.add("contacts", contacts);
            return json;
        }
        json.addProperty("peer", view.tgPeer);
        json.addProperty("peerName", nameOf(UUID.fromString(view.tgPeer)));
        JsonArray rows = new JsonArray();
        for (Msg msg : messages) {
            boolean mine = msg.from().equals(me) && msg.to().equals(view.tgPeer);
            boolean theirs = msg.from().equals(view.tgPeer) && msg.to().equals(me);
            if (!mine && !theirs) continue;
            JsonObject row = new JsonObject();
            row.addProperty("mine", mine);
            row.addProperty("text", msg.text());
            row.addProperty("kind", msg.kind());
            if (msg.kind().startsWith("gift:")) {
                String id = msg.kind().substring(5);
                row.addProperty("gift", id);
                row.addProperty("color", String.format("#%06X", giftColor(id) & 0xFFFFFF));
            }
            row.addProperty("time", timeOf(msg.time()));
            rows.add(row);
        }
        json.add("messages", rows);
        return json;
    }

    private static String giftName(String id) {
        GiftItem gift = giftById(id);
        return gift == null ? id : gift.name();
    }

    private static int giftColor(String id) {
        GiftItem gift = giftById(id);
        return gift == null ? 0xFF9FB0C4 : gift.color();
    }

    private int giftsCount(String me, String peer) {
        int count = 0;
        for (SentGift gift : gifts) {
            if ((gift.from().equals(me) && gift.to().equals(peer)) || (gift.from().equals(peer) && gift.to().equals(me))) {
                count++;
            }
        }
        return count;
    }

    private String lastLine(String me, String peer) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            Msg msg = messages.get(i);
            boolean mine = msg.from().equals(me) && msg.to().equals(peer);
            boolean theirs = msg.from().equals(peer) && msg.to().equals(me);
            if (!mine && !theirs) continue;
            String text = msg.text();
            if (text.length() > 22) text = text.substring(0, 22) + "\u2026";
            return (mine ? "\u0412\u044B: " : "") + text;
        }
        return "\u041D\u0435\u0442 \u0441\u043E\u043E\u0431\u0449\u0435\u043D\u0438\u0439";
    }

    private JsonObject facetime(ServerPlayer player) {
        JsonObject json = base("facetime", "FaceTime", "#3BD07A");
        JsonArray contacts = new JsonArray();
        for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
            if (online == player) continue;
            JsonObject row = new JsonObject();
            row.addProperty("id", online.getUUID().toString());
            row.addProperty("name", online.getName().getString());
            contacts.add(row);
        }
        json.add("contacts", contacts);
        return json;
    }

    private JsonObject admin(ServerPlayer player, View view) {
        JsonObject json = base("admin", "\u0410\u0434\u043c\u0438\u043d", "#EF4444");
        if (!isAdmin(player)) {
            json.addProperty("denied", true);
            return json;
        }
        JsonArray players = new JsonArray();
        for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
            JsonObject row = new JsonObject();
            row.addProperty("id", online.getUUID().toString());
            row.addProperty("name", online.getName().getString());
            row.addProperty("balance", Money.fmt(mod.store().balance(online.getUUID())));
            row.addProperty("stars", stars.getOrDefault(online.getUUID(), 0L));
            row.addProperty("banned", banned.contains(online.getUUID()));
            players.add(row);
        }
        json.add("players", players);

        ServerPlayer target = find(player, view.adminTarget);
        json.addProperty("targetId", target == null ? "" : target.getUUID().toString());
        json.addProperty("target", target == null ? "\u2014" : target.getName().getString());
        json.addProperty("targetBalance", target == null ? "0.00" : Money.fmt(mod.store().balance(target.getUUID())));
        json.addProperty("targetStars", target == null ? 0L : stars.getOrDefault(target.getUUID(), 0L));
        json.addProperty("targetBanned", target != null && banned.contains(target.getUUID()));
        return json;
    }

    private static boolean isAdmin(ServerPlayer player) {
        return EconomyMod.isAdmin(player);
    }

    private static JsonObject app(String id, String name, String accent, String icon) {
        JsonObject app = new JsonObject();
        app.addProperty("id", id);
        app.addProperty("name", name);
        app.addProperty("accent", accent);
        app.addProperty("icon", icon);
        return app;
    }

    private long finesOf(UUID id) {
        long sum = 0;
        for (Court.Case row : mod.court().forPlayer(id)) {
            if (row.defendant != null && row.defendant.equals(id) && row.guilty) sum += row.fine;
        }
        return sum;
    }

    private void addDoc(UUID owner, String kind, String title, String body) {
        docs.add(new Doc(owner.toString(), kind, title, body, System.currentTimeMillis()));
        if (docs.size() > 200) docs.subList(0, docs.size() - 200).clear();
    }

    private JsonObject gosuslugi(ServerPlayer player, View view) {
        UUID me = player.getUUID();
        JsonObject json = base("gos", "Госуслуги", "#2B6BE4");
        String name = player.getName().getString();
        String digits = me.toString().replace("-", "").toUpperCase(Locale.ROOT);
        json.addProperty("citizen", name);
        json.addProperty("number", "№ " + digits.substring(0, 4) + "-" + digits.substring(4, 10));
        json.addProperty("balance", Money.fmt(mod.store().balance(me)));
        json.addProperty("fines", Money.fmt(finesOf(me)));
        boolean bankrupt = mod.court().isBankrupt(me);
        json.addProperty("status", bankrupt ? "банкрот" : "активен");
        json.addProperty("statusBad", bankrupt);
        json.addProperty("statusNote", bankrupt ? "осталось " + mod.court().bankruptDaysLeft(me) + " дн." : "");
        json.addProperty("result", view.gosResult);

        JsonArray services = new JsonArray();
        services.add(gosService("income", "Справка о доходах", GOS_INCOME, "баланс и счёт"));
        services.add(gosService("statement", "Выписка по счёту", GOS_STATEMENT, "остаток на сейчас"));
        services.add(gosService("fines", "Проверка штрафов", 0L, "дела суда"));
        services.add(gosService("slot", "Запись на приём", GOS_SLOT, "талон на сегодня"));
        json.add("services", services);

        JsonArray list = new JsonArray();
        for (int i = docs.size() - 1; i >= 0 && list.size() < 6; i--) {
            Doc doc = docs.get(i);
            if (!doc.owner().equals(me.toString())) continue;
            JsonObject row = new JsonObject();
            row.addProperty("title", doc.title());
            row.addProperty("body", doc.body());
            row.addProperty("time", timeOf(doc.time()));
            list.add(row);
        }
        json.add("docs", list);
        return json;
    }

    private static JsonObject gosService(String id, String name, long fee, String note) {
        JsonObject row = new JsonObject();
        row.addProperty("id", id);
        row.addProperty("name", name);
        row.addProperty("fee", fee <= 0 ? "бесплатно" : Money.fmt(fee) + " \u2666");
        row.addProperty("free", fee <= 0);
        row.addProperty("note", note);
        return row;
    }

    private JsonObject wallet(ServerPlayer player) {
        JsonObject json = base("wallet", "\u041A\u043E\u0448\u0435\u043B\u0451\u043A", "#5B8CFF");
        json.addProperty("balance", Money.fmt(mod.store().balance(player.getUUID())));
        json.addProperty("have", diamonds(player));
        return json;
    }

    private JsonObject bank(ServerPlayer player, View view) {
        boolean deposit = !"withdraw".equals(view.bankMode);
        JsonObject json = base("bank", deposit ? "\u041F\u043E\u043F\u043E\u043B\u043D\u0435\u043D\u0438\u0435" : "\u0412\u044B\u0432\u043E\u0434",
                deposit ? "#34D399" : "#5B8CFF");
        json.addProperty("mode", deposit ? "deposit" : "withdraw");
        json.addProperty("balance", Money.fmt(mod.store().balance(player.getUUID())));
        json.addProperty("have", deposit ? diamonds(player) : (int) (mod.store().balance(player.getUUID()) / Money.SCALE));
        JsonArray presets = new JsonArray();
        for (int preset : new int[]{1, 5, 10, 32, 64}) presets.add(preset);
        json.add("presets", presets);
        return json;
    }

    private JsonObject transfer(ServerPlayer player, View view) {
        JsonObject json = base("transfer", "\u041F\u0435\u0440\u0435\u0432\u043E\u0434", "#A78BFA");
        json.addProperty("step", "pick");
        json.addProperty("balance", Money.fmt(mod.store().balance(player.getUUID())));
        JsonArray players = new JsonArray();
        for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
            if (online == player) continue;
            JsonObject row = new JsonObject();
            row.addProperty("id", online.getUUID().toString());
            row.addProperty("name", online.getName().getString());
            row.addProperty("online", true);
            players.add(row);
        }
        json.add("players", players);
        return json;
    }

    private JsonObject transferSend(ServerPlayer player, View view) {
        JsonObject json = base("transfer", "\u041F\u0435\u0440\u0435\u0432\u043E\u0434", "#A78BFA");
        json.addProperty("step", "send");
        json.addProperty("target", view.transferName);
        json.addProperty("targetId", view.transferId);
        json.addProperty("balance", Money.fmt(mod.store().balance(player.getUUID())));
        return json;
    }

    private JsonObject market(ServerPlayer player, View view) {
        List<Item> items = marketItems(view);
        int perPage = 36;
        int pages = Math.max(1, (items.size() + perPage - 1) / perPage);
        int page = Math.max(0, Math.min(view.marketPage, pages - 1));

        JsonObject json = base("market", "\u0420\u044B\u043D\u043E\u043A", "#34D399");
        json.addProperty("query", view.marketQuery);
        json.addProperty("cat", view.marketCat);
        json.addProperty("sort", view.marketSort);
        json.addProperty("stackMode", view.marketStack);
        json.addProperty("page", page);
        json.addProperty("pages", pages);
        json.addProperty("total", items.size());
        json.addProperty("balance", Money.fmt(mod.store().balance(player.getUUID())));
        JsonArray cats = new JsonArray();
        String[][] catList = {{"all", "\u0432\u0441\u0451"}, {"blocks", "\u0431\u043b\u043e\u043a\u0438"},
                {"res", "\u0440\u0435\u0441\u0443\u0440\u0441\u044b"}, {"food", "\u0435\u0434\u0430"},
                {"gear", "\u0441\u043d\u0430\u0440\u044f\u0436\u0435\u043d\u0438\u0435"}};
        for (String[] cat : catList) {
            JsonObject row = new JsonObject();
            row.addProperty("id", cat[0]);
            row.addProperty("name", cat[1]);
            cats.add(row);
        }
        json.add("cats", cats);
        JsonArray list = new JsonArray();
        int from = page * perPage;
        for (int i = 0; i < perPage && from + i < items.size(); i++) {
            Item item = items.get(from + i);
            PriceBook.Price price = mod.prices().get(item);
            if (price == null) continue;
            JsonObject row = new JsonObject();
            row.addProperty("key", PriceBook.keyOf(item));
            row.addProperty("name", PriceBook.pretty(item));
            row.addProperty("buy", Money.fmt(price.buy()));
            row.addProperty("sell", Money.fmt(price.sell()));
            int stack = Math.min(64, new ItemStack(item).getMaxStackSize());
            row.addProperty("stack", stack);
            row.addProperty("stackBuy", Money.fmt(price.buy() * stack));
            list.add(row);
        }
        json.add("items", list);
        return json;
    }

    private List<Item> marketItems(View view) {
        List<Item> out = new ArrayList<>();
        String needle = view.marketQuery == null ? "" : view.marketQuery.toLowerCase(Locale.ROOT);
        for (Item item : mod.prices().catalog()) {
            if (!inCat(item, view.marketCat)) continue;
            if (!needle.isEmpty() && !PriceBook.pretty(item).toLowerCase(Locale.ROOT).contains(needle)) continue;
            out.add(item);
        }
        Comparator<Item> byName = Comparator.comparing(PriceBook::pretty);
        Comparator<Item> byPrice = Comparator.<Item>comparingLong(item -> {
            PriceBook.Price price = mod.prices().get(item);
            return price == null ? 0 : price.buy();
        });
        switch (view.marketSort) {
            case "cheap" -> out.sort(byPrice.thenComparing(byName));
            case "pricey" -> out.sort(byPrice.reversed().thenComparing(byName));
            default -> out.sort(byName);
        }
        return out;
    }

    private static boolean inCat(Item item, String cat) {
        String key = PriceBook.keyOf(item);
        String path = key;
        return switch (cat) {
            case "blocks" -> path.contains("stone") || path.contains("planks") || path.contains("block")
                    || path.contains("brick") || path.contains("glass");
            case "res" -> path.contains("ingot") || path.contains("nugget") || path.contains("raw_")
                    || path.contains("coal") || path.contains("diamond") || path.contains("emerald")
                    || path.contains("redstone") || path.contains("lapis") || path.contains("quartz");
            case "food" -> path.contains("bread") || path.contains("apple") || path.contains("carrot")
                    || path.contains("potato") || path.contains("beef") || path.contains("pork")
                    || path.contains("chicken") || path.contains("fish") || path.contains("melon");
            case "gear" -> path.contains("helmet") || path.contains("chestplate") || path.contains("leggings")
                    || path.contains("boots") || path.contains("sword") || path.contains("pickaxe")
                    || path.contains("axe") || path.contains("shovel") || path.contains("bow");
            default -> true;
        };
    }

    private JsonObject buyer(ServerPlayer player) {
        JsonObject json = base("buyer", "\u0421\u043A\u0443\u043F\u0449\u0438\u043A", "#22D3EE");
        JsonArray list = new JsonArray();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty() || PhoneItem.isPhone(stack)) continue;
            if (!mod.prices().tradable(stack)) continue;
            PriceBook.Price price = mod.prices().get(stack.getItem());
            if (price == null) continue;
            JsonObject row = new JsonObject();
            row.addProperty("slot", i);
            row.addProperty("key", PriceBook.keyOf(stack.getItem()));
            row.addProperty("name", PriceBook.pretty(stack.getItem()));
            row.addProperty("count", stack.getCount());
            row.addProperty("sell", Money.fmt(price.sell() * stack.getCount()));
            list.add(row);
        }
        json.add("items", list);
        json.addProperty("balance", Money.fmt(mod.store().balance(player.getUUID())));
        return json;
    }

    private JsonObject casino(ServerPlayer player, View view) {
        JsonObject json = base("casino", "\u041A\u0430\u0437\u0438\u043D\u043E", "#EF4444");
        Settings settings = mod.settings();
        json.addProperty("min", Money.fmt(settings.minBet()));
        json.addProperty("max", Money.fmt(settings.maxBet()));
        json.addProperty("payout", settings.casinoPayout);
        json.addProperty("chance", settings.casinoWinChance);
        json.addProperty("bet", Money.fmt(view.casinoBet));
        json.addProperty("balance", Money.fmt(mod.store().balance(player.getUUID())));
        Actions.CasinoResult last = Actions.lastCasino(player.getUUID());
        if (last != null) {
            JsonObject result = new JsonObject();
            result.addProperty("win", last.win());
            result.addProperty("bet", Money.fmt(last.bet()));
            result.addProperty("payout", Money.fmt(last.payout()));
            json.add("last", result);
        }
        return json;
    }

    private JsonObject contracts(ServerPlayer player, View view) {
        JsonObject json = base("contracts", "\u0414\u043E\u0433\u043E\u0432\u043E\u0440\u044B", "#F472B6");
        JsonArray list = new JsonArray();
        for (Contracts.Contract contract : mod.contracts().mine(player.getUUID())) {
            UUID other = contract.author.equals(player.getUUID()) ? contract.partner : contract.author;
            JsonObject row = new JsonObject();
            row.addProperty("id", contract.id);
            row.addProperty("amount", Money.fmt(contract.amount));
            row.addProperty("status", contract.status.name().toLowerCase(Locale.ROOT));
            row.addProperty("statusText", statusText(contract.status));
            row.addProperty("partner", nameOf(other));
            row.addProperty("role", contract.author.equals(player.getUUID()) ? "author" : "partner");
            row.addProperty("mine", contract.author.equals(player.getUUID()));
            row.addProperty("signed", contract.author.equals(player.getUUID())
                    ? contract.doneAuthor : contract.donePartner);
            list.add(row);
        }
        json.add("items", list);
        json.addProperty("draft", view.contractPartner);
        json.addProperty("draftName", view.contractPartner.isEmpty() ? "" : nameOf(UUID.fromString(view.contractPartner)));
        JsonArray players = new JsonArray();
        for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
            if (online == player) continue;
            JsonObject row = new JsonObject();
            row.addProperty("id", online.getUUID().toString());
            row.addProperty("name", online.getName().getString());
            players.add(row);
        }
        json.add("players", players);
        return json;
    }

    private static String statusText(Contracts.Status status) {
        return switch (status) {
            case OFFERED -> "\u0436\u0434\u0451\u0442 \u043f\u043e\u0434\u043f\u0438\u0441\u0438";
            case ACTIVE -> "\u0430\u043a\u0442\u0438\u0432\u0435\u043d";
            case EXPIRED -> "\u043f\u0440\u043e\u0441\u0440\u043e\u0447\u0435\u043d";
            case CLOSED -> "\u0438\u0441\u043f\u043e\u043b\u043d\u0435\u043d";
            case DISPUTED -> "\u0441\u043f\u043e\u0440";
            default -> "\u0437\u0430\u043a\u0440\u044b\u0442";
        };
    }

    private JsonObject court(ServerPlayer player) {
        JsonObject json = base("court", "\u0421\u0443\u0434", "#FB7185");
        JsonArray list = new JsonArray();
        for (Court.Case courtCase : mod.court().open()) {
            JsonObject row = new JsonObject();
            row.addProperty("id", courtCase.id);
            row.addProperty("contract", courtCase.contractId);
            row.addProperty("plaintiff", nameOf(courtCase.plaintiff));
            row.addProperty("defendant", nameOf(courtCase.defendant));
            row.addProperty("reason", courtCase.reason);
            row.addProperty("status", courtCase.status.name().toLowerCase(Locale.ROOT));
            row.addProperty("fine", Money.fmt(courtCase.fine));
            list.add(row);
        }
        json.add("cases", list);
        json.addProperty("judge", EconomyMod.isAdmin(player));
        json.addProperty("treasury", Money.fmt(mod.court().treasury()));
        return json;
    }

    private JsonObject taxes(ServerPlayer player) {
        JsonObject json = base("taxes", "\u041D\u0430\u043B\u043E\u0433\u0438", "#FBBF24");
        json.addProperty("rate", mod.settings().taxRatePercent);
        json.addProperty("threshold", Money.fmt(Math.round(mod.settings().taxThreshold * Money.SCALE)));
        json.addProperty("period", mod.settings().taxPeriodHours);
        json.addProperty("treasury", Money.fmt(mod.court().treasury()));
        json.addProperty("next", mod.taxes().nextRunText());
        json.addProperty("admin", EconomyMod.isAdmin(player));
        return json;
    }

    private JsonObject ranks(ServerPlayer player) {
        JsonObject json = base("ranks", "\u0420\u0430\u043D\u0433\u0438", "#F59E0B");
        JsonArray list = new JsonArray();
        for (Ranks.Rank rank : mod.ranks().all()) {
            JsonObject row = new JsonObject();
            row.addProperty("key", rank.key());
            row.addProperty("name", rank.name);
            row.addProperty("color", rank.color);
            row.addProperty("priority", rank.priority);
            row.addProperty("holders", mod.ranks().holders(rank.key()));
            row.addProperty("mine", mod.ranks().has(player.getUUID(), rank.key()));
            list.add(row);
        }
        json.add("items", list);
        json.addProperty("admin", EconomyMod.isAdmin(player));
        return json;
    }

    private JsonObject look(ServerPlayer player) {
        Texture texture = texture(player);
        JsonObject json = base("look", "\u0412\u0438\u0434", "#94A3B8");
        JsonObject parts = new JsonObject();
        parts.addProperty("hundreds", texture.hundredsName());
        parts.addProperty("tens", texture.tensName());
        parts.addProperty("units", texture.unitsName());
        json.add("parts", parts);
        json.addProperty("code", texture.encode());
        return json;
    }

    // ------------------------------------------------------------- помощники

    private Texture texture(ServerPlayer player) {
        ItemStack stack = player.getInventory().getItem(PhoneLock.SLOT);
        return PhoneItem.textureOf(stack);
    }

    private int diamonds(ServerPlayer player) {
        int total = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(net.minecraft.world.item.Items.DIAMOND)) total += stack.getCount();
        }
        return total;
    }

    private String nameOf(UUID id) {
        try {
            return mod.store().name(id);
        } catch (RuntimeException e) {
            return "\u0438\u0433\u0440\u043E\u043A";
        }
    }

    private ServerPlayer find(ServerPlayer player, String id) {
        if (id == null || id.isBlank()) return null;
        for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
            if (online.getUUID().toString().equals(id)) return online;
        }
        return null;
    }

    static String appId(String raw) {
        return switch (raw) {
            case "wallet", "bank", "transfer", "market", "buyer", "casino",
                 "contracts", "court", "taxes", "ranks", "look",
                 "flappy", "vpn", "faceid", "youtube", "telegram", "facetime", "admin", "gos" -> raw;
            default -> "home";
        };
    }

    private static int whole(String value) {
        try {
            return (int) Math.max(0, Math.min(Integer.MAX_VALUE, Money.units(value) / Money.SCALE));
        } catch (RuntimeException wrong) {
            return 0;
        }
    }

    private static double number(String value, double fallback) {
        try {
            return Double.parseDouble(value);
        } catch (RuntimeException wrong) {
            return fallback;
        }
    }

    private static String part(String value, int index) {
        String[] parts = value.split(":");
        return index < parts.length ? parts[index] : "";
    }
}
