package org.scex.sislashblade;

import com.singularity_iteration.mio_icif.Items.Normal.BatteryEnergy;
import com.singularity_iteration.mio_icif.Items.Normal.mio_icif_data_components;
import com.singularity_iteration.mio_icif.api.item.IElectricToolItem;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateData;
import mods.flammpfeil.slashblade.client.renderer.CarryType;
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
import org.scex.sislashblade.energy.EnergyMath;
import java.util.List;
import java.util.Optional;

/** Real SlashBlade item with SI battery integration. Internal SCEX port, AI-assisted. */
public final class ElectricBladeItem extends ItemSlashBlade implements IElectricToolItem {
    private final BladeSpec spec;

    public ElectricBladeItem(BladeSpec spec) {
        super(Tiers.DIAMOND, (int)spec.attack(), -2.4f, properties(spec));
        this.spec = spec;
    }

    private static Item.Properties properties(BladeSpec s) {
        String artNamespace = switch(s.art()) {
            case "drive_horizontal", "judgement_cut", "piercing" -> "slashblade";
            default -> SISlashBlade.MOD_ID;
        };
        BladeStateData state = new BladeStateData("item.si_slashblade."+s.id(), s.attack(), 0, 0, 0,
            false, false, ResourceLocation.fromNamespaceAndPath(artNamespace,s.art()), !List.of("trblade_first","fox_white","fox_black").contains(s.id()),
            // Resharped 2.1+ adds defaultSwordTypes and destructable; use the codec defaults (unset, not destructable).
            Optional.empty(), false,
            ResourceLocation.fromNamespaceAndPath("slashblade","standby"), CarryType.valueOf(s.carry().toUpperCase()),
            s.color(), false, Vec3.ZERO,
            Optional.of(resource(s.texture(),".png")),
            Optional.of(resource(s.model(),".obj")), org.scex.sislashblade.combat.BladeEffects.forBlade(s.id()));
        return new Item.Properties().durability(s.durability())
            .component(SlashBladeDataComponents.BLADE_STATE_DATA.get(), state)
            .component(mio_icif_data_components.BATTERY_ENERGY.get(),new BatteryEnergy(s.capacity(),s.capacity()))
            .component(SISlashBlade.PROJECTED_DAMAGE.get(),0);
    }

    private static ResourceLocation resource(String path,String extension) {
        return ResourceLocation.fromNamespaceAndPath(path.startsWith("sange/")?"slashblade":SISlashBlade.MOD_ID,"model/named/"+path.toLowerCase(java.util.Locale.ROOT)+extension);
    }

    public BladeSpec spec() { return spec; }

    /** Incorporates direct durability writes from SlashBlade without losing small EU packets. */
    public void reconcile(ItemStack stack) {
        store(stack,getEnergy(stack));
    }

    private void store(ItemStack stack, long energy) {
        long value=EnergyMath.clamp(energy,spec.capacity());
        // Vanilla still checks destruction after damageItem returns zero. Keep SlashBlade's
        // non-destructive visual bound while the battery component represents exact zero EU.
        int damage=Math.min(stack.getMaxDamage()-1,EnergyMath.damage(value,spec.capacity(),stack.getMaxDamage()));
        stack.set(mio_icif_data_components.BATTERY_ENERGY.get(),new BatteryEnergy(value,spec.capacity()));
        stack.set(DataComponents.DAMAGE,damage);
        stack.set(SISlashBlade.PROJECTED_DAMAGE.get(),damage);
        BladeStateAccess.of(stack).ifPresent(state -> {
            if(value==0) state.setBroken(true);
            else if(damage==0 && !state.isSealed()) state.setBroken(false);
        });
    }

    @Override public <T extends net.minecraft.world.entity.LivingEntity> int damageItem(
            ItemStack stack,int amount,T entity,java.util.function.Consumer<Item> onBroken) {
        reconcile(stack);
        boolean exhausted=amount>0 && (long)stack.getDamageValue()+amount>=stack.getMaxDamage();
        int remaining=super.damageItem(stack,amount,entity,onBroken);
        // SlashBlade keeps broken items at maxDamage - 1. That visual clamp is not EU recovery.
        if(exhausted && !stack.isEmpty()) {store(stack,0);return 0;}
        return remaining;
    }

    @Override public long getMaxEnergy() { return spec.capacity(); }
    @Override public long getEnergy(ItemStack stack) {
        BatteryEnergy battery=stack.get(mio_icif_data_components.BATTERY_ENERGY.get());
        long value=EnergyMath.clamp(battery==null?0:battery.energy(),spec.capacity());
        int projected=stack.getOrDefault(SISlashBlade.PROJECTED_DAMAGE.get(),stack.getDamageValue());
        int change=stack.getDamageValue()-projected;
        return change==0?value:EnergyMath.applyDamageDelta(value,change,spec.capacity(),stack.getMaxDamage());
    }
    @Override public long addEnergy(ItemStack stack,long amount) {
        reconcile(stack);
        long accepted=EnergyMath.accepted(getEnergy(stack),amount,spec.capacity());
        store(stack,getEnergy(stack)+accepted);
        return accepted;
    }
    @Override public long extractEnergy(ItemStack stack,long amount) {
        reconcile(stack);
        long extracted=Math.max(0,Math.min(amount,getEnergy(stack)));
        store(stack,getEnergy(stack)-extracted);
        return extracted;
    }
    public boolean spend(ItemStack stack,long amount) {
        reconcile(stack);
        if(amount<0 || getEnergy(stack)<amount) return false;
        extractEnergy(stack,amount);
        return true;
    }
    @Override public void setEnergy(ItemStack stack,long amount) { store(stack,amount); }
    @Override public boolean isFull(ItemStack stack) { return getEnergy(stack)>=getMaxEnergy(); }
    @Override public boolean isEmpty(ItemStack stack) { return getEnergy(stack)<=0; }
    @Override public long getChargeRate(ItemStack stack) { return spec.transfer(); }
    @Override public long getEnergyPerUse() { return (spec.capacity()+spec.durability()-1)/spec.durability(); }
    @Override public int getToolTier() { return spec.tier(); }
    @Override public void inventoryTick(ItemStack stack,Level level,Entity entity,int slot,boolean selected) {
        if(!level.isClientSide) reconcile(stack);
        super.inventoryTick(stack,level,entity,slot,selected);
        if(!level.isClientSide) reconcile(stack);
    }
    @Override public void appendHoverText(ItemStack stack,Item.TooltipContext context,List<Component> lines,TooltipFlag flags) {
        super.appendHoverText(stack,context,lines,flags);
        lines.add(Component.translatable("tooltip.si_slashblade.energy",getEnergy(stack),spec.capacity(),spec.transfer()));
    }
}
