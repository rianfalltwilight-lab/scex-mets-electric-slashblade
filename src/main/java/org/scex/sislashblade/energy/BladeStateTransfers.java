package org.scex.sislashblade.energy;

import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import org.scex.sislashblade.ElectricBladeItem;

/** Transfers that preserve the new blade definition without copying an old BladeState wholesale. */
public final class BladeStateTransfers {
    private BladeStateTransfers() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,BladeStateTransfers::onAnvilUpdate);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,BladeStateTransfers::beforeMending);
    }

    private static void beforeMending(PlayerXpEvent.PickupXp event) {
        // Vanilla selects damaged equipment and reads clamped DAMAGE after this event.
        // Normalize a changed maximum first, so its clamp is never counted as XP repair.
        for(ItemStack stack:event.getEntity().getAllSlots())
            if(stack.getItem() instanceof ElectricBladeItem blade) blade.reconcile(stack);
    }

    public static void inheritUpgrade(CraftingInput input,ItemStack output) {
        if(!(output.getItem() instanceof ElectricBladeItem blade)) return;
        long energy=0;
        Component name=null;
        for(ItemStack source:input.items()) {
            if(!(source.getItem() instanceof ItemSlashBlade)) continue;
            if(name==null) name=source.get(DataComponents.CUSTOM_NAME);
            if(source.getItem() instanceof ElectricBladeItem previous)
                energy+=EnergyMath.accepted(energy,previous.getEnergy(source),blade.getMaxEnergy());
        }
        // The parent recipe already merges kill/proud-soul/refine and enchantments.
        // Keep the output definition's SA, model and special effects.
        if(name!=null) output.set(DataComponents.CUSTOM_NAME,name);
        blade.setEnergy(output,energy);
    }

    public static void mergeUpgradeEnchantments(ItemStack output,ItemStack source,HolderLookup.Provider registries) {
        var sourceEnchantments=source.getAllEnchantments(registries.lookupOrThrow(Registries.ENCHANTMENT));
        EnchantmentHelper.updateEnchantments(output,merged -> {
            for(var entry:sourceEnchantments.entrySet()) {
                var enchantment=entry.getKey();
                if(!output.supportsEnchantment(enchantment)) continue;
                boolean compatible=true;
                for(var existing:merged.toImmutable().entrySet()) {
                    if(!existing.getKey().equals(enchantment) && !Enchantment.areCompatible(existing.getKey(),enchantment)) {
                        compatible=false;
                        break;
                    }
                }
                // Named legacy blades intentionally carry XII enchantments. Never lower the
                // new blade's defaults or inherited levels to the vanilla enchanting-table cap.
                if(compatible) merged.upgrade(enchantment,entry.getIntValue());
            }
        });
    }

    private static void onAnvilUpdate(AnvilUpdateEvent event) {
        ItemStack source=event.getLeft();
        if(!(source.getItem() instanceof ElectricBladeItem blade)) return;
        if(event.getRight().getItem() instanceof ItemSlashBlade) {
            event.setCanceled(true);
            return;
        }
        ItemStack output=event.getOutput();
        if(output.isEmpty() || output.getItem()!=source.getItem()) return;
        if(blade.isValidRepairItem(source,event.getRight())) {
            var before=BladeStateAccess.of(source).orElseThrow();
            var after=BladeStateAccess.of(output).orElseThrow();
            // SlashBlade 2.0.5 adds the cumulative refine count on every repair. Only the
            // newly earned refinement may add durability, including at the material cap.
            int increase=Math.max(0,Math.min(200,after.getRefine())-Math.min(200,before.getRefine()));
            after.setMaxDamage((int)Math.min(Integer.MAX_VALUE,(long)source.getMaxDamage()+increase));
        }
        // Apply the preserved repair-to-EU rule now so the anvil preview is the taken result.
        blade.reconcile(output);
    }
}
