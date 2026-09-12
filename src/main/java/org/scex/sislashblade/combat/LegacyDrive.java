package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.entity.EntityDrive;
import mods.flammpfeil.slashblade.entity.Projectile;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.util.AttackManager;
import mods.flammpfeil.slashblade.util.KnockBacks;
import mods.flammpfeil.slashblade.util.TargetSelector;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.HashSet;
import java.util.UUID;

/** Absolute legacy sword-wave damage, with native motion and renderer. */
public final class LegacyDrive extends EntityDrive {
    private UUID ownerUuid;
    private final LaunchBlade launchBlade=new LaunchBlade();
    private boolean multiHit=true;
    private int age;
    private final HashSet<UUID> hits=new HashSet<>();
    public LegacyDrive(EntityType<? extends Projectile> type,Level level) {super(type,level);}
    @Override public void setOwner(Entity owner) {ownerUuid=owner==null?null:owner.getUUID();super.setOwner(owner);launchBlade.capture(owner);}
    @Override public Entity getOwner() {
        if(level() instanceof ServerLevel server && ownerUuid!=null) {
            var owner=server.getEntity(ownerUuid);if(owner!=null) super.setOwner(owner);return owner;
        }
        return super.getOwner();
    }
    @Override public void tick() {
        if(isRemoved()) return;
        baseTick();++age;
        if(!level().isClientSide) {
            if(!(getOwner() instanceof LivingEntity owner) || !owner.isAlive()) {discard();return;}
            var area=new net.minecraft.world.phys.AABB(position().add(-1.5,-1.5,-1.5),position().add(1.5,1.5,1.5));
            if(!launchBlade.resolve(owner).isEmpty()) {
                LegacyProjectiles.clear(owner,area,getDamage(),this);
                if(!multiHit || age%2==0) {
                    var tickHits=new HashSet<UUID>();
                    for(var target:CombatTargets.within(level(),owner,area,64)) {
                        var living=CombatTargets.living(target);
                        if(living!=null && target.getBoundingBox().intersects(area) && tickHits.add(living.getUUID())) onHitEntity(new EntityHitResult(target));
                    }
                }
            }
            if(!level().noCollision(this,getBoundingBox()) || age>=getLifetime()) {discard();return;}
        }
        Vec3 velocity=getDeltaMovement().scale(1.05f);
        setDeltaMovement(velocity);setPos(position().add(velocity));hasImpulse=true;
    }
    @Override public EntityHitResult getRayTrace(Vec3 start,Vec3 end) {
        return ProjectileUtil.getEntityHitResult(level(),this,start,end,getBoundingBox().expandTowards(getDeltaMovement()).inflate(1),
            entity->getOwner() instanceof LivingEntity owner && CombatTargets.eligible(owner,entity)
                && (multiHit || !hits.contains(CombatTargets.living(entity).getUUID())));
    }
    @Override protected void onHitEntity(EntityHitResult result) {
        var target=CombatTargets.living(result.getEntity());
        if(level().isClientSide || !(getOwner() instanceof LivingEntity owner) || target==null
            || !CombatTargets.eligible(owner,target) || !multiHit && hits.contains(target.getUUID())) return;
        hits.add(target.getUUID());
        float armorPiercing=getIsCritical() && target.isAlive()?Math.min(1,Math.max(0,target.getHealth()-1)):0;
        // One collision is one capped damage event, including its legacy AP bonus.
        CombatTargets.attack(damageSources().indirectMagic(this,owner),(float)Math.max(1,getDamage())+armorPiercing,result.getEntity(),true,true);
        launchBlade.hit(owner,target);
        getKnockBack().action.accept(target);
    }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);launchBlade.save(tag);if(ownerUuid!=null) tag.putUUID("si_owner",ownerUuid);
        tag.putInt("si_age",age);tag.putBoolean("si_multi",multiHit);
        int i=0;for(UUID hit:hits) tag.putUUID("si_hit_"+i++,hit);tag.putInt("si_hits",i);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        launchBlade.load(tag);super.readAdditionalSaveData(tag);ownerUuid=tag.hasUUID("si_owner")?tag.getUUID("si_owner"):null;
        age=Math.max(0,tag.getInt("si_age"));multiHit=tag.getBoolean("si_multi");hits.clear();
        for(int i=0;i<Math.min(256,tag.getInt("si_hits"));i++) if(tag.hasUUID("si_hit_"+i)) hits.add(tag.getUUID("si_hit_"+i));
    }
    public static LegacyDrive radial(LivingEntity owner,Vec3 center,float yaw,float pitch,int life,int color,double damage) {
        if(owner.level().isClientSide) return null;
        var drive=new LegacyDrive(RevolutionArts.DRIVE.get(),owner.level());
        drive.setOwner(owner);drive.multiHit=false;drive.setDamage(damage);drive.setSpeed(0.5f);drive.setLifetime(life);
        drive.setRotationRoll(90+120*(owner.getRandom().nextFloat()-0.5f));drive.setColor(color);drive.setKnockBack(KnockBacks.cancel);
        Vec3 direction=Vec3.directionFromRotation(pitch,yaw);
        drive.setPos(center.subtract(direction.multiply(1,0.5,1)));
        drive.shoot(direction.x,direction.y,direction.z,0.5f,0);
        owner.level().addFreshEntity(drive);return drive;
    }
    public static LegacyDrive doSlash(LivingEntity owner,float roll,int life,Vec3 offset,boolean multi,double damage,float speed) {
        int color=BladeStateAccess.of(owner.getMainHandItem()).map(state->state.getColorCode()).orElse(0x3333ff);
        return doSlash(owner,roll,0,life,color,offset,multi,damage,KnockBacks.cancel,speed);
    }
    public static LegacyDrive doSlash(LivingEntity owner,float roll,float yaw,int life,int color,Vec3 offset,boolean multi,double damage,KnockBacks knockback,float speed) {
        if(owner.level().isClientSide) return null;
        var drive=new LegacyDrive(RevolutionArts.DRIVE.get(),owner.level());
        drive.setOwner(owner);drive.multiHit=multi;drive.setDamage(damage);drive.setSpeed(speed);drive.setLifetime(life);
        drive.setRotationRoll(roll);drive.setColor(color);drive.setKnockBack(knockback);
        drive.setPos(owner.position().add(0,owner.getEyeHeight()*0.75,0).add(owner.getLookAngle().scale(0.3)).add(offset));
        var direction=owner.getLookAngle().yRot(yaw);drive.shoot(direction.x,direction.y,direction.z,speed,0);
        owner.level().addFreshEntity(drive);return drive;
    }
}
