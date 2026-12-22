package org.scex.sislashblade.contracts;

import java.util.*;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.scex.sislashblade.*;
import org.scex.sislashblade.combat.*;

/** Count actual work under fixed crowds; descendant generation retains the legacy per-hit cooldown. */
final class CrowdCombatContracts {
    private static void check(boolean value,String message) {if(!value)throw new AssertionError(message);}
    static void run(ServerLevel world,Map<String,Object> report) {
        var owner=new net.neoforged.neoforge.common.util.FakePlayer(world,
            new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SICrowd"));
        Vec3 origin=world.getSharedSpawnPos().getCenter().add(0,110,0);
        owner.setPos(origin);owner.setYRot(0);owner.setYHeadRot(0);owner.setXRot(0);
        owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);owner.experienceLevel=40;
        check(world.addFreshEntity(owner),"crowd owner registration");
        var observations=new LinkedHashMap<String,Object>();
        var levelData=world.getServer().getWorldData().overworldData();long originalTime=world.getGameTime();
        check(world==world.getServer().overworld(),"crowd time fixture requires overworld");
        try {
            singleRay(world,owner,origin,observations);
            for(int count:new int[]{1,6,12}) {
                var beforeEntities=new HashSet<UUID>();world.getAllEntities().forEach(entity->beforeEntities.add(entity.getUUID()));
                var victims=new ArrayList<net.minecraft.world.entity.monster.Zombie>();
                var owned=new ArrayList<Entity>();var born=new HashSet<UUID>();int[] callbacks={0};
                var source=SISlashBlade.BLADES.get("kineticenergyblade_final").get().getDefaultInstance();
                source.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
                var state=BladeStateAccess.of(source).orElseThrow();state.setComboSeq(net.minecraft.resources.ResourceLocation.parse("slashblade:combo_a1"));
                levelData.setGameTime(originalTime);state.setLastActionTime(originalTime);
                owner.setItemSlot(EquipmentSlot.MAINHAND,source);owner.getRandom().setSeed(0x51A5B1L+count);
                var item=(ElectricBladeItem)source.getItem();long initialEnergy=item.getEnergy(source);
                java.util.function.Consumer<SlashBladeEvent.HitEvent> hit=event->{if(event.getUser()==owner && victims.contains(event.getTarget()))callbacks[0]++;};
                NeoForge.EVENT_BUS.addListener(hit);
                try(var metrics=CombatMetrics.measure()) {
                    for(int index=0;index<count;index++) {
                        var victim=EntityType.ZOMBIE.create(world);check(victim!=null,"crowd victim creation");
                        victim.setNoAi(true);victim.setNoGravity(true);victim.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
                        victim.getAttribute(Attributes.ARMOR).setBaseValue(0);victim.setHealth(victim.getMaxHealth());
                        victim.setPos(origin.add((index%3-1)*0.25,0,4+(index/3)*0.25));
                        check(world.addFreshEntity(victim),"crowd victim registration");victims.add(victim);
                    }
                    var wave=LegacyDrive.doSlash(owner,90,1,Vec3.ZERO,false,2,0);wave.setPos(origin.add(0,0,4));owned.add(wave);
                    int peak=1,remaining=1;var timeline=new ArrayList<Map<String,Object>>();var stepMillis=new ArrayList<Double>();
                    var runtime=Runtime.getRuntime();long heapBefore=runtime.totalMemory()-runtime.freeMemory();
                    for(int tick=0;tick<96;tick++) {
                        // Advance the combo clock as well as projectile age, then restore it
                        // after the isolated sample; no world tick or other entities are run.
                        levelData.setGameTime(originalTime+tick);
                        var active=new ArrayList<Entity>();
                        world.getAllEntities().forEach(entity->{
                            if(!entity.isRemoved() && (entity instanceof ParticleSword sword && sword.getOwner()==owner
                                || entity instanceof LegacyDrive drive && drive.getOwner()==owner))active.add(entity);
                        });
                        long stepStarted=System.nanoTime();active.forEach(Entity::tick);
                        var live=new ArrayList<Entity>();
                        world.getAllEntities().forEach(entity->{
                            if(!entity.isRemoved() && (entity instanceof ParticleSword sword && sword.getOwner()==owner
                                || entity instanceof LegacyDrive drive && drive.getOwner()==owner))live.add(entity);
                        });
                        int created=0;for(var entity:live)if(entity instanceof ParticleSword && born.add(entity.getUUID())){owned.add(entity);created++;}
                        remaining=live.size();peak=Math.max(peak,remaining);
                        stepMillis.add((System.nanoTime()-stepStarted)/1_000_000.0);
                        if(tick<12 || tick%8==0 || created>0)timeline.add(Map.of("tick",tick,"live",remaining,"new_swords",created,"item_hits",callbacks[0],"eu",item.getEnergy(source)));
                    }
                    double healthLost=victims.stream().mapToDouble(victim->victim.getMaxHealth()-victim.getHealth()).sum();
                    var counters=metrics.snapshot();
                    check(callbacks[0]>=count && !born.isEmpty() && healthLost>0,"crowd did not exercise real wave/SE hits: "+count);
                    check(!source.isEmpty() && item.getEnergy(source)>=0 && item.getEnergy(source)<initialEnergy,"crowd source accounting invalid: "+count);
                    check(remaining==0,"projectiles survived beyond combo timeout plus two lifetimes: "+count);
                    check(counters.get("source_resolves")>0 && counters.get("block_rays")>0 && counters.get("source_global_searches")==0,
                        "held source used global lookup or crowd geometry was not exercised: "+count);
                    long heapAfter=runtime.totalMemory()-runtime.freeMemory();stepMillis.sort(Double::compare);
                    var observation=new LinkedHashMap<String,Object>(Map.of("targets",count,"ticks",96,"born_swords",born.size(),"peak_live",peak,
                        "remaining_live",remaining,"item_hits",callbacks[0],"health_lost",healthLost,"eu_spent",initialEnergy-item.getEnergy(source),"counters",counters,"timeline",timeline));
                    observation.put("controlled_entity_step_ms",Map.of("p50",stepMillis.get(47),"p95",stepMillis.get(91),"max",stepMillis.getLast()));
                    observation.put("jvm_used_heap_bytes",Map.of("before_steps",heapBefore,"after_steps",heapAfter));
                    observation.put("measurement_scope","96 controlled projectile steps plus live-entity enumeration; not whole-server TPS; heap sampled without forced GC or leak claim");
                    observations.put(Integer.toString(count),observation);
                } finally {
                    NeoForge.EVENT_BUS.unregister(hit);owned.forEach(Entity::discard);victims.forEach(Entity::discard);
                    var created=new ArrayList<Entity>();world.getAllEntities().forEach(entity->{if(!beforeEntities.contains(entity.getUUID()))created.add(entity);});created.forEach(Entity::discard);
                    levelData.setGameTime(originalTime);
                }
            }
            report.put("crowd_combat_observations",observations);
        } finally {levelData.setGameTime(originalTime);owner.discard();}
    }
    private static void singleRay(ServerLevel world,LivingEntity owner,Vec3 origin,Map<String,Object> observations) {
        owner.setItemSlot(EquipmentSlot.MAINHAND,SISlashBlade.BLADES.get("trblade_first").get().getDefaultInstance());
        var distant=EntityType.ZOMBIE.create(world);check(distant!=null,"ray target creation");distant.setPos(origin.add(0,0,20));
        var sword=new ParticleSword(RevolutionArts.SWORD.get(),world);sword.setOwner(owner);sword.configure(distant,0,10);
        sword.setPos(owner.getEyePosition());sword.setDeltaMovement(0,0,0.2);var start=sword.position();
        var metrics=CombatMetrics.measure();Map<String,Long> counters;
        try(metrics) {
            sword.tick();counters=metrics.snapshot();
            check(!sword.isRemoved() && sword.position().distanceToSqr(start)>0,"ray fixture never flew");
            check(counters.get("block_rays")==1,"one flight segment performed duplicate block rays: "+counters);
        } finally {sword.discard();distant.discard();}
        CombatTargets.loadedSegment(world,origin,origin);
        check(metrics.snapshot().equals(counters),"closed combat metric scope continued collecting");
        observations.put("single_flight_segment",counters);
    }
}
