package org.scex.sislashblade;

import com.mojang.serialization.MapCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Preserves the original EnableEUSlashBladeRecipe gate without disabling existing items. */
public final class RecipeConfig {
    private static final ModConfigSpec.Builder BUILDER=new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue ENABLED=BUILDER
        .comment("Enable the ten METS electric blade crafting recipes. Restart to apply.")
        .define("EnableEUSlashBladeRecipe",true);
    private static final ModConfigSpec SPEC=BUILDER.build();
    private static final DeferredRegister<MapCodec<? extends ICondition>> CONDITIONS=
        DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS,SISlashBlade.MOD_ID);
    private static final MapCodec<Enabled> CODEC=MapCodec.unit(Enabled::new);
    static { CONDITIONS.register("recipes_enabled",()->CODEC); }
    public static void register(IEventBus bus,ModContainer container) {
        CONDITIONS.register(bus);container.registerConfig(ModConfig.Type.COMMON,SPEC);
    }
    public record Enabled() implements ICondition {
        @Override public boolean test(IContext context) { return ENABLED.get(); }
        @Override public MapCodec<? extends ICondition> codec() { return RecipeConfig.CODEC; }
    }
}


