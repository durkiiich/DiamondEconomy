package ru.multitool.deco;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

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
import java.util.Locale;
import java.util.Map;

/** Цены рынка: economy/prices.json, шаг 0.01 алмаза. Скупщик платит sell-rate от цены рынка. */
public final class PriceBook {

    public record Price(long buy, long sell) {
    }

    private static final double DEFAULT_SELL_RATE = 0.50;

    private final Path file;
    private final Map<Item, Price> prices = new LinkedHashMap<>();
    private final Map<String, Double> groups;
    private double sellRate = DEFAULT_SELL_RATE;

    public PriceBook() {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("diamondeconomy");
        this.file = dir.resolve("prices.json");
        this.groups = defaultGroups();
        load();
    }

    /** Базовые цены по видам предметов — деньги за единицу. */
    private static Map<String, Double> defaultGroups() {
        Map<String, Double> map = new LinkedHashMap<>();
        map.put("cobblestone", 0.01);
        map.put("stone", 0.02);
        map.put("dirt", 0.01);
        map.put("gravel", 0.01);
        map.put("sand", 0.02);
        map.put("log", 0.06);
        map.put("planks", 0.03);
        map.put("stick", 0.01);
        map.put("coal", 0.10);
        map.put("iron", 0.35);
        map.put("gold", 0.60);
        map.put("copper", 0.08);
        map.put("redstone", 0.12);
        map.put("lapis", 0.20);
        map.put("quartz", 0.15);
        map.put("emerald", 1.20);
        map.put("amethyst", 0.25);
        map.put("netherite", 8.00);
        map.put("diamond_tool", 3.00);
        map.put("iron_tool", 0.70);
        map.put("leather", 0.10);
        map.put("wool", 0.10);
        map.put("string", 0.08);
        map.put("bone", 0.05);
        map.put("glass", 0.05);
        map.put("bread", 0.15);
        map.put("apple", 0.10);
        map.put("default", 0.05);
        return map;
    }

    synchronized void load() {
        prices.clear();
        if (!Files.isRegularFile(file)) {
            if (!LegacyImport.intoPrices(this)) rebuildFromGroups();
            save();
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            MarketFile parsed = EconomyMod.GSON.fromJson(reader, MarketFile.class);
            if (parsed == null) return;
            if (parsed.sellRate > 0) sellRate = parsed.sellRate;
            if (parsed.groups != null) groups.putAll(parsed.groups);
            if (parsed.items != null) {
                parsed.items.forEach((key, buy) -> {
                    Item item = itemOf(key);
                    if (item == null || buy <= 0) return;
                    prices.put(item, new Price(unitsOf(buy), unitsOf(buy * sellRate)));
                });
            }
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не прочитал prices.json: " + e.getMessage());
        }
    }

