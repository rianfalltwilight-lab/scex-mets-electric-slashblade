package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.ability.Untouchable;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.init.DefaultResources;
import mods.flammpfeil.slashblade.registry.combo.ComboState;

import mods.flammpfeil.slashblade.slasharts.SlashArts;
import mods.flammpfeil.slashblade.util.AttackManager;
import mods.flammpfeil.slashblade.util.KnockBacks;
import mods.flammpfeil.slashblade.util.TargetSelector;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.SISlashBlade;

public final class FoxArts {
    private static final DeferredRegister<SlashArts> ARTS=DeferredRegister.create(SlashArts.REGISTRY_KEY,SISlashBlade.MOD_ID);
    private static final DeferredRegister<ComboState> COMBOS=DeferredRegister.create(ComboState.REGISTRY_KEY,SISlashBlade.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES=DeferredRegister.create(Registries.ENTITY_TYPE,SISlashBlade.MOD_ID);
    public static final DeferredHolder<EntityType<?>,EntityType<DimensionField>> DIMENSION=ENTITIES.register("dimension_field",
        ()->EntityType.Builder.<DimensionField>of(DimensionField::new,MobCategory.MISC).sized(2,2).clientTrackingRange(25).updateInterval(1).build(SISlashBlade.id("dimension_field").toString()));
    public static final DeferredHolder<EntityType<?>,EntityType<BladeField>> FIELD=ENTITIES.register("blade_field",
        ()->EntityType.Builder.<BladeField>of(BladeField::new,MobCategory.MISC).sized(1,1).clientTrackingRange(25).updateInterval(1).build(SISlashBlade.id("blade_field").toString()));
    static {
        ARTS.register("spear",()->new SlashArts(user->SISlashBlade.id("spear")).setComboStateSuper(user->SISlashBlade.id("spear")).setProudSoulCost(0));
        ARTS.register("slash_dimension",()->new SlashArts(user->SISlashBlade.id("slash_dimension"))
            .setComboStateJust(user->SISlashBlade.id("slash_dimension_just"))
            .setComboStateSuper(user->{ if(!user.level().isClientSide) Untouchable.setUntouchable(user,35); return ResourceLocation.fromNamespaceAndPath("slashblade","judgement_cut_end"); }).setProudSoulCost(0));
        for(String name:new String[]{"spear","slash_dimension","slash_dimension_just"}) {
            COMBOS.register(name,()->ComboState.Builder.newInstance().startAndEnd(name.equals("spear")?34:1900,name.equals("spear")?55:1923).priority(50)
                .motionLoc(name.equals("spear")?DefaultResources.testLocation:DefaultResources.ExMotionLocation).next(user->ResourceLocation.fromNamespaceAndPath("slashblade","none"))
                .nextOfTimeout(user->name.equals("spear")?ResourceLocation.parse("slashblade:piercing_end"):SISlashBlade.id("legacy_dimension_recovery"))
                .clickAction(user->perform(user,name)).build());
        }
    }
    public static void register(IEventBus bus) { ARTS.register(bus);COMBOS.register(bus);ENTITIES.register(bus); }
    public static void controller(LivingEntity owner,String mode,double damage) {
        BladeField field=new BladeField(FIELD.get(),owner.level());field.setOwner(owner);field.setPos(owner.position());field.configure(mode,damage);owner.level().addFreshEntity(field);
    }
    private static Entity findDimensionTarget(LivingEntity user,int lockedRange) {
        Entity locked=BladeStateAccess.of(user.getMainHandItem()).orElseThrow().getTargetEntity(user.level());
        if(locked instanceof LivingEntity living && living.distanceTo(user)<lockedRange && CombatTargets.eligible(user,living) && RevolutionArts.visible(user,living)) return living;
        for(int distance=2;distance<20;distance+=2) {
            var box=user.getBoundingBox().inflate(8,0.25,8).move(user.getLookAngle().scale(distance));
            var candidate=user.level().getEntitiesOfClass(LivingEntity.class,box,e->e!=user && CombatTargets.eligible(user,e))
                .stream().filter(e->e.distanceToSqr(user)<900 && RevolutionArts.visible(user,e)).min(java.util.Comparator.comparingDouble(e->e.distanceToSqr(user)));
            if(candidate.isPresent()) return candidate.get();
        }
        return null;
    }
    private static void perform(LivingEntity user,String art) {
        if(user.level().isClientSide) return;
        var stack=user.getMainHandItem();if(!(stack.getItem() instanceof ElectricBladeItem blade)
            || blade.getEnergy(stack)<=0 || BladeStateAccess.of(stack).orElseThrow().isBroken()) return;
        Entity target=findDimensionTarget(user,art.equals("slash_dimension_just")?30:40);
        // Old targeted just dimension skips the EU call; retain that branch explicitly.
        boolean freeJust=art.equals("slash_dimension_just") && target!=null;
        if(!freeJust && !blade.spend(stack,org.scex.sislashblade.ArtCost.FOX.eu())) return;
        if(art.equals("spear")) {
            double speed=user.onGround()?7:8.4;
            double yaw=Math.toRadians(user.getYRot());
            user.setDeltaMovement(-Math.sin(yaw)*speed,user.getDeltaMovement().y,Math.cos(yaw)*speed);user.hasImpulse=true;
            user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST,300,2));
            user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,300,2));
            user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,250,2));
            controller(user,"spear",0);
            Untouchable.setUntouchable(user,5);
            for(int i=0;i<24;i++) LegacyDrive.radial(user,user.position().add(0,user.getEyeHeight()/2,0),
                user.getYRot()+30*i+(user.getRandom().nextFloat()-0.5f)*30,
                user.getXRot()+30*i+(user.getRandom().nextFloat()-0.5f)*30,25,0x3333ff,7);
            user.level().playSound(null,user.blockPosition(),SoundEvents.GENERIC_EXPLODE.value(),SoundSource.PLAYERS,1.2f,1.2f);
        } else {
            var state=BladeStateAccess.of(stack).orElseThrow();
            int power=EnchantmentHelper.getItemEnchantmentLevel(user.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER),stack);
            double damage=10+state.getAttackAmplifier()*power;
            Vec3 pos;
            if(target==null) {
                var trace=CombatTargets.clipLoaded(user.level(),user.getEyePosition(),user.getEyePosition().add(user.getLookAngle().scale(5)),user);
                if(trace.isEmpty()) {if(!freeJust)blade.addEnergy(stack,org.scex.sislashblade.ArtCost.FOX.eu());return;}
                pos=trace.get().getLocation();
            } else pos=target.getBoundingBox().getCenter();
            if(target!=null) {
                double radius=freeJust?4:8;
                boolean accepted=false;
                for(var enemy:CombatTargets.within(user.level(),user,target.getBoundingBox().inflate(radius,0.25,radius),40)) accepted|=CombatTargets.meleeAttack(user,enemy);
                if(!accepted) {if(!freeJust)blade.addEnergy(stack,org.scex.sislashblade.ArtCost.FOX.eu());return;}
            }
            DimensionField field=new DimensionField(DIMENSION.get(),user.level());field.setOwner(user);field.setPos(pos);field.setDamage(damage);field.setColor(0xFF1493);field.setLifetime(target!=null && !freeJust?40:60);field.setIsCritical(freeJust || target==null);user.level().addFreshEntity(field);
            boolean just=art.equals("slash_dimension_just");
            if((target!=null && (!just || power>0)) || target==null && just) for(int i=0;i<5;i++) {
                float yaw=(just?(target==null?0:target.getYRot()):user.getYRot())+60*i+(user.getRandom().nextFloat()-0.5f)*60;
                float pitch=(just?0:user.getXRot()+60*i)+(user.getRandom().nextFloat()-0.5f)*60;
                Vec3 center=just?(target==null?pos:target.position().add(0,target.getEyeHeight()/2,0)):pos.add(0,user.getEyeHeight()/2,0);
                var drive=LegacyDrive.radial(user,center,yaw,pitch,freeJust?8:20,0xFF33FF,Math.min(1,damage/3));
                if(freeJust && drive!=null && user.getData(mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank.RANK_POINT.get()).getRank(user.level().getGameTime()).level>=5
                    && !state.isBroken() && !state.isSealed()) drive.setIsCritical(true);
            }
            user.level().playSound(null,user.blockPosition(),SoundEvents.ENDERMAN_TELEPORT,SoundSource.PLAYERS,0.5f,1);
        }
    }
}
