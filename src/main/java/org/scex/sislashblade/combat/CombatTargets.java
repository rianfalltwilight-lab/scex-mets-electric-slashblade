package org.scex.sislashblade.combat;

import java.util.List;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import mods.flammpfeil.slashblade.util.TargetSelector;

/** Shared targeting, successful-hit settlement and non-loading geometry queries. */
public final class CombatTargets {
    private static final ThreadLocal<Boolean> DERIVED_HIT=new ThreadLocal<>();
    private static final ThreadLocal<MeleeAttempt> MELEE_ATTEMPT=new ThreadLocal<>();
    private static final ThreadLocal<DamageAttempt> DAMAGE_ATTEMPT=new ThreadLocal<>();
    private static final class MeleeAttempt {
        final LivingEntity owner,target;
        /** adapted: AttackHelper reported this swing itself. observed: real damage was seen on the event bus. */
        boolean adapted,accepted,observed;
        MeleeAttempt(LivingEntity owner,LivingEntity target) {this.owner=owner;this.target=target;}
        /** Old Dream Reforged settles legacy-mode melee without AttackHelper; rely on the observed damage there. */
        boolean settled() {return adapted?accepted:observed;}
    }
    private static final class DamageAttempt {
        final LivingEntity target;
        final net.minecraft.world.damagesource.DamageSource source;
        boolean applied;
        DamageAttempt(LivingEntity target,net.minecraft.world.damagesource.DamageSource source) {
            this.target=target;this.source=source;
        }
    }
    private CombatTargets() {}
    public static void register() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(CombatTargets::damageApplied);
    }
    private static void damageApplied(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        // Post also fires for a fully blocked hit. Absorption is a successful hit even
        // when no red hearts are lost; a shield block or complete damage veto is not.
        boolean applied=event.getNewDamage()>0
            || event.getReduction(net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ABSORPTION)>0;
        var damage=DAMAGE_ATTEMPT.get();
        if(applied && damage!=null && damage.target==event.getEntity() && damage.source==event.getSource())damage.applied=true;
        // Electric melee normally reports the precise hurt result through the narrow native
        // adapter. Ordinary blades and a replaced melee pipeline fall back to this observation.
        var melee=MELEE_ATTEMPT.get();
        if(applied && melee!=null && melee.target==event.getEntity()
            && event.getSource().getEntity()==melee.owner)melee.observed=true;
    }
    public static boolean isDerivedHit() {return Boolean.TRUE.equals(DERIVED_HIT.get());}
    public static void derivedHit(Runnable action) {
        Boolean previous=DERIVED_HIT.get();DERIVED_HIT.set(true);
        try {action.run();} finally {if(previous==null)DERIVED_HIT.remove();else DERIVED_HIT.set(previous);}
    }
    public static boolean permitted(LivingEntity owner,Entity target) {
        if(target instanceof net.neoforged.neoforge.entity.PartEntity<?> part)target=part.getParent();
        if(target==owner || target instanceof mods.flammpfeil.slashblade.entity.BladeStandEntity)return false;
        if(target instanceof OwnableEntity pet && owner.getUUID().equals(pet.getOwnerUUID()))return false;
        if(target instanceof Player victim && owner instanceof Player attacker) {
            if(attacker.getTeam()!=null && attacker.getTeam().isAlliedTo(victim.getTeam()))return false;
            if(!mods.flammpfeil.slashblade.SlashBladeConfig.PVP_ENABLE.get())return false;
            if(victim.isCreative() || victim.isSpectator() || !attacker.canHarmPlayer(victim))return false;
            var server=owner.getServer();if(server!=null && !server.isPvpAllowed())return false;
        }
        return true;
    }
    public static LivingEntity living(Entity target) {
        if(target instanceof net.neoforged.neoforge.entity.PartEntity<?> part)target=part.getParent();
        return target instanceof LivingEntity living?living:null;
    }
    public static boolean eligible(LivingEntity owner,Entity target) {
        var living=living(target);
        return living!=null && permitted(owner,target) && TargetSelector.test.test(owner,living);
    }
    public static boolean attack(net.minecraft.world.damagesource.DamageSource source,float amount,Entity target,boolean forceHit,boolean resetHit) {
        if(target.level().isClientSide || amount<0 || !Float.isFinite(amount)
            || target instanceof mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword
            || source.getEntity() instanceof LivingEntity owner && !permitted(owner,target))return false;
        var parent=living(target);
        int oldTarget=target.invulnerableTime,oldParent=parent==null?0:parent.invulnerableTime;
        if(forceHit) {target.invulnerableTime=0;if(parent!=null)parent.invulnerableTime=0;}
        boolean accepted=false;
        try {accepted=settledHurt(target,source,amount);return accepted;}
        finally {
            if(!accepted) {target.invulnerableTime=oldTarget;if(parent!=null)parent.invulnerableTime=oldParent;}
            else if(resetHit) {target.invulnerableTime=0;if(parent!=null)parent.invulnerableTime=0;}
        }
    }
    private static boolean settledHurt(Entity target,net.minecraft.world.damagesource.DamageSource source,float amount) {
        var parent=living(target);
        // Pure control intentionally keeps vanilla hurt(0), including its feedback and
        // IncomingDamage cancellation. It is not a claim that health damage occurred.
        if(amount==0 || parent==null)return target.hurt(source,amount);
        var previous=DAMAGE_ATTEMPT.get();var attempt=new DamageAttempt(parent,source);
        DAMAGE_ATTEMPT.set(attempt);
        try {return target.hurt(source,amount) && attempt.applied;}
        finally {if(previous==null)DAMAGE_ATTEMPT.remove();else DAMAGE_ATTEMPT.set(previous);}
    }
    public static boolean controlHit(net.minecraft.world.damagesource.DamageSource source,Entity target,boolean forceHit,boolean resetHit) {
        return attack(source,0,target,forceHit,resetHit);
    }
    /** Called at AttackHelper's hurt expression, before native hit effects and item wear. */
    public static boolean nativeMeleeHit(LivingEntity owner,Entity target,net.minecraft.world.damagesource.DamageSource source,float amount) {
        boolean accepted=attack(source,amount,target,false,false);
        var attempt=MELEE_ATTEMPT.get();
        if(attempt!=null && attempt.owner==owner && attempt.target==living(target)) {attempt.adapted=true;attempt.accepted|=accepted;}
        return accepted;
    }
    /** Observe native damage completion without replacing its enchantment/rank pipeline. */
    public static boolean meleeAttack(LivingEntity owner,Entity target) {
        if(owner.level().isClientSide || !eligible(owner,target))return false;
        var previous=MELEE_ATTEMPT.get();var attempt=new MeleeAttempt(owner,living(target));
        int oldTarget=target.invulnerableTime,oldParent=attempt.target.invulnerableTime;
        MELEE_ATTEMPT.set(attempt);
        try {
            mods.flammpfeil.slashblade.util.AttackManager.doMeleeAttack(owner,target,true,true);
            return attempt.settled();
        } finally {
            if(!attempt.settled()) {target.invulnerableTime=oldTarget;attempt.target.invulnerableTime=oldParent;}
            if(previous==null)MELEE_ATTEMPT.remove();else MELEE_ATTEMPT.set(previous);
        }
    }
    public static boolean extraDamage(LivingEntity owner,Entity target,float amount) {
        return amount>0 && attack(owner.damageSources().indirectMagic(owner,owner),amount,target,true,true);
    }
    public static List<Entity> within(Level level,LivingEntity owner,AABB area,double reach) {
        var seen=new java.util.HashSet<java.util.UUID>();
        return candidates(level,owner,area,reach).stream()
            .filter(target->seen.add(living(target)==null?target.getUUID():living(target).getUUID())).toList();
    }
    static List<Entity> candidates(Level level,LivingEntity owner,AABB area,double reach) {
        CombatMetrics.count(CombatMetrics.Counter.TARGET_QUERIES);
        return TargetSelector.getTargettableEntitiesWithinAABB(level,owner,area,reach).stream()
            .filter(target->target.getBoundingBox().intersects(area) && permitted(owner,target)).distinct().toList();
    }
    /** Check every crossed cell before any block lookup; hasChunkAt never creates a chunk. */
    public static boolean loadedSegment(Level level,Vec3 from,Vec3 to) {
        CombatMetrics.count(CombatMetrics.Counter.LOADED_SEGMENT_CHECKS);
        if(!Double.isFinite(from.lengthSqr()) || !Double.isFinite(to.lengthSqr()))return false;
        if(!level.hasChunkAt(net.minecraft.core.BlockPos.containing(from))
            || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(to)))return false;
        return BlockGetter.traverseBlocks(from,to,level,
            (world,pos)->world.hasChunkAt(pos)?null:Boolean.FALSE,world->Boolean.TRUE);
    }
    public static Optional<BlockHitResult> clipLoaded(Level level,Vec3 from,Vec3 to,Entity context) {
        if(!loadedSegment(level,from,to))return Optional.empty();
        CombatMetrics.count(CombatMetrics.Counter.BLOCK_RAYS);
        return Optional.of(level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,context)));
    }
    /** Vanilla explosion sampling, with unloaded rays treated as occluded. */
    public static float exposure(Vec3 center,Entity target) {
        AABB box=target.getBoundingBox();
        double sx=1/((box.maxX-box.minX)*2+1),sy=1/((box.maxY-box.minY)*2+1),sz=1/((box.maxZ-box.minZ)*2+1);
        double ox=(1-Math.floor(1/sx)*sx)/2,oz=(1-Math.floor(1/sz)*sz)/2;
        int visible=0,total=0;
        for(double x=0;x<=1;x+=sx)for(double y=0;y<=1;y+=sy)for(double z=0;z<=1;z+=sz) {
            Vec3 sample=new Vec3(net.minecraft.util.Mth.lerp(x,box.minX,box.maxX)+ox,
                net.minecraft.util.Mth.lerp(y,box.minY,box.maxY),net.minecraft.util.Mth.lerp(z,box.minZ,box.maxZ)+oz);
            if(clipLoaded(target.level(),sample,center,target).filter(hit->hit.getType()==HitResult.Type.MISS).isPresent())visible++;
            total++;
        }
        return total==0?0:(float)visible/total;
    }
}
