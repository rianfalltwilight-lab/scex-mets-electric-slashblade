package org.scex.sislashblade;

import com.miophas.singularity_iteration.core.api.item.BatteryEnergy;
import com.miophas.singularity_iteration.common.registry.mio_icif_data_components;
import com.miophas.singularity_iteration.core.api.item.IElectricToolItem;
import com.miophas.singularity_iteration.core.runtime.energy.EnergyPackCharging;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateData;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.capability.slashblade.SlashBladeDataComponents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.scex.sislashblade.energy.BladeEnergy;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** SlashBlade lifecycle and SI interfaces; energy settlement lives in BladeEnergy. */
public final class ElectricBladeItem extends ItemSlashBlade implements IElectricToolItem {
    private final BladeSpec spec;
    private final BladeEnergy energy;

    public ElectricBladeItem(BladeSpec spec) {
        super(Tiers.DIAMOND, (int)spec.attack(), -2.4f, properties(spec));
        this.spec=spec;
        this.energy=new BladeEnergy(spec.capacity());
    }

    private static Item.Properties properties(BladeSpec s) {
        BladeStateData state=BladeStates.create(Map.ofEntries(
            Map.entry("translationKey","item.si_slashblade."+s.id()),Map.entry("baseAttackModifier",s.attack()),
            Map.entry("proudSoul",0),Map.entry("killCount",0),Map.entry("refine",0),Map.entry("broken",false),Map.entry("sealed",false),
            Map.entry("slashArtsKey",s.artId()),Map.entry("defaultBewitched",!s.basic()),
            Map.entry("comboRoot",ResourceLocation.fromNamespaceAndPath("slashblade","standby")),Map.entry("carryType",s.carry()),
            Map.entry("effectColor",s.color()),Map.entry("effectColorInverse",false),Map.entry("adjust",Vec3.ZERO),
            Map.entry("texture",Optional.of(s.textureId())),Map.entry("model",Optional.of(s.modelId())),Map.entry("specialEffects",s.effects())));
        return new Item.Properties().durability(s.durability()).setNoRepair()
            .component(SlashBladeDataComponents.BLADE_STATE_DATA.get(),state)
            .component(mio_icif_data_components.BATTERY_ENERGY.get(),new BatteryEnergy(s.capacity(),s.capacity()))
            .component(SISlashBlade.PROJECTED_DAMAGE.get(),0);
    }

    public BladeSpec spec() {return spec;}
    public void reconcile(ItemStack stack) {energy.reconcile(stack);}
    public long recoveryEnergy(ItemStack stack) {return energy.recoveryEnergy(stack);}

    @Override public <T extends net.minecraft.world.entity.LivingEntity> int damageItem(
            ItemStack stack,int amount,T entity,java.util.function.Consumer<Item> onBroken) {
        reconcile(stack);
        // The final-wear adapter settles EU after vanilla processes enchantments exactly
        // once, with its real ServerLevel and stack, including calls without an entity.
        return Math.max(0,amount);
    }

    public void applyFinalWear(ItemStack stack,int amount) {energy.applyWear(stack,amount);}
    @Override public long getMaxEnergy() {return spec.capacity();}
    @Override public long getEnergy(ItemStack stack) {return energy.read(stack);}
    @Override public long addEnergy(ItemStack stack,long amount) {return energy.receive(stack,amount);}
    @Override public long extractEnergy(ItemStack stack,long amount) {return energy.extract(stack,amount);}
    public boolean spend(ItemStack stack,long amount) {return energy.spend(stack,amount);}
    @Override public void setEnergy(ItemStack stack,long amount) {energy.commit(stack,amount);}
    @Override public boolean isFull(ItemStack stack) {return getEnergy(stack)>=getMaxEnergy();}
    @Override public boolean isEmpty(ItemStack stack) {return getEnergy(stack)<=0;}
    @Override public long getChargeRate(ItemStack stack) {return spec.transfer();}
    @Override public long getEnergyPerUse() {return (spec.capacity()+spec.durability()-1)/spec.durability();}
    @Override public int getToolTier() {return spec.tier();}

    @Override public void inventoryTick(ItemStack stack,Level level,Entity entity,int slot,boolean selected) {
        if(!level.isClientSide) {
            reconcile(stack);
            if(entity instanceof net.minecraft.world.entity.LivingEntity living)
                EnergyPackCharging.chargeFromArmor(stack,living);
        }
        super.inventoryTick(stack,level,entity,slot,selected);
        if(!level.isClientSide) reconcile(stack);
    }

    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack,ItemStack newStack,boolean slotChanged) {
        if(slotChanged || !ItemStack.isSameItem(oldStack,newStack)) return true;
        var oldState=BladeStateAccess.getDataOrDefault(oldStack);
        var newState=BladeStateAccess.getDataOrDefault(newStack);
        return !Objects.equals(oldStack.get(DataComponents.CUSTOM_NAME),newStack.get(DataComponents.CUSTOM_NAME))
            || !oldState.model().equals(newState.model()) || !oldState.texture().equals(newState.texture())
            || oldState.carryType()!=newState.carryType();
    }

    @Override public boolean shouldCauseBlockBreakReset(ItemStack oldStack,ItemStack newStack) {
        return shouldCauseReequipAnimation(oldStack,newStack,false);
    }

    @Override public void appendHoverText(ItemStack stack,Item.TooltipContext context,List<Component> lines,TooltipFlag flags) {
        super.appendHoverText(stack,context,lines,flags);
        lines.add(Component.translatable("tooltip.si_slashblade.energy",getEnergy(stack),spec.capacity(),spec.transfer()));
        BladeTooltips.append(stack,lines);
    }
}
