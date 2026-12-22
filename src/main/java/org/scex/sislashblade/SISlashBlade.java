package org.scex.sislashblade;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.LinkedHashMap;
import java.util.Map;
import com.miophas.singularity_iteration.core.api.capability.IMioIcifCapabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import org.scex.sislashblade.energy.BladeElectricCapability;

@Mod(SISlashBlade.MOD_ID)
public final class SISlashBlade {
    public static final String MOD_ID="si_slashblade";
    public static final DeferredRegister<DataComponentType<?>> COMPONENTS=DeferredRegister.create(Registries.DATA_COMPONENT_TYPE,MOD_ID);
    public static final DeferredHolder<DataComponentType<?>,DataComponentType<Integer>> PROJECTED_DAMAGE=COMPONENTS.register("projected_damage",
        () -> DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    public static final DeferredHolder<DataComponentType<?>,DataComponentType<Integer>> EFFECT_COOLDOWN=COMPONENTS.register("effect_cooldown",
        () -> DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
    public static final DeferredHolder<DataComponentType<?>,DataComponentType<Boolean>> EFFECT_ALTERNATE=COMPONENTS.register("effect_alternate",
        () -> DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
    public static final DeferredHolder<DataComponentType<?>,DataComponentType<String>> BLADE_ID=COMPONENTS.register("blade_id",
        () -> DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    public static final DeferredRegister<Item> ITEMS=DeferredRegister.create(Registries.ITEM,MOD_ID);
    public static final DeferredHolder<Item,Item> IRIDIUM_REFLECTOR_COMPONENT=ITEMS.register("iridium_reflector_component",
        () -> new Item(new Item.Properties().rarity(net.minecraft.world.item.Rarity.EPIC)));
    public static final Map<String,DeferredHolder<Item,ElectricBladeItem>> BLADES=new LinkedHashMap<>();
    static {
        for(BladeSpec spec:BladeSpec.ALL) BLADES.put(spec.id(),ITEMS.register(spec.id(),()->new ElectricBladeItem(spec)));
    }
    public SISlashBlade(IEventBus bus,net.neoforged.fml.ModContainer container) {
        RecipeConfig.register(bus,container);
        org.scex.sislashblade.energy.BladeStateTransfers.register();
        COMPONENTS.register(bus); ITEMS.register(bus);
        org.scex.sislashblade.combat.EnergyTransition.register(bus);
        org.scex.sislashblade.combat.KineticImpact.register(bus);
        org.scex.sislashblade.combat.RevolutionArts.register(bus);
        org.scex.sislashblade.combat.FoxArts.register(bus);
        org.scex.sislashblade.combat.BladeEffects.register(bus);
        org.scex.sislashblade.combat.LoadedBladeContainers.register();
        org.scex.sislashblade.combat.LegacyCombos.register(bus);
        bus.addListener(SISlashBlade::capabilities);
    }
    private static void capabilities(RegisterCapabilitiesEvent event) {
        for(var holder:BLADES.values()) {
            var blade=holder.get();
            event.registerItem(IMioIcifCapabilities.ELECTRIC_ITEM,(stack,context)->new BladeElectricCapability(blade),blade);
        }
    }
    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(MOD_ID,path); }
}
