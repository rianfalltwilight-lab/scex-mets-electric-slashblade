package org.scex.sislashblade.mixin;

import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.scex.sislashblade.ElectricBladeItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional legacy route: its HEAD hook bypasses ItemStack's native final-wear hook. */
@Pseudo
@Mixin(targets="org.scex.slashbladelegacy.LegacyDurability",remap=false)
public abstract class LegacyElectricBladeFinalWearMixin {
    @Inject(method="hurt(Lnet/minecraft/world/item/ItemStack;ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
        at=@At(value="INVOKE",target="Lnet/minecraft/world/item/ItemStack;setDamageValue(I)V"),cancellable=true,require=1)
    private static void settleElectricWear(ItemStack stack,int amount,ServerLevel level,LivingEntity entity,
                                           Consumer<Item> onBroken,CallbackInfo callback) {
        if(stack.getItem() instanceof ElectricBladeItem blade) {
            // amount is the rewritten parameter after legacy enchantments and damageItem.
            // Settle once before legacy physical damage/shrink; ordinary blades keep that path.
            blade.applyFinalWear(stack,amount);
            callback.cancel();
        }
    }
}
