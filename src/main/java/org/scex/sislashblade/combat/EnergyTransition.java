package org.scex.sislashblade.combat;

import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.init.DefaultResources;
import mods.flammpfeil.slashblade.registry.combo.ComboState;

import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.SISlashBlade;

/** Port of SAEnergyLevelTransition: 20 durability, speed 2, lifetime 45,
 * base+refine damage with Rank 5 amplifier. Callback runs after combo acceptance.
 */
public final class EnergyTransition {
    private static final ResourceLocation ID=SISlashBlade.id("energy_level_transition");
    private static final DeferredRegister<SlashArts> ARTS=DeferredRegister.create(SlashArts.REGISTRY_KEY,SISlashBlade.MOD_ID);
    private static final DeferredRegister<ComboState> COMBOS=DeferredRegister.create(ComboState.REGISTRY_KEY,SISlashBlade.MOD_ID);
    static {
        ARTS.register("energy_level_transition",()->new SlashArts(user->ID).setComboStateSuper(user->ID).setProudSoulCost(0));
        COMBOS.register("energy_level_transition",()->ComboState.Builder.newInstance().startAndEnd(400,459)
            .priority(50).motionLoc(DefaultResources.ExMotionLocation)
            .next(user->ResourceLocation.fromNamespaceAndPath("slashblade","none"))
            .nextOfTimeout(user->ResourceLocation.fromNamespaceAndPath("slashblade","drive_horizontal_end"))
            .clickAction(EnergyTransition::perform).build());
    }
    public static void register(IEventBus bus) { ARTS.register(bus);COMBOS.register(bus); }
    private static void perform(LivingEntity user) {
        if(user.level().isClientSide) return;
        var stack=user.getMainHandItem();
        if(!(stack.getItem() instanceof ElectricBladeItem blade) || blade.getEnergy(stack)<=0) return;
        // Legacy damageItem accepts the last strike, including Unbreaking and creative rules.
        stack.hurtAndBreak(org.scex.sislashblade.ArtCost.TRANSITION.wear(),user,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        var state=BladeStateAccess.of(stack).orElseThrow();
        double damage=state.getBaseAttackModifier()+state.getRefine();
        var rank=user.getData(CapabilityConcentrationRank.RANK_POINT.get());
        int power=EnchantmentHelper.getItemEnchantmentLevel(user.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER),stack);
        if(rank.getRankLevel(user.level().getGameTime())>=5) damage+=state.getAttackAmplifier()*(0.5f+power/5.0f);
        LegacyDrive.doSlash(user,90,45,Vec3.ZERO,true,damage,2.0f);
    }
}
