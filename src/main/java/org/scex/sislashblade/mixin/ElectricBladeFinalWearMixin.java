package org.scex.sislashblade.mixin;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.scex.sislashblade.ElectricBladeItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Converts the final, already-enchanted wear; ordinary items keep vanilla behavior. */
@Mixin(ItemStack.class)
public abstract class ElectricBladeFinalWearMixin {
    @Inject(method="hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
        at=@At(value="INVOKE",target="Lnet/minecraft/world/item/ItemStack;setDamageValue(I)V"),cancellable=true)
    private void settleElectricWear(int amount,ServerLevel level,LivingEntity entity,Consumer<Item> onBroken,CallbackInfo callback) {
        ItemStack stack=(ItemStack)(Object)this;
        if(stack.getItem() instanceof ElectricBladeItem blade) {
            blade.applyFinalWear(stack,amount);
            callback.cancel();
        }
    }
}
