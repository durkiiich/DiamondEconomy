package ru.multitool.deco;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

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
import java.util.UUID;

/** Ранги: своё название, цвет (код или HEX), приоритет; у игрока может быть несколько. */
public final class Ranks {

    public static final int NAME_MIN = 2;
    public static final int NAME_MAX = 16;
    public static final int PRIORITY_MAX = 1000;

    public static final class Rank {
        public String name = "";
        public String color = "&f";
        public int priority;

        public String key() {
            return name.toLowerCase(Locale.ROOT);
        }

        public ChatFormatting legacyColor() {
            Integer rgb = rgb();
            if (rgb == null) {
                ChatFormatting code = ChatFormatting.getByCode(color.replace("&", "").charAt(0));
                return code == null || !code.isColor() ? ChatFormatting.WHITE : code;
            }
            ChatFormatting best = ChatFormatting.WHITE;
            long bestDistance = Long.MAX_VALUE;
            for (ChatFormatting candidate : ChatFormatting.values()) {
                if (!candidate.isColor() || candidate.getColor() == null) continue;
                long distance = distance(candidate.getColor(), rgb);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = candidate;
                }
            }
            return best;
        }

        public Integer rgb() {
            String value = color.trim();
            if (!value.startsWith("#") || value.length() != 7) return null;
            try {
                return Integer.parseInt(value.substring(1), 16);
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private static long distance(int rgb, int other) {
            int r1 = (rgb >> 16) & 0xFF, g1 = (rgb >> 8) & 0xFF, b1 = rgb & 0xFF;
            int r2 = (other >> 16) & 0xFF, g2 = (other >> 8) & 0xFF, b2 = other & 0xFF;
            return (long) (r1 - r2) * (r1 - r2) + (long) (g1 - g2) * (g1 - g2) + (long) (b1 - b2) * (b1 - b2);
        }
    }

    private static final class File {
        List<Rank> ranks = new ArrayList<>();
        Map<String, List<String>> players = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final Map<String, Rank> ranks = new LinkedHashMap<>();
    private final Map<UUID, List<String>> players = new LinkedHashMap<>();
    private final Map<UUID, String> names = new LinkedHashMap<>();

    public Ranks() {
        this.file = FabricLoader.getInstance().getConfigDir().resolve("diamondeconomy")
                .resolve("ranks.json");
        load();
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            File parsed = GSON.fromJson(reader, File.class);
            if (parsed == null) return;
            if (parsed.ranks != null) {
                for (Rank rank : parsed.ranks) {
                    if (rank != null && rank.name != null && !rank.name.isBlank()) {
                        ranks.put(rank.key(), rank);
                    }
                }
            }
            if (parsed.players != null) {
                parsed.players.forEach((key, list) -> {
                    try {
                        players.put(UUID.fromString(key), new ArrayList<>(list));
                    } catch (RuntimeException ignored) {
                    }
                });
            }
            if (parsed.names != null) {
                parsed.names.forEach((key, name) -> {
                    try {
                        names.put(UUID.fromString(key), name);
                    } catch (RuntimeException ignored) {
                    }
                });
            }
        } catch (IOException | RuntimeException e) {
            EconomyMod.LOG.error("Не прочитал ranks.json: " + e.getMessage());
        }
    }

    public synchronized void save() {
        File out = new File();
        out.ranks = new ArrayList<>(ranks.values());
        players.forEach((id, list) -> out.players.put(id.toString(), new ArrayList<>(list)));
        names.forEach((id, name) -> out.names.put(id.toString(), name));
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(out, writer);
            }
        } catch (IOException e) {
            EconomyMod.LOG.error("Не записал ranks.json: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ ранги

    public List<Rank> all() {
        List<Rank> out = new ArrayList<>(ranks.values());
        out.sort(Comparator.comparingInt((Rank r) -> r.priority).reversed()
                .thenComparing(r -> r.name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    public Rank byKey(String key) {
        return key == null ? null : ranks.get(key.toLowerCase(Locale.ROOT));
    }

    public String colorError(String color) {
        if (color == null || color.isBlank()) return "&cНужен цвет: &a, &c, &f или #RRGGBB.";
        String value = color.trim();
        if (value.startsWith("#")) {
            return value.length() == 7 && value.substring(1).matches("[0-9a-fA-F]{6}")
                    ? null : "&cHEX-цвет — ровно #RRGGBB.";
        }
        String code = value.replace("&", "").replace("§", "");
        if (code.length() != 1) return "&cНужен один код, например &a.";
        ChatFormatting format = ChatFormatting.getByCode(code.charAt(0));
        if (format == null || !format.isColor()) return "&cЭто не цвет, нужен код цвета.";
        return null;
    }

    public String create(String name, String color, int priority) {
        String clean = name == null ? "" : name.trim();
        if (clean.length() < NAME_MIN || clean.length() > NAME_MAX) {
            return "&cНазвание: от " + NAME_MIN + " до " + NAME_MAX + " символов.";
        }
        if (ranks.containsKey(clean.toLowerCase(Locale.ROOT))) return "&cТакой ранг уже есть.";
        if (colorError(color) != null) return colorError(color);
        if (priority < 0 || priority > PRIORITY_MAX) {
            return "&cПриоритет: от 0 до " + PRIORITY_MAX + ".";
        }
        Rank rank = new Rank();
        rank.name = clean;
        rank.color = color.trim();
        rank.priority = priority;
        ranks.put(rank.key(), rank);
        save();
        return null;
    }

    public String delete(String key) {
        Rank rank = byKey(key);
        if (rank == null) return "&cРанг не найден.";
        ranks.remove(rank.key());
        for (List<String> list : players.values()) list.remove(rank.key());
        players.entrySet().removeIf(entry -> entry.getValue().isEmpty());
        save();
        return null;
    }

    public String setColor(String key, String color) {
        Rank rank = byKey(key);
        if (rank == null) return "&cРанг не найден.";
        if (colorError(color) != null) return colorError(color);
        rank.color = color.trim();
        save();
        return null;
    }

    public String setPriority(String key, int priority) {
        Rank rank = byKey(key);
        if (rank == null) return "&cРанг не найден.";
        if (priority < 0 || priority > PRIORITY_MAX) {
            return "&cПриоритет: от 0 до " + PRIORITY_MAX + ".";
        }
        rank.priority = priority;
        save();
        return null;
    }

    // ---------------------------------------------------------------- игроки

    public List<Rank> of(UUID id) {
        List<Rank> out = new ArrayList<>();
        for (String key : players.getOrDefault(id, List.of())) {
            Rank rank = ranks.get(key);
            if (rank != null) out.add(rank);
        }
        out.sort(Comparator.comparingInt((Rank r) -> r.priority).reversed());
        return out;
    }

    public boolean has(UUID id, String key) {
        return players.getOrDefault(id, List.of()).contains(key.toLowerCase(Locale.ROOT));
    }

    public String assign(UUID id, String name, String key) {
        Rank rank = byKey(key);
        if (rank == null) return "&cРанг не найден.";
        List<String> list = players.computeIfAbsent(id, k -> new ArrayList<>());
        if (list.contains(rank.key())) return "&7Этот ранг уже выдан.";
        list.add(rank.key());
        if (name != null && !name.isBlank()) names.put(id, name);
        save();
        return null;
    }

    public String unassign(UUID id, String key) {
        Rank rank = byKey(key);
        if (rank == null) return "&cРанг не найден.";
        List<String> list = players.get(id);
        if (list == null || !list.remove(rank.key())) return "&7У игрока нет этого ранга.";
        if (list.isEmpty()) players.remove(id);
        save();
        return null;
    }

    public int holders(String key) {
        int count = 0;
        for (List<String> list : players.values()) {
            if (list.contains(key.toLowerCase(Locale.ROOT))) count++;
        }
        return count;
    }

    public List<UUID> holderIds(String key) {
        String value = key.toLowerCase(Locale.ROOT);
        List<UUID> out = new ArrayList<>();
        players.forEach((id, list) -> {
            if (list.contains(value)) out.add(id);
        });
        return out;
    }

    public String nameOf(UUID id) {
        if (EconomyMod.getInstance().server() != null) {
            var player = EconomyMod.getInstance().server().getPlayerList().getPlayer(id);
            if (player != null) return player.getName().getString();
        }
        return names.getOrDefault(id, "игрок");
    }

    /** Префикс в чате собирается из всех рангов игрока. */
    public Component chatPrefix(UUID id) {
        List<Rank> list = of(id);
        if (list.isEmpty()) return Component.empty();
        MutableComponent out = Component.empty();
        for (Rank rank : list) {
            MutableComponent tag = Component.literal("[" + rank.name + "] ");
            Integer rgb = rank.rgb();
            if (rgb != null) tag.withStyle(style -> style.withColor(rgb));
            else tag.withStyle(rank.legacyColor());
            out.append(tag);
        }
        return out;
    }
}
