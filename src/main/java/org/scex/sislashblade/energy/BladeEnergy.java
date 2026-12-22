package org.scex.sislashblade.energy;

import com.miophas.singularity_iteration.common.registry.mio_icif_data_components;
import com.miophas.singularity_iteration.core.api.item.BatteryEnergy;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import org.scex.sislashblade.SISlashBlade;

/** Exact EU settlement and the coarse SlashBlade durability projection. */
public final class BladeEnergy {
    private final long capacity;

    public BladeEnergy(long capacity) {this.capacity=capacity;}

    /** Reads pending external wear/repair without committing components, including simulation. */
    public long read(ItemStack stack) {
        BatteryEnergy battery=stack.get(mio_icif_data_components.BATTERY_ENERGY.get());
        long value=EnergyMath.clamp(battery==null?0:battery.energy(),capacity);
        // getDamageValue clamps to MAX_DAMAGE; a maximum-only change is not a repair.
        int rawDamage=stack.getOrDefault(DataComponents.DAMAGE,0);
        int projected=stack.getOrDefault(SISlashBlade.PROJECTED_DAMAGE.get(),rawDamage);
        int change=rawDamage-projected;
        return change==0?value:EnergyMath.applyDamageDelta(value,change,capacity,stack.getMaxDamage());
    }

    /** Incorporates direct SlashBlade durability writes exactly once. */
    public void reconcile(ItemStack stack) {commit(stack,read(stack));}

    public long receive(ItemStack stack,long amount) {
        reconcile(stack);
        long value=read(stack);
        long accepted=EnergyMath.accepted(value,amount,capacity);
        commit(stack,value+accepted);
        return accepted;
    }

    public long extract(ItemStack stack,long amount) {
        reconcile(stack);
        long value=read(stack);
        long extracted=Math.max(0,Math.min(amount,value));
        commit(stack,value-extracted);
        return extracted;
    }

    public boolean spend(ItemStack stack,long amount) {
        reconcile(stack);
        long value=read(stack);
        boolean affordable=amount>=0 && value>=amount;
        commit(stack,affordable?value-amount:value);
        return affordable;
    }

    /** Final wear has already passed through the native enchantment pipeline. */
    public void applyWear(ItemStack stack,int amount) {
        if(amount>0) commit(stack,EnergyMath.applyDamageDelta(read(stack),amount,capacity,stack.getMaxDamage()));
    }

    /** One point of wear at the blade's current refined durability. */
    public long recoveryEnergy(ItemStack stack) {
        return (capacity+stack.getMaxDamage()-1L)/stack.getMaxDamage();
    }

    /** Sets an absolute value; the SI component remains the only stored EU authority. */
    public void commit(ItemStack stack,long energy) {
        long value=EnergyMath.clamp(energy,capacity);
        int maximum=stack.getMaxDamage();
        // Empty EU is an electrical failure, not physical destruction of the blade.
        int damage=Math.min(maximum-1,EnergyMath.damage(value,capacity,maximum));
        BatteryEnergy previous=stack.get(mio_icif_data_components.BATTERY_ENERGY.get());
        if(previous==null || previous.energy()!=value || previous.maxEnergy()!=capacity)
            stack.set(mio_icif_data_components.BATTERY_ENERGY.get(),new BatteryEnergy(value,capacity));
        if(stack.getOrDefault(DataComponents.DAMAGE,0)!=damage) stack.set(DataComponents.DAMAGE,damage);
        if(stack.getOrDefault(SISlashBlade.PROJECTED_DAMAGE.get(),-1)!=damage)
            stack.set(SISlashBlade.PROJECTED_DAMAGE.get(),damage);
        BladeStateAccess.of(stack).ifPresent(state -> {
            if(value==0 && !state.isBroken()) state.setBroken(true);
            else if(value>=recoveryEnergy(stack) && state.isBroken() && !state.isSealed()) state.setBroken(false);
        });
    }
}
