package org.scex.sislashblade.contracts;

import java.util.*;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import org.scex.sislashblade.*;
import org.scex.sislashblade.combat.*;

/** Native callbacks, projectiles and direct damage must agree on positive-damage settlement. */
final class DamageSettlementContracts {
    private static void check(boolean value,String message) {if(!value)throw new AssertionError(message);}
    private static net.minecraft.world.entity.monster.Zombie target(ServerLevel world,Vec3 position) {
        var result=EntityType.ZOMBIE.create(world);check(result!=null,"settlement target creation");
        result.setNoAi(true);result.setNoGravity(true);result.setPos(position);
        result.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);result.setHealth(result.getMaxHealth());
        result.getAttribute(Attributes.ARMOR).setBaseValue(0);
        result.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(2048);
        check(world.addFreshEntity(result),"settlement target registration");return result;
    }
    private static ItemStack blade(LivingEntity owner) {
        var stack=SISlashBlade.BLADES.get("craftrev_extra").get().getDefaultInstance();
        stack.set(DataComponents.ENCHANTMENTS,ItemEnchantments.EMPTY);
        var state=BladeStateAccess.of(stack).orElseThrow();
        state.setComboSeq(net.minecraft.resources.ResourceLocation.parse("slashblade:combo_a1"));
        state.setLastActionTime(owner.level().getGameTime());
        owner.setItemSlot(EquipmentSlot.MAINHAND,stack);return stack;
    }
    static void run(ServerLevel world,Map<String,Object> report) {
        var owner=new net.neoforged.neoforge.common.util.FakePlayer(world,
            new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SISettlement"));
        Vec3 origin=world.getSharedSpawnPos().getCenter().add(0,100,0);
        owner.setPos(origin);owner.setYRot(0);owner.setYHeadRot(0);owner.setXRot(0);
        owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);owner.setOnGround(true);owner.experienceLevel=40;
        check(world.addFreshEntity(owner),"settlement owner registration");
        var observations=new LinkedHashMap<String,Object>();
        report.put("damage_settlement_matrix",observations);
        try {
            for(String route:List.of("direct","native","particle"))for(String mode:List.of("positive","incoming_cancel","pre_zero","absorption","shield")) {
                if(route.equals("particle") && mode.equals("shield"))continue;
                var beforeEntities=new HashSet<UUID>();world.getAllEntities().forEach(entity->beforeEntities.add(entity.getUUID()));
                var victim=target(world,origin.add(0,0,2));
                owner.removeAllEffects();owner.setAbsorptionAmount(0);owner.setDeltaMovement(Vec3.ZERO);
                var stack=blade(owner);var item=(ElectricBladeItem)stack.getItem();
                if(mode.equals("absorption"))victim.setAbsorptionAmount(2048);
                if(mode.equals("shield")) {
                    victim.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));victim.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND);
                    for(int tick=0;tick<6;tick++)victim.tick();
                    victim.clearFire();
                    victim.setYRot(180);victim.setYHeadRot(180);victim.setYBodyRot(180);victim.setXRot(0);
                    check(victim.isBlocking() && victim.isDamageSourceBlocked(owner.damageSources().playerAttack(owner)),"settlement shield fixture");
                }
                int[] incoming={0},hitCallbacks={0};
                java.util.function.Consumer<LivingIncomingDamageEvent> cancel=event->{
                    if(event.getEntity()==victim){
                        incoming[0]++;
                        if(mode.equals("incoming_cancel"))event.setCanceled(true);
                        // Keep the entire accepted craft-SE chain inside the real absorption
                        // cap; this case tests hit settlement, not the blade's damage formula.
                        if(mode.equals("absorption"))event.setAmount(Math.min(8,event.getAmount()));
                    }
                };
                java.util.function.Consumer<LivingDamageEvent.Pre> zero=event->{if(event.getEntity()==victim && mode.equals("pre_zero"))event.setNewDamage(0);};
                java.util.function.Consumer<SlashBladeEvent.HitEvent> hit=event->{if(event.getUser()==owner && event.getTarget()==victim)hitCallbacks[0]++;};
                NeoForge.EVENT_BUS.addListener(cancel);NeoForge.EVENT_BUS.addListener(zero);NeoForge.EVENT_BUS.addListener(hit);
                float health=victim.getHealth(),absorption=victim.getAbsorptionAmount();long energy=item.getEnergy(stack);
                boolean expected=mode.equals("positive") || mode.equals("absorption");
                try {
                    boolean accepted;
                    if(route.equals("direct"))accepted=CombatTargets.attack(owner.damageSources().playerAttack(owner),8,victim,true,true);
                    else if(route.equals("native"))accepted=CombatTargets.meleeAttack(owner,victim);
                    else {
                        var sword=new ParticleSword(RevolutionArts.SWORD.get(),world);sword.setOwner(owner);sword.configure(victim,0,40);
                        sword.setPos(victim.getEyePosition());sword.setDamage(8);check(world.addFreshEntity(sword),"settlement particle registration");
                        sword.doForceHitEntity(victim);check(sword.isRemoved(),"settlement particle did not finish");
                        accepted=hitCallbacks[0]>0;
                    }
                    String label=route+"/"+mode;
                    check(incoming[0]>0,"settlement never reached incoming event: "+label);
                    check(accepted==expected,"settlement result mismatch: "+label+" accepted="+accepted);
                    if(expected) {
                        check(mode.equals("absorption")?victim.getHealth()==health && victim.getAbsorptionAmount()<absorption:victim.getHealth()<health,
                            "settlement failed actual health/absorption assertion: "+label);
                        if(!route.equals("direct"))check(hitCallbacks[0]>0 && item.getEnergy(stack)<energy,"accepted hit omitted native item callback/wear: "+label);
                    } else if(route.equals("native") && mode.equals("pre_zero") && LegacyPresence.active(owner)) {
                        // Legacy melee keeps vanilla hurt semantics: a hit zeroed by another mod still wears the blade
                        // once, but it must not report success to the slash art that requested it.
                        check(victim.getHealth()==health && hitCallbacks[0]<=1,"legacy zeroed hit changed health or repeated callbacks: "+label);
                    } else {
                        check(victim.getHealth()==health && item.getEnergy(stack)==energy && hitCallbacks[0]==0,
                            "denied positive hit reached early native callback/wear: "+label);
                        check(victim.getActiveEffects().isEmpty() && owner.getActiveEffects().isEmpty() && !victim.isOnFire(),
                            "denied hit applied electric SE: "+label);
                        var children=new ArrayList<Entity>();world.getAllEntities().forEach(entity->{
                            if(!beforeEntities.contains(entity.getUUID()) && entity instanceof ParticleSword && !entity.isRemoved())children.add(entity);
                        });
                        check(children.isEmpty(),"denied hit spawned a live SE child: "+label);
                    }
                    observations.put(label,Map.of("accepted",accepted,"health_lost",health-victim.getHealth(),"absorption_lost",absorption-victim.getAbsorptionAmount(),
                        "incoming_events",incoming[0],"item_hit_callbacks",hitCallbacks[0],"eu_spent",energy-item.getEnergy(stack)));
                } finally {
                    NeoForge.EVENT_BUS.unregister(cancel);NeoForge.EVENT_BUS.unregister(zero);NeoForge.EVENT_BUS.unregister(hit);
                    var created=new ArrayList<Entity>();world.getAllEntities().forEach(entity->{if(!beforeEntities.contains(entity.getUUID()))created.add(entity);});created.forEach(Entity::discard);
                }
            }
            control(world,owner,origin,observations);
            reflection(world,origin,observations);
            report.put("damage_settlement_matrix",observations);
        } finally {owner.discard();}
    }
    private static void control(ServerLevel world,LivingEntity owner,Vec3 origin,Map<String,Object> observations) {
        var victim=target(world,origin.add(4,0,0));boolean[] deny={false};int[] incoming={0};
        java.util.function.Consumer<LivingIncomingDamageEvent> listener=event->{if(event.getEntity()==victim){incoming[0]++;if(deny[0])event.setCanceled(true);}};
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            float health=victim.getHealth();
            boolean accepted=CombatTargets.controlHit(owner.damageSources().indirectMagic(owner,owner),victim,true,false);
            check(accepted && victim.getHealth()==health && incoming[0]>0 && victim.hurtTime>0,"zero-damage control lost its explicit vanilla hurt feedback");
            deny[0]=true;victim.invulnerableTime=7;
            check(!CombatTargets.controlHit(owner.damageSources().indirectMagic(owner,owner),victim,true,false) && victim.invulnerableTime==7,
                "zero-damage control bypassed incoming veto or lost old iframe");
            observations.put("control_zero",Map.of("allowed",accepted,"health_lost",health-victim.getHealth(),"incoming_events",incoming[0],"vanilla_hurt_feedback",true));
        } finally {NeoForge.EVENT_BUS.unregister(listener);victim.discard();}
    }
    private static void reflection(ServerLevel world,Vec3 origin,Map<String,Object> observations) {
        var previousEntities=new HashSet<UUID>();world.getAllEntities().forEach(entity->previousEntities.add(entity.getUUID()));
        // Native SlashBlade melee reads player-only attributes. The default
        // FakePlayer is invulnerable, so this receiving fixture opts into the
        // real damage path without synthesizing damage callbacks.
        var attacker=new net.neoforged.neoforge.common.util.FakePlayer(world,
            new com.mojang.authlib.GameProfile(UUID.randomUUID(),"SIReflection")) {
            @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) {return false;}
        };
        attacker.setPos(origin.add(10,0,0));attacker.setOnGround(true);
        attacker.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);attacker.experienceLevel=40;
        attacker.setHealth(attacker.getMaxHealth());
        // FakePlayer.tick is empty, so the normal 60-tick spawn protection never
        // expires. Initialize this fixture as an already spawned, damageable player.
        try {
            var protection=net.minecraft.server.level.ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);protection.setInt(attacker,0);
            check(protection.getInt(attacker)==0,"reflection fixture spawn protection");
        } catch(ReflectiveOperationException error) {throw new AssertionError("reflection fixture initialization",error);}
        check(!attacker.getAbilities().invulnerable && world.getDifficulty()!=net.minecraft.world.Difficulty.PEACEFUL,
            "reflection fixture must receive ordinary mob damage");
        check(world.addFreshEntity(attacker),"reflection owner registration");
        var victim=target(world,origin.add(10,0,2));
        var stack=blade(attacker);var item=(ElectricBladeItem)stack.getItem();boolean[] reflect={true};int[] reflected={0};
        java.util.function.Consumer<LivingIncomingDamageEvent> listener=event->{
            if(event.getEntity()==victim && reflect[0]) {
                if(CombatTargets.attack(victim.damageSources().mobAttack(victim),3,attacker,true,true))reflected[0]++;
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            float attackerHealth=attacker.getHealth(),victimHealth=victim.getHealth();long energy=item.getEnergy(stack);
            boolean outerAccepted=CombatTargets.meleeAttack(attacker,victim);
            observations.put("reflection_attempt",Map.of("outer_accepted",outerAccepted,"nested_reflected_hits",reflected[0],
                "attacker_health_lost",attackerHealth-attacker.getHealth(),"victim_health_lost",victimHealth-victim.getHealth(),
                "eu_spent",energy-item.getEnergy(stack)));
            check(!outerAccepted,"reflected nested damage authorized rejected outer melee");
            check(reflected[0]==1 && attacker.getHealth()<attackerHealth && victim.getHealth()==victimHealth && item.getEnergy(stack)==energy,
                "reflection did not exercise real nested damage with isolated settlement");
            reflect[0]=false;
            check(CombatTargets.meleeAttack(attacker,victim) && victim.getHealth()<victimHealth && item.getEnergy(stack)<energy,
                "reflection left stale settlement context for subsequent melee");
            observations.put("reflection_scope",Map.of("nested_reflected_hits",reflected[0],"attacker_health_lost",attackerHealth-attacker.getHealth(),"subsequent_hit_accepted",true));
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            var created=new ArrayList<Entity>();world.getAllEntities().forEach(entity->{if(!previousEntities.contains(entity.getUUID()))created.add(entity);});
            created.forEach(Entity::discard);
        }
    }
}
