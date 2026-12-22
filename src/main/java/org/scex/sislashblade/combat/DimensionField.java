package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.entity.EntityJudgementCut;
import mods.flammpfeil.slashblade.entity.Projectile;
import mods.flammpfeil.slashblade.util.AttackManager;
import mods.flammpfeil.slashblade.util.TargetSelector;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Legacy stationary field using the current cut renderer and explicit legacy hit timing. */
public final class DimensionField extends EntityJudgementCut {
    private java.util.UUID ownerUuid;
    private final LaunchBlade launchBlade=new LaunchBlade();
    @Override public void setOwner(net.minecraft.world.entity.Entity owner) {
        ownerUuid=owner==null?null:owner.getUUID();
        super.setOwner(owner);
        launchBlade.capture(owner);
    }
    @Override public net.minecraft.world.entity.Entity getOwner() {
        if(level() instanceof net.minecraft.server.level.ServerLevel server && ownerUuid!=null) {
            var owner=server.getEntity(ownerUuid);
            if(owner!=null) super.setOwner(owner);
            return owner;
        }
        return super.getOwner();
    }
    private int elapsed;
    public DimensionField(EntityType<? extends Projectile> type,Level level) { super(type,level); }
    @Override public void tick() {
        if(isRemoved()) return;
        if(!level().isClientSide && !CombatTargets.loadedSegment(level(),position(),position())) {discard();return;}
        baseTick();
        if(level().isClientSide) return;
        if(++elapsed>=getLifetime() || !(getOwner() instanceof LivingEntity owner) || !owner.isAlive()) {discard();return;}
        if(launchBlade.resolve(owner).isEmpty()) {discard();return;}
        LegacyProjectiles.clear(owner,getBoundingBox(),getDamage(),this);
        if(elapsed<8 && elapsed%2==0) playSound(net.minecraft.sounds.SoundEvents.WITHER_HURT,0.2f,0.5f+0.25f*random.nextFloat());
        var seen=new java.util.HashSet<java.util.UUID>();
        if(elapsed%2==0) for(var target:CombatTargets.within(level(),owner,getBoundingBox(),64)) {
            var living=CombatTargets.living(target);if(living==null || !target.getBoundingBox().intersects(getBoundingBox()) || !seen.add(living.getUUID())) continue;
            // r32 ArmorPiercing has limit=-1 and clamps to at least 1, so its effective AP is 1.
            // Non-critical pulses deal no immediate damage, but their controls still need an allowed hit.
            float pulse=getIsCritical()?Math.min(1,Math.max(0,living.getHealth()-1)):0;
            var source=owner.damageSources().indirectMagic(this,owner);
            boolean accepted=pulse==0?CombatTargets.controlHit(source,target,true,true):CombatTargets.attack(source,pulse,target,true,true);
            if(!accepted)continue;
            Vec3 before=living.position();
            launchBlade.hit(owner,living);
            if(!living.position().equals(before)) living.teleportTo(before.x,before.y,before.z);
            living.invulnerableTime=0;
            Vec3 velocity=Vec3.ZERO;
            if(elapsed>3) {
                if(getIsCritical()) velocity=new Vec3(0,0.5,0);
                else {
                    int punch=net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(
                        level().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                            .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PUNCH),launchBlade.resolve(owner));
                    double direction=punch>0?-punch:1,yaw=Math.toRadians(owner.getYRot());
                    velocity=new Vec3(-Math.sin(yaw)*direction*0.5,0.2,Math.cos(yaw)*direction*0.5);
                }
            }
            living.setDeltaMovement(velocity);living.hasImpulse=true;
        }
        if(elapsed%3!=0) return;
        var center=blockPosition();
        var area=new net.minecraft.world.phys.AABB(Vec3.atLowerCornerOf(center.offset(-8,-8,-8)),Vec3.atLowerCornerOf(center.offset(8,8,8)));
        seen.clear();
        for(var target:CombatTargets.within(level(),owner,area,64)) {
            var living=CombatTargets.living(target);
            if(living!=null && !seen.add(living.getUUID()))continue;
            if(!target.getBoundingBox().intersects(area))continue;
            Vec3 offset=position().subtract(target.position()).add(0.5,0.5,0.5).multiply(1.0/8,1.0/16,1.0/8);
            double distance=offset.length();
            if(distance<1.0e-8) continue;
            double strength=1-distance;
            Vec3 push=offset.scale(strength>0?strength*strength*5/distance:-strength*5/distance);
            if(CombatTargets.attack(owner.damageSources().mobAttack(owner),7,target,true,true)) {
                target.setDeltaMovement(target.getDeltaMovement().add(push));target.hasImpulse=true;
            }
        }
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if(ownerUuid!=null) tag.putUUID("si_owner",ownerUuid);
        super.addAdditionalSaveData(tag);launchBlade.save(tag);tag.putInt("si_elapsed",elapsed);
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        ownerUuid=tag.hasUUID("si_owner")?tag.getUUID("si_owner"):null;
        launchBlade.load(tag);super.readAdditionalSaveData(tag);elapsed=Math.max(0,tag.getInt("si_elapsed"));
    }
}
