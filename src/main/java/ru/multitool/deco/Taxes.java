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
import java.util.LinkedHashMap;
import java.util.Map;

/** Налог на баланс: раз в период списывает процент с суммы выше порога в казну. */
public final class Taxes {

    public record Result(long total, int payers) {
    }

    private static final class File {
        long lastRun;
    }

    private final Path file;
    private long lastRun;

    public Taxes() {
        this.file = FabricLoader.getInstance().getConfigDir().resolve("diamondeconomy")
                .resolve("taxes.json");
        load();
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            File parsed = new Gson().fromJson(reader, File.class);
            if (parsed != null) lastRun = parsed.lastRun;
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не прочитал taxes.json: " + e.getMessage());
        }
    }

    public synchronized void save() {
        try {
            Files.createDirectories(file.getParent());
            File out = new File();
            out.lastRun = lastRun;
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                new GsonBuilder().setPrettyPrinting().create().toJson(out, writer);
            }
        } catch (IOException e) {
            EconomyMod.LOG.error("Не записал taxes.json: " + e.getMessage());
        }
    }

    public Result run() {
        EconomyMod mod = EconomyMod.getInstance();
        Settings settings = mod.settings();
        Store store = mod.store();
        long total = 0;
        int payers = 0;

        Map<java.util.UUID, Long> snapshot = new LinkedHashMap<>(store.snapshot());
        for (Map.Entry<java.util.UUID, Long> entry : snapshot.entrySet()) {
            if (entry.getKey().equals(Settings.TREASURY)) continue;
            long tax = settings.tax(entry.getValue());
            if (tax <= 0) continue;
            if (store.withdraw(entry.getKey(), tax)) {
                total += tax;
                payers++;
            }
        }
        if (total > 0) {
            store.add(Settings.TREASURY, settings.treasuryName, total);
        }
        lastRun = System.currentTimeMillis();
        store.save();
        save();
        return new Result(total, payers);
    }

    public void tick() {
        Settings settings = EconomyMod.getInstance().settings();
        long period = Math.max(1, settings.taxPeriodHours) * 3600_000L;
        if (System.currentTimeMillis() - lastRun < period) return;
        Result result = run();
        if (result.total() > 0) {
            EconomyMod.LOG.info("Налог: собрано {} ♦ с {} счётов", Txt.money(result.total()), result.payers());
        }
    }

    public String nextRunText() {
        Settings settings = EconomyMod.getInstance().settings();
        long period = Math.max(1, settings.taxPeriodHours) * 3600_000L;
        long left = lastRun + period - System.currentTimeMillis();
        if (left <= 0) return "сейчас";
        long hours = left / 3600_000L;
        long minutes = (left % 3600_000L) / 60_000L;
        return hours > 0 ? hours + " ч " + minutes + " мин" : minutes + " мин";
    }
}