    public synchronized void save() {
        MarketFile out = new MarketFile();
        out.sellRate = sellRate;
        out.groups = new LinkedHashMap<>(groups);
        out.items = new LinkedHashMap<>();
        prices.forEach((item, price) -> out.items.put(keyOf(item), price.buy() / 100.0));
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                EconomyMod.GSON.toJson(out, writer);
            }
        } catch (IOException e) {
            EconomyMod.LOG.error("Не записал prices.json: " + e.getMessage());
        }
    }

    /** Пересобирает цены по группам: используется при первом запуске. */
    /** Импорт старого prices.yml: явные цены плюс fallback для остальных предметов. */
    synchronized void importLegacy(double rate, Map<String, Double> items, double fallback) {
        if (rate > 0) sellRate = rate;
        prices.clear();
        for (Item item : BuiltInRegistries.ITEM.stream().toList()) {
            if (!tradable(item)) continue;
            Double buy = items.get(keyOf(item));
            if (buy == null) buy = fallback;
            if (buy == null || buy <= 0) continue;
            long units = Math.max(1, unitsOf(buy));
            prices.put(item, new Price(units, Math.max(1, unitsOf(buy * sellRate))));
        }
        EconomyMod.LOG.info("Цены из старого prices.yml: {} предметов", prices.size());
    }

    synchronized void rebuildFromGroups() {
        prices.clear();
        List<Item> all = new ArrayList<>(BuiltInRegistries.ITEM.stream().toList());
        all.sort(Comparator.comparing(PriceBook::keyOf));
        for (Item item : all) {
            if (!tradable(item)) continue;
            double base = basePriceOf(item);
            long buy = Math.max(1, unitsOf(base));
            prices.put(item, new Price(buy, Math.max(1, unitsOf(base * sellRate))));
        }
        EconomyMod.LOG.info("Цены: {} предметов с ценой", prices.size());
    }

    private static boolean tradable(Item item) {
        ItemStack stack = new ItemStack(item);
        return item != Items.AIR && !stack.isEmpty() && !keyOf(item).equals("air");
    }

    private double basePriceOf(Item item) {
        String key = keyOf(item);
        double value;
        if (key.contains("netherite")) value = groups.getOrDefault("netherite", 8.0);
        else if (key.contains("emerald")) value = groups.getOrDefault("emerald", 1.2);
        else if (key.contains("diamond")) value = groups.getOrDefault("diamond_tool", 3.0);
        else if (key.contains("coal")) value = groups.getOrDefault("coal", 0.1);
        else if (key.contains("gold")) value = groups.getOrDefault("gold", 0.6);
        else if (key.contains("iron")) value = groups.getOrDefault("iron", 0.35);
        else if (key.contains("copper")) value = groups.getOrDefault("copper", 0.08);
        else if (key.contains("redstone")) value = groups.getOrDefault("redstone", 0.12);
        else if (key.contains("lapis")) value = groups.getOrDefault("lapis", 0.2);
        else if (key.contains("quartz")) value = groups.getOrDefault("quartz", 0.15);
        else if (key.contains("amethyst")) value = groups.getOrDefault("amethyst", 0.25);
        else if (key.contains("_log") || key.endsWith("_wood")) value = groups.getOrDefault("log", 0.06);
        else if (key.endsWith("_planks")) value = groups.getOrDefault("planks", 0.03);
        else if (key.equals("stick")) value = groups.getOrDefault("stick", 0.01);
        else if (key.contains("wool")) value = groups.getOrDefault("wool", 0.1);
        else if (key.contains("leather")) value = groups.getOrDefault("leather", 0.1);
        else if (key.equals("string")) value = groups.getOrDefault("string", 0.08);
        else if (key.contains("bone")) value = groups.getOrDefault("bone", 0.05);
        else if (key.contains("glass")) value = groups.getOrDefault("glass", 0.05);
        else if (key.equals("bread")) value = groups.getOrDefault("bread", 0.15);
        else if (key.contains("apple")) value = groups.getOrDefault("apple", 0.1);
        else if (key.contains("cobblestone")) value = groups.getOrDefault("cobblestone", 0.01);
        else if (key.contains("dirt") || key.contains("gravel")) value = groups.getOrDefault("dirt", 0.01);
        else if (key.contains("sand")) value = groups.getOrDefault("sand", 0.02);
        else if (key.contains("stone")) value = groups.getOrDefault("stone", 0.02);
        else value = groups.getOrDefault("default", 0.05);

        // блоки-сжатие стоят 9 единиц ресурса, инструменты и броня дороже
        if (key.endsWith("_block") && !key.startsWith("diamond_block")) value *= 9;
        else if (key.endsWith("_block")) value *= 9;
        if (key.endsWith("_sword") || key.endsWith("_pickaxe") || key.endsWith("_axe")
                || key.endsWith("_shovel") || key.endsWith("_hoe")) value *= 3;
        if (key.endsWith("_helmet")) value *= 5;
        if (key.endsWith("_chestplate")) value *= 8;
        if (key.endsWith("_leggings")) value *= 7;
        if (key.endsWith("_boots")) value *= 4;
        return Math.max(0.01, value);
    }

    private static long unitsOf(double diamonds) {
        return Math.max(1, Math.round(diamonds * Money.SCALE));
    }

    public Price get(Item item) {
        return prices.get(item);
    }

    public boolean tradable(ItemStack stack) {
        return stack != null && !stack.isEmpty() && prices.containsKey(stack.getItem());
    }

    public List<Item> catalog() {
        List<Item> out = new ArrayList<>(prices.keySet());
        out.sort(Comparator.comparing(PriceBook::pretty));
        return out;
    }

    public double sellRate() {
        return sellRate;
    }

    public static String keyOf(Item item) {
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        return id.getPath();
    }

    public static Item itemOf(String key) {
        Identifier id = Identifier.tryParse(key.contains(":") ? key : "minecraft:" + key);
        if (id == null) return null;
        return BuiltInRegistries.ITEM.getOptional(id).orElse(null);
    }

    /** Название по-английски как в игре: "Iron Ingot". */
    public static String pretty(Item item) {
        String[] parts = keyOf(item).toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    public static final class MarketFile {
        public double sellRate = DEFAULT_SELL_RATE;
        public Map<String, Double> groups;
        public Map<String, Double> items;
    }
}
