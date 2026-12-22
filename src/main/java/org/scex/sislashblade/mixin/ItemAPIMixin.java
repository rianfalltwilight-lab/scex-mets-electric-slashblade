package org.scex.sislashblade.mixin;

import net.minecraft.world.item.ItemStack;
import org.scex.sislashblade.ElectricBladeItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** SI's battery API assumes all batteries may supply power. METS blades cannot. */
@Mixin(targets="com.miophas.singularity_iteration.common.service.item.ItemAPIImpl",remap=false)
public abstract class ItemAPIMixin {
    @Inject(method="dischargeBattery",at=@At("HEAD"),cancellable=true,require=1)
    private void preventExternalDischarge(ItemStack stack,long amount,boolean simulate,CallbackInfoReturnable<Long> result) {
        if(stack.getItem() instanceof ElectricBladeItem) result.setReturnValue(0L);
    }
}



