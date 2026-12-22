package org.scex.sislashblade;

import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mods.flammpfeil.slashblade.recipe.RequestDefinition;
import mods.flammpfeil.slashblade.recipe.SlashBladeIngredient;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;

/** Reads the synchronized recipes, including data pack overrides, without viewer API dependencies. */
public final class RecipeRequirements {
    private RecipeRequirements() {}
    public record Entry(ResourceLocation recipe, Ingredient ingredient, RequestDefinition request) {}

    public static Map<Item, List<Entry>> read(RecipeManager recipes, HolderLookup.Provider registries) {
        var ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        Map<Item, List<Entry>> result = new HashMap<>();
        for (var holder : recipes.getRecipes()) {
            var recipe = holder.value();
            var output = recipe.getResultItem(registries);
            if (!(output.getItem() instanceof ElectricBladeItem)) continue;
            var entries = result.computeIfAbsent(output.getItem(), unused -> new ArrayList<>());
            int before = entries.size();
            for (var ingredient : recipe.getIngredients()) {
                if (!(ingredient.getCustomIngredient() instanceof SlashBladeIngredient blade)) continue;
                var encoded = SlashBladeIngredient.CODEC.codec().encodeStart(ops, blade).getOrThrow().getAsJsonObject();
                var request = RequestDefinition.CODEC.parse(ops, encoded.get("request")).getOrThrow();
                entries.add(new Entry(holder.id(), ingredient, request));
            }
            // A data pack may intentionally replace the blade predicate with ordinary items.
            // Keep its recipe visible instead of misreporting it as an absent upgrade.
            if (entries.size() == before) entries.add(new Entry(holder.id(), Ingredient.EMPTY, null));
        }
        result.replaceAll((item, entries) -> List.copyOf(entries));
        return Map.copyOf(result);
    }
}
