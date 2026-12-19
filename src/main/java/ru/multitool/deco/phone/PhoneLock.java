package ru.multitool.deco.phone;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import ru.multitool.deco.EconomyMod;

/** Держит телефон на 9-м слоте хотбара: всегда на месте и не теряется. */
public final class PhoneLock {

    /** Номер слота хотбара (9-й по счёту, индекс 8). */
    public static final int SLOT = 8;

    private final TextureStore textures;

    public PhoneLock(TextureStore textures) {
        this.textures = textures;
    }

    public void ensure(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        ItemStack current = inventory.getItem(SLOT);
        if (PhoneItem.isPhone(current)) return;

        // телефон мог уехать в другой слот — забираем его оттуда
        ItemStack found = takePhoneFrom(player);
        Texture texture = found == null ? textures.get(player.getUUID())
                : PhoneItem.textureOf(found);

        if (!current.isEmpty()) {
            ItemStack displaced = current.copy();
            inventory.setItem(SLOT, ItemStack.EMPTY);
            if (!inventory.add(displaced)) player.drop(displaced, false);
        }
        inventory.setItem(SLOT, PhoneItem.create(texture));
    }

    /** Убирает лишние телефоны из рюкзака (после копирования предметов, читов или загрузки). */
    public void cleanup(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (i == SLOT) continue;
            ItemStack stack = inventory.getItem(i);
            if (PhoneItem.isPhone(stack)) inventory.setItem(i, ItemStack.EMPTY);
        }
    }

    private ItemStack takePhoneFrom(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (i == SLOT) continue;
            ItemStack stack = inventory.getItem(i);
            if (PhoneItem.isPhone(stack)) {
                inventory.setItem(i, ItemStack.EMPTY);
                return stack;
            }
        }
        return null;
    }

    /** Убирает телефон перед смертью, чтобы он не выпал и не размножился. */
    public void strip(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (PhoneItem.isPhone(inventory.getItem(i))) inventory.setItem(i, ItemStack.EMPTY);
        }
    }

    /** Обновляет вид телефона у игрока и запоминает выбор. */
    public void applyTexture(ServerPlayer player, Texture texture) {
        textures.set(player.getUUID(), texture);
        Inventory inventory = player.getInventory();
        ItemStack current = inventory.getItem(SLOT);
        if (PhoneItem.isPhone(current)) {
            inventory.setItem(SLOT, PhoneItem.withTexture(current.copy(), texture));
        }
        EconomyMod.LOG.debug("вид телефона {} → {}", player.getName().getString(), texture.encode());
    }
}
