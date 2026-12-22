package org.scex.sislashblade.combat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The old destructible-projectile branch, with explicit owner exclusion. */
public final class LegacyProjectiles {
    private LegacyProjectiles() {}
    public static boolean hostile(Entity entity,LivingEntity owner) {
        return entity instanceof Projectile projectile && entity.isAlive() && projectile.getOwner()!=owner;
    }
    public static void destroy(Entity entity,LivingEntity owner,double damage) {
        if(owner.level().isClientSide || !hostile(entity,owner)) return;
        // Vanilla fireballs may accept the attack as reflection instead of destruction.
        if(entity instanceof AbstractHurtingProjectile) {
            entity.hurt(owner.damageSources().mobAttack(owner),(float)damage);return;
        }
        entity.setDeltaMovement(Vec3.ZERO);entity.discard();
        ((ServerLevel)owner.level()).sendParticles(net.minecraft.core.particles.ParticleTypes.POOF,
            entity.getX(),entity.getY(),entity.getZ(),10,entity.getBbWidth(),entity.getBbHeight()/2,entity.getBbWidth(),0.02);
    }
    public static void clear(LivingEntity owner,AABB area,double damage,Entity self) {
        for(var projectile:owner.level().getEntitiesOfClass(Projectile.class,area,e->e!=self && hostile(e,owner))) {
            if(self instanceof Projectile source && net.neoforged.neoforge.event.EventHooks.onProjectileImpact(source,new net.minecraft.world.phys.EntityHitResult(projectile)))continue;
            destroy(projectile,owner,damage);
        }
    }
}
