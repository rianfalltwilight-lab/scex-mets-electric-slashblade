package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.ability.StunManager;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.init.DefaultResources;
import mods.flammpfeil.slashblade.registry.combo.ComboState;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import mods.flammpfeil.slashblade.util.AttackManager;
import mods.flammpfeil.slashblade.util.TargetSelector;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.SISlashBlade;

public final class RevolutionArts {
    private static final DeferredRegister<SlashArts> ARTS=DeferredRegister.create(SlashArts.REGISTRY_KEY,SISlashBlade.MOD_ID);
    private static final DeferredRegister<ComboState> COMBOS=DeferredRegister.create(ComboState.REGISTRY_KEY,SISlashBlade.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES=DeferredRegister.create(Registries.ENTITY_TYPE,SISlashBlade.MOD_ID);
    public static final DeferredHolder<EntityType<?>,EntityType<LegacyDrive>> DRIVE=ENTITIES.register("legacy_drive",
        ()->EntityType.Builder.<LegacyDrive>of(LegacyDrive::new,MobCategory.MISC).sized(1,1).clientTrackingRange(25).updateInterval(1).build(SISlashBlade.id("legacy_drive").toString()));
    public static final DeferredHolder<EntityType<?>,EntityType<ParticleSword>> SWORD=ENTITIES.register("particle_sword",
        ()->EntityType.Builder.<ParticleSword>of(ParticleSword::new,MobCategory.MISC).sized(0.5f,0.5f)
            .clientTrackingRange(25).updateInterval(1).build(SISlashBlade.id("particle_sword").toString()));
    static {
        // Native judgement_cut_slash spawns another damaging cut on tick zero.
        // Legacy arts already applied their effect; share only its recovery animation.
        COMBOS.register("legacy_dimension_recovery",()->ComboState.Builder.newInstance()
            .startAndEnd(1923,1928).speed(0.4f).priority(50)
            .next(user->ResourceLocation.fromNamespaceAndPath("slashblade","none"))
            .nextOfTimeout(user->ResourceLocation.fromNamespaceAndPath("slashblade","judgement_cut_sheath"))
            .build());
        COMBOS.register("legacy_kiriorosi",()->ComboState.Builder.newInstance().startAndEnd(1800,1812).priority(50)
            .motionLoc(DefaultResources.ExMotionLocation).next(user->ResourceLocation.parse("slashblade:none"))
            .nextOfTimeout(user->ResourceLocation.parse("slashblade:none")).build());
        for(String name:new String[]{"high_energy_particle_flow","blood_revolution","craft_revolution"}) {
            var id=SISlashBlade.id(name);
            ARTS.register(name,()->new SlashArts(user->id).setComboStateSuper(user->id).setProudSoulCost(0));
            COMBOS.register(name,()->ComboState.Builder.newInstance().startAndEnd(1900,1923).priority(50)
                .motionLoc(DefaultResources.ExMotionLocation).next(user->ResourceLocation.fromNamespaceAndPath("slashblade","none"))
                .nextOfTimeout(user->SISlashBlade.id("legacy_dimension_recovery"))
                .clickAction(user->perform(user,name)).build());
        }
    }
    public static void register(IEventBus bus) { ARTS.register(bus);COMBOS.register(bus);ENTITIES.register(bus); }
    public static Entity target(LivingEntity user,double range) {
        return target(user,range,30,35);
    }
    private static Entity target(LivingEntity user,double range,int searchEnd,double searchRange) {
        var state=BladeStateAccess.of(user.getMainHandItem()).orElseThrow();
        Entity locked=state.getTargetEntity(user.level());
        if(locked instanceof LivingEntity living && living.distanceTo(user)<range && CombatTargets.permitted(user,living)
            && TargetSelector.lockon.test(user,living) && visible(user,living)) return living;
        for(int distance=2;distance<searchEnd;distance+=2) {
            var box=user.getBoundingBox().inflate(2,0.25,2).move(user.getLookAngle().scale(distance));
            var targets=CombatTargets.within(user.level(),user,box,searchRange);
            Entity nearest=null;double best=searchRange*searchRange;
            for(Entity entity:targets) if(entity instanceof LivingEntity && entity.distanceToSqr(user)<best && visible(user,entity)) {
                nearest=entity;best=entity.distanceToSqr(user);
            }
            if(nearest!=null) return nearest;
        }
        return null;
    }
    static boolean visible(LivingEntity user,Entity target) {
        return CombatTargets.clipLoaded(user.level(),user.getEyePosition(),target.getEyePosition(),user)
            .filter(hit->hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS).isPresent();
    }
    public static ParticleSword spawnSword(LivingEntity user,Entity target,double damage,int delay,int lifetime,int color) {
        return spawnSword(user,user.getMainHandItem(),target,damage,delay,lifetime,color);
    }
    public static ParticleSword spawnSword(LivingEntity user,net.minecraft.world.item.ItemStack source,Entity target,double damage,int delay,int lifetime,int color) {
        var sword=createSword(user,source,target,damage,delay,lifetime,color);
        user.level().addFreshEntity(sword);return sword;
    }
    private static ParticleSword createSword(LivingEntity user,net.minecraft.world.item.ItemStack source,Entity target,double damage,int delay,int lifetime,int color) {
        ParticleSword sword=new ParticleSword(SWORD.get(),user.level());
        // The blade that produced this hit may already be in another slot or container.
        // Capture it before setOwner's main-hand fallback, keeping ownership only for attribution.
        sword.captureBlade(source);
        sword.setOwner(user);sword.setDamage(damage);sword.setColor(color);sword.setRoll(90);
        double spread=(user.getRandom().nextDouble()-0.5)*2;
        double yaw=Math.toRadians(-user.getYRot()+90);
        sword.setPos(user.getX()+spread*Math.sin(yaw)*2,user.getY()+(1-Math.abs(spread))*2,user.getZ()+spread*Math.cos(yaw)*2);
        sword.configure(target,delay,lifetime);
        return sword;
    }
    private static void perform(LivingEntity user,String art) {
        if(user.level().isClientSide) return;
        var stack=user.getMainHandItem();
        if(!(stack.getItem() instanceof ElectricBladeItem blade) || blade.getEnergy(stack)<=0
            || BladeStateAccess.of(stack).orElseThrow().isBroken()) return;
        Entity target=art.equals("high_energy_particle_flow")?target(user,30,20,30):target(user,50);
        if(target==null) {BladeStateAccess.of(stack).orElseThrow().updateComboSeq(user,SISlashBlade.id("legacy_kiriorosi"));return;}
        if(!blade.spend(stack,org.scex.sislashblade.ArtCost.REVOLUTION.eu())) return;
        var state=BladeStateAccess.of(stack).orElseThrow();
        int power=EnchantmentHelper.getItemEnchantmentLevel(user.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER),stack);
        if(!CombatTargets.meleeAttack(user,target)) {blade.addEnergy(stack,org.scex.sislashblade.ArtCost.REVOLUTION.eu());return;}
        target.setDeltaMovement(Vec3.ZERO);target.hasImpulse=true;
        if(target instanceof LivingEntity living) StunManager.setStun(living);
        int count,lifetime;double damage;
        if(art.equals("high_energy_particle_flow")) {
            count=10+Math.min(11,state.getRefine())*3;lifetime=45;
            damage=15+state.getAttackAmplifier()*(power/5.0f);
        } else {
            if(target instanceof LivingEntity living) {
                living.addEffect(new MobEffectInstance(MobEffects.POISON,100,4));
                if(living.isAlive()) CombatTargets.extraDamage(user,target,living.getHealth()/2);
            }
            if(art.equals("blood_revolution")) {
                count=35;lifetime=50;damage=500+state.getAttackAmplifier()*power+state.getRefine()*5L;
            } else {
                count=7;lifetime=45;
                damage=target instanceof LivingEntity living?living.getMaxHealth()*(1+user.getRandom().nextDouble()*20)
                    :400+state.getAttackAmplifier()*(power*state.getRefine()+1)/2;
            }
        }
        int[] colors={16711680,16776960,255,65280,65535,41215,9072383};
        for(int i=0;i<count && target.isAlive();i++) {
            int color=art.equals("craft_revolution")?colors[i%7]:art.equals("blood_revolution")?(i%2==0?0xFFA07A:0xFF6347):0x00CED1;
            var sword=createSword(user,stack,target,damage,art.equals("craft_revolution")?i+1:1+i/2,lifetime,color);
            sword.setExplosive(art.equals("high_energy_particle_flow") && i%2==0);
            if(art.equals("blood_revolution")) {
                double spread=Math.cos(3*i)+3*Math.cos(i*Math.PI)+0.5;
                sword.setPos(user.getX()+spread,user.getY()+Math.tan(3*i)+0.5,user.getZ()+spread);
            }
            user.level().addFreshEntity(sword);
        }
        if(art.equals("craft_revolution") && target.isAlive()) FoxArts.controller(user,"craft",damage);
        state.updateComboSeq(user,SISlashBlade.id("legacy_kiriorosi"));
    }
}
