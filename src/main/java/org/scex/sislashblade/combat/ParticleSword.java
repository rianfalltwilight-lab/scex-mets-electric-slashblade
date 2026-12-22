package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.Projectile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.EntityHitResult;
import java.util.UUID;

/** Server-authoritative delayed sword; clients interpolate the synchronized flight only. */
public final class ParticleSword extends EntityAbstractSummonedSword {
    private UUID ownerUuid,targetUuid;
    private final LaunchBlade launchBlade=new LaunchBlade();
    private boolean shattered,explosive;
    private float aimYaw,aimPitch;
    private int age,launchDelay=1,lifetime=45;
    private Vec3 clientTarget;
    private float clientYaw,clientPitch;
    private int interpolationSteps;

    public ParticleSword(EntityType<? extends Projectile> type,Level level) {super(type,level);}
    public void setExplosive(boolean value) {explosive=value;}
    void captureBlade(net.minecraft.world.item.ItemStack source) {
        if(!level().isClientSide)launchBlade.captureStack(source);
    }
    @Override public void setOwner(Entity owner) {
        ownerUuid=owner==null?null:owner.getUUID();super.setOwner(owner);launchBlade.capture(owner);
    }
    @Override public Entity getOwner() {
        if(level() instanceof ServerLevel server && ownerUuid!=null) {
            var owner=server.getEntity(ownerUuid);if(owner!=null)super.setOwner(owner);return owner;
        }
        return super.getOwner();
    }
    public void configure(Entity target,int delay,int life) {
        targetUuid=target.getUUID();launchDelay=Math.max(0,delay);lifetime=Math.max(1,life);
        if(getOwner()!=null) {aimYaw=getOwner().getYRot();aimPitch=getOwner().getXRot();}
        Vec3 direction=Vec3.directionFromRotation(aimPitch,aimYaw);
        shoot(direction.x,direction.y,direction.z,1.75f,0);
        setNoClip(true);
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps) {
        clientTarget=new Vec3(x,y,z);clientYaw=yaw;clientPitch=pitch;interpolationSteps=Math.max(1,steps);
    }
    @Override public void lerpMotion(double x,double y,double z) {setDeltaMovement(x,y,z);}
    private void interpolate() {
        xRotO=getXRot();yRotO=getYRot();
        if(interpolationSteps>0 && clientTarget!=null) {
            double fraction=1.0/interpolationSteps;
            Vec3 next=position().lerp(clientTarget,fraction),movement=next.subtract(position());
            setPos(next);
            if(movement.lengthSqr()>1.0e-12) {
                orient(movement);
                // The native renderer interpolates these angles again. Its model axis
                // must follow this position segment throughout the render partial tick.
                xRotO=getXRot();yRotO=getYRot();
            } else {
                setYRot(getYRot()+net.minecraft.util.Mth.wrapDegrees(clientYaw-getYRot())*(float)fraction);
                setXRot(getXRot()+net.minecraft.util.Mth.wrapDegrees(clientPitch-getXRot())*(float)fraction);
            }
            interpolationSteps--;
        }
    }
    private void orient(Vec3 velocity) {
        setYRot((float)Math.toDegrees(Math.atan2(velocity.x,velocity.z)));
        setXRot((float)Math.toDegrees(Math.atan2(velocity.y,velocity.horizontalDistance())));
    }
    @Override protected EntityHitResult getRayTrace(Vec3 start,Vec3 end) {
        if(!(getOwner() instanceof LivingEntity owner))return null;
        var block=CombatTargets.clipLoaded(level(),start,end,this);
        if(block.isEmpty())return null;
        if(block.get().getType()!=HitResult.Type.MISS)end=block.get().getLocation();
        return findEntityHit(start,end,owner);
    }
    private EntityHitResult findEntityHit(Vec3 start,Vec3 end,LivingEntity owner) {
        var area=getBoundingBox().expandTowards(end.subtract(start)).inflate(1);
        EntityHitResult nearest=net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(level(),this,start,end,area,
            entity->LegacyProjectiles.hostile(entity,owner));
        double best=nearest==null?start.distanceToSqr(end):start.distanceToSqr(nearest.getLocation());
        for(var entity:CombatTargets.candidates(level(),owner,area,64)) {
            if(CombatTargets.living(entity)==null || entity==owner.getVehicle() || owner.getPassengers().contains(entity)
                || !CombatTargets.eligible(owner,entity))continue;
            var bounds=entity.getBoundingBox().inflate(0.3);
            var point=bounds.contains(start)?java.util.Optional.of(start):bounds.clip(start,end);
            if(point.isPresent() && start.distanceToSqr(point.get())<=best) {
                best=start.distanceToSqr(point.get());nearest=new EntityHitResult(entity,point.get());
            }
        }
        return nearest;
    }
    @Override protected void onHitEntity(EntityHitResult hit) {
        if(level().isClientSide || isRemoved() || !(getOwner() instanceof LivingEntity owner))return;
        if(net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this,hit)) {discard();return;}
        if(hit.getEntity() instanceof net.minecraft.world.entity.projectile.Projectile) {
            LegacyProjectiles.destroy(hit.getEntity(),owner,getDamage());return;
        }
        var target=CombatTargets.living(hit.getEntity());
        if(target==null || !CombatTargets.eligible(owner,hit.getEntity()) || launchBlade.resolve(owner).isEmpty()) {discard();return;}
        if(!CombatTargets.attack(damageSources().indirectMagic(this,owner),(float)Math.max(1,getDamage()),hit.getEntity(),true,true)) {
            discard();return;
        }
        launchBlade.hit(owner,target);
        if(!target.isAlive())owner.heal(1);
        target.setDeltaMovement(0,0.1,0);target.hasImpulse=true;target.hurtTime=1;
        if(!explosive)target.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WITHER,100,1));
        mods.flammpfeil.slashblade.ability.StunManager.setStun(target);
        if(explosive)explode(owner);
        shatter();
    }
    private void explode(LivingEntity owner) {
        ((ServerLevel)level()).sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION,getX(),getY(),getZ(),1,0,0,0,0);
        playSound(net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(),1,1);
        for(var entity:CombatTargets.within(level(),owner,getBoundingBox().inflate(2),64)) {
            double distance=entity.position().distanceTo(position())/2;
            if(distance>1)continue;
            double impact=(1-distance)*CombatTargets.exposure(position(),entity);
            if(impact<=0 || !CombatTargets.attack(damageSources().indirectMagic(this,owner),(float)((impact*impact+impact)*7+1),entity,true,true))continue;
            entity.setDeltaMovement(entity.getDeltaMovement().add(entity.getEyePosition().subtract(position()).normalize().scale(impact)));
            entity.hasImpulse=true;
        }
    }
    private void shatter() {
        if(shattered || isRemoved() || level().isClientSide)return;
        shattered=true;
        playSound(net.minecraft.sounds.SoundEvents.GLASS_BREAK,0.25f,1.6f);
        if(getOwner() instanceof LivingEntity owner && !launchBlade.resolve(owner).isEmpty()) {
            var area=getBoundingBox().inflate(1);
            for(var hit:CombatTargets.within(level(),owner,area,64)) {
                var target=CombatTargets.living(hit);
                if(target==null || target==owner.getVehicle() || owner.getPassengers().contains(target)
                    || !CombatTargets.eligible(owner,hit))continue;
                if(!CombatTargets.attack(damageSources().indirectMagic(this,owner),1,hit,true,true))continue;
                launchBlade.hit(owner,target);
                target.setDeltaMovement(0,0.1,0);target.hasImpulse=true;target.hurtTime=1;
                mods.flammpfeil.slashblade.ability.StunManager.setStun(target);
            }
        }
        discard();
    }
    @Override public void tick() {
        if(isRemoved())return;
        if(level().isClientSide) {baseTick();interpolate();return;}
        if(!CombatTargets.loadedSegment(level(),position(),position())) {discard();return;}
        baseTick();
        if(!(getOwner() instanceof LivingEntity owner) || !owner.isAlive()) {discard();return;}
        if(++age>=lifetime) {shatter();return;}
        Vec3 velocity=getDeltaMovement();
        Entity target=targetUuid==null?null:((ServerLevel)level()).getEntity(targetUuid);
        if(age<=launchDelay) {
            if(target!=null && target.isAlive()) {
                Vec3 delta=target.getEyePosition().subtract(getEyePosition());
                float desiredYaw=(float)Math.toDegrees(Math.atan2(delta.z,delta.x))-90;
                float desiredPitch=(float)-Math.toDegrees(Math.atan2(delta.y,delta.horizontalDistance()));
                aimYaw+=net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(desiredYaw-aimYaw),-age,age);
                aimPitch+=net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(desiredPitch-aimPitch),-age,age);
                velocity=Vec3.directionFromRotation(aimPitch,aimYaw).scale(1.75);
            }
            setDeltaMovement(velocity);orient(velocity);hasImpulse=true;return;
        }
        velocity=velocity.scale(isInWater()?1:1.1);
        Vec3 end=position().add(velocity);
        var block=CombatTargets.clipLoaded(level(),position(),end,this);
        if(block.isEmpty()) {discard();return;}
        // Reuse the already checked and clipped segment for entity sweeping.
        Vec3 collisionEnd=block.get().getType()==HitResult.Type.MISS?end:block.get().getLocation();
        var collision=findEntityHit(position(),collisionEnd,owner);
        setDeltaMovement(velocity);orient(velocity);hasImpulse=true;
        if(collision!=null) {
            setPos(collision.getLocation());onHitEntity(collision);
            if(isRemoved())return;
        }
        if(block.get().getType()!=HitResult.Type.MISS) {
            if(!net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this,block.get())) {
                setPos(block.get().getLocation());shatter();
            } else discard();
            return;
        }
        setPos(end);
    }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);launchBlade.save(tag);
        if(ownerUuid!=null)tag.putUUID("si_owner",ownerUuid);
        if(targetUuid!=null)tag.putUUID("si_target",targetUuid);
        tag.putInt("si_age",age);tag.putInt("si_delay",launchDelay);tag.putInt("si_lifetime",lifetime);
        tag.putBoolean("si_explosive",explosive);tag.putFloat("si_aim_yaw",aimYaw);tag.putFloat("si_aim_pitch",aimPitch);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        launchBlade.load(tag);ownerUuid=tag.hasUUID("si_owner")?tag.getUUID("si_owner"):null;
        super.readAdditionalSaveData(tag);
        targetUuid=tag.hasUUID("si_target")?tag.getUUID("si_target"):null;
        age=Math.max(0,tag.getInt("si_age"));launchDelay=Math.max(0,tag.getInt("si_delay"));
        lifetime=Math.max(1,Math.min(200,tag.getInt("si_lifetime")));
        explosive=tag.getBoolean("si_explosive");aimYaw=tag.getFloat("si_aim_yaw");aimPitch=tag.getFloat("si_aim_pitch");
    }
}
