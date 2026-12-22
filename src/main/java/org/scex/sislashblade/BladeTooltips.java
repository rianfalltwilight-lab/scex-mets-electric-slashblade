package org.scex.sislashblade;

import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.registry.specialeffects.SpecialEffect;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/** Common-side components also used by recipe viewers; no client class loading. */
public final class BladeTooltips {
    private BladeTooltips() {}

    public static void append(ItemStack stack,List<Component> lines) {
        if(!(stack.getItem() instanceof ElectricBladeItem blade)) return;
        lines.add(Component.translatable("tooltip.si_slashblade.power_rules",blade.recoveryEnergy(stack)).withStyle(ChatFormatting.GRAY));
        var state=BladeStateAccess.of(stack).orElseThrow();
        var art=state.getSlashArtsKey();
        var cost=ArtCost.of(art);
        if(cost!=null) {
            switch(art.getPath()) {
                case "high_energy_particle_flow","blood_revolution","craft_revolution" ->
                    lines.add(Component.translatable("tooltip.si_slashblade.sa.direct",cost.eu()).withStyle(ChatFormatting.AQUA));
                case "spear" -> lines.add(Component.translatable("tooltip.si_slashblade.sa.direct",cost.eu()).withStyle(ChatFormatting.AQUA));
                case "slash_dimension" -> lines.add(Component.translatable("tooltip.si_slashblade.sa.dimension.cost",cost.eu()).withStyle(ChatFormatting.AQUA));
                case "energy_level_transition" -> lines.add(Component.translatable("tooltip.si_slashblade.sa.wear",cost.wear(),cost.projectedEu(blade,stack)).withStyle(ChatFormatting.AQUA));
                case "kinetic_impact" -> lines.add(Component.translatable("tooltip.si_slashblade.sa.kinetic.cost",cost.wear(),cost.projectedEu(blade,stack)).withStyle(ChatFormatting.AQUA));
                default -> {}
            }
        }
        for(var effect:state.getSpecialEffects()) {
            if(!effect.getNamespace().equals(SISlashBlade.MOD_ID)) continue;
            if(!List.of("mrblade","kinetic","fox","blood","craft").contains(effect.getPath())) continue;
            lines.add(Component.translatable("tooltip.si_slashblade.effect",SpecialEffect.getRequestLevel(effect),
                Component.translatable("tooltip.si_slashblade.effect."+effect.getPath())).withStyle(ChatFormatting.DARK_AQUA));
        }
        var rule=UpgradeRule.forBlade(blade.spec().id());
        var name=rule.previous()==null ? Component.translatable("tooltip.si_slashblade.recipe.nameless")
            : Component.translatable("item.si_slashblade."+rule.previous());
        lines.add(Component.translatable("tooltip.si_slashblade.recipe.default",name,rule.kills(),rule.souls(),rule.refine()).withStyle(ChatFormatting.GRAY));
        rule.requiredEnchantments().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(entry ->
            lines.add(Component.translatable("tooltip.si_slashblade.recipe.enchantment",
                Component.translatable(net.minecraft.Util.makeDescriptionId("enchantment",entry.getKey())),entry.getValue()).withStyle(ChatFormatting.GRAY)));
        lines.add(Component.translatable("tooltip.si_slashblade.upgrade").withStyle(ChatFormatting.DARK_GRAY));
    }

}
