package ru.multitool.deco;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Сериализация стаков в JSON для памяти и файлов: id + количество. */
public final class ItemsIO {

    private static final Gson GSON = new GsonBuilder().create();

    private ItemsIO() {
    }

    public static String encode(MinecraftServer server, ItemStack stack) {
        JsonObject out = new JsonObject();
        out.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        out.addProperty("count", stack.getCount());
        return GSON.toJson(out);
    }

    public static ItemStack decode(MinecraftServer server, String raw) {
        try {
            JsonObject in = GSON.fromJson(raw, JsonObject.class);
            if (in == null) return ItemStack.EMPTY;
            Item item = BuiltInRegistries.ITEM.getOptional(
                    net.minecraft.resources.Identifier.tryParse(in.get("id").getAsString())).orElse(null);
            if (item == null) return ItemStack.EMPTY;
            return new ItemStack(item, Math.max(1, in.get("count").getAsInt()));
        } catch (RuntimeException e) {
            EconomyMod.LOG.warn("Не восстановил предмет: " + e.getMessage());
            return ItemStack.EMPTY;
        }
    }
}
