package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.registry.specialeffects.SpecialEffect;
import mods.flammpfeil.slashblade.util.AttackManager;
import mods.flammpfeil.slashblade.util.TargetSelector;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.SISlashBlade;
import java.util.List;

/** Effects are server-authoritative. Cooldowns belong to each blade, not a global singleton. */
public final class BladeEffects {
    private static final DeferredRegister<SpecialEffect> EFFECTS=DeferredRegister.create(SpecialEffect.REGISTRY_KEY,SISlashBlade.MOD_ID);
    static {
        EFFECTS.register("mrblade",()->new SpecialEffect(25,false,false));
        EFFECTS.register("kinetic",()->new SpecialEffect(25,false,false));
        EFFECTS.register("fox",()->new SpecialEffect(25,false,false));
        EFFECTS.register("blood",()->new SpecialEffect(35,false,false));
        EFFECTS.register("craft",()->new SpecialEffect(35,false,false));
    }
    public static List<ResourceLocation> forBlade(String id) {
        return org.scex.sislashblade.BladeSpec.forId(id).effects();
    }
    public static void register(IEventBus bus) { EFFECTS.register(bus);CombatTargets.register();NeoForge.EVENT_BUS.addListener(BladeEffects::onHit); }
    private static void onHit(SlashBladeEvent.HitEvent event) {
        if(!(event.getUser() instanceof Player player) || !(player.level() instanceof ServerLevel level)) return;
        var stack=event.getBlade();if(!(stack.getItem() instanceof ElectricBladeItem blade)) return;
        if(blade.getEnergy(stack)<=0) return;
        var state=event.getSlashBladeState();
        if(LegacyCombos.isSaya(state.getComboSeq()))return;
        String combo=state.getComboSeq().getPath();
        if(combo.equals("none") || combo.equals("standby") || combo.contains("sheath")) return;
        var target=event.getTarget();
        if(!CombatTargets.eligible(player,target)) return;
        String id=blade.spec().id();
        var effects=blade.spec().effects();if(effects.isEmpty() || !state.hasSpecialEffect(effects.getFirst())) return;
        boolean effective=SpecialEffect.isEffective(effects.getFirst(),player.experienceLevel);
        int cooldown=stack.getOrDefault(SISlashBlade.EFFECT_COOLDOWN.get(),0);
        if(cooldown>0) stack.set(SISlashBlade.EFFECT_COOLDOWN.get(),cooldown-1);
        if(!effective) {
            if(player.getRandom().nextInt(4)!=0) {
                if(id.equals("bloodrev_extra")) {
                    player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST,100,2));
                    player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,100,2));
                } else if(id.equals("craftrev_extra")) player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,80,2));
            }
            return;
        }
        switch(id) {
            case "mrblade_final" -> {
                if(player.getRandom().nextBoolean()) {
                    stack.hurtAndBreak(1,player,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
                    CombatTargets.extraDamage(player,target,target.getHealth()/3);
                }
            }
            case "kineticenergyblade_final" -> {
                if(cooldown<=0) {
                    boolean burst=stack.getOrDefault(SISlashBlade.EFFECT_ALTERNATE.get(),false);
                    RevolutionArts.spawnSword(player,stack,target,target.getHealth()/4,1,40,burst?0xFFFFB1:0xFFFF7B).setExplosive(burst);
                    stack.set(SISlashBlade.EFFECT_ALTERNATE.get(),!burst);stack.set(SISlashBlade.EFFECT_COOLDOWN.get(),5);
                }
            }
            case "fox_faerie","fox_elf" -> {
                for(var enemy:CombatTargets.within(level,player,player.getBoundingBox().inflate(3),6)) if(enemy instanceof LivingEntity living) {
                    // Keep this debuff damage-free, while honoring each target's incoming-hit cancellation.
                    if(!CombatTargets.controlHit(player.damageSources().indirectMagic(player,player),enemy,true,false))continue;
                    living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,30,2));
                    living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,30,2));
                    living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,30,2));
                }
                int rank=player.getData(CapabilityConcentrationRank.RANK_POINT.get()).getRank(level.getGameTime()).level;
                if(rank>=4) blade.addEnergy(stack,(rank-3L)*blade.getMaxEnergy()/stack.getMaxDamage());
                if(rank>=2) {
                    player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST,10,1));
                    player.addEffect(new MobEffectInstance(MobEffects.HEAL,10,1));
                }
            }
            case "bloodrev_extra" -> {
                if(cooldown<=0) {
                    stack.hurtAndBreak(5,player,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
                    player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST,150,3));
                    player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION,100,3));
                    if(player.getRandom().nextBoolean()) {
                        float strength=Math.min(12,5+state.getRefine()/10);
                        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER,target.getX(),target.getY(),target.getZ(),1,0,0,0,0);
                        level.playSound(null,target.blockPosition(),SoundEvents.GENERIC_EXPLODE.value(),SoundSource.PLAYERS,0.7f,1.6f);
                        for(var enemy:CombatTargets.within(level,player,target.getBoundingBox().inflate(strength*2),strength*2+player.distanceTo(target))) {
                            float exposure=(float)Math.max(0,1-enemy.distanceTo(target)/(strength*2))*CombatTargets.exposure(target.position(),enemy);
                            if(exposure>0) CombatTargets.attack(player.damageSources().explosion(player,player),(exposure*exposure+exposure)*7*strength+1,enemy,true,true);
                        }
                        stack.set(SISlashBlade.EFFECT_COOLDOWN.get(),7);
                    }
                }
            }
            case "craftrev_extra" -> {
                // A projectile hit still settles ordinary durability, but cannot create another craft SE generation.
                if(CombatTargets.isDerivedHit()) return;
                stack.hurtAndBreak(3,player,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
                player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION,80,3));
                boolean alternate=stack.getOrDefault(SISlashBlade.EFFECT_ALTERNATE.get(),false);
                RevolutionArts.spawnSword(player,stack,target,40,1,40,alternate?7396315:7377883);
                stack.set(SISlashBlade.EFFECT_ALTERNATE.get(),!alternate);
                for(int distance=2;distance<14;distance+=2) {
                    var box=player.getBoundingBox().inflate(2,0.25,2).move(player.getLookAngle().scale(distance));
                    for(var enemy:CombatTargets.within(level,player,box,16)) {
                        if(enemy instanceof LivingEntity living) {
                            if(!CombatTargets.extraDamage(player,enemy,living.getHealth()/2)) continue;
                            living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,250,4));
                            living.igniteForSeconds(10);
                        }
                    }
                }
            }
            default -> {}
        }
    }
}
