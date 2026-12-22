package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.init.DefaultResources;
import mods.flammpfeil.slashblade.registry.combo.ComboState;

import mods.flammpfeil.slashblade.slasharts.SakuraEnd;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.SISlashBlade;

/** Rank-powered repair and Sakura attack; low rank instead spends 60 durability. */
public final class KineticImpact {
    private static final ResourceLocation ID=SISlashBlade.id("kinetic_impact");
    private static final DeferredRegister<SlashArts> ARTS=DeferredRegister.create(SlashArts.REGISTRY_KEY,SISlashBlade.MOD_ID);
    private static final DeferredRegister<ComboState> COMBOS=DeferredRegister.create(ComboState.REGISTRY_KEY,SISlashBlade.MOD_ID);
    static {
        ARTS.register("kinetic_impact",()->new SlashArts(user->ID).setComboStateSuper(user->ID).setProudSoulCost(0));
        COMBOS.register("kinetic_impact",()->ComboState.Builder.newInstance().startAndEnd(1800,1812)
            .priority(50).motionLoc(DefaultResources.ExMotionLocation)
            .next(user->ResourceLocation.fromNamespaceAndPath("slashblade","none"))
            .nextOfTimeout(user->ResourceLocation.fromNamespaceAndPath("slashblade","none"))
            .clickAction(KineticImpact::perform).build());
    }
    public static void register(IEventBus bus) { ARTS.register(bus);COMBOS.register(bus); }
    private static void perform(LivingEntity user) {
        if(user.level().isClientSide) return;
        var stack=user.getMainHandItem();
        if(!(stack.getItem() instanceof ElectricBladeItem blade) || blade.getEnergy(stack)<=0) return;
        var rank=user.getData(CapabilityConcentrationRank.RANK_POINT.get());
        int level=rank.getRank(user.level().getGameTime()).level;
        if(level>=4) {
            blade.addEnergy(stack,level*5L*blade.getMaxEnergy()/stack.getMaxDamage());
            // Upstream setRankPoint(rankLevel-1) assigns RAW points, not one rank tier.
            rank.addRankPoint(user,level-1L-rank.getRankPoint(user.level().getGameTime()));
            FoxArts.controller(user,"kinetic",0.5);
        } else {
            stack.hurtAndBreak(org.scex.sislashblade.ArtCost.KINETIC.wear(),user,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
            double damage=BladeStateAccess.of(stack).orElseThrow().getBaseAttackModifier();
            LegacyDrive.doSlash(user,90,45,Vec3.ZERO,true,damage,2);
        }
    }
}
