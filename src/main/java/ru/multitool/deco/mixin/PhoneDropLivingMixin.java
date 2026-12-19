package ru.multitool.deco.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.multitool.deco.phone.PhoneItem;

/** Нижний уровень выброса предмета: сюда приходят и Q, и выбрасывание из инвентаря. */
@Mixin(LivingEntity.class)
public class PhoneDropLivingMixin {

    @Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"), cancellable = true)
    private void deco$blockDrop(ItemStack stack, boolean throwRandomly, boolean retainOwnership,
                                CallbackInfoReturnable<ItemEntity> cir) {
        if (PhoneItem.isPhone(stack)) cir.setReturnValue(null);
    }
}
