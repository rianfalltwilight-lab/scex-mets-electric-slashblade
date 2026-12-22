package org.scex.sislashblade.contracts;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import mods.flammpfeil.slashblade.item.SwordType;
import mods.flammpfeil.slashblade.recipe.RequestDefinition;
import mods.flammpfeil.slashblade.recipe.SlashBladeIngredient;
import mods.flammpfeil.slashblade.recipe.SlashBladeShapedRecipe;
import mods.flammpfeil.slashblade.registry.SlashBladeItems;
import mods.flammpfeil.slashblade.registry.slashblade.EnchantmentDefinition;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.enchantment.Enchantments;
import org.scex.sislashblade.RecipeRequirements;
import org.scex.sislashblade.SISlashBlade;

/** Independent synthetic override exercises the production ingredient decoder and item restriction. */
final class RecipePresentationContracts {
    static void run(MinecraftServer server, Map<String,Object> results) {
        var registries=server.registryAccess();
        var target=SISlashBlade.BLADES.get("trblade_first").get();
        var request=new RequestDefinition(SISlashBlade.id("synthetic_name"),4321,1234,9,
            List.of(new EnchantmentDefinition(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.POWER),7)),
            List.of(SwordType.BEWITCHED));
        var ingredient=SlashBladeIngredient.of(SlashBladeItems.SLASHBLADE.get(),request);
        var recipe=new SlashBladeShapedRecipe("",CraftingBookCategory.EQUIPMENT,
            ShapedRecipePattern.of(Map.of('B',ingredient),"B"),target.getDefaultInstance(),Optional.empty());
        var id=SISlashBlade.id("synthetic_override");
        var recipes=new RecipeManager(registries);
        recipes.replaceRecipes(List.of(new RecipeHolder<>(id,recipe)));
        var entries=RecipeRequirements.read(recipes,registries).get(target);
        check(entries!=null && entries.size()==1,"actual recipe requirements missing");
        var entry=entries.getFirst();var actual=entry.request();
        check(entry.recipe().equals(id) && actual.name().equals(request.name()) && actual.killCount()==1234
            && actual.proudSoulCount()==4321 && actual.refineCount()==9,"decoder substituted default requirements");
        check(actual.enchantments().size()==1 && actual.enchantments().getFirst().getEnchantmentLevel()==7
            && actual.defaultType().equals(List.of(SwordType.BEWITCHED)),"decoder lost enchantment/type requirements");
        check(entry.ingredient().getItems().length==1 && entry.ingredient().getItems()[0].is(SlashBladeItems.SLASHBLADE.get()),
            "decoder lost input item restriction");
        var simple=new net.minecraft.world.item.crafting.ShapedRecipe("",CraftingBookCategory.EQUIPMENT,
            ShapedRecipePattern.of(Map.of('B',net.minecraft.world.item.crafting.Ingredient.of(SlashBladeItems.SLASHBLADE.get())),"B"),
            target.getDefaultInstance());
        recipes.replaceRecipes(List.of(new RecipeHolder<>(id,simple)));
        var withoutPredicate=RecipeRequirements.read(recipes,registries).get(target);
        check(withoutPredicate!=null && withoutPredicate.size()==1 && withoutPredicate.getFirst().recipe().equals(id)
            && withoutPredicate.getFirst().request()==null,"ordinary recipe reported as absent upgrade");
        recipes.replaceRecipes(List.of());
        check(RecipeRequirements.read(recipes,registries).isEmpty(),"removed recipe requirements persisted");
        results.put("actual_recipe_requirement_decoder_and_removal",true);
    }
    private static void check(boolean value,String message) {if(!value)throw new AssertionError(message);}
}
