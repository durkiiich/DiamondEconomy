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
import java.util.UUID;

/** Настройки экономики: config/diamondeconomy/config.json. */
public final class Settings {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Служебный счёт казны. */
    public static final UUID TREASURY = UUID.nameUUIDFromBytes("diamondeconomy-treasury".getBytes());

    public String treasuryName = "Казна";
    public double taxRatePercent = 2.0;
    public double taxThreshold = 100.0;
    public int taxPeriodHours = 24;

    public boolean casinoEnabled = true;
    public double casinoMinBet = 0.10;
    public double casinoMaxBet = 500.0;
    public double casinoWinChance = 48.0;
    public double casinoPayout = 1.90;

    public double contractPenaltyPercent = 10.0;
    public int contractTermHours = 72;
    public double contractMaxAmount = 10_000.0;

    private final transient Path file;

    public Settings() {
        this.file = FabricLoader.getInstance().getConfigDir().resolve("diamondeconomy")
                .resolve("config.json");
    }

    /** Создаёт настройки и подтягивает значения из config.json. */
    public static Settings load() {
        Settings settings = new Settings();
        settings.read();
        return settings;
    }

    private void read() {
        if (!Files.isRegularFile(file)) {
            LegacyImport.intoSettings(this);
            save();
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Settings loaded = GSON.fromJson(reader, Settings.class);
            if (loaded == null) return;
            treasuryName = loaded.treasuryName;
            taxRatePercent = loaded.taxRatePercent;
            taxThreshold = loaded.taxThreshold;
            taxPeriodHours = loaded.taxPeriodHours;
            casinoEnabled = loaded.casinoEnabled;
            casinoMinBet = loaded.casinoMinBet;
            casinoMaxBet = loaded.casinoMaxBet;
            casinoWinChance = loaded.casinoWinChance;
            casinoPayout = loaded.casinoPayout;
            contractPenaltyPercent = loaded.contractPenaltyPercent;
            contractTermHours = loaded.contractTermHours;
            contractMaxAmount = loaded.contractMaxAmount;
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не прочитал config.json: " + e.getMessage());
        }
    }

    public void save() {
        try {
            Util.writeAtomic(file, GSON.toJson(this));
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не записал config.json: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ расчёты

    public long tax(long balance) {
        long threshold = Math.round(taxThreshold * Money.SCALE);
        if (balance <= threshold || taxRatePercent <= 0) return 0;
        return Math.max(0, Math.round((balance - threshold) * taxRatePercent / 100.0));
    }

    public long penalty(long amount) {
        if (contractPenaltyPercent <= 0 || amount <= 0) return 0;
        return Math.max(1, Math.round(amount * contractPenaltyPercent / 100.0));
    }

    public long termMinutes() {
        return Math.max(1, contractTermHours) * 60L;
    }

    public long contractMax() {
        return Math.round(contractMaxAmount * Money.SCALE);
    }

    public long minBet() {
        return Math.max(1, Math.round(casinoMinBet * Money.SCALE));
    }

    public long maxBet() {
        return Math.round(casinoMaxBet * Money.SCALE);
    }
}
