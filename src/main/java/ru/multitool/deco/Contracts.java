package ru.multitool.deco;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Договоры: долг в алмазах к сроку, подпись второй стороны, подтверждение и спор. */
public final class Contracts {

    public enum Status {
        OFFERED("предложен", "&e"),
        ACTIVE("действует", "&a"),
        CLOSED("исполнен", "&7"),
        DISPUTED("спор", "&c"),
        EXPIRED("просрочен", "&6");

        public final String label;
        public final String color;

        Status(String label, String color) {
            this.label = label;
            this.color = color;
        }
    }

    public static final class Contract {
        public int id;
        public UUID author;
        public UUID partner;
        public long amount;
        public long penalty;
        public long termMinutes;
        public long createdAt;
        public long acceptedAt;
        public long deadline;
        public Status status = Status.OFFERED;
        public boolean doneAuthor;
        public boolean donePartner;
        public String dispute = "";
        public UUID disputeBy;

        public boolean involves(UUID id) {
            return id.equals(author) || id.equals(partner);
        }

        public boolean open() {
            return status == Status.OFFERED || status == Status.ACTIVE || status == Status.DISPUTED;
        }

        public UUID other(UUID id) {
            return id.equals(author) ? partner : author;
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type LIST_TYPE = new TypeToken<ArrayList<Contract>>() {
    }.getType();

    private final Path file;
    private final List<Contract> contracts = new ArrayList<>();
    private int nextId = 1;

    public Contracts() {
        this.file = FabricLoader.getInstance().getConfigDir().resolve("diamondeconomy")
                .resolve("contracts.json");
        load();
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            List<Contract> parsed = GSON.fromJson(reader, LIST_TYPE);
            if (parsed == null) return;
            for (Contract c : parsed) {
                if (c == null || c.author == null || c.partner == null) continue;
                contracts.add(c);
                nextId = Math.max(nextId, c.id + 1);
            }
            EconomyMod.LOG.info("Договоры: загружено {}", contracts.size());
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не прочитал contracts.json: " + e.getMessage());
        }
    }

