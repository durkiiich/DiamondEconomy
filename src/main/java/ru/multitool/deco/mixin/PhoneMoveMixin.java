package ru.multitool.deco.mixin;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.multitool.deco.phone.PhoneItem;

/** Шифт-клик не переносит телефон в сундук или рюкзак: иначе замок выдавал копию. */
@Mixin(AbstractContainerMenu.class)
public class PhoneMoveMixin {

    @Inject(method = "moveItemStackTo", at = @At("HEAD"), cancellable = true)
    private void deco$blockShiftMove(ItemStack stack, int start, int end, boolean reverse,
                                     CallbackInfoReturnable<Boolean> cir) {
        if (PhoneItem.isPhone(stack)) cir.setReturnValue(false);
    }
}
