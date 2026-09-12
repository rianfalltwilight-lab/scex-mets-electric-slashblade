package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.Projectile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Delayed homing sword used by METS particle-flow/revolution effects.
 * Uses the active SlashBlade collision, damage attribution and renderer API.
 */
public final class ParticleSword extends EntityAbstractSummonedSword {
    private java.util.UUID ownerUuid;
    private final LaunchBlade launchBlade=new LaunchBlade();
    private boolean shattered;
    private void shatter() {
        if(shattered || isRemoved() || level().isClientSide) return;
        shattered=true; // Callbacks can themselves trigger skills; do not enter this path twice.
        playSound(net.minecraft.sounds.SoundEvents.GLASS_BREAK,0.25f,1.6f);
        if(getOwner() instanceof net.minecraft.world.entity.LivingEntity owner && !launchBlade.resolve(owner).isEmpty()) {
            var seen=new java.util.HashSet<UUID>();
            var area=getBoundingBox().inflate(1);
            for(var hit:CombatTargets.within(level(),owner,area,64)) {
                var target=CombatTargets.living(hit);
                if(target==null || !hit.getBoundingBox().intersects(area) || target==owner.getVehicle()
                    || owner.getPassengers().contains(target) || !CombatTargets.eligible(owner,hit) || !seen.add(target.getUUID()))continue;
                CombatTargets.attack(damageSources().indirectMagic(this,owner),1,hit,true,true);
                launchBlade.hit(owner,target);
                target.setDeltaMovement(0,0.1,0);target.hasImpulse=true;target.hurtTime=1;
                mods.flammpfeil.slashblade.ability.StunManager.setStun(target);
            }
        }
        discard();
    }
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
    private static final EntityDataAccessor<Integer> TARGET=SynchedEntityData.defineId(ParticleSword.class,EntityDataSerializers.INT);
    private UUID targetUuid;
    private float aimYaw,aimPitch;
    private boolean explosive;
    public void setExplosive(boolean value) { explosive=value; }
    @Override protected net.minecraft.world.phys.EntityHitResult getRayTrace(Vec3 start,Vec3 end) {
        if(!(getOwner() instanceof net.minecraft.world.entity.LivingEntity owner)) return null;
        var block=level().clip(new net.minecraft.world.level.ClipContext(start,end,
            net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,this));
        if(block.getType()!=net.minecraft.world.phys.HitResult.Type.MISS) end=block.getLocation();
        var area=getBoundingBox().expandTowards(getDeltaMovement()).inflate(1);
        var projectile=net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(level(),this,start,end,area,
            entity->LegacyProjectiles.hostile(entity,owner));
        if(projectile!=null) return projectile;
        net.minecraft.world.phys.EntityHitResult nearest=null;
        double best=start.distanceToSqr(end);
        for(var entity:CombatTargets.within(level(),owner,area,64)) {
            if(CombatTargets.living(entity)==null || entity==owner.getVehicle() || owner.getPassengers().contains(entity)
                || !CombatTargets.eligible(owner,entity)) continue;
            var bounds=entity.getBoundingBox().inflate(0.3);
            var point=bounds.contains(start)?java.util.Optional.of(start):bounds.clip(start,end);
            if(point.isPresent() && start.distanceToSqr(point.get())<=best) {
                best=start.distanceToSqr(point.get());nearest=new net.minecraft.world.phys.EntityHitResult(entity,point.get());
            }
        }
        return nearest;
    }
    @Override protected void onHitEntity(net.minecraft.world.phys.EntityHitResult hit) {
        if(!level().isClientSide && getOwner() instanceof net.minecraft.world.entity.LivingEntity shooter
                && hit.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile) {
            LegacyProjectiles.destroy(hit.getEntity(),shooter,getDamage());return;
        }
        var target=CombatTargets.living(hit.getEntity());
        if(level().isClientSide || !(getOwner() instanceof net.minecraft.world.entity.LivingEntity owner)
            || target==null
            || !CombatTargets.eligible(owner,target)) return;
        if(explosive) {
            ((ServerLevel)level()).sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION,getX(),getY(),getZ(),1,0,0,0,0);
            playSound(net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(),1,1);
            for(var entity:CombatTargets.within(level(),owner,getBoundingBox().inflate(2),64)) {
                double distance=entity.position().distanceTo(position())/2;
                if(distance>1) continue;
                double exposure=net.minecraft.world.level.Explosion.getSeenPercent(position(),entity);
                double impact=(1-distance)*exposure;
                CombatTargets.attack(damageSources().indirectMagic(this,owner),(float)((impact*impact+impact)*7+1),entity,true,true);
                entity.setDeltaMovement(entity.getDeltaMovement().add(entity.getEyePosition().subtract(position()).normalize().scale(impact)));
                entity.hasImpulse=true;
            }
        }
        CombatTargets.attack(damageSources().indirectMagic(this,owner),(float)Math.max(1,getDamage()),hit.getEntity(),true,true);
        launchBlade.hit(owner,target);
        if(!target.isAlive()) owner.heal(1);
        target.setDeltaMovement(0,0.1,0);target.hasImpulse=true;target.hurtTime=1;
        if(!explosive) target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WITHER,100,1));
        mods.flammpfeil.slashblade.ability.StunManager.setStun(target);
        shatter();
    }
    private int age,launchDelay=1,lifetime=45;
    public ParticleSword(EntityType<? extends Projectile> type,Level level) { super(type,level); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);builder.define(TARGET,-1);
    }
    public void configure(Entity target,int delay,int life) {
        targetUuid=target.getUUID();entityData.set(TARGET,target.getId());launchDelay=delay;lifetime=life;
        if(getOwner()!=null) {aimYaw=getOwner().getYRot();aimPitch=getOwner().getXRot();}
        setDeltaMovement(Vec3.directionFromRotation(aimPitch,aimYaw).scale(1.75));
        setNoClip(true);
    }
    @Override public void tick() {
        if(isRemoved()) return;
        if(level().isClientSide) {super.tick();return;}
        baseTick();
        if(getOwner()==null || !getOwner().isAlive()) {discard();return;}
        if(++age>=lifetime) {shatter();return;}
        var collision=getRayTrace(position(),position().add(getDeltaMovement()));
        if(collision!=null) {onHitEntity(collision);if(isRemoved()) return;}
        Vec3 velocity=getDeltaMovement().scale(isInWater()?1:1.1);
        Entity target=targetUuid==null?null:((ServerLevel)level()).getEntity(targetUuid);
        if(age<=launchDelay && target!=null && target.isAlive()) {
            Vec3 delta=target.getEyePosition().subtract(getEyePosition());
            float desiredYaw=(float)Math.toDegrees(Math.atan2(delta.z,delta.x))-90;
            float desiredPitch=(float)-Math.toDegrees(Math.atan2(delta.y,delta.horizontalDistance()));
            aimYaw+=net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(desiredYaw-aimYaw),-age,age);
            aimPitch+=net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(desiredPitch-aimPitch),-age,age);
            velocity=Vec3.directionFromRotation(aimPitch,aimYaw).scale(1.75);
        }
        setDeltaMovement(velocity);hasImpulse=true;
        if(age>launchDelay) move(net.minecraft.world.entity.MoverType.SELF,velocity);
        setYRot((float)Math.toDegrees(Math.atan2(velocity.x,velocity.z)));
        setXRot((float)Math.toDegrees(Math.atan2(velocity.y,velocity.horizontalDistance())));
    }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        if(ownerUuid!=null) tag.putUUID("si_owner",ownerUuid);
        super.addAdditionalSaveData(tag);
        launchBlade.save(tag);
        if(targetUuid!=null) tag.putUUID("si_target",targetUuid);
        tag.putInt("si_age",age);tag.putInt("si_delay",launchDelay);tag.putInt("si_lifetime",lifetime);
        tag.putBoolean("si_explosive",explosive);
        tag.putFloat("si_aim_yaw",aimYaw);tag.putFloat("si_aim_pitch",aimPitch);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        launchBlade.load(tag);
        ownerUuid=tag.hasUUID("si_owner")?tag.getUUID("si_owner"):null;
        super.readAdditionalSaveData(tag);
        targetUuid=tag.hasUUID("si_target")?tag.getUUID("si_target"):null;
        age=Math.max(0,tag.getInt("si_age"));launchDelay=Math.max(1,tag.getInt("si_delay"));
        lifetime=Math.max(1,Math.min(200,tag.getInt("si_lifetime")));
        explosive=tag.getBoolean("si_explosive");
        aimYaw=tag.getFloat("si_aim_yaw");aimPitch=tag.getFloat("si_aim_pitch");
    }
}
