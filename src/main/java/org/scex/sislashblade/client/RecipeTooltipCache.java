package org.scex.sislashblade.client;

import java.util.List;
import java.util.Map;
import java.util.Locale;
import mods.flammpfeil.slashblade.item.SwordType;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.scex.sislashblade.ElectricBladeItem;
import org.scex.sislashblade.RecipeRequirements;
import org.scex.sislashblade.SISlashBlade;

/** Shared item tooltips work with the native recipe book, JEI and EMI. Rebuilt only on recipe sync. */
@EventBusSubscriber(modid=SISlashBlade.MOD_ID, value=Dist.CLIENT)
public final class RecipeTooltipCache {
    private static Map<Item, List<RecipeRequirements.Entry>> current = Map.of();
    private static boolean synchronizedRecipes;
    private RecipeTooltipCache() {}

    @SubscribeEvent public static void updated(RecipesUpdatedEvent event) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) return;
        current = RecipeRequirements.read(event.getRecipeManager(), connection.registryAccess());
        synchronizedRecipes = true;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        current = Map.of();
        synchronizedRecipes = false;
    }
    @SubscribeEvent public static void tooltip(ItemTooltipEvent event) {
        if (!(event.getItemStack().getItem() instanceof ElectricBladeItem) || !synchronizedRecipes) return;
        var lines = event.getToolTip();
        var entries = current.getOrDefault(event.getItemStack().getItem(), List.of());
        if (entries.isEmpty()) {
            lines.add(Component.translatable("tooltip.si_slashblade.recipe.unavailable").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        ItemStack held = event.getEntity() == null ? ItemStack.EMPTY : event.getEntity().getMainHandItem();
        var lastRecipe = (net.minecraft.resources.ResourceLocation)null;
        for (var entry : entries) {
            if (!entry.recipe().equals(lastRecipe)) {
                lines.add(Component.translatable("tooltip.si_slashblade.recipe.actual", entry.recipe().toString()).withStyle(ChatFormatting.GOLD));
                lastRecipe = entry.recipe();
            }
            var request = entry.request();
            if (request == null) {
                lines.add(Component.translatable("tooltip.si_slashblade.recipe.no_special").withStyle(ChatFormatting.GRAY));
                continue;
            }
            Component name = request.name().toString().equals("slashblade:none")
                ? Component.translatable("tooltip.si_slashblade.recipe.nameless") : Component.translatable(request.getTranslationKey());
            lines.add(Component.translatable("tooltip.si_slashblade.recipe.requirement", name, request.killCount(),
                request.proudSoulCount(), request.refineCount()).withStyle(ChatFormatting.GRAY));
            for (var enchantment : request.enchantments()) {
                lines.add(Component.translatable("tooltip.si_slashblade.recipe.enchantment",
                    enchantment.getEnchantment().value().description(), enchantment.getEnchantmentLevel()).withStyle(
                    held.getEnchantmentLevel(enchantment.getEnchantment()) >= enchantment.getEnchantmentLevel()
                        ? ChatFormatting.DARK_GREEN : ChatFormatting.RED));
            }
            for (var type : request.defaultType()) {
                lines.add(Component.translatable("tooltip.si_slashblade.recipe.type",
                    Component.translatable("tooltip.si_slashblade.type." + type.name().toLowerCase(Locale.ROOT))).withStyle(
                    SwordType.from(held).contains(type) ? ChatFormatting.DARK_GREEN : ChatFormatting.RED));
            }
            var itemNames = Component.empty();
            var candidates = entry.ingredient().getItems();
            for (int i=0; i<candidates.length; i++) {
                if (i>0) itemNames.append(" / ");
                itemNames.append(candidates[i].getItem().getDescription());
            }
            lines.add(Component.translatable("tooltip.si_slashblade.recipe.items",itemNames).withStyle(ChatFormatting.GRAY));
            boolean matches = entry.ingredient().test(held);
            lines.add(Component.translatable(matches ? "tooltip.si_slashblade.recipe.met" : "tooltip.si_slashblade.recipe.unmet")
                .withStyle(matches ? ChatFormatting.DARK_GREEN : ChatFormatting.RED));
        }
    }
}
