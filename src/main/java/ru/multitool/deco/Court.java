package ru.multitool.deco;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Суд: дела из споров и просрочек, вердикты, взыскание в казну, банкротство на 3 дня. */
public final class Court {

    public enum Status {
        OPEN("открыто", "&e"), CLOSED("закрыто", "&7"), DISMISSED("отклонено", "&8");

        public final String label;
        public final String color;

        Status(String label, String color) {
            this.label = label;
            this.color = color;
        }
    }

    public static final class Case {
        public int id;
        public int contractId;
        public UUID plaintiff;
        public UUID defendant;
        public String reason = "";
        public long fine;
        public Status status = Status.OPEN;
        public boolean guilty;
        public UUID judge;
        public long createdAt = System.currentTimeMillis();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final long BANKRUPT_MILLIS = 3L * 24 * 3600 * 1000;

    private static final class File {
        List<Case> cases = new ArrayList<>();
        Map<String, Long> bankrupt = new LinkedHashMap<>();
        int nextId = 1;
    }

    private final Path file;
    private final List<Case> cases = new ArrayList<>();
    private final Map<UUID, Long> bankrupt = new LinkedHashMap<>();
    private int nextId = 1;

    public Court() {
        this.file = FabricLoader.getInstance().getConfigDir().resolve("diamondeconomy")
                .resolve("court.json");
        load();
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            File parsed = GSON.fromJson(reader, File.class);
            if (parsed == null) return;
            if (parsed.cases != null) cases.addAll(parsed.cases);
            if (parsed.bankrupt != null) {
                parsed.bankrupt.forEach((key, until) -> {
                    try {
                        bankrupt.put(UUID.fromString(key), until);
                    } catch (RuntimeException ignored) {
                    }
                });
            }
            nextId = Math.max(1, parsed.nextId);
            for (Case c : cases) nextId = Math.max(nextId, c.id + 1);
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не прочитал court.json: " + e.getMessage());
        }
    }

    public synchronized void save() {
        File out = new File();
        out.cases = new ArrayList<>(cases);
        out.nextId = nextId;
        bankrupt.forEach((id, until) -> out.bankrupt.put(id.toString(), until));
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(out, writer);
            }
        } catch (IOException e) {
            EconomyMod.LOG.error("Не записал court.json: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------- дела

    public void fromContract(Contracts.Contract contract, UUID by) {
        Case c = new Case();
        c.id = nextId++;
        c.contractId = contract.id;
        c.plaintiff = by;
        c.defendant = by.equals(contract.author) ? contract.partner : contract.author;
        c.reason = contract.dispute.isBlank() ? "нарушение договора #" + contract.id : contract.dispute;
        c.fine = contract.penalty;
        cases.add(c);
        save();
        EconomyMod.LOG.info("Суд: дело #{} по договору #{}", c.id, contract.id);
    }

    public String verdict(UUID judge, int caseId, boolean guilty) {
        Case c = byId(caseId);
        if (c == null) return "&cДело не найдено.";
        if (c.status != Status.OPEN) return "&cДело уже закрыто.";
        c.status = guilty ? Status.CLOSED : Status.DISMISSED;
        c.guilty = guilty;
        c.judge = judge;
        if (guilty) {
            Store store = EconomyMod.getInstance().store();
            long take = Math.min(c.fine, store.balance(c.defendant));
            if (take > 0) {
                store.withdraw(c.defendant, take);
                store.add(Settings.TREASURY, EconomyMod.getInstance().settings().treasuryName, take);
            }
            bankrupt.put(c.defendant, System.currentTimeMillis() + BANKRUPT_MILLIS);
        }
        save();
        return null;
    }

    /** Удаление дела (служебное, для самопроверки). */
    public void removeCase(int id) {
        cases.removeIf(c -> c.id == id);
        save();
    }

    public List<Case> open() {
        List<Case> out = new ArrayList<>();
        for (Case c : cases) if (c.status == Status.OPEN) out.add(c);
        out.sort(Comparator.comparingInt((Case c) -> c.id).reversed());
        return out;
    }

    public List<Case> forPlayer(UUID id) {
        List<Case> out = new ArrayList<>();
        for (Case c : cases) {
            if (id.equals(c.plaintiff) || id.equals(c.defendant)) out.add(c);
        }
        out.sort(Comparator.comparingInt((Case c) -> c.id).reversed());
        return out;
    }

    public Case byId(int id) {
        for (Case c : cases) if (c.id == id) return c;
        return null;
    }

    // ------------------------------------------------------------ банкротство

    public boolean isBankrupt(UUID id) {
        Long until = bankrupt.get(id);
        return until != null && until > System.currentTimeMillis();
    }

    public long bankruptDaysLeft(UUID id) {
        Long until = bankrupt.get(id);
        if (until == null) return 0;
        long left = until - System.currentTimeMillis();
        return left <= 0 ? 0 : (left + 86_399_999L) / 86_400_000L;
    }

    public void tick() {
        long now = System.currentTimeMillis();
        boolean changed = bankrupt.values().removeIf(until -> until <= now);
        if (changed) save();
    }

    public long treasury() {
        return EconomyMod.getInstance().store().balance(Settings.TREASURY);
    }
}
