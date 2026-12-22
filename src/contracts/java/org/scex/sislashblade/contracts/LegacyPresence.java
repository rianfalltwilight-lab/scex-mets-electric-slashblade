package org.scex.sislashblade.contracts;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** Whether the optional Old Dream Reforged addon currently applies its legacy rules to an entity. */
final class LegacyPresence {
    private LegacyPresence() {}
    static boolean active(Entity entity) {
        if(!ModList.get().isLoaded("slashblade_legacy_compat"))return false;
        try {
            return (boolean)Class.forName("org.scex.slashbladelegacy.LegacyMode").getMethod("legacy",Entity.class).invoke(null,entity);
        } catch(ReflectiveOperationException error) {throw new AssertionError(error);}
    }
    /** Applies the mode marker the addon puts on a held or processed blade, so exact stack comparisons include it. */
    static void bind(ItemStack stack,Entity player) {
        if(!ModList.get().isLoaded("slashblade_legacy_compat"))return;
        try {Class.forName("org.scex.slashbladelegacy.LegacyMode").getMethod("bind",ItemStack.class,Entity.class).invoke(null,stack,player);}
        catch(ReflectiveOperationException error) {throw new AssertionError(error);}
    }
    /** Selects the player's mode the way the addon stores it, so native-rule cases run under native rules. */
    static void modern(Entity player,boolean modern) {
        player.getPersistentData().putBoolean("slashblade_legacy_compat.modern_mode",modern);
    }
}
