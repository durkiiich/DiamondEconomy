package ru.multitool.deco;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Переносит настройки и цены из Paper-плагина (plugins/DiamondEconomy), если новых файлов ещё нет. */
final class LegacyImport {

    private LegacyImport() {
    }

    private static List<Path> roots() {
        Path game = FabricLoader.getInstance().getGameDir();
        Path config = FabricLoader.getInstance().getConfigDir();
        return List.of(
                game.resolve("plugins").resolve("DiamondEconomy"),
                config.resolve("diamondeconomy"),
                game.resolve("config").resolve("diamondeconomy"));
    }

    static Path find(String name) {
        for (Path root : roots()) {
            Path file = root.resolve(name);
            if (Files.isRegularFile(file)) return file;
        }
        return null;
    }

    /** Значения из старого config.yml. */
    static void intoSettings(Settings settings) {
        Path legacy = find("config.yml");
        if (legacy == null) {
            EconomyMod.LOG.info("Настройки: создаю config.json по умолчанию");
            return;
        }
        Map<String, String> map;
        try {
            map = LegacyYaml.parse(Files.readString(legacy, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не прочитал старый config.yml: " + e.getMessage());
            return;
        }

        settings.treasuryName = text(map, "taxes.treasury-name", settings.treasuryName);
        settings.taxRatePercent = number(map, "taxes.rate-percent", settings.taxRatePercent);
        settings.taxThreshold = number(map, "taxes.threshold", settings.taxThreshold);
        settings.taxPeriodHours = (int) number(map, "taxes.period-hours", settings.taxPeriodHours);

        settings.casinoEnabled = bool(map, "casino.enabled", settings.casinoEnabled);
        settings.casinoMinBet = number(map, "casino.min-bet", settings.casinoMinBet);
        settings.casinoMaxBet = number(map, "casino.max-bet", settings.casinoMaxBet);
        settings.casinoWinChance = number(map, "casino.win-chance", settings.casinoWinChance);
        settings.casinoPayout = number(map, "casino.payout", settings.casinoPayout);

        settings.contractPenaltyPercent = number(map, "contracts.penalty-percent",
                settings.contractPenaltyPercent);
        settings.contractTermHours = (int) number(map, "contracts.term-hours", settings.contractTermHours);
        settings.contractMaxAmount = number(map, "contracts.max-amount", settings.contractMaxAmount);

        EconomyMod.LOG.info("Настройки перенесены из {} (налог {}%, казино {}×, договоры {}ч)",
                legacy, settings.taxRatePercent, settings.casinoPayout, settings.contractTermHours);
    }

    /** Цены из старого prices.yml: sell-rate, fallback-price и items. */
    static boolean intoPrices(PriceBook book) {
        Path legacy = find("prices.yml");
        if (legacy == null) return false;

        Map<String, String> map;
        try {
            map = LegacyYaml.parse(Files.readString(legacy, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не прочитал старый prices.yml: " + e.getMessage());
            return false;
        }

        Map<String, Double> items = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : map.entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith("items.")) continue;
            try {
                items.put(key.substring("items.".length()).toLowerCase(Locale.ROOT),
                        Double.parseDouble(entry.getValue()));
            } catch (NumberFormatException ignored) {
            }
        }
        double sellRate = number(map, "sell-rate", 0.50);
        double fallback = number(map, "fallback-price", 0.05);
        if (items.isEmpty() && fallback <= 0) return false;

        book.importLegacy(sellRate, items, fallback);
        EconomyMod.LOG.info("Цены перенесены из {}: {} предметов, fallback {}", legacy, items.size(), fallback);
        return true;
    }

    private static String text(Map<String, String> map, String key, String fallback) {
        String value = map.get(key);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static double number(Map<String, String> map, String key, double fallback) {
        String value = map.get(key);
        if (value == null || value.isBlank()) return fallback;
        try {
            return Double.parseDouble(value.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean bool(Map<String, String> map, String key, boolean fallback) {
        String value = map.get(key);
        if (value == null) return fallback;
        return value.equalsIgnoreCase("true") || value.equalsIgnoreCase("yes");
    }
}
