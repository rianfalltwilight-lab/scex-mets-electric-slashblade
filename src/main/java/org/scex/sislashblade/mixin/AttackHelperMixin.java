package org.scex.sislashblade.mixin;

import mods.flammpfeil.slashblade.util.AttackHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.combat.CombatTargets;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keep native damage/enchantment formulas; settle electric hit effects only after real damage. */
@Mixin(value=AttackHelper.class,remap=false)
public abstract class AttackHelperMixin {
    // Resharped 2.2.2 moved the damage call into the overload that takes an explicit source.
    @Redirect(method={"attack(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/Entity;F)V",
            "attack(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/Entity;FLnet/minecraft/world/damagesource/DamageSource;)V"},
        at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"),require=1)
    private static boolean settleElectricHit(Entity target,DamageSource source,float amount,
            LivingEntity attacker,Entity originalTarget,float comboRatio) {
        if(attacker.getMainHandItem().getItem() instanceof ElectricBladeItem)
            return CombatTargets.nativeMeleeHit(attacker,target,source,amount);
        return target.hurt(source,amount);
    }
}
