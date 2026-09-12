package org.scex.sislashblade.combat;

import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import mods.flammpfeil.slashblade.util.TargetSelector;

/** Apply server/team PVP rules before legacy effects that can directly modify health. */
public final class CombatTargets {
    private CombatTargets() {}
    public static boolean permitted(LivingEntity owner, Entity target) {
        if (target instanceof net.neoforged.neoforge.entity.PartEntity<?> part) target=part.getParent();
        if (target==owner) return false;
        if (target instanceof Player victim && owner instanceof Player attacker) {
            if (!mods.flammpfeil.slashblade.SlashBladeConfig.PVP_ENABLE.get()) return false;
            if (victim.isCreative() || victim.isSpectator() || !attacker.canHarmPlayer(victim)) return false;
            var server=owner.getServer();
            if (server!=null && !server.isPvpAllowed()) return false;
        }
        return true;
    }
    public static LivingEntity living(Entity target) {
        if(target instanceof net.neoforged.neoforge.entity.PartEntity<?> part) target=part.getParent();
        return target instanceof LivingEntity living ? living : null;
    }
    public static boolean eligible(LivingEntity owner, Entity target) {
        var living=living(target);
        return living!=null && permitted(owner,target) && TargetSelector.test.test(owner,living);
    }
    public static void attack(net.minecraft.world.damagesource.DamageSource source,float amount,Entity target,boolean forceHit,boolean resetHit) {
        var parent=living(target);
        if(parent!=null && parent!=target && forceHit)parent.invulnerableTime=0;
        mods.flammpfeil.slashblade.util.AttackManager.doAttackWith(source,amount,target,forceHit,resetHit);
        if(parent!=null && parent!=target && resetHit)parent.invulnerableTime=0;
    }
    /** Legacy percentage/AP damage must pass through the real damage pipeline and protection hooks. */
    public static void extraDamage(LivingEntity owner, Entity target, float amount) {
        if(owner.level().isClientSide || !permitted(owner,target) || !(amount>0) || !Float.isFinite(amount))return;
        attack(owner.damageSources().indirectMagic(owner,owner),amount,target,true,true);
    }
    public static List<Entity> within(Level level, LivingEntity owner, AABB area, double reach) {
        return TargetSelector.getTargettableEntitiesWithinAABB(level,owner,area,reach).stream()
            .filter(target->permitted(owner,target)).toList();
    }
}