    public synchronized void save() {
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(contracts, LIST_TYPE, writer);
            }
        } catch (IOException e) {
            EconomyMod.LOG.error("Не записал contracts.json: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------ создание

    public String offer(UUID author, String authorName, UUID partner, String partnerName, long amount) {
        if (author.equals(partner)) return "&cС самим собой договор не заключить.";
        if (amount < 1) return "&cСумма — от 0.01 ♦.";
        if (amount > EconomyMod.getInstance().settings().contractMax()) {
            return "&cСумма больше лимита договора.";
        }
        if (EconomyMod.getInstance().court().isBankrupt(author)) {
            return "&cТы банкрот — новые договоры закрыты.";
        }
        if (EconomyMod.getInstance().court().isBankrupt(partner)) {
            return "&cВторая сторона банкрот.";
        }
        if (mine(author).size() >= 10) return "&cУ тебя уже 10 открытых договоров.";
        if (mine(partner).size() >= 10) return "&cУ второй стороны уже 10 открытых договоров.";

        Contract c = new Contract();
        c.id = nextId++;
        c.author = author;
        c.partner = partner;
        c.amount = amount;
        c.penalty = EconomyMod.getInstance().settings().penalty(amount);
        c.termMinutes = EconomyMod.getInstance().settings().termMinutes();
        c.createdAt = System.currentTimeMillis();
        contracts.add(c);
        save();

        if (EconomyMod.getInstance().server() != null) {
            var target = EconomyMod.getInstance().server().getPlayerList().getPlayer(partner);
            if (target != null) {
                target.sendSystemMessage(Txt.c("&e" + authorName + " &7предлагает договор &f#"
                        + c.id + "&7: &f" + title(c)));
                target.sendSystemMessage(Txt.c("&7Неустойка: &b" + Txt.b(c.penalty)
                        + "&7, срок после подписи: &f" + termText(c.termMinutes)));
                target.sendSystemMessage(Txt.c("&7Открой телефон → Договоры"));
            }
        }
        return null;
    }

    public static String title(Contract c) {
        return "Долг " + Txt.b(c.amount);
    }

    // ------------------------------------------------------------- действия

    public String accept(UUID who, int id) {
        Contract c = byId(id);
        if (c == null) return "&cДоговор не найден.";
        if (!who.equals(c.partner)) return "&cПодписать может только вторая сторона.";
        if (c.status != Status.OFFERED) return "&cДоговор уже " + c.status.label + ".";
        Store store = EconomyMod.getInstance().store();
        if (store.balance(c.author) < c.penalty) {
            return "&cУ автора не хватает на неустойку.";
        }
        if (store.balance(c.partner) < c.penalty) {
            return "&cТебе не хватает на неустойку: нужно " + Txt.b(c.penalty);
        }
        c.status = Status.ACTIVE;
        c.acceptedAt = System.currentTimeMillis();
        c.deadline = c.acceptedAt + c.termMinutes * 60_000L;
        save();
        return null;
    }

    public String deny(UUID who, int id) {
        Contract c = byId(id);
        if (c == null) return "&cДоговор не найден.";
        if (!who.equals(c.partner)) return "&cОтклонить может только вторая сторона.";
        if (c.status != Status.OFFERED) return "&cДоговор уже " + c.status.label + ".";
        contracts.remove(c);
        save();
        return null;
    }

    public String withdraw(UUID who, int id) {
        Contract c = byId(id);
        if (c == null) return "&cДоговор не найден.";
        if (!who.equals(c.author)) return "&cОтозвать может только автор.";
        if (c.status != Status.OFFERED) return "&cОтозвать можно только предложение.";
        contracts.remove(c);
        save();
        return null;
    }

    public String confirm(UUID who, int id) {
        Contract c = byId(id);
        if (c == null) return "&cДоговор не найден.";
        if (!c.involves(who)) return "&cТы не сторона договора.";
        if (c.status != Status.ACTIVE) return "&cПодтвердить можно только действующий договор.";
        if (who.equals(c.author)) c.doneAuthor = true;
        else c.donePartner = true;
        if (c.doneAuthor && c.donePartner) c.status = Status.CLOSED;
        save();
        return null;
    }

    public String dispute(UUID who, int id, String reason) {
        Contract c = byId(id);
        if (c == null) return "&cДоговор не найден.";
        if (!c.involves(who)) return "&cТы не сторона договора.";
        if (c.status != Status.ACTIVE && c.status != Status.OFFERED) {
            return "&cСпор можно открыть только по открытому договору.";
        }
        String text = reason == null ? "" : reason.trim();
        if (text.length() < 5) return "&cОпиши нарушение: минимум 5 символов.";
        if (text.length() > 200) text = text.substring(0, 200);
        c.status = Status.DISPUTED;
        c.dispute = text;
        c.disputeBy = who;
        save();
        EconomyMod.getInstance().court().fromContract(c, who);
        return null;
    }

    /** Раз в минуту: просроченные договоры уходят в суд. */
    public void tick() {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Contract c : contracts) {
            if (c.status == Status.ACTIVE && c.deadline > 0 && now > c.deadline) {
                c.status = Status.EXPIRED;
                c.dispute = "срок истёк";
                changed = true;
                if (EconomyMod.getInstance().server() != null) {
                    EconomyMod.getInstance().court().fromContract(c, c.author);
                }
            }
        }
        if (changed) save();
    }

    // -------------------------------------------------------------- выборки

    public Contract byId(int id) {
        for (Contract c : contracts) if (c.id == id) return c;
        return null;
    }

    public List<Contract> mine(UUID id) {
        List<Contract> out = new ArrayList<>();
        for (Contract c : contracts) if (c.involves(id) && c.open()) out.add(c);
        out.sort(Comparator.comparingInt((Contract c) -> c.id).reversed());
        return out;
    }

    /** Удаление записи (служебное, для самопроверки). */
    public void delete(int id) {
        contracts.removeIf(c -> c.id == id);
        save();
    }

    public List<Contract> all() {
        return List.copyOf(contracts);
    }

    public static String termText(long minutes) {
        if (minutes < 60) return minutes + " мин";
        long hours = minutes / 60;
        long rest = minutes % 60;
        return rest == 0 ? hours + " ч" : hours + " ч " + rest + " мин";
    }
}
