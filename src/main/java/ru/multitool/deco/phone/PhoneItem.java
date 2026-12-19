package ru.multitool.deco.phone;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import ru.multitool.deco.EconomyMod;
import ru.multitool.deco.Txt;

import java.util.function.Consumer;

/** Телефон: предмет-кнопка в 9-м слоте хотбара. ПКМ открывает меню, Shift+ПКМ — вид. */
public final class PhoneItem extends Item {

    public static final String TAG = "diamondeconomy_phone";
    public static final String TEXTURE = "texture";

    public PhoneItem(Item.Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public Component getName(ItemStack stack) {
        return Txt.raw("&fТелефон &7· " + Txt.plain(textureOf(stack).tensName()));
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                Consumer<Component> consumer, TooltipFlag flag) {
        Texture texture = textureOf(stack);
        consumer.accept(Txt.c("&8Серверный телефон экономики"));
        consumer.accept(Txt.c("&7Стекло: &f" + texture.tensName()));
        consumer.accept(Txt.c("&7Чехол: &f" + texture.unitsName()));
        consumer.accept(Txt.c("&7Значок: &f" + texture.hundredsName()));
        consumer.accept(Txt.c("&7ПКМ — открыть, Shift+ПКМ — вид"));
        consumer.accept(Txt.c("&8Не выбросить, не передать, не потерять"));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!isPhone(player.getItemInHand(hand))) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server) {
            EconomyMod.getInstance().phoneService().open(server);
        }
        return InteractionResult.SUCCESS;
    }

    public static Texture textureOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return Texture.DEFAULT;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return Texture.DEFAULT;
        CompoundTag tag = data.copyTag();
        return Texture.decode(tag.getString(TEXTURE).orElse("0-0-0"));
    }

    public static boolean isPhone(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() == EconomyMod.PHONE;
    }

    public static ItemStack create(Texture texture) {
        ItemStack stack = new ItemStack(EconomyMod.PHONE);
        return withTexture(stack, texture);
    }

    public static ItemStack withTexture(ItemStack stack, Texture texture) {
        CompoundTag tag = new CompoundTag();
        tag.putString(TEXTURE, texture.encode());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    /** Телефон всегда лежит на 9-м слоте хотбара (индекс 8). */
    public static int phoneSlot() {
        return 8;
    }
}
