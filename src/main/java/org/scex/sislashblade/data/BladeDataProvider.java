package org.scex.sislashblade.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.data.event.GatherDataEvent;
import org.scex.sislashblade.BladeSpec;
import org.scex.sislashblade.SISlashBlade;
import org.scex.sislashblade.UpgradeRule;

/** Writes only to the chosen datagen output; promotion is a separate checked operation. */
@EventBusSubscriber(modid = SISlashBlade.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class BladeDataProvider implements DataProvider {
    private static final Gson GSON = new Gson();
    private static final List<Map<String, String>> CONDITIONS = List.of(Map.of("type", "si_slashblade:recipes_enabled"));
    private final Path output;

    private BladeDataProvider(PackOutput output) { this.output = output.getOutputFolder(); }

    @SubscribeEvent
    public static void gather(GatherDataEvent event) {
        event.getGenerator().addProvider(event.includeServer(), new BladeDataProvider(event.getGenerator().getPackOutput()));
    }

    @Override public CompletableFuture<?> run(CachedOutput cache) {
        // Construct and validate every document before starting any output writes.
        Map<String, JsonElement> documents = documents();
        return CompletableFuture.allOf(documents.entrySet().stream()
            .map(entry -> DataProvider.saveStable(cache, entry.getValue(), output.resolve(entry.getKey())))
            .toArray(CompletableFuture[]::new));
    }

    @Override public String getName() { return "SI SlashBlade approved default data"; }

    private static Map<String, JsonElement> documents() {
        Map<String, JsonElement> result = new LinkedHashMap<>();
        for (BladeSpec blade : BladeSpec.ALL) {
            String id = "si_slashblade:" + blade.id();
            item(id);
            put(result, "data/si_slashblade/slashblade/named_blades/legacy/" + blade.id() + ".json", Map.of(
                "item", id, "name", id,
                "render", Map.of("model", blade.modelId().toString(), "texture", blade.textureId().toString(),
                    "carry_type", blade.carry().name().toLowerCase(java.util.Locale.ROOT), "summon_sword_color", blade.color()),
                "properties", Map.of("attack_base", blade.attack(), "max_damage", blade.durability(),
                    "slash_art", blade.artId().toString(), "sword_type", blade.basic() ? List.of() : List.of("bewitched"),
                    "special_effects", blade.effects().stream().map(Object::toString).toList()),
                "enchantments", enchantments(blade.enchantments())));
        }
        for (UpgradeRule rule : UpgradeRule.ALL) {
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("kill", rule.kills());
            if (rule.previous() != null) {
                request.put("name", "si_slashblade:" + rule.previous());
                request.put("proud_soul", rule.souls());
                request.put("refine", rule.refine());
                request.put("enchantments", enchantments(rule.requiredEnchantments()));
            }
            Map<String, Object> key = new LinkedHashMap<>();
            key.put("B", Map.of("type", "slashblade:blade", "items", List.of(item(rule.inputItem().toString())), "request", request));
            rule.materials().forEach((symbol, ingredient) -> key.put(symbol.toString(), Map.of("item", item(ingredient.toString()))));
            for (String row : rule.pattern()) for (char symbol : row.toCharArray())
                if (symbol != ' ' && !key.containsKey(Character.toString(symbol))) throw new IllegalStateException("Missing recipe material: " + symbol);
            put(result, "data/si_slashblade/recipe/" + rule.output() + ".json", Map.of(
                "type", "slashblade:shaped_blade", "category", "equipment", "pattern", rule.pattern(), "key", key,
                "result", Map.of("id", "si_slashblade:" + rule.output()), "blade", "si_slashblade:legacy/" + rule.output(),
                "neoforge:conditions", CONDITIONS));
            put(result, "data/si_slashblade/advancement/recipes/" + rule.output() + ".json", Map.of(
                "criteria", Map.of("has_blade", Map.of("trigger", "minecraft:inventory_changed", "conditions",
                    Map.of("items", List.of(Map.of("items", List.of("slashblade:slashblade")))))),
                "rewards", Map.of("recipes", List.of("si_slashblade:" + rule.output())), "neoforge:conditions", CONDITIONS));
        }
        put(result, "data/slashblade/tags/item/swords.json", Map.of("replace", false,
            "values", BladeSpec.ALL.stream().map(blade -> "si_slashblade:" + blade.id()).toList()));
        put(result, "data/si_slashblade/recipe/iridium_reflector_component.json", Map.of(
            "type", "minecraft:crafting_shaped", "category", "misc", "pattern", List.of("RRR", "CIC", "RRR"),
            "key", Map.of('R', Map.of("item", item("mio_icif:reactor/item_reactor_thick_reflector")),
                'C', Map.of("item", item("mio_icif:resource/item_copper_denseplate")),
                'I', Map.of("item", item("mio_icif:resource/item_iridium_plate"))),
            "result", Map.of("id", "si_slashblade:iridium_reflector_component", "count", 1), "neoforge:conditions", CONDITIONS));
        if (UpgradeRule.ALL.size() != BladeSpec.ALL.size()) throw new IllegalStateException("Blade/recipe inventory mismatch");
        return result;
    }

    private static List<Map<String, Object>> enchantments(Map<ResourceLocation, Integer> values) {
        return values.entrySet().stream().sorted(Map.Entry.comparingByKey())
            .map(entry -> Map.<String, Object>of("id", entry.getKey().toString(), "lvl", entry.getValue())).toList();
    }

    private static String item(String id) {
        if (!BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id))) throw new IllegalStateException("Missing material: " + id);
        return id;
    }

    private static void put(Map<String, JsonElement> output, String path, Object value) {
        if (output.put(path, GSON.toJsonTree(value)) != null) throw new IllegalStateException("Duplicate generated file: " + path);
    }
}
