package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.entity.Projectile;

import mods.flammpfeil.slashblade.util.AttackManager;
import mods.flammpfeil.slashblade.util.TargetSelector;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.scex.sislashblade.ElectricBladeItem;
import java.util.HashSet;
import java.util.UUID;

/** Short-lived authoritative spear/craft controller; intentionally no independent mesh. */
public final class BladeField extends Projectile {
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
    private String mode="spear";
    private int age;
    private double damage;
    private final HashSet<UUID> hits=new HashSet<>();
    public BladeField(EntityType<? extends Projectile> type,Level level) { super(type,level); }
    public void configure(String mode,double damage) { this.mode=mode;this.damage=damage; }
    @Override public void tick() {
        super.tick();
        if(level().isClientSide) return;
        if(!(getOwner() instanceof LivingEntity owner) || !owner.isAlive() || launchBlade.resolve(owner).isEmpty() || launchBlade.resolve(owner)!=owner.getMainHandItem()) { discard();return; }
        setPos(owner.position());
        ++age;
        if(mode.equals("spear")) {
            for(var target:CombatTargets.within(level(),owner,owner.getBoundingBox().inflate(3),6)) {
                var living=CombatTargets.living(target);
                if(living==null || !hits.add(living.getUUID())) continue;
                if(!CombatTargets.attack(owner.damageSources().mobAttack(owner),Float.MAX_VALUE,target,true,true))continue;
                living.setDeltaMovement(Vec3.ZERO);living.hasImpulse=true;
                living.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    com.miophas.singularity_iteration.common.effect.mio_icif_effects.RADIATION,100,3));
                // Do not force death after a canceled or capped attack.
            }
            if(age>=10) discard();
        } else {
            boolean kinetic=mode.equals("kinetic");
            owner.setDeltaMovement(kinetic?Vec3.ZERO:owner.getDeltaMovement().multiply(1,0,1));owner.hasImpulse=true;
            if(age==1 || age==5) {
                owner.playSound(net.minecraft.sounds.SoundEvents.BLAZE_HURT,1,1);
                for(var target:CombatTargets.within(level(),owner,TargetSelector.getResolvedAxisAligned(owner.getBoundingBox(),owner.getLookAngle(),TargetSelector.getResolvedReach(owner)),TargetSelector.getResolvedReach(owner)))
                    CombatTargets.meleeAttack(owner,target);
                LegacyDrive.doSlash(owner,age==1?90:-90,20,Vec3.ZERO,true,damage,kinetic?0.1f:3);
            }
            if(age>=5) discard();
        }
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if(ownerUuid!=null) tag.putUUID("si_owner",ownerUuid);
        super.addAdditionalSaveData(tag);launchBlade.save(tag);tag.putString("si_mode",mode);tag.putInt("si_age",age);tag.putDouble("si_damage",damage);
        int i=0;for(UUID uuid:hits) tag.putUUID("si_hit_"+i++,uuid);tag.putInt("si_hits",i);
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        ownerUuid=tag.hasUUID("si_owner")?tag.getUUID("si_owner"):null;
        launchBlade.load(tag);super.readAdditionalSaveData(tag);mode=tag.getString("si_mode");age=Math.max(0,tag.getInt("si_age"));damage=tag.getDouble("si_damage");
        hits.clear();for(int i=0;i<Math.min(256,tag.getInt("si_hits"));i++) if(tag.hasUUID("si_hit_"+i)) hits.add(tag.getUUID("si_hit_"+i));
    }
}
