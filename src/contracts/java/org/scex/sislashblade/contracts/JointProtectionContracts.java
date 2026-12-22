package org.scex.sislashblade.contracts;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.scex.sislashblade.*;
import org.scex.sislashblade.combat.*;

/** Observational regression: never equate successful execution with protection passing. */
final class JointProtectionContracts {
    private static void gaia(ServerLevel world,net.minecraft.server.level.ServerPlayer sink,Map<String,Object> report) {
        var id=net.minecraft.resources.ResourceLocation.parse("botania:gaia_guardian");
        if(!net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(id)) {
            report.put("joint_gaia","Not tested: Botania absent");return;
        }
        var owner=new net.minecraft.server.level.ServerPlayer(world.getServer(),world,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SIGaiaProbe"),net.minecraft.server.level.ClientInformation.createDefault());
        owner.connection=sink.connection;owner.setPos(sink.position());world.addNewPlayer(owner);
        owner.setItemSlot(EquipmentSlot.MAINHAND,SISlashBlade.BLADES.get("fox_elf").get().getDefaultInstance());
        var passed=new LinkedHashMap<String,Object>();
        try {
            for(String attack:List.of("percentage","spear","critical_wave"))for(boolean protectedPhase:List.of(true,false)) {
                var boss=(LivingEntity)net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(id).create(world);
                // Match the real ritual spawn: UNBOUND_POS overflows the cleanup search box.
                var source=boss.getClass().getDeclaredMethod("setSource",net.minecraft.core.BlockPos.class);
                source.setAccessible(true);source.invoke(boss,owner.blockPosition());
                boss.setPos(owner.position().add(0,0,2));world.addFreshEntity(boss);
                var beforeEntities=new HashSet<UUID>();world.getAllEntities().forEach(e->beforeEntities.add(e.getUUID()));
                try {
                    boss.getClass().getMethod("setInvulTime",int.class).invoke(boss,protectedPhase?100:0);
                    boss.invulnerableTime=0;float before=boss.getHealth();
                    if(attack.equals("percentage"))CombatTargets.extraDamage(owner,boss,before/2);
                    else if(attack.equals("spear")) {
                        mods.flammpfeil.slashblade.registry.ComboStateRegistry.REGISTRY.get(SISlashBlade.id("spear")).clickAction(owner);
                        var fields=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!beforeEntities.contains(e.getUUID()) && e instanceof BladeField)fields.add(e);});
                        fields.forEach(Entity::tick);
                    } else {
                        var wave=LegacyDrive.doSlash(owner,90,40,net.minecraft.world.phys.Vec3.ZERO,false,1000,0);
                        wave.setIsCritical(true);wave.setPos(boss.position());wave.tick();
                    }
                    float lost=before-boss.getHealth();boolean pass=protectedPhase?lost==0:lost>0 && lost<=32;
                    passed.put(attack+"_"+protectedPhase,Map.of("lost",lost,"pass",pass));
                    if(!pass)throw new AssertionError("Gaia "+attack+" protected="+protectedPhase+" lost="+lost);
                } finally {
                    var created=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!beforeEntities.contains(e.getUUID()))created.add(e);});created.forEach(Entity::discard);boss.discard();
                }
            }
        } catch(ReflectiveOperationException error) {throw new AssertionError(error);}
        finally {report.put("joint_gaia",passed);owner.discard();}
    }
    private static void repair(ServerLevel world,net.minecraft.server.level.ServerPlayer owner,Map<String,Object> report) {
        try {
            var api=Class.forName("org.scex.slashbladelegacy.LegacySheathingRepair");
            var stack=SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance();
            var item=(ElectricBladeItem)stack.getItem();item.setEnergy(stack,item.getMaxEnergy()/2);
            owner.setItemSlot(EquipmentSlot.MAINHAND,stack);owner.setOnGround(false);
            var state=mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess.of(stack).orElseThrow();
            state.setProudSoulCount(1000);
            long before=item.getEnergy(stack);int damage=stack.getDamageValue();
            api.getMethod("credit",net.minecraft.world.entity.player.Player.class,net.minecraft.world.item.ItemStack.class,int.class).invoke(null,owner,stack,5);
            if(item.getEnergy(stack)!=before)throw new AssertionError("Credit repaired electric blade before sheath");
            state.updateComboSeq(owner,net.minecraft.resources.ResourceLocation.parse("slashblade_legacy_compat:noutou"));
            state.setLastActionTime(world.getGameTime()-11);state.resolvCurrentComboState(owner);
            api.getMethod("tick",net.minecraft.world.entity.player.Player.class).invoke(null,owner);
            long after=item.getEnergy(stack);
            long expected=org.scex.sislashblade.energy.EnergyMath.applyDamageDelta(before,-Math.min(damage,5),item.getMaxEnergy(),stack.getMaxDamage());
            if(after!=expected || after<=before)throw new AssertionError("Sheathing EU settlement "+before+" -> "+after+" expected "+expected);
            item.reconcile(stack);api.getMethod("tick",net.minecraft.world.entity.player.Player.class).invoke(null,owner);
            if(item.getEnergy(stack)!=after)throw new AssertionError("Sheathing double credited EU");
            report.put("joint_dev7_electric_sheathing",Map.of("before_eu",before,"after_eu",after,"deferred",true,"single_settlement",true));
        } catch(ReflectiveOperationException error) {throw new AssertionError(error);}
    }
    private static void meleeResults(ServerLevel world,net.minecraft.server.level.ServerPlayer owner,Map<String,Object> report) {
        var target=EntityType.ZOMBIE.create(world);
        if(target==null)throw new AssertionError("melee acceptance target");
        target.setNoAi(true);target.setNoGravity(true);target.setPos(owner.position().add(0,0,2));
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);target.setHealth(target.getMaxHealth());
        world.addFreshEntity(target);
        int[] mode={0},incoming={0};
        java.util.function.Consumer<LivingIncomingDamageEvent> cancel=event->{
            if(event.getEntity()==target){incoming[0]++;if(mode[0]==1)event.setCanceled(true);}
        };
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre> zero=event->{
            if(event.getEntity()==target && mode[0]==2)event.setNewDamage(0);
        };
        NeoForge.EVENT_BUS.addListener(cancel);NeoForge.EVENT_BUS.addListener(zero);
        try {
            owner.removeAllEffects();owner.setOnGround(true);owner.fallDistance=0;
            owner.setItemSlot(EquipmentSlot.MAINHAND,SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance());
            float health=target.getHealth();
            if(!CombatTargets.meleeAttack(owner,target) || target.getHealth()>=health)throw new AssertionError("positive native melee did not settle");
            target.setHealth(health);target.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(100);target.setAbsorptionAmount(100);
            float beforeAbsorption=target.getAbsorptionAmount();
            if(beforeAbsorption!=100)throw new AssertionError("absorption fixture was clamped: max="+target.getMaxAbsorption()+" actual="+beforeAbsorption);
            boolean absorbedAccepted=CombatTargets.meleeAttack(owner,target);
            var absorptionObservation=Map.of("accepted",absorbedAccepted,"health_before",health,"health_after",target.getHealth(),
                "absorption_before",beforeAbsorption,"absorption_after",target.getAbsorptionAmount());
            report.put("native_melee_absorption_observation",absorptionObservation);
            if(!absorbedAccepted || target.getHealth()!=health || target.getAbsorptionAmount()>=beforeAbsorption)
                throw new AssertionError("absorption-only melee was not accepted: "+absorptionObservation);
            target.setAbsorptionAmount(0);mode[0]=1;incoming[0]=0;
            if(CombatTargets.meleeAttack(owner,target) || incoming[0]==0 || target.getHealth()!=health)
                throw new AssertionError("canceled native melee was accepted");
            mode[0]=2;
            if(CombatTargets.meleeAttack(owner,target) || target.getHealth()!=health)
                throw new AssertionError("zeroed damage incorrectly authorized later melee effects");
            mode[0]=0;
            target.setItemSlot(EquipmentSlot.OFFHAND,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SHIELD));
            target.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND);
            for(int tick=0;tick<6;tick++)target.tick();
            target.clearFire();target.setHealth(health);
            owner.setPos(target.position().add(0,0,-2));target.setYRot(180);target.setYHeadRot(180);target.setYBodyRot(180);target.setXRot(0);
            if(!target.isBlocking())throw new AssertionError("shield fixture never entered blocking state");
            if(!target.isDamageSourceBlocked(owner.damageSources().playerAttack(owner)))
                throw new AssertionError("shield fixture did not face the actual native player-attack source");
            var shieldEvents=new ArrayList<Map<String,Object>>();
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent> shield=event->{
                if(event.getEntity()==target)shieldEvents.add(Map.of("original_block",event.getOriginalBlock(),
                    "blocked",event.getBlocked(),"blocked_damage",event.getBlockedDamage()));
            };
            NeoForge.EVENT_BUS.addListener(shield);
            try {
                boolean shieldAccepted=CombatTargets.meleeAttack(owner,target);
                var shieldObservation=Map.of("accepted",shieldAccepted,"health_before",health,"health_after",target.getHealth(),"events",shieldEvents);
                report.put("native_melee_shield_observation",shieldObservation);
                if(shieldEvents.stream().noneMatch(e->Boolean.TRUE.equals(e.get("original_block"))
                    && Boolean.TRUE.equals(e.get("blocked")) && ((Number)e.get("blocked_damage")).floatValue()>0))
                    throw new AssertionError("native shield did not actually block damage: "+shieldObservation);
                if(shieldAccepted || target.getHealth()!=health)
                    throw new AssertionError("fully shield-blocked melee was accepted: "+shieldObservation);
            } finally {NeoForge.EVENT_BUS.unregister(shield);}
            report.put("native_melee_positive_absorption_cancel_zero_and_shield",true);
        } finally {NeoForge.EVENT_BUS.unregister(cancel);NeoForge.EVENT_BUS.unregister(zero);target.discard();}
    }
    static void run(ServerLevel world, Map<String,Object> results) {
        var existingEntities=new HashSet<UUID>();world.getAllEntities().forEach(entity->existingEntities.add(entity.getUUID()));
        var owner=new net.neoforged.neoforge.common.util.FakePlayer(world,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SIJointProbe"));
        net.minecraft.world.entity.monster.Zombie[] victim={null};
        var origin=world.getSharedSpawnPos().getCenter().add(0,60,0);
        owner.setPos(origin);
        world.addFreshEntity(owner);
        var observations=new LinkedHashMap<String,Object>();
        int[] mode={0},events={0};
        java.util.function.Consumer<LivingIncomingDamageEvent> listener=event->{
            if(event.getEntity()!=victim[0])return;
            events[0]++;
            if(mode[0]==1)event.setCanceled(true);
            if(mode[0]==2)event.setAmount(Math.min(5,event.getAmount()));
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            for(int test=0;test<3;test++) {
                mode[0]=test;events[0]=0;
                var target=EntityType.ZOMBIE.create(world);victim[0]=target;
                target.setPos(origin.add(0,0,2));world.addFreshEntity(target);
                target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10000);
                target.setHealth(target.getMaxHealth());float before=target.getHealth();target.setInvulnerable(test==0);target.invulnerableTime=0;
                var motion=new net.minecraft.world.phys.Vec3(0.15,0.05,0);target.setDeltaMovement(motion);
                var stack=SISlashBlade.BLADES.get("fox_elf").get().getDefaultInstance();
                owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
                var previous=new HashSet<UUID>();world.getAllEntities().forEach(e->previous.add(e.getUUID()));
                mods.flammpfeil.slashblade.registry.ComboStateRegistry.REGISTRY.get(SISlashBlade.id("spear")).clickAction(owner);
                var created=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!previous.contains(e.getUUID()))created.add(e);});
                if(created.stream().filter(e->e instanceof BladeField).count()!=1)throw new AssertionError("spear protection fixture did not create its controller");
                created.stream().filter(e->e instanceof BladeField).forEach(Entity::tick);
                float lost=before-target.getHealth();
                if(test>0 && events[0]==0)throw new AssertionError("spear protection fixture never reached damage event");
                if(test<2 && (!target.getActiveEffects().isEmpty() || target.isOnFire() || !target.getDeltaMovement().equals(motion)))
                    throw new AssertionError("blocked spear changed target effects/fire/motion");
                observations.put(new String[]{"invulnerable","cancel_damage_event","five_hp_per_hit_cap"}[test],Map.of("health_before",before,"health_lost",lost,"damage_events",events[0],"protection_pass",test==2?lost>0 && lost<=5:lost==0));
                created.forEach(Entity::discard);
                target.discard();
            }
            results.put("joint_protection_observations",observations);
            for(var entry:observations.entrySet()) {
                if(!Boolean.TRUE.equals(((Map<?,?>)entry.getValue()).get("protection_pass")))
                    throw new AssertionError("Protection bypass: "+entry.getKey());
            }
            var extra=new LinkedHashMap<String,Object>();
            for(int test=0;test<3;test++) {
                mode[0]=test;events[0]=0;
                var target=EntityType.ZOMBIE.create(world);victim[0]=target;
                target.setPos(origin.add(0,0,2));world.addFreshEntity(target);
                target.setHealth(target.getMaxHealth());float before=target.getHealth();
                target.setInvulnerable(test==0);target.invulnerableTime=0;
                CombatTargets.extraDamage(owner,target,before/2);
                float lost=before-target.getHealth();target.discard();
                boolean pass=test==2?lost>0 && lost<=5:lost==0;
                extra.put(Integer.toString(test),Map.of("lost",lost,"events",events[0],"pass",pass));
                if(!pass)throw new AssertionError("Extra damage protection "+test+": "+lost);
            }
            results.put("joint_extra_damage_protection",extra);
            mode[0]=1;events[0]=0;
            var protectedTarget=EntityType.ZOMBIE.create(world);victim[0]=protectedTarget;
            protectedTarget.setPos(origin.add(0,0,2));world.addFreshEntity(protectedTarget);
            protectedTarget.invulnerableTime=7;
            var protectedMotion=new net.minecraft.world.phys.Vec3(0.1,0.2,0.3);protectedTarget.setDeltaMovement(protectedMotion);
            var protectedBlade=SISlashBlade.BLADES.get("craftrev_extra").get().getDefaultInstance();
            protectedBlade.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
            owner.setItemSlot(EquipmentSlot.MAINHAND,protectedBlade);owner.experienceLevel=40;owner.removeAllEffects();
            var protectedState=mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess.of(protectedBlade).orElseThrow();
            protectedState.setComboSeq(net.minecraft.resources.ResourceLocation.parse("slashblade:combo_a1"));protectedState.setLastActionTime(world.getGameTime());
            var protectedItem=(ElectricBladeItem)protectedBlade.getItem();long protectedEnergy=protectedItem.getEnergy(protectedBlade);
            var sword=new ParticleSword(RevolutionArts.SWORD.get(),world);sword.setOwner(owner);sword.configure(protectedTarget,0,40);
            sword.setPos(protectedTarget.getEyePosition());sword.setDamage(4);
            var beforeSwords=new HashSet<UUID>();world.getAllEntities().forEach(e->beforeSwords.add(e.getUUID()));
            sword.doForceHitEntity(protectedTarget);
            if(events[0]==0 || protectedTarget.getHealth()!=protectedTarget.getMaxHealth()
                || !protectedTarget.getActiveEffects().isEmpty() || protectedTarget.isOnFire()
                || !protectedTarget.getDeltaMovement().equals(protectedMotion) || protectedTarget.invulnerableTime!=7
                || protectedItem.getEnergy(protectedBlade)!=protectedEnergy || !owner.getActiveEffects().isEmpty())
                throw new AssertionError("canceled particle hit changed health/effects/fire/motion/invulnerability/source EU");
            var afterSwords=new HashSet<UUID>();world.getAllEntities().forEach(e->afterSwords.add(e.getUUID()));
            if(!beforeSwords.equals(afterSwords))throw new AssertionError("canceled particle hit spawned derived entities");
            sword.discard();
            var impactSword=new ParticleSword(RevolutionArts.SWORD.get(),world);impactSword.setOwner(owner);impactSword.configure(protectedTarget,0,40);
            impactSword.setPos(protectedTarget.getEyePosition());impactSword.setDeltaMovement(0,0,0.2);
            boolean[] impactObserved={false};
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.ProjectileImpactEvent> impactListener=event->{
                if(event.getProjectile()==impactSword){impactObserved[0]=true;event.setCanceled(true);}
            };
            int previousDamageEvents=events[0];
            NeoForge.EVENT_BUS.addListener(impactListener);
            try {
                impactSword.tick();
                if(!impactObserved[0] || events[0]!=previousDamageEvents || protectedItem.getEnergy(protectedBlade)!=protectedEnergy
                    || protectedTarget.getHealth()!=protectedTarget.getMaxHealth() || !protectedTarget.getActiveEffects().isEmpty()
                    || protectedTarget.isOnFire() || !protectedTarget.getDeltaMovement().equals(protectedMotion))
                    throw new AssertionError("projectile-impact cancellation did not block damage/source cost");
            } finally {NeoForge.EVENT_BUS.unregister(impactListener);impactSword.discard();}
            protectedTarget.discard();
            results.put("particle_damage_and_impact_cancellation_no_side_effects",true);
            meleeResults(world,owner,results);
            if(LegacyPresence.active(owner)) repair(world,owner,results);
            gaia(world,owner,results);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            // A failed assertion must not leave controllers or SE children for the next runCase.
            var created=new ArrayList<Entity>();world.getAllEntities().forEach(entity->{if(!existingEntities.contains(entity.getUUID()))created.add(entity);});
            created.forEach(Entity::discard);
            if(victim[0]!=null)victim[0].discard();owner.discard();
        }
        DamageSettlementContracts.run(world,results);
    }
}
