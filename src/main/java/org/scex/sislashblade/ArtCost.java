package org.scex.sislashblade;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Base prices shared by the action and its tooltip; enchantments and Rank remain action rules. */
public record ArtCost(long eu, int wear) {
    public static final ArtCost TRANSITION = new ArtCost(0, 20);
    public static final ArtCost KINETIC = new ArtCost(0, 60);
    public static final ArtCost REVOLUTION = new ArtCost(1_000_000, 0);
    public static final ArtCost FOX = new ArtCost(10_000, 0);
    private static final Map<String, ArtCost> COSTS = Map.of(
        "energy_level_transition", TRANSITION, "kinetic_impact", KINETIC,
        "high_energy_particle_flow", REVOLUTION, "blood_revolution", REVOLUTION,
        "craft_revolution", REVOLUTION, "slash_dimension", FOX, "spear", FOX);

    public static ArtCost of(ResourceLocation art) {
        return art.getNamespace().equals(SISlashBlade.MOD_ID) ? COSTS.get(art.getPath()) : null;
    }
    public long projectedEu(ElectricBladeItem blade, ItemStack stack) {
        return eu + (wear * blade.getMaxEnergy() + stack.getMaxDamage() - 1) / stack.getMaxDamage();
    }
}
