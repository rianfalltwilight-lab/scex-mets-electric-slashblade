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
            api.getMethod("credit",net.minecraft.world.item.ItemStack.class,int.class).invoke(null,stack,5);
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
    static void run(ServerLevel world, Map<String,Object> results) {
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
                var stack=SISlashBlade.BLADES.get("fox_elf").get().getDefaultInstance();
                owner.setItemSlot(EquipmentSlot.MAINHAND,stack);
                var previous=new HashSet<UUID>();world.getAllEntities().forEach(e->previous.add(e.getUUID()));
                mods.flammpfeil.slashblade.registry.ComboStateRegistry.REGISTRY.get(SISlashBlade.id("spear")).clickAction(owner);
                var created=new ArrayList<Entity>();world.getAllEntities().forEach(e->{if(!previous.contains(e.getUUID()))created.add(e);});
                created.stream().filter(e->e instanceof BladeField).forEach(Entity::tick);
                float lost=before-target.getHealth();
                observations.put(new String[]{"invulnerable","cancel_damage_event","five_hp_per_hit_cap"}[test],Map.of("health_before",before,"health_lost",lost,"damage_events",events[0],"protection_pass",test==2?lost<=5:lost==0));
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
            if(net.neoforged.fml.ModList.get().isLoaded("slashblade_legacy_compat")) repair(world,owner,results);
            gaia(world,owner,results);
        } finally {NeoForge.EVENT_BUS.unregister(listener);if(victim[0]!=null)victim[0].discard();owner.discard();}
    }
}
