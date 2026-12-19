package ru.multitool.deco.phone;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;
import ru.multitool.deco.EconomyMod;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Выбранный вид телефона каждого игрока: economy/phones.json. */
public final class TextureStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final Map<UUID, Texture> textures = new ConcurrentHashMap<>();

    public TextureStore() {
        this.file = FabricLoader.getInstance().getConfigDir().resolve("diamondeconomy")
                .resolve("phones.json");
        load();
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = GSON.fromJson(reader, JsonObject.class);
            if (root == null || root.getAsJsonObject("players") == null) return;
            root.getAsJsonObject("players").entrySet().forEach(entry -> {
                try {
                    textures.put(UUID.fromString(entry.getKey()),
                            Texture.decode(entry.getValue().getAsString()));
                } catch (RuntimeException e) {
                    EconomyMod.LOG.warn("phones.json: пропущена запись " + entry.getKey());
                }
            });
        } catch (IOException e) {
            EconomyMod.LOG.error("Не прочитал phones.json: " + e.getMessage());
        }
    }

    public synchronized void save() {
        JsonObject players = new JsonObject();
        textures.forEach((id, texture) -> players.addProperty(id.toString(), texture.encode()));
        JsonObject root = new JsonObject();
        root.add("players", players);
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
        } catch (IOException e) {
            EconomyMod.LOG.error("Не записал phones.json: " + e.getMessage());
        }
    }

    public Texture get(UUID id) {
        return textures.getOrDefault(id, Texture.DEFAULT);
    }

    public void set(UUID id, Texture texture) {
        textures.put(id, texture);
        save();
    }
}
