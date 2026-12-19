package ru.multitool.deco;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Балансы игроков на диске: economy/balances.json. Деньги — целые сотые алмаза. */
public final class Store {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final Map<UUID, Long> balances = new ConcurrentHashMap<>();
    private final Map<UUID, String> names = new ConcurrentHashMap<>();
    private boolean dirty;

    public Store() {
        this.file = FabricLoader.getInstance().getConfigDir().resolve("diamondeconomy")
                .resolve("balances.json");
        load();
    }

    synchronized void load() {
        balances.clear();
        names.clear();
        if (!Files.isRegularFile(file)) return;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = GSON.fromJson(reader, JsonObject.class);
            if (root == null) return;
            JsonObject players = root.getAsJsonObject("players");
            if (players == null) return;
            for (String key : players.keySet()) {
                try {
                    JsonObject one = players.getAsJsonObject(key);
                    UUID id = UUID.fromString(key);
                    balances.put(id, one.get("balance").getAsLong());
                    if (one.has("name")) names.put(id, one.get("name").getAsString());
                } catch (RuntimeException e) {
                    EconomyMod.LOG.warn("balances.json: пропущена запись " + key + " (" + e.getMessage() + ")");
                }
            }
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не прочитал balances.json: " + e.getMessage());
        }
    }

    public synchronized void save() {
        JsonObject players = new JsonObject();
        for (Map.Entry<UUID, Long> entry : balances.entrySet()) {
            JsonObject one = new JsonObject();
            one.addProperty("balance", entry.getValue());
            String name = names.get(entry.getKey());
            if (name != null) one.addProperty("name", name);
            players.add(entry.getKey().toString(), one);
        }
        JsonObject root = new JsonObject();
        root.add("players", players);
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
            dirty = false;
        } catch (IOException e) {
            EconomyMod.LOG.error("Не записал balances.json: " + e.getMessage());
        }
    }

    public void flushIfDirty() {
        if (dirty) save();
    }

    public long balance(UUID id) {
        return balances.getOrDefault(id, 0L);
    }

    public void set(UUID id, String name, long units) {
        balances.put(id, Math.max(0, units));
        names.put(id, name);
        dirty = true;
    }

    public void add(UUID id, String name, long units) {
        set(id, name, balance(id) + units);
    }

    public boolean take(UUID id, long units) {
        if (units <= 0) return false;
        return balances.computeIfPresent(id, (key, value) -> value < units ? value : value - units) != null
                && balance(id) >= 0 && taken(id, units);
    }

    private boolean taken(UUID id, long units) {
        dirty = true;
        return true;
    }

    /** Списание с проверкой: false, если денег меньше. */
    public boolean withdraw(UUID id, long units) {
        if (units <= 0) return false;
        synchronized (this) {
            long current = balance(id);
            if (current < units) return false;
            balances.put(id, current - units);
            dirty = true;
            return true;
        }
    }

    public String name(UUID id) {
        return names.getOrDefault(id, "неизвестный");
    }

    public Map<UUID, Long> snapshot() {
        return Map.copyOf(balances);
    }
}
