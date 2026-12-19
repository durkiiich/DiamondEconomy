package ru.multitool.deco.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.multitool.deco.phone.PhoneItem;

/** Телефон нельзя взять, положить или задвинуть шифтом — он всегда остаётся в своём слоте. */
@Mixin(Slot.class)
public class PhoneSlotMixin {

    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void deco$noPickup(Player player, CallbackInfoReturnable<Boolean> cir) {
        Slot self = (Slot) (Object) this;
        if (PhoneItem.isPhone(self.getItem())) cir.setReturnValue(false);
    }

    @Inject(method = "mayPlace", at = @At("HEAD"), cancellable = true)
    private void deco$noPlace(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (PhoneItem.isPhone(stack)) cir.setReturnValue(false);
    }
}
