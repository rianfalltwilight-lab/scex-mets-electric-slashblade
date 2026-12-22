package org.scex.sislashblade.mixin;

import mods.flammpfeil.slashblade.recipe.SlashBladeShapedRecipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.energy.BladeStateTransfers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=SlashBladeShapedRecipe.class,remap=false)
public abstract class SlashBladeRecipeMixin {
    @Redirect(method="assemble(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;",
        at=@At(value="INVOKE",target="Lmods/flammpfeil/slashblade/util/EnchantmentsHelper;updateEnchantment(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/HolderLookup$Provider;)V"))
    private void preserveNamedEnchantmentLevels(ItemStack result,ItemStack ingredient,HolderLookup.Provider registries) {
        if(result.getItem() instanceof ElectricBladeItem) BladeStateTransfers.mergeUpgradeEnchantments(result,ingredient,registries);
        else mods.flammpfeil.slashblade.util.EnchantmentsHelper.updateEnchantment(result,ingredient,registries);
    }

    @Inject(method="assemble(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;",at=@At("RETURN"))
    private void inheritElectricBlade(CraftingInput input,HolderLookup.Provider registries,CallbackInfoReturnable<ItemStack> callback) {
        BladeStateTransfers.inheritUpgrade(input,callback.getReturnValue());
    }

    @Inject(method="getResultItem(Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/item/ItemStack;",at=@At("RETURN"))
    private void showUnchargedBaseResult(HolderLookup.Provider registries,CallbackInfoReturnable<ItemStack> callback) {
        ItemStack result=callback.getReturnValue();
        if(result.getItem() instanceof ElectricBladeItem blade) blade.setEnergy(result,0);
    }
}
